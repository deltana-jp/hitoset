package jp.aebash.workout

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.HealthConnectClient
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.*

const val HEALTH_PRIVACY = "ひとセットは、選択した1セットの実時刻・対応する運動種別と回数を、明示操作で端末内Health Connectへ書き込みます。他アプリの健康データは読みません。外部サーバー・広告・分析への送信はありません。権限はいつでもHealth Connectで取り消せます。ローカル記録はそのまま使えます。アプリ削除やJSON復元ではHealth Connect上の既存記録は削除されません。"
class HealthPrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { HitoTheme { Surface { Column(Modifier.padding(24.dp).verticalScroll(rememberScrollState())) {
            Text("Health Connectとプライバシー", style = MaterialTheme.typography.headlineSmall)
            Text(HEALTH_PRIVACY)
            Button(onClick = { finish() }) { Text("閉じる") }
        } } } }
    }
}
@Composable fun HealthPanel(vm: WorkoutViewModel, close: () -> Unit) {
    val context = LocalContext.current
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmForget by remember { mutableStateOf<HealthLink?>(null) }
    var confirmDelete by remember { mutableStateOf<HealthLink?>(null) }
    var launchError by remember { mutableStateOf<String?>(null) }
    val permissions = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        vm.refreshHealth()
    }
    LaunchedEffect(Unit) { vm.refreshHealth() }
    // Permissions can also change while Settings is open.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) vm.refreshHealth()
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }
    Dialog(onDismissRequest = { if (!vm.busy) close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().fillMaxHeight(.94f).padding(8.dp), shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(16.dp)) {
                Text("Health Connect", style = MaterialTheme.typography.headlineSmall)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(HEALTH_PRIVACY)
                    Text(vm.healthAvailability)
                    Text("権限: ${if (vm.healthGranted) "運動の書き込み許可あり" else "未許可／取消・拒否。ローカル保存は利用できます"}")
                    if (vm.healthAvailable) OutlinedButton(onClick = {
                        try { permissions.launch(AndroidHealthWriter.permissions) }
                        catch (_: Exception) { launchError = "権限画面を開けません。端末のHealth Connect設定を確認してください" }
                    }, enabled = !vm.busy) { Text("書き込み権限を確認") }
                    OutlinedButton(onClick = {
                        try {
                            val intent = if (vm.healthAvailable) Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
                            else Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata"))
                            context.startActivity(intent)
                        } catch (_: Exception) { launchError = "設定・ストアを開けません。端末の設定から確認してください" }
                    }) { Text("Health Connectの設定／導入") }
                    launchError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Text("1セット＝1セッション。全日の一括送信はしません。重量・自重区分・左右・アップ区分は送信しません。左右指定の回数と、対応種目がない回数も送信しません。")
                    Text("復元した記録は時刻・HC対応IDを持ちません。別端末・再インストール後は、HC側の重複を確認してから送信してください。")
                    vm.healthLinks.filter { it.deleted }.forEach { link ->
                        Card { Column(Modifier.padding(12.dp)) {
                            Text("削除反映待ち: ${link.start.ifBlank { link.setId }}")
                            Text("HCに旧内容が残っている可能性があります。")
                            Text("対応ID: ${link.clientId}\nHC ID: ${link.recordId.ifBlank { "応答未取得" }}")
                            OutlinedButton(onClick = { confirmDelete = link }, enabled = !vm.busy) { Text("HC削除を再試行") }
                            TextButton(onClick = { confirmForget = link }, enabled = !vm.busy) { Text("HCで削除済みを確認した場合") }
                        } }
                    }
                    vm.rows.forEach { row ->
                        val link = vm.healthLinks.find { it.setId == row.id }
                        Card { Column(Modifier.padding(12.dp)) {
                            Text("${row.date} · ${Exercises.get(row.exerciseId).name}")
                            Text(row.summary())
                            Text(HealthMapping.status(row,link))
                            if (link != null) Text("対応ID: ${link.clientId}\nHC ID: ${link.recordId.ifBlank { "未取得" }}", style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(onClick = { selected = row.id }, enabled = !vm.busy && link?.deleted != true) { Text("時刻・送信内容を確認") }
                            if (link?.attempted == true && !link.deleted) TextButton(onClick = { confirmDelete = link }, enabled = !vm.busy) { Text("HCから削除（ローカルは保持）") }
                        } }
                    }
                }
                TextButton(onClick = close, enabled = !vm.busy, modifier = Modifier.fillMaxWidth()) { Text("閉じる") }
            }
        }
    }
    confirmForget?.let { link -> AlertDialog(onDismissRequest = { if (!vm.busy) confirmForget = null },
        title = { Text("HC側で対象がないことを確認しましたか？") },
        text = { Text("Health Connectの設定で、このアプリの該当日時の記録が削除済みであることを確認した場合だけ解除してください。この操作はHCを削除しません。未確認で解除するとHCに記録が残り、再送時に重複する可能性があります。") },
        confirmButton = { TextButton(onClick = { vm.forgetDeletedHealth(link.setId) { confirmForget = null } }, enabled = !vm.busy) { Text("削除済みを確認・待ち状態を解除") } },
        dismissButton = { TextButton(onClick = { confirmForget = null }, enabled = !vm.busy) { Text("キャンセル") } }) }
    selected?.let { id -> vm.rows.find { it.id == id }?.let { row ->
        HealthTimeEditor(row, vm.healthLinks.find { it.setId == id }, vm, { selected = null })
    } }
    confirmDelete?.let { link -> AlertDialog(onDismissRequest = { if (!vm.busy) confirmDelete = null }, title = { Text("Health Connectの対応記録を削除？") },
        text = { Text("このセットに対応する、ひとセットが書いた1件だけ削除します。失敗時は削除待ちを残します。ローカル記録は変更しません。") },
        confirmButton = { TextButton(onClick = { vm.deleteHealth(link.setId) { confirmDelete = null } }, enabled = !vm.busy) { Text("HCから削除する") } },
        dismissButton = { TextButton(onClick = { confirmDelete = null }, enabled = !vm.busy) { Text("キャンセル") } }) }
}
@Composable fun HealthTimeEditor(row: SetRecord, link: HealthLink?, vm: WorkoutViewModel, close: () -> Unit) {
    fun parsed(value: String?) = value?.takeIf { it.isNotBlank() }?.let(OffsetDateTime::parse)
    val context = LocalContext.current
    val oldStart = parsed(link?.start); val oldEnd = parsed(link?.end)
    var start by rememberSaveable(row.id) { mutableStateOf(oldStart?.toLocalTime()?.toString() ?: "") }
    var end by rememberSaveable(row.id) { mutableStateOf(oldEnd?.toLocalTime()?.toString() ?: "") }
    var endDate by rememberSaveable(row.id) { mutableStateOf(oldEnd?.toLocalDate()?.toString() ?: row.date) }
    var startOffset by rememberSaveable(row.id) { mutableStateOf(oldStart?.offset?.toString() ?: OffsetDateTime.now().offset.toString()) }
    var endOffset by rememberSaveable(row.id) { mutableStateOf(oldEnd?.offset?.toString() ?: OffsetDateTime.now().offset.toString()) }
    var error by rememberSaveable(row.id) { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<Pair<String,String>?>(null) }
    val pickEnd = rememberDatePicker(endDate) { endDate = it }
    Dialog(onDismissRequest = { if (!vm.busy) close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().fillMaxHeight(.94f).imePadding().padding(8.dp), shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("1セットの実時刻", style = MaterialTheme.typography.titleLarge)
                Text("${row.date} · ${Exercises.get(row.exerciseId).name}\n${row.summary()}")
                Text("休憩を含まない実際の開始・終了を入力してください。わからない場合は送信せず閉じてください。")
                TextButton(onClick = {
                    val t = runCatching { LocalTime.parse(start) }.getOrDefault(LocalTime.NOON)
                    android.app.TimePickerDialog(context, { _, h, m -> start = LocalTime.of(h,m,t.second).toString() }, t.hour,t.minute,true).show()
                }, enabled = !vm.busy) { Text("開始時刻を選ぶ（秒は下欄で調整）") }
                OutlinedTextField(start,{ start=it },label={ Text("開始 HH:mm:ss（${row.date}）") },singleLine=true,enabled=!vm.busy)
                TextButton(onClick=pickEnd,enabled=!vm.busy) { Text("終了日 $endDate ▾") }
                TextButton(onClick = {
                    val t = runCatching { LocalTime.parse(end) }.getOrDefault(LocalTime.NOON)
                    android.app.TimePickerDialog(context, { _, h, m -> end = LocalTime.of(h,m,t.second).toString() }, t.hour,t.minute,true).show()
                }, enabled = !vm.busy) { Text("終了時刻を選ぶ（秒は下欄で調整）") }
                OutlinedTextField(end,{ end=it },label={ Text("終了 HH:mm:ss") },singleLine=true,enabled=!vm.busy)
                Text("UTC差は実施当時の値を確認してください。初期値は現在の端末の値です。夏時間・旅行・日付またぎでは開始と終了で異なることがあります。")
                OutlinedTextField(startOffset,{startOffset=it},label={Text("開始UTC差（例 +09:00、UTCはZ）")},singleLine=true,enabled=!vm.busy)
                OutlinedTextField(endOffset,{endOffset=it},label={Text("終了UTC差")},singleLine=true,enabled=!vm.busy)
                error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
                Button(onClick={
                    try {
                        val a=OffsetDateTime.of(LocalDate.parse(row.date),LocalTime.parse(start),ZoneOffset.of(startOffset)).toString()
                        val b=OffsetDateTime.of(LocalDate.parse(endDate),LocalTime.parse(end),ZoneOffset.of(endOffset)).toString()
                        HealthMapping.times(row,a,b); preview=a to b; error=null
                    } catch (_: Exception) { error="時刻・UTC差・実施日を確認してください。未来や24時間超は不可。時間種目は記録秒数と一致が必要です。" }
                },enabled=!vm.busy) { Text("送信内容を確認") }
                TextButton(onClick=close,enabled=!vm.busy) { Text("キャンセル") }
            }
        }
    }
    preview?.let { (a,b) ->
        val segment=HealthMapping.segmentType(row)
        AlertDialog(onDismissRequest={if(!vm.busy)preview=null},title={Text("この1件をHealth Connectへ送信？")},
            text={Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("ExerciseSessionRecord\n${Exercises.get(row.exerciseId).name}（1セット）\n開始 $a\n終了 $b\n運動分類: ${HealthMapping.sessionLabel(row)}\nexerciseType = ${HealthMapping.sessionType(row)}")
                Text(if(segment==null) "segmentなし（対応種目なし）。回数は送信しません。" else "ExerciseSegment type=$segment\n回数: ${if(row.perSide || row.reps==null) "未指定（0）" else row.reps}")
                Text("重量・自重区分・左右・アップ区分は送信しません。出所: ${context.applicationInfo.loadLabel(context.packageManager)} / ${context.packageName}。手動入力として保存します。")
                Text("同じ対応IDで更新します。許可されなくてもローカル記録は残ります。")
            }},confirmButton={TextButton(onClick={vm.sendHealth(row.id,a,b){preview=null;close()}},enabled=!vm.busy && vm.healthGranted){Text("この内容で送信")}},
            dismissButton={TextButton(onClick={preview=null},enabled=!vm.busy){Text("戻る")}})
    }
}
