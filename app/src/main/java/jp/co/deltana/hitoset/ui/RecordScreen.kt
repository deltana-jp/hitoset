package jp.co.deltana.hitoset.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import jp.co.deltana.hitoset.R
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.Side
import jp.co.deltana.hitoset.model.recordChoices
import jp.co.deltana.hitoset.model.referenceSetGroups
import jp.co.deltana.hitoset.model.referenceSets
import jp.co.deltana.hitoset.model.sideNumbers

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
    val sets = remember(dayRows, exercise?.id) {
        exercise?.let { ex -> dayRows.filter { it.exerciseId == ex.id } }.orEmpty()
    }
    val reference = remember(rows, exercise?.id, side, date) {
        exercise?.let { referenceSets(rows.filter { r -> r.side == side }, it.id, date) }.orEmpty()
    }

    val listState = rememberLazyListState()
    // Only a new set brings the list to its end; choosing another exercise leaves the choices where they are.
    var previousExerciseId by remember { mutableStateOf(exercise?.id) }
    var previousSetCount by remember { mutableIntStateOf(sets.size) }
    LaunchedEffect(exercise?.id, sets.size) {
        if (previousExerciseId == exercise?.id && sets.size > previousSetCount) {
            listState.animateScrollToItem(listState.layoutInfo.totalItemsCount - 1)
        }
        previousExerciseId = exercise?.id
        previousSetCount = sets.size
    }

    Column(modifier) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxSize().testTag("records"), state = listState) {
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
                        ChoiceGrid(choices, dayRows, selectedId) { vm.select(date, it) }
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
                    item(key = "header") {
                        ExerciseHeader(exercise, sets, reference, onProgress)
                    }
                    if (sets.isEmpty()) {
                        item(key = "none") {
                            Text(
                                stringResource(R.string.record_no_sets),
                                Modifier.padding(vertical = 12.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    val numbers = sideNumbers(sets)
                    itemsIndexed(sets, key = { _, set -> set.id }) { index, set ->
                        SetRow(exercise, set, numbers[index], onEdit)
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
                defaultUnit = vm.defaultWeightUnit,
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

@Composable private fun ChoiceGrid(
    choices: List<Exercise>,
    dayRows: List<SetRecord>,
    selectedId: String?,
    onSelect: (String) -> Unit
) {
    val counts = remember(dayRows) { dayRows.groupingBy { it.exerciseId }.eachCount() }
    Column(
        Modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        choices.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { exercise ->
                    ChoiceCard(
                        exercise = exercise,
                        setCount = counts[exercise.id] ?: 0,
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
    setCount: Int,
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
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                exercise.label(),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (setCount == 0) {
                    stringResource(R.string.record_no_sets_short)
                } else {
                    pluralStringResource(R.plurals.set_count, setCount, setCount)
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ExerciseHeader(
    exercise: Exercise,
    sets: List<SetRecord>,
    reference: List<SetRecord>,
    onProgress: (String) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                exercise.label(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).semantics { heading() }
            )
            ProgressButton(exercise, onProgress)
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(setCountText(exercise, sets), style = MaterialTheme.typography.bodyMedium)
            if (reference.isNotEmpty()) {
                Text(
                    stringResource(R.string.reference_date, dateText(reference.first().date)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (reference.isNotEmpty()) {
            val groups = remember(reference, exercise.kind) {
                referenceSetGroups(reference, exercise.kind)
            }
            FlowRow(
                modifier = Modifier.padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                groups.forEachIndexed { index, group ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            group.str(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (index < groups.lastIndex) {
                            Text(
                                "·",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.clearAndSetSemantics {}
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider(
            Modifier.padding(top = 8.dp),
            color = MaterialTheme.colorScheme.outlineVariant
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
