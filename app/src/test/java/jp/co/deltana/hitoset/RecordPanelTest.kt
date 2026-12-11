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
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
        onRecord: (SetRecord) -> Unit = {}
    ) = compose.setContent {
        var draft by remember { mutableStateOf(initial) }
        WorkoutTheme {
            CompositionLocalProvider(LocalToday provides today) {
                RecordPanel(
                    ex = ex,
                    side = side,
                    date = date,
                    rows = emptyList(),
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
