package jp.aebash.workout

import android.app.DatePickerDialog
import androidx.compose.foundation.horizontalScroll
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
    var mode by rememberSaveable(id) { mutableStateOf(from?.weightMode ?: if (ex.kind == "bodyweight") "bodyweight" else if (timed) "unknown" else "kg") }
    var weight by rememberSaveable(id) { mutableStateOf(from?.weightGrams?.let(::kgText) ?: "") }
    var reps by rememberSaveable(id) { mutableStateOf(from?.reps?.toString() ?: "10") }
    var seconds by rememberSaveable(id) { mutableStateOf(from?.seconds?.toString() ?: if (ex.kind == "cardio") "600" else "30") }
    var side by rememberSaveable(id) { mutableStateOf(from?.perSide ?: false) }
    var warmup by rememberSaveable(id) { mutableStateOf(existing?.warmup ?: false) }
    var error by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var discard by rememberSaveable(id) { mutableStateOf(false) }
    val datePicker = rememberDatePicker(date) { date = it }
    val resources = LocalContext.current.resources
    Dialog(onDismissRequest = { if (!busy) discard = true }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().fillMaxHeight(.94f).imePadding().padding(8.dp), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(20.dp)) {
                Text(stringResource(if (editing) R.string.editor_edit else R.string.editor_add), style = MaterialTheme.typography.labelLarge)
                Text(ex.label(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // A new set belongs to the day it was started from; only a correction can move a set to another day.
                    if (editing) TextButton(onClick = datePicker, enabled = !busy) { Text(stringResource(R.string.editor_date, date)) }
                    else Text(stringResource(R.string.editor_date_fixed, date), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
                    if (timed) {
                        NumberInput(stringResource(R.string.seconds_label), seconds, { seconds = it }, 30, false, !busy)
                        Text(seconds.toIntOrNull()?.let { stringResource(R.string.seconds_hint_current, it / 60, it % 60) } ?: stringResource(R.string.seconds_hint), style = MaterialTheme.typography.bodySmall)
                    } else {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("kg" to stringResource(R.string.weight_mode_kg), "bodyweight" to stringResource(R.string.weight_bodyweight), "unknown" to stringResource(R.string.weight_mode_unknown)).forEach { (key, label) ->
                                FilterChip(selected = mode == key, onClick = { mode = key }, enabled = !busy, label = { Text(label) })
                            }
                        }
                        if (mode == "kg") NumberInput(stringResource(R.string.weight_label), weight, { weight = it }, 2, true, !busy)
                        NumberInput(stringResource(R.string.reps_label), reps, { reps = it }, 1, false, !busy)
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(side, { side = it }, enabled = !busy); Text(stringResource(R.string.per_side)) }
                        Text(stringResource(R.string.dumbbell_note), style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(warmup, { warmup = it }, enabled = !busy); Text(stringResource(R.string.warmup)) }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
                Button(onClick = {
                    try {
                        val record = SetRecord(id, Rules.date(date), ex.id, existing?.position ?: 0, mode,
                            if (mode == "kg") Rules.grams(weight) else null,
                            if (timed) null else Rules.positiveInt(reps, 10000, R.string.reps_label),
                            if (timed) Rules.positiveInt(seconds, 86400, R.string.seconds_name) else null, side, warmup)
                        Rules.validate(record, Exercises::find); error = null; onSave(record)
                    } catch (e: Exception) { error = (e as? Localized)?.text?.resolve(resources) ?: e.message ?: resources.getString(R.string.check_input) }
                }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(if (busy) R.string.saving else R.string.save)) }
                TextButton(onClick = { discard = true }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.cancel)) }
            }
        }
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text(stringResource(R.string.discard_title)) },
        text = { Text(stringResource(R.string.discard_body)) },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.discard_confirm)) } }, dismissButton = { TextButton(onClick = { discard = false }) { Text(stringResource(R.string.back_to_input)) } })
}
@Composable fun NumberInput(label: String, value: String, update: (String) -> Unit, step: Int, decimal: Boolean, enabled: Boolean) {
    Column {
        OutlinedTextField(value, { if (it.length <= 12) update(it) }, label = { Text(label) }, singleLine = true, enabled = enabled,
            keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(), textStyle = MaterialTheme.typography.headlineMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val amount = if (decimal) java.math.BigDecimal("2.5") else step.toBigDecimal()
            listOf(-1, 1).forEach { sign ->
                OutlinedButton(onClick = {
                    val current = value.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO
                    update(current.add(amount.multiply(sign.toBigDecimal())).max(java.math.BigDecimal.ZERO).stripTrailingZeros().toPlainString())
                }, enabled = enabled, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text("${if (sign < 0) "−" else "+"} $amount") }
            }
        }
    }
}
