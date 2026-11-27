package jp.co.deltana.hitoset.ui

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import java.time.LocalDate
import jp.co.deltana.hitoset.R
import jp.co.deltana.hitoset.model.Rules

// The Material picker counts UTC midnights in milliseconds; a LocalDate maps to its own without a zone.
private const val DAY_MILLIS = 86_400_000L

@OptIn(ExperimentalMaterial3Api::class)
private data class UpToDate(val maxDate: LocalDate) : SelectableDates {
    private val maxMillis = maxDate.toEpochDay() * DAY_MILLIS

    override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= maxMillis

    override fun isSelectableYear(year: Int) = year in Rules.years.first..maxDate.year
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayPickerDialog(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val maxDate = maxOf(LocalToday.current, initial)
    val state = rememberDatePickerState(
        initialSelectedDateMillis =
            initial.toEpochDay() * DAY_MILLIS,
        yearRange = Rules.years,
        selectableDates = remember(maxDate) { UpToDate(maxDate) }
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    state.selectedDateMillis?.let {
                        onPick(LocalDate.ofEpochDay(it.floorDiv(DAY_MILLIS)))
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
