package jp.aebash.workout

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// Today as the screens know it. WorkoutApp provides the date it keeps current, so dates shown across midnight follow it.
val LocalToday = compositionLocalOf<LocalDate> { LocalDate.now() }

// A date as the display language writes it, the year left out when it is the current one. Separators and brackets
// follow the locale, so callers should not take the result apart.
fun dateText(date: LocalDate, today: LocalDate, locale: Locale, weekday: Boolean = false): String {
    val skeleton =
        (if (date.year == today.year) "" else "y") + "MMMd" + (if (weekday) "EEE" else "")
    return DateTimeFormatter.ofPattern(
        DateFormat.getBestDateTimePattern(locale, skeleton),
        locale
    ).format(date)
}

@Composable @ReadOnlyComposable
fun dateText(date: LocalDate, weekday: Boolean = false): String =
    dateText(date, LocalToday.current, LocalConfiguration.current.locales[0], weekday)
