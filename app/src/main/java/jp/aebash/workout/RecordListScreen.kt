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
                Text(if (tab == 0) "今日の記録" else "過去の記録", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (tab == 1) TextButton(onClick = onDate) { Text(historyDate) } else Text(today.substring(5).replace('-', '/'))
            }
            if (tab == 1) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    vm.rows.map { it.date }.distinct().forEach { d -> FilterChip(selected = d == historyDate, onClick = { onSelectHistoryDate(d) }, label = { Text(d) }) }
                }
            }
            Card(onClick = onPickExercise, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(16.dp)) {
                    Text("記録する種目を選択  ▾", style = MaterialTheme.typography.labelMedium)
                    Text(selected.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(previous?.let { "前回 ${it.date} · ${it.summary()}" } ?: "前回の記録なし", style = MaterialTheme.typography.bodySmall)
                }
            }
            Text("${day.size} セット · ${day.map { it.exerciseId }.distinct().size} 種目", modifier = Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
        }
        if (day.isEmpty()) {
            item {
                Text("記録がありません", modifier = Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            // asReversed() shows newest first; the displayed number still counts from the oldest set of the day.
            itemsIndexed(day.asReversed(), key = { _, s -> s.id }) { i, s ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable(enabled = !vm.busy) { onEdit(s) }.heightIn(min = 48.dp).padding(vertical = 4.dp), verticalArrangement = Arrangement.Center) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("${day.size - i} セット目", style = MaterialTheme.typography.labelSmall)
                                Text(Exercises.get(s.exerciseId).name + if (s.warmup) " · アップ" else "", style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.weight(1f))
                            }
                            Text(s.summary(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        TextButton(onClick = { onEdit(s) }, enabled = !vm.busy) { Text("訂正") }
                        TextButton(onClick = { onDelete(s) }, enabled = !vm.busy) { Text("削除") }
                    }
                }
            }
        }
    }
}
