package jp.aebash.workout

import android.content.res.Resources
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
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
import java.time.format.DateTimeParseException

// The date with its weekday in the display language, e.g. "2026-10-31（土）" or "2026-10-31 (Sat)".
fun dayLabel(date: String, res: Resources): String {
    val parsed = try {
        LocalDate.parse(date)
    } catch (_: DateTimeParseException) {
        return date
    }
    return res.getString(R.string.day_label, date, parsed.dayOfWeek.getDisplayName(TextStyle.SHORT, res.configuration.locales[0]))
}
@Composable @ReadOnlyComposable fun dayLabel(date: String): String {
    LocalConfiguration.current // recompose on configuration (locale) change
    return dayLabel(date, LocalContext.current.resources)
}

// One exercise on one day, with what it was last time: the sets of the latest earlier day.
class DayExercise(val exercise: Exercise, val sets: List<SetRecord>, val reference: List<SetRecord>)

// The day's exercises in the order they were first recorded.
fun dayExercises(rows: List<SetRecord>, date: String): List<DayExercise> =
    rows.filter { it.date == date }.sortedBy { it.position }.groupBy { it.exerciseId }
        .map { (id, sets) -> DayExercise(Exercises.get(id), sets, referenceSets(rows, id, date)) }
fun referenceSets(rows: List<SetRecord>, exerciseId: String, date: String): List<SetRecord> {
    val earlier = rows.filter { it.exerciseId == exerciseId && it.date < date }
    val last = earlier.maxOfOrNull { it.date } ?: return emptyList()
    return earlier.filter { it.date == last }.sortedBy { it.position }
}

@Composable private fun dayCounts(sets: Int, exercises: Int) = stringResource(R.string.day_summary,
    pluralStringResource(R.plurals.count_sets, sets, sets), pluralStringResource(R.plurals.count_exercises, exercises, exercises))

/**
 * The sets of one day, grouped by exercise. Used for today (always editable, with recently used exercises
 * offered below) and for a past day opened from the history (editable only while its edit mode is on).
 */
