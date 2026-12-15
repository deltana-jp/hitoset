package jp.co.deltana.hitoset.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import jp.co.deltana.hitoset.R
import jp.co.deltana.hitoset.model.DayExercise
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.Side
import jp.co.deltana.hitoset.model.UiText
import jp.co.deltana.hitoset.model.dayExercises
import jp.co.deltana.hitoset.model.recordChoices
import jp.co.deltana.hitoset.model.referenceSetGroups
import jp.co.deltana.hitoset.model.referenceSets
import jp.co.deltana.hitoset.model.sideNumbers
import kotlinx.coroutines.launch

private val BlockShape = RoundedCornerShape(16.dp)

@Composable fun RecordScreen(
    vm: WorkoutViewModel,
    date: LocalDate,
    onPickOther: () -> Unit,
    onEdit: (SetRecord) -> Unit,
    onProgress: (String) -> Unit,
    modifier: Modifier = Modifier,
    snack: SnackbarHostState? = null
) {
    val rows = vm.rows
    val catalog = vm.catalog
    val choices = remember(rows, catalog, date) { recordChoices(rows, catalog, date) }
    val dayRows = remember(rows, date) { rows.filter { it.date == date } }
    val selectedId = vm.selected[date]?.takeIf(catalog::containsKey)
        ?: dayRows.lastOrNull()?.exerciseId
        ?: choices.firstOrNull()?.id
    val showChoices = choices.any { it.id != selectedId }
    val exercise = selectedId?.let(catalog::get)
    val side = exercise?.let { if (it.unilateral) vm.sides[it.id] ?: Side.LEFT else null }
    val sets = remember(dayRows, exercise?.id) { dayRows.filter { it.exerciseId == exercise?.id } }
    val others = remember(dayRows, catalog, exercise?.id) {
        dayExercises(dayRows, date, catalog).filter { it.exercise.id != exercise?.id }
    }
    val reference = remember(rows, exercise?.id, side, date) {
        exercise?.let { referenceSets(rows.filter { r -> r.side == side }, it.id, date) }.orEmpty()
    }

    val listState = rememberLazyListState()
    val newest = remember { BringIntoViewRequester() }
    var previousExerciseId by remember { mutableStateOf(exercise?.id) }
    var previousSetCount by remember { mutableIntStateOf(sets.size) }
    LaunchedEffect(exercise?.id, sets.size) {
        val switched = previousExerciseId != exercise?.id
        val added = !switched && sets.size > previousSetCount
        previousExerciseId = exercise?.id
        previousSetCount = sets.size
        if (exercise == null || !(switched || added)) return@LaunchedEffect
        withFrameNanos {}
        val index = if (!vm.recentCollapsed && showChoices) 2 else 1
        val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
        if (added) {
            if (item == null) listState.scrollToItem(index)
            newest.bringIntoView()
        } else if (item == null || item.offset < 0) {
            listState.animateScrollToItem(index)
        }
    }

    Column(modifier) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                Modifier.fillMaxSize().testTag("records"),
                state = listState,
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "choices-head") {
                    ChoicesHeader(
                        showRecentToggle = showChoices,
                        recentCollapsed = vm.recentCollapsed,
                        onToggleRecent = vm::toggleRecent,
                        onPickOther = onPickOther
                    )
                }
                if (!vm.recentCollapsed && showChoices) {
                    item(key = "choices") {
                        ChoiceGrid(choices, selectedId) { vm.select(date, it) }
                    }
                }
                if (exercise == null) {
                    item(key = "pick") {
                        Button(
                            onClick = onPickOther,
                            modifier = Modifier.fillMaxWidth()
                                .padding(vertical = 16.dp)
                                .heightIn(min = 56.dp)
                        ) { Text(stringResource(R.string.picker_title)) }
                    }
                } else {
                    item(key = exercise.id) {
                        CurrentExercise(
                            exercise = exercise,
                            sets = sets,
                            reference = reference,
                            onProgress = onProgress,
                            onEdit = onEdit,
                            onDelete = { set, onFail -> vm.delete(set, onFail) {} },
                            newest = newest,
                            modifier = Modifier.animateItem()
                        )
                    }
                    items(others, key = { it.exercise.id }) { entry ->
                        LoggedExercise(
                            entry = entry,
                            onSelect = { vm.select(date, entry.exercise.id) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
            if (snack != null) SnackbarHost(snack, Modifier.align(Alignment.BottomCenter))
        }
        if (exercise != null) {
            RecordPanel(
                ex = exercise,
                side = side,
                date = date,
                rows = rows,
                saved = vm.drafts[DraftKey(date, exercise.id, side)],
                recording = vm.recording,
                defaultUnit = systemWeightUnit(),
                onDraftChange = { vm.updateDraft(date, exercise.id, side, it) },
                onSideChange = { vm.chooseSide(exercise.id, it) },
                onRecord = vm::record
            )
        }
    }
}

@Composable
private fun ChoicesHeader(
    showRecentToggle: Boolean,
    recentCollapsed: Boolean,
    onToggleRecent: () -> Unit,
    onPickOther: () -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (showRecentToggle) {
            IconTextButton(
                icon = if (recentCollapsed) R.drawable.ic_expand else R.drawable.ic_collapse,
                label = stringResource(R.string.recent_exercises),
                onClick = onToggleRecent
            )
        }
        Spacer(Modifier.weight(1f))
        IconTextButton(
            icon = R.drawable.ic_add,
            label = stringResource(R.string.other_exercises),
            onClick = onPickOther
        )
    }
}

