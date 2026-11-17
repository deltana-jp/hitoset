package jp.aebash.workout

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/**
 * Record today or browse history by date and exercise. Past days change only in edit mode.
 * Settings sit behind the header.
 */
@Composable fun WorkoutApp(vm: WorkoutViewModel = viewModel(), now: () -> Instant = { Instant.now() }) {
    // Resolve the current device zone on each poll; an open draft keeps the date it was started on.
    fun localToday() = now().atZone(ZoneId.systemDefault()).toLocalDate().toString()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var historyMode by rememberSaveable { mutableIntStateOf(0) }
    val dayListState = rememberLazyListState()
    val exerciseListState = rememberLazyListState()
    var today by remember { mutableStateOf(localToday()) }
    LaunchedEffect(Unit) { while (true) { today = localToday(); delay(1000) } }
    var settings by rememberSaveable { mutableStateOf(false) }
    var openDay by rememberSaveable { mutableStateOf<String?>(null) }
    var dayEditing by rememberSaveable { mutableStateOf(false) }
    // The day the exercise being picked will be recorded on; null while the picker is closed.
    var pickerDate by rememberSaveable { mutableStateOf<String?>(null) }
    var progressId by rememberSaveable { mutableStateOf<String?>(null) }
    var exerciseDraft by rememberSaveable { mutableStateOf<String?>(null) }
    var exerciseDraftName by rememberSaveable { mutableStateOf("") }
    var draftId by rememberSaveable { mutableStateOf<String?>(null) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var draftDate by rememberSaveable { mutableStateOf(today) }
    var draftExercise by rememberSaveable { mutableStateOf("bench-press") }
    var deleting by remember { mutableStateOf<SetRecord?>(null) }
    val snack = remember { SnackbarHostState() }
    val resources = LocalContext.current.resources
    LaunchedEffect(vm.notice) { vm.notice?.let { snack.showSnackbar(it.resolve(resources)); vm.clearNotice() } }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { if (it != null) vm.export(it) else vm.cancelExport() }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::previewImport) }
    // A day without records opens ready for input; one with records opens for reading like any other.
    val pickDay = rememberDatePicker(today) { picked -> openDay = picked; dayEditing = vm.rows.none { it.date == picked } }
    fun addSet(exerciseId: String, date: String) { editId = null; draftDate = date; draftExercise = exerciseId; draftId = UUID.randomUUID().toString() }
    fun openEditor(s: SetRecord) { editId = s.id; draftDate = s.date; draftExercise = s.exerciseId; draftId = s.id }
    val detail = openDay.takeIf { tab == 1 && !settings }
    // The day new exercises go to from the bottom button: today, or the past day being edited.
    val inputDay = when { settings -> null; tab == 0 -> today; detail != null && dayEditing -> detail; else -> null }
    BackHandler(settings) { settings = false }
    BackHandler(detail != null) { openDay = null; dayEditing = false }
    Scaffold(
        bottomBar = {
            Column(Modifier.navigationBarsPadding().background(MaterialTheme.colorScheme.surface)) {
                // Reserve space for notices so they cannot cover the scrollable record controls.
                SnackbarHost(snack)
                if (inputDay != null) Button(onClick = { pickerDate = inputDay }, enabled = vm.ready && !vm.busy,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 56.dp)) { Text(stringResource(R.string.add_exercise)) }
                NavigationBar {
                    listOf(R.string.tab_record, R.string.tab_history).forEachIndexed { i, label ->
                        NavigationBarItem(selected = tab == i && !settings, onClick = {
                            // Pressing history again leaves the open day, like any tab returning to its top.
                            if (i == 1 && tab == 1 && !settings || i != 1) { openDay = null; dayEditing = false }
                            settings = false; tab = i
                        }, icon = { Icon(painterResource(if (i == 0) R.drawable.ic_record else R.drawable.ic_history), contentDescription = null) }, label = { Text(stringResource(label)) })
                    }
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).widthIn(max = 640.dp).padding(horizontal = 20.dp)) {
            Row(Modifier.padding(top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.app_name), fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (!settings) TextButton(onClick = { settings = true }) { Text(stringResource(R.string.settings)) }
            }
            if (!vm.ready) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text(stringResource(R.string.loading_records)) }
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            when {
                settings -> SettingsScreen(vm, onBack = { settings = false }, onExport = { vm.prepareExport { export.launch("hitoset-$today.json") } },
                    onRestore = { restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) })
                tab == 0 -> DayContent(vm, today, editable = true, suggestRecent = true, empty = stringResource(R.string.empty_today),
                    onAdd = { addSet(it, today) }, onDuplicate = { vm.duplicate(it, today) }, onEdit = ::openEditor, onDelete = { deleting = it },
                    onProgress = { progressId = it }, modifier = Modifier.weight(1f)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.today_records), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        Text(today.substring(5).replace('-', '/'))
                    }
                }
                detail != null -> DayContent(vm, detail, editable = dayEditing, suggestRecent = false,
                    empty = stringResource(if (dayEditing) R.string.empty_day_editing else R.string.empty_day),
                    onAdd = { addSet(it, detail) }, onDuplicate = { vm.duplicate(it, detail) }, onEdit = ::openEditor, onDelete = { deleting = it },
                    onProgress = { progressId = it }, modifier = Modifier.weight(1f)) {
                    TextButton(onClick = { openDay = null; dayEditing = false }, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.history_back)) }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(dayLabel(detail), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        TextButton(onClick = { dayEditing = !dayEditing }, enabled = !vm.busy) { Text(stringResource(if (dayEditing) R.string.done else R.string.edit_day)) }
                    }
                }
                else -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(R.string.history_by_day, R.string.history_by_exercise).forEachIndexed { index, label ->
                            FilterChip(selected = historyMode == index, onClick = { historyMode = index }, label = { Text(stringResource(label)) })
                        }
                    }
                    if (historyMode == 0) HistoryList(vm, onPickDate = pickDay, onOpen = { openDay = it; dayEditing = false }, modifier = Modifier.weight(1f), state = dayListState)
                    else ExerciseList(vm, onOpen = { progressId = it }, modifier = Modifier.weight(1f), state = exerciseListState)
                }
            }
        }
    }
    pickerDate?.let { date ->
        ExercisePicker(recentExercises(vm.rows), { pickerDate = null; addSet(it, date) }, { pickerDate = null },
            onAdd = { exerciseDraftName = it; exerciseDraft = "custom-" + UUID.randomUUID() },
            onEdit = { exerciseDraftName = it.ja; exerciseDraft = it.id })
    }
    exerciseDraft?.let { id ->
        val existing = Exercises.find(id)
        ExerciseEditor(id, existing, exerciseDraftName, vm.rows.any { it.exerciseId == id }, vm.busy,
            // A new exercise is the one about to be recorded, so its first set opens next; an edit returns to the list.
            onSave = { e -> vm.saveExercise(e) {
                exerciseDraft = null
                if (existing == null) pickerDate?.let { date -> pickerDate = null; addSet(e.id, date) }
            } },
            onDelete = { vm.deleteExercise(id) { exerciseDraft = null } },
            close = { exerciseDraft = null })
    }
    progressId?.let { id -> ProgressScreen(Exercises.get(id), vm.rows) { progressId = null } }
    draftId?.let { id ->
        val existing = editId?.let { key -> vm.rows.find { it.id == key } }
        // Editing waits for Room after recreation; never turn a missing edit into a new record.
        if (vm.ready) SetEditor(id, draftDate, draftExercise, existing, vm.busy, editId != null,
            onClose = { if (!vm.busy) draftId = null },
            onSave = { vm.save(it, editId != null) { draftId = null } },
            template = if (editId == null) lastSet(vm.rows, draftExercise, draftDate) else null)
    }
    deleting?.let { s -> AlertDialog(onDismissRequest = { if (!vm.busy) deleting = null }, title = { Text(stringResource(R.string.delete_set_title)) },
        text = { Text(stringResource(R.string.delete_set_body, Exercises.get(s.exerciseId).label(), s.summary().str())) },
        confirmButton = { TextButton(onClick = { vm.delete(s) { deleting = null } }, enabled = !vm.busy) { Text(stringResource(R.string.delete_confirm)) } },
        dismissButton = { TextButton(onClick = { deleting = null }, enabled = !vm.busy) { Text(stringResource(R.string.cancel)) } }) }
    vm.pendingExport?.let { plan -> ExportReview(plan, vm.busy,
        onConfirm = { vm.confirmExport { export.launch("hitoset-$today.json") } }, onClose = vm::cancelExport) }
    vm.pendingImport?.let { data -> AlertDialog(onDismissRequest = vm::cancelImport, title = { Text(pluralStringResource(R.plurals.restore_title, data.sets.size, data.sets.size)) },
        text = { Text((if (data.exercises.isEmpty()) "" else pluralStringResource(R.plurals.restore_includes_exercises, data.exercises.size, data.exercises.size)) + stringResource(R.string.restore_body)) },
        confirmButton = { TextButton(onClick = vm::restore, enabled = !vm.busy) { Text(stringResource(R.string.restore_confirm)) } },
        dismissButton = { TextButton(onClick = vm::cancelImport, enabled = !vm.busy) { Text(stringResource(R.string.cancel)) } }) }
    vm.error?.let { message -> AlertDialog(onDismissRequest = vm::clearError, title = { Text(stringResource(R.string.error_title)) }, text = { Text(message.str()) }, confirmButton = { TextButton(onClick = vm::clearError) { Text(stringResource(R.string.close)) } }) }
}
