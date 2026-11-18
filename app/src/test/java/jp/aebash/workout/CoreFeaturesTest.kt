package jp.aebash.workout

import java.time.LocalDate

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private fun id(n: Int) = "00000000-0000-0000-0000-%012d".format(n)
private fun custom(n: Int, name: String, kind: Kind, group: ExerciseGroup) = Exercise("custom-" + id(n), name, kind, group)
private fun Exercise.named(name: String) = copy(name = name)
private val pullUp = custom(900, "懸垂", Kind.BODYWEIGHT, ExerciseGroup.BACK)
private fun set(n: Int, date: LocalDate, exerciseId: String = "bench-press", grams: Long? = 40000, reps: Int? = 8,
    seconds: Int? = null, warmup: Boolean = false) =
    SetRecord(id(n), date, exerciseId, grams, reps, seconds, false, warmup)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35], qualifiers = "ja")
class CustomExerciseTest {
    private lateinit var db: WorkoutDb
    private lateinit var records: Records
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    @Before fun setup() { db = WorkoutDb.open(context, null); records = Records(db) }
    @After fun close() { db.close() }

    @Test fun setOfAnAddedExerciseIsSavedOnlyAfterTheExerciseExists() = runBlocking<Unit> {
        val row = set(1, ymd("2026-11-01"), pullUp.id, grams = null)
        assertThrows(Exception::class.java) { runBlocking { records.save(row, false) } }
        assertEquals(pullUp, records.saveExercise(pullUp).last())
        records.save(row, false)
        assertEquals(listOf(row), records.all())
    }
    @Test fun invalidExercisesAreRejected() = runBlocking<Unit> {
        listOf(pullUp.copy(id = "bench-press"), pullUp.named(""), pullUp.named(" 懸垂"),
            pullUp.named("a".repeat(41)), pullUp.named("a\nb"), pullUp.copy(en = "Pull-up"),
            pullUp.named("ベンチプレス")).forEach { bad ->
            assertThrows(Exception::class.java) { runBlocking { records.saveExercise(bad) } }
        }
        assertEquals(Exercises.builtIn, records.allExercises())
    }
    @Test fun renameKeepsRecordsButKindIsFixedAndNamesStayUnique() = runBlocking<Unit> {
        records.saveExercise(pullUp)
        val row = set(1, ymd("2026-11-01"), pullUp.id, grams = null)
        records.save(row, false)
        records.saveExercise(pullUp.named("チンニング").copy(group = ExerciseGroup.ARMS))
        assertEquals("チンニング", records.allExercises().last().name)
        assertEquals(listOf(row), records.all())
        assertThrows(Exception::class.java) { runBlocking { records.saveExercise(pullUp.copy(kind = Kind.TIME)) } }
        val other = custom(901, "チンニング", Kind.WEIGHT, ExerciseGroup.BACK)
        assertThrows(Exception::class.java) { runBlocking { records.saveExercise(other) } }
        assertEquals(Exercises.builtIn.size + 1, records.allExercises().size)
    }
    @Test fun onlyAnUnusedExerciseCanBeDeleted() = runBlocking<Unit> {
        records.saveExercise(pullUp)
        val row = set(1, ymd("2026-11-01"), pullUp.id, grams = null)
        records.save(row, false)
        assertThrows(Exception::class.java) { runBlocking { records.deleteExercise(pullUp.id) } }
        assertEquals(pullUp, records.allExercises().last())
        records.delete(row.id)
        assertEquals(Exercises.builtIn, records.deleteExercise(pullUp.id))
    }
    @Test fun backupWithoutAddedExercisesHasAnEmptyList() = runBlocking<Unit> {
        records.save(set(1, ymd("2026-11-01")), false)
        val text = records.backup().let { Backup.encode(it.sets, it.exercises) }
        assertTrue(text.contains("\"version\":1")); assertTrue(org.json.JSONObject(text).getJSONArray("exercises").length() == 0)
    }
    @Test fun backupCarriesAddedExercisesToAnotherDevice() = runBlocking<Unit> {
        records.saveExercise(pullUp)
        records.save(set(1, ymd("2026-11-01"), pullUp.id, grams = null), false)
        records.save(set(2, ymd("2026-11-01")), false)
        val text = records.backup().let { Backup.encode(it.sets, it.exercises) }
        assertTrue(text.contains("\"version\":1"))
        val other = WorkoutDb.open(context, null)
        try {
            val data = Backup.decode(text)
            assertEquals(2, Records(other).restore(data))
            assertEquals(records.allExercises(), Records(other).allExercises())
            assertEquals(records.all(), Records(other).all())
        } finally { other.close() }
    }
    @Test fun restoreReplacesAddedExercisesAndKeepsTheBuiltInOnes() = runBlocking<Unit> {
        records.saveExercise(pullUp)
        records.save(set(1, ymd("2026-11-01"), pullUp.id, grams = null), false)
        val extra = custom(902, "ディップス", Kind.BODYWEIGHT, ExerciseGroup.CHEST_SHOULDERS)
        records.restore(BackupData(listOf(set(2, ymd("2026-11-02"), extra.id, grams = null)), listOf(extra)))
        assertEquals(Exercises.builtIn + extra, records.allExercises())
        assertEquals(listOf(extra.id), records.all().map { it.exerciseId })
    }
    @Test fun fileIsCheckedAgainstTheBuiltInExercisesAndItsOwn() {
        val e = """{"id":"${pullUp.id}","name":"懸垂","kind":"BODYWEIGHT","group":"BACK"}"""
        fun file(exercises: String, exerciseId: String) = """{"format":"hitoset","version":1,"exercises":[$exercises],"sets":[{"id":"${id(1)}","date":"2026-11-01","exerciseId":"$exerciseId","position":0,"weightGrams":null,"reps":8,"seconds":null,"perSide":false,"warmup":false}]}"""
        assertEquals(pullUp.id, decodeSets(file(e, pullUp.id)).single().exerciseId)
        assertEquals("push-up", decodeSets(file("", "push-up")).single().exerciseId)
        assertThrows(Exception::class.java) { decodeSets(file("", pullUp.id)) }
        // An added exercise may not take a built-in name.
        assertThrows(Exception::class.java) { decodeSets(file(e.replace("懸垂", "ベンチプレス"), pullUp.id)) }
    }
    @Test fun malformedFilesAndEarlierVersionsAreRejected() {
        val e = """{"id":"${pullUp.id}","name":"懸垂","kind":"BODYWEIGHT","group":"BACK"}"""
        assertTrue(Backup.decode("""{"format":"hitoset","version":1,"exercises":[$e],"sets":[]}""").exercises == listOf(pullUp))
        listOf("""{"format":"hitoset","version":1,"sets":[]}""",
            """{"format":"hitoset","version":1,"exercises":[$e,$e],"sets":[]}""",
            """{"format":"hitoset","version":1,"exercises":[${e.replace("BODYWEIGHT", "x")}],"sets":[]}""",
            """{"format":"hitoset","version":1,"exercises":[${e.replace("BACK", "Back")}],"sets":[]}""",
            """{"format":"hitoset","version":1,"exercises":[${e.replace("\"懸垂\"", "1")}],"sets":[]}""",
            """{"format":"hitoset","version":2,"exercises":[],"sets":[]}""").forEach {
            assertThrows(Exception::class.java) { Backup.decode(it) }
        }
    }

}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja")
class ProgressTest {
    @get:Rule val compose = createComposeRule()
    private val bench = builtIn("bench-press")

