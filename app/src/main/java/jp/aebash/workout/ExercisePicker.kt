package jp.aebash.workout

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

// onAdd receives the current search text as a starting name. Only the user's own exercises can be edited.
@Composable fun ExercisePicker(recent: List<Exercise>, onPick: (String) -> Unit, close: () -> Unit,
    onAdd: (String) -> Unit, onEdit: (Exercise) -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    // Recorded exercises come first while browsing; a search covers every exercise in both languages without duplicates.
    val showRecent = search.isBlank() && recent.isNotEmpty()
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.picker_title)) }, text = {
        Column {
            OutlinedTextField(search, { search = it }, label = { Text(stringResource(R.string.picker_search)) }, singleLine = true)
            TextButton(onClick = { onAdd(search.trim().take(40)) }) { Text(stringResource(R.string.picker_new_exercise)) }
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                if (showRecent) {
                    item { PickerHeading(stringResource(R.string.picker_recent)) }
                    items(recent, key = { "recent-${it.id}" }) { e -> ExerciseRow(e, onPick, onEdit) }
                    item { HorizontalDivider(); PickerHeading(stringResource(R.string.picker_all)) }
                }
                items(Exercises.all.filter { it.matches(search) }, key = { it.id }) { e ->
                    ExerciseRow(e, onPick, onEdit)
                }
            }
        }
    }, confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.close)) } })
}
@Composable private fun PickerHeading(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp))
}
@Composable private fun ExerciseRow(e: Exercise, onPick: (String) -> Unit, onEdit: (Exercise) -> Unit) {
    val editLabel = stringResource(R.string.edit_exercise_action, e.label())
    val pickLabel = stringResource(R.string.pick_exercise_action, e.label())
    ListItem(headlineContent = { Text(e.label()) },
        supportingContent = { Text(if (e.custom) stringResource(R.string.exercise_own, e.group.text()) else e.group.text()) },
        trailingContent = if (e.custom) { { TextButton(onClick = { onEdit(e) }, modifier = Modifier.semantics { contentDescription = editLabel }) { Text(stringResource(R.string.exercise_modify)) } } } else null,
        modifier = Modifier.clickable(onClickLabel = pickLabel) { onPick(e.id) })
}

@Composable fun ExerciseEditor(id: String, existing: Exercise?, initialName: String, used: Boolean, busy: Boolean,
    onSave: (Exercise) -> Unit, onDelete: () -> Unit, close: () -> Unit) {
    var name by rememberSaveable(id) { mutableStateOf(existing?.ja ?: initialName) }
    var kind by rememberSaveable(id) { mutableStateOf(existing?.kind ?: "weight") }
    var group by rememberSaveable(id) { mutableStateOf(existing?.group ?: ExerciseGroup.CHEST_SHOULDERS) }
    var error by rememberSaveable(id) { mutableStateOf<String?>(null) }
    val initial by rememberSaveable(id) { mutableStateOf(listOf(name, kind, group.name).joinToString("\u0000")) }
    var discard by rememberSaveable(id) { mutableStateOf(false) }
    val nameFocus = remember { FocusRequester() }
    LaunchedEffect(error) { if (error != null) nameFocus.requestFocus() }
    fun requestClose() { if (!busy) { if (listOf(name, kind, group.name).joinToString("\u0000") != initial) discard = true else close() } }
    val resources = LocalContext.current.resources
    AlertDialog(onDismissRequest = { requestClose() },
        title = { Text(stringResource(if (existing == null) R.string.exercise_new_title else R.string.exercise_edit_title)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { if (it.length <= 40) name = it }, label = { Text(stringResource(R.string.exercise_name)) }, singleLine = true, enabled = !busy, modifier = Modifier.focusRequester(nameFocus),
                isError = error != null, supportingText = error?.let { { Text(it) } })
            Text(stringResource(if (existing == null) R.string.exercise_kind_new else R.string.exercise_kind_fixed), style = MaterialTheme.typography.labelLarge)
            ChipRow(Exercises.kinds.map { (key, label) -> key to stringResource(label) }, kind, !busy && existing == null) { kind = it }
            Text(stringResource(R.string.exercise_group), style = MaterialTheme.typography.labelLarge)
            ChipRow(ExerciseGroup.entries.map { it to it.text() }, group, !busy) { group = it }
            if (existing != null) {
                TextButton(onClick = onDelete, enabled = !busy && !used) { Text(stringResource(R.string.exercise_delete)) }
                if (used) Text(stringResource(R.string.exercise_delete_blocked), style = MaterialTheme.typography.bodySmall)
            }
        }
    }, confirmButton = { TextButton(onClick = {
        try {
            val e = Rules.exercise(Exercise(id, name.trim(), name.trim(), kind, group))
            need(Exercises.all.none { it.id != id && (it.ja == e.ja || it.en == e.ja) }, R.string.err_exercise_name_taken)
            error = null; onSave(e)
        } catch (e: Exception) { error = (e as? Localized)?.text?.resolve(resources) ?: e.message ?: resources.getString(R.string.check_input) }
    }, enabled = !busy) { Text(stringResource(R.string.exercise_save)) } },
        dismissButton = { TextButton(onClick = { requestClose() }, enabled = !busy) { Text(stringResource(R.string.cancel)) } })
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text(stringResource(R.string.discard_title)) },
        text = { Text(stringResource(R.string.discard_body)) },
        confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.discard_confirm)) } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text(stringResource(R.string.back_to_input)) } })
}
// Wraps instead of scrolling sideways, so no choice is hidden off the edge of the dialog.
@Composable private fun <T> ChipRow(options: List<Pair<T, String>>, selected: T, enabled: Boolean, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (key, label) -> FilterChip(selected = selected == key, onClick = { onSelect(key) }, enabled = enabled, label = { Text(label) }) }
    }
}