@Composable fun DayContent(
    vm: WorkoutViewModel, date: String, editable: Boolean, suggestRecent: Boolean, empty: String,
    onAdd: (String) -> Unit, onDuplicate: (SetRecord) -> Unit, onEdit: (SetRecord) -> Unit, onDelete: (SetRecord) -> Unit,
    onProgress: (String) -> Unit, modifier: Modifier = Modifier, header: @Composable () -> Unit,
) {
    val day = remember(vm.rows, date, Exercises.all) { dayExercises(vm.rows, date) }
    val recent = remember(vm.rows, date, suggestRecent, Exercises.all) {
        if (!suggestRecent) emptyList()
        else recentExercises(vm.rows).filter { e -> day.none { it.exercise.id == e.id } }.map { DayExercise(it, emptyList(), referenceSets(vm.rows, it.id, date)) }
    }
    val enabled = vm.ready && !vm.busy
    LazyColumn(modifier.testTag("records"), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        item {
            header()
            Text(dayCounts(day.sumOf { it.sets.size }, day.size), modifier = Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
        }
        if (day.isEmpty()) item { Text(empty, modifier = Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(day, key = { it.exercise.id }) { ExerciseCard(it, vm.rows, date, editable, enabled, onAdd, onDuplicate, onEdit, onDelete, onProgress) }
        if (recent.isNotEmpty()) {
            item { Text(stringResource(R.string.recent_exercises), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp)) }
            items(recent, key = { "recent-${it.exercise.id}" }) { ExerciseCard(it, vm.rows, date, editable, enabled, onAdd, onDuplicate, onEdit, onDelete, onProgress) }
        }
    }
}

@Composable private fun ExerciseCard(
    item: DayExercise, rows: List<SetRecord>, date: String, editable: Boolean, enabled: Boolean,
    onAdd: (String) -> Unit, onDuplicate: (SetRecord) -> Unit, onEdit: (SetRecord) -> Unit, onDelete: (SetRecord) -> Unit, onProgress: (String) -> Unit,
) {
    var expanded by rememberSaveable(date, item.exercise.id) { mutableStateOf(false) }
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
                val summaries = item.reference.map { it.summary().str() }.joinToString(separator)
                // Month/day is enough within the same year; an older record shows its year so it is not taken for a recent one.
                val last = item.reference.first().date
                Text(stringResource(R.string.reference_sets, if (last.take(4) == date.take(4)) last.substring(5).replace('-', '/') else last, summaries),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 8.dp))
                TextButton(onClick = { expanded = !expanded }) { Text(stringResource(if (expanded) R.string.hide_reference else R.string.show_reference)) }
            }
            if (editable && recorded) Text(stringResource(R.string.edit_hint), style = MaterialTheme.typography.bodySmall)
            item.sets.forEachIndexed { i, s ->
                val actionLabel = stringResource(R.string.set_actions, i + 1)
                val editLabel = stringResource(R.string.edit_set_action, item.exercise.label(), i + 1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).heightIn(min = 48.dp).then(if (editable) Modifier.clickable(enabled = enabled, onClickLabel = editLabel) { onEdit(s) } else Modifier),
                        verticalArrangement = Arrangement.Center) {
                        Text(stringResource(R.string.set_number, i + 1) + if (s.warmup) stringResource(R.string.warmup_suffix) else "", style = MaterialTheme.typography.labelSmall)
                        Text(s.summary().str(), style = MaterialTheme.typography.titleMedium)
                    }
                    if (editable) {
                        var menu by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { menu = true }, enabled = enabled) { Icon(painterResource(R.drawable.ic_more), contentDescription = actionLabel) }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.edit)) }, onClick = { menu = false; onEdit(s) }, enabled = enabled)
                                DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, onClick = { menu = false; onDelete(s) }, enabled = enabled)
                            }
                        }
                    }
                }
            }
            if (editable) {
                // Copies the last set of this exercise: today's if there is one, else the last of the previous day.
                val source = lastSet(rows, item.exercise.id, date)
                if (source != null) {
                    val sourceSets = rows.filter { it.exerciseId == source.exerciseId && it.date == source.date }.sortedBy { it.position }
                    Text(stringResource(R.string.duplicate_source, dayLabel(source.date), sourceSets.indexOfFirst { it.id == source.id } + 1,
                        source.summary().str() + if (source.warmup) stringResource(R.string.warmup_suffix) else ""),
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp, end = 8.dp))
                }
                Row(Modifier.padding(top = 8.dp, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { source?.let(onDuplicate) }, enabled = enabled && source != null, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text(stringResource(R.string.duplicate_set)) }
                    Button(onClick = { onAdd(item.exercise.id) }, enabled = enabled, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text(stringResource(R.string.add_set)) }
                }
            }
        }
    }
}

// Read-only list of recorded days, newest first.
@Composable fun HistoryList(vm: WorkoutViewModel, onPickDate: () -> Unit, onOpen: (String) -> Unit, modifier: Modifier = Modifier, state: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState()) {
    val days = remember(vm.rows, Exercises.all) {
        vm.rows.groupBy { it.date }.toSortedMap(compareByDescending { it }).map { (date, sets) ->
            date to sets.sortedBy { it.position }.groupBy { it.exerciseId }.map { (id, list) -> Exercises.get(id) to list.size }
        }
    }
    LazyColumn(modifier.testTag("history"), state = state, verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        item {
            Text(stringResource(R.string.tab_history), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            OutlinedButton(onClick = onPickDate, enabled = vm.ready, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp)) { Text(stringResource(R.string.pick_date)) }
        }
        if (days.isEmpty()) item { Text(stringResource(R.string.history_empty), modifier = Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(days, key = { it.first }) { (date, exercises) ->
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
@Composable fun ExerciseList(vm: WorkoutViewModel, onOpen: (String) -> Unit, modifier: Modifier = Modifier, state: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState()) {
    val list = remember(vm.rows, Exercises.all) {
        val dates = vm.rows.groupBy({ it.exerciseId }, { it.date })
        recentExercises(vm.rows, Int.MAX_VALUE).map { e -> e to dates.getValue(e.id).distinct() }
    }
    LazyColumn(modifier.testTag("exercises"), state = state, verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        item { Text(stringResource(R.string.tab_exercises), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() }) }
        if (list.isEmpty()) item { Text(stringResource(R.string.exercises_empty), modifier = Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(list, key = { it.first.id }) { (e, dates) ->
            Card(onClick = { onOpen(e.id) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(e.label(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.exercise_last, dates.max(), pluralStringResource(R.plurals.count_days, dates.size, dates.size)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
