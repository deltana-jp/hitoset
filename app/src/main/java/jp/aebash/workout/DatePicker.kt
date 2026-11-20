package jp.aebash.workout

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import java.time.LocalDate

// Returns what opens a date picker starting at value. Whether it is open and the day picked so far are saved,
// so both outlast the activity being recreated.
@Composable fun rememberDatePicker(value: LocalDate, onChange: (LocalDate) -> Unit): () -> Unit {
    var open by rememberSaveable { mutableStateOf(false) }
    if (open) {
        DayPickerDialog(
            value,
            onPick = {
                open = false
                onChange(it)
            },
            onDismiss = { open = false }
        )
    }
    return { open = true }
}

// The Material picker counts UTC midnights in milliseconds; a LocalDate maps to its own without a zone.
private const val DAY_MILLIS = 86_400_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayPickerDialog(
    initial: LocalDate,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis =
            initial.toEpochDay() * DAY_MILLIS,
        yearRange = Rules.years
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    state.selectedDateMillis?.let {
                        onPick(LocalDate.ofEpochDay(Math.floorDiv(it, DAY_MILLIS)))
                    }
                },
                enabled = state.selectedDateMillis != null
            ) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    ) { DatePicker(state) }
}
