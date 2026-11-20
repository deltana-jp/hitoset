package jp.aebash.workout

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate

private enum class HistoryMode(@StringRes val label: Int) {
    BY_DAY(R.string.history_by_day),
    BY_EXERCISE(R.string.history_by_exercise)
}

// The history tab: the recorded days, or the recorded exercises. Each list keeps its scroll position while the other
// is shown.
@Composable fun HistoryContent(
    rows: List<SetRecord>,
    catalog: Map<String, Exercise>,
    onOpenDay: (LocalDate) -> Unit,
    onOpenExercise: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var mode by rememberSaveable { mutableStateOf(HistoryMode.BY_DAY) }
    val dayListState = rememberLazyListState()
    val exerciseListState = rememberLazyListState()
    Column(modifier) {
        // One of two views of the same history, so a segmented button rather than filter chips.
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            HistoryMode.entries.forEachIndexed { i, m ->
                SegmentedButton(
                    selected = mode == m,
                    onClick = { mode = m },
                    shape = SegmentedButtonDefaults.itemShape(i, HistoryMode.entries.size)
                ) { Text(stringResource(m.label)) }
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

// The sets of one day, grouped by exercise, for reading. Changes go through the record screen for that day.
@Composable fun DayContent(
    rows: List<SetRecord>,
    catalog: Map<String, Exercise>,
    date: LocalDate,
    onProgress: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val day = remember(rows, date, catalog) { dayExercises(rows, date, catalog) }
    LazyColumn(
        modifier.testTag("records"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        if (day.isEmpty()) emptyItem(R.string.empty_day)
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
                ProgressButton(item.exercise, onProgress)
            }
            Spacer(Modifier.height(4.dp))
            val numbers = sideNumbers(item.sets)
            item.sets.forEachIndexed { i, s ->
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
@Composable private fun DayList(
    rows: List<SetRecord>,
    catalog: Map<String, Exercise>,
    onOpen: (LocalDate) -> Unit,
    modifier: Modifier,
    state: LazyListState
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
        if (days.isEmpty()) emptyItem(R.string.history_empty)
        items(days, key = { it.first.toString() }) { (date, exercises) ->
            val separator = stringResource(R.string.summary_separator)
            ListCard(
                dateText(date, weekday = true),
                exercises.map { (e, count) ->
                    stringResource(R.string.exercise_count, e.label(), count)
                }.joinToString(separator)
            ) { onOpen(date) }
        }
    }
}

// Every exercise that has a record, most recently used first; the way into its progress.
@Composable private fun ExerciseList(
    rows: List<SetRecord>,
    catalog: Map<String, Exercise>,
    onOpen: (String) -> Unit,
    modifier: Modifier,
    state: LazyListState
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
        if (list.isEmpty()) emptyItem(R.string.exercises_empty)
        items(list, key = { it.first.id }) { (e, dates) ->
            ListCard(
                e.label(),
                stringResource(
                    R.string.exercise_last,
                    dateText(dates.max()),
                    pluralStringResource(R.plurals.count_days, dates.size, dates.size)
                )
            ) { onOpen(e.id) }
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

private fun LazyListScope.emptyItem(@StringRes text: Int) = item {
    Text(
        stringResource(text),
        modifier = Modifier.padding(vertical = 16.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
