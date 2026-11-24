package jp.aebash.workout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetEditor(
    ex: Exercise,
    existing: SetRecord,
    onClose: () -> Unit,
    onSave: (SetRecord) -> Unit,
    onDelete: () -> Unit,
    defaultUnit: WeightUnit = WeightUnit.KG
) {
    val id = existing.id
    val initial = remember(id) { Draft.of(existing, defaultUnit) }
    var date by rememberSaveable(id) { mutableStateOf(existing.date) }
    var values by rememberSaveable(id) { mutableStateOf(initial) }
    var side by rememberSaveable(id) { mutableStateOf(existing.side) }
    var warmup by rememberSaveable(id) { mutableStateOf(existing.warmup) }
    var error by rememberSaveable(id) { mutableStateOf<Pair<SetField, String>?>(null) }
    var pickingDate by rememberSaveable(id) { mutableStateOf(false) }
    var discarding by rememberSaveable(id) { mutableStateOf(false) }
    // On a plain bodyweight set with no added weight, changing only the unit toggle leaves the saved set identical.
    val valuesChanged = if (ex.kind == Kind.BODYWEIGHT &&
        values.weight.isBlank() &&
        initial.weight.isBlank()
    ) {
        values.copy(weightUnit = initial.weightUnit) != initial
    } else {
        values != initial
    }
    val changed = date != existing.date || valuesChanged ||
        side != existing.side || warmup != existing.warmup
    val close = { if (changed) discarding = true else onClose() }
    val resources = LocalResources.current
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        if (discarding) DiscardDialog(onDiscard = onClose, onKeep = { discarding = false })
        // Inside the editor's window, so a picker restored with the activity opens after the editor and stays on top.
        if (pickingDate) {
            DayPickerDialog(
                date,
                onPick = {
                    pickingDate = false
                    date = it
                },
                onDismiss = { pickingDate = false }
            )
        }
        Surface(
            Modifier.fillMaxWidth().fillMaxHeight(.94f).imePadding().padding(8.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    stringResource(R.string.editor_edit),
                    style = MaterialTheme.typography.labelLarge
                )
                Text(
                    ex.label(),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(onClick = { pickingDate = true }) {
                        Icon(
                            painterResource(R.drawable.ic_calendar),
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.editor_date, dateText(date)))
                    }
                    side?.let { current -> SideSelector(current, { side = it }) }
                    SetValueFields(
                        ex.kind,
                        values,
                        { values = it },
                        { f -> error?.takeIf { it.first == f }?.second }
                    )
                    if (ex.kind.allowsWarmup) {
                        LabeledCheckbox(stringResource(R.string.warmup), warmup) { warmup = it }
                    }
                }
                error?.takeIf { it.first == SetField.OTHER }?.let {
                    Text(it.second, color = MaterialTheme.colorScheme.error)
                }
                Button(
                    onClick = {
                        try {
                            val record =
                                values.form(date, side, warmup).toRecord(id, ex, existing.createdAt)
                            error = null
                            onSave(record)
                        } catch (e: InvalidFieldException) {
                            error = e.field to e.text.resolve(resources)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                ) { Text(stringResource(R.string.save)) }
                // A recorded set is deleted from here, beside cancel, so the day's list keeps one action per line.
                Row(Modifier.fillMaxWidth()) {
                    TextButton(
                        onClick = onDelete,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) { Text(stringResource(R.string.delete)) }
                    TextButton(
                        onClick = close,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) { Text(stringResource(R.string.cancel)) }
                }
            }
        }
    }
}

@Composable
private fun LabeledCheckbox(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier.heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked, onCheckedChange = null, modifier = Modifier.clearAndSetSemantics { })
        Text(label, Modifier.padding(start = 8.dp))
    }
}
