package jp.aebash.workout

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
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
    fun openEditor(s: SetRecord) { editId = s.id; draftDate = s.date; draftExercise = s.exerciseId; draftId = s.id }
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
                BackupScreen(vm, today, onExport = { export.launch("hitoset-$today.json") },
                    onRestore = { restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    onHealthPanel = { healthPanel = true })
            } else {
                RecordListScreen(
                    modifier = Modifier.weight(1f),
                    tab = tab, today = today, historyDate = historyDate, onDate = onDate,
                    onSelectHistoryDate = { historyDate = it }, vm = vm, selected = selected, previous = previous, day = day,
                    onPickExercise = { picker = true }, onEdit = ::openEditor, onDelete = { deleting = it })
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
