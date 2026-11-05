package jp.aebash.workout

import android.app.DatePickerDialog
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { HitoTheme { WorkoutApp() } }
    }
}
@Composable fun HitoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = lightColorScheme(
        primary = Color(0xFF365E35), onPrimary = Color.White,
        primaryContainer = Color(0xFFD6EE80), onPrimaryContainer = Color(0xFF172B18),
        background = Color(0xFFF7F8F2), surface = Color(0xFFF7F8F2),
        surfaceVariant = Color(0xFFE9EDE1), onSurface = Color(0xFF182B28)
    ), content = content)
}
@Composable fun WorkoutApp(vm: WorkoutViewModel = viewModel(), now: () -> Instant = { Instant.now() }) {
    // Resolve the current device zone on each poll; keep draftDate/historyDate independent.
    fun localToday() = now().atZone(ZoneId.systemDefault()).toLocalDate().toString()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var today by remember { mutableStateOf(localToday()) }
    LaunchedEffect(Unit) { while (true) { today = localToday(); delay(1000) } }
    var historyDate by rememberSaveable { mutableStateOf(today) }
    val date = if (tab == 0) today else historyDate
    var exerciseId by rememberSaveable { mutableStateOf("bench-press") }
    var healthPanel by rememberSaveable { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf(false) }
    var draftId by rememberSaveable { mutableStateOf<String?>(null) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var draftDate by rememberSaveable { mutableStateOf(today) }
    var draftExercise by rememberSaveable { mutableStateOf(exerciseId) }
    var deleting by remember { mutableStateOf<SetRecord?>(null) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(vm.notice) { vm.notice?.let { snack.showSnackbar(it); vm.clearNotice() } }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(vm::export) }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::previewImport) }
    val onDate = rememberDatePicker(historyDate) { historyDate = it }
    val selected = Exercises.get(exerciseId)
    val day = vm.rows.filter { it.date == date }
    val previous = vm.rows.firstOrNull { it.exerciseId == exerciseId && it.date <= date }
        ?.let { first -> vm.rows.filter { it.exerciseId == exerciseId && it.date == first.date }.maxByOrNull { it.position } }
    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            Column(Modifier.navigationBarsPadding().background(MaterialTheme.colorScheme.surface)) {
                if (tab != 2) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { previous?.let { vm.duplicate(it, date) } }, enabled = previous != null && vm.ready && !vm.busy,
                            modifier = Modifier.weight(1f).heightIn(min = 56.dp)) { Text("前セット複製") }
                        Button(onClick = {
                            editId = null; draftDate = date; draftExercise = exerciseId; draftId = UUID.randomUUID().toString()
                        }, enabled = vm.ready && !vm.busy, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) { Text("＋ セット追加") }
                    }
                }
                NavigationBar {
                    listOf("今日", "履歴", "バックアップ").forEachIndexed { i, label ->
                        NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Text(listOf("●", "▤", "↗")[i], fontSize = 22.sp) }, label = { Text(label) })
                    }
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).widthIn(max = 640.dp).padding(horizontal = 20.dp)) {
            Text("ひとセット", fontSize = 28.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
            if (!vm.ready) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("記録を読み込んでいます") }
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (tab == 2) {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("バックアップ", style = MaterialTheme.typography.titleLarge)
                    Text("${vm.rows.size} セットを端末に保存中。ログインや通信はありません。端末の故障やアプリ削除に備えて、定期的に書き出してください。")
                    Button(onClick = { export.launch("hitoset-$today.json") }, enabled = vm.ready && !vm.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("JSONを書き出す") }
                    OutlinedButton(onClick = { restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, enabled = vm.ready && !vm.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("JSONから復元する") }
                    Text("復元は追加方式です。同じID・内容の記録はスキップし、同じIDで内容が違う場合は全件を取り消します。今の記録を上書きしません。")
                    HorizontalDivider()
                    Text("Health Connect", style = MaterialTheme.typography.titleMedium)
                    Text("実際の開始・終了時刻を確認した1セットだけ、端末内Health Connectへ送信できます。編集・削除後はここから反映してください。")
                    Button(onClick = { healthPanel = true }, enabled = vm.ready && !vm.busy) { Text("連携・送信状態を確認") }
                    if (vm.healthLinks.any { it.deleted || it.attempted && vm.rows.find { row -> row.id == it.setId }?.let { row -> !HealthMapping.isSent(row, it) } == true }) Text("Health Connectへの変更／削除反映待ちがあります")
                    Text("ダンベルは片手分のkg、左右は片側の回数として記録します。時間種目は秒で保存します。", style = MaterialTheme.typography.bodySmall)
                }
            } else {
                LazyColumn(Modifier.weight(1f).testTag("records"), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (tab == 0) "今日の記録" else "過去の記録", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    if (tab == 1) TextButton(onClick = onDate) { Text(historyDate) } else Text(today.substring(5).replace('-', '/'))
                }
                if (tab == 1) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        vm.rows.map { it.date }.distinct().forEach { d -> FilterChip(selected = d == historyDate, onClick = { historyDate = d }, label = { Text(d) }) }
                    }
                }
                Card(onClick = { picker = true }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("記録する種目を選択  ▾", style = MaterialTheme.typography.labelMedium)
                        Text(selected.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(previous?.let { "前回 ${it.date} · ${it.summary()}" } ?: "前回の記録なし", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text("${day.size} セット · ${day.map { it.exerciseId }.distinct().size} 種目", modifier = Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
                }
                if (day.isEmpty()) {
                    item {
                        Text("記録がありません", modifier = Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    items(day.asReversed(), key = { it.id }) { s ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).clickable(enabled = !vm.busy) {
                                    editId = s.id; draftDate = s.date; draftExercise = s.exerciseId; draftId = s.id
                                }.heightIn(min = 48.dp).padding(vertical = 4.dp), verticalArrangement = Arrangement.Center) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("${day.indexOf(s) + 1} セット目", style = MaterialTheme.typography.labelSmall)
                                        Text(Exercises.get(s.exerciseId).name + if (s.warmup) " · アップ" else "", style = MaterialTheme.typography.labelLarge,
                                            modifier = Modifier.weight(1f))
                                    }
                                    Text(s.summary(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                }
                                TextButton(onClick = { editId = s.id; draftDate = s.date; draftExercise = s.exerciseId; draftId = s.id }, enabled = !vm.busy) { Text("訂正") }
                                TextButton(onClick = { deleting = s }, enabled = !vm.busy) { Text("削除") }
                            }
                        }
                    }
                }
                }
            }
        }
    }
    if (healthPanel) HealthPanel(vm) { healthPanel = false }
    if (picker) ExercisePicker(exerciseId, recentExercises(vm.rows), { exerciseId = it; picker = false }, { picker = false })
    draftId?.let { id ->
        val existing = editId?.let { key -> vm.rows.find { it.id == key } }
        // Editing waits for Room after recreation; never turn a missing edit into a new record.
        if (vm.ready) SetEditor(id, draftDate, draftExercise, existing, vm.busy, editId != null,
            onClose = { if (!vm.busy) draftId = null },
            onSave = { vm.save(it, editId != null) { draftId = null } })
    }
    deleting?.let { s -> AlertDialog(onDismissRequest = { if (!vm.busy) deleting = null }, title = { Text("このセットを削除？") },
        text = { Text("${Exercises.get(s.exerciseId).name}\n${s.summary()}\n削除は元に戻せません。Health Connectに送信済みの場合、バックアップ→連携・送信状態から削除を反映してください。") },
        confirmButton = { TextButton(onClick = { vm.delete(s) { deleting = null } }, enabled = !vm.busy) { Text("削除する") } },
        dismissButton = { TextButton(onClick = { deleting = null }, enabled = !vm.busy) { Text("キャンセル") } }) }
    vm.pendingImport?.let { rows -> AlertDialog(onDismissRequest = vm::cancelImport, title = { Text("${rows.size}件のバックアップを復元？") },
        text = { Text("記録を追加します。重複はスキップします。同じIDで内容が違う場合、復元をすべて中止します。") },
        confirmButton = { TextButton(onClick = vm::restore, enabled = !vm.busy) { Text("復元する") } },
        dismissButton = { TextButton(onClick = vm::cancelImport, enabled = !vm.busy) { Text("キャンセル") } }) }
    vm.error?.let { message -> AlertDialog(onDismissRequest = vm::clearError, title = { Text("処理を確認してください") }, text = { Text(message) }, confirmButton = { TextButton(onClick = vm::clearError) { Text("閉じる") } }) }
}

