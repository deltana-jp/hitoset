package jp.co.deltana.hitoset

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import java.time.LocalDate
import java.util.UUID
import jp.co.deltana.hitoset.model.CUSTOM_ID_PREFIX
import jp.co.deltana.hitoset.model.Exercises
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.ui.ExerciseEditor
import jp.co.deltana.hitoset.ui.ExercisePicker
import jp.co.deltana.hitoset.ui.WorkoutTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja")
class ExercisePickerTest {
    @get:Rule val compose = createComposeRule()
    private fun row(date: LocalDate, exerciseId: String) = SetRecord(
        UUID.randomUUID().toString(),
        date,
        exerciseId,
        null,
        null,
        10,
        null,
        null,
        false,
        1_700_000_000_000L
    )

    @Test fun changedExerciseDraftAsksBeforeDiscarding() {
        var closed = false
        compose.setContent {
            WorkoutTheme {
                ExerciseEditor(builtIns, "${CUSTOM_ID_PREFIX}test", null, "新種目", false, {}, {}, {
                    closed = true
                })
            }
        }
        compose.onNodeWithText("種目名").performTextReplacement("変更後")
        compose.onNodeWithText("キャンセル").performClick()
        compose.onNodeWithText("編集を続ける").performClick()
        compose.onNodeWithText("変更後").assertExists()
        compose.runOnIdle { assertFalse(closed) }
        compose.onNodeWithText("キャンセル").performClick()
        compose.onNodeWithText("破棄").performClick()
        compose.runOnIdle { assertTrue(closed) }
    }

    @Test fun searchFiltersList() {
        var picked: String? = null
        compose.setContent {
            WorkoutTheme { ExercisePicker(Exercises.builtIn, { picked = it }, {}, {}, {}) }
        }
        compose.onNodeWithText("種目名で検索").performTextInput("ベンチ")
        compose.onNodeWithText("プランク").assertDoesNotExist()
        compose.onNodeWithText("ベンチプレス").performClick()
        compose.runOnIdle { assertEquals("bench-press", picked) }
    }

    @Test fun hiraganaSearchFindsKatakanaName() {
        var picked: String? = null
        compose.setContent {
            WorkoutTheme { ExercisePicker(Exercises.builtIn, { picked = it }, {}, {}, {}) }
        }
        compose.onNodeWithText("種目名で検索").performTextInput("べんち")
        compose.onNodeWithText("プランク").assertDoesNotExist()
        compose.onNodeWithText("ベンチプレス").performClick()
        compose.runOnIdle { assertEquals("bench-press", picked) }
    }

    // Exactly one kind is chosen, so each chip reads as a radio button, not a checkbox.
    @Test fun kindChipsReadAsRadioButtons() {
        compose.setContent {
            WorkoutTheme {
                ExerciseEditor(builtIns, "${CUSTOM_ID_PREFIX}test", null, "新種目", false, {}, {}, {})
            }
        }
        listOf("重量×回数", "自重×回数").forEach {
            compose.onNodeWithText(it).assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.Role,
                    Role.RadioButton
                )
            )
        }
    }
}
