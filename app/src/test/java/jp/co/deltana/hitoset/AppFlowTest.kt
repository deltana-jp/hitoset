package jp.co.deltana.hitoset

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.lifecycle.ViewModelProvider
import java.time.LocalDate
import java.util.Locale
import jp.co.deltana.hitoset.model.Kind
import jp.co.deltana.hitoset.model.Lang
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.Side
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.model.text
import jp.co.deltana.hitoset.ui.WorkoutViewModel
import jp.co.deltana.hitoset.ui.dateText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja-h800dp")
class AppFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private fun shown(text: String) = compose.waitUntil(15000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }
    private fun gone(text: String) = compose.waitUntil(15000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
    }
    private fun enabled(text: String) = compose.waitUntil(15000) {
        compose.onAllNodes(hasText(text) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
    }

    private val vm get() = ViewModelProvider(compose.activity)[WorkoutViewModel::class.java]
    private fun awaitRows(n: Int) = compose.waitUntil(15000) {
        compose.onAllNodes(isRoot()).fetchSemanticsNodes()
        vm.rows.size == n
    }

    private fun seedBenchToday(count: Int) {
        gone("記録を読み込んでいます")
        compose.closePicker()
        val today = LocalDate.now()
        compose.runOnIdle {
            (1..count).forEach { vm.save(testSet(it, today, reps = 10), false) {} }
        }
        awaitRows(count)
    }

    @Test fun firstRecordStartsFromThePickerAndRepeatsWithOneTap() {
        gone("記録を読み込んでいます")
        shown("種目名で検索") // Nothing recorded yet, so the picker opens by itself.
        compose.startSet()
        compose.enterValues("重量（kg）" to "40", "回数" to "10")
        compose.onNodeWithText("記録する").performClick()
        compose.awaitSetLines(1)
        // The values stay, so the same set is one more tap.
        enabled("記録する")
        compose.onNodeWithText("記録する").performClick()
        compose.awaitSetLines(2)
        compose.onAllNodesWithText("40 kg × 10回").assertCountEquals(2)
        compose.runOnIdle { org.junit.Assert.assertNull(vm.notice) }
    }

    @Test fun todaysHistoryRowOpensTheRecordTabForEditing() {
        seedBenchToday(2)
        compose.onNodeWithText("履歴").performClick()
        compose.onNodeWithText("1種目・2セット").assertExists()
        // The day the app saved under, not a second reading of the clock that could fall after midnight.
        val day = vm.rows.first().date
        val date = dateText(day, day, Locale.JAPANESE, weekday = true)
        compose.onNodeWithText(date).performClick()
        compose.onNodeWithText("今日 $date").assertIsDisplayed()
        compose.onNodeWithText("記録").assertIsSelected()
        compose.awaitSetLines(2)
        compose.onNodeWithText("記録する").assertExists()
        compose.onNodeWithContentDescription("1 セット目").performClick()
        compose.onNodeWithText("実施日", substring = true).assertHasClickAction()
        compose.onNodeWithText("回数").performTextReplacement("8")
        compose.onNodeWithText("保存する").performClick()
        shown("40 kg × 8回")
        // A set is deleted from its editor.
        compose.onNodeWithContentDescription("1 セット目").performClick()
        compose.onNodeWithText("削除").performClick()
        compose.awaitSetLines(1)
        compose.onNodeWithText("40 kg × 10回").assertExists()
        compose.onNodeWithText("履歴").performClick()
        compose.onNodeWithText("1種目・1セット").assertExists()
    }

    @Test fun historyByExerciseLeadsToProgressAndBack() {
        seedBenchToday(1)
        val day = vm.rows.single().date
        // 種目: the way into progress.
        compose.onNodeWithText("履歴").performClick()
        compose.onNodeWithText("種目別").performClick()
        compose.onNodeWithText("最終 ${ja(day.toString(), day.toString())}・1日分").assertExists()
        compose.onNodeWithText("ベンチプレス").performClick()
        compose.onNodeWithText("自己ベスト（最大重量）").assertExists()
        // Progress is a page of its own; the tabs step aside.
        compose.onNodeWithText("履歴").assertDoesNotExist()
        compose.onNodeWithContentDescription("戻る").performClick()
        compose.onNodeWithText("最終 ${ja(day.toString(), day.toString())}・1日分").assertExists()
    }

    @Test fun settingsOpenFromTheRecordTabAndLeadBackToIt() {
        gone("記録を読み込んでいます")
        compose.closePicker()
        // Settings sit in the record tab's top bar, not on a tab, and lead back to it.
        compose.onNodeWithTag("records").assertExists()
        compose.onNodeWithContentDescription("設定").performClick()
        compose.onNodeWithText("バックアップを保存").assertExists()
        compose.onNodeWithText("新しい種目の重量単位").assertDoesNotExist()
        // The tabs step aside on the settings page.
        compose.onNodeWithText("履歴").assertDoesNotExist()
        // The notices the bundled libraries require are reachable from settings.
        compose.onNodeWithText("オープンソースライセンス").performScrollTo().performClick()
        compose.onAllNodesWithText("Apache License", substring = true).onFirst().assertExists()
        compose.onNodeWithText("閉じる").performClick()
        compose.onNodeWithContentDescription("記録に戻る").performClick()
        compose.onNodeWithTag("records").assertExists()
    }

    // The new exercise reaches the screen only through the database, and is then the one being recorded.
    @Test fun aNewExerciseIsReadyForInput() {
        gone("記録を読み込んでいます")
        compose.openPicker()
        compose.onNodeWithText("新しい種目を作る").performClick()
        compose.onNodeWithText("種目名").performTextInput("斜め懸垂")
        compose.onNodeWithText("自重×回数").performClick()
        compose.onNodeWithText("種目を保存").performClick()
        shown("記録する")
        compose.enterValues("回数" to "5")
        compose.onNodeWithText("記録する").performClick()
        compose.awaitSetLines(1)
        compose.onAllNodesWithText("斜め懸垂", substring = true)[0].assertExists()
    }

    @Test fun recentExerciseStartsFromLastTimeAndStaysOffered() {
        gone("記録を読み込んでいます")
        val past =
            SetRecord(
                "00000000-0000-0000-0000-000000000001",
                ymd("2020-01-06"),
                "plank",
                null,
                null,
                null,
                45,
                null,
                false,
                1_700_000_000_000L
            )
        compose.closePicker()
        compose.runOnIdle { vm.save(past, false) {} }
        shown("前回 ${ja("2020-01-06")}")
        compose.onAllNodesWithText("45秒").assertCountEquals(2)
        compose.onNode(hasClickLabel("値を変える")).assert(hasText("45秒"))
        enabled("記録する")
        compose.onNodeWithText("記録する").performClick()
        awaitRows(2)
        compose.awaitSetLines(1)
        // With only plank recorded and selected, recent exercises stays hidden until another exercise exists to switch to.
        compose.onNodeWithText("最近の種目").assertDoesNotExist()
        compose.startSet("ベンチプレス")
        shown("最近の種目")
        compose.runOnIdle {
            org.junit.Assert.assertNotEquals(ymd("2020-01-06"), vm.rows.first().date)
        }
        // A recorded day opens for recording.
        compose.onNodeWithText("履歴").performClick()
        compose.onNodeWithTag(
            "history"
        ).performScrollToNode(hasText(ja("2020-01-06", weekday = true)))
        compose.onNodeWithText(ja("2020-01-06", weekday = true)).performClick()
        compose.awaitSetLines(1)
        compose.onNodeWithText("${ja("2020-01-06")}に記録").assertExists()
    }

    @Test fun aDeletedSetComesBackInItsPlaceWithUndo() {
        gone("記録を読み込んでいます")
        compose.startSet()
        compose.enterValues("重量（kg）" to "40", "回数" to "1")
        compose.onNodeWithText("記録する").performClick()
        awaitRows(1)
        val day = vm.rows.single()
        compose.runOnIdle {
            listOf(2, 3).forEach {
                vm.save(day.copy(id = "00000000-0000-0000-0000-00000000000$it", reps = it), false) {
                }
            }
        }
        awaitRows(3)
        val recordBoundsBefore =
            compose.onNodeWithText("記録する").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithContentDescription("1 セット目").performClick()
        compose.onNodeWithText("削除").performClick()
        awaitRows(2)
        val undoBounds = compose.onNodeWithText("元に戻す").fetchSemanticsNode().boundsInRoot
        val recordBoundsDuringNotice =
            compose.onNodeWithText("記録する").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertEquals(recordBoundsBefore, recordBoundsDuringNotice)
        org.junit.Assert.assertFalse(undoBounds.overlaps(recordBoundsDuringNotice))
        compose.onNodeWithText("元に戻す").performClick()
        awaitRows(3)
        compose.runOnIdle {
            org.junit.Assert.assertEquals(listOf(1, 2, 3), vm.rows.map { it.reps })
        }
    }

    // A swiped set is deleted with a way back, and bringing it back does not swipe it away again.
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun aSwipedSetIsDeletedAndUndoKeepsItBack() {
        seedBenchToday(2)
        compose.awaitSetLines(2)
        compose.onNodeWithContentDescription("2 セット目").performTouchInput { swipeLeft() }
        awaitRows(1)
        compose.runOnIdle { org.junit.Assert.assertEquals(testId(1), vm.rows.single().id) }
        compose.onNodeWithText("元に戻す").performClick()
        awaitRows(2)
        compose.awaitSetLines(2)
        compose.mainClock.advanceTimeBy(1000)
        compose.runOnIdle { org.junit.Assert.assertEquals(2, vm.rows.size) }
        compose.onNodeWithContentDescription("2 セット目")
            .performCustomAccessibilityActionWithLabel("ベンチプレスの2セット目を削除")
        awaitRows(1)
        compose.runOnIdle { org.junit.Assert.assertEquals(testId(1), vm.rows.single().id) }
    }

    // Switching from the recent exercises leaves them in place, so they can be tried one after another.
    @Test fun switchingFromRecentExercisesLeavesThemInPlace() {
        gone("記録を読み込んでいます")
        compose.closePicker()
        val today = LocalDate.now()
        val ids =
            listOf(
                "bench-press",
                "barbell-squat",
                "deadlift",
                "lat-pulldown",
                "chest-press",
                "seated-row"
            )
        compose.runOnIdle {
            ids.forEachIndexed { i, id ->
                vm.save(testSet(i + 1, today.minusDays(1), id), false) {}
            }
            (1..6).forEach { vm.save(testSet(10 + it, today, "barbell-squat"), false) {} }
            (1..2).forEach { vm.save(testSet(20 + it, today, "bench-press"), false) {} }
        }
        awaitRows(14)
        compose.awaitSetLines(2)
        val head = compose.onNodeWithText("最近の種目").fetchSemanticsNode().boundsInRoot
        compose.onNode(hasText("バーベルスクワット") and isSelectable()).performClick()
        compose.awaitSetLines(6)
        compose.waitForIdle()
        org.junit.Assert.assertEquals(
            head,
            compose.onNodeWithText("最近の種目").fetchSemanticsNode().boundsInRoot
        )
    }

    // The day's other exercises show their sets, and tapping one makes it the exercise being recorded.
    @Test fun theDaysOtherExercisesShowTheirSetsAndSwitchOnTap() {
        seedBenchToday(2)
        val today = vm.rows.first().date
        compose.runOnIdle {
            vm.save(
                testSet(3, today, "plank", weightMilli = null, reps = null, seconds = 45),
                false
            ) {
            }
        }
        awaitRows(3)
        compose.awaitSetLines(1)
        compose.onNodeWithText("40 kg × 10, 10").assertExists()
        compose.onNode(hasClickLabel("ベンチプレスに切り替える")).performClick()
        compose.awaitSetLines(2)
        compose.onNode(hasClickLabel("プランクに切り替える")).assertExists()
    }

    // Each side keeps its own count and values, and recording never switches the side.
    @Test fun aOneSidedExerciseCountsEachSide() {
        gone("記録を読み込んでいます")
        compose.startSet("ワンハンドダンベルロウ")
        compose.enterValues("重量（kg）" to "20", "回数" to "10")
        compose.onNodeWithText("左を記録").performClick()
        awaitRows(1)
        enabled("左を記録")
        compose.onNodeWithText("左を記録").performClick()
        awaitRows(2)
        compose.onNodeWithText("右").performClick()
        compose.enterValues("重量（kg）" to "18", "回数" to "8")
        compose.onNodeWithText("右を記録").performClick()
        awaitRows(3)
        shown("左 2セット・右 1セット")
        compose.runOnIdle {
            org.junit.Assert.assertEquals(
                listOf(Side.LEFT, Side.LEFT, Side.RIGHT),
                vm.rows.map { it.side }
            )
        }
    }

    // The record tab is the start: Back from the history goes there, and only there does Back leave the app.
    @Test fun backFromHistoryReturnsToTheRecordTab() {
        gone("記録を読み込んでいます")
        compose.closePicker()
        compose.onNodeWithText("履歴").performClick()
        shown("記録した日がここに並びます。")
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("今日 ", substring = true).assertIsDisplayed()
        compose.runOnIdle {
            org.junit.Assert.assertFalse(
                compose.activity.onBackPressedDispatcher.hasEnabledCallbacks()
            )
        }
    }

    // Recreated while a set's date is being changed, the picker must come back above the editor, not hidden under it.
    @Test fun datePickerReopensAboveTheSetEditorAfterRecreation() {
        gone("記録を読み込んでいます")
        compose.startSet()
        compose.enterValues("重量（kg）" to "40", "回数" to "10")
        compose.onNodeWithText("記録する").performClick()
        compose.awaitSetLines(1)
        compose.onNodeWithContentDescription("1 セット目").performClick()
        compose.onNodeWithText("実施日", substring = true).performClick()
        shown("OK")
        compose.activityRule.scenario.recreate()
        shown("OK")
        fun texts(n: SemanticsNode): List<String> = n.config.getOrElse(SemanticsProperties.Text) {
            emptyList()
        }.map { it.text } + n.children.flatMap(::texts)
        // Windows are listed in the order they were added, so a later one is drawn above an earlier one.
        val roots = compose.onAllNodes(isRoot()).fetchSemanticsNodes().map(::texts)
        val picker = roots.indexOfFirst { "OK" in it }
        val editor = roots.indexOfFirst { "保存する" in it }
        org.junit.Assert.assertTrue(
            "日付ピッカーが編集画面より上にあること: " + roots.map { it.take(3) },
            picker > editor && editor >= 0
        )
    }

    // Progress is a page above the screen it came from: Back returns there with the same exercise.
    @Test fun backFromProgressReturnsToTheSameExercise() {
        gone("記録を読み込んでいます")
        val today = LocalDate.now()
        val ids = listOf("bench-press", "plank", "bodyweight-squat")
        compose.closePicker()
        compose.runOnUiThread {
            ids.forEachIndexed { i, id ->
                val ex = builtIn(id)
                vm.save(
                    SetRecord(
                        "00000000-0000-0000-0000-00000000000$i",
                        today,
                        id,
                        if (ex.kind == Kind.WEIGHT) 40000 else null,
                        if (ex.kind == Kind.WEIGHT) WeightUnit.KG else null,
                        if (ex.kind.timed) null else 10,
                        if (ex.kind.timed) 60 else null,
                        null,
                        false,
                        1_700_000_000_000L + i * 1000L
                    ),
                    false
                ) {
                }
            }
        }
        awaitRows(ids.size)
        val last = builtIn(ids.last()).nameIn(Lang.JA)
        compose.onNodeWithContentDescription("${last}のグラフを見る").performClick()
        shown("自己ベスト（最大回数）")
        compose.onNodeWithContentDescription("戻る").performClick()
        compose.onNodeWithContentDescription("${last}のグラフを見る").assertIsDisplayed()
    }

    // The top bar's title is a heading, and the history's two views are one choice of two.
    @Test fun titlesAreHeadingsAndHistoryViewsAreOneChoice() {
        gone("記録を読み込んでいます")
        compose.closePicker()
        compose.onNode(hasClickLabel("日付を変える"))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        compose.onNodeWithText("履歴").performClick()
        listOf("日付別", "種目別").forEach {
            compose.onNodeWithText(it).assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.Role,
                    Role.RadioButton
                )
            )
        }
        compose.onNodeWithText("日付別").assertIsSelected()
    }

    // Dismissing the values sheet without Apply discards unsaved changes, and editing the latest
    // recorded set flows straight into the panel for the next set.
    @Test fun dismissedSheetDiscardsDraftAndEditedLatestSetUpdatesPanel() {
        gone("記録を読み込んでいます")
        compose.startSet()
        compose.enterValues("重量（kg）" to "40", "回数" to "10")
        compose.onNodeWithText("記録する").performClick()
        compose.awaitSetLines(1)
        // Dismissing the sheet with an invalid or unapplied value leaves the panel at 40 kg.
        compose.onNode(hasClickLabel("値を変える")).performClick()
        compose.onNodeWithText("重量（kg）").performTextReplacement("")
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
            .onFirst()
            .performSemanticsAction(SemanticsActions.Dismiss)
        gone("決定")
        compose.onNodeWithText("40 kg").assertExists()
        // Editing the latest set updates the panel without needing to reopen the sheet.
        compose.onNodeWithContentDescription("1 セット目").performClick()
        compose.onNodeWithText("重量（kg）").performTextReplacement("45")
        compose.onNodeWithText("保存する").performClick()
        shown("45 kg × 10回")
        compose.onNodeWithText("45 kg").assertExists()
    }

    @Test fun valueButtonReadsTheValueAndWhatTappingDoes() {
        gone("記録を読み込んでいます")
        compose.startSet()
        compose.enterValues("重量（kg）" to "40", "回数" to "10")
        compose.onNode(hasClickLabel("値を変える"))
            .assert(hasText("40 kg"))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
    }

    // Backfilling a past day keeps its own draft without leaking into today's panel.
    @Test fun pastDayRecordingDoesNotLeakDraftIntoTodayPanel() {
        gone("記録を読み込んでいます")
        val today = LocalDate.now()
        val past = today.minusDays(5)
        compose.closePicker()
        compose.runOnIdle {
            vm.save(
                SetRecord(
                    "00000000-0000-0000-0000-000000000011",
                    past,
                    "bench-press",
                    30000,
                    WeightUnit.KG,
                    10,
                    null,
                    null,
                    false,
                    1_700_000_000_001L
                ),
                false
            ) {}
            vm.save(
                SetRecord(
                    "00000000-0000-0000-0000-000000000012",
                    today,
                    "bench-press",
                    60000,
                    WeightUnit.KG,
                    5,
                    null,
                    null,
                    false,
                    1_700_000_000_002L
                ),
                false
            ) {}
        }
        awaitRows(2)
        compose.onNodeWithText("60 kg").assertExists()
        // Record a 35 kg set on the past day via History; initial panel value comes from <= past (30 kg), not today's 60 kg.
        compose.onNodeWithText("履歴").performClick()
        compose.onNodeWithText(dateText(past, today, Locale.JAPANESE, weekday = true))
            .performClick()
        compose.onNodeWithText("30 kg").assertExists()
        compose.enterValues("重量（kg）" to "35", "回数" to "8")
        compose.onNodeWithText("${dateText(past, today, Locale.JAPANESE)}に記録").performClick()
        awaitRows(3)
        // Past day shows 35 kg, and editing that set updates the past day's panel to 40 kg without affecting Today's 60 kg.
        compose.onNodeWithText("35 kg").assertExists()
        compose.onNodeWithContentDescription("2 セット目").performClick()
        compose.onNodeWithText("重量（kg）").performTextReplacement("40")
        compose.onNodeWithText("保存する").performClick()
        shown("40 kg × 8回")
        compose.onNodeWithText("40 kg").assertExists()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("日付別").assertIsDisplayed()
        compose.onNodeWithText("記録").performClick()
        compose.onNodeWithText("60 kg").assertExists()
    }

    // Deleting an unused custom exercise that is currently selected falls back to a recorded exercise.
    @Test fun deletingSelectedCustomExerciseFallsBackToRecordedExercise() {
        gone("記録を読み込んでいます")
        compose.startSet("ベンチプレス")
        compose.enterValues("重量（kg）" to "40", "回数" to "10")
        compose.onNodeWithText("記録する").performClick()
        awaitRows(1)

        compose.openPicker()
        compose.onNodeWithText("新しい種目を作る").performClick()
        compose.onNodeWithText("種目名").performTextInput("仮の種目")
        compose.onNodeWithText("種目を保存").performClick()
        gone("種目名で検索")
        shown("まだ記録していません。")

        compose.openPicker()
        compose.onNodeWithText("種目名で検索").performTextInput("仮の種目")
        compose.onNodeWithContentDescription("種目「仮の種目」を編集").performClick()
        compose.onNodeWithText("この種目を削除").performClick()
        gone("この種目を削除")
        compose.closePicker()

        compose.waitUntil(15000) {
            compose.onAllNodesWithContentDescription("ベンチプレスのグラフを見る")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("記録する").assertExists()
    }

    // Deleting a custom exercise dismisses any pending undo snackbar for a set of that exercise.
    @Test fun deletingExerciseClearsItsUndoNotice() {
        gone("記録を読み込んでいます")
        compose.openPicker()
        compose.onNodeWithText("新しい種目を作る").performClick()
        compose.onNodeWithText("種目名").performTextInput("仮の種目")
        compose.onNodeWithText("自重×回数").performClick()
        compose.onNodeWithText("種目を保存").performClick()
        shown("記録する")
        compose.enterValues("回数" to "5")
        compose.onNodeWithText("記録する").performClick()
        awaitRows(1)

        compose.onNodeWithContentDescription("1 セット目").performClick()
        compose.onNodeWithText("削除").performClick()
        awaitRows(0)
        shown("元に戻す")

        compose.openPicker()
        compose.onNodeWithText("種目名で検索").performTextInput("仮の種目")
        compose.onNodeWithContentDescription("種目「仮の種目」を編集").performClick()
        compose.runOnIdle { org.junit.Assert.assertNotNull(vm.undoable) }
        compose.onNodeWithText("この種目を削除").performClick()
        gone("この種目を削除")
        compose.closePicker()

        compose.runOnIdle {
            org.junit.Assert.assertNull(vm.notice)
            org.junit.Assert.assertNull(vm.undoable)
        }
        gone("元に戻す")
    }

    // Leaving the screen dismisses a pending undo snackbar.
    @Test fun leavingScreenDismissesUndoSnackbar() {
        seedBenchToday(1)
        val today = vm.rows.single().date
        val past = today.minusDays(1)
        compose.runOnIdle { vm.save(testSet(2, past), false) {} }
        awaitRows(2)

        compose.onNodeWithContentDescription("1 セット目").performClick()
        compose.onNodeWithText("削除").performClick()
        awaitRows(1)
        shown("元に戻す")

        compose.onNodeWithText("履歴").performClick()
        compose.runOnIdle {
            org.junit.Assert.assertNull(vm.notice)
            org.junit.Assert.assertNull(vm.undoable)
        }
        gone("元に戻す")

        compose.onNodeWithText(dateText(past, today, Locale.JAPANESE, weekday = true))
            .performClick()
        compose.onNodeWithContentDescription("1 セット目").performClick()
        compose.onNodeWithText("削除").performClick()
        awaitRows(0)
        shown("元に戻す")

        compose.onNodeWithContentDescription(compose.activity.getString(R.string.back))
            .performClick()
        compose.onNodeWithText("日付別").assertIsDisplayed()
        compose.runOnIdle {
            org.junit.Assert.assertNull(vm.notice)
            org.junit.Assert.assertNull(vm.undoable)
        }
        gone("元に戻す")
    }

    @Test fun referenceGroupsConsecutiveSameLoadSets() {
        gone("記録を読み込んでいます")
        val pastDate = ymd("2020-01-06")
        val pastSets = listOf(
            Triple(40000L, 10, true),
            Triple(80000L, 6, false),
            Triple(80000L, 6, false),
            Triple(80000L, 6, false)
        ).mapIndexed { i, (weight, reps, warmup) ->
            SetRecord(
                "00000000-0000-0000-0000-00000000010$i",
                pastDate,
                "bench-press",
                weight,
                WeightUnit.KG,
                reps,
                null,
                null,
                warmup,
                1_700_000_000_000L + i
            )
        }
        compose.closePicker()
        compose.runOnIdle { pastSets.forEach { vm.save(it, false) {} } }
        awaitRows(4)
        shown("前回 ${ja("2020-01-06")}")
        compose.onNodeWithText("40 kg × 10").assertExists()
        compose.onNodeWithText("80 kg × 6, 6, 6").assertExists()
    }

    @Test fun unrecordedExerciseInheritsLatestRecordedWeightUnit() {
        gone("記録を読み込んでいます")
        compose.startSet("ベンチプレス")
        compose.onNode(hasClickLabel("値を変える")).performClick()
        compose.onNodeWithText("単位を lb に変更").performClick()
        compose.onNodeWithText("重量（lb）").performTextReplacement("135")
        compose.onNodeWithText("決定").performClick()
        compose.onNodeWithText("記録する").performClick()
        awaitRows(1)

        compose.startSet("バーベルスクワット")
        compose.onNodeWithText("20 lb").assertExists()
    }
}
