package jp.aebash.workout

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable fun ExercisePicker(
    exercises: List<Exercise>,
    onPick: (String) -> Unit,
    onClose: () -> Unit,
    onAdd: (String) -> Unit,
    onEdit: (Exercise) -> Unit
) {
    var search by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.picker_title)) },
        text = {
            Column {
                OutlinedTextField(
                    search,
                    { search = it },
                    label = { Text(stringResource(R.string.picker_search)) },
                    singleLine = true
                )
                TextButton(onClick = { onAdd(search.trim().take(40)) }) {
                    Icon(
                        painterResource(R.drawable.ic_add),
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize)
                    )
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.picker_new_exercise))
                }
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(exercises.filter { it.matches(search) }, key = { it.id }) { e ->
                        ExerciseRow(e, onPick, onEdit)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } }
    )
}

@Composable
private fun ExerciseRow(e: Exercise, onPick: (String) -> Unit, onEdit: (Exercise) -> Unit) {
    val editLabel = stringResource(R.string.edit_exercise_action, e.label())
    val pickLabel = stringResource(R.string.pick_exercise_action, e.label())
    ListItem(
        headlineContent = { Text(e.label()) },
        trailingContent = if (e.custom) {
            {
                TextButton(
                    onClick = { onEdit(e) },
                    modifier = Modifier.semantics { contentDescription = editLabel }
                ) { Text(stringResource(R.string.exercise_modify)) }
            }
        } else {
            null
        },
        modifier = Modifier.clickable(onClickLabel = pickLabel) { onPick(e.id) }
    )
}

@Composable fun ExerciseEditor(
    catalog: Map<String, Exercise>,
    id: String,
    existing: Exercise?,
    initialName: String,
    used: Boolean,
    onSave: (Exercise) -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    var name by rememberSaveable(id) { mutableStateOf(existing?.name ?: initialName) }
    var kind by rememberSaveable(id) { mutableStateOf(existing?.kind ?: Kind.WEIGHT) }
    var unilateral by rememberSaveable(id) { mutableStateOf(existing?.unilateral ?: false) }
    var error by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var discarding by rememberSaveable(id) { mutableStateOf(false) }
    val changed = name != (existing?.name ?: initialName) ||
        kind != (existing?.kind ?: Kind.WEIGHT) ||
        unilateral != (existing?.unilateral ?: false)
    val close = { if (changed) discarding = true else onClose() }
    val nameFocus = remember { FocusRequester() }
    LaunchedEffect(error) { if (error != null) nameFocus.requestFocus() }
    val resources = LocalResources.current
    AlertDialog(
        onDismissRequest = close,
        title = {
            Text(
                stringResource(
                    if (existing == null) {
                        R.string.exercise_new_title
                    } else {
                        R.string.exercise_edit_title
                    }
                )
            )
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    name,
                    {
                        if (it.length <= 40) {
                            name = it
                        }
                    },
                    label = { Text(stringResource(R.string.exercise_name)) },
                    singleLine = true,
                    modifier = Modifier.focusRequester(nameFocus),
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } }
                )
                Text(
                    stringResource(
                        if (existing == null) {
                            R.string.exercise_kind_new
                        } else {
                            R.string.exercise_kind_fixed
                        }
                    ),
                    style = MaterialTheme.typography.labelLarge
                )
                ChipRow(
                    Kind.entries.map { it to stringResource(it.label) },
                    kind,
                    enabled = existing == null
                ) { kind = it }
                if (kind.allowsUnilateral) {
                    Row(
                        Modifier.heightIn(min = 48.dp).toggleable(
                            unilateral,
                            enabled =
                                existing == null,
                            role = Role.Switch
                        ) { unilateral = it },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(
                                if (existing == null) {
                                    R.string.exercise_unilateral_new
                                } else {
                                    R.string.exercise_unilateral_fixed
                                }
                            ),
                            Modifier.weight(1f)
                        )
                        Switch(unilateral, onCheckedChange = null, enabled = existing == null)
                    }
                }
                if (existing != null) {
                    TextButton(onClick = onDelete, enabled = !used) {
                        Text(stringResource(R.string.exercise_delete))
                    }
                    if (used) {
                        Text(
                            stringResource(R.string.exercise_delete_blocked),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                try {
                    val e = Rules.customExercise(
                        Exercise(
                            id,
                            name.trim(),
                            kind,
                            unilateral = unilateral && kind.allowsUnilateral
                        )
                    )
                    if (existing == null || existing.name != e.name) {
                        need(
                            !catalog.values.nameTaken(e.name, id),
                            R.string.err_exercise_name_taken
                        )
                    }
                    error = null
                    onSave(e)
                } catch (e: RuntimeException) {
                    error = e.inputText().resolve(resources)
                }
            }) { Text(stringResource(R.string.exercise_save)) }
        },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } }
    )
    if (discarding) DiscardDialog(onDiscard = onClose, onKeep = { discarding = false })
}

// Wraps instead of scrolling sideways, so no choice is hidden off the edge of the dialog. Exactly one is chosen,
// so screen readers hear the chips as radio buttons in one group rather than as checkboxes.
@Composable private fun <T> ChipRow(
    options: List<Pair<T, String>>,
    selected: T,
    enabled: Boolean,
    onSelect: (T) -> Unit
) {
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (key, label) ->
            FilterChip(
                selected = selected == key,
                onClick = { onSelect(key) },
                enabled = enabled,
                label = { Text(label) },
                modifier = Modifier.semantics { role = Role.RadioButton }
            )
        }
    }
}
