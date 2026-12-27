package jp.co.deltana.hitoset.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import jp.co.deltana.hitoset.R
import jp.co.deltana.hitoset.model.DayExercise
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.Kind
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.Side
import jp.co.deltana.hitoset.model.durationText
import jp.co.deltana.hitoset.model.loadLabel
import jp.co.deltana.hitoset.model.recentExercises
import jp.co.deltana.hitoset.model.setRuns

private enum class HistoryMode(@StringRes val label: Int) {
    BY_DAY(R.string.history_by_day),
    BY_EXERCISE(R.string.history_by_exercise)
}

private class DaySummary(val date: LocalDate, val exercises: List<DayExercise>)

private data class ExerciseHistoryItem(val exercise: Exercise, val dates: List<LocalDate>)

// Each list keeps its scroll position while the other is shown.
@Composable fun HistoryScreen(
    rows: List<SetRecord>,
    catalog: Map<String, Exercise>,
    onOpenDay: (LocalDate) -> Unit,
    onOpenExercise: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var mode by rememberSaveable(stateSaver = enumSaver(HistoryMode.BY_DAY)) {
        mutableStateOf(HistoryMode.BY_DAY)
    }
    val dayListState = rememberLazyListState()
    val exerciseListState = rememberLazyListState()
    Column(modifier) {
        // One of two views of the same history, so a segmented button rather than filter chips.
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            HistoryMode.entries.forEachIndexed { index, entry ->
                SegmentedButton(
                    selected = mode == entry,
                    onClick = { mode = entry },
                    shape = SegmentedButtonDefaults.itemShape(index, HistoryMode.entries.size)
                ) { Text(stringResource(entry.label)) }
            }
        }
        when (mode) {
            HistoryMode.BY_DAY ->
                DayList(rows, catalog, onOpenDay, Modifier.weight(1f), dayListState)

            HistoryMode.BY_EXERCISE ->
                ExerciseList(rows, catalog, onOpenExercise, Modifier.weight(1f), exerciseListState)
        }
    }
}

@Composable private fun DayList(
    rows: List<SetRecord>,
    catalog: Map<String, Exercise>,
    onOpen: (LocalDate) -> Unit,
    modifier: Modifier,
    state: LazyListState
) {
    val days = remember(rows, catalog) {
        rows.groupBy { it.date }
            .toSortedMap(compareByDescending { it })
            .map { (date, sets) ->
                val exercises = sets.groupBy { it.exerciseId }
                    .map { (id, exerciseSets) ->
                        DayExercise(catalog.getValue(id), exerciseSets)
                    }
                DaySummary(date, exercises)
            }
    }
    LazyColumn(
        modifier.testTag("history"),
        state = state,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 12.dp)
    ) {
        if (days.isEmpty()) emptyItem(R.string.history_empty)
        items(days, key = { it.date.toString() }) { day ->
            DayCard(day) { onOpen(day.date) }
        }
    }
}

@Composable private fun DayCard(day: DaySummary, onClick: () -> Unit) {
    val exerciseCount = day.exercises.size
    val setCount = day.exercises.sumOf { it.sets.size }
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            TitleWithCount(
                title = dateText(day.date, weekday = true),
                titleStyle = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                ),
                count = stringResource(
                    R.string.day_summary,
                    pluralStringResource(R.plurals.exercise_count, exerciseCount, exerciseCount),
                    pluralStringResource(R.plurals.set_count, setCount, setCount)
                )
            )
            day.exercises.forEachIndexed { index, entry ->
                if (index == 0) {
                    Spacer(Modifier.height(10.dp))
                } else {
                    HorizontalDivider(
                        Modifier.padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                }
                ExerciseBlock(entry)
            }
        }
    }
}

@Composable private fun TitleWithCount(title: String, titleStyle: TextStyle, count: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = titleStyle, modifier = Modifier.weight(1f).alignByBaseline())
        // Capped, so large text cannot squeeze the title out of a narrow row.
        Text(
            count,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(max = 144.dp).alignByBaseline()
        )
    }
}

@Composable private fun ExerciseBlock(entry: DayExercise) {
    val exercise = entry.exercise
    val sets = entry.sets
    val runs = remember(sets) { setRuns(sets) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        TitleWithCount(
            title = exercise.label(),
            titleStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
            count = if (exercise.unilateral) {
                val left = sets.count { it.side == Side.LEFT }
                pluralStringResource(
                    R.plurals.both_sides_set_count,
                    sets.size,
                    left,
                    sets.size - left
                )
            } else {
                pluralStringResource(R.plurals.set_count, sets.size, sets.size)
            }
        )
        runs.forEach { SetRunLine(it, exercise.kind) }
    }
}

@Composable private fun SetRunLine(run: List<SetRecord>, kind: Kind) {
    val first = run.first()
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
    Row(
        Modifier.padding(start = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        first.side?.let { SideLabel(it, style, color) }
        FlowRow(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(runText(run, kind), style = style, color = color)
            if (first.warmup) {
                Text(
                    stringResource(R.string.warmup),
                    style = MaterialTheme.typography.labelSmall,
                    color = color
                )
            }
        }
    }
}

// Both labels are laid out, so either side takes the same width and the values line up in any language.
@Composable private fun SideLabel(side: Side, style: TextStyle, color: Color) {
    Box {
        Side.entries.forEach { entry ->
            Text(
                stringResource(entry.label),
                style = style,
                color = color,
                modifier = if (entry == side) {
                    Modifier
                } else {
                    Modifier.alpha(0f).clearAndSetSemantics {}
                }
            )
        }
    }
}

@Composable private fun runText(run: List<SetRecord>, kind: Kind): AnnotatedString {
    if (kind.timed) {
        val times = run.map { durationText((it.seconds ?: 0).toLong()).str() }
        return AnnotatedString(times.joinToString(", "))
    }
    val load = run.first().loadLabel(kind).str()
    val reps = run.map { it.reps ?: 0 }
    val text = pluralStringResource(R.plurals.set_run, reps.sum(), load, reps.joinToString(", "))
    val loadStart = text.indexOf(load)
    val loadStyle = SpanStyle(color = MaterialTheme.colorScheme.onSurface)
    return buildAnnotatedString {
        append(text)
        addStyle(loadStyle, loadStart, loadStart + load.length)
    }
}

@Composable private fun ExerciseList(
    rows: List<SetRecord>,
    catalog: Map<String, Exercise>,
    onOpen: (String) -> Unit,
    modifier: Modifier,
    state: LazyListState
) {
    val items = remember(rows, catalog) {
        val datesByExercise = rows.groupBy({ it.exerciseId }, { it.date })
        recentExercises(rows, catalog, Int.MAX_VALUE).map { exercise ->
            ExerciseHistoryItem(exercise, datesByExercise.getValue(exercise.id).distinct())
        }
    }
    LazyColumn(
        modifier.testTag("exercises"),
        state = state,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 12.dp)
    ) {
        if (items.isEmpty()) emptyItem(R.string.exercises_empty)
        items(items, key = { it.exercise.id }) { item ->
            ListCard(
                title = item.exercise.label(),
                detail = stringResource(
                    R.string.exercise_last,
                    dateText(item.dates.max()),
                    pluralStringResource(R.plurals.count_days, item.dates.size, item.dates.size)
                )
            ) { onOpen(item.exercise.id) }
        }
    }
}

@Composable private fun ListCard(title: String, detail: String, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
