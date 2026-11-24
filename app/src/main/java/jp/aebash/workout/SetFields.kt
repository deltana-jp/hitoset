package jp.aebash.workout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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

// The fields of a set's values that the kind reads. The kind says what the weight is: the load, which a weight
// exercise needs, or an optional added load on a bodyweight one, which comes after the reps it qualifies.
@Composable fun SetValueFields(
    kind: Kind,
    values: Draft,
    onChange: (Draft) -> Unit,
    error: (SetField) -> String?,
    modifier: Modifier = Modifier
) {
    val unitLabel = stringResource(values.weightUnit.label)

    @Composable fun Reps() = NumberInput(
        stringResource(R.string.reps_label),
        values.reps,
        { onChange(values.copy(reps = it)) },
        BigDecimal.ONE,
        decimal = false,
        error = error(SetField.REPS)
    )

    @Composable fun ApproxConversion() {
        val milli = runCatching {
            Rules.milliFromWeight(values.weight, values.weightUnit)
        }.getOrNull() ?: return
        val other = values.weightUnit.other
        Text(
            approxWeightLabel(values.weightUnit.convert(milli, other), other).str(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (kind) {
            Kind.WEIGHT -> {
                WeightUnitSelector(
                    values.weightUnit,
                    { onChange(values.copy(weightUnit = it)) },
                    Modifier.fillMaxWidth()
                )
                NumberInput(
                    stringResource(R.string.weight_label, unitLabel),
                    values.weight,
                    { onChange(values.copy(weight = it)) },
                    values.weightUnit.step,
                    decimal = true,
                    error = error(SetField.WEIGHT)
                )
                ApproxConversion()
                Reps()
            }

            Kind.BODYWEIGHT -> {
                Reps()
                WeightUnitSelector(
                    values.weightUnit,
                    { onChange(values.copy(weightUnit = it)) },
                    Modifier.fillMaxWidth()
                )
                // Stepping down to nothing added is plain bodyweight, not a zero load. Typed text is left as typed,
                // so "0.5" can be entered through its leading zero.
                NumberInput(
                    stringResource(R.string.added_weight_label, unitLabel),
                    values.weight,
                    { onChange(values.copy(weight = it)) },
                    values.weightUnit.step,
                    decimal = true,
                    error = error(SetField.WEIGHT),
                    zeroIsEmpty = true
                )
                ApproxConversion()
            }

            Kind.TIME -> {
                NumberInput(
                    stringResource(R.string.seconds_label),
                    values.seconds,
                    { onChange(values.copy(seconds = it)) },
                    BigDecimal(5),
                    decimal = false,
                    error = error(SetField.SECONDS)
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
                    BigDecimal.TEN,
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

@Composable
fun WeightUnitSelector(
    selected: WeightUnit,
    onSelect: (WeightUnit) -> Unit,
    modifier: Modifier = Modifier
) {
    val label = stringResource(R.string.weight_unit_label)
    SingleChoiceSegmentedButtonRow(modifier.semantics { contentDescription = label }) {
        WeightUnit.entries.forEachIndexed { i, u ->
            SegmentedButton(
                selected = selected == u,
                onClick = { onSelect(u) },
                shape = SegmentedButtonDefaults.itemShape(i, WeightUnit.entries.size)
            ) { Text(stringResource(u.label)) }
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
