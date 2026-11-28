package jp.co.deltana.hitoset

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.centerLeft
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import jp.co.deltana.hitoset.data.Backup
import jp.co.deltana.hitoset.data.BackupData
import jp.co.deltana.hitoset.data.Records
import jp.co.deltana.hitoset.data.WorkoutDb
import jp.co.deltana.hitoset.model.CUSTOM_ID_PREFIX
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.Exercises
import jp.co.deltana.hitoset.model.Kind
import jp.co.deltana.hitoset.model.Metric
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.Side
import jp.co.deltana.hitoset.model.progress
import jp.co.deltana.hitoset.model.text
import jp.co.deltana.hitoset.ui.LocalToday
import jp.co.deltana.hitoset.ui.ProgressScreen
import jp.co.deltana.hitoset.ui.WorkoutTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private fun custom(n: Int, name: String, kind: Kind) =
    Exercise(CUSTOM_ID_PREFIX + testId(n), name, kind)
private fun Exercise.named(name: String) = copy(name = name)
private val invertedRow = custom(900, "斜め懸垂", Kind.BODYWEIGHT)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35], qualifiers = "ja")
class CustomExerciseTest {
    private lateinit var db: WorkoutDb
    private lateinit var records: Records
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun setup() {
        db = WorkoutDb.open(context, null)
        records = Records(db)
    }

    @After fun close() {
        db.close()
    }

    @Test fun setOfAnAddedExerciseIsSavedOnlyAfterTheExerciseExists() = runBlocking<Unit> {
        val row = testSet(1, ymd("2026-11-01"), invertedRow.id, weightMilli = null)
        assertStateError("unknown custom exercise", R.string.err_unknown_exercise) {
            runBlocking { records.save(row, false) }
        }
        records.saveExercise(invertedRow)
        assertEquals(invertedRow, records.allExercises().last())
        records.save(row, false)
        assertEquals(listOf(row), records.all())
    }

    @Test fun invalidExercisesAreRejected() = runBlocking<Unit> {
        listOf(
            "built-in id" to (invertedRow.copy(id = "bench-press") to R.string.err_exercise_id),
            "empty name" to (invertedRow.named("") to R.string.err_exercise_name),
            "leading space" to (invertedRow.named(" 斜め懸垂") to R.string.err_exercise_name),
            "trailing space" to (invertedRow.named("斜め懸垂 ") to R.string.err_exercise_name),
            "long name" to (invertedRow.named("a".repeat(41)) to R.string.err_exercise_name),
            "control character" to (invertedRow.named("a\nb") to R.string.err_exercise_name),
            "English name" to (invertedRow.copy(en = "Inverted row") to R.string.err_exercise_name),
            "taken name" to (invertedRow.named("ベンチプレス") to R.string.err_exercise_name_taken),
            "unilateral cardio" to (
                invertedRow.copy(kind = Kind.CARDIO, unilateral = true) to R.string.err_time_fields
                )
        ).forEach { (case, input) ->
            assertInputError(case, input.second) {
                runBlocking { records.saveExercise(input.first) }
            }
        }
        assertEquals(Exercises.builtIn, records.allExercises())
    }

    @Test fun renameKeepsRecordsButKindIsFixedAndNamesStayUnique() = runBlocking<Unit> {
        records.saveExercise(invertedRow)
        val row = testSet(1, ymd("2026-11-01"), invertedRow.id, weightMilli = null)
        records.save(row, false)
        records.saveExercise(invertedRow.named("インバーテッドロウ"))
        assertEquals("インバーテッドロウ", records.allExercises().last().name)
        assertEquals(listOf(row), records.all())
        assertInputError("kind change", R.string.err_kind_fixed) {
            runBlocking { records.saveExercise(invertedRow.copy(kind = Kind.TIME)) }
        }
        assertInputError("unilateral change", R.string.err_kind_fixed) {
            runBlocking { records.saveExercise(invertedRow.copy(unilateral = true)) }
        }
        val other = custom(901, "インバーテッドロウ", Kind.WEIGHT)
        assertInputError("duplicate name", R.string.err_exercise_name_taken) {
            runBlocking { records.saveExercise(other) }
        }
        assertEquals(Exercises.builtIn.size + 1, records.allExercises().size)
    }

