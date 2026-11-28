package jp.co.deltana.hitoset

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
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

    private fun panel(initial: Draft, onRecord: (SetRecord) -> Unit = {}) = compose.setContent {
        var draft by remember { mutableStateOf(initial) }
        WorkoutTheme {
            RecordPanel(
                ex = builtIn("bench-press"),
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
        panel(Draft(weight = "20", reps = "10"), recorded::add)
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
}