@Composable fun rememberDatePicker(value: String, onChange: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    return {
        val d = LocalDate.parse(value)
        DatePickerDialog(context, { _, y, m, day -> onChange(LocalDate.of(y, m + 1, day).toString()) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
    }
}
@Composable fun ExercisePicker(selected: String, recent: List<Exercise>, onPick: (String) -> Unit, close: () -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    // Recorded exercises come first while browsing; a search covers all 26 without duplicates.
    val showRecent = search.isBlank() && recent.isNotEmpty()
    AlertDialog(onDismissRequest = close, title = { Text("種目を選ぶ") }, text = {
        Column {
            OutlinedTextField(search, { search = it }, label = { Text("種目名で検索") }, singleLine = true)
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                if (showRecent) {
                    item { PickerHeading("最近つかった種目") }
                    items(recent, key = { "recent-${it.id}" }) { e -> ExerciseRow(e, selected, onPick) }
                    item { HorizontalDivider(); PickerHeading("すべての種目") }
                }
                items(Exercises.all.filter { it.name.contains(search, true) || it.group.contains(search) }, key = { it.id }) { e ->
                    ExerciseRow(e, selected, onPick)
                }
            }
        }
    }, confirmButton = { TextButton(onClick = close) { Text("閉じる") } })
}
@Composable private fun PickerHeading(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp))
}
@Composable private fun ExerciseRow(e: Exercise, selected: String, onPick: (String) -> Unit) {
    ListItem(headlineContent = { Text(e.name, fontWeight = if (e.id == selected) FontWeight.Bold else FontWeight.Normal) },
        supportingContent = { Text(e.group) }, modifier = Modifier.clickable { onPick(e.id) })
}

