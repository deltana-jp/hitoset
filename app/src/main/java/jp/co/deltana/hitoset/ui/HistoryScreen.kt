package jp.co.deltana.hitoset.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import jp.co.deltana.hitoset.R
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.recentExercises

private enum class HistoryMode(@StringRes val label: Int) {
    BY_DAY(R.string.history_by_day),
    BY_EXERCISE(R.string.history_by_exercise)
}

private data class ExerciseSetCount(val exercise: Exercise, val count: Int)

private data class DaySummary(val date: LocalDate, val exercises: List<ExerciseSetCount>)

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
                        ExerciseSetCount(catalog.getValue(id), exerciseSets.size)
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
            val separator = stringResource(R.string.summary_separator)
            val detail = day.exercises.map { (exercise, count) ->
                stringResource(R.string.exercise_count, exercise.label(), count)
            }.joinToString(separator)
            ListCard(dateText(day.date, weekday = true), detail) { onOpen(day.date) }
        }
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