    @Test fun lastSetIsTheNewestOnOrBeforeTheDate() {
        val rows = listOf(set(1, ymd("2026-11-03")), set(2, ymd("2026-11-01")), set(3, ymd("2026-11-01")), set(4, ymd("2026-11-01"), "plank", null, null, 30))
        assertEquals(id(3), lastSet(rows, "bench-press", ymd("2026-11-02"))?.id)
        assertEquals(id(1), lastSet(rows, "bench-press", ymd("2026-11-03"))?.id)
        assertNull(lastSet(rows, "bench-press", ymd("2026-10-31")))
    }
    @Test fun weightProgressIgnoresWarmupsAndKeepsDaysOldestFirst() {
        val rows = listOf(set(1, ymd("2026-11-03"), grams = 45000), set(2, ymd("2026-11-01"), grams = 60000, warmup = true),
            set(3, ymd("2026-11-01"), grams = 40000), set(4, ymd("2026-11-02"), grams = 50000, warmup = true), set(5, ymd("2026-11-05"), "deadlift"))
        val p = progress(rows, bench)
        assertEquals(Metric.WEIGHT, p.metric)
        assertEquals(listOf(ymd("2026-11-01") to 40000L, ymd("2026-11-02") to null, ymd("2026-11-03") to 45000L), p.days.map { it.date to it.value })
        assertEquals(listOf(ymd("2026-11-01"), ymd("2026-11-03")), p.points.map { it.date })
        assertEquals(ymd("2026-11-03"), p.best?.date)
        assertEquals("45 kg", p.metric.text(p.best!!.value!!).resolve(ApplicationProvider.getApplicationContext<Context>().resources))
    }
    @Test fun metricFollowsWhatWasRecorded() {
        val squat = builtIn("bodyweight-squat")
        assertEquals(Metric.REPS, progress(listOf(set(1, ymd("2026-11-01"), squat.id, null, 20), set(2, ymd("2026-11-01"), squat.id, null, 25)), squat).also {
            assertEquals(25L, it.best?.value)
        }.metric)
        val plank = listOf(set(1, ymd("2026-11-01"), "plank", null, null, 30), set(2, ymd("2026-11-01"), "plank", null, null, 45))
        assertEquals(Metric.LONGEST to 45L, progress(plank, builtIn("plank")).let { it.metric to it.best?.value })
        val bike = plank.map { it.copy(exerciseId = "bike") }
        assertEquals(Metric.TOTAL to 75L, progress(bike, builtIn("bike")).let { it.metric to it.best?.value })
        assertNull(progress(emptyList(), bench).best)
    }
    @Test fun oneWeightedSetDoesNotHideBodyweightDays() {
        val squat = builtIn("bodyweight-squat")
        val rows = listOf(set(1, ymd("2026-11-01"), squat.id, null, 20), set(2, ymd("2026-11-02"), squat.id, null, 25), set(3, ymd("2026-11-03"), squat.id, 10000, 12))
        val p = progress(rows, squat)
        assertEquals(Metric.REPS, p.metric)
        assertEquals(listOf(20L, 25L, 12L), p.points.map { it.value })
        compose.setContent { HitoTheme { ProgressScreen(squat, rows) {} } }
        compose.onNodeWithText("自己ベスト（最大回数）").assertExists()
        compose.onAllNodes(hasText("推定1RM", substring = true)).assertCountEquals(0)
    }
    @Test fun theKindAloneDecidesTheMetric() {
        assertEquals(Metric.WEIGHT, progress(emptyList(), bench).metric)
        val loaded = listOf(set(1, ymd("2026-11-01"), "push-up", grams = 10000, reps = 8), set(2, ymd("2026-11-02"), "push-up", grams = null, reps = 12))
        assertEquals(Metric.REPS to 12L, progress(loaded, builtIn("push-up")).let { it.metric to it.best?.value })
    }
    @Test fun bestIsTheFirstDayTheValueWasReached() {
        val p = progress(listOf(set(1, ymd("2026-11-01")), set(2, ymd("2026-11-02"))), bench)
        assertEquals(ymd("2026-11-01"), p.best?.date)
    }
    @Test fun estimatedMaxUsesWorkSetsUpToTwelveReps() {
        val sets = listOf(set(1, ymd("2026-11-01"), grams = 60000, reps = 10), set(2, ymd("2026-11-01"), grams = 70000, reps = 1),
            set(3, ymd("2026-11-01"), grams = 100000, reps = 5, warmup = true), set(4, ymd("2026-11-01"), grams = 40000, reps = 30))
        assertEquals(80000L to id(1), estimatedMax(sets)?.let { it.first to it.second.id })
        assertEquals(70000L, estimatedMax(sets.drop(1))?.first)
        assertNull(estimatedMax(sets.drop(2)))
    }
    @Test fun screenShowsBestEstimateChartAndDays() {
        val rows = listOf(set(1, ymd("2026-11-03"), grams = 45000, reps = 6), set(2, ymd("2026-11-01"), grams = 40000, reps = 8))
        compose.setContent { HitoTheme { ProgressScreen(bench, rows) {} } }
        compose.onNodeWithText("自己ベスト（最大重量）").assertExists()
        compose.onAllNodesWithText("45 kg").onFirst().assertExists()
        compose.onNodeWithText("推定1RM 約 54 kg（2026-11-03 の 45 kg × 6 回から）").assertExists()
        compose.onNodeWithContentDescription("最大重量の推移。2日分。最初 40 kg、最新 45 kg、最高 45 kg").assertExists()
        compose.onNodeWithText("2026-11-03 · 45 kg").assertExists()
        compose.onNodeWithTag("chart").performTouchInput { click(centerLeft) }
        compose.onNodeWithText("2026-11-01 · 40 kg").assertExists()
        compose.onNodeWithTag("progress").performScrollToIndex(3)
        compose.onNodeWithText("2日分の記録").assertExists()
    }
    @Test fun oneDayExplainsTheMissingChart() {
        compose.setContent { HitoTheme { ProgressScreen(bench, listOf(set(1, ymd("2026-11-01")))) {} } }
        compose.onNodeWithText("2日分の記録がたまると、ここに推移のグラフが出ます。").assertExists()
        compose.onNodeWithTag("chart").assertDoesNotExist()
    }

