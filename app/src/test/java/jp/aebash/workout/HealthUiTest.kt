package jp.aebash.workout

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** API26 deliberately cannot support Health Connect; the local app must still work. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], qualifiers = "ja")
class HealthUiTest {
    @get:Rule(order = 0) val applicationFactory = ApplicationFactoryIsolationRule()
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()
    private lateinit var vm: WorkoutViewModel
    private val row = SetRecord("00000000-0000-0000-0000-000000000001", "2025-01-02", "bench-press", 0,
        "kg", 22500, 8, null, false, false)

    @Before fun ready() {
        compose.waitUntil(15000) {
            compose.onAllNodesWithText("記録を読み込んでいます").fetchSemanticsNodes().isEmpty()
        }
        compose.runOnIdle {
            vm = ViewModelProvider(compose.activity)[WorkoutViewModel::class.java]
            assertSame(compose.activity.application, vm.getApplication<android.app.Application>())
            assertTrue(vm.ready)
            assertTrue(vm.rows.isEmpty())
        }
    }

    private fun openPanel() {
        compose.onNodeWithText("バックアップ").performClick()
        compose.onNodeWithText("連携・送信状態を確認").performScrollTo().performClick()
        compose.waitUntil(15000) {
            compose.onAllNodesWithText("この端末ではHealth Connectを利用できません").fetchSemanticsNodes().isNotEmpty()
        }
        compose.runOnIdle { assertFalse(vm.healthAvailable); assertFalse(vm.healthGranted) }
    }

    private fun openTimeEditor() {
        compose.runOnIdle { vm.save(row, false) {} }
        compose.waitUntil(15000) {
            compose.onAllNodes(isRoot()).fetchSemanticsNodes()
            vm.rows.size == 1 && !vm.busy
        }
        // The setup save emits a snackbar; dismiss it before tapping the bottom settings button.
        compose.runOnIdle { vm.clearNotice() }
        compose.waitForIdle()
        openPanel()
        compose.onNodeWithText("時刻・送信内容を確認").performScrollTo().performClick()
        compose.onNodeWithText("1セットの実時刻").assertExists()
    }

    private fun assertNoHealthStateWritten() {
        compose.runOnIdle {
            assertFalse(vm.busy)
            assertTrue(vm.healthLinks.isEmpty())
            assertEquals(listOf(row), vm.rows)
            assertNull(vm.error)
            // Direct query proves absence even if the observer has not emitted yet.
            val field = WorkoutViewModel::class.java.getDeclaredField("db").apply { isAccessible = true }
            val database = (field.get(vm) as WorkoutDb).openHelper.writableDatabase
            database.query("SELECT COUNT(*) FROM health_links").use { cursor ->
                assertTrue(cursor.moveToFirst()); assertEquals(0, cursor.getInt(0))
            }
        }
    }

    @Test fun unsupportedPanelCanCloseAndLocalSetCanStillBeRecorded() {
        openPanel()
        compose.onNodeWithText("書き込み権限を確認").assertDoesNotExist()
        compose.onNodeWithText("閉じる").performClick()
        compose.onNodeWithText("今日").performClick()
        compose.onNodeWithText("＋ セット追加").performClick()
        compose.onNodeWithText("重量（kg）").performTextInput("22.5")
        compose.onNodeWithText("保存する").performClick()
        compose.waitUntil(15000) {
            compose.onAllNodes(isRoot()).fetchSemanticsNodes()
            vm.rows.size == 1 && !vm.busy
        }
        compose.runOnIdle {
            assertEquals(22500L, vm.rows.single().weightGrams)
            assertEquals(10, vm.rows.single().reps)
            assertTrue(vm.healthLinks.isEmpty())
            assertNull(vm.error)
        }
    }

    @Test fun emptyTimesCannotReachSendConfirmationOrCreateHealthLink() {
        openTimeEditor()
        compose.onNodeWithText("送信内容を確認").performScrollTo().performClick()
        compose.onNodeWithText("時刻・UTC差・実施日を確認してください。未来や24時間超は不可。時間種目は記録秒数と一致が必要です。").assertExists()
        compose.onNodeWithText("この1件をHealth Connectへ送信？").assertDoesNotExist()
        assertNoHealthStateWritten()
        compose.onNodeWithText("キャンセル").performScrollTo().performClick()
        compose.onNodeWithText("1セットの実時刻").assertDoesNotExist()
        assertNoHealthStateWritten()
    }

    @Test fun previewThenBackAndCancelWritesNeitherTimesNorHealthRecord() {
        openTimeEditor()
        compose.onNodeWithText("開始 HH:mm:ss（2025-01-02）").performScrollTo().performTextReplacement("10:00:00")
        compose.onNodeWithText("終了 HH:mm:ss").performScrollTo().performTextReplacement("10:00:45")
        compose.onNodeWithText("開始UTC差（例 +09:00、UTCはZ）").performScrollTo().performTextReplacement("+09:00")
        compose.onNodeWithText("終了UTC差").performScrollTo().performTextReplacement("+09:00")
        compose.onNodeWithText("送信内容を確認").performScrollTo().performClick()
        compose.onNodeWithText("この1件をHealth Connectへ送信？").assertExists()
        compose.onNodeWithText("この内容で送信").assertIsNotEnabled()
        assertNoHealthStateWritten()
        compose.onNodeWithText("戻る").performClick()
        compose.onNodeWithText("開始 HH:mm:ss（2025-01-02）").performScrollTo().assertTextContains("10:00:00")
        compose.onNodeWithText("キャンセル").performScrollTo().performClick()
        compose.onNodeWithText("1セットの実時刻").assertDoesNotExist()
        assertNoHealthStateWritten()
    }
}
