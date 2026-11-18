package jp.aebash.workout

import android.content.res.Resources
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.TextStyle

// The date with its weekday in the display language, e.g. "2026-10-31（土）" or "2026-10-31 (Sat)".
fun dayLabel(date: LocalDate, res: Resources): String =
    res.getString(R.string.day_label, date.toString(), date.dayOfWeek.getDisplayName(TextStyle.SHORT, res.configuration.locales[0]))
// Month and day, e.g. "10/31", for a date whose year goes without saying.
fun LocalDate.monthDay() = "%02d/%02d".format(monthValue, dayOfMonth)
@Composable @ReadOnlyComposable fun dayLabel(date: LocalDate): String {
    LocalConfiguration.current // recompose on configuration (locale) change
    return dayLabel(date, LocalContext.current.resources)
}

// One exercise on one day, with what it was last time: the sets of the latest earlier day.
class DayExercise(val exercise: Exercise, val sets: List<SetRecord>, val reference: List<SetRecord>)

// The day's exercises in the order they were first recorded.
fun dayExercises(rows: List<SetRecord>, date: LocalDate, catalog: Map<String, Exercise>): List<DayExercise> =
    rows.filter { it.date == date }.groupBy { it.exerciseId }
        .map { (id, sets) -> DayExercise(catalog.getValue(id), sets, referenceSets(rows, id, date)) }
fun referenceSets(rows: List<SetRecord>, exerciseId: String, date: LocalDate): List<SetRecord> {
    val earlier = rows.filter { it.exerciseId == exerciseId && it.date < date }
    val last = earlier.maxOfOrNull { it.date } ?: return emptyList()
    return earlier.filter { it.date == last }
}

/**
 * The sets of one day, grouped by exercise. Used for today (always editable, with recently used exercises
 * offered below) and for a past day opened from the history (editable only while its edit mode is on).
 */
@Composable fun DayContent(
    rows: List<SetRecord>, catalog: Map<String, Exercise>, date: LocalDate, editable: Boolean, suggestRecent: Boolean, empty: String,
    onAdd: (String) -> Unit, onDuplicate: (SetRecord) -> Unit, onEdit: (SetRecord) -> Unit, onDelete: (SetRecord) -> Unit,
    onProgress: (String) -> Unit, modifier: Modifier = Modifier, header: @Composable () -> Unit,
) {
    val day = remember(rows, date, catalog) { dayExercises(rows, date, catalog) }
    val recent = remember(rows, date, suggestRecent, catalog) {
        if (!suggestRecent) emptyList()
        else recentExercises(rows, catalog).filter { e -> day.none { it.exercise.id == e.id } }.map { DayExercise(it, emptyList(), referenceSets(rows, it.id, date)) }
    }
    // The bottom space lets the last card scroll clear of the add-exercise FAB.
    LazyColumn(modifier.testTag("records"), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 88.dp)) {
        item { header() }
        if (day.isEmpty()) item { Text(empty, modifier = Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(day, key = { it.exercise.id }) { ExerciseCard(it, rows, date, editable, onAdd, onDuplicate, onEdit, onDelete, onProgress) }
        if (recent.isNotEmpty()) {
            item { Text(stringResource(R.string.recent_exercises), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp)) }
            items(recent, key = { "recent-${it.exercise.id}" }) { ExerciseCard(it, rows, date, editable, onAdd, onDuplicate, onEdit, onDelete, onProgress) }
        }
    }
}

