package jp.co.deltana.hitoset

import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import java.time.Instant
import java.util.TimeZone
import jp.co.deltana.hitoset.model.WeightUnit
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
        assertToday("2026-10-06")
    }

    @After fun restoreZone() {
        TimeZone.setDefault(originalZone)
    }
    private fun await(condition: () -> Boolean) = compose.waitUntil(15000) {
        compose.onAllNodes(isRoot()).fetchSemanticsNodes()
        condition()
    }
    private fun assertToday(date: String) {
        compose.onNodeWithText("今日 ${ja(date, date, weekday = true)}").assertExists()
        compose.onNodeWithText("今日へ").assertDoesNotExist()
    }
    private fun assertYesterday() {
        compose.onNodeWithText(
            "昨日 ${ja("2026-10-06", "2026-10-07", weekday = true)}"
        ).assertExists()
        compose.onNodeWithText("今日へ").assertExists()
    }
    private fun advanceToMidnight() {
        compose.runOnIdle { instant = Instant.parse("2026-10-07T00:00:01Z") }
        compose.mainClock.advanceTimeBy(1200)
        compose.waitForIdle()
    }
    private fun notifySystem(action: String, configure: Intent.() -> Unit = {}) {
        compose.runOnIdle { compose.activity.sendBroadcast(Intent(action).apply(configure)) }
        compose.waitForIdle()
    }
    private fun enterBenchValues() {
        compose.startSet()
        compose.enterValues("重量（kg）" to "22.5", "回数" to "10")
    }
    private fun save(rows: Int, button: String = "記録する") {
        await { !vm.recording }
        compose.onNodeWithText(button).performClick()
        await { vm.error == null && vm.rows.size == rows }
    }

    @Test fun midnightKeepsThePageAndSavesThereUntilReturningToToday() {
        enterBenchValues()
        save(1)
        advanceToMidnight()
        assertYesterday()
        compose.awaitSetLines(1)
        compose.onNodeWithText("記録する").assertDoesNotExist()
        save(2, "昨日に記録")
        assertEquals(List(2) { ymd("2026-10-06") }, vm.rows.map { it.date })

        compose.onNodeWithText("今日へ").performClick()
        assertToday("2026-10-07")
        compose.awaitSetLines(0)
        save(3)
        assertEquals(ymd("2026-10-07"), vm.rows.first().date)
    }

    @Test fun openValuesSheetKeepsPendingInputAndAppliesToTheOriginalDay() {
        enterBenchValues()
        save(1)
        compose.onNode(hasClickLabel("値を変える")).performClick()
        compose.onNodeWithText("単位を lb に変更").performClick()
        compose.onNodeWithText("重量（lb）").performTextReplacement("65")
        compose.onNodeWithText("回数").performTextReplacement("7")
        advanceToMidnight()
        compose.onNodeWithText("重量（lb）").assertTextContains("65")
        compose.onNodeWithText("回数").assertTextContains("7")
        compose.onNodeWithText("決定").performClick()
        assertYesterday()
        compose.onNodeWithText("65 lb").assertExists()
        assertEquals(1, vm.rows.size)
        save(2, "昨日に記録")
        assertEquals(List(2) { ymd("2026-10-06") }, vm.rows.map { it.date })
        assertEquals(listOf(22500L, 65000L), vm.rows.map { it.weightMilli })
        assertEquals(listOf(WeightUnit.KG, WeightUnit.LB), vm.rows.map { it.weightUnit })
        assertEquals(listOf(10, 7), vm.rows.map { it.reps })
    }

    @Test fun unrecordedExerciseKeepsValuesSheetInputAcrossMidnight() {
        enterBenchValues()
        save(1)
        compose.startSet("バーベルスクワット")
        compose.onNode(hasClickLabel("値を変える")).performClick()
        compose.onNodeWithText("重量（kg）").performTextReplacement("60")
        compose.onNodeWithText("回数").performTextReplacement("8")
        advanceToMidnight()
        compose.onNodeWithText("重量（kg）").assertTextContains("60")
        compose.onNodeWithText("回数").assertTextContains("8")
        compose.onNodeWithText("決定").performClick()
        assertYesterday()
        save(2, "昨日に記録")
        val squat = vm.rows.single { it.exerciseId == "barbell-squat" }
        assertEquals(ymd("2026-10-06"), squat.date)
        assertEquals(60000L, squat.weightMilli)
        assertEquals(8, squat.reps)
    }

    @Test fun midnightKeepsTheOpenPickerSelectionOnTheDisplayedDay() {
        compose.openPicker()
        advanceToMidnight()
        compose.onNodeWithText("種目名で検索").assertExists()
        compose.startSet("ビハインドネックラットプルダウン")
        assertEquals(mapOf(ymd("2026-10-06") to "behind-neck-lat-pulldown"), vm.selected)
    }

    @Test fun exerciseCreatedAcrossMidnightIsSelectedOnTheDisplayedDay() {
        compose.openPicker()
        compose.onNodeWithText("種目名で検索").performTextReplacement("斜め懸垂")
        compose.onNodeWithText("新しい種目を作る").performClick()
        compose.onNodeWithText("自重×回数").performClick()
        advanceToMidnight()
        compose.onNodeWithText("種目を保存").performClick()
        await { vm.selected.isNotEmpty() && vm.exercises.any { it.name == "斜め懸垂" } }
        val created = vm.exercises.single { it.name == "斜め懸垂" }
        assertEquals(mapOf(ymd("2026-10-06") to created.id), vm.selected)
    }

    @Test fun midnightKeepsTheOpenPickerAndRecordsTheSelectionOnThePastDay() {
        compose.runOnIdle { vm.record(testSet(1, ymd("2026-10-05"))) }
        await { vm.rows.size == 1 }
        compose.onNodeWithText("履歴").performClick()
        compose.onNodeWithText(ja("2026-10-05", "2026-10-06", weekday = true)).performClick()
        compose.openPicker()
        compose.onNodeWithText("種目名で検索").assertExists()
        advanceToMidnight()
        compose.onNodeWithText("種目名で検索").assertExists()
        compose.startSet("バーベルスクワット")
        assertEquals("barbell-squat", vm.selected[ymd("2026-10-05")])
        compose.enterValues("重量（kg）" to "60", "回数" to "8")
        compose.onNodeWithText("${ja("2026-10-05", "2026-10-07")}に記録").performClick()
        await { vm.rows.size == 2 }
        val squat = vm.rows.single { it.exerciseId == "barbell-squat" }
        assertEquals(ymd("2026-10-05"), squat.date)
        assertEquals(60000L, squat.weightMilli)
    }

    @Test fun timezoneChangeClampsAFuturePageWithoutRedatingSavedRows() {
        compose.runOnIdle { instant = Instant.parse("2026-10-07T00:30:00Z") }
        notifySystem(Intent.ACTION_TIME_CHANGED)
        assertYesterday()
        compose.onNodeWithText("今日へ").performClick()
        assertToday("2026-10-07")
        enterBenchValues()
        save(1)
        // Even if the broadcast arrives before TimeZone.setDefault updates, the intent extra switches today.
        notifySystem(Intent.ACTION_TIMEZONE_CHANGED) {
            putExtra("time-zone", "America/Los_Angeles")
        }
        assertToday("2026-10-06")
        assertEquals(ymd("2026-10-07"), vm.rows.single().date)
        compose.awaitSetLines(0)
        compose.runOnIdle { TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo")) }
        notifySystem(Intent.ACTION_TIMEZONE_CHANGED) { putExtra("time-zone", "Asia/Tokyo") }
        assertYesterday()
        compose.onNodeWithText("今日へ").performClick()
        assertToday("2026-10-07")
        compose.awaitSetLines(1)
        assertEquals(ymd("2026-10-07"), vm.rows.single().date)
    }

    @Test fun dateChangedBroadcastRefreshesTodayAndNextDayResumeKeepsPastDayAndCalendar() {
        compose.runOnIdle { instant = Instant.parse("2026-10-27T08:00:00Z") }
        notifySystem(Intent.ACTION_DATE_CHANGED)
        compose.onNodeWithText(ja("2026-10-06", "2026-10-27", weekday = true)).assertExists()
        compose.onNodeWithText("今日へ").performClick()
        assertToday("2026-10-27")
        compose.onNode(hasClickLabel("日付を変える")).performClick()
        compose.onNode(
            hasText("26日", substring = true) and hasClickAction() and hasAnyAncestor(isDialog())
        ).performClick()
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithText(
            "昨日 ${ja("2026-10-26", "2026-10-27", weekday = true)}"
        ).performClick()
        compose.onNodeWithText("OK").assertExists()
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.runOnIdle { instant = Instant.parse("2026-10-28T08:00:00Z") }
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithText(ja("2026-10-26", "2026-10-28", weekday = true)).assertExists()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        assertToday("2026-10-28")
    }
}
