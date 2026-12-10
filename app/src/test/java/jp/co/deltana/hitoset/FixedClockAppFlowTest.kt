package jp.co.deltana.hitoset

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import java.time.Instant
import java.util.TimeZone
import jp.co.deltana.hitoset.data.Records
import jp.co.deltana.hitoset.data.WorkoutDb
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.ui.WorkoutApp
import jp.co.deltana.hitoset.ui.WorkoutTheme
import jp.co.deltana.hitoset.ui.WorkoutViewModel
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja-h800dp")
class FixedClockAppFlowTest {
    @get:Rule val compose = createComposeRule()
    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private lateinit var originalZone: TimeZone
    private lateinit var db: WorkoutDb
    private lateinit var vm: WorkoutViewModel
    private var generation by mutableIntStateOf(0)

    @Before fun setup() {
        originalZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        db = WorkoutDb.open(app, null)
    }

    @After fun close() {
        try {
            if (::vm.isInitialized) compose.runOnIdle { vm.viewModelScope.cancel() }
            db.close()
        } finally {
            TimeZone.setDefault(originalZone)
        }
    }

    private fun launch(rows: List<SetRecord>) {
        runBlocking { rows.forEach { Records(db).save(it, editing = false) } }
        vm = WorkoutViewModel(app, db)
        compose.setContent {
            key(generation) {
                WorkoutTheme {
                    WorkoutApp(vm, now = { Instant.parse("2026-10-15T12:00:00Z") })
                }
            }
        }
        awaitReady()
    }

    private fun awaitReady() = compose.waitUntil(15000) {
        compose.onAllNodes(isRoot()).fetchSemanticsNodes()
        vm.ready
    }

    @Test fun recentChoicesToggleAndStayCollapsedAfterViewModelRecreation() {
        val date = ymd("2026-10-10")
        launch(
            listOf(
                testSet(1, date),
                testSet(2, date, "plank", weightMilli = null, reps = null, seconds = 45)
            )
        )
        compose.runOnIdle { vm.select(ymd("2026-10-15"), "bench-press") }
        compose.onNode(hasText("ベンチプレス") and hasClickAction()).assertIsDisplayed()
        compose.onNode(hasText("プランク") and hasClickAction()).assertIsDisplayed()
        compose.onNodeWithText("最近の種目").performClick()
        compose.onNode(hasText("ベンチプレス") and hasClickAction()).assertDoesNotExist()
        compose.onNode(hasText("プランク") and hasClickAction()).assertDoesNotExist()
        compose.onNodeWithText("最近の種目").performClick()
        compose.onNode(hasText("ベンチプレス") and hasClickAction()).assertIsDisplayed()
        compose.onNode(hasText("プランク") and hasClickAction()).assertIsDisplayed()
        compose.onNodeWithText("最近の種目").performClick()
        compose.runOnIdle {
            assertTrue(vm.recentCollapsed)
            vm.viewModelScope.cancel()
            vm = WorkoutViewModel(app, db)
            generation++
        }
        awaitReady()
        compose.runOnIdle { assertTrue(vm.recentCollapsed) }
        compose.onNodeWithText("最近の種目").assertIsDisplayed()
        compose.onNode(hasText("ベンチプレス") and hasClickAction()).assertDoesNotExist()
        compose.onNode(hasText("プランク") and hasClickAction()).assertDoesNotExist()
        compose.onNodeWithText("最近の種目").performClick()
        compose.onNode(hasText("ベンチプレス") and hasClickAction()).assertIsDisplayed()
        compose.onNode(hasText("プランク") and hasClickAction()).assertIsDisplayed()
        compose.runOnIdle { assertFalse(vm.recentCollapsed) }
    }

    private fun pickerShows(day: String) = compose.onNode(
        hasText(day, substring = true) and isSelected() and hasAnyAncestor(isDialog())
    ).assertExists()

    private fun pick(day: String) {
        compose.onNode(
            hasText(day, substring = true) and hasClickAction() and hasAnyAncestor(isDialog())
        ).performClick()
        compose.onNodeWithText("OK").performClick()
    }

    // The record screen changes its date from the date it shows, and the calendar opens on that date.
    @Test fun theRecordScreenChangesDateFromTheDateItShows() {
        launch(listOf(testSet(1, ymd("2026-10-10"))))
        compose.onNode(hasClickLabel("日付を変える")).performClick()
        pickerShows("15日")
        pick("12日")
        compose.onNodeWithText(ja("2026-10-12", "2026-10-15", weekday = true)).assertIsDisplayed()
        compose.onNode(hasClickLabel("日付を変える")).performClick()
        pickerShows("12日")
        pick("10日")
        compose.onNodeWithText(ja("2026-10-10", "2026-10-15", weekday = true)).assertIsDisplayed()
        compose.onNodeWithContentDescription("1 セット目").assertExists()
        compose.onNodeWithContentDescription("今日に戻る").performClick()
        compose.onNodeWithText("今日の記録").assertIsDisplayed()
    }

    @Test fun calendarOpensAnyDayForRecording() {
        launch(listOf(testSet(1, ymd("2026-10-10"))))
        compose.onNodeWithText("履歴").performClick()
        compose.onNodeWithContentDescription("日付を指定").performClick()
        compose.onNode(
            hasText("12日", substring = true) and hasClickAction() and hasAnyAncestor(isDialog())
        ).performClick()
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithText(ja("2026-10-12", "2026-10-15", weekday = true)).assertIsDisplayed()
        compose.onNodeWithText("記録する").assertIsDisplayed()
        compose.onNodeWithText("履歴").performClick()
        compose.onNodeWithContentDescription("日付を指定").performClick()
        // The calendar opens on the day last shown, so the next day back is near.
        pickerShows("12日")
        compose.onNode(
            hasText("10日", substring = true) and hasClickAction() and hasAnyAncestor(isDialog())
        ).performClick()
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithText(ja("2026-10-10", "2026-10-15", weekday = true)).assertIsDisplayed()
        compose.onNodeWithText("記録する").assertIsDisplayed()
        compose.onNodeWithContentDescription("1 セット目").assertHasClickAction()
    }
}
