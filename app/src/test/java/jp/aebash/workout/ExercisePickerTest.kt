package jp.aebash.workout

import java.time.LocalDate

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja")
class ExercisePickerTest {
    @get:Rule val compose = createComposeRule()
    private fun row(date: LocalDate, exerciseId: String) =
        SetRecord(UUID.randomUUID().toString(), date, exerciseId, null, 10, null, false, false)

    @Test fun exerciseDraftClosesWithoutConfirmation() {
        var closed = false
        compose.setContent { HitoTheme { ExerciseEditor(builtIns, "custom-test", null, "新種目", false, {}, {}, { closed = true }) } }
        compose.onNodeWithText("種目名").performTextReplacement("変更後")
        compose.onNodeWithText("キャンセル").performClick()
        compose.onNodeWithText("入力に戻る").assertDoesNotExist()
        compose.runOnIdle { assertTrue(closed) }
    }
    @Test fun recentKeepsLatestFirstWithoutDuplicates() {
        val rows = listOf(
            row(ymd("2026-11-05"), "bench-press"),
            row(ymd("2026-11-05"), "plank"),
            row(ymd("2026-11-04"), "deadlift"),
            row(ymd("2026-11-03"), "bench-press")
        )
        assertEquals(listOf("plank", "bench-press", "deadlift"), recentExercises(rows, builtIns).map { it.id })
    }
    @Test fun recentHonoursLimit() {
        val rows = Exercises.builtIn.take(8).mapIndexed { i, e -> row(ymd("2026-11-05"), e.id) }
        assertEquals(6, recentExercises(rows, builtIns).size)
    }
    @Test fun recentSectionPicksInOneTap() {
        var picked: String? = null
        compose.setContent { HitoTheme { ExercisePicker(builtIns, listOf(builtIn("plank")), { picked = it }, {}, {}, {}) } }
        compose.onNodeWithText("最近つかった種目").assertExists()
        compose.onAllNodesWithText("プランク")[0].performClick()
        compose.runOnIdle { assertEquals("plank", picked) }
    }
    @Test fun searchHidesRecentSection() {
        compose.setContent { HitoTheme { ExercisePicker(builtIns, listOf(builtIn("plank")), {}, {}, {}, {}) } }
        compose.onNodeWithText("種目名で検索").performTextInput("ベンチ")
        compose.onNodeWithText("最近つかった種目").assertDoesNotExist()
        compose.onNodeWithText("ベンチプレス").assertExists()
    }
    @Test fun noRecordsShowsOnlyFullList() {
        compose.setContent { HitoTheme { ExercisePicker(builtIns, emptyList(), {}, {}, {}, {}) } }
        compose.onNodeWithText("最近つかった種目").assertDoesNotExist()
        compose.onNodeWithText("ベンチプレス").assertExists()
    }
}
