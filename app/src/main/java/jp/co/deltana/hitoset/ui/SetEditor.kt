package jp.co.deltana.hitoset.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import jp.co.deltana.hitoset.R
import jp.co.deltana.hitoset.model.Draft
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.FieldError
import jp.co.deltana.hitoset.model.InvalidFieldException
import jp.co.deltana.hitoset.model.SetField
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.Side
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.model.text
import jp.co.deltana.hitoset.model.toRecord

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetEditor(
    ex: Exercise,
    existing: SetRecord,
    onClose: () -> Unit,
    onSave: (SetRecord) -> Unit,
    onDelete: () -> Unit,
    defaultUnit: WeightUnit = WeightUnit.KG,
    busy: Boolean = false
) {
    val id = existing.id
    val initial = remember(id) { Draft.of(existing, defaultUnit) }
    var date by rememberSaveable(id, stateSaver = LocalDateSaver) { mutableStateOf(existing.date) }
    var values by rememberSaveable(id, stateSaver = DraftSaver) { mutableStateOf(initial) }
    var side by rememberSaveable(id, stateSaver = nullableEnumSaver<Side>()) {
        mutableStateOf(existing.side)
    }
    var warmup by rememberSaveable(id) { mutableStateOf(existing.warmup) }
    var error by remember(id) { mutableStateOf<FieldError?>(null) }
    var pickingDate by rememberSaveable(id) { mutableStateOf(false) }
    var discarding by rememberSaveable(id) { mutableStateOf(false) }

    val changed = date != existing.date ||
        values.differsFrom(initial, ex.kind) ||
        side != existing.side ||
        warmup != existing.warmup
    val close = { if (changed) discarding = true else onClose() }

    fun saveIfValid() {
        try {
            val record = values.form(date, side, warmup).toRecord(id, ex, existing.createdAt)
            error = null
            onSave(record)
        } catch (e: InvalidFieldException) {
            error = FieldError(e.field, e.text)
        }
    }

    Dialog(
        onDismissRequest = { if (!busy) close() },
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
                    error = null
                },
                onDismiss = { pickingDate = false }
            )
        }
        Surface(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().imePadding().padding(8.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            BoxWithConstraints {
                val compact = maxHeight < 360.dp
                val scrollState = rememberScrollState()
                Column(
                    (if (compact) Modifier.verticalScroll(scrollState) else Modifier)
                        .padding(20.dp)
                ) {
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
                        (
                            if (compact) {
                                Modifier
                            } else {
                                Modifier.weight(1f, fill = false).verticalScroll(scrollState)
                            }
                            ).padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        IconTextButton(
                            icon = R.drawable.ic_calendar,
                            label = stringResource(R.string.editor_date, dateText(date)),
                            onClick = { pickingDate = true }
                        )
                        side?.let { current ->
                            SideSelector(
                                current,
                                onSelect = {
                                    side = it
                                    error = null
                                }
                            )
                        }
                        SetValueFields(
                            kind = ex.kind,
                            values = values,
                            onChange = {
                                values = it
                                error = null
                            },
                            error = { field -> error?.textFor(field) }
                        )
                        if (ex.kind.allowsWarmup) {
                            LabeledCheckbox(stringResource(R.string.warmup), warmup) {
                                warmup = it
                                error = null
                            }
                        }
                    }
                    error?.textFor(SetField.OTHER)?.let {
                        Text(it.str(), color = MaterialTheme.colorScheme.error)
                    }
                    Button(
                        onClick = ::saveIfValid,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    ) { Text(stringResource(R.string.save)) }
                    // A recorded set is deleted from here, beside cancel, so the day's list keeps one action per line.
                    Row(Modifier.fillMaxWidth()) {
                        TextButton(
                            onClick = onDelete,
                            enabled = !busy,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) { Text(stringResource(R.string.delete)) }
                        TextButton(
                            onClick = close,
                            enabled = !busy,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text(stringResource(R.string.cancel)) }
                    }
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