    @Test fun onlyAnUnusedExerciseCanBeDeleted() = runBlocking<Unit> {
        records.saveExercise(invertedRow)
        val row = testSet(1, ymd("2026-11-01"), invertedRow.id, weightMilli = null)
        records.save(row, false)
        assertInputError("exercise in use", R.string.err_exercise_in_use) {
            runBlocking { records.deleteExercise(invertedRow.id) }
        }
        assertEquals(invertedRow, records.allExercises().last())
        records.delete(row.id)
        records.deleteExercise(invertedRow.id)
        assertEquals(Exercises.builtIn, records.allExercises())
    }

    @Test fun backupWithoutAddedExercisesHasAnEmptyList() = runBlocking<Unit> {
        records.save(testSet(1, ymd("2026-11-01")), false)
        val text = Backup.encode(records.backup())
        assertTrue(text.contains("\"version\":1"))
        assertTrue(org.json.JSONObject(text).getJSONArray("exercises").length() == 0)
    }

    @Test fun backupCarriesAddedExercisesToAnotherDevice() = runBlocking<Unit> {
        records.saveExercise(invertedRow)
        records.save(testSet(1, ymd("2026-11-01"), invertedRow.id, weightMilli = null), false)
        records.save(testSet(2, ymd("2026-11-01")), false)
        val text = Backup.encode(records.backup())
        assertTrue(text.contains("\"version\":1"))
        val other = WorkoutDb.open(context, null)
        try {
            val data = Backup.decode(text)
            assertEquals(2, Records(other).restore(data))
            assertEquals(records.allExercises(), Records(other).allExercises())
            assertEquals(records.all(), Records(other).all())
        } finally {
            other.close()
        }
    }

    @Test fun restoreReplacesAddedExercisesAndKeepsTheBuiltInOnes() = runBlocking<Unit> {
        records.saveExercise(invertedRow)
        records.save(testSet(1, ymd("2026-11-01"), invertedRow.id, weightMilli = null), false)
        val extra = custom(902, "マッスルアップ", Kind.BODYWEIGHT)
        val extraRow = testSet(2, ymd("2026-11-02"), extra.id, weightMilli = null)
        records.restore(BackupData(listOf(extraRow), listOf(extra)))
        assertEquals(Exercises.builtIn + extra, records.allExercises())
        assertEquals(listOf(extra.id), records.all().map { it.exerciseId })
    }

