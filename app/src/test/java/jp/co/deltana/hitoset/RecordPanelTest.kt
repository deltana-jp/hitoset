package jp.co.deltana.hitoset

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import java.time.LocalDate
import jp.co.deltana.hitoset.model.Draft
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.Side
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.ui.LocalToday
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
    private val today = ymd("2026-10-15")

    private fun panel(
        initial: Draft,
        ex: Exercise = builtIn("bench-press"),
        side: Side? = null,
        date: LocalDate = today,
        rows: List<SetRecord> = emptyList(),
        onRecord: (SetRecord) -> Unit = {}
    ) = compose.setContent {
        var draft by remember { mutableStateOf(initial) }
        WorkoutTheme {
            CompositionLocalProvider(LocalToday provides today) {
                RecordPanel(
                    ex = ex,
                    side = side,
                    date = date,
                    rows = rows,
                    saved = draft,
                    recording = false,
                    onDraftChange = { draft = it },
                    onSideChange = {},
                    onRecord = onRecord
                )
            }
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

    @Test fun tappingRepsOpensValuesSheetLikeWeight() {
        panel(Draft(weight = "20", reps = "10"))
        compose.onNodeWithContentDescription("回数 10")
            .assert(hasClickLabel("回数を変える"))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        compose.onNodeWithText("重量（kg）").assertTextContains("20")
        compose.onNodeWithText("回数").performTextReplacement("6")
        compose.onNodeWithText("決定").performClick()
        compose.onNodeWithText("決定").assertDoesNotExist()
        compose.onNodeWithContentDescription("回数 6").assertIsDisplayed()
    }

    private fun chip(label: String) = compose.onNode(hasText(label) and isSelectable())

    @Test fun weightChipsFollowTheSheetUnitAndMatchTheNumericValue() {
        val rows = listOf(10, 15, 20, 25, 30).mapIndexed { index, kg ->
            testSet(index, today, weightMilli = kg * 1000L)
        } + testSet(5, today, weightMilli = 45000, weightUnit = WeightUnit.LB)
        var saved: SetRecord? = null
        panel(Draft(weight = "20.0", reps = "8"), rows = rows) { saved = it }
        compose.onNode(hasClickLabel("値を変える")).performClick()
        chip("10 kg").assertDoesNotExist()
        chip("15 kg").assertExists()
        chip("20 kg").assertIsSelected()
        chip("25 kg").assertExists()
        chip("30 kg").assertExists()
        chip("45 lb").assertDoesNotExist()
        compose.onNodeWithText("単位を lb に変更").performScrollTo().performClick()
        chip("20 kg").assertDoesNotExist()
        chip("45 lb").performClick().assertIsSelected()
        compose.onNodeWithText("重量（lb）").assertTextContains("45")
        compose.onNodeWithText("決定").performClick()
        compose.onNodeWithText("記録する").performClick()
        compose.runOnIdle {
            assertEquals(45000L, saved?.weightMilli)
            assertEquals(WeightUnit.LB, saved?.weightUnit)
        }
    }

    @Test fun switchingToAnUnusedUnitHidesAllWeightChips() {
        panel(Draft(weight = "40", reps = "8"), rows = listOf(testSet(1, today)))
        compose.onNode(hasClickLabel("値を変える")).performClick()
        chip("40 kg").assertIsSelected()
        compose.onNodeWithText("単位を lb に変更").performScrollTo().performClick()
        compose.onNodeWithText("重量（lb）").assertTextContains("40")
        compose.onNode(isSelectable()).assertDoesNotExist()
    }

    @Test fun bodyweightChipsClearAddedLoadAndDisappearWithoutMatchingHistory() {
        val rows = listOf(3, 6, 9, 12).mapIndexed { index, kg ->
            testSet(index, today, "pull-up", kg * 1000L)
        }
        panel(Draft(reps = "8"), ex = builtIn("pull-up"), rows = rows)
        compose.onNode(hasClickLabel("値を変える")).performClick()
        chip("自重").assertIsSelected()
        chip("＋3 kg").assertDoesNotExist()
        chip("＋6 kg").assertExists()
        chip("＋9 kg").assertExists()
        chip("＋12 kg").performClick().assertIsSelected()
        compose.onNodeWithText("加重（kg・任意）").assertTextContains("12")
        chip("自重").performClick().assertIsSelected()
        compose.onNodeWithText("加重（kg・任意）").assertTextContains("")
        compose.onNodeWithText("単位を lb に変更").performScrollTo().performClick()
        compose.onNodeWithText("加重（lb・任意）").assertExists()
        chip("自重").assertDoesNotExist()
        chip("＋12 kg").assertDoesNotExist()
        compose.onNodeWithText("単位を kg に変更").performScrollTo().performClick()
        chip("自重").assertIsSelected()
        chip("＋12 kg").assertExists()
    }

    @Test fun yesterdayUsesARelativeLabelForTheSelectedSide() {
        panel(
            Draft(weight = "20", reps = "10"),
            ex = builtIn("one-arm-dumbbell-row"),
            side = Side.RIGHT,
            date = today.minusDays(1)
        )
        compose.onNodeWithText("右を昨日に記録").assertIsDisplayed()
    }

    @Test fun aPastDayNamesItsDateOnTheRecordButton() {
        panel(
            Draft(weight = "20", reps = "10"),
            ex = builtIn("one-arm-dumbbell-row"),
            side = Side.LEFT,
            date = ymd("2026-10-09")
        )
        compose.onNodeWithText("左を10月9日に記録").assertIsDisplayed()
    }
}
