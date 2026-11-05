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
    onClose: () -> Unit, onSave: (SetRecord) -> Unit) {
    val ex = Exercises.get(exerciseId)
    val timed = ex.kind in listOf("time", "cardio")
    var date by rememberSaveable(id) { mutableStateOf(initialDate) }
    var mode by rememberSaveable(id) { mutableStateOf(existing?.weightMode ?: if (ex.kind == "bodyweight") "bodyweight" else if (timed) "unknown" else "kg") }
    var weight by rememberSaveable(id) { mutableStateOf(existing?.weightGrams?.let(::kgText) ?: "") }
    var reps by rememberSaveable(id) { mutableStateOf(existing?.reps?.toString() ?: "10") }
    var seconds by rememberSaveable(id) { mutableStateOf(existing?.seconds?.toString() ?: if (ex.kind == "cardio") "600" else "30") }
    var side by rememberSaveable(id) { mutableStateOf(existing?.perSide ?: false) }
    var warmup by rememberSaveable(id) { mutableStateOf(existing?.warmup ?: false) }
    var error by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var discard by rememberSaveable(id) { mutableStateOf(false) }
    val datePicker = rememberDatePicker(date) { date = it }
    Dialog(onDismissRequest = { if (!busy) discard = true }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().fillMaxHeight(.94f).imePadding().padding(8.dp), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(20.dp)) {
                Text(if (editing) "セットを訂正" else "セットを追加", style = MaterialTheme.typography.labelLarge)
                Text(ex.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = datePicker, enabled = !busy) { Text("実施日  $date  ▾") }
                    if (timed) {
                        NumberInput("時間（秒）", seconds, { seconds = it }, 30, false, !busy)
                        Text("1分 = 60秒。${seconds.toIntOrNull()?.let { "現在 ${it / 60}分 ${it % 60}秒" } ?: ""}", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("kg" to "kg", "bodyweight" to "自重", "unknown" to "未入力").forEach { (key, label) ->
                                FilterChip(selected = mode == key, onClick = { mode = key }, enabled = !busy, label = { Text(label) })
                            }
                        }
                        if (mode == "kg") NumberInput("重量（kg）", weight, { weight = it }, 2, true, !busy)
                        NumberInput("回数", reps, { reps = it }, 1, false, !busy)
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(side, { side = it }, enabled = !busy); Text("左右それぞれ（片側の回数）") }
                        Text("ダンベルは片手分の重量です。", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(warmup, { warmup = it }, enabled = !busy); Text("ウォームアップ") }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
                Button(onClick = {
                    try {
                        val record = SetRecord(id, Rules.date(date), ex.id, existing?.position ?: 0, mode,
                            if (mode == "kg") Rules.grams(weight) else null,
                            if (timed) null else Rules.positiveInt(reps, 10000, "回数"),
                            if (timed) Rules.positiveInt(seconds, 86400, "秒数") else null, side, warmup)
                        Rules.validate(record); error = null; onSave(record)
                    } catch (e: Exception) { error = e.message ?: "入力を確認してください" }
                }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(if (busy) "保存中…" else "保存する") }
                TextButton(onClick = { discard = true }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("キャンセル") }
            }
        }
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("入力を破棄して閉じる？") },
        text = { Text("保存前の入力は記録されません。") },
        confirmButton = { TextButton(onClick = onClose) { Text("破棄する") } }, dismissButton = { TextButton(onClick = { discard = false }) { Text("入力に戻る") } })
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
