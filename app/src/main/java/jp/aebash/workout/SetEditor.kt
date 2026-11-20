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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.math.BigDecimal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetEditor(
    ex: Exercise,
    existing: SetRecord,
    onClose: () -> Unit,
    onSave: (SetRecord) -> Unit,
    onDelete: () -> Unit
) {
    val id = existing.id
    var date by rememberSaveable(id) { mutableStateOf(existing.date) }
    var values by rememberSaveable(id) { mutableStateOf(Draft.of(existing)) }
    var side by rememberSaveable(id) { mutableStateOf(existing.side) }
    var warmup by rememberSaveable(id) { mutableStateOf(existing.warmup) }
    var error by rememberSaveable(id) { mutableStateOf<Pair<SetField, String>?>(null) }
    var pickingDate by rememberSaveable(id) { mutableStateOf(false) }
    val resources = LocalResources.current
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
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
                        { f -> error?.takeIf { it.first == f }?.second },
                        secondsStep = BigDecimal(30)
                    )
                    if (ex.kind == Kind.TIME) {
                        Text(
                            values.seconds.toIntOrNull()?.let {
                                stringResource(R.string.seconds_hint_current, it / 60, it % 60)
                            } ?: stringResource(R.string.seconds_hint),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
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
                            val record = values.form(date, side, warmup).toRecord(id, ex)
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
                        onClick = onClose,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) { Text(stringResource(R.string.cancel)) }
                }
            }
        }
    }
}

// The fields of a set's values that the kind reads. The kind says what the weight is: the load, which a weight
// exercise needs, or an optional added load on a bodyweight one, which comes after the reps it qualifies.
// secondsStep is what the buttons of a hold's seconds add or take away.
@Composable fun SetValueFields(
    kind: Kind,
    values: Draft,
    onChange: (Draft) -> Unit,
    error: (SetField) -> String?,
    secondsStep: BigDecimal,
    modifier: Modifier = Modifier
) {
    val kg = BigDecimal("2.5")

    @Composable fun Reps() = NumberInput(
        stringResource(R.string.reps_label),
        values.reps,
        { onChange(values.copy(reps = it)) },
        BigDecimal.ONE,
        decimal = false,
        error = error(SetField.REPS)
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (kind) {
            Kind.WEIGHT -> {
                NumberInput(
                    stringResource(R.string.weight_label),
                    values.weight,
                    { onChange(values.copy(weight = it)) },
                    kg,
                    decimal = true,
                    error = error(SetField.WEIGHT)
                )
                Reps()
            }

            Kind.BODYWEIGHT -> {
                Reps()
                // Stepping down to nothing added is plain bodyweight, not a zero load. Typed text is left as typed,
                // so "0.5" can be entered through its leading zero.
                NumberInput(
                    stringResource(R.string.added_weight_label),
                    values.weight,
                    { onChange(values.copy(weight = it)) },
                    kg,
                    decimal = true,
                    error = error(SetField.WEIGHT),
                    zeroIsEmpty = true
                )
            }

            Kind.TIME -> NumberInput(
                stringResource(R.string.seconds_label),
                values.seconds,
                { onChange(values.copy(seconds = it)) },
                secondsStep,
                decimal = false,
                error = error(SetField.SECONDS)
            )

            Kind.CARDIO -> {
                NumberInput(
                    stringResource(R.string.minutes_label),
                    values.minutes,
                    { onChange(values.copy(minutes = it)) },
                    BigDecimal.ONE,
                    decimal = false,
                    error = error(SetField.MINUTES)
                )
                NumberInput(
                    stringResource(R.string.seconds_label),
                    values.cardioSeconds,
                    { onChange(values.copy(cardioSeconds = it)) },
                    BigDecimal.ONE,
                    decimal = false,
                    error = error(SetField.CARDIO_SECONDS)
                )
            }
        }
    }
}

@Composable
fun SideSelector(selected: Side, onSelect: (Side) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier) {
        Side.entries.forEachIndexed { i, s ->
            SegmentedButton(
                selected = selected == s,
                onClick = { onSelect(s) },
                shape = SegmentedButtonDefaults.itemShape(i, Side.entries.size)
            ) { Text(stringResource(s.label)) }
        }
    }
}

// increment is what each button adds or takes away; decimal offers a keyboard with a decimal point.
// zeroIsEmpty: a step down to zero leaves the field empty, for an optional value where nothing differs from zero.
@Composable fun NumberInput(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    increment: BigDecimal,
    decimal: Boolean,
    modifier: Modifier = Modifier,
    error: String? = null,
    zeroIsEmpty: Boolean = false
) {
    val focus = remember { FocusRequester() }
    val bring = remember { BringIntoViewRequester() }
    LaunchedEffect(error) {
        if (error != null) {
            focus.requestFocus()
            bring.bringIntoView()
        }
    }
    Column(modifier.bringIntoViewRequester(bring)) {
        OutlinedTextField(
            value,
            { if (it.length <= 12) onValueChange(it) },
            label = { Text(label) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number
            ),
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            textStyle = MaterialTheme.typography.headlineMedium
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(-1, 1).forEach { sign ->
                val description = stringResource(
                    if (sign < 0) R.string.decrease_value else R.string.increase_value,
                    label,
                    increment.toPlainString()
                )
                OutlinedButton(
                    onClick = {
                        val current = value.toBigDecimalOrNull() ?: BigDecimal.ZERO
                        val next = current.add(
                            increment.multiply(sign.toBigDecimal())
                        ).max(BigDecimal.ZERO)
                        onValueChange(
                            if (zeroIsEmpty && next.signum() == 0) {
                                ""
                            } else {
                                next.stripTrailingZeros().toPlainString()
                            }
                        )
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp).semantics {
                        contentDescription = description
                    }
                ) { Text("${if (sign < 0) "−" else "+"} ${increment.toPlainString()}") }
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
