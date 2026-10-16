package jp.aebash.workout

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppFlowTest {
    @get:Rule(order = 0) val applicationFactory = ApplicationFactoryIsolationRule()
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()
    @Test fun addDuplicateEditDeleteAndHistory() {
        compose.waitUntil(15000) { compose.onAllNodesWithText("記録を読み込んでいます").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("積み重ねを、手の中に。").assertDoesNotExist()
        compose.onNodeWithText("LOCAL").assertDoesNotExist()
        compose.onNodeWithText("最初のセットを記録しましょう").assertDoesNotExist()
        compose.onNodeWithText("＋ セット追加").performClick()
        compose.onNodeWithText("重量（kg）").performTextInput("40")
        compose.onNodeWithText("保存する").performClick()
        compose.waitUntil(15000) { compose.onAllNodesWithText("1 セット · 1 種目").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(15000) { compose.onAllNodes(hasText("前セット複製") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("前セット複製").performClick()
        compose.waitUntil(15000) { compose.onAllNodesWithText("2 セット · 1 種目").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("records").performScrollToIndex(1)
        compose.onAllNodes(hasText("セット目", substring = true), useUnmergedTree = true)[0].assertTextEquals("2 セット目")
        compose.onNodeWithText("履歴").performClick()
        compose.onNodeWithTag("records").performScrollToIndex(1)
        compose.onAllNodes(hasText("セット目", substring = true), useUnmergedTree = true)[0].assertTextEquals("2 セット目")
        compose.onNodeWithText("今日", useUnmergedTree = true).performClick()
        compose.onNodeWithTag("records").performScrollToIndex(1)
        compose.waitUntil(15000) { compose.onAllNodes(hasText("訂正") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("訂正")[0].performScrollTo().performClick()
        compose.onNodeWithText("回数").performTextReplacement("8")
        compose.onNodeWithText("保存する").performClick()
        compose.waitUntil(15000) { compose.onAllNodesWithText("40 kg × 8 回").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(15000) { compose.onAllNodes(hasText("削除") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("削除")[0].performScrollTo().performClick()
        compose.onNodeWithText("削除する").performClick()
        compose.waitUntil(15000) { compose.onAllNodesWithText("削除する").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("records").performScrollToIndex(0)
        compose.waitUntil(15000) { compose.onAllNodesWithText("1 セット · 1 種目").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("履歴").performClick()
        compose.onNodeWithText("過去の記録").performScrollTo().assertExists()
        compose.onNodeWithTag("records").performScrollToIndex(1)
        compose.onNodeWithText("40 kg × 10 回").assertExists()
    }
}
