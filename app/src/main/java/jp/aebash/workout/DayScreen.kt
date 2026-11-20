package jp.aebash.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate

// One exercise on one day, with what it was last time: the sets of the latest earlier day.
class DayExercise(val exercise: Exercise, val sets: List<SetRecord>, val reference: List<SetRecord>)

// The day's exercises in the order they were first recorded.
fun dayExercises(
    rows: List<SetRecord>,
    date: LocalDate,
    catalog: Map<String, Exercise>
): List<DayExercise> = rows.filter { it.date == date }.groupBy { it.exerciseId }
    .map { (id, sets) ->
        DayExercise(catalog.getValue(id), sets, referenceSets(rows, id, date))
    }
fun referenceSets(rows: List<SetRecord>, exerciseId: String, date: LocalDate): List<SetRecord> {
    val earlier = rows.filter { it.exerciseId == exerciseId && it.date < date }
    val last = earlier.maxOfOrNull { it.date } ?: return emptyList()
    return earlier.filter { it.date == last }
}

// The sets of one day, grouped by exercise, for reading. Changes go through the record screen for that day.
@Composable fun DayContent(
    rows: List<SetRecord>,
    catalog: Map<String, Exercise>,
    date: LocalDate,
    empty: String,
    onProgress: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val day = remember(rows, date, catalog) { dayExercises(rows, date, catalog) }
    LazyColumn(
        modifier.testTag("records"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        if (day.isEmpty()) {
            item {
                Text(
                    empty,
                    modifier = Modifier.padding(vertical = 16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        items(day, key = { it.exercise.id }) { ExerciseCard(it, onProgress) }
    }
}

@Composable private fun ExerciseCard(item: DayExercise, onProgress: (String) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.exercise.label(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                val progressLabel =
                    stringResource(R.string.view_exercise_progress, item.exercise.label())
                TextButton(
                    onClick = { onProgress(item.exercise.id) },
                    modifier = Modifier.semantics { contentDescription = progressLabel }
                ) { Text(stringResource(R.string.progress)) }
            }
            val numbers = sideNumbers(item.sets)
            item.sets.forEachIndexed { i, s ->
                if (i == 0) Spacer(Modifier.height(4.dp))
                HorizontalDivider(
                    Modifier.padding(end = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                SetRow(item.exercise, s, numbers[i], null)
            }
        }
    }
}

// Read-only list of recorded days, newest first.
@Composable fun HistoryList(
    rows: List<SetRecord>,
    catalog: Map<String, Exercise>,
    onOpen: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState()
) {
    val days = remember(rows, catalog) {
        rows.groupBy { it.date }.toSortedMap(compareByDescending { it }).map { (date, sets) ->
            date to
                sets.groupBy {
                    it.exerciseId
                }.map { (id, list) -> catalog.getValue(id) to list.size }
        }
    }
    LazyColumn(
        modifier.testTag("history"),
        state = state,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 12.dp)
    ) {
        if (days.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.history_empty),
                    modifier = Modifier.padding(vertical = 16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        items(days, key = { it.first.toString() }) { (date, exercises) ->
            Card(onClick = { onOpen(date) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        dateText(date, weekday = true),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    val separator = stringResource(R.string.summary_separator)
                    Text(
                        exercises.map { (e, count) ->
                            stringResource(R.string.exercise_count, e.label(), count)
                        }.joinToString(separator),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

// Every exercise that has a record, most recently used first; the way into its progress.
@Composable fun ExerciseList(
    rows: List<SetRecord>,
    catalog: Map<String, Exercise>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState()
) {
    val list = remember(rows, catalog) {
        val dates = rows.groupBy({ it.exerciseId }, { it.date })
        recentExercises(rows, catalog, Int.MAX_VALUE).map { e ->
            e to
                dates.getValue(e.id).distinct()
        }
    }
    LazyColumn(
        modifier.testTag("exercises"),
        state = state,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 12.dp)
    ) {
        if (list.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.exercises_empty),
                    modifier = Modifier.padding(vertical = 16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        items(list, key = { it.first.id }) { (e, dates) ->
            Card(onClick = { onOpen(e.id) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        e.label(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        stringResource(
                            R.string.exercise_last,
                            dateText(dates.max()),
                            pluralStringResource(R.plurals.count_days, dates.size, dates.size)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
