package jp.aebash.workout

import java.math.BigDecimal
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate

@Composable fun SetEditor(id: String, initialDate: LocalDate, ex: Exercise, existing: SetRecord?, editing: Boolean,
    onClose: () -> Unit, onSave: (SetRecord) -> Unit, template: SetRecord? = null, onDelete: (() -> Unit)? = null) {
    // A new set starts from the previous set of the same exercise; warm-up is never carried over.
    val from = existing ?: template
    var date by rememberSaveable(id) { mutableStateOf(initialDate) }
    var weight by rememberSaveable(id) { mutableStateOf(from?.weightGrams?.let(::kgText) ?: "") }
    var reps by rememberSaveable(id) { mutableStateOf(from?.reps?.toString() ?: "10") }
    var seconds by rememberSaveable(id) { mutableStateOf(from?.seconds?.toString() ?: "30") }
    var minutes by rememberSaveable(id) { mutableStateOf(((from?.seconds ?: 600) / 60).toString()) }
    var cardioSeconds by rememberSaveable(id) { mutableStateOf(((from?.seconds ?: 600) % 60).toString()) }
    var side by rememberSaveable(id) { mutableStateOf(from?.perSide ?: false) }
    var warmup by rememberSaveable(id) { mutableStateOf(existing?.warmup ?: false) }
    var error by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var errorField by rememberSaveable(id) { mutableStateOf<SetField?>(null) }
    val resources = LocalContext.current.resources
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Inside the editor's window, so a picker restored with the activity opens after the editor and stays on top.
        val datePicker = rememberDatePicker(date) { date = it }
        Surface(Modifier.fillMaxWidth().fillMaxHeight(.94f).imePadding().padding(8.dp), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(20.dp)) {
                Text(stringResource(if (editing) R.string.editor_edit else R.string.editor_add), style = MaterialTheme.typography.labelLarge)
                Text(ex.label(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // A new set belongs to the day it was started from; only a correction can move a set to another day.
                    if (editing) TextButton(onClick = datePicker) {
                        Icon(painterResource(R.drawable.ic_calendar), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.editor_date, dateText(date)))
                    }
                    else Text(stringResource(R.string.editor_date, dateText(date)), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
                    // The kind says what the weight is: the load, which a weight exercise needs, or an optional
                    // added load on a bodyweight one, which comes after the reps it qualifies.
                    val repsInput = @Composable { NumberInput(stringResource(if (side) R.string.reps_per_side_label else R.string.reps_label), reps, { reps = it }, BigDecimal.ONE, false, error.takeIf { errorField == SetField.REPS }) }
                    when (ex.kind) {
                        Kind.WEIGHT -> {
                            NumberInput(stringResource(R.string.weight_label), weight, { weight = it }, BigDecimal("2.5"), true, error.takeIf { errorField == SetField.WEIGHT })
                            repsInput()
                        }
                        Kind.BODYWEIGHT -> {
                            repsInput()
                            // Stepping down to nothing added is plain bodyweight, not a zero load. Typed text is left as
                            // typed, so "0.5" can be entered through its leading zero.
                            NumberInput(stringResource(R.string.added_weight_label), weight, { weight = it }, BigDecimal("2.5"), true, error.takeIf { errorField == SetField.WEIGHT }, zeroIsEmpty = true)
                        }
                        Kind.TIME -> {
                            NumberInput(stringResource(R.string.seconds_label), seconds, { seconds = it }, BigDecimal(30), false, error.takeIf { errorField == SetField.SECONDS })
                            Text(seconds.toIntOrNull()?.let { stringResource(R.string.seconds_hint_current, it / 60, it % 60) } ?: stringResource(R.string.seconds_hint), style = MaterialTheme.typography.bodySmall)
                        }
                        Kind.CARDIO -> {
                            NumberInput(stringResource(R.string.minutes_label), minutes, { minutes = it }, BigDecimal.ONE, false, error.takeIf { errorField == SetField.MINUTES })
                            NumberInput(stringResource(R.string.seconds_label), cardioSeconds, { cardioSeconds = it }, BigDecimal.ONE, false, error.takeIf { errorField == SetField.CARDIO_SECONDS })
                        }
                    }
                    // The flags follow the inputs, side by side when the line is wide enough.
                    if (ex.kind.allowsPerSide || ex.kind.allowsWarmup) FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (ex.kind.allowsPerSide) LabeledCheckbox(stringResource(R.string.per_side), side) { side = it }
                        if (ex.kind.allowsWarmup) LabeledCheckbox(stringResource(R.string.warmup), warmup) { warmup = it }
                    }

                }
                if (errorField == SetField.OTHER) error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button(onClick = {
                    try {
                        val record = SetForm(date, weight, reps, seconds, minutes, cardioSeconds, side, warmup).toRecord(id, ex)
                        error = null; errorField = null; onSave(record)
                    } catch (e: InvalidFieldException) { error = e.text.resolve(resources); errorField = e.field }
                }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.save)) }
                // A recorded set is deleted from here, beside cancel, so the day's list keeps one action per line.
                Row(Modifier.fillMaxWidth()) {
                    onDelete?.let { TextButton(onClick = it, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text(stringResource(R.string.delete)) } }
                    TextButton(onClick = onClose, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text(stringResource(R.string.cancel)) }
                }
            }
        }
    }

}
// increment is what each button adds or takes away; decimal offers a keyboard with a decimal point.
// zeroIsEmpty: a step down to zero leaves the field empty, for an optional value where nothing differs from zero.
@Composable fun NumberInput(label: String, value: String, update: (String) -> Unit, increment: BigDecimal, decimal: Boolean, error: String? = null, zeroIsEmpty: Boolean = false) {
    val focus = remember { FocusRequester() }
    val bring = remember { BringIntoViewRequester() }
    LaunchedEffect(error) { if (error != null) { focus.requestFocus(); bring.bringIntoView() } }
    Column(Modifier.bringIntoViewRequester(bring)) {
        OutlinedTextField(value, { if (it.length <= 12) update(it) }, label = { Text(label) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
            isError = error != null, supportingText = error?.let { { Text(it) } },
            modifier = Modifier.fillMaxWidth().focusRequester(focus), textStyle = MaterialTheme.typography.headlineMedium)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(-1, 1).forEach { sign ->
                val description = stringResource(if (sign < 0) R.string.decrease_value else R.string.increase_value, label, increment.toPlainString())
                OutlinedButton(onClick = {
                    val current = value.toBigDecimalOrNull() ?: BigDecimal.ZERO
                    val next = current.add(increment.multiply(sign.toBigDecimal())).max(BigDecimal.ZERO)
                    update(if (zeroIsEmpty && next.signum() == 0) "" else next.stripTrailingZeros().toPlainString())
                }, modifier = Modifier.weight(1f).heightIn(min = 52.dp).semantics { contentDescription = description }) { Text("${if (sign < 0) "−" else "+"} ${increment.toPlainString()}") }
            }
        }
    }
}

@Composable private fun LabeledCheckbox(label: String, checked: Boolean, update: (Boolean) -> Unit) {
    Row(Modifier.heightIn(min = 48.dp).toggleable(value = checked, role = Role.Checkbox, onValueChange = update),
        verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onCheckedChange = null, modifier = Modifier.clearAndSetSemantics { })
        Text(label, Modifier.padding(start = 8.dp))
    }
}
