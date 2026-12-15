package jp.co.deltana.hitoset.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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

data class ExerciseDraft(val id: String, val name: String)

private val ExerciseDraftSaver: Saver<ExerciseDraft?, Any> = listSaver<ExerciseDraft?, String>(
    save = { draft -> draft?.let { listOf(it.id, it.name) }.orEmpty() },
    restore = { if (it.size == 2) ExerciseDraft(it[0], it[1]) else null }
)

private data class OpenDay(val date: LocalDate, val openedOn: LocalDate)

private val OpenDaySaver: Saver<OpenDay?, Any> = listSaver<OpenDay?, String>(
    save = { open -> open?.let { listOf(it.date.toString(), it.openedOn.toString()) }.orEmpty() },
    restore = {
        if (it.size == 2) OpenDay(LocalDate.parse(it[0]), LocalDate.parse(it[1])) else null
    }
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

    data class Day(val date: LocalDate) : Screen {
        override val key get() = keyOf(date)
        override val showsBottomTabs get() = false
        override val isRecordScreen get() = true

        companion object {
            fun keyOf(date: LocalDate) = "day-$date"
        }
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
    var day by rememberSaveable(stateSaver = OpenDaySaver) { mutableStateOf<OpenDay?>(null) }
    var progressId by rememberSaveable { mutableStateOf<String?>(null) }
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    var exerciseDraft by rememberSaveable(stateSaver = ExerciseDraftSaver) {
        mutableStateOf<ExerciseDraft?>(null)
    }
    var editingSet by rememberSaveable { mutableStateOf<String?>(null) }
    var pickingFrom by rememberSaveable(stateSaver = NullableLocalDateSaver) {
        mutableStateOf<LocalDate?>(null)
    }

    // The progress of an exercise is a page of its own above whichever screen opened it; it waits for the exercises to load.
    val progressExercise = progressId?.let(vm.catalog::get)
    val shownDay = day
    val screen = when {
        progressExercise != null -> Screen.Progress(progressExercise)
        settings -> Screen.Settings
        shownDay != null -> Screen.Day(shownDay.date)
        tab == Tab.RECORD -> Screen.Today
        else -> Screen.History
    }

    val screens = rememberSaveableStateHolder()
    val closeProgress = {
        progressId?.let { screens.removeState(Screen.Progress.keyOf(it)) }
        progressId = null
    }
    val closeDay = {
        day?.let { screens.removeState(Screen.Day.keyOf(it.date)) }
        day = null
    }
    fun openDay(date: LocalDate) {
        if (date == today) {
            closeDay()
            tab = Tab.RECORD
        } else {
            if (day?.date != date) closeDay()
            day = OpenDay(date, openedOn = today)
        }
    }
    var previousToday by rememberSaveable(stateSaver = LocalDateSaver) { mutableStateOf(today) }
    LaunchedEffect(today) {
        if (previousToday != today) {
            val prevSelected = vm.selected[previousToday]
            if (prevSelected != null && vm.selected[today] == null) vm.select(today, prevSelected)
            previousToday = today
        }
        day?.let {
            if (it.openedOn != today) {
                pickerOpen = false
                if (pickingFrom == it.date) pickingFrom = null
                closeDay()
            }
        }
    }

    BackHandler(settings) { settings = false }
    BackHandler(day != null) { closeDay() }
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
        if (vm.ready && vm.rows.isEmpty() && vm.offerPicker()) pickerOpen = true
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
                    onCloseDay = { closeDay() },
                    onOpenSettings = { settings = true },
                    onPickDay = { pickingFrom = it }
                )
            },
            bottomBar = {
                // Settings, progress and another day are pages with their own way back, so the tabs step aside.
                if (screen.showsBottomTabs) {
                    WorkoutBottomBar(
                        selectedTab = tab,
                        onSelectTab = { tab = it }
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
                        // Switching dates before the selection is copied would reset the open values sheet.
                        today = previousToday,
                        snack = snack,
                        onPickOther = { pickerOpen = true },
                        onEditSet = { editingSet = it.id },
                        onOpenDay = { openDay(it) },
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
            pickingFrom = pickingFrom,
            pickerDate = if (pickerOpen) shownDay?.date ?: today else null,
            exerciseDraft = exerciseDraft,
            editingSetId = editingSet,
            onDismissPickingDay = { pickingFrom = null },
            onPickDay = { picked ->
                pickingFrom = null
                openDay(picked)
            },
            onDismissPicker = { pickerOpen = false },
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
    onPickDay: (LocalDate) -> Unit
) {
    TopAppBar(
        scrollBehavior = scrollBehavior,
        title = {
            if (screen is Screen.Day) {
                DateTitle(screen.date, enabled = ready) { onPickDay(screen.date) }
            } else {
                val title = when (screen) {
                    is Screen.Progress -> screen.exercise.label()
                    Screen.Settings -> stringResource(R.string.settings)
                    Screen.Today -> stringResource(R.string.today_records)
                    else -> stringResource(R.string.tab_history)
                }
                Text(
                    title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() }
                )
            }
        },
        navigationIcon = {
            when (screen) {
                is Screen.Progress -> BackButton(R.string.back, onCloseProgress)
                Screen.Settings -> BackButton(R.string.settings_back, onCloseSettings)
                is Screen.Day -> BackButton(R.string.back, onCloseDay)
                Screen.Today, Screen.History -> {}
            }
        },
        actions = {
            when (screen) {
                is Screen.Progress, Screen.Settings, is Screen.Day, Screen.History -> {}

                Screen.Today -> {
                    TodayDate(today, enabled = ready) { onPickDay(today) }
                    BarAction(R.drawable.ic_settings, R.string.settings, onClick = onOpenSettings)
                }
            }
        }
    )
}

@Composable
private fun TodayDate(today: LocalDate, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(
                enabled = enabled,
                onClickLabel = stringResource(R.string.change_date),
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painterResource(R.drawable.ic_calendar),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(8.dp))
        Text(dateText(today), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun DateTitle(date: LocalDate, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(
                enabled = enabled,
                onClickLabel = stringResource(R.string.change_date),
                role = Role.Button,
                onClick = onClick
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            dateText(date, weekday = true),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).semantics { heading() }
        )
        Icon(
            painterResource(R.drawable.ic_expand),
            contentDescription = null,
            modifier = Modifier.padding(start = 4.dp)
        )
    }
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
    onPickOther: () -> Unit,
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
                onPickOther = onPickOther,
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

        is Screen.Day -> RecordFor(screen.date)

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
    pickingFrom: LocalDate?,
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
    pickingFrom?.let { initial ->
        DayPickerDialog(initial, onPick = onPickDay, onDismiss = onDismissPickingDay)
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
    val currentPickerDate by rememberUpdatedState(pickerDate)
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
                        currentPickerDate?.let { date ->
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

@Composable
private fun BarAction(@DrawableRes icon: Int, @StringRes label: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(painterResource(icon), contentDescription = stringResource(label))
    }
}
