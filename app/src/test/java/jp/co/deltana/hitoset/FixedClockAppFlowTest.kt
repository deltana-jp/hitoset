package jp.co.deltana.hitoset

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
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
import jp.co.deltana.hitoset.model.Side
import jp.co.deltana.hitoset.ui.HistoryScreen
import jp.co.deltana.hitoset.ui.WorkoutApp
import jp.co.deltana.hitoset.ui.WorkoutTheme
import jp.co.deltana.hitoset.ui.WorkoutViewModel
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
    private val todayTitle get() = "今日 ${ja("2026-10-15", "2026-10-15", weekday = true)}"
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

    private fun launch(rows: List<SetRecord>, today: String = "2026-10-15") {
        runBlocking { rows.forEach { Records(db).save(it, editing = false) } }
        vm = WorkoutViewModel(app, db)
        compose.setContent {
            key(generation) {
                WorkoutTheme {
                    WorkoutApp(vm, now = { Instant.parse("${today}T12:00:00Z") })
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
        compose.onNodeWithText("記録").assertIsSelected()
        compose.onNodeWithText("履歴").assertIsDisplayed()
        compose.onNodeWithText("今日").performClick()
        compose.onNodeWithText(todayTitle).assertIsDisplayed()
        compose.onNode(hasClickLabel("日付を変える")).performClick()
        pickerShows("15日")
    }

    @Test fun settingsStayAtTheRightAndReturnToTheSelectedRecordDate() {
        launch(listOf(testSet(1, ymd("2026-10-14"))))
        val settings = compose.onNodeWithContentDescription("設定")
        val right = settings.fetchSemanticsNode().boundsInRoot.right
        compose.onNodeWithContentDescription("前の日").performClick()
        val today = compose.onNodeWithText("今日").assertContentDescriptionEquals("今日へ戻る")
        val bounds = settings.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(right, bounds.right, 0f)
        assertTrue(today.fetchSemanticsNode().boundsInRoot.right <= bounds.left)
        settings.performClick()
        compose.onNodeWithText("バックアップを保存").assertExists()
        compose.onNodeWithContentDescription("記録に戻る").performClick()
        compose.onNodeWithText("昨日に記録").assertIsDisplayed()
        today.performClick()
        compose.onNodeWithText(todayTitle).assertIsDisplayed()
        today.assertDoesNotExist()
    }

    @Test fun previousDaySurvivesTabChangesUntilRecordIsTappedAgain() {
        launch(listOf(testSet(1, ymd("2026-10-14"))))
        compose.onNodeWithText("今日").assertDoesNotExist()
        compose.onNodeWithContentDescription("前の日").performClick()
        val yesterday = "昨日 ${ja("2026-10-14", "2026-10-15", weekday = true)}"
        compose.onNodeWithText(yesterday).assertIsDisplayed()
        compose.onNodeWithText("昨日に記録").assertIsDisplayed()
        compose.onNodeWithText("履歴").performClick()
        compose.onNodeWithText("記録").performClick()
        compose.onNodeWithText(yesterday).assertIsDisplayed()
        compose.onNodeWithText("記録").assertIsSelected().performClick()
        compose.onNodeWithText(todayTitle).assertIsDisplayed()
        compose.onNodeWithContentDescription("設定").assertIsDisplayed()
        compose.onNodeWithText("記録する").assertIsDisplayed()
    }

    @Test fun previousDayStopsAtTheFirstDayOf1900() {
        launch(listOf(testSet(1, ymd("1900-01-01"))), today = "1900-01-02")
        compose.onNodeWithContentDescription("前の日").performClick()
        compose.onNodeWithText(
            "昨日 ${ja("1900-01-01", "1900-01-02", weekday = true)}"
        ).assertIsDisplayed()
        compose.onNodeWithContentDescription("前の日").assertIsNotEnabled()
        compose.onNodeWithText("今日").performClick()
        compose.onNodeWithText("今日 ${ja("1900-01-02", "1900-01-02", weekday = true)}")
            .assertIsDisplayed()
    }

    @Test fun dayHistoryDisplaysUnsortedRowsNewestFirst() {
        val rows = listOf(
            testSet(1, ymd("2026-10-11")),
            testSet(2, ymd("2026-10-10")),
            testSet(3, ymd("2026-10-12"))
        )
        compose.setContent {
            WorkoutTheme {
                HistoryScreen(rows, builtIns, onOpenDay = {}, onOpenExercise = {})
            }
        }
        fun top(date: String) = compose.onNodeWithText(ja(date, weekday = true))
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        val middle = top("2026-10-11")
        assertTrue(top("2026-10-12") < middle)
        assertTrue(middle < top("2026-10-10"))
    }

    @Test fun dayHistoryShowsTotalsAndGroupsLoadsBySideAndWarmup() {
        val date = ymd("2026-10-10")
        fun row(n: Int, side: Side, reps: Int) =
            testSet(n, date, "one-arm-dumbbell-row", 20000, reps).copy(side = side)
        launch(
            listOf(
                testSet(1, date, reps = 12, warmup = true),
                testSet(2, date, reps = 8),
                testSet(3, date, reps = 6),
                row(4, Side.RIGHT, 10),
                row(5, Side.LEFT, 9),
                row(6, Side.RIGHT, 7)
            )
        )
        compose.onNodeWithText("履歴").performClick()
        fun line(text: String) = compose.onNodeWithText(text, useUnmergedTree = true)
        line(ja("2026-10-10", "2026-10-15", weekday = true)).assertIsDisplayed()
        line("2種目・6セット").assertIsDisplayed()
        line("ベンチプレス").assertIsDisplayed()
        line("3セット").assertIsDisplayed()
        line("40 kg × 12回").assertIsDisplayed()
        line("ウォームアップ").assertIsDisplayed()
        line("40 kg × 8, 6回").assertIsDisplayed()
        line("ワンハンドダンベルロウ").assertIsDisplayed()
        line("左1・右2セット").assertIsDisplayed()
        line("左").assertIsDisplayed()
        line("20 kg × 9回").assertIsDisplayed()
        line("右").assertIsDisplayed()
        line("20 kg × 10, 7回").assertIsDisplayed()
    }

    @Test fun choosingTodayFromAHistoryDayOpensTheRecordTab() {
        launch(listOf(testSet(1, ymd("2026-10-10"))))
        compose.onNodeWithText("履歴").performClick()
        compose.onNodeWithContentDescription("日付を指定").assertDoesNotExist()
        compose.onNode(hasClickLabel("日付を変える")).assertDoesNotExist()
        compose.onNodeWithText(ja("2026-10-10", "2026-10-15", weekday = true)).performClick()
        compose.onNodeWithText("今日").assertDoesNotExist()
        compose.onNodeWithContentDescription("設定").assertDoesNotExist()
        compose.onNodeWithText("記録").assertDoesNotExist()
        compose.onNodeWithText("履歴").assertDoesNotExist()
        compose.onNodeWithContentDescription("1 セット目").assertHasClickAction()
        compose.onNode(hasClickLabel("日付を変える")).performClick()
        pickerShows("10日")
        pick("15日")
        compose.onNodeWithText(todayTitle).assertIsDisplayed()
        compose.onNodeWithText("記録").assertIsSelected()
    }
}
