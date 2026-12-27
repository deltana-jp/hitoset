package jp.co.deltana.hitoset

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.AnnotatedString
import java.time.LocalDate
import jp.co.deltana.hitoset.model.Kind
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.Side
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.ui.DayPickerDialog
import jp.co.deltana.hitoset.ui.LocalToday
import jp.co.deltana.hitoset.ui.SetEditor
import jp.co.deltana.hitoset.ui.WorkoutTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja")
class EditorTest {
    @get:Rule val compose = createComposeRule()
    private val sid = "00000000-0000-0000-0000-000000000001"
    private fun old(exerciseId: String): SetRecord {
        val ex = builtIn(exerciseId)
        return SetRecord(
            sid,
            ymd("2026-10-06"),
            exerciseId,
            if (ex.kind == Kind.WEIGHT) 20000 else null,
            if (ex.kind == Kind.WEIGHT) WeightUnit.KG else null,
            if (ex.kind.timed) null else 10,
            if (ex.kind.timed) 600 else null,
            if (ex.unilateral) Side.LEFT else null,
            false,
            1_700_000_000_000L
        )
    }
    private fun editor(exerciseId: String, close: () -> Unit = {}, save: (SetRecord) -> Unit) =
        compose.setContent {
            WorkoutTheme { SetEditor(builtIn(exerciseId), old(exerciseId), close, save, {}) }
        }

    @Test fun checkboxesHaveLabelsAndIncrementButtonsIdentifyTheirField() {
        var saved: SetRecord? = null
        editor("bench-press") { saved = it }
        compose.onNodeWithContentDescription("重量（kg）を2.5増やす").performScrollTo().performClick()
        compose.onNodeWithText("重量（kg）").assertTextContains("22.5")
        compose.onNodeWithContentDescription("回数を1減らす").performScrollTo().performClick()
        compose.onNodeWithText("回数").assertTextContains("9")
        compose.onNodeWithText(
            "ウォームアップ"
        ).performScrollTo().assertIsOff().performClick().assertIsOn()
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle {
            assertTrue(saved!!.warmup)
            assertEquals(22500L, saved.weightMilli)
            assertEquals(WeightUnit.KG, saved.weightUnit)
        }
    }

    @Test fun editingKeepsIdentity() {
        var saved: SetRecord? = null
        editor("bench-press") { saved = it }
        compose.onNodeWithText("回数").performTextReplacement("6")
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle {
            assertEquals(sid, saved?.id)
            assertEquals(1_700_000_000_000L, saved?.createdAt)
            assertEquals(6, saved?.reps)
        }
    }

    @Test fun cancelDoesNotSave() {
        var saved = false
        var closed = false
        editor("bench-press", close = { closed = true }) { saved = true }
        compose.onNodeWithText("回数").performTextReplacement("8")
        compose.onNodeWithText("キャンセル").performClick()
        compose.onNodeWithText("破棄").performClick()
        compose.runOnIdle {
            assertFalse(saved)
            assertTrue(closed)
        }
    }

    @Test fun cancelWithoutChangesClosesImmediately() {
        var closed = false
        var saved = false
        editor("bench-press", close = { closed = true }) { saved = true }
        compose.onNodeWithText("キャンセル").performClick()
        compose.onNodeWithText("破棄").assertDoesNotExist()
        compose.runOnIdle {
            assertTrue(closed)
            assertFalse(saved)
        }
    }

    @Test fun continuingAfterCancelKeepsChanges() {
        var closed = false
        editor("bench-press", close = { closed = true }) {}
        compose.onNodeWithText("回数").performTextReplacement("8")
        compose.onNodeWithText("キャンセル").performClick()
        compose.onNodeWithText("編集を続ける").performClick()
        compose.onNodeWithText("破棄").assertDoesNotExist()
        compose.onNodeWithText("回数").assertTextContains("8")
        compose.runOnIdle { assertFalse(closed) }
    }

    @Test fun changedDateIsSavedThroughDatePicker() {
        var saved: SetRecord? = null
        compose.setContent {
            CompositionLocalProvider(LocalToday provides ymd("2026-10-15")) {
                WorkoutTheme {
                    SetEditor(builtIn("bench-press"), old("bench-press"), {}, { saved = it }, {})
                }
            }
        }
        compose.onNodeWithText("実施日", substring = true).performClick()
        compose.onNode(hasText("10日", substring = true) and hasClickAction()).performClick()
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle { assertEquals(ymd("2026-10-10"), saved?.date) }
    }

    @Test fun invalidInputStaysOpen() {
        var saved = false
        editor("bench-press") { saved = true }
        compose.onNodeWithText("重量（kg）").performTextReplacement("1.2345")
        compose.onNodeWithText("保存する").performClick()
        compose.onNodeWithText("重量は小数3桁までの数値で入力してください").assertExists()
        compose.runOnIdle { assertFalse(saved) }
    }

