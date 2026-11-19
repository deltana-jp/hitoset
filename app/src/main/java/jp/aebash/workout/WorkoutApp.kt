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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

// A past day opened from the history; editing is its edit mode.
data class OpenDay(val date: LocalDate, val editing: Boolean) : java.io.Serializable
// The set being entered: a new one, or an existing one being corrected when editing (then id is that set's).
data class SetEditorTarget(val id: String, val date: LocalDate, val exerciseId: String, val editing: Boolean) : java.io.Serializable
// The exercise being added or renamed; name is what the name field starts from.
data class ExerciseDraft(val id: String, val name: String) : java.io.Serializable

/**
 * Record today or browse history by date and exercise. Past days change only in edit mode.
 * Settings sit behind the header.
 */
// The view model takes the Application of the activity it serves, not one a shared default factory keeps.
@Composable fun WorkoutApp(vm: WorkoutViewModel = viewModel { WorkoutViewModel(this[APPLICATION_KEY]!!) }, now: () -> Instant = { Instant.now() }) {
    // Resolve the current device zone on each poll; an open draft keeps the date it was started on.
    fun localToday() = now().atZone(ZoneId.systemDefault()).toLocalDate()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var historyMode by rememberSaveable { mutableIntStateOf(0) }
    val dayListState = rememberLazyListState()
    val exerciseListState = rememberLazyListState()
    var today by remember { mutableStateOf(localToday()) }
    LaunchedEffect(Unit) { while (true) { today = localToday(); delay(1000) } }
    var settings by rememberSaveable { mutableStateOf(false) }
    var openDay by rememberSaveable { mutableStateOf<OpenDay?>(null) }
    // The day the exercise being picked will be recorded on; null while the picker is closed.
    var pickerDate by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var progressId by rememberSaveable { mutableStateOf<String?>(null) }
    var exerciseDraft by rememberSaveable { mutableStateOf<ExerciseDraft?>(null) }
    var setTarget by rememberSaveable { mutableStateOf<SetEditorTarget?>(null) }
    val snack = remember { SnackbarHostState() }
    val resources = LocalContext.current.resources
    // Keyed on the undo too, so a second delete with the same notice still offers its own way back.
    LaunchedEffect(vm.notice, vm.undoable) {
        vm.notice?.let {
            // A delete is offered back for a while; other notices pass quickly.
            val undo = vm.undoable
            val result = snack.showSnackbar(it.resolve(resources), actionLabel = undo?.let { resources.getString(R.string.undo) },
                duration = if (undo != null) SnackbarDuration.Long else SnackbarDuration.Short)
            vm.clearNotice()
            if (result == SnackbarResult.ActionPerformed && undo != null) vm.undoDelete(undo)
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(vm::export) }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::previewImport) }
    // A day without records opens ready for input; one with records opens for reading like any other.
    val pickDay = rememberDatePicker(today) { picked -> openDay = OpenDay(picked, editing = vm.rows.none { it.date == picked }) }
    fun addSet(exerciseId: String, date: LocalDate) { setTarget = SetEditorTarget(UUID.randomUUID().toString(), date, exerciseId, editing = false) }
    fun openEditor(s: SetRecord) { setTarget = SetEditorTarget(s.id, s.date, s.exerciseId, editing = true) }
    val detail = openDay.takeIf { tab == 1 && !settings }
    // The day new exercises go to from the bottom button: today, or the past day being edited.
    val inputDay = when { settings -> null; tab == 0 -> today; detail?.editing == true -> detail.date; else -> null }
    BackHandler(settings) { settings = false }
    BackHandler(detail != null) { openDay = null }
    // The record tab is where the app starts, so it is also the last screen before Back leaves the app.
    BackHandler(tab == 1 && detail == null && !settings) { tab = 0 }
    Scaffold(
        floatingActionButton = {
            if (inputDay != null && vm.ready) ExtendedFloatingActionButton(onClick = { pickerDate = inputDay }) { Text(stringResource(R.string.add_exercise)) }
        },
        bottomBar = {
            Column(Modifier.navigationBarsPadding().background(MaterialTheme.colorScheme.surface)) {
                // Reserve space for notices so they cannot cover the scrollable record controls.
                SnackbarHost(snack)
                // Settings is a page under the record tab with its own way back, so the tabs step aside.
                if (!settings) NavigationBar {
                    listOf(R.string.tab_record, R.string.tab_history).forEachIndexed { i, label ->
                        NavigationBarItem(selected = tab == i && !settings, onClick = {
                            // Pressing history again leaves the open day, like any tab returning to its top.
                            if (i == 1 && tab == 1 && !settings || i != 1) { openDay = null }
                            settings = false; tab = i
                        }, icon = { Icon(painterResource(if (i == 0) R.drawable.ic_record else R.drawable.ic_history), contentDescription = null) }, label = { Text(stringResource(label)) })
                    }
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).widthIn(max = 640.dp).padding(horizontal = 20.dp).padding(top = 12.dp)) {
            if (!vm.ready) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text(stringResource(R.string.loading_records)) }
            if (vm.isBackupRunning) LinearProgressIndicator(Modifier.fillMaxWidth())
            when {
                settings -> SettingsScreen(vm.ready && !vm.isBackupRunning, onBack = { settings = false }, onExport = { export.launch("hitoset-$today.json") },
                    onRestore = { restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) })
                tab == 0 -> DayContent(vm.rows, vm.catalog, today, editable = true, suggestRecent = true, empty = stringResource(R.string.empty_today),
                    onAdd = { addSet(it, today) }, onDuplicate = { vm.duplicate(it, today) }, onEdit = ::openEditor, onDelete = { vm.delete(it) {} },
                    onProgress = { progressId = it }, modifier = Modifier.weight(1f)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.today_records), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        Text(today.monthDay())
                        TextButton(onClick = { settings = true }) { Text(stringResource(R.string.settings)) }
                    }
                }
                detail != null -> DayContent(vm.rows, vm.catalog, detail.date, editable = detail.editing, suggestRecent = false,
                    empty = stringResource(if (detail.editing) R.string.empty_day_editing else R.string.empty_day),
                    onAdd = { addSet(it, detail.date) }, onDuplicate = { vm.duplicate(it, detail.date) }, onEdit = ::openEditor, onDelete = { vm.delete(it) {} },
                    onProgress = { progressId = it }, modifier = Modifier.weight(1f)) {
                    BackHeader(dayLabel(detail.date), stringResource(R.string.history_back), onBack = { openDay = null }) {
                        TextButton(onClick = { openDay = detail.copy(editing = !detail.editing) }) { Text(stringResource(if (detail.editing) R.string.done else R.string.edit_day)) }
                    }
                }
                else -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf(R.string.history_by_day, R.string.history_by_exercise).forEachIndexed { index, label ->
                            FilterChip(selected = historyMode == index, onClick = { historyMode = index }, label = { Text(stringResource(label)) })
                        }
                        Spacer(Modifier.weight(1f))
                        // Opening a day by date is secondary to browsing, so it stays a header action rather than a FAB.
                        IconButton(onClick = pickDay, enabled = vm.ready) { Icon(painterResource(R.drawable.ic_calendar), contentDescription = stringResource(R.string.pick_date)) }
                    }
                    if (historyMode == 0) HistoryList(vm.rows, vm.catalog, onOpen = { openDay = OpenDay(it, editing = false) }, modifier = Modifier.weight(1f), state = dayListState)
                    else ExerciseList(vm.rows, vm.catalog, onOpen = { progressId = it }, modifier = Modifier.weight(1f), state = exerciseListState)
                }
            }
        }
    }
    pickerDate?.let { date ->
        ExercisePicker(vm.catalog, recentExercises(vm.rows, vm.catalog), { pickerDate = null; addSet(it, date) }, { pickerDate = null },
            onAdd = { exerciseDraft = ExerciseDraft("custom-" + UUID.randomUUID(), it) },
            onEdit = { exerciseDraft = ExerciseDraft(it.id, it.name) })
    }
    exerciseDraft?.let { (id, name) ->
        val existing = vm.catalog[id]
        ExerciseEditor(vm.catalog, id, existing, name, vm.rows.any { it.exerciseId == id },
            // A new exercise is the one about to be recorded, so its first set opens next; an edit returns to the list.
            onSave = { e -> vm.saveExercise(e) {
                exerciseDraft = null
                if (existing == null) pickerDate?.let { date -> pickerDate = null; addSet(e.id, date) }
            } },
            onDelete = { vm.deleteExercise(id) { exerciseDraft = null } },
            close = { exerciseDraft = null })
    }
    // A draft or an open screen restored with the activity waits for the exercises to load.
    progressId?.let(vm.catalog::get)?.let { ProgressScreen(it, vm.rows) { progressId = null } }
    setTarget?.let { draft ->
        val existing = if (draft.editing) vm.rows.find { it.id == draft.id } else null
        // Editing waits for Room after recreation; never turn a missing edit into a new record.
        if (vm.ready) vm.catalog[draft.exerciseId]?.let { ex -> SetEditor(draft.id, draft.date, ex, existing, draft.editing,
            onClose = { setTarget = null },
            onSave = { vm.save(it, draft.editing) { setTarget = null } },
            template = if (draft.editing) null else lastSet(vm.rows, draft.exerciseId, draft.date),
            onDelete = existing?.let { s -> { vm.delete(s) { setTarget = null } } }) }
    }
    vm.pendingImport?.let { data -> AlertDialog(onDismissRequest = vm::cancelImport, title = { Text(pluralStringResource(R.plurals.restore_title, data.sets.size, data.sets.size)) },
        text = { Text((if (data.customExercises.isEmpty()) "" else pluralStringResource(R.plurals.restore_includes_exercises, data.customExercises.size, data.customExercises.size)) + stringResource(R.string.restore_body)) },
        confirmButton = { TextButton(onClick = vm::restore, enabled = !vm.isBackupRunning) { Text(stringResource(R.string.restore_confirm)) } },
        dismissButton = { TextButton(onClick = vm::cancelImport, enabled = !vm.isBackupRunning) { Text(stringResource(R.string.cancel)) } }) }
    vm.error?.let { message -> AlertDialog(onDismissRequest = vm::clearError, title = { Text(stringResource(R.string.error_title)) }, text = { Text(message.str()) }, confirmButton = { TextButton(onClick = vm::clearError) { Text(stringResource(R.string.close)) } }) }
}
