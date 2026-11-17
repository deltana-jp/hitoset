package jp.aebash.workout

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
private fun custom(n: Int, name: String, kind: String, group: ExerciseGroup) = Exercise("custom-" + id(n), name, name, kind, group)
private fun Exercise.named(name: String) = copy(ja = name, en = name)
private val pullUp = custom(900, "懸垂", "bodyweight", ExerciseGroup.BACK)
private fun set(n: Int, date: String, position: Long, exerciseId: String = "bench-press", grams: Long? = 40000, reps: Int? = 8,
    seconds: Int? = null, warmup: Boolean = false) =
    SetRecord(id(n), date, exerciseId, position, if (grams != null) "kg" else if (seconds != null) "unknown" else "bodyweight", grams, reps, seconds, false, warmup)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35], qualifiers = "ja")
class CustomExerciseTest {
    private lateinit var db: WorkoutDb
    private lateinit var records: Records
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    @Before fun setup() { db = Room.inMemoryDatabaseBuilder(context, WorkoutDb::class.java).allowMainThreadQueries().build(); records = Records(db) }
    @After fun close() { db.close(); Exercises.custom = emptyList() }

    @Test fun setOfAnAddedExerciseIsSavedOnlyAfterTheExerciseExists() = runBlocking<Unit> {
        val row = set(1, "2026-11-01", 0, pullUp.id, grams = null)
        assertThrows(Exception::class.java) { runBlocking { records.save(row, false) } }
        assertEquals(listOf(pullUp), records.saveExercise(pullUp))
        records.save(row, false)
        assertEquals(listOf(row), records.all())
    }
    @Test fun invalidExercisesAreRejected() = runBlocking<Unit> {
        listOf(pullUp.copy(id = "bench-press"), pullUp.copy(id = "custom-x"), pullUp.named(""), pullUp.named(" 懸垂"),
            pullUp.named("a".repeat(41)), pullUp.named("a\nb"), pullUp.copy(kind = "other"),
            pullUp.named("ベンチプレス")).forEach { bad ->
            assertThrows(Exception::class.java) { runBlocking { records.saveExercise(bad) } }
        }
        assertTrue(records.allExercises().isEmpty())
    }
    @Test fun renameKeepsRecordsButKindIsFixedAndNamesStayUnique() = runBlocking<Unit> {
        records.saveExercise(pullUp)
        val row = set(1, "2026-11-01", 0, pullUp.id, grams = null)
        records.save(row, false)
        records.saveExercise(pullUp.named("チンニング").copy(group = ExerciseGroup.ARMS))
        assertEquals("チンニング", records.allExercises().single().ja)
        assertEquals(listOf(row), records.all())
        assertThrows(Exception::class.java) { runBlocking { records.saveExercise(pullUp.copy(kind = "time")) } }
        val other = custom(901, "チンニング", "weight", ExerciseGroup.BACK)
        assertThrows(Exception::class.java) { runBlocking { records.saveExercise(other) } }
        assertEquals(1, records.allExercises().size)
    }
    @Test fun onlyAnUnusedExerciseCanBeDeleted() = runBlocking<Unit> {
        records.saveExercise(pullUp)
        val row = set(1, "2026-11-01", 0, pullUp.id, grams = null)
        records.save(row, false)
        assertThrows(Exception::class.java) { runBlocking { records.deleteExercise(pullUp.id) } }
        assertEquals(1, records.allExercises().size)
        records.delete(row.id)
        assertTrue(records.deleteExercise(pullUp.id).isEmpty())
    }
    @Test fun backupWithoutAddedExercisesStaysVersion1() = runBlocking<Unit> {
        records.save(set(1, "2026-11-01", 0), false)
        val text = Backup.encode(records.all(), records.allExercises())
        assertTrue(text.contains("\"version\": 1")); assertFalse(text.contains("exercises"))
    }
    @Test fun backupCarriesAddedExercisesToAnotherDevice() = runBlocking<Unit> {
        records.saveExercise(pullUp)
        records.save(set(1, "2026-11-01", 0, pullUp.id, grams = null), false)
        records.save(set(2, "2026-11-01", 0), false)
        val text = Backup.encode(records.all(), records.allExercises())
        assertTrue(text.contains("\"version\": 2"))
        val other = Room.inMemoryDatabaseBuilder(context, WorkoutDb::class.java).allowMainThreadQueries().build()
        try {
            val data = Backup.decode(text)
            assertEquals(2, Records(other).restore(data.sets, data.exercises))
            assertEquals(listOf(pullUp), Records(other).allExercises())
            assertEquals(records.all(), Records(other).all())
            assertEquals(0, Records(other).restore(data.sets, data.exercises))
        } finally { other.close() }
    }
    @Test fun restoreNeverUndoesARenameAndRejectsAChangedKind() = runBlocking<Unit> {
        records.saveExercise(pullUp)
        records.save(set(1, "2026-11-01", 0, pullUp.id, grams = null), false)
        val old = Backup.decode(Backup.encode(records.all(), records.allExercises()))
        records.saveExercise(pullUp.named("チンニング"))
        assertEquals(0, records.restore(old.sets, old.exercises))
        assertEquals("チンニング", records.allExercises().single().ja)
        assertThrows(Exception::class.java) { runBlocking { records.restore(emptyList(), listOf(pullUp.copy(kind = "time"))) } }
    }
    @Test fun fileIsCheckedAgainstItsOwnExercisesNotThisDevice() = runBlocking<Unit> {
        records.saveExercise(pullUp); Exercises.custom = listOf(pullUp)
        val v1 = """{"format":"hitoset","version":1,"sets":[{"id":"${id(1)}","date":"2026-11-01","exerciseId":"${pullUp.id}","position":0,"weightMode":"bodyweight","weightGrams":null,"reps":8,"seconds":null,"perSide":false,"warmup":false}]}"""
        assertThrows(Exception::class.java) { decodeSets(v1) }
        // A failed restore leaves neither the sets nor the exercises of the file behind.
        val unknown = set(2, "2026-11-01", 0, "custom-" + id(999), grams = null)
        val extra = custom(902, "ディップス", "bodyweight", ExerciseGroup.CHEST_SHOULDERS)
        assertThrows(Exception::class.java) { runBlocking { records.restore(listOf(unknown), listOf(extra)) } }
        assertEquals(listOf(pullUp), records.allExercises()); assertTrue(records.all().isEmpty())
    }
    @Test fun restoredExerciseWithATakenNameIsNumberedNotMerged() = runBlocking<Unit> {
        records.saveExercise(pullUp)
        val twin = pullUp.copy(id = "custom-" + id(910))
        val builtInName = custom(911, "ベンチプレス", "weight", ExerciseGroup.CHEST_SHOULDERS)
        val long = custom(912, "あ".repeat(40), "weight", ExerciseGroup.ARMS)
        assertEquals(1, records.restore(listOf(set(1, "2026-11-01", 0, twin.id, grams = null)), listOf(twin, builtInName, long, long.copy(id = "custom-" + id(913)))))
        val names = records.allExercises().associate { it.id to it.ja }
        assertEquals("懸垂", names[pullUp.id]); assertEquals("懸垂 (2)", names[twin.id]); assertEquals("ベンチプレス (2)", names[builtInName.id])
        assertEquals("あ".repeat(36) + " (2)", names["custom-" + id(913)])
        assertEquals(names.size, names.values.distinct().size)
        // Restoring the same file again changes nothing.
        assertEquals(0, records.restore(emptyList(), listOf(twin)))
        assertEquals(names, records.allExercises().associate { it.id to it.ja })
    }
    @Test fun setWithAMissingExerciseIsStillReadAndShown() = runBlocking<Unit> {
        db.openHelper.writableDatabase.execSQL("INSERT INTO sets (id,date,exerciseId,position,weightMode,weightGrams,reps,seconds,perSide,warmup) VALUES ('${id(1)}','2026-11-01','custom-${id(999)}',0,'bodyweight',NULL,8,NULL,0,0)")
        val (sets, custom) = records.snapshots.first()
        assertEquals(1, sets.size); assertTrue(custom.isEmpty())
        assertEquals("不明な種目", Exercises.get(sets.single().exerciseId).ja)
        assertThrows(Exception::class.java) { Rules.validate(sets.single(), Exercises::find) }
        records.delete(sets.single().id)
        assertTrue(records.all().isEmpty())
    }
    @Test fun malformedVersion2FilesAreRejected() {
        val e = """{"id":"${pullUp.id}","name":"懸垂","kind":"bodyweight","group":"BACK"}"""
        assertTrue(Backup.decode("""{"format":"hitoset","version":2,"exercises":[$e],"sets":[]}""").exercises == listOf(pullUp))
        listOf("""{"format":"hitoset","version":2,"sets":[]}""",
            """{"format":"hitoset","version":2,"exercises":[$e,$e],"sets":[]}""",
            """{"format":"hitoset","version":2,"exercises":[${e.replace("bodyweight", "x")}],"sets":[]}""",
            """{"format":"hitoset","version":2,"exercises":[${e.replace("BACK", "Back")}],"sets":[]}""",
            """{"format":"hitoset","version":2,"exercises":[${e.replace("\"懸垂\"", "1")}],"sets":[]}""",
            """{"format":"hitoset","version":3,"exercises":[],"sets":[]}""").forEach {
            assertThrows(Exception::class.java) { Backup.decode(it) }
        }
    }
    @Test fun addedCardioIsNotSentAsStrengthTraining() {
        val run = custom(903, "ランニング", "cardio", ExerciseGroup.CARDIO); Exercises.custom = listOf(run, pullUp)
        val strength = androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING
        assertNotEquals(strength, HealthMapping.sessionType(set(1, "2026-11-01", 0, run.id, grams = null, reps = null, seconds = 600)))
        assertEquals(strength, HealthMapping.sessionType(set(2, "2026-11-01", 0, pullUp.id, grams = null)))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja")
class ProgressTest {
    @get:Rule val compose = createComposeRule()
    private val bench = Exercises.get("bench-press")

    @Test fun lastSetIsTheNewestOnOrBeforeTheDate() {
        val rows = listOf(set(1, "2026-11-03", 0), set(2, "2026-11-01", 0), set(3, "2026-11-01", 1), set(4, "2026-11-01", 0, "plank", null, null, 30))
        assertEquals(id(3), lastSet(rows, "bench-press", "2026-11-02")?.id)
        assertEquals(id(1), lastSet(rows, "bench-press", "2026-11-03")?.id)
        assertNull(lastSet(rows, "bench-press", "2026-10-31"))
    }
    @Test fun weightProgressIgnoresWarmupsAndKeepsDaysOldestFirst() {
        val rows = listOf(set(1, "2026-11-03", 0, grams = 45000), set(2, "2026-11-01", 0, grams = 60000, warmup = true),
            set(3, "2026-11-01", 1, grams = 40000), set(4, "2026-11-02", 0, grams = 50000, warmup = true), set(5, "2026-11-05", 0, "deadlift"))
        val p = progress(rows, bench)
        assertEquals(Metric.WEIGHT, p.metric)
        assertEquals(listOf("2026-11-01" to 40000L, "2026-11-02" to null, "2026-11-03" to 45000L), p.days.map { it.date to it.value })
        assertEquals(listOf("2026-11-01", "2026-11-03"), p.points.map { it.date })
        assertEquals("2026-11-03", p.best?.date)
        assertEquals("45 kg", p.metric.text(p.best!!.value!!).resolve(ApplicationProvider.getApplicationContext<Context>().resources))
    }
    @Test fun metricFollowsWhatWasRecorded() {
        val squat = Exercises.get("bodyweight-squat")
        assertEquals(Metric.REPS, progress(listOf(set(1, "2026-11-01", 0, squat.id, null, 20), set(2, "2026-11-01", 1, squat.id, null, 25)), squat).also {
            assertEquals(25L, it.best?.value)
        }.metric)
        val plank = listOf(set(1, "2026-11-01", 0, "plank", null, null, 30), set(2, "2026-11-01", 1, "plank", null, null, 45))
        assertEquals(Metric.LONGEST to 45L, progress(plank, Exercises.get("plank")).let { it.metric to it.best?.value })
        val bike = plank.map { it.copy(exerciseId = "bike") }
        assertEquals(Metric.TOTAL to 75L, progress(bike, Exercises.get("bike")).let { it.metric to it.best?.value })
        assertNull(progress(emptyList(), bench).best)
    }
    @Test fun oneWeightedSetDoesNotHideBodyweightDays() {
        val squat = Exercises.get("bodyweight-squat")
        val rows = listOf(set(1, "2026-11-01", 0, squat.id, null, 20), set(2, "2026-11-02", 0, squat.id, null, 25), set(3, "2026-11-03", 0, squat.id, 10000, 12))
        val p = progress(rows, squat)
        assertEquals(Metric.REPS, p.metric)
        assertEquals(listOf(20L, 25L, 12L), p.points.map { it.value })
        compose.setContent { HitoTheme { ProgressScreen(squat, rows) {} } }
        compose.onNodeWithText("自己ベスト（最大回数）").assertExists()
        compose.onAllNodes(hasText("推定1RM", substring = true)).assertCountEquals(0)
    }
    @Test fun weightExerciseWithoutAnyWeightFallsBackToReps() {
        val rows = listOf(set(1, "2026-11-01", 0, grams = null, reps = 8), set(2, "2026-11-02", 0, grams = null, reps = 9))
        assertEquals(Metric.REPS to 9L, progress(rows, bench).let { it.metric to it.best?.value })
    }
    @Test fun bestIsTheFirstDayTheValueWasReached() {
        val p = progress(listOf(set(1, "2026-11-01", 0), set(2, "2026-11-02", 0)), bench)
        assertEquals("2026-11-01", p.best?.date)
    }
    @Test fun estimatedMaxUsesWorkSetsUpToTwelveReps() {
        val sets = listOf(set(1, "2026-11-01", 0, grams = 60000, reps = 10), set(2, "2026-11-01", 1, grams = 70000, reps = 1),
            set(3, "2026-11-01", 2, grams = 100000, reps = 5, warmup = true), set(4, "2026-11-01", 3, grams = 40000, reps = 30))
        assertEquals(80000L to id(1), estimatedMax(sets)?.let { it.first to it.second.id })
        assertEquals(70000L, estimatedMax(sets.drop(1))?.first)
        assertNull(estimatedMax(sets.drop(2)))
    }
    @Test fun screenShowsBestEstimateChartAndDays() {
        val rows = listOf(set(1, "2026-11-03", 0, grams = 45000, reps = 6), set(2, "2026-11-01", 0, grams = 40000, reps = 8))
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
        compose.setContent { HitoTheme { ProgressScreen(bench, listOf(set(1, "2026-11-01", 0))) {} } }
        compose.onNodeWithText("2日分の記録がたまると、ここに推移のグラフが出ます。").assertExists()
        compose.onNodeWithTag("chart").assertDoesNotExist()
    }
    @Test fun renameWarnsOnlyWhenSetsWereSentToHealthConnect() {
        val note = hasText("Health Connectに送信済みの3セット", substring = true)
        compose.setContent { HitoTheme { ExerciseEditor(pullUp.id, pullUp, "", true, false, {}, {}, {}, sent = 3) } }
        compose.onAllNodes(note).assertCountEquals(0)
        compose.onNodeWithText("種目名").performTextReplacement("チンニング")
        compose.onAllNodes(note).assertCountEquals(1)
        compose.onNodeWithText("種目名").performTextReplacement("懸垂")
        compose.onAllNodes(note).assertCountEquals(0)
    }
    @Test fun lookupFollowsTheCurrentListOfAddedExercises() {
        try {
            assertNull(Exercises.find(pullUp.id)); assertEquals(26, Exercises.all.size)
            Exercises.custom = listOf(pullUp)
            assertEquals(pullUp, Exercises.find(pullUp.id)); assertEquals(27, Exercises.all.size)
            Exercises.custom = listOf(pullUp.named("チンニング"))
            assertEquals("チンニング", Exercises.get(pullUp.id).ja)
        } finally { Exercises.custom = emptyList() }
        assertNull(Exercises.find(pullUp.id)); assertEquals("ベンチプレス", Exercises.get("bench-press").ja)
    }
    @Test fun newSetStartsFromThePreviousOneWithoutItsWarmupFlag() {
        var saved: SetRecord? = null
        val previous = set(9, "2026-11-01", 3, grams = 42500, reps = 6, warmup = true)
        compose.setContent { HitoTheme { SetEditor(id(1), "2026-11-02", "bench-press", null, false, false, {}, { saved = it }, template = previous) } }
        compose.onNodeWithText("保存する").performClick()
        assertEquals(SetRecord(id(1), "2026-11-02", "bench-press", 0, "kg", 42500, 6, null, false, false), saved)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja")
class CoreFeaturesFlowTest {
    @get:Rule(order = 0) val applicationFactory = ApplicationFactoryIsolationRule()
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()
    @After fun reset() { Exercises.custom = emptyList() }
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
        compose.waitUntil(15000) { compose.onAllNodes(hasText("＋ セット") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("＋ セット").performClick()
        compose.onNodeWithText("回数").assertTextContains("7")
        compose.onNodeWithText("キャンセル").performClick()
        compose.onNodeWithText("破棄する").performClick()
        compose.onNodeWithText("推移").performClick()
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
        assertEquals(listOf("チンニング"), Exercises.custom.map { it.ja })
    }
}
