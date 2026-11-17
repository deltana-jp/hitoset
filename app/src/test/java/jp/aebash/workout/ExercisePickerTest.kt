package jp.aebash.workout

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
    private fun row(date: String, position: Long, exerciseId: String) =
        SetRecord(UUID.randomUUID().toString(), date, exerciseId, position, "unknown", null, 10, null, false, false)

    @Test fun exerciseDraftConfirmsOnlyWhileChanged() {
        var closed = false
        compose.setContent { HitoTheme { ExerciseEditor("custom-test", null, "新種目", false, false, {}, {}, { closed = true }) } }
        compose.onNodeWithText("種目名").performTextReplacement("変更後")
        compose.onNodeWithText("キャンセル").performClick()
        compose.onNodeWithText("入力に戻る").performClick()
        compose.runOnIdle { assertFalse(closed) }
        compose.onNodeWithText("種目名").performTextReplacement("新種目")
        compose.onNodeWithText("キャンセル").performClick()
        compose.runOnIdle { assertTrue(closed) }
    }
    @Test fun recentKeepsLatestFirstWithoutDuplicates() {
        val rows = listOf(
            row("2026-11-05", 0, "bench-press"),
            row("2026-11-05", 1, "plank"),
            row("2026-11-04", 0, "deadlift"),
            row("2026-11-03", 0, "bench-press")
        )
        assertEquals(listOf("plank", "bench-press", "deadlift"), recentExercises(rows).map { it.id })
    }
    @Test fun recentSkipsUnknownIdsAndHonoursLimit() {
        val rows = Exercises.all.take(8).mapIndexed { i, e -> row("2026-11-05", i.toLong(), e.id) } +
            row("2026-11-06", 0, "no-such-exercise")
        val recent = recentExercises(rows)
        assertEquals(6, recent.size)
        assertFalse(recent.any { it.id == "no-such-exercise" })
    }
    @Test fun recentSectionPicksInOneTap() {
        var picked: String? = null
        compose.setContent { HitoTheme { ExercisePicker(listOf(Exercises.get("plank")), { picked = it }, {}, {}, {}) } }
        compose.onNodeWithText("最近つかった種目").assertExists()
        compose.onAllNodesWithText("プランク")[0].performClick()
        compose.runOnIdle { assertEquals("plank", picked) }
    }
    @Test fun searchHidesRecentSection() {
        compose.setContent { HitoTheme { ExercisePicker(listOf(Exercises.get("plank")), {}, {}, {}, {}) } }
        compose.onNodeWithText("種目名で検索").performTextInput("ベンチ")
        compose.onNodeWithText("最近つかった種目").assertDoesNotExist()
        compose.onNodeWithText("ベンチプレス").assertExists()
    }
    @Test fun noRecordsShowsOnlyFullList() {
        compose.setContent { HitoTheme { ExercisePicker(emptyList(), {}, {}, {}, {}) } }
        compose.onNodeWithText("最近つかった種目").assertDoesNotExist()
        compose.onNodeWithText("ベンチプレス").assertExists()
    }
}
