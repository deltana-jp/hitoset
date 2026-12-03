package jp.co.deltana.hitoset.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import jp.co.deltana.hitoset.R
import jp.co.deltana.hitoset.data.FirebaseAnalyticsTracker
import jp.co.deltana.hitoset.data.ProgressSource
import jp.co.deltana.hitoset.model.CUSTOM_ID_PREFIX
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.Progress
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.inheritedWeightUnit

data class OpenDay(val date: LocalDate, val editing: Boolean)

data class ExerciseDraft(val id: String, val name: String)

private val OpenDaySaver: Saver<OpenDay?, Any> = listSaver<OpenDay?, Any>(
    save = { day -> day?.let { listOf(it.date.toString(), it.editing) }.orEmpty() },
    restore = {
        if (it.size == 2) OpenDay(LocalDate.parse(it[0] as String), it[1] as Boolean) else null
    }
)

private val ExerciseDraftSaver: Saver<ExerciseDraft?, Any> = listSaver<ExerciseDraft?, String>(
    save = { draft -> draft?.let { listOf(it.id, it.name) }.orEmpty() },
    restore = { if (it.size == 2) ExerciseDraft(it[0], it[1]) else null }
)

private enum class Tab(@StringRes val label: Int, @DrawableRes val icon: Int) {
    RECORD(R.string.tab_record, R.drawable.ic_record),
    HISTORY(R.string.tab_history, R.drawable.ic_history)
}

private val BACKUP_MIME_TYPES = arrayOf(
    "application/json",
    "text/plain",
    "application/octet-stream"
)

// What fills the window between the bars. Each has a key, so it keeps its own scroll position while another is shown.
private sealed interface Screen {
    val key: String
    val showsBottomTabs: Boolean get() = true
    val isRecordScreen: Boolean get() = false

    data class Progress(val exercise: Exercise) : Screen {
        override val key get() = keyOf(exercise.id)
        override val showsBottomTabs get() = false

        companion object {
            fun keyOf(exerciseId: String) = "progress-$exerciseId"
        }
    }

    data object Settings : Screen {
        override val key = "settings"
        override val showsBottomTabs get() = false
    }

    data object Today : Screen {
        override val key = "record"
        override val isRecordScreen get() = true
    }

    data class Day(val day: OpenDay) : Screen {
        override val key get() = "day-${day.date}"
        override val isRecordScreen get() = day.editing
    }

    data object History : Screen {
        override val key = "history"
    }
}