@Composable
private fun ChoiceGrid(choices: List<Exercise>, selectedId: String?, onSelect: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { exercise ->
                    ChoiceCard(
                        exercise = exercise,
                        selected = exercise.id == selectedId,
                        onClick = { onSelect(exercise.id) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ChoiceCard(
    exercise: Exercise,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) colors.secondaryContainer else colors.surface,
        border = BorderStroke(1.dp, if (selected) colors.secondary else colors.outlineVariant)
    ) {
        Text(
            exercise.label(),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
        )
    }
}

@Composable
private fun CurrentExercise(
    exercise: Exercise,
    sets: List<SetRecord>,
    reference: List<SetRecord>,
    onProgress: (String) -> Unit,
    onEdit: (SetRecord) -> Unit,
    onDelete: (SetRecord, () -> Unit) -> Unit,
    newest: BringIntoViewRequester,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier.fillMaxWidth(),
        shape = BlockShape,
        color = colors.secondaryContainer,
        border = BorderStroke(1.dp, colors.secondary)
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    exercise.label(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).semantics { heading() }
                )
                ProgressButton(exercise, onProgress)
            }
            if (sets.isNotEmpty()) {
                Text(setCountText(exercise, sets), style = MaterialTheme.typography.bodyMedium)
            }
            if (reference.isNotEmpty()) {
                val groups = remember(reference, exercise.kind) {
                    referenceSetGroups(reference, exercise.kind)
                }
                SetGroups(
                    lead = stringResource(
                        R.string.reference_date,
                        dateText(reference.first().date)
                    ),
                    groups = groups,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, end = 8.dp)
                )
            }
            if (sets.isEmpty()) {
                Text(
                    stringResource(R.string.record_no_sets),
                    Modifier.padding(vertical = 12.dp),
                    color = colors.onSurfaceVariant
                )
            } else {
                HorizontalDivider(
                    Modifier.padding(top = 8.dp, end = 8.dp),
                    color = colors.outlineVariant
                )
                val numbers = sideNumbers(sets)
                sets.forEachIndexed { index, set ->
                    key(set.id) {
                        DeletableSetRow(
                            exercise = exercise,
                            set = set,
                            number = numbers[index],
                            background = colors.secondaryContainer,
                            onEdit = onEdit,
                            onDelete = onDelete,
                            modifier = if (index == sets.lastIndex) {
                                Modifier.bringIntoViewRequester(newest)
                            } else {
                                Modifier
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LoggedExercise(
    entry: DayExercise,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val exercise = entry.exercise
    val lines = remember(entry.sets, exercise) {
        if (exercise.unilateral) {
            Side.entries.mapNotNull { side ->
                entry.sets.filter { it.side == side }.takeIf { it.isNotEmpty() }
                    ?.let { side to referenceSetGroups(it, exercise.kind) }
            }
        } else {
            listOf(null to referenceSetGroups(entry.sets, exercise.kind))
        }
    }
    Surface(
        modifier.fillMaxWidth()
            .clip(BlockShape)
            .clickable(
                onClickLabel = stringResource(R.string.select_exercise_action, exercise.label()),
                onClick = onSelect
            ),
        shape = BlockShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                exercise.label(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            lines.forEach { (side, groups) ->
                SetGroups(
                    lead = side?.let { stringResource(it.label) },
                    groups = groups,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SetGroups(
    lead: String?,
    groups: List<UiText>,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        lead?.let {
            Text(it, style = style, color = color, modifier = Modifier.padding(end = 4.dp))
        }
        groups.forEachIndexed { index, group ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    group.str(),
                    style = style,
                    color = color,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (index < groups.lastIndex) {
                    Text(
                        "·",
                        style = style,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.clearAndSetSemantics {}
                    )
                }
            }
        }
    }
}

@Composable
private fun DeletableSetRow(
    exercise: Exercise,
    set: SetRecord,
    number: Int,
    background: Color,
    onEdit: (SetRecord) -> Unit,
    onDelete: (SetRecord, () -> Unit) -> Unit,
    modifier: Modifier = Modifier
) {
    val swipe = rememberSwipeToDismissBoxState()
    val scope = rememberCoroutineScope()
    val deleteLabel = stringResource(R.string.delete_set_action, exercise.label(), number)
    val colors = MaterialTheme.colorScheme
    SwipeToDismissBox(
        state = swipe,
        modifier = modifier,
        enableDismissFromStartToEnd = false,
        onDismiss = { onDelete(set) { scope.launch { swipe.reset() } } },
        backgroundContent = {
            if (swipe.dismissDirection == SwipeToDismissBoxValue.EndToStart) {
                Box(
                    Modifier.fillMaxSize()
                        .background(colors.errorContainer)
                        .padding(horizontal = 16.dp)
                        .clearAndSetSemantics {},
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Text(
                        stringResource(R.string.delete),
                        color = colors.onErrorContainer,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    ) {
        SetRow(
            exercise,
            set,
            number,
            onEdit,
            Modifier.background(background).semantics {
                customActions = listOf(
                    CustomAccessibilityAction(deleteLabel) {
                        onDelete(set) {}
                        true
                    }
                )
            }
        )
    }
}

@Composable
private fun setCountText(exercise: Exercise, sets: List<SetRecord>): String =
    if (exercise.unilateral) {
        Side.entries.map { side ->
            val count = sets.count { it.side == side }
            stringResource(
                R.string.side_set_count,
                stringResource(side.label),
                pluralStringResource(R.plurals.set_count, count, count)
            )
        }.joinToString(stringResource(R.string.summary_separator))
    } else {
        pluralStringResource(R.plurals.set_count, sets.size, sets.size)
    }
