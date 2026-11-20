package jp.aebash.workout

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.delay

// A past day opened from the history; editing is its edit mode.
data class OpenDay(val date: LocalDate, val editing: Boolean) : Serializable

// The exercise being added or renamed; name is what the name field starts from.
data class ExerciseDraft(val id: String, val name: String) : Serializable

/**
 * Record today or browse history by date and exercise. Past days change only in edit mode.
 * Settings sit behind the header.
 */
// The view model takes the Application of the activity it serves, not one a shared default factory keeps.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutApp(
    vm: WorkoutViewModel =
        viewModel { WorkoutViewModel(this[APPLICATION_KEY]!!, saved = createSavedStateHandle()) },
    now: () -> Instant = { Instant.now() }
) {
    // Resolve the current device zone on each poll; an open draft keeps the date it was started on.
    fun localToday() = now().atZone(ZoneId.systemDefault()).toLocalDate()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var historyMode by rememberSaveable { mutableIntStateOf(0) }
    val dayListState = rememberLazyListState()
    val exerciseListState = rememberLazyListState()
    var today by remember { mutableStateOf(localToday()) }
    LaunchedEffect(Unit) {
        while (true) {
            today = localToday()
            delay(1000)
        }
    }
    var settings by rememberSaveable { mutableStateOf(false) }
    var openDay by rememberSaveable { mutableStateOf<OpenDay?>(null) }
    // The day the exercise being picked will be recorded on; null while the picker is closed.
    var pickerDate by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var progressId by rememberSaveable { mutableStateOf<String?>(null) }
    var exerciseDraft by rememberSaveable { mutableStateOf<ExerciseDraft?>(null) }
    var editingSet by rememberSaveable { mutableStateOf<String?>(null) }
    val snack = remember { SnackbarHostState() }
    val resources = LocalContext.current.resources
    // Keyed on the undo too, so a second delete with the same notice still offers its own way back.
    LaunchedEffect(vm.notice, vm.undoable) {
        vm.notice?.let {
            // A delete is offered back for a while; other notices pass quickly.
            val undo = vm.undoable
            val result = snack.showSnackbar(
                it.resolve(resources),
                actionLabel = undo?.let { resources.getString(R.string.undo) },
                duration = if (undo != null) SnackbarDuration.Long else SnackbarDuration.Short
            )
            vm.clearNotice()
            if (result == SnackbarResult.ActionPerformed && undo != null) vm.undoDelete(undo)
        }
    }
    val export =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/json")
        ) { it?.let(vm::export) }
    val restore =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
            it?.let(vm::previewImport)
        }
    // A day without records opens ready for input; one with records opens for reading like any other.
    val pickDay = rememberDatePicker(today) { picked ->
        openDay = OpenDay(picked, editing = vm.rows.none { it.date == picked })
    }
    fun openEditor(s: SetRecord) {
        editingSet = s.id
    }
    // The progress of an exercise is a page of its own above whichever screen opened it; it waits for the exercises to load.
    val progressOf = progressId?.let(vm.catalog::get)
    val detail = openDay.takeIf { tab == 1 && !settings }
    // With nothing recorded yet there is nothing to choose from on the record screen, so the picker opens by itself, once.
    LaunchedEffect(vm.ready) {
        if (vm.ready && vm.rows.isEmpty() && !vm.pickerOffered) {
            vm.pickerOffered = true
            pickerDate = today
        }
    }
    BackHandler(settings) { settings = false }
    BackHandler(detail != null) { openDay = null }
    // The record tab is where the app starts, so it is also the last screen before Back leaves the app.
    BackHandler(tab == 1 && detail == null && !settings) { tab = 0 }
    // Last, so it is handled first: the progress page sits above the screen it was opened from.
    BackHandler(progressOf != null) { progressId = null }
    // Each screen keeps its own scroll position while another is shown in its place.
    val screens = rememberSaveableStateHolder()
    val screen = when {
        progressOf != null -> "progress-${progressOf.id}"
        settings -> "settings"
        tab == 0 -> "record"
        detail != null -> "day-${detail.date}"
        else -> "history"
    }
    val topBarScroll = TopAppBarDefaults.pinnedScrollBehavior()
    // Dates on every screen leave out the year by the same today the app keeps current.
    CompositionLocalProvider(LocalToday provides today) {
        Scaffold(
            modifier = Modifier.nestedScroll(topBarScroll.nestedScrollConnection),
            topBar = {
                TopAppBar(
                    scrollBehavior = topBarScroll,
                    title = {
                        val title = when {
                            progressOf != null -> progressOf.label()
                            settings -> stringResource(R.string.settings)
                            tab == 0 -> stringResource(R.string.today_records)
                            detail != null -> dateText(detail.date, weekday = true)
                            else -> stringResource(R.string.tab_history)
                        }
                        Text(
                            title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { heading() }
                        )
                    },
                    navigationIcon = {
                        val back: Pair<Int, () -> Unit>? = when {
                            progressOf != null -> R.string.back to { progressId = null }
                            settings -> R.string.settings_back to { settings = false }
                            detail != null -> R.string.history_back to { openDay = null }
                            else -> null
                        }
                        back?.let { (label, onBack) ->
                            IconButton(onClick = onBack) {
                                Icon(
                                    painterResource(R.drawable.ic_back),
                                    contentDescription = stringResource(label)
                                )
                            }
                        }
                    },
                    actions = {
                        when {
                            progressOf != null || settings -> {}

                            tab == 0 -> {
                                Text(dateText(today), style = MaterialTheme.typography.titleMedium)
                                IconButton(onClick = {
                                    settings = true
                                }) {
                                    Icon(
                                        painterResource(R.drawable.ic_settings),
                                        contentDescription = stringResource(R.string.settings)
                                    )
                                }
                            }

                            detail != null -> IconButton(onClick = {
                                openDay = detail.copy(editing = !detail.editing)
                            }) {
                                Icon(
                                    painterResource(
                                        if (detail.editing) {
                                            R.drawable.ic_check
                                        } else {
                                            R.drawable.ic_edit
                                        }
                                    ),
                                    contentDescription = stringResource(
                                        if (detail.editing) R.string.done else R.string.edit_day
                                    )
                                )
                            }

                            // Opening a day by date is secondary to browsing, so it stays a bar action rather than a FAB.
                            else -> IconButton(onClick = pickDay, enabled = vm.ready) {
                                Icon(
                                    painterResource(R.drawable.ic_calendar),
                                    contentDescription = stringResource(R.string.pick_date)
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                Column(
                    Modifier.navigationBarsPadding().background(MaterialTheme.colorScheme.surface)
                ) {
                    // Reserve space for notices so they cannot cover the scrollable record controls.
                    SnackbarHost(snack)
                    // Settings and progress are pages with their own way back, so the tabs step aside.
                    if (!settings && progressOf == null) {
                        NavigationBar {
                            listOf(R.string.tab_record, R.string.tab_history).forEachIndexed {
                                    i,
                                    label
                                ->
                                NavigationBarItem(
                                    selected = tab == i,
                                    onClick = {
                                        // Pressing history again leaves the open day, like any tab returning to its top.
                                        if ((i == 1 && tab == 1) || i != 1) {
                                            openDay = null
                                        }
                                        tab = i
                                    },
                                    icon = {
                                        Icon(
                                            painterResource(
                                                if (i == 0) {
                                                    R.drawable.ic_record
                                                } else {
                                                    R.drawable.ic_history
                                                }
                                            ),
                                            contentDescription = null
                                        )
                                    },
                                    label = { Text(stringResource(label)) }
                                )
                            }
                        }
                    }
                }
            }
        ) { padding ->
            // The side margin goes on each screen rather than here, as the settings list draws its rows edge to edge.
            val gutter = Modifier.padding(horizontal = 16.dp)
            Column(
                Modifier.fillMaxSize().padding(
                    padding
                ).consumeWindowInsets(padding).imePadding().widthIn(max = 640.dp)
            ) {
                if (!vm.ready) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(stringResource(R.string.loading_records), gutter)
                }
                if (vm.isBackupRunning) LinearProgressIndicator(Modifier.fillMaxWidth())
                screens.SaveableStateProvider(screen) {
                    when {
                        progressOf != null -> ProgressContent(
                            progressOf,
                            vm.rows,
                            Modifier.weight(1f).then(gutter)
                        )

                        settings -> SettingsScreen(
                            vm.ready && !vm.isBackupRunning,
                            onExport = { export.launch("hitoset-$today.json") },
                            onRestore = {
                                restore.launch(
                                    arrayOf(
                                        "application/json",
                                        "text/plain",
                                        "application/octet-stream"
                                    )
                                )
                            }
                        )

                        tab == 0 -> if (vm.ready) {
                            RecordScreen(
                                vm,
                                today,
                                onPickOther = { pickerDate = today },
                                onEdit = ::openEditor,
                                onProgress = { progressId = it },
                                modifier = Modifier.weight(1f).then(gutter)
                            )
                        }

                        detail?.editing == true -> if (vm.ready) {
                            RecordScreen(
                                vm,
                                detail.date,
                                onPickOther = { pickerDate = detail.date },
                                onEdit = ::openEditor,
                                onProgress = { progressId = it },
                                modifier = Modifier.weight(1f).then(gutter)
                            )
                        }

                        detail != null -> DayContent(
                            vm.rows,
                            vm.catalog,
                            detail.date,
                            empty = stringResource(R.string.empty_day),
                            onProgress = { progressId = it },
                            modifier = Modifier.weight(1f).then(gutter)
                        )

                        else -> {
                            // One of two views of the same history, so a segmented button rather than filter chips.
                            SingleChoiceSegmentedButtonRow(
                                gutter.fillMaxWidth().padding(vertical = 8.dp)
                            ) {
                                val modes =
                                    listOf(R.string.history_by_day, R.string.history_by_exercise)
                                modes.forEachIndexed { index, label ->
                                    SegmentedButton(
                                        selected = historyMode == index,
                                        onClick = { historyMode = index },
                                        shape = SegmentedButtonDefaults.itemShape(index, modes.size)
                                    ) { Text(stringResource(label)) }
                                }
                            }
                            if (historyMode == 0) {
                                HistoryList(
                                    vm.rows,
                                    vm.catalog,
                                    onOpen = { openDay = OpenDay(it, editing = false) },
                                    modifier = Modifier.weight(1f).then(gutter),
                                    state = dayListState
                                )
                            } else {
                                ExerciseList(
                                    vm.rows,
                                    vm.catalog,
                                    onOpen = { progressId = it },
                                    modifier = Modifier.weight(1f).then(gutter),
                                    state = exerciseListState
                                )
                            }
                        }
                    }
                }
            }
        }
        pickerDate?.let { date ->
            ExercisePicker(
                vm.exercises,
                {
                    vm.select(date, it)
                    pickerDate = null
                },
                { pickerDate = null },
                onAdd = { exerciseDraft = ExerciseDraft("custom-" + UUID.randomUUID(), it) },
                onEdit = { exerciseDraft = ExerciseDraft(it.id, it.name) }
            )
        }
        exerciseDraft?.let { (id, name) ->
            val existing = vm.catalog[id]
            ExerciseEditor(
                vm.catalog,
                id,
                existing,
                name,
                vm.rows.any { it.exerciseId == id },
                onSave = { e ->
                    vm.saveExercise(e) {
                        exerciseDraft = null
                        if (existing == null) {
                            pickerDate?.let { date ->
                                pickerDate = null
                                vm.select(date, e.id)
                            }
                        }
                    }
                },
                onDelete = { vm.deleteExercise(id) { exerciseDraft = null } },
                close = { exerciseDraft = null }
            )
        }
        editingSet?.let { id ->
            val existing = vm.rows.find { it.id == id }
            if (vm.ready) {
                existing?.let { s ->
                    vm.catalog[s.exerciseId]?.let { ex ->
                        SetEditor(
                            ex,
                            s,
                            onClose = { editingSet = null },
                            onSave = { vm.save(it, true) { editingSet = null } },
                            onDelete = { vm.delete(s) { editingSet = null } }
                        )
                    }
                }
            }
        }
        vm.pendingImport?.let { data ->
            AlertDialog(
                onDismissRequest = vm::cancelImport,
                title = {
                    Text(
                        pluralStringResource(
                            R.plurals.restore_title,
                            data.sets.size,
                            data.sets.size
                        )
                    )
                },
                text = {
                    Text(
                        (
                            if (data.customExercises.isEmpty()) {
                                ""
                            } else {
                                pluralStringResource(
                                    R.plurals.restore_includes_exercises,
                                    data.customExercises.size,
                                    data.customExercises.size
                                )
                            }
                            ) + stringResource(R.string.restore_body)
                    )
                },
                confirmButton = {
                    TextButton(onClick = vm::restore, enabled = !vm.isBackupRunning) {
                        Text(stringResource(R.string.restore_confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = vm::cancelImport, enabled = !vm.isBackupRunning) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            )
        }
        vm.error?.let { message ->
            AlertDialog(
                onDismissRequest = vm::clearError,
                title = { Text(stringResource(R.string.error_title)) },
                text = { Text(message.str()) },
                confirmButton = {
                    TextButton(onClick = vm::clearError) { Text(stringResource(R.string.close)) }
                }
            )
        }
    }
}
