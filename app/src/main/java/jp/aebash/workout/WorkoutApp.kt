package jp.aebash.workout

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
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

private enum class Tab(@StringRes val label: Int, @DrawableRes val icon: Int) {
    RECORD(R.string.tab_record, R.drawable.ic_record),
    HISTORY(R.string.tab_history, R.drawable.ic_history)
}

// What fills the window between the bars. Each has a key, so it keeps its own scroll position while another is shown.
private sealed interface Screen {
    val key: String

    data class Progress(val exercise: Exercise) : Screen {
        override val key get() = "progress-${exercise.id}"
    }

    data object Settings : Screen {
        override val key = "settings"
    }

    data object Today : Screen {
        override val key = "record"
    }

    data class Day(val day: OpenDay) : Screen {
        override val key get() = "day-${day.date}"
    }

    data object History : Screen {
        override val key = "history"
    }
}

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
    var today by remember { mutableStateOf(localToday()) }
    LaunchedEffect(Unit) {
        while (true) {
            today = localToday()
            delay(1000)
        }
    }
    var tab by rememberSaveable { mutableStateOf(Tab.RECORD) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var openDay by rememberSaveable { mutableStateOf<OpenDay?>(null) }
    var progressId by rememberSaveable { mutableStateOf<String?>(null) }
    // The day the exercise being picked will be recorded on; null while the picker is closed.
    var pickerDate by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var exerciseDraft by rememberSaveable { mutableStateOf<ExerciseDraft?>(null) }
    var editingSet by rememberSaveable { mutableStateOf<String?>(null) }

    // The progress of an exercise is a page of its own above whichever screen opened it; it waits for the exercises to load.
    val progressOf = progressId?.let(vm.catalog::get)
    val detail = openDay.takeIf { tab == Tab.HISTORY && !settings }
    val screen = when {
        progressOf != null -> Screen.Progress(progressOf)
        settings -> Screen.Settings
        tab == Tab.RECORD -> Screen.Today
        detail != null -> Screen.Day(detail)
        else -> Screen.History
    }
    BackHandler(settings) { settings = false }
    BackHandler(detail != null) { openDay = null }
    // The record tab is where the app starts, so it is also the last screen before Back leaves the app.
    BackHandler(screen == Screen.History) { tab = Tab.RECORD }
    // Last, so it is handled first: the progress page sits above the screen it was opened from.
    BackHandler(progressOf != null) { progressId = null }

    val snack = remember { SnackbarHostState() }
    val resources = LocalResources.current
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
    // With nothing recorded yet there is nothing to choose from on the record screen, so the picker opens by itself, once.
    LaunchedEffect(vm.ready) {
        if (vm.ready && vm.rows.isEmpty() && vm.offerPicker()) pickerDate = today
    }
    val export = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { it?.let(vm::export) }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(vm::previewImport)
    }
    var pickingDay by rememberSaveable { mutableStateOf(false) }

    val screens = rememberSaveableStateHolder()
    val topBarScroll = TopAppBarDefaults.pinnedScrollBehavior()
    // Dates on every screen leave out the year by the same today the app keeps current.
    CompositionLocalProvider(LocalToday provides today) {
        Scaffold(
            modifier = Modifier.nestedScroll(topBarScroll.nestedScrollConnection),
            topBar = {
                TopAppBar(
                    scrollBehavior = topBarScroll,
                    title = {
                        val title = when (screen) {
                            is Screen.Progress -> screen.exercise.label()
                            Screen.Settings -> stringResource(R.string.settings)
                            Screen.Today -> stringResource(R.string.today_records)
                            is Screen.Day -> dateText(screen.day.date, weekday = true)
                            Screen.History -> stringResource(R.string.tab_history)
                        }
                        Text(
                            title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { heading() }
                        )
                    },
                    navigationIcon = {
                        when (screen) {
                            is Screen.Progress -> BackButton(R.string.back) { progressId = null }

                            Screen.Settings -> BackButton(R.string.settings_back) {
                                settings = false
                            }

                            is Screen.Day -> BackButton(R.string.history_back) { openDay = null }

                            Screen.Today, Screen.History -> {}
                        }
                    },
                    actions = {
                        when (screen) {
                            is Screen.Progress, Screen.Settings -> {}

                            Screen.Today -> {
                                Text(dateText(today), style = MaterialTheme.typography.titleMedium)
                                BarAction(R.drawable.ic_settings, R.string.settings) {
                                    settings = true
                                }
                            }

                            is Screen.Day -> {
                                val editing = screen.day.editing
                                BarAction(
                                    if (editing) R.drawable.ic_check else R.drawable.ic_edit,
                                    if (editing) R.string.done else R.string.edit_day
                                ) { openDay = screen.day.copy(editing = !editing) }
                            }

                            // Opening a day by date is secondary to browsing, so it stays a bar action rather than a FAB.
                            Screen.History ->
                                BarAction(
                                    R.drawable.ic_calendar,
                                    R.string.pick_date,
                                    enabled = vm.ready
                                ) { pickingDay = true }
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
                    if (screen !is Screen.Progress && screen != Screen.Settings) {
                        NavigationBar {
                            Tab.entries.forEach { t ->
                                NavigationBarItem(
                                    selected = tab == t,
                                    onClick = {
                                        // Pressing history again leaves the open day, like any tab returning to its top.
                                        if (t == Tab.RECORD || tab == Tab.HISTORY) openDay = null
                                        tab = t
                                    },
                                    icon = {
                                        Icon(painterResource(t.icon), contentDescription = null)
                                    },
                                    label = { Text(stringResource(t.label)) }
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
                Modifier.fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding()
                    .widthIn(max = 640.dp)
            ) {
                if (!vm.ready) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(stringResource(R.string.loading_records), gutter)
                }
                if (vm.isBackupRunning) LinearProgressIndicator(Modifier.fillMaxWidth())
                val body = Modifier.weight(1f).then(gutter)

                @Composable fun Record(date: LocalDate) {
                    if (vm.ready) {
                        RecordScreen(
                            vm,
                            date,
                            onPickOther = { pickerDate = date },
                            onEdit = { editingSet = it.id },
                            onProgress = { progressId = it },
                            modifier = body
                        )
                    }
                }
                screens.SaveableStateProvider(screen.key) {
                    when (screen) {
                        is Screen.Progress -> ProgressContent(screen.exercise, vm.rows, body)

                        Screen.Settings -> SettingsScreen(
                            enabled = vm.ready && !vm.isBackupRunning,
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

                        Screen.Today -> Record(today)

                        is Screen.Day -> if (screen.day.editing) {
                            Record(screen.day.date)
                        } else {
                            DayContent(
                                vm.rows,
                                vm.catalog,
                                screen.day.date,
                                onProgress = { progressId = it },
                                modifier = body
                            )
                        }

                        Screen.History -> HistoryContent(
                            vm.rows,
                            vm.catalog,
                            onOpenDay = { openDay = OpenDay(it, editing = false) },
                            onOpenExercise = { progressId = it },
                            modifier = body
                        )
                    }
                }
            }
        }
        if (pickingDay) {
            // A day without records opens ready for input; one with records opens for reading like any other.
            DayPickerDialog(
                today,
                onPick = { picked ->
                    pickingDay = false
                    openDay = OpenDay(picked, editing = vm.rows.none { it.date == picked })
                },
                onDismiss = { pickingDay = false }
            )
        }
        pickerDate?.let { date ->
            ExercisePicker(
                vm.exercises,
                onPick = {
                    vm.select(date, it)
                    pickerDate = null
                },
                onClose = { pickerDate = null },
                onAdd = { exerciseDraft = ExerciseDraft("custom-${UUID.randomUUID()}", it) },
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
                used = vm.rows.any { it.exerciseId == id },
                onSave = { e ->
                    vm.saveExercise(e) {
                        exerciseDraft = null
                        // A new exercise made from the picker is the one picked.
                        if (existing == null) {
                            pickerDate?.let { date ->
                                pickerDate = null
                                vm.select(date, e.id)
                            }
                        }
                    }
                },
                onDelete = { vm.deleteExercise(id) { exerciseDraft = null } },
                onClose = { exerciseDraft = null }
            )
        }
        editingSet?.let { id ->
            val s = vm.rows.find { it.id == id }.takeIf { vm.ready }
            val ex = s?.let { vm.catalog[it.exerciseId] }
            if (s != null && ex != null) {
                SetEditor(
                    ex,
                    s,
                    onClose = { editingSet = null },
                    onSave = { vm.save(it, editing = true) { editingSet = null } },
                    onDelete = { vm.delete(s) { editingSet = null } }
                )
            }
        }
        vm.pendingImport?.let { data ->
            RestoreDialog(
                data,
                enabled = !vm.isBackupRunning,
                onConfirm = vm::restore,
                onDismiss = vm::cancelImport
            )
        }
        vm.error?.let { message -> ErrorDialog(message, vm::clearError) }
    }
}

@Composable private fun BackButton(@StringRes label: Int, onBack: () -> Unit) {
    BarAction(R.drawable.ic_back, label, onClick = onBack)
}

@Composable private fun BarAction(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(painterResource(icon), contentDescription = stringResource(label))
    }
}

@Composable private fun RestoreDialog(
    data: BackupData,
    enabled: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val sets = data.sets.size
    val exercises = data.customExercises.size
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pluralStringResource(R.plurals.restore_title, sets, sets)) },
        text = {
            val includes = if (exercises == 0) {
                ""
            } else {
                pluralStringResource(R.plurals.restore_includes_exercises, exercises, exercises)
            }
            Text(includes + stringResource(R.string.restore_body))
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = enabled) {
                Text(stringResource(R.string.restore_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = enabled) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable private fun ErrorDialog(message: UiText, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.error_title)) },
        text = { Text(message.str()) },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        }
    )
}
