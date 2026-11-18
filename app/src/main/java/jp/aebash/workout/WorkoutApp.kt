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
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

// A past day opened from the history; editing is its edit mode.
data class OpenDay(val date: String, val editing: Boolean) : java.io.Serializable
// The set being entered: a new one, or an existing one being corrected when editing (then id is that set's).
data class SetDraft(val id: String, val date: String, val exerciseId: String, val editing: Boolean) : java.io.Serializable
// The exercise being added or renamed; name is what the name field starts from.
data class ExerciseDraft(val id: String, val name: String) : java.io.Serializable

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
    var openDay by rememberSaveable { mutableStateOf<OpenDay?>(null) }
    // The day the exercise being picked will be recorded on; null while the picker is closed.
    var pickerDate by rememberSaveable { mutableStateOf<String?>(null) }
    var progressId by rememberSaveable { mutableStateOf<String?>(null) }
    var exerciseDraft by rememberSaveable { mutableStateOf<ExerciseDraft?>(null) }
    var setDraft by rememberSaveable { mutableStateOf<SetDraft?>(null) }
    val snack = remember { SnackbarHostState() }
    val resources = LocalContext.current.resources
    LaunchedEffect(vm.notice) { vm.notice?.let { snack.showSnackbar(it.resolve(resources)); vm.clearNotice() } }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { if (it != null) vm.export(it) else vm.cancelExport() }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::previewImport) }
    // A day without records opens ready for input; one with records opens for reading like any other.
    val pickDay = rememberDatePicker(today) { picked -> openDay = OpenDay(picked, editing = vm.rows.none { it.date == picked }) }
    fun addSet(exerciseId: String, date: String) { setDraft = SetDraft(UUID.randomUUID().toString(), date, exerciseId, editing = false) }
    fun openEditor(s: SetRecord) { setDraft = SetDraft(s.id, s.date, s.exerciseId, editing = true) }
    val detail = openDay.takeIf { tab == 1 && !settings }
    // The day new exercises go to from the bottom button: today, or the past day being edited.
    val inputDay = when { settings -> null; tab == 0 -> today; detail?.editing == true -> detail.date; else -> null }
    BackHandler(settings) { settings = false }
    BackHandler(detail != null) { openDay = null }
    Scaffold(
        floatingActionButton = {
            // A FAB has no disabled state, so it ignores taps and says so to accessibility while records load or save.
            val canAdd = vm.ready && !vm.busy
            if (inputDay != null) ExtendedFloatingActionButton(onClick = { if (canAdd) pickerDate = inputDay },
                modifier = Modifier.semantics { if (!canAdd) disabled() }) { Text(stringResource(R.string.add_exercise)) }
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
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            when {
                settings -> SettingsScreen(vm, onBack = { settings = false }, onExport = { vm.prepareExport { export.launch("hitoset-$today.json") } },
                    onRestore = { restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) })
                tab == 0 -> DayContent(vm, today, editable = true, suggestRecent = true, empty = stringResource(R.string.empty_today),
                    onAdd = { addSet(it, today) }, onDuplicate = { vm.duplicate(it, today) }, onEdit = ::openEditor, onDelete = { vm.delete(it) {} },
                    onProgress = { progressId = it }, modifier = Modifier.weight(1f)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.today_records), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        Text(today.substring(5).replace('-', '/'))
                        TextButton(onClick = { settings = true }) { Text(stringResource(R.string.settings)) }
                    }
                }
                detail != null -> DayContent(vm, detail.date, editable = detail.editing, suggestRecent = false,
                    empty = stringResource(if (detail.editing) R.string.empty_day_editing else R.string.empty_day),
                    onAdd = { addSet(it, detail.date) }, onDuplicate = { vm.duplicate(it, detail.date) }, onEdit = ::openEditor, onDelete = { vm.delete(it) {} },
                    onProgress = { progressId = it }, modifier = Modifier.weight(1f)) {
                    TextButton(onClick = { openDay = null }, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.history_back)) }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(dayLabel(detail.date), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        TextButton(onClick = { openDay = detail.copy(editing = !detail.editing) }, enabled = !vm.busy) { Text(stringResource(if (detail.editing) R.string.done else R.string.edit_day)) }
                    }
                }
                else -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(R.string.history_by_day, R.string.history_by_exercise).forEachIndexed { index, label ->
                            FilterChip(selected = historyMode == index, onClick = { historyMode = index }, label = { Text(stringResource(label)) })
                        }
                    }
                    if (historyMode == 0) HistoryList(vm, onPickDate = pickDay, onOpen = { openDay = OpenDay(it, editing = false) }, modifier = Modifier.weight(1f), state = dayListState)
                    else ExerciseList(vm, onOpen = { progressId = it }, modifier = Modifier.weight(1f), state = exerciseListState)
                }
            }
        }
    }
    pickerDate?.let { date ->
        ExercisePicker(recentExercises(vm.rows), { pickerDate = null; addSet(it, date) }, { pickerDate = null },
            onAdd = { exerciseDraft = ExerciseDraft("custom-" + UUID.randomUUID(), it) },
            onEdit = { exerciseDraft = ExerciseDraft(it.id, it.name) })
    }
    exerciseDraft?.let { (id, name) ->
        val existing = Exercises.find(id)
        ExerciseEditor(id, existing, name, vm.rows.any { it.exerciseId == id }, vm.busy,
            // A new exercise is the one about to be recorded, so its first set opens next; an edit returns to the list.
            onSave = { e -> vm.saveExercise(e) {
                exerciseDraft = null
                if (existing == null) pickerDate?.let { date -> pickerDate = null; addSet(e.id, date) }
            } },
            onDelete = { vm.deleteExercise(id) { exerciseDraft = null } },
            close = { exerciseDraft = null })
    }
    progressId?.let { id -> ProgressScreen(Exercises.get(id), vm.rows) { progressId = null } }
    setDraft?.let { draft ->
        val existing = if (draft.editing) vm.rows.find { it.id == draft.id } else null
        // Editing waits for Room after recreation; never turn a missing edit into a new record.
        if (vm.ready) SetEditor(draft.id, draft.date, draft.exerciseId, existing, vm.busy, draft.editing,
            onClose = { if (!vm.busy) setDraft = null },
            onSave = { vm.save(it, draft.editing) { setDraft = null } },
            template = if (draft.editing) null else lastSet(vm.rows, draft.exerciseId, draft.date))
    }
    vm.pendingExport?.let { plan -> ExportReview(plan, vm.busy,
        onConfirm = { vm.confirmExport { export.launch("hitoset-$today.json") } }, onClose = vm::cancelExport) }
    vm.pendingImport?.let { data -> AlertDialog(onDismissRequest = vm::cancelImport, title = { Text(pluralStringResource(R.plurals.restore_title, data.sets.size, data.sets.size)) },
        text = { Text((if (data.exercises.isEmpty()) "" else pluralStringResource(R.plurals.restore_includes_exercises, data.exercises.size, data.exercises.size)) + stringResource(R.string.restore_body)) },
        confirmButton = { TextButton(onClick = vm::restore, enabled = !vm.busy) { Text(stringResource(R.string.restore_confirm)) } },
        dismissButton = { TextButton(onClick = vm::cancelImport, enabled = !vm.busy) { Text(stringResource(R.string.cancel)) } }) }
    vm.error?.let { message -> AlertDialog(onDismissRequest = vm::clearError, title = { Text(stringResource(R.string.error_title)) }, text = { Text(message.str()) }, confirmButton = { TextButton(onClick = vm::clearError) { Text(stringResource(R.string.close)) } }) }
}
