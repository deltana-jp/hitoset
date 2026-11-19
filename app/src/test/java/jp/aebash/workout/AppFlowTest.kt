package jp.aebash.workout

import java.time.LocalDate

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja")
class AppFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private fun shown(text: String) = compose.waitUntil(15000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun gone(text: String) = compose.waitUntil(15000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }
    private fun enabled(text: String) = compose.waitUntil(15000) { compose.onAllNodes(hasText(text) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }

    @Test fun recordTodayThenReadAndEditItFromTheHistory() {
        gone("記録を読み込んでいます")
        // 記録: today's input, grouped under the exercise.
        compose.onNodeWithText("今日の記録はまだありません。").assertExists()
        compose.startSet()
        compose.onNodeWithText("実施日", substring = true).assertHasNoClickAction()
        compose.onNodeWithText("重量（kg）").performTextInput("40")
        compose.onNodeWithText("保存する").performClick()
        compose.awaitSetLines(1)
        enabled("前のセットをコピー")
        val repeat = compose.onNodeWithText("前のセットをコピー").performScrollTo()
        val notice = compose.onNodeWithText("1セット記録しました").assertIsDisplayed()
        org.junit.Assert.assertFalse("保存通知が複製ボタンに重ならないこと",
            notice.fetchSemanticsNode().boundsInRoot.overlaps(repeat.fetchSemanticsNode().boundsInRoot))
        repeat.performClick()
        compose.onNodeWithTag("records").performScrollToIndex(0)
        compose.awaitSetLines(2)
        compose.onNodeWithContentDescription("2 セット目").assertExists()
        compose.onAllNodesWithText("40 kg × 10 回").assertCountEquals(2)

        // 履歴: a list of days; a day opens read-only.
        compose.onNodeWithText("履歴").performClick()
        compose.onNodeWithText("種目を追加").assertDoesNotExist()
        compose.onNodeWithText("ベンチプレス ×2").assertExists()
        // The day the app saved under, not a second reading of the clock that could fall after midnight.
        val day = androidx.lifecycle.ViewModelProvider(compose.activity)[WorkoutViewModel::class.java].rows.first().date
        compose.onNodeWithText(dateText(day, day, java.util.Locale.JAPANESE, weekday = true)).performClick()
        compose.awaitSetLines(2)
        compose.onNodeWithContentDescription("1 セット目").assertHasNoClickAction()
        compose.onAllNodesWithText("追加").assertCountEquals(0)
        compose.onNodeWithText("種目を追加").assertDoesNotExist()

        // Its edit mode is where the past is changed.
        compose.onNodeWithContentDescription("編集").performClick()
        compose.onNodeWithText("種目を追加").assertExists()
        compose.onNodeWithContentDescription("1 セット目").performScrollTo()
        compose.onNodeWithText("1セット記録しました").assertIsDisplayed()
        compose.onNodeWithContentDescription("1 セット目").performClick()
        compose.onNodeWithText("実施日", substring = true).assertHasClickAction()
        compose.onNodeWithText("回数").performTextReplacement("8")
        compose.onNodeWithText("保存する").performClick()
        shown("40 kg × 8 回")
        // A set is deleted from its editor.
        compose.onNodeWithTag("records").performScrollToIndex(0)
        compose.onNodeWithContentDescription("1 セット目").performClick()
        compose.onNodeWithText("削除").performClick()
        gone("削除する")
        compose.onNodeWithTag("records").performScrollToIndex(0)
        compose.awaitSetLines(1)
        compose.onNodeWithText("40 kg × 10 回").assertExists()
        compose.onNodeWithContentDescription("完了").performClick()
        compose.onNodeWithContentDescription("1 セット目").assertHasNoClickAction()
        compose.onNodeWithContentDescription("履歴に戻る").performClick()
        compose.onNodeWithText("ベンチプレス ×1").assertExists()

        // 種目: the way into progress.
        compose.onNodeWithText("種目別").performClick()
        compose.onNodeWithText("最終 ${ja(day.toString(), day.toString())} · 1日分").assertExists()
        compose.onNodeWithText("ベンチプレス").performClick()
        compose.onNodeWithText("自己ベスト（最大重量）").assertExists()
        compose.onNodeWithText("履歴").assertDoesNotExist() // Progress is a page of its own; the tabs step aside.
        compose.onNodeWithContentDescription("戻る").performClick()
        compose.onNodeWithText("最終 ${ja(day.toString(), day.toString())} · 1日分").assertExists()

        // Settings sit in the record tab's top bar, not on a tab, and lead back to it.
        compose.onNodeWithText("記録").performClick()
        compose.onNodeWithContentDescription("設定").performClick()
        compose.onNodeWithText("バックアップを保存").assertExists()
        compose.onNodeWithText("履歴").assertDoesNotExist() // The tabs step aside on the settings page.
        // The notices the bundled libraries require are reachable from settings.
        compose.onNodeWithText("オープンソースライセンス").performScrollTo().performClick()
        compose.onNodeWithText("Apache License", substring = true).assertExists()
        compose.onNodeWithText("閉じる").performClick()
        compose.onNodeWithContentDescription("記録に戻る").performClick()
        compose.onNodeWithTag("records").assertExists()
    }

    // The new exercise reaches the screen only through the database, and its first set opens once it has.
    @Test fun aNewExerciseOpensItsFirstSet() {
        gone("記録を読み込んでいます")
        compose.onNodeWithText("種目を追加").performClick()
        compose.onNodeWithText("新しい種目を作る").performClick()
        compose.onNodeWithText("種目名").performTextInput("懸垂")
        compose.onNodeWithText("自重×回数").performClick()
        compose.onNodeWithText("種目を保存").performClick()
        shown("保存する")
        compose.onNodeWithText("回数").performTextReplacement("5")
        compose.onNodeWithText("保存する").performClick()
        compose.awaitSetLines(1)
        compose.onNodeWithText("懸垂", substring = true).assertExists()
    }

    @Test fun recentExerciseIsOfferedOnAnEmptyDayAndADayWithoutRecordsOpensForInput() {
        gone("記録を読み込んでいます")
        val vm = androidx.lifecycle.ViewModelProvider(compose.activity)[WorkoutViewModel::class.java]
        val past = SetRecord("00000000-0000-0000-0000-000000000001", ymd("2020-01-06"), "plank", null, null, 45, false, false)
        compose.runOnIdle { vm.save(past, false) {} }
        // Nothing today, but the exercise used before is one tap away with what it was last time.
        shown("最近の種目")
        compose.awaitSetLines(0)
        compose.onNodeWithTag("records").performScrollToNode(hasText("前回 ${ja("2020-01-06")}：45秒"))
        compose.onNodeWithText("前回 ${ja("2020-01-06")}：45秒").assertIsDisplayed()
        enabled("前のセットをコピー")
        compose.onNodeWithText("前のセットをコピー").performScrollTo().performClick()
        compose.waitUntil(15000) { compose.onAllNodes(isRoot()).fetchSemanticsNodes(); vm.rows.size == 2 }
        compose.onNodeWithTag("records").performScrollToIndex(0)
        compose.awaitSetLines(1)
        compose.onNodeWithText("最近の種目").assertDoesNotExist()
        compose.runOnIdle { org.junit.Assert.assertNotEquals(ymd("2020-01-06"), vm.rows.first().date) }
        // A recorded day opens for reading.
        compose.onNodeWithText("履歴").performClick()
        compose.onNodeWithTag("history").performScrollToNode(hasText(ja("2020-01-06", weekday = true)))
        compose.onNodeWithText(ja("2020-01-06", weekday = true)).performClick()
        compose.onNodeWithContentDescription("編集").assertExists()
        compose.onAllNodesWithText("追加").assertCountEquals(0)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun aSwipedAwaySetComesBackInItsPlaceWithUndo() {
        gone("記録を読み込んでいます")
        val vm = androidx.lifecycle.ViewModelProvider(compose.activity)[WorkoutViewModel::class.java]
        // Reading the screen on each check keeps the UI and the saved rows in step while waiting.
        fun awaitRows(n: Int) = compose.waitUntil(15000) { compose.onAllNodes(isRoot()).fetchSemanticsNodes(); vm.rows.size == n }
        compose.startSet()
        compose.onNodeWithText("重量（kg）").performTextInput("40")
        compose.onNodeWithText("回数").performTextReplacement("1")
        compose.onNodeWithText("保存する").performClick()
        awaitRows(1)
        // Two more on the same day, the one the app saved under.
        val day = vm.rows.single()
        compose.runOnIdle { listOf(2, 3).forEach { vm.save(day.copy(id = "00000000-0000-0000-0000-00000000000$it", reps = it), false) {} } }
        awaitRows(3)
        compose.onNodeWithTag("records").performScrollToIndex(0)
        // A swipe to the left deletes the first set; the notice puts it back where it was.
        compose.onNodeWithContentDescription("1 セット目").performTouchInput { swipeLeft(startX = right - 8f, endX = left, durationMillis = 200) }
        awaitRows(2)
        compose.onNodeWithText("元に戻す").performClick()
        awaitRows(3)
        compose.runOnIdle { org.junit.Assert.assertEquals(listOf(1, 2, 3), vm.rows.map { it.reps }) }
        // Screen readers delete through the line's action; the editor deletes too, and both can be undone.
        compose.onNodeWithContentDescription("2 セット目").performCustomAccessibilityActionWithLabel("ベンチプレスの2セット目を削除")
        awaitRows(2)
        compose.onNodeWithText("元に戻す").performClick()
        awaitRows(3)
        compose.onNodeWithContentDescription("3 セット目").performClick()
        compose.onNodeWithText("削除").performClick()
        awaitRows(2)
        compose.onNodeWithText("元に戻す").performClick()
        awaitRows(3)
        compose.runOnIdle { org.junit.Assert.assertEquals(listOf(1, 2, 3), vm.rows.map { it.reps }) }
    }

    // The only set of an exercise takes its card with it; undo brings both back, and the line stays put.
    @Test fun undoingTheOnlySetOfAnExerciseBringsItBackToStay() {
        gone("記録を読み込んでいます")
        val vm = androidx.lifecycle.ViewModelProvider(compose.activity)[WorkoutViewModel::class.java]
        fun awaitRows(n: Int) = compose.waitUntil(15000) { compose.onAllNodes(isRoot()).fetchSemanticsNodes(); vm.rows.size == n }
        compose.startSet()
        compose.onNodeWithText("重量（kg）").performTextInput("40")
        compose.onNodeWithText("保存する").performClick()
        awaitRows(1)
        compose.onNodeWithTag("records").performScrollToIndex(0)
        compose.onNodeWithContentDescription("1 セット目").performTouchInput { swipeLeft(startX = right - 8f, endX = left, durationMillis = 200) }
        awaitRows(0)
        compose.onNodeWithText("元に戻す").performClick()
        awaitRows(1)
        compose.mainClock.advanceTimeBy(2000)
        awaitRows(1)
        compose.onNodeWithTag("records").performScrollToIndex(0)
        compose.onNodeWithContentDescription("1 セット目").assertIsDisplayed()
        compose.onNodeWithText("40 kg × 10 回").assertIsDisplayed()
    }

    // The record tab is the start: Back from the history goes there, and only there does Back leave the app.
    @Test fun backFromHistoryReturnsToTheRecordTab() {
        gone("記録を読み込んでいます")
        compose.onNodeWithText("履歴").performClick()
        shown("記録した日がここに並びます。")
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        shown("今日の記録")
        compose.runOnIdle { org.junit.Assert.assertFalse(compose.activity.onBackPressedDispatcher.hasEnabledCallbacks()) }
    }

    // Recreated while a set's date is being changed, the picker must come back above the editor, not hidden under it.
    @Test fun datePickerReopensAboveTheSetEditorAfterRecreation() {
        gone("記録を読み込んでいます")
        compose.startSet()
        compose.onNodeWithText("重量（kg）").performTextInput("40")
        compose.onNodeWithText("保存する").performClick()
        compose.awaitSetLines(1)
        compose.onNodeWithContentDescription("1 セット目").performClick()
        compose.onNodeWithText("実施日", substring = true).performClick()
        shown("OK")
        compose.activityRule.scenario.recreate()
        shown("OK")
        fun texts(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            n.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.map { it.text } + n.children.flatMap(::texts)
        // Windows are listed in the order they were added, so a later one is drawn above an earlier one.
        val roots = compose.onAllNodes(isRoot()).fetchSemanticsNodes().map(::texts)
        val picker = roots.indexOfFirst { "OK" in it }
        val editor = roots.indexOfFirst { "保存する" in it }
        org.junit.Assert.assertTrue("日付ピッカーが編集画面より上にあること: " + roots.map { it.take(3) }, picker > editor && editor >= 0)
    }

    // Progress is a page above the screen it came from: Back returns there, scrolled where it was.
    @Test fun backFromProgressReturnsToTheScrolledRecordList() {
        gone("記録を読み込んでいます")
        val vm = androidx.lifecycle.ViewModelProvider(compose.activity)[WorkoutViewModel::class.java]
        val today = LocalDate.now()
        val ids = listOf("bench-press", "incline-dumbbell-press", "chest-press", "plank", "treadmill", "bodyweight-squat")
        compose.runOnUiThread {
            ids.forEachIndexed { i, id -> val ex = builtIn(id)
                vm.save(SetRecord("00000000-0000-0000-0000-00000000000$i", today, id, if (ex.kind == Kind.WEIGHT) 40000 else null,
                    if (ex.kind.timed) null else 10, if (ex.kind.timed) 60 else null, false, false), false) {} }
        }
        // The list composes only what is on screen, so wait on the saved rows rather than on set lines.
        compose.waitUntil(15000) { compose.onAllNodes(isRoot()).fetchSemanticsNodes(); vm.error != null || vm.rows.size == ids.size }
        compose.runOnIdle { org.junit.Assert.assertNull(vm.error); org.junit.Assert.assertEquals(ids.size, vm.rows.size) }
        val last = builtIn(ids.last()).nameIn(Lang.JA)
        compose.onNodeWithTag("records").performScrollToIndex(ids.lastIndex)
        compose.onAllNodesWithText(builtIn(ids.first()).nameIn(Lang.JA)).assertCountEquals(0) // scrolled out of the list
        compose.onNodeWithContentDescription("${last}の推移を見る").performClick()
        shown("自己ベスト（最大回数）")
        compose.onNodeWithContentDescription("戻る").performClick()
        compose.onNodeWithText(last).assertIsDisplayed()
        compose.onAllNodesWithText(builtIn(ids.first()).nameIn(Lang.JA)).assertCountEquals(0) // scrolled out of the list
    }
    // The top bar's title is a heading, and the history's two views are one choice of two.
    @Test fun titlesAreHeadingsAndHistoryViewsAreOneChoice() {
        gone("記録を読み込んでいます")
        compose.onNodeWithText("今日の記録").assert(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Heading))
        compose.onNodeWithText("履歴").performClick()
        listOf("日付別", "種目別").forEach {
            compose.onNodeWithText(it).assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.RadioButton))
        }
        compose.onNodeWithText("日付別").assertIsSelected()
    }
}
