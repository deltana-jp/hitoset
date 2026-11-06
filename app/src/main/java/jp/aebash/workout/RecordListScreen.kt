package jp.aebash.workout

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable fun RecordListScreen(
    modifier: Modifier = Modifier,
    tab: Int,
    today: String,
    historyDate: String,
    onDate: () -> Unit,
    onSelectHistoryDate: (String) -> Unit,
    vm: WorkoutViewModel,
    selected: Exercise,
    previous: SetRecord?,
    day: List<SetRecord>,
    onPickExercise: () -> Unit,
    onEdit: (SetRecord) -> Unit,
    onDelete: (SetRecord) -> Unit,
) {
    LazyColumn(modifier.testTag("records"), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(if (tab == 0) R.string.today_records else R.string.past_records), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (tab == 1) TextButton(onClick = onDate) { Text(historyDate) } else Text(today.substring(5).replace('-', '/'))
            }
            if (tab == 1) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    vm.rows.map { it.date }.distinct().forEach { d -> FilterChip(selected = d == historyDate, onClick = { onSelectHistoryDate(d) }, label = { Text(d) }) }
                }
            }
            Card(onClick = onPickExercise, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.pick_exercise), style = MaterialTheme.typography.labelMedium)
                    Text(selected.label(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(previous?.let { stringResource(R.string.previous_set, it.date, it.summary().str()) } ?: stringResource(R.string.no_previous), style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(day.map { it.exerciseId }.distinct().size.let { n ->
                stringResource(R.string.day_summary, pluralStringResource(R.plurals.count_sets, day.size, day.size), pluralStringResource(R.plurals.count_exercises, n, n))
            }, modifier = Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
        }
        if (day.isEmpty()) {
            item {
                Text(stringResource(R.string.no_records), modifier = Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            // asReversed() shows newest first; the displayed number still counts from the oldest set of the day.
            itemsIndexed(day.asReversed(), key = { _, s -> s.id }) { i, s ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable(enabled = !vm.busy) { onEdit(s) }.heightIn(min = 48.dp).padding(vertical = 4.dp), verticalArrangement = Arrangement.Center) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(stringResource(R.string.set_number, day.size - i), style = MaterialTheme.typography.labelSmall)
                                Text(Exercises.get(s.exerciseId).label() + if (s.warmup) stringResource(R.string.warmup_suffix) else "", style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.weight(1f))
                            }
                            Text(s.summary().str(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        TextButton(onClick = { onEdit(s) }, enabled = !vm.busy) { Text(stringResource(R.string.edit)) }
                        TextButton(onClick = { onDelete(s) }, enabled = !vm.busy) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
        }
    }
}
