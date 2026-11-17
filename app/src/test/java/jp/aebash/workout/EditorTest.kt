package jp.aebash.workout

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja")
class EditorTest {
    @get:Rule val compose = createComposeRule()
    @Test fun checkboxesHaveLabelsAndIncrementButtonsIdentifyTheirField() {
        var saved: SetRecord? = null
        compose.setContent { HitoTheme { SetEditor("00000000-0000-0000-0000-000000000001", "2026-10-06", "bench-press", null, false, false, {}, { saved = it }) } }
        compose.onNodeWithContentDescription("重量（kg）を2.5増やす").performScrollTo().performClick()
        compose.onNodeWithText("重量（kg）").assertTextContains("2.5")
        compose.onNodeWithContentDescription("回数を1減らす").performScrollTo().performClick()
        compose.onNodeWithText("回数").assertTextContains("9")
        compose.onNodeWithText("左右それぞれ").performScrollTo().assertIsOff().performClick().assertIsOn()
        compose.onNodeWithText("ウォームアップ").performScrollTo().assertIsOff().performClick().assertIsOn()
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle { assertTrue(saved!!.warmup); assertTrue(saved!!.perSide) }
    }
    @Test fun saveNumericalSet() {
        var saved: SetRecord? = null
        compose.setContent { HitoTheme { SetEditor("00000000-0000-0000-0000-000000000001", "2026-10-06", "bench-press", null, false, false, {}, { saved = it }) } }
        compose.onNodeWithText("重量（kg）").performTextInput("22.5")
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle { assertEquals(22500L, saved?.weightGrams); assertEquals(10, saved?.reps) }
    }
    @Test fun cancelDoesNotSave() {
        var saved = false; var closed = false
        compose.setContent { HitoTheme { SetEditor("00000000-0000-0000-0000-000000000001", "2026-10-06", "bench-press", null, false, false, { closed = true }, { saved = true }) } }
        compose.onNodeWithText("キャンセル").performClick()
        compose.onNodeWithText("破棄する").assertDoesNotExist()
        compose.runOnIdle { assertFalse(saved); assertTrue(closed) }
    }
    @Test fun invalidInputStaysOpen() {
        var saved = false
        compose.setContent { HitoTheme { SetEditor("00000000-0000-0000-0000-000000000001", "2026-10-06", "bench-press", null, false, false, {}, { saved = true }) } }
        compose.onNodeWithText("重量（kg）").performTextInput("1.2345")
        compose.onNodeWithText("保存する").performClick()
        compose.onNodeWithText("重量は小数3桁までの数値で入力してください").assertExists()
        compose.runOnIdle { assertFalse(saved) }
    }
    @Test fun changedDraftClosesWithoutConfirmation() {
        var closed = false
        compose.setContent { HitoTheme { SetEditor("draft", "2026-10-06", "bench-press", null, false, false, { closed = true }, {}) } }
        compose.onNodeWithText("回数").performTextReplacement("8")
        compose.onNodeWithText("キャンセル").performClick()
        compose.onNodeWithText("入力に戻る").assertDoesNotExist()
        compose.runOnIdle { assertTrue(closed) }
    }
    @Test fun cardioValidatesSecondsAndSavesCombinedDuration() {
        var saved: SetRecord? = null
        compose.setContent { HitoTheme { SetEditor("00000000-0000-0000-0000-000000000001", "2026-10-06", "treadmill", null, false, false, {}, { saved = it }) } }
        compose.onNodeWithText("時間（分）").assertTextContains("10")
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
        compose.setContent { HitoTheme { SetEditor("00000000-0000-0000-0000-000000000001", "2026-10-06", "plank", null, false, false, {}, { saved = it }) } }
        compose.onNodeWithText("時間（秒）").performTextReplacement("45")
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle { assertEquals(45, saved?.seconds); assertNull(saved?.reps); assertNull(saved?.weightGrams) }
    }
    @Test fun editingKeepsIdentity() {
        var saved: SetRecord? = null
        val old = SetRecord("00000000-0000-0000-0000-000000000001", "2026-10-06", "bench-press", 4, 40000, 8, null, false, false)
        compose.setContent { HitoTheme { SetEditor(old.id, old.date, old.exerciseId, old, false, true, {}, { saved = it }) } }
        compose.onNodeWithText("回数").performTextReplacement("6")
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle { assertEquals(old.id, saved?.id); assertEquals(6, saved?.reps); assertEquals(4L, saved?.position) }
    }
    @Test fun busyPreventsResubmission() {
        compose.setContent { HitoTheme { SetEditor("00000000-0000-0000-0000-000000000001", "2026-10-06", "bench-press", null, true, false, {}, {}) } }
        compose.onNodeWithText("保存中…").assertIsNotEnabled()
        compose.onNodeWithText("キャンセル").assertIsNotEnabled()
    }
    @Test fun draftSurvivesSavedStateRestore() {
        val restoration = androidx.compose.ui.test.junit4.StateRestorationTester(compose)
        restoration.setContent { HitoTheme { SetEditor("00000000-0000-0000-0000-000000000001", "2026-10-06", "bench-press", null, false, false, {}, {}) } }
        compose.onNodeWithText("重量（kg）").performTextInput("17.5")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("重量（kg）").assertTextContains("17.5")
    }

