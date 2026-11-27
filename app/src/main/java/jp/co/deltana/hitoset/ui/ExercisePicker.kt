package jp.co.deltana.hitoset.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import jp.co.deltana.hitoset.R
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.Kind
import jp.co.deltana.hitoset.model.Rules
import jp.co.deltana.hitoset.model.inputText
import jp.co.deltana.hitoset.model.nameTaken
import jp.co.deltana.hitoset.model.need
import jp.co.deltana.hitoset.model.text

@Composable fun ExercisePicker(
    exercises: List<Exercise>,
    onPick: (String) -> Unit,
    onClose: () -> Unit,
    onAdd: (String) -> Unit,
    onEdit: (Exercise) -> Unit
) {
    var search by rememberSaveable { mutableStateOf("") }
    val filtered = remember(exercises, search) { exercises.filter { it.matches(search) } }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.picker_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text(stringResource(R.string.picker_search)) },
                    singleLine = true
                )
                IconTextButton(
                    icon = R.drawable.ic_add,
                    label = stringResource(R.string.picker_new_exercise),
                    onClick = { onAdd(search.trim().take(Rules.MAX_EXERCISE_NAME_LENGTH)) }
                )
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(filtered, key = { it.id }) { exercise ->
                        ExerciseRow(exercise, onPick, onEdit)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } }
    )
}

@Composable
private fun ExerciseRow(exercise: Exercise, onPick: (String) -> Unit, onEdit: (Exercise) -> Unit) {
    val editLabel = stringResource(R.string.edit_exercise_action, exercise.label())
    val pickLabel = stringResource(R.string.pick_exercise_action, exercise.label())
    ListItem(
        headlineContent = { Text(exercise.label()) },
        trailingContent = if (exercise.custom) {
            {
                TextButton(
                    onClick = { onEdit(exercise) },
                    modifier = Modifier.semantics { contentDescription = editLabel }
                ) { Text(stringResource(R.string.exercise_modify)) }
            }
        } else {
            null
        },
        modifier = Modifier.clickable(onClickLabel = pickLabel) { onPick(exercise.id) }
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
    onClose: () -> Unit,
    busy: Boolean = false
) {
    val isNew = existing == null
    var name by rememberSaveable(id) { mutableStateOf(existing?.name ?: initialName) }
    var kind by rememberSaveable(id, stateSaver = enumSaver(Kind.WEIGHT)) {
        mutableStateOf(existing?.kind ?: Kind.WEIGHT)
    }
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

    fun saveIfValid() {
        try {
            val exercise = Rules.customExercise(
                Exercise(
                    id = id,
                    name = name.trim(),
                    kind = kind,
                    unilateral = unilateral && kind.allowsUnilateral
                )
            )
            if (isNew || existing.name != exercise.name) {
                need(!catalog.values.nameTaken(exercise.name, id), R.string.err_exercise_name_taken)
            }
            error = null
            onSave(exercise)
        } catch (e: RuntimeException) {
            error = e.inputText().resolve(resources)
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = {
            Text(
                stringResource(
                    if (isNew) R.string.exercise_new_title else R.string.exercise_edit_title
                )
            )
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= Rules.MAX_EXERCISE_NAME_LENGTH) name = it },
                    label = { Text(stringResource(R.string.exercise_name)) },
                    singleLine = true,
                    modifier = Modifier.focusRequester(nameFocus),
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } }
                )
                Text(
                    stringResource(
                        if (isNew) R.string.exercise_kind_new else R.string.exercise_kind_fixed
                    ),
                    style = MaterialTheme.typography.labelLarge
                )
                ChipRow(
                    options = Kind.entries.map { it to stringResource(it.label) },
                    selected = kind,
                    enabled = isNew,
                    onSelect = { kind = it }
                )
                if (kind.allowsUnilateral) {
                    UnilateralSwitch(
                        checked = unilateral,
                        enabled = isNew,
                        onCheckedChange = { unilateral = it }
                    )
                }
                if (!isNew) {
                    TextButton(onClick = onDelete, enabled = !used && !busy) {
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
            TextButton(onClick = ::saveIfValid, enabled = !busy) {
                Text(stringResource(R.string.exercise_save))
            }
        },
        dismissButton = {
            TextButton(onClick = close, enabled = !busy) { Text(stringResource(R.string.cancel)) }
        }
    )
    if (discarding) DiscardDialog(onDiscard = onClose, onKeep = { discarding = false })
}

@Composable
private fun UnilateralSwitch(
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        Modifier.heightIn(min = 48.dp)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(
                if (enabled) {
                    R.string.exercise_unilateral_new
                } else {
                    R.string.exercise_unilateral_fixed
                }
            ),
            Modifier.weight(1f)
        )
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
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