    @Test fun newSetStartsFromThePreviousOneWithoutItsWarmupFlag() {
        var saved: SetRecord? = null
        val previous = set(9, ymd("2026-11-01"), grams = 42500, reps = 6, warmup = true)
        compose.setContent { HitoTheme { SetEditor(id(1), ymd("2026-11-02"), builtIn("bench-press"), null, false, {}, { saved = it }, template = previous) } }
        compose.onNodeWithText("保存する").performClick()
        assertEquals(SetRecord(id(1), ymd("2026-11-02"), "bench-press", 42500, 6, null, false, false), saved)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja")
class CoreFeaturesFlowTest {
    @get:Rule(order = 0) val applicationFactory = ApplicationFactoryIsolationRule()
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()
    private fun shown(text: String) = compose.waitUntil(15000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun gone(text: String) = compose.waitUntil(15000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }

    @Test fun addExerciseRecordItAndSeeItsProgress() {
        gone("記録を読み込んでいます")
        compose.onNodeWithText("＋ 種目を追加").performClick()
        compose.onNodeWithText("種目名で検索").performTextInput("懸垂")
        compose.onNodeWithText("＋ 新しい種目を作る").performClick()
        compose.onNodeWithText("自重×回数").performClick()
        compose.onNodeWithText("背中").performClick()
        compose.onNodeWithText("種目を保存").performClick()
        // Saving goes straight on to the first set of the new exercise.
        shown("セットを追加")
        compose.onNodeWithText("種目を選ぶ").assertDoesNotExist()
        compose.onNodeWithText("回数").performTextReplacement("7")
        compose.onNodeWithText("保存する").performClick()
        shown("1 セット · 1 種目")
        compose.onNodeWithText("懸垂").assertExists()
        // The next set opens with the previous values.
        compose.waitUntil(15000) { compose.onAllNodes(hasText("追加") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("追加").performScrollTo()
        compose.onNodeWithText("1セット記録しました").assertIsDisplayed()
        compose.onNodeWithText("追加").performClick()
        compose.onNodeWithText("回数").assertTextContains("7")
        compose.onNodeWithText("キャンセル").performClick()
        compose.onNodeWithText("破棄する").assertDoesNotExist()
        compose.onNodeWithText("推移").performScrollTo().performClick()
        compose.onNodeWithText("自己ベスト（最大回数）").assertExists()
        compose.onNodeWithText("7 回").assertExists()
        compose.onNodeWithText("閉じる").performClick()
        // A recorded exercise can be renamed but not deleted.
        compose.onNodeWithText("＋ 種目を追加").performClick()
        compose.onAllNodesWithText("編集")[0].performClick()
        compose.onNodeWithText("この種目を削除").assertIsNotEnabled()
        compose.onNodeWithText("種目名").performTextReplacement("チンニング")
        compose.onNodeWithText("種目を保存").performClick()
        gone("種目を編集")
        compose.onAllNodesWithText("チンニング")[0].assertExists()
    }
}
