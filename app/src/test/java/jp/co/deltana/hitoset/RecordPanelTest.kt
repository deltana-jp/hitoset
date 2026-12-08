package jp.co.deltana.hitoset

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import jp.co.deltana.hitoset.model.Draft
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.ui.RecordPanel
import jp.co.deltana.hitoset.ui.WorkoutTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja")
class RecordPanelTest {
    @get:Rule val compose = createComposeRule()

    private fun panel(
        initial: Draft,
        exerciseId: String = "bench-press",
        onRecord: (SetRecord) -> Unit = {}
    ) = compose.setContent {
        var draft by remember { mutableStateOf(initial) }
        WorkoutTheme {
            RecordPanel(
                ex = builtIn(exerciseId),
                side = null,
                date = ymd("2026-10-15"),
                rows = emptyList(),
                saved = draft,
                recording = false,
                onDraftChange = { draft = it },
                onSideChange = {},
                onRecord = onRecord
            )
        }
    }

    @Test fun minimumRepsDisablesOnlyDecrement() {
        panel(Draft(weight = "20", reps = "1"))
        compose.onNodeWithContentDescription("回数を1減らす").assertIsNotEnabled()
        compose.onNodeWithContentDescription("回数を1増やす").assertIsEnabled()
    }

    @Test fun maximumRepsDisablesOnlyIncrement() {
        panel(Draft(weight = "20", reps = "10000"))
        compose.onNodeWithContentDescription("回数を1増やす").assertIsNotEnabled()
        compose.onNodeWithContentDescription("回数を1減らす").assertIsEnabled()
    }