@Composable fun SetEditor(id: String, initialDate: String, exerciseId: String, existing: SetRecord?, busy: Boolean, editing: Boolean,
    onClose: () -> Unit, onSave: (SetRecord) -> Unit) {
    val ex = Exercises.get(exerciseId)
    val timed = ex.kind in listOf("time", "cardio")
    var date by rememberSaveable(id) { mutableStateOf(initialDate) }
    var mode by rememberSaveable(id) { mutableStateOf(existing?.weightMode ?: if (ex.kind == "bodyweight") "bodyweight" else if (timed) "unknown" else "kg") }
    var weight by rememberSaveable(id) { mutableStateOf(existing?.weightGrams?.let(::kgText) ?: "") }
    var reps by rememberSaveable(id) { mutableStateOf(existing?.reps?.toString() ?: "10") }
    var seconds by rememberSaveable(id) { mutableStateOf(existing?.seconds?.toString() ?: if (ex.kind == "cardio") "600" else "30") }
    var side by rememberSaveable(id) { mutableStateOf(existing?.perSide ?: false) }
    var warmup by rememberSaveable(id) { mutableStateOf(existing?.warmup ?: false) }
    var error by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var discard by rememberSaveable(id) { mutableStateOf(false) }
    val datePicker = rememberDatePicker(date) { date = it }
    Dialog(onDismissRequest = { if (!busy) discard = true }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().fillMaxHeight(.94f).imePadding().padding(8.dp), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(20.dp)) {
                Text(if (editing) "セットを訂正" else "セットを追加", style = MaterialTheme.typography.labelLarge)
                Text(ex.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = datePicker, enabled = !busy) { Text("実施日  $date  ▾") }
                    if (timed) {
                        NumberInput("時間（秒）", seconds, { seconds = it }, 30, false, !busy)
                        Text("1分 = 60秒。${seconds.toIntOrNull()?.let { "現在 ${it / 60}分 ${it % 60}秒" } ?: ""}", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("kg" to "kg", "bodyweight" to "自重", "unknown" to "未入力").forEach { (key, label) ->
                                FilterChip(selected = mode == key, onClick = { mode = key }, enabled = !busy, label = { Text(label) })
                            }
                        }
                        if (mode == "kg") NumberInput("重量（kg）", weight, { weight = it }, 2, true, !busy)
                        NumberInput("回数", reps, { reps = it }, 1, false, !busy)
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(side, { side = it }, enabled = !busy); Text("左右それぞれ（片側の回数）") }
                        Text("ダンベルは片手分の重量です。", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(warmup, { warmup = it }, enabled = !busy); Text("ウォームアップ") }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
                Button(onClick = {
                    try {
                        val record = SetRecord(id, Rules.date(date), ex.id, existing?.position ?: 0, mode,
                            if (mode == "kg") Rules.grams(weight) else null,
                            if (timed) null else Rules.positiveInt(reps, 10000, "回数"),
                            if (timed) Rules.positiveInt(seconds, 86400, "秒数") else null, side, warmup)
                        Rules.validate(record); error = null; onSave(record)
                    } catch (e: Exception) { error = e.message ?: "入力を確認してください" }
                }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(if (busy) "保存中…" else "保存する") }
                TextButton(onClick = { discard = true }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("キャンセル") }
            }
        }
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("入力を破棄して閉じる？") },
        text = { Text("保存前の入力は記録されません。") },
        confirmButton = { TextButton(onClick = onClose) { Text("破棄する") } }, dismissButton = { TextButton(onClick = { discard = false }) { Text("入力に戻る") } })
}
@Composable fun NumberInput(label: String, value: String, update: (String) -> Unit, step: Int, decimal: Boolean, enabled: Boolean) {
    Column {
        OutlinedTextField(value, { if (it.length <= 12) update(it) }, label = { Text(label) }, singleLine = true, enabled = enabled,
            keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(), textStyle = MaterialTheme.typography.headlineMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val amount = if (decimal) java.math.BigDecimal("2.5") else step.toBigDecimal()
            listOf(-1, 1).forEach { sign ->
                OutlinedButton(onClick = {
                    val current = value.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO
                    update(current.add(amount.multiply(sign.toBigDecimal())).max(java.math.BigDecimal.ZERO).stripTrailingZeros().toPlainString())
                }, enabled = enabled, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text("${if (sign < 0) "−" else "+"} $amount") }
            }
        }
    }
}
