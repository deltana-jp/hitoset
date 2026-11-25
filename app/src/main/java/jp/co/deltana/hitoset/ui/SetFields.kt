package jp.co.deltana.hitoset.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import jp.co.deltana.hitoset.R
import jp.co.deltana.hitoset.model.Draft
import jp.co.deltana.hitoset.model.Kind
import jp.co.deltana.hitoset.model.Rules
import jp.co.deltana.hitoset.model.SetField
import jp.co.deltana.hitoset.model.Side
import jp.co.deltana.hitoset.model.UiText
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.model.approxWeightLabel
import jp.co.deltana.hitoset.model.durationText

private const val MAX_NUMBER_INPUT_LENGTH = 12
private val THOUSANDS_GROUPED = Regex("[0-9]{1,3}(,[0-9]{3})+")

private fun normalizeDecimalInput(raw: String): String =
    if ('.' !in raw && raw.count { it == ',' } == 1 && !THOUSANDS_GROUPED.matches(raw)) {
        raw.replace(',', '.')
    } else {
        raw
    }

// The fields of a set's values that the kind reads. The kind says what the weight is: the load, which a weight
// exercise needs, or an optional added load on a bodyweight one, which comes after the reps it qualifies.
@Composable fun SetValueFields(
    kind: Kind,
    values: Draft,
    onChange: (Draft) -> Unit,
    error: (SetField) -> UiText?,
    modifier: Modifier = Modifier
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (kind) {
            Kind.WEIGHT -> {
                WeightInputSection(
                    labelRes = R.string.weight_label,
                    values = values,
                    onChange = onChange,
                    error = error(SetField.WEIGHT)?.str(),
                    zeroIsEmpty = false
                )
                RepsInput(values, onChange, error(SetField.REPS)?.str())
            }

            Kind.BODYWEIGHT -> {
                RepsInput(values, onChange, error(SetField.REPS)?.str())
                // Stepping down to nothing added is plain bodyweight, not a zero load. Typed text is left as typed,
                // so "0.5" can be entered through its leading zero.
                WeightInputSection(
                    labelRes = R.string.added_weight_label,
                    values = values,
                    onChange = onChange,
                    error = error(SetField.WEIGHT)?.str(),
                    zeroIsEmpty = true
                )
            }

            Kind.TIME -> {
                NumberInput(
                    label = stringResource(R.string.seconds_label),
                    value = values.seconds,
                    onValueChange = { onChange(values.copy(seconds = it)) },
                    increment = BigDecimal(5),
                    decimal = false,
                    error = error(SetField.SECONDS)?.str()
                )
                values.seconds.trim().toLongOrNull()?.takeIf { it >= 60 }?.let { seconds ->
                    Text(
                        durationText(seconds).str(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Kind.CARDIO -> {
                NumberInput(
                    label = stringResource(R.string.minutes_label),
                    value = values.minutes,
                    onValueChange = { onChange(values.copy(minutes = it)) },
                    increment = BigDecimal.ONE,
                    decimal = false,
                    error = error(SetField.MINUTES)?.str()
                )
                NumberInput(
                    label = stringResource(R.string.seconds_label),
                    value = values.cardioSeconds,
                    onValueChange = { onChange(values.copy(cardioSeconds = it)) },
                    increment = BigDecimal.TEN,
                    decimal = false,
                    error = error(SetField.CARDIO_SECONDS)?.str()
                )
            }
        }
    }
}

@Composable
private fun RepsInput(values: Draft, onChange: (Draft) -> Unit, error: String?) {
    NumberInput(
        label = stringResource(R.string.reps_label),
        value = values.reps,
        onValueChange = { onChange(values.copy(reps = it)) },
        increment = BigDecimal.ONE,
        decimal = false,
        error = error
    )
}

@Composable
private fun WeightInputSection(
    @StringRes labelRes: Int,
    values: Draft,
    onChange: (Draft) -> Unit,
    error: String?,
    zeroIsEmpty: Boolean
) {
    val unitLabel = stringResource(values.weightUnit.label)
    WeightUnitSelector(
        selected = values.weightUnit,
        onSelect = { onChange(values.copy(weightUnit = it)) },
        modifier = Modifier.fillMaxWidth()
    )
    NumberInput(
        label = stringResource(labelRes, unitLabel),
        value = values.weight,
        onValueChange = { onChange(values.copy(weight = it)) },
        increment = values.weightUnit.step,
        decimal = true,
        error = error,
        zeroIsEmpty = zeroIsEmpty
    )
    ApproxWeightConversion(values.weight, values.weightUnit)
}

@Composable
private fun ApproxWeightConversion(weight: String, unit: WeightUnit) {
    val milli = runCatching { Rules.milliFromWeight(weight, unit) }.getOrNull() ?: return
    val other = unit.other
    Text(
        approxWeightLabel(unit.convert(milli, other), other).str(),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
fun SideSelector(selected: Side, onSelect: (Side) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier) {
        Side.entries.forEachIndexed { index, side ->
            SegmentedButton(
                selected = selected == side,
                onClick = { onSelect(side) },
                shape = SegmentedButtonDefaults.itemShape(index, Side.entries.size)
            ) { Text(stringResource(side.label)) }
        }
    }
}

@Composable
fun WeightUnitSelector(
    selected: WeightUnit,
    onSelect: (WeightUnit) -> Unit,
    modifier: Modifier = Modifier
) {
    val label = stringResource(R.string.weight_unit_label)
    SingleChoiceSegmentedButtonRow(modifier.semantics { contentDescription = label }) {
        WeightUnit.entries.forEachIndexed { index, unit ->
            SegmentedButton(
                selected = selected == unit,
                onClick = { onSelect(unit) },
                shape = SegmentedButtonDefaults.itemShape(index, WeightUnit.entries.size)
            ) { Text(stringResource(unit.label)) }
        }
    }
}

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
            value = value,
            onValueChange = {
                val text = if (decimal) normalizeDecimalInput(it) else it
                if (text.length <= MAX_NUMBER_INPUT_LENGTH) onValueChange(text)
            },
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
            val stepLabel = increment.toPlainString()
            listOf(true, false).forEach { isDecrement ->
                val delta = if (isDecrement) increment.negate() else increment
                val description = stringResource(
                    if (isDecrement) R.string.decrease_value else R.string.increase_value,
                    label,
                    stepLabel
                )
                OutlinedButton(
                    onClick = { onValueChange(stepNumberText(value, delta, zeroIsEmpty)) },
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp).semantics {
                        contentDescription = description
                    }
                ) { Text("${if (isDecrement) "−" else "+"} $stepLabel") }
            }
        }
    }
}

private fun stepNumberText(currentText: String, delta: BigDecimal, zeroIsEmpty: Boolean): String {
    val current = currentText.toBigDecimalOrNull() ?: BigDecimal.ZERO
    val next = current.add(delta).max(BigDecimal.ZERO)
    return if (zeroIsEmpty && next.signum() == 0) {
        ""
    } else {
        next.stripTrailingZeros().toPlainString()
    }
}
