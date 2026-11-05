package jp.aebash.workout

import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable fun ExercisePicker(selected: String, recent: List<Exercise>, onPick: (String) -> Unit, close: () -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    // Recorded exercises come first while browsing; a search covers all 26 without duplicates.
    val showRecent = search.isBlank() && recent.isNotEmpty()
    AlertDialog(onDismissRequest = close, title = { Text("種目を選ぶ") }, text = {
        Column {
            OutlinedTextField(search, { search = it }, label = { Text("種目名で検索") }, singleLine = true)
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                if (showRecent) {
                    item { PickerHeading("最近つかった種目") }
                    items(recent, key = { "recent-${it.id}" }) { e -> ExerciseRow(e, selected, onPick) }
                    item { HorizontalDivider(); PickerHeading("すべての種目") }
                }
                items(Exercises.all.filter { it.name.contains(search, true) || it.group.contains(search) }, key = { it.id }) { e ->
                    ExerciseRow(e, selected, onPick)
                }
            }
        }
    }, confirmButton = { TextButton(onClick = close) { Text("閉じる") } })
}
@Composable private fun PickerHeading(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp))
}
@Composable private fun ExerciseRow(e: Exercise, selected: String, onPick: (String) -> Unit) {
    ListItem(headlineContent = { Text(e.name, fontWeight = if (e.id == selected) FontWeight.Bold else FontWeight.Normal) },
        supportingContent = { Text(e.group) }, modifier = Modifier.clickable { onPick(e.id) })
}
