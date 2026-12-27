package jp.co.deltana.hitoset.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import jp.co.deltana.hitoset.R
import kotlinx.coroutines.delay

// Today as the screens know it. WorkoutApp provides the date it keeps current, so dates shown across midnight follow it.
val LocalToday = compositionLocalOf<LocalDate> { LocalDate.now() }

private const val EXTRA_TIME_ZONE = "time-zone"

// Follows date, clock and timezone changes without polling: listens for system broadcasts and resume,
// and sleeps until the next local midnight.
@Composable fun rememberToday(now: () -> Instant = { Instant.now() }): LocalDate {
    val currentNow by rememberUpdatedState(now)
    var zone by remember { mutableStateOf(ZoneId.systemDefault()) }
    var today by remember { mutableStateOf(currentNow().atZone(zone).toLocalDate()) }
    var refreshKey by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(context, lifecycleOwner) {
        fun refresh(nextZone: ZoneId = ZoneId.systemDefault()) {
            zone = nextZone
            today = currentNow().atZone(nextZone).toLocalDate()
            refreshKey++
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val nextZone = if (intent.action == Intent.ACTION_TIMEZONE_CHANGED) {
                    intent.getStringExtra(EXTRA_TIME_ZONE)
                        ?.let { runCatching { ZoneId.of(it) }.getOrNull() }
                        ?: ZoneId.systemDefault()
                } else {
                    ZoneId.systemDefault()
                }
                refresh(nextZone)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            context.unregisterReceiver(receiver)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(zone, today, refreshKey) {
        while (true) {
            val zoned = currentNow().atZone(zone)
            val nextMidnight = zoned.toLocalDate().plusDays(1).atStartOfDay(zone)
            val waitMillis = Duration.between(zoned, nextMidnight).toMillis().coerceAtLeast(1L)
            delay(waitMillis)
            val updated = currentNow().atZone(zone).toLocalDate()
            if (updated != today) {
                today = updated
                break
            }
        }
    }
    return today
}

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

@Composable @ReadOnlyComposable
fun relativeDateText(date: LocalDate): String {
    val today = LocalToday.current
    val text = dateText(date, weekday = true)
    return when (date) {
        today -> stringResource(R.string.date_today, text)
        today.minusDays(1) -> stringResource(R.string.date_yesterday, text)
        else -> text
    }
}