    @Test fun weightExerciseNeedsItsWeight() {
        var saved: SetRecord? = null
        editor("bench-press") { saved = it }
        compose.onNodeWithText("重量（kg）").performTextReplacement("")
        compose.onNodeWithText("保存する").performClick()
        compose.onNodeWithText("重量を入力してください").assertExists()
        compose.runOnIdle { assertNull(saved) }
    }

    @Test fun editingClearsTheError() {
        editor("bench-press") {}
        compose.onNodeWithText("重量（kg）").performTextReplacement("")
        compose.onNodeWithText("保存する").performClick()
        compose.onNodeWithText("重量を入力してください").assertExists()
        compose.onNodeWithText("重量（kg）").performTextReplacement("40")
        compose.onNodeWithText("重量を入力してください").assertDoesNotExist()
    }

    @Test fun decimalCommaIsReadAsAPoint() {
        var saved: SetRecord? = null
        editor("bench-press") { saved = it }
        compose.onNodeWithText("重量（kg）").performTextReplacement("62,5")
        compose.onNodeWithText("重量（kg）").assertTextContains("62.5")
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle { assertEquals(62500L, saved?.weightMilli) }
    }

    @Test fun thousandsGroupedCommaIsNotTreatedAsDecimal() {
        var saved: SetRecord? = null
        editor("bench-press") { saved = it }
        compose.onNodeWithText("重量（kg）").performTextReplacement("1,000")
        compose.onNodeWithText("重量（kg）").assertTextContains("1,000")
        compose.onNodeWithText("保存する").performClick()
        compose.onNodeWithText("重量は小数3桁までの数値で入力してください").assertExists()
        compose.runOnIdle { assertNull(saved) }
    }

    @Test fun cardioValidatesSecondsAndSavesCombinedDuration() {
        var saved: SetRecord? = null
        editor("treadmill") { saved = it }
        compose.onNodeWithText("時間（分）").assertTextContains("10")
        compose.onNodeWithContentDescription("時間（秒）を10増やす").performScrollTo().performClick()
        compose.onNodeWithText("時間（秒）").assertTextContains("10")
        compose.onNodeWithText("時間（秒）").performTextReplacement("60")
        compose.onNodeWithText("保存する").performClick()
        compose.onNodeWithText("秒は0〜59の整数で入力してください").assertIsDisplayed()
        compose.runOnIdle { assertNull(saved) }
        compose.onNodeWithText("時間（秒）").performTextReplacement("45")
        compose.onNodeWithText("時間（分）").performTextReplacement("12")
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle { assertEquals(765, saved?.seconds) }
    }

    @Test fun timeSetSavesSeconds() {
        var saved: SetRecord? = null
        editor("plank") { saved = it }
        compose.onNodeWithText("10分 0秒").assertExists()
        compose.onNodeWithContentDescription("時間（秒）を5増やす").performScrollTo().performClick()
        compose.onNodeWithText("10分 5秒").assertExists()
        compose.onNodeWithText("時間（秒）").performTextReplacement("45")
        compose.onNodeWithText("45秒").assertDoesNotExist()
        compose.onNodeWithText("10分 5秒").assertDoesNotExist()
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle {
            assertNull(saved?.weightMilli)
            assertNull(saved?.weightUnit)
            assertEquals(45, saved?.seconds)
            assertNull(saved?.reps)
        }
    }