    @Test fun restoredCustomWithBuiltInNameCoexistsAndSavesUnchanged() = runBlocking<Unit> {
        val legacy = custom(903, "懸垂", Kind.BODYWEIGHT)
        val row = testSet(1, ymd("2026-11-01"), legacy.id, weightMilli = null)
        records.restore(BackupData(listOf(row), listOf(legacy)))
        assertEquals(Exercises.builtIn + legacy, records.allExercises())
        assertEquals(listOf(row), records.all())
        // Saving without renaming stays valid; renaming onto a taken name is blocked.
        records.saveExercise(legacy)
        assertInputError("rename to taken name", R.string.err_exercise_name_taken) {
            runBlocking { records.saveExercise(legacy.named("ベンチプレス")) }
        }
        records.saveExercise(legacy.named("加重懸垂"))
        assertEquals("加重懸垂", records.allExercises().last().name)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja")
class ProgressScreenTest {
    @get:Rule val compose = createComposeRule()
    private val bench = builtIn("bench-press")
    private val today = "2026-11-10"
    private fun show(exercise: Exercise, rows: List<SetRecord>) = compose.setContent {
        CompositionLocalProvider(LocalToday provides ymd(today)) {
            WorkoutTheme { ProgressScreen(exercise, rows) }
        }
    }

    @Test fun oneWeightedSetDoesNotHideBodyweightDays() {
        val squat = builtIn("bodyweight-squat")
        val rows =
            listOf(
                testSet(1, ymd("2026-11-01"), squat.id, null, 20),
                testSet(2, ymd("2026-11-02"), squat.id, null, 25),
                testSet(3, ymd("2026-11-03"), squat.id, 10000, 12)
            )
        val p = progress(rows, squat)
        assertEquals(Metric.MAX_REPS, p.metric)
        assertEquals(listOf(20L, 25L, 12L), p.points.map { it.value })
        show(squat, rows)
        compose.onNodeWithText("自己ベスト（最大回数）").assertExists()
        compose.onAllNodes(hasText("推定1RM", substring = true)).assertCountEquals(0)
    }

    @Test fun screenShowsBestEstimateChartAndDays() {
        val rows =
            listOf(
                testSet(1, ymd("2026-11-03"), weightMilli = 45000, reps = 6),
                testSet(2, ymd("2026-11-01"), weightMilli = 40000, reps = 8)
            )
        show(bench, rows)
        compose.onNodeWithText("自己ベスト（最大重量）").assertExists()
        compose.onAllNodesWithText("45 kg").onFirst().assertExists()
        compose.onNodeWithText(
            "推定1RM 約 54 kg（${ja("2026-11-03", today)} の 45 kg × 6回から）"
        ).assertExists()
        compose.onNodeWithContentDescription(
            "最大重量の推移。2日分。最初 40 kg、最新 45 kg、最高 45 kg"
        ).assertExists()
        compose.onNodeWithText("${ja("2026-11-03", today)}・45 kg").assertExists()
        compose.onNodeWithTag("chart").performTouchInput { click(centerLeft) }
        compose.onNodeWithText("${ja("2026-11-01", today)}・40 kg").assertExists()
        compose.onNodeWithTag("progress").performScrollToIndex(3)
        compose.onNodeWithText("2日分の記録").assertExists()
    }

    @Test fun unilateralProgressStartsOnLeftAndSwitchesToRight() {
        val exercise = builtIn("one-arm-dumbbell-row")
        val date = ymd("2026-11-01")
        show(
            exercise,
            listOf(
                testSet(1, date, exercise.id, weightMilli = 20000).copy(side = Side.LEFT),
                testSet(2, date, exercise.id, weightMilli = 30000).copy(side = Side.RIGHT)
            )
        )
        compose.onNodeWithText("20 kg").assertIsDisplayed()
        compose.onNodeWithText("30 kg").assertDoesNotExist()
        compose.onNodeWithText("右").performClick()
        compose.onNodeWithText("30 kg").assertIsDisplayed()
        compose.onNodeWithText("20 kg").assertDoesNotExist()
    }

    @Test fun oneDayExplainsTheMissingChart() {
        show(bench, listOf(testSet(1, ymd("2026-11-01"))))
        compose.onNodeWithText("2日分の記録がたまると、ここに推移のグラフが出ます。").assertExists()
        compose.onNodeWithTag("chart").assertDoesNotExist()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja-h800dp")
class CoreFeaturesFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private fun shown(text: String) = compose.waitUntil(15000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }
    private fun gone(text: String) = compose.waitUntil(15000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
    }

    @Test fun addExerciseRecordItAndSeeItsProgress() {
        gone("記録を読み込んでいます")
        compose.openPicker()
        compose.onNodeWithText("種目名で検索").performTextInput("斜め懸垂")
        compose.onNodeWithText("新しい種目を作る").performClick()
        compose.onNodeWithText("自重×回数").performClick()
        compose.onNodeWithText("種目を保存").performClick()
        // Saving goes straight on to recording the new exercise.
        shown("記録する")
        compose.onNodeWithText("種目を選ぶ").assertDoesNotExist()
        compose.enterValues("回数" to "7")
        compose.onNodeWithText("記録する").performClick()
        compose.awaitSetLines(1)
        compose.onAllNodesWithText("斜め懸垂")[0].assertExists()
        compose.onNodeWithContentDescription("回数 7").assertExists()
        compose.onNodeWithText("推移").performClick()
        compose.onNodeWithText("自己ベスト（最大回数）").assertExists()
        compose.onNodeWithText("7回").assertExists()
        compose.onNodeWithContentDescription("戻る").performClick()
        // A recorded exercise can be renamed but not deleted.
        compose.onNodeWithText("ほかの種目").performClick()
        compose.onNodeWithText("種目名で検索").performTextInput("斜め懸垂")
        compose.onAllNodesWithText("編集")[0].performClick()
        compose.onNodeWithText("この種目を削除").assertIsNotEnabled()
        compose.onNodeWithText("種目名").performTextReplacement("インバーテッドロウ")
        compose.onNodeWithText("種目を保存").performClick()
        gone("種目を編集")
        shown("インバーテッドロウ")
    }
}
