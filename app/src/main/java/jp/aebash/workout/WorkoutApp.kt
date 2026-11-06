package jp.aebash.workout

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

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
    val resources = LocalContext.current.resources
    LaunchedEffect(vm.notice) { vm.notice?.let { snack.showSnackbar(it.resolve(resources)); vm.clearNotice() } }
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
                            modifier = Modifier.weight(1f).heightIn(min = 56.dp)) { Text(stringResource(R.string.duplicate_previous)) }
                        Button(onClick = {
                            editId = null; draftDate = date; draftExercise = exerciseId; draftId = UUID.randomUUID().toString()
                        }, enabled = vm.ready && !vm.busy, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) { Text(stringResource(R.string.add_set)) }
                    }
                }
                NavigationBar {
                    listOf(R.string.tab_today, R.string.tab_history, R.string.tab_backup).forEachIndexed { i, label ->
                        NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Text(listOf("●", "▤", "↗")[i], fontSize = 22.sp) }, label = { Text(stringResource(label)) })
                    }
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).widthIn(max = 640.dp).padding(horizontal = 20.dp)) {
            Text(stringResource(R.string.app_name), fontSize = 28.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
            if (!vm.ready) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text(stringResource(R.string.loading_records)) }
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
    deleting?.let { s -> AlertDialog(onDismissRequest = { if (!vm.busy) deleting = null }, title = { Text(stringResource(R.string.delete_set_title)) },
        text = { Text(stringResource(R.string.delete_set_body, Exercises.get(s.exerciseId).label(), s.summary().str())) },
        confirmButton = { TextButton(onClick = { vm.delete(s) { deleting = null } }, enabled = !vm.busy) { Text(stringResource(R.string.delete_confirm)) } },
        dismissButton = { TextButton(onClick = { deleting = null }, enabled = !vm.busy) { Text(stringResource(R.string.cancel)) } }) }
    vm.pendingImport?.let { rows -> AlertDialog(onDismissRequest = vm::cancelImport, title = { Text(pluralStringResource(R.plurals.restore_title, rows.size, rows.size)) },
        text = { Text(stringResource(R.string.restore_body)) },
        confirmButton = { TextButton(onClick = vm::restore, enabled = !vm.busy) { Text(stringResource(R.string.restore_confirm)) } },
        dismissButton = { TextButton(onClick = vm::cancelImport, enabled = !vm.busy) { Text(stringResource(R.string.cancel)) } }) }
    vm.error?.let { message -> AlertDialog(onDismissRequest = vm::clearError, title = { Text(stringResource(R.string.error_title)) }, text = { Text(message.str()) }, confirmButton = { TextButton(onClick = vm::clearError) { Text(stringResource(R.string.close)) } }) }
}