    @Test fun draftSurvivesSavedStateRestore() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            WorkoutTheme { SetEditor(builtIn("bench-press"), old("bench-press"), {}, {}, {}) }
        }
        compose.onNodeWithText("重量（kg）").performTextReplacement("17.5")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("重量（kg）").assertTextContains("17.5")
    }

    @Test fun bodyweightExerciseTakesAnOptionalAddedWeight() {
        var saved: SetRecord? = null
        editor("push-up") { saved = it }
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle {
            assertNull(saved!!.weightMilli)
            assertNull(saved!!.weightUnit)
            saved = null
        }
        compose.onNodeWithContentDescription("加重（kg・任意）を2.5増やす").performScrollTo().performClick()
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle {
            assertEquals(2500L, saved!!.weightMilli)
            assertEquals(WeightUnit.KG, saved!!.weightUnit)
        }
    }

    @Test fun addedWeightCanBeTypedThroughALeadingZeroAndStepsDownToNone() {
        var saved: SetRecord? = null
        editor("push-up") { saved = it }
        compose.onNodeWithText("加重（kg・任意）").performTextInput("0")
        compose.onNodeWithText("加重（kg・任意）").performTextInput(".5")
        compose.onNodeWithText("加重（kg・任意）").assertTextContains("0.5")
        compose.onNodeWithText("約 ", substring = true).assertDoesNotExist()
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle {
            assertEquals(500L, saved!!.weightMilli)
            assertEquals(WeightUnit.KG, saved!!.weightUnit)
            saved = null
        }
        compose.onNodeWithContentDescription("加重（kg・任意）を2.5減らす").performScrollTo().performClick()
        compose.onNodeWithText("加重（kg・任意）").assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.EditableText,
                AnnotatedString("")
            )
        )
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle {
            assertNull(saved!!.weightMilli)
            assertNull(saved!!.weightUnit)
        }
    }

    @Test fun switchingWeightUnitKeepsNumberAndUsesFiveLbStepWithoutConversion() {
        var saved: SetRecord? = null
        editor("bench-press") { saved = it }
        compose.onNodeWithText("単位を lb に変更").performScrollTo().performClick()
        compose.onNodeWithText("重量（lb）").assertTextContains("20")
        compose.onNodeWithText("約 ", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("重量（lb）を5増やす").performScrollTo().performClick()
        compose.onNodeWithText("重量（lb）").assertTextContains("25")
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle {
            assertEquals(25000L, saved?.weightMilli)
            assertEquals(WeightUnit.LB, saved?.weightUnit)
        }
    }

    @Test fun switchingUnitOnPlainBodyweightSetDoesNotAskToDiscard() {
        var closed = false
        editor("push-up", close = { closed = true }) {}
        compose.onNodeWithText("単位を lb に変更").performScrollTo().performClick()
        compose.onNodeWithText("キャンセル").performClick()
        compose.runOnIdle { assertTrue(closed) }
    }

    @Test fun cardioHasNoWarmUp() {
        editor("treadmill") {}
        compose.onNodeWithText("ウォームアップ").assertDoesNotExist()
    }

    @Test fun sideCanBeCorrected() {
        var saved: SetRecord? = null
        editor("one-arm-dumbbell-row") { saved = it }
        compose.onNodeWithText("右").performClick()
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle { assertEquals(Side.RIGHT, saved?.side) }
    }

    // Restoring saved state keeps the picker open with the day picked so far, and OK then hands back that day.
    @Test fun datePickerKeepsItsPickAcrossRestore() {
        var picked: LocalDate? = null
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            WorkoutTheme {
                var open by rememberSaveable { mutableStateOf(false) }
                TextButton(onClick = { open = true }) { Text("日付を選ぶ") }
                if (open) {
                    DayPickerDialog(
                        ymd("2026-10-06"),
                        onPick = {
                            open = false
                            picked = it
                        },
                        onDismiss = { open = false }
                    )
                }
            }
        }
        compose.onNodeWithText("日付を選ぶ").performClick()
        compose.onNode(hasText("10日", substring = true) and hasClickAction()).performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("OK").performClick()
        compose.runOnIdle { assertEquals(ymd("2026-10-10"), picked) }
        compose.onNodeWithText("OK").assertDoesNotExist()
    }

    @Test fun datePickerDoesNotOfferDaysAfterTodayAndFollowsDateRollover() {
        val today = mutableStateOf(ymd("2026-12-30"))
        compose.setContent {
            WorkoutTheme {
                CompositionLocalProvider(LocalToday provides today.value) {
                    DayPickerDialog(ymd("2026-12-30"), onPick = {}, onDismiss = {})
                }
            }
        }
        compose.onNode(hasText("31日", substring = true) and hasClickAction()).assertIsNotEnabled()
        today.value = ymd("2027-01-01")
        compose.waitForIdle()
        compose.onNode(
            hasText("31日", substring = true) and hasClickAction() and
                androidx.compose.ui.test.isEnabled()
        ).assertIsDisplayed()
    }

    @Test fun busyEditorBlocksSaveDeleteAndCancel() {
        compose.setContent {
            WorkoutTheme {
                SetEditor(builtIn("bench-press"), old("bench-press"), {}, {}, {}, busy = true)
            }
        }
        compose.onNodeWithText("保存する").assertIsNotEnabled()
        compose.onNodeWithText("削除").assertIsNotEnabled()
        compose.onNodeWithText("キャンセル").assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "ja-w1000dp-h300dp")
    fun wideShortWindowCapsDialogWidthAndScrollsToSave() {
        var saved: SetRecord? = null
        editor("bench-press") { saved = it }
        val saveBounds = compose.onNodeWithText("保存する")
            .performScrollTo()
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInWindow
        assertTrue("Save button width=${saveBounds.width}", saveBounds.width <= 560f)
        compose.onNodeWithText("重量（kg）").performScrollTo().performTextReplacement("42.5")
        compose.onNodeWithText("保存する").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(42500L, saved?.weightMilli) }
    }
}