    @Test fun stepperChangesAreRecordedWithoutOpeningSheet() {
        val recorded = mutableListOf<SetRecord>()
        panel(Draft(weight = "20", reps = "10"), onRecord = recorded::add)
        compose.onNodeWithContentDescription("回数を1増やす").performClick()
        compose.onNodeWithContentDescription("回数 11").assertIsDisplayed()
        compose.onNodeWithText("記録する").performClick()
        compose.runOnIdle { assertEquals(listOf(11), recorded.map { it.reps }) }
        compose.onNodeWithContentDescription("回数を1減らす").performClick()
        compose.onNodeWithContentDescription("回数 10").assertIsDisplayed()
        compose.onNodeWithText("記録する").performClick()
        compose.onNodeWithText("決定").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(11, 10), recorded.map { it.reps }) }
    }

    @Test fun missingWeightOpensValuesSheetInsteadOfRecording() {
        var recorded: SetRecord? = null
        panel(Draft(weight = "", weightUnit = WeightUnit.KG, reps = "10")) { recorded = it }
        compose.onNodeWithText("記録する").performClick()
        compose.onNodeWithText("決定").assertIsDisplayed()
        compose.onNodeWithText("重量（kg）").assertIsDisplayed()
        compose.runOnIdle { assertNull(recorded) }
    }

    @Test fun weightStepperChangesKgWithoutOpeningSheet() {
        val recorded = mutableListOf<SetRecord>()
        panel(Draft(weight = "20", reps = "10"), onRecord = recorded::add)
        compose.onNodeWithContentDescription("重量（kg）を2.5増やす").performClick()
        compose.onNodeWithText("22.5 kg").assertIsDisplayed()
        compose.onNodeWithText("記録する").performClick()
        compose.onNodeWithContentDescription("重量（kg）を2.5減らす").performClick()
        compose.onNodeWithText("20 kg").assertIsDisplayed()
        compose.onNodeWithText("記録する").performClick()
        compose.onNodeWithText("決定").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(listOf(22_500L, 20_000L), recorded.map { it.weightMilli })
            assertEquals(listOf(WeightUnit.KG, WeightUnit.KG), recorded.map { it.weightUnit })
        }
    }

    @Test fun weightStepperChangesLbWithoutOpeningSheet() {
        val recorded = mutableListOf<SetRecord>()
        panel(
            Draft(weight = "45", weightUnit = WeightUnit.LB, reps = "10"),
            onRecord = recorded::add
        )
        compose.onNodeWithContentDescription("重量（lb）を5増やす").performClick()
        compose.onNodeWithText("50 lb").assertIsDisplayed()
        compose.onNodeWithText("記録する").performClick()
        compose.onNodeWithContentDescription("重量（lb）を5減らす").performClick()
        compose.onNodeWithText("45 lb").assertIsDisplayed()
        compose.onNodeWithText("記録する").performClick()
        compose.onNodeWithText("決定").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(listOf(50_000L, 45_000L), recorded.map { it.weightMilli })
            assertEquals(listOf(WeightUnit.LB, WeightUnit.LB), recorded.map { it.weightUnit })
        }
    }

    @Test fun weightValueStillOpensValuesSheet() {
        panel(Draft(weight = "20", reps = "10"))
        compose.onNodeWithText("20 kg").performClick()
        compose.onNodeWithText("決定").assertIsDisplayed()
    }

    @Test fun emptyWeightDisablesOnlyDecrementAndStepsUpFromZero() {
        panel(Draft(weight = "", reps = "10"))
        compose.onNodeWithContentDescription("重量（kg）を2.5減らす").assertIsNotEnabled()
        compose.onNodeWithContentDescription("重量（kg）を2.5増やす").assertIsEnabled().performClick()
        compose.onNodeWithText("2.5 kg").assertIsDisplayed()
        compose.onNodeWithContentDescription("重量（kg）を2.5減らす").assertIsNotEnabled()
        compose.onNodeWithContentDescription("重量（kg）を2.5増やす").assertIsEnabled()
    }

    @Test fun weightBelowStepDisablesOnlyDecrement() {
        panel(Draft(weight = "1", reps = "10"))
        compose.onNodeWithContentDescription("重量（kg）を2.5減らす").assertIsNotEnabled()
        compose.onNodeWithContentDescription("重量（kg）を2.5増やす").assertIsEnabled()
    }

    @Test fun weightBetweenStepsDecrementsToPositiveRemainder() {
        panel(Draft(weight = "3", reps = "10"))
        compose.onNodeWithContentDescription("重量（kg）を2.5減らす").performClick()
        compose.onNodeWithText("0.5 kg").assertIsDisplayed()
        compose.onNodeWithContentDescription("重量（kg）を2.5減らす").assertIsNotEnabled()
    }

    @Test fun weightIncrementClampsToMaximumKg() {
        panel(Draft(weight = "1999", reps = "10"))
        compose.onNodeWithContentDescription("重量（kg）を2.5増やす").performClick()
        compose.onNodeWithText("2000 kg").assertIsDisplayed()
        compose.onNodeWithContentDescription("重量（kg）を2.5増やす").assertIsNotEnabled()
        compose.onNodeWithContentDescription("重量（kg）を2.5減らす").assertIsEnabled()
    }

    @Test fun weightIncrementClampsToMaximumLb() {
        panel(Draft(weight = "4998", weightUnit = WeightUnit.LB, reps = "10"))
        compose.onNodeWithContentDescription("重量（lb）を5増やす").performClick()
        compose.onNodeWithText("5000 lb").assertIsDisplayed()
        compose.onNodeWithContentDescription("重量（lb）を5増やす").assertIsNotEnabled()
        compose.onNodeWithContentDescription("重量（lb）を5減らす").assertIsEnabled()
    }

    @Test fun bodyweightStepsToAddedWeightAndBack() {
        val recorded = mutableListOf<SetRecord>()
        panel(Draft(weight = "", reps = "10"), "pull-up", recorded::add)
        compose.onNodeWithText("自重").assertIsDisplayed()
        compose.onNodeWithContentDescription("加重（kg・任意）を2.5減らす").assertIsNotEnabled()
        compose.onNodeWithContentDescription("加重（kg・任意）を2.5増やす").performClick()
        compose.onNodeWithText("自重＋2.5 kg").assertIsDisplayed()
        compose.onNodeWithText("記録する").performClick()
        compose.onNodeWithContentDescription("加重（kg・任意）を2.5減らす").performClick()
        compose.onNodeWithText("自重").assertIsDisplayed()
        compose.onNodeWithContentDescription("加重（kg・任意）を2.5減らす").assertIsNotEnabled()
        compose.onNodeWithText("記録する").performClick()
        compose.onNodeWithText("決定").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(2_500L, null), recorded.map { it.weightMilli }) }
    }

    @Test fun bodyweightBelowStepDecrementsToEmpty() {
        panel(Draft(weight = "1", reps = "10"), "pull-up")
        compose.onNodeWithContentDescription("加重（kg・任意）を2.5減らす").performClick()
        compose.onNodeWithText("自重").assertIsDisplayed()
    }

    @Test fun incrementButtonStaysInPlaceWhenBodyweightGainsAddedWeight() {
        panel(Draft(weight = "", reps = "10"), "pull-up")
        val increment = compose.onNodeWithContentDescription("加重（kg・任意）を2.5増やす")
        compose.onNodeWithText("自重").assertIsDisplayed()
        val before = increment.getBoundsInRoot()
        increment.performClick()
        compose.onNodeWithText("自重＋2.5 kg").assertIsDisplayed()
        val after = increment.getBoundsInRoot()
        assertEquals(before, after)
        val reps = compose.onNodeWithContentDescription("回数を1増やす").getBoundsInRoot()
        assertEquals(reps.left, after.left)
        assertEquals(reps.right, after.right)
    }

    @Test fun tapsBeforeRecompositionKeepWeightAndRepsChanges() {
        panel(Draft(weight = "20", reps = "10"))
        fun clickAction(description: String) = checkNotNull(
            compose.onNodeWithContentDescription(description).fetchSemanticsNode()
                .config[SemanticsActions.OnClick].action
        )
        val increaseWeight = clickAction("重量（kg）を2.5増やす")
        val increaseReps = clickAction("回数を1増やす")
        compose.runOnIdle {
            increaseWeight()
            increaseReps()
            increaseWeight()
            increaseReps()
        }
        compose.onNodeWithText("25 kg").assertIsDisplayed()
        compose.onNodeWithContentDescription("回数 12").assertIsDisplayed()
    }

    @Test fun timeExerciseHasNoWeightStepper() {
        panel(Draft(seconds = "30"), "plank")
        compose.onNodeWithText("30秒").assertIsDisplayed()
        compose.onNodeWithText("−").assertDoesNotExist()
        compose.onNodeWithText("+").assertDoesNotExist()
    }
}