    // The exercise's kind decides the inputs: no weight mode to pick, a weight exercise needs its load.
    @Test fun weightExerciseNeedsItsWeightAndOffersNoWeightMode() {
        var saved: SetRecord? = null
        compose.setContent { HitoTheme { SetEditor("00000000-0000-0000-0000-000000000001", "2026-10-06", "bench-press", null, false, false, {}, { saved = it }) } }
        compose.onNodeWithText("自重").assertDoesNotExist()
        compose.onNodeWithText("保存する").performClick()
        compose.onNodeWithText("重量を入力してください").assertExists()
        compose.runOnIdle { assertNull(saved) }
    }
    @Test fun bodyweightExerciseTakesAnOptionalAddedWeight() {
        var saved: SetRecord? = null
        compose.setContent { HitoTheme { SetEditor("00000000-0000-0000-0000-000000000001", "2026-10-06", "push-up", null, false, false, {}, { saved = it }) } }
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle { assertNull(saved!!.weightGrams); saved = null }
        compose.onNodeWithContentDescription("加重（kg・任意）を2.5増やす").performScrollTo().performClick()
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle { assertEquals(2500L, saved!!.weightGrams) }
    }
    @Test fun addedWeightCanBeTypedThroughALeadingZeroAndStepsDownToNone() {
        var saved: SetRecord? = null
        compose.setContent { HitoTheme { SetEditor("00000000-0000-0000-0000-000000000001", "2026-10-06", "push-up", null, false, false, {}, { saved = it }) } }
        compose.onNodeWithText("加重（kg・任意）").performTextInput("0")
        compose.onNodeWithText("加重（kg・任意）").performTextInput(".5")
        compose.onNodeWithText("加重（kg・任意）").assertTextContains("0.5")
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle { assertEquals(500L, saved!!.weightGrams); saved = null }
        compose.onNodeWithContentDescription("加重（kg・任意）を2.5減らす").performScrollTo().performClick()
        compose.onNodeWithText("加重（kg・任意）").assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.EditableText, androidx.compose.ui.text.AnnotatedString("")))
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle { assertNull(saved!!.weightGrams) }
    }
    @Test fun cardioHasNoWarmUp() {
        compose.setContent { HitoTheme { SetEditor("00000000-0000-0000-0000-000000000001", "2026-10-06", "treadmill", null, false, false, {}, {}) } }
        compose.onNodeWithText("ウォームアップ").assertDoesNotExist()
    }
}
