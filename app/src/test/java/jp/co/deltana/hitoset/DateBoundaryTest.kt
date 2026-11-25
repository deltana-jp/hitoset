package jp.co.deltana.hitoset

import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import java.time.Instant
import java.util.TimeZone
import jp.co.deltana.hitoset.ui.WorkoutApp
import jp.co.deltana.hitoset.ui.WorkoutTheme
import jp.co.deltana.hitoset.ui.WorkoutViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja-h800dp")
class DateBoundaryTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private lateinit var originalZone: TimeZone
    private lateinit var vm: WorkoutViewModel
    private var instant = Instant.parse("2026-10-06T23:59:59Z")

    @Before fun setup() {
        originalZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        compose.runOnIdle {
            vm = ViewModelProvider(compose.activity)[WorkoutViewModel::class.java]
            vm.offerPicker()
            compose.activity.setContent { WorkoutTheme { WorkoutApp(vm, now = { instant }) } }
        }
        await { vm.ready }
        compose.onNodeWithText(ja("2026-10-06", "2026-10-06")).assertExists()
    }

    @After fun restoreZone() {
        TimeZone.setDefault(originalZone)
    }
    private fun await(condition: () -> Boolean) = compose.waitUntil(15000) {
        compose.onAllNodes(isRoot()).fetchSemanticsNodes()
        condition()
    }
    private fun advanceToMidnight() {
        compose.mainClock.advanceTimeBy(1200)
        compose.waitForIdle()
    }
    private fun notifySystem(action: String, configure: Intent.() -> Unit = {}) {
        compose.runOnIdle { compose.activity.sendBroadcast(Intent(action).apply(configure)) }
        compose.waitForIdle()
    }
    private fun add(weight: String = "22.5") {
        compose.startSet()
        compose.enterValues("重量（kg）" to weight, "回数" to "10")
    }
    private fun save(rows: Int) {
        await { !vm.recording }
        compose.onNodeWithText("記録する").performClick()
        await { vm.error == null && vm.rows.size == rows }
    }

    @Test fun midnightMovesInputToTheNewDay() {
        add()
        save(1)
        assertEquals(ymd("2026-10-06"), vm.rows.single().date)
        compose.runOnIdle { instant = Instant.parse("2026-10-07T00:00:01Z") }
        advanceToMidnight()
        compose.onNodeWithText(ja("2026-10-07", "2026-10-07")).assertExists()
        compose.awaitSetLines(0)
        add("30")
        save(2)
        assertEquals(listOf(ymd("2026-10-07"), ymd("2026-10-06")), vm.rows.map { it.date })
        assertEquals(listOf(30000L, 22500L), vm.rows.map { it.weightMilli })
    }

    @Test fun openValuesSheetKeepsPendingInputAcrossMidnightAndAppliesToNewDay() {
        add()
        save(1)
        compose.onNode(hasClickLabel("値を変える")).performClick()
        compose.onNodeWithText("重量（kg）").performTextReplacement("30")
        compose.runOnIdle { instant = Instant.parse("2026-10-07T00:00:01Z") }
        advanceToMidnight()
        compose.onNodeWithText("決定").assertExists()
        compose.onNodeWithText("重量（kg）").assertTextContains("30")
        compose.onNodeWithText("決定").performClick()
        compose.onNodeWithText("30 kg").assertExists()
        save(2)
        assertEquals(listOf(ymd("2026-10-07"), ymd("2026-10-06")), vm.rows.map { it.date })
        assertEquals(listOf(30000L, 22500L), vm.rows.map { it.weightMilli })
    }

    @Test fun historySelectionAndPastDayInputRemainFixedAcrossMidnight() {
        add()
        save(1)
        // A past day opened from the history stays that day, and input there goes to it, across midnight.
        compose.onNodeWithText("履歴").performClick()
        compose.onNodeWithText(ja("2026-10-06", "2026-10-06", weekday = true)).performClick()
        compose.runOnIdle { instant = Instant.parse("2026-10-07T00:00:01Z") }
        advanceToMidnight()
        compose.awaitSetLines(1)
        compose.onNodeWithText("記録する").assertDoesNotExist()
        compose.onNodeWithContentDescription("編集").performClick()
        add("30")
        save(2)
        assertEquals(listOf(ymd("2026-10-06"), ymd("2026-10-06")), vm.rows.map { it.date })
        compose.onNodeWithText("記録").performClick()
        compose.onNodeWithText(ja("2026-10-07", "2026-10-07")).assertExists()
        compose.awaitSetLines(0)
    }

    @Test fun timezoneChangesTodayInBothDirectionsWithoutRedatingSavedRows() {
        compose.runOnIdle { instant = Instant.parse("2026-10-07T00:30:00Z") }
        notifySystem(Intent.ACTION_TIME_CHANGED)
        compose.onNodeWithText(ja("2026-10-07", "2026-10-07")).assertExists()
        add()
        save(1)
        // Even if the broadcast arrives before TimeZone.setDefault updates, the intent extra switches today.
        notifySystem(Intent.ACTION_TIMEZONE_CHANGED) {
            putExtra("time-zone", "America/Los_Angeles")
        }
        compose.onNodeWithText(ja("2026-10-06", "2026-10-06")).assertExists()
        assertEquals(ymd("2026-10-07"), vm.rows.single().date)
        compose.awaitSetLines(0)
        compose.runOnIdle { TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo")) }
        notifySystem(Intent.ACTION_TIMEZONE_CHANGED) { putExtra("time-zone", "Asia/Tokyo") }
        compose.onNodeWithText(ja("2026-10-07", "2026-10-07")).assertExists()
        compose.awaitSetLines(1)
        assertEquals(ymd("2026-10-07"), vm.rows.single().date)
    }

    @Test fun dateChangedBroadcastAndResumeRefreshToday() {
        compose.runOnIdle { instant = Instant.parse("2026-10-07T08:00:00Z") }
        notifySystem(Intent.ACTION_DATE_CHANGED)
        compose.onNodeWithText(ja("2026-10-07", "2026-10-07")).assertExists()
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.runOnIdle { instant = Instant.parse("2026-10-08T08:00:00Z") }
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        compose.onNodeWithText(ja("2026-10-08", "2026-10-08")).assertExists()
    }
}