// The view model takes the Application of the activity it serves, not one a shared default factory keeps.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutApp(
    vm: WorkoutViewModel =
        viewModel {
            val app = this[APPLICATION_KEY]!!
            WorkoutViewModel(
                app,
                saved = createSavedStateHandle(),
                analytics = FirebaseAnalyticsTracker(app)
            )
        },
    now: () -> Instant = { Instant.now() }
) {
    // An open draft keeps the date it was started on; today follows midnight, clock and timezone changes.
    val today = rememberToday(now)
    var tab by rememberSaveable(stateSaver = enumSaver(Tab.RECORD)) { mutableStateOf(Tab.RECORD) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var openDay by rememberSaveable(stateSaver = OpenDaySaver) { mutableStateOf<OpenDay?>(null) }
    var progressId by rememberSaveable { mutableStateOf<String?>(null) }
    var pickerDate by rememberSaveable(stateSaver = NullableLocalDateSaver) {
        mutableStateOf<LocalDate?>(null)
    }
    var exerciseDraft by rememberSaveable(stateSaver = ExerciseDraftSaver) {
        mutableStateOf<ExerciseDraft?>(null)
    }
    var editingSet by rememberSaveable { mutableStateOf<String?>(null) }
    var pickingDay by rememberSaveable { mutableStateOf(false) }

    // The progress of an exercise is a page of its own above whichever screen opened it; it waits for the exercises to load.
    val progressExercise = progressId?.let(vm.catalog::get)
    val openHistoryDay = openDay.takeIf { tab == Tab.HISTORY && !settings }
    val screen = when {
        progressExercise != null -> Screen.Progress(progressExercise)
        settings -> Screen.Settings
        tab == Tab.RECORD -> Screen.Today
        openHistoryDay != null -> Screen.Day(openHistoryDay)
        else -> Screen.History
    }

    val screens = rememberSaveableStateHolder()
    val closeProgress = {
        progressId?.let { screens.removeState(Screen.Progress.keyOf(it)) }
        progressId = null
    }

    BackHandler(settings) { settings = false }
    BackHandler(openHistoryDay != null) { openDay = null }
    // The record tab is where the app starts, so it is also the last screen before Back leaves the app.
    BackHandler(screen == Screen.History) { tab = Tab.RECORD }
    // Last, so it is handled first: the progress page sits above the screen it was opened from.
    BackHandler(progressExercise != null, closeProgress)

    val snack = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val noticeScope = screen.key to screen.isRecordScreen
    var previousNoticeScope by remember { mutableStateOf(noticeScope) }
    // Dismiss any pending snackbar when leaving its screen or mode so it does not follow or reset its timer.
    LaunchedEffect(noticeScope) {
        if (previousNoticeScope != noticeScope) {
            previousNoticeScope = noticeScope
            vm.clearNotice()
            snack.currentSnackbarData?.dismiss()
        }
    }
    // Keyed on the undo too, so a second delete with the same notice still offers its own way back.
    LaunchedEffect(vm.notice, vm.undoable) {
        val notice = vm.notice ?: return@LaunchedEffect
        // A delete is offered back for a while; other notices pass quickly.
        val undo = vm.undoable
        val result = snack.showSnackbar(
            notice.resolve(resources),
            actionLabel = undo?.let { resources.getString(R.string.undo) },
            duration = if (undo != null) SnackbarDuration.Long else SnackbarDuration.Short
        )
        vm.clearNotice()
        if (result == SnackbarResult.ActionPerformed && undo != null) vm.undoDelete(undo)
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

    val topBarScroll = key(screen.key) { TopAppBarDefaults.pinnedScrollBehavior() }
    val hostsSnackbarInRecord = vm.ready && screen.isRecordScreen
    CompositionLocalProvider(LocalToday provides today) {
        Scaffold(
            modifier = Modifier.nestedScroll(topBarScroll.nestedScrollConnection),
            snackbarHost = { if (!hostsSnackbarInRecord) SnackbarHost(snack) },
            topBar = {
                WorkoutTopBar(
                    screen = screen,
                    today = today,
                    ready = vm.ready,
                    scrollBehavior = topBarScroll,
                    onCloseProgress = closeProgress,
                    onCloseSettings = { settings = false },
                    onCloseDay = { openDay = null },
                    onOpenSettings = { settings = true },
                    onToggleDayEditing = { day -> openDay = day.copy(editing = !day.editing) },
                    onPickDay = { pickingDay = true }
                )
            },
            bottomBar = {
                // Settings and progress are pages with their own way back, so the tabs step aside.
                if (screen.showsBottomTabs) {
                    WorkoutBottomBar(
                        selectedTab = tab,
                        onSelectTab = { target ->
                            // Pressing history again leaves the open day, like any tab returning to its top.
                            if (target == Tab.RECORD || tab == Tab.HISTORY) openDay = null
                            tab = target
                        }
                    )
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
                    .wrapContentWidth()
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
            ) {
                if (!vm.ready) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(stringResource(R.string.loading_records), gutter)
                }
                if (vm.isBackupRunning) LinearProgressIndicator(Modifier.fillMaxWidth())
                val body = Modifier.weight(1f).then(gutter)
                screens.SaveableStateProvider(screen.key) {
                    WorkoutScreenBody(
                        screen = screen,
                        vm = vm,
                        today = today,
                        snack = snack,
                        onPickOther = { pickerDate = it },
                        onEditSet = { editingSet = it.id },
                        onOpenDay = { openDay = OpenDay(it, editing = false) },
                        onOpenProgress = {
                            val source = when (screen) {
                                Screen.Today -> ProgressSource.RECORD
                                is Screen.Day -> ProgressSource.DAY
                                else -> ProgressSource.HISTORY
                            }
                            vm.openProgress(it, source)
                            progressId = it
                        },
                        onExport = { export.launch("hitoset-$today.json") },
                        onRestore = { restore.launch(BACKUP_MIME_TYPES) },
                        modifier = body
                    )
                }
            }
        }
        WorkoutOverlays(
            vm = vm,
            today = today,
            pickingDay = pickingDay,
            pickerDate = pickerDate,
            exerciseDraft = exerciseDraft,
            editingSetId = editingSet,
            onDismissPickingDay = { pickingDay = false },
            onPickDay = { picked ->
                pickingDay = false
                openDay = OpenDay(picked, editing = vm.rows.none { it.date == picked })
            },
            onDismissPicker = { pickerDate = null },
            onStartExerciseDraft = { exerciseDraft = it },
            onDismissExerciseDraftFor = { id -> if (exerciseDraft?.id == id) exerciseDraft = null },
            onDismissSetEditorFor = { id -> if (editingSet == id) editingSet = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkoutTopBar(
    screen: Screen,
    today: LocalDate,
    ready: Boolean,
    scrollBehavior: TopAppBarScrollBehavior,
    onCloseProgress: () -> Unit,
    onCloseSettings: () -> Unit,
    onCloseDay: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleDayEditing: (OpenDay) -> Unit,
    onPickDay: () -> Unit
) {
    TopAppBar(
        scrollBehavior = scrollBehavior,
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
                is Screen.Progress -> BackButton(R.string.back, onCloseProgress)
                Screen.Settings -> BackButton(R.string.settings_back, onCloseSettings)
                is Screen.Day -> BackButton(R.string.history_back, onCloseDay)
                Screen.Today, Screen.History -> {}
            }
        },
        actions = {
            when (screen) {
                is Screen.Progress, Screen.Settings -> {}

                Screen.Today -> {
                    Text(dateText(today), style = MaterialTheme.typography.titleMedium)
                    BarAction(R.drawable.ic_settings, R.string.settings, onClick = onOpenSettings)
                }

                is Screen.Day -> {
                    val editing = screen.day.editing
                    BarAction(
                        icon = if (editing) R.drawable.ic_check else R.drawable.ic_edit,
                        label = if (editing) R.string.done else R.string.edit_day
                    ) { onToggleDayEditing(screen.day) }
                }

                // Opening a day by date is secondary to browsing, so it stays a bar action rather than a FAB.
                Screen.History -> BarAction(
                    icon = R.drawable.ic_calendar,
                    label = R.string.pick_date,
                    enabled = ready,
                    onClick = onPickDay
                )
            }
        }
    )
}

@Composable
private fun WorkoutBottomBar(selectedTab: Tab, onSelectTab: (Tab) -> Unit) {
    NavigationBar {
        Tab.entries.forEach { destination ->
            NavigationBarItem(
                selected = selectedTab == destination,
                onClick = { onSelectTab(destination) },
                icon = {
                    Icon(painterResource(destination.icon), contentDescription = null)
                },
                label = { Text(stringResource(destination.label)) }
            )
        }
    }
}

@Composable
private fun WorkoutScreenBody(
    screen: Screen,
    vm: WorkoutViewModel,
    today: LocalDate,
    snack: SnackbarHostState,
    onPickOther: (LocalDate) -> Unit,
    onEditSet: (SetRecord) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onOpenProgress: (String) -> Unit,
    onExport: () -> Unit,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier
) {
    @Composable
    fun RecordFor(date: LocalDate) {
        if (vm.ready) {
            RecordScreen(
                vm = vm,
                date = date,
                onPickOther = { onPickOther(date) },
                onEdit = onEditSet,
                onProgress = onOpenProgress,
                modifier = modifier,
                snack = snack
            )
        }
    }

    when (screen) {
        is Screen.Progress -> ProgressScreen(
            ex = screen.exercise,
            rows = vm.rows,
            modifier = modifier
        )

        Screen.Settings -> SettingsScreen(
            enabled = vm.ready && !vm.isBackupRunning,
            onExport = onExport,
            onRestore = onRestore,
            onFeedback = vm::openFeedback,
            onFeedbackAddressCopied = vm::feedbackAddressCopied
        )

        Screen.Today -> RecordFor(today)

        is Screen.Day -> if (screen.day.editing) {
            RecordFor(screen.day.date)
        } else {
            DayScreen(
                rows = vm.rows,
                catalog = vm.catalog,
                date = screen.day.date,
                onProgress = onOpenProgress,
                modifier = modifier
            )
        }

        Screen.History -> HistoryScreen(
            rows = vm.rows,
            catalog = vm.catalog,
            onOpenDay = onOpenDay,
            onOpenExercise = onOpenProgress,
            modifier = modifier
        )
    }
}

@Composable
private fun WorkoutOverlays(
    vm: WorkoutViewModel,
    today: LocalDate,
    pickingDay: Boolean,
    pickerDate: LocalDate?,
    exerciseDraft: ExerciseDraft?,
    editingSetId: String?,
    onDismissPickingDay: () -> Unit,
    onPickDay: (LocalDate) -> Unit,
    onDismissPicker: () -> Unit,
    onStartExerciseDraft: (ExerciseDraft) -> Unit,
    onDismissExerciseDraftFor: (String) -> Unit,
    onDismissSetEditorFor: (String) -> Unit
) {
    if (pickingDay) {
        // A day without records opens ready for input; one with records opens for reading like any other.
        DayPickerDialog(today, onPick = onPickDay, onDismiss = onDismissPickingDay)
    }
    pickerDate?.let { date ->
        ExercisePicker(
            exercises = vm.exercises,
            onPick = {
                vm.select(date, it)
                onDismissPicker()
            },
            onClose = onDismissPicker,
            onAdd = {
                onStartExerciseDraft(ExerciseDraft("$CUSTOM_ID_PREFIX${UUID.randomUUID()}", it))
            },
            onEdit = { onStartExerciseDraft(ExerciseDraft(it.id, it.name)) }
        )
    }
    exerciseDraft?.let { (id, name) ->
        val existing = vm.catalog[id]
        val dismiss = { onDismissExerciseDraftFor(id) }
        ExerciseEditor(
            catalog = vm.catalog,
            id = id,
            existing = existing,
            initialName = name,
            used = vm.rows.any { it.exerciseId == id },
            onSave = { exercise ->
                vm.saveExercise(exercise) {
                    dismiss()
                    // A new exercise made from the picker is the one picked.
                    if (existing == null) {
                        pickerDate?.let { date ->
                            onDismissPicker()
                            vm.select(date, exercise.id)
                        }
                    }
                }
            },
            onDelete = { vm.deleteExercise(id, dismiss) },
            onClose = dismiss,
            busy = vm.editingBusy
        )
    }
    editingSetId?.let { id ->
        val set = vm.rows.find { it.id == id }.takeIf { vm.ready }
        val exercise = set?.let { vm.catalog[it.exerciseId] }
        if (set != null && exercise != null) {
            val dismiss = { onDismissSetEditorFor(id) }
            SetEditor(
                ex = exercise,
                existing = set,
                onClose = dismiss,
                onSave = { vm.save(it, editing = true, done = dismiss) },
                onDelete = { vm.delete(set, done = dismiss) },
                defaultUnit = inheritedWeightUnit(
                    vm.rows,
                    set.exerciseId,
                    set.date,
                    systemWeightUnit()
                ),
                busy = vm.editingBusy
            )
        }
    }
    vm.pendingImport?.let { data ->
        RestoreDialog(
            data = data,
            enabled = !vm.isBackupRunning,
            onConfirm = vm::restore,
            onDismiss = vm::cancelImport
        )
    }
    vm.error?.let { message -> ErrorDialog(message, vm::clearError) }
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
