package jp.aebash.workout

import java.time.LocalDate

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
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

    // Exactly one kind and one body part is chosen, so each chip reads as a radio button, not a checkbox.
    @Test fun kindAndGroupChipsReadAsRadioButtons() {
        compose.setContent { HitoTheme { ExerciseEditor(builtIns, "custom-test", null, "新種目", false, {}, {}, {}) } }
        listOf("重量×回数", "胸・肩").forEach {
            compose.onNodeWithText(it).assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.RadioButton))
        }
    }
}
