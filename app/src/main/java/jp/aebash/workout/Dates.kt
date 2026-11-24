package jp.aebash.workout

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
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
import kotlinx.coroutines.delay

// Today as the screens know it. WorkoutApp provides the date it keeps current, so dates shown across midnight follow it.
val LocalToday = compositionLocalOf<LocalDate> { LocalDate.now() }

// Follows date, clock and timezone changes without polling: listens for system broadcasts and resume,
// and sleeps until the next local midnight.
@Composable fun rememberToday(now: () -> Instant = { Instant.now() }): LocalDate {
    val currentNow by rememberUpdatedState(now)
    fun localToday() = currentNow().atZone(ZoneId.systemDefault()).toLocalDate()
    var today by remember { mutableStateOf(localToday()) }
    var refreshKey by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(context, lifecycleOwner) {
        fun refresh() {
            today = localToday()
            refreshKey++
        }
        val mainHandler = Handler(Looper.getMainLooper())
        val pendingRefresh = Runnable { refresh() }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                refresh()
                // Android updates the process default TimeZone asynchronously with ACTION_TIMEZONE_CHANGED.
                if (intent.action == Intent.ACTION_TIMEZONE_CHANGED) {
                    mainHandler.removeCallbacks(pendingRefresh)
                    mainHandler.post(pendingRefresh)
                }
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
            mainHandler.removeCallbacks(pendingRefresh)
            context.unregisterReceiver(receiver)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(today, refreshKey) {
        while (true) {
            val zone = ZoneId.systemDefault()
            val zoned = currentNow().atZone(zone)
            val nextMidnight = zoned.toLocalDate().plusDays(1).atStartOfDay(zone)
            val waitMillis = Duration.between(zoned, nextMidnight).toMillis().coerceAtLeast(1L)
            delay(waitMillis)
            val updated = localToday()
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