@Composable private fun ExerciseCard(
    item: DayExercise, rows: List<SetRecord>, date: LocalDate, editable: Boolean,
    onAdd: (String) -> Unit, onDuplicate: (SetRecord) -> Unit, onEdit: (SetRecord) -> Unit, onDelete: (SetRecord) -> Unit, onProgress: (String) -> Unit,
) {
    val recorded = item.sets.isNotEmpty()
    Card(Modifier.fillMaxWidth(), colors = if (recorded) CardDefaults.cardColors() else CardDefaults.outlinedCardColors(),
        border = if (recorded) null else CardDefaults.outlinedCardBorder()) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.exercise.label(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                val progressLabel = stringResource(R.string.view_exercise_progress, item.exercise.label())
                TextButton(onClick = { onProgress(item.exercise.id) }, modifier = Modifier.semantics { contentDescription = progressLabel }) { Text(stringResource(R.string.progress)) }
            }
            if (item.reference.isNotEmpty()) {
                val separator = stringResource(R.string.list_separator)
                val summaries = item.reference.map { it.summary(item.exercise.kind).str() }.joinToString(separator)
                // Month/day is enough within the same year; an older record shows its year so it is not taken for a recent one.
                val last = item.reference.first().date
                Text(stringResource(R.string.reference_sets, if (last.year == date.year) last.monthDay() else last.toString(), summaries),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 8.dp))
            }
            // One line per set: its number, then what was done. In edit mode the whole line opens the set, and a swipe
            // to the left deletes it (offered back on the notice); screen readers get the delete as an action.
            item.sets.forEachIndexed { i, s ->
                if (i == 0) Spacer(Modifier.height(4.dp))
                HorizontalDivider(Modifier.padding(end = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                key(s.id) {
                    if (editable) {
                        // Not the saveable rememberSwipeToDismissBoxState: a card that leaves with its last set would keep
                        // the swiped state, and an undo that brings the set back would restore it and delete the set again.
                        val threshold = SwipeToDismissBoxDefaults.positionalThreshold
                        val swipe = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, threshold) }
                        val deleteLabel = stringResource(R.string.delete_set_action, item.exercise.label(), i + 1)
                        SwipeToDismissBox(swipe, enableDismissFromStartToEnd = false, onDismiss = { onDelete(s) },
                            // Drawn only while a swipe is under way, and silent: screen readers delete through the line's action.
                            backgroundContent = {
                                if (swipe.dismissDirection == SwipeToDismissBoxValue.EndToStart) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 16.dp).clearAndSetSemantics { }, contentAlignment = Alignment.CenterEnd) {
                                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.labelLarge)
                                }
                            }) { SetLine(item, i, s, Modifier.background(CardDefaults.cardColors().containerColor)
                                .semantics { customActions = listOf(CustomAccessibilityAction(deleteLabel) { onDelete(s); true }) }, onEdit) }
                    } else SetLine(item, i, s, Modifier, null)
                }
            }
            if (editable) {
                // Copies the last set of this exercise: today's if there is one, else the last of the previous day.
                val source = lastSet(rows, item.exercise.id, date)
                Row(Modifier.padding(top = 8.dp, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { source?.let(onDuplicate) }, enabled = source != null, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp)) { Text(stringResource(R.string.duplicate_set), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    Button(onClick = { onAdd(item.exercise.id) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text(stringResource(R.string.add_set)) }
                }
            }
        }
    }
}

// A set as one line. onEdit is null where the day is read-only.
@Composable private fun SetLine(item: DayExercise, i: Int, s: SetRecord, modifier: Modifier, onEdit: ((SetRecord) -> Unit)?) {
    val numberLabel = stringResource(R.string.set_number, i + 1)
    val editLabel = stringResource(R.string.edit_set_action, item.exercise.label(), i + 1)
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).then(if (onEdit != null) Modifier.clickable(onClickLabel = editLabel) { onEdit(s) } else Modifier),
        verticalAlignment = Alignment.CenterVertically) {
        Text("${i + 1}", Modifier.width(32.dp).semantics { contentDescription = numberLabel },
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(s.summary(item.exercise.kind).str(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (s.warmup) Text(stringResource(R.string.warmup), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp))
        if (onEdit != null) Icon(painterResource(R.drawable.ic_edit), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp).size(20.dp))
    }
}

// Read-only list of recorded days, newest first.
@Composable fun HistoryList(rows: List<SetRecord>, catalog: Map<String, Exercise>, onOpen: (LocalDate) -> Unit, modifier: Modifier = Modifier, state: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState()) {
    val days = remember(rows, catalog) {
        rows.groupBy { it.date }.toSortedMap(compareByDescending { it }).map { (date, sets) ->
            date to sets.groupBy { it.exerciseId }.map { (id, list) -> catalog.getValue(id) to list.size }
        }
    }
    LazyColumn(modifier.testTag("history"), state = state, verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        if (days.isEmpty()) item { Text(stringResource(R.string.history_empty), modifier = Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(days, key = { it.first.toString() }) { (date, exercises) ->
            Card(onClick = { onOpen(date) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(dayLabel(date), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    val separator = stringResource(R.string.summary_separator)
                    Text(exercises.map { (e, count) -> stringResource(R.string.exercise_count, e.label(), count) }.joinToString(separator),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

// Every exercise that has a record, most recently used first; the way into its progress.
@Composable fun ExerciseList(rows: List<SetRecord>, catalog: Map<String, Exercise>, onOpen: (String) -> Unit, modifier: Modifier = Modifier, state: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState()) {
    val list = remember(rows, catalog) {
        val dates = rows.groupBy({ it.exerciseId }, { it.date })
        recentExercises(rows, catalog, Int.MAX_VALUE).map { e -> e to dates.getValue(e.id).distinct() }
    }
    LazyColumn(modifier.testTag("exercises"), state = state, verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        if (list.isEmpty()) item { Text(stringResource(R.string.exercises_empty), modifier = Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(list, key = { it.first.id }) { (e, dates) ->
            Card(onClick = { onOpen(e.id) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(e.label(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.exercise_last, dates.max().toString(), pluralStringResource(R.plurals.count_days, dates.size, dates.size)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
