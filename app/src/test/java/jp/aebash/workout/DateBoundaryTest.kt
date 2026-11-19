package jp.aebash.workout

import java.time.LocalDate

import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja")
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
            compose.activity.setContent { HitoTheme { WorkoutApp(vm, now = { instant }) } }
        }
        await { vm.ready }
        compose.onNodeWithText(ja("2026-10-06", "2026-10-06")).assertExists()
    }
    @After fun restoreZone() { TimeZone.setDefault(originalZone) }
    private fun await(condition: () -> Boolean) = compose.waitUntil(15000) {
        compose.onAllNodes(isRoot()).fetchSemanticsNodes()
        condition()
    }
    private fun pollDate() { compose.mainClock.advanceTimeBy(1200); compose.waitForIdle() }
    private fun add(weight: String = "22.5") {
        compose.startSet()
        compose.onNodeWithText("重量（kg）").performTextReplacement(weight)
    }
    private fun save() {
        compose.onNodeWithText("保存する").performClick()
        await { vm.error == null && compose.onAllNodesWithText("保存する").fetchSemanticsNodes().isEmpty() }
    }

    @Test fun midnightUpdatesTodayButOpenDraftKeepsOriginalDate() {
        add()
        compose.onNodeWithText("実施日  ${ja("2026-10-06", "2026-10-06")}").assertExists()
        compose.runOnIdle { instant = Instant.parse("2026-10-07T00:00:01Z") }
        pollDate()
        compose.onNodeWithText("実施日  ${ja("2026-10-06", "2026-10-06")}").assertExists()
        save()
        await { vm.rows.size == 1 }
        assertEquals(ymd("2026-10-06"), vm.rows.single().date)
        compose.onNodeWithText(ja("2026-10-07", "2026-10-07")).assertExists()
        compose.awaitSetLines(0)
        add("30")
        compose.onNodeWithText("実施日  ${ja("2026-10-07", "2026-10-07")}").assertExists()
        save()
        await { vm.rows.size == 2 }
        assertEquals(listOf(ymd("2026-10-07"), ymd("2026-10-06")), vm.rows.map { it.date })
        assertEquals(listOf(30000L, 22500L), vm.rows.map { it.weightGrams })
    }

    @Test fun historySelectionAndPastDayInputRemainFixedAcrossMidnight() {
        add(); save(); await { vm.rows.size == 1 }
        // A past day opened from the history stays that day, and input there goes to it, across midnight.
        compose.onNodeWithText("履歴").performClick()
        compose.onNodeWithText(ja("2026-10-06", "2026-10-06", weekday = true)).performClick()
        compose.runOnIdle { instant = Instant.parse("2026-10-07T00:00:01Z") }
        pollDate()
        compose.awaitSetLines(1)
        compose.onNodeWithText("種目を追加").assertDoesNotExist()
        compose.onNodeWithContentDescription("編集").performClick()
        add("30")
        compose.onNodeWithText("実施日  ${ja("2026-10-06", "2026-10-06")}").assertExists()
        save(); await { vm.rows.size == 2 }
        assertEquals(listOf(ymd("2026-10-06"), ymd("2026-10-06")), vm.rows.map { it.date })
        compose.onNodeWithText("記録").performClick()
        compose.onNodeWithText(ja("2026-10-07", "2026-10-07")).assertExists()
        compose.awaitSetLines(0)
    }

    @Test fun timezoneChangesTodayInBothDirectionsWithoutRedatingDraftOrSavedRows() {
        compose.runOnIdle { instant = Instant.parse("2026-10-07T00:30:00Z") }
        pollDate()
        compose.onNodeWithText(ja("2026-10-07", "2026-10-07")).assertExists()
        add()
        compose.runOnIdle { TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles")) }
        pollDate()
        compose.onNodeWithText("実施日  ${ja("2026-10-07", "2026-10-07")}").assertExists()
        save(); await { vm.rows.size == 1 }
        compose.onNodeWithText(ja("2026-10-06", "2026-10-06")).assertExists()
        assertEquals(ymd("2026-10-07"), vm.rows.single().date)
        compose.awaitSetLines(0)
        compose.runOnIdle { TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo")) }
        pollDate()
        compose.onNodeWithText(ja("2026-10-07", "2026-10-07")).assertExists()
        compose.awaitSetLines(1)
        assertEquals(ymd("2026-10-07"), vm.rows.single().date)
    }
}
