package jp.aebash.workout

import android.app.DatePickerDialog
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate

@Composable fun rememberDatePicker(value: String, onChange: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    return {
        val d = LocalDate.parse(value)
        DatePickerDialog(context, { _, y, m, day -> onChange(LocalDate.of(y, m + 1, day).toString()) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
    }
}

@Composable fun SetEditor(id: String, initialDate: String, exerciseId: String, existing: SetRecord?, busy: Boolean, editing: Boolean,
    onClose: () -> Unit, onSave: (SetRecord) -> Unit, template: SetRecord? = null) {
    val ex = Exercises.get(exerciseId)
    val timed = ex.kind in listOf("time", "cardio")
    // A new set starts from the previous set of the same exercise; warm-up is never carried over.
    val from = existing ?: template
    var date by rememberSaveable(id) { mutableStateOf(initialDate) }
    var weight by rememberSaveable(id) { mutableStateOf(from?.weightGrams?.let(::kgText) ?: "") }
    var reps by rememberSaveable(id) { mutableStateOf(from?.reps?.toString() ?: "10") }
    var seconds by rememberSaveable(id) { mutableStateOf(from?.seconds?.toString() ?: if (ex.kind == "cardio") "600" else "30") }
    var minutes by rememberSaveable(id) { mutableStateOf(((from?.seconds ?: 600) / 60).toString()) }
    var cardioSeconds by rememberSaveable(id) { mutableStateOf(((from?.seconds ?: 600) % 60).toString()) }
    var side by rememberSaveable(id) { mutableStateOf(from?.perSide ?: false) }
    var warmup by rememberSaveable(id) { mutableStateOf(existing?.warmup ?: false) }
    var error by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var errorField by rememberSaveable(id) { mutableStateOf<String?>(null) }
    fun requestClose() { if (!busy) onClose() }
    val datePicker = rememberDatePicker(date) { date = it }
    val resources = LocalContext.current.resources
    Dialog(onDismissRequest = { requestClose() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().fillMaxHeight(.94f).imePadding().padding(8.dp), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(20.dp)) {
                Text(stringResource(if (editing) R.string.editor_edit else R.string.editor_add), style = MaterialTheme.typography.labelLarge)
                Text(ex.label(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // A new set belongs to the day it was started from; only a correction can move a set to another day.
                    if (editing) TextButton(onClick = datePicker, enabled = !busy) { Text(stringResource(R.string.editor_date, date)) }
                    else Text(stringResource(R.string.editor_date_fixed, date), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
                    if (timed) {
                        if (ex.kind == "cardio") {
                            NumberInput(stringResource(R.string.minutes_label), minutes, { minutes = it }, 1, false, !busy, error.takeIf { errorField == "minutes" })
                            NumberInput(stringResource(R.string.seconds_label), cardioSeconds, { cardioSeconds = it }, 1, false, !busy, error.takeIf { errorField == "cardioSeconds" })
                        } else NumberInput(stringResource(R.string.seconds_label), seconds, { seconds = it }, 30, false, !busy, error.takeIf { errorField == "seconds" })
                        if (ex.kind != "cardio") Text(seconds.toIntOrNull()?.let { stringResource(R.string.seconds_hint_current, it / 60, it % 60) } ?: stringResource(R.string.seconds_hint), style = MaterialTheme.typography.bodySmall)
                    } else {
                        // The kind says what the weight is: the load, which a weight exercise needs, or an optional
                        // added load on a bodyweight one, which comes after the reps it qualifies.
                        val repsInput = @Composable { NumberInput(stringResource(if (side) R.string.reps_per_side_label else R.string.reps_label), reps, { reps = it }, 1, false, !busy, error.takeIf { errorField == "reps" }) }
                        if (ex.kind == "weight") {
                            NumberInput(stringResource(R.string.weight_label), weight, { weight = it }, 2, true, !busy, error.takeIf { errorField == "weight" })
                            repsInput()
                        } else {
                            repsInput()
                            // Stepping down to nothing added is plain bodyweight, not a zero load. Typed text is left as
                            // typed, so "0.5" can be entered through its leading zero.
                            NumberInput(stringResource(R.string.added_weight_label), weight, { weight = it }, 2, true, !busy, error.takeIf { errorField == "weight" }, zeroIsEmpty = true)
                        }
                    }
                    // Both flags sit on one line so neither scrolls out of sight below the inputs.
                    if (ex.kind != "cardio") FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (!timed) LabeledCheckbox(stringResource(R.string.per_side), side, !busy) { side = it }
                        LabeledCheckbox(stringResource(R.string.warmup), warmup, !busy) { warmup = it }
                    }

                }
                if (errorField == "other") error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button(onClick = {
                    try {
                        error = null
                        errorField = "other"
                        val validDate = Rules.date(date)
                        errorField = "weight"
                        val grams = when (ex.kind) { "weight" -> Rules.grams(weight); "bodyweight" -> weight.takeIf { it.isNotBlank() && it.trim().toBigDecimalOrNull()?.signum() != 0 }?.let(Rules::grams); else -> null }
                        errorField = "reps"
                        val count = if (timed) null else Rules.positiveInt(reps, 10000, R.string.reps_label)
                        errorField = "seconds"
                        val duration = if (ex.kind == "cardio") {
                            errorField = "minutes"
                            val min = minutes.toLongOrNull()
                            need(min != null && min in 0..1440, R.string.err_minutes)
                            errorField = "cardioSeconds"
                            val sec = cardioSeconds.toLongOrNull()
                            need(sec != null && sec in 0..59, R.string.err_seconds_part)
                            errorField = "minutes"
                            val total = min!! * 60 + sec!!
                            need(total in 1..86400, R.string.err_time)
                            total.toInt()
                        } else if (timed) Rules.positiveInt(seconds, 86400, R.string.seconds_name) else null
                        errorField = "other"
                        val record = SetRecord(id, validDate, ex.id, existing?.position ?: 0, grams, count, duration, side && !timed, warmup && ex.kind != "cardio")
                        Rules.validate(record, Exercises::find); error = null; onSave(record)
                    } catch (e: Exception) { error = (e as? Localized)?.text?.resolve(resources) ?: e.message ?: resources.getString(R.string.check_input) }
                }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(if (busy) R.string.saving else R.string.save)) }
                TextButton(onClick = { requestClose() }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.cancel)) }
            }
        }
    }

}
// zeroIsEmpty: a step down to zero leaves the field empty, for an optional value where nothing differs from zero.
@Composable fun NumberInput(label: String, value: String, update: (String) -> Unit, step: Int, decimal: Boolean, enabled: Boolean, error: String? = null, zeroIsEmpty: Boolean = false) {
    val focus = remember { FocusRequester() }
    val bring = remember { BringIntoViewRequester() }
    LaunchedEffect(error) { if (error != null) { focus.requestFocus(); bring.bringIntoView() } }
    Column(Modifier.bringIntoViewRequester(bring)) {
        OutlinedTextField(value, { if (it.length <= 12) update(it) }, label = { Text(label) }, singleLine = true, enabled = enabled,
            keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
            isError = error != null, supportingText = error?.let { { Text(it) } },
            modifier = Modifier.fillMaxWidth().focusRequester(focus), textStyle = MaterialTheme.typography.headlineMedium)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val amount = if (decimal) java.math.BigDecimal("2.5") else step.toBigDecimal()
            listOf(-1, 1).forEach { sign ->
                val description = stringResource(if (sign < 0) R.string.decrease_value else R.string.increase_value, label, amount.toPlainString())
                OutlinedButton(onClick = {
                    val current = value.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO
                    val next = current.add(amount.multiply(sign.toBigDecimal())).max(java.math.BigDecimal.ZERO)
                    update(if (zeroIsEmpty && next.signum() == 0) "" else next.stripTrailingZeros().toPlainString())
                }, enabled = enabled, modifier = Modifier.weight(1f).heightIn(min = 52.dp).semantics { contentDescription = description }) { Text("${if (sign < 0) "−" else "+"} $amount") }
            }
        }
    }
}

@Composable private fun LabeledCheckbox(label: String, checked: Boolean, enabled: Boolean, update: (Boolean) -> Unit) {
    Row(Modifier.heightIn(min = 48.dp).toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = update),
        verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.clearAndSetSemantics { })
        Text(label, Modifier.padding(start = 8.dp))
    }
}
