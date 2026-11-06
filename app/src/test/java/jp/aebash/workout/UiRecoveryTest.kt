package jp.aebash.workout

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Exercises the real Activity, ViewModel and Room connection. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja")
class UiRecoveryTest {
    @get:Rule(order = 0) val applicationFactory = ApplicationFactoryIsolationRule()
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()
    private lateinit var vm: WorkoutViewModel

    @Before fun awaitDatabase() {
        compose.waitUntil(15000) {
            compose.onAllNodesWithText("記録を読み込んでいます").fetchSemanticsNodes().isEmpty()
        }
        compose.runOnIdle {
            vm = ViewModelProvider(compose.activity)[WorkoutViewModel::class.java]
            assertTrue(vm.ready)
            assertSame(compose.activity.application, vm.getApplication<android.app.Application>())
        }
        assertEquals(0, countRows())
    }

    // Use the Activity VM's actual Room connection, without opening a guessed path or
    // a second database. Reflection is limited to this failure-injection test.
    private fun database(): SupportSQLiteDatabase {
        val field = WorkoutViewModel::class.java.getDeclaredField("db").apply { isAccessible = true }
        return (field.get(vm) as WorkoutDb).openHelper.writableDatabase
    }

    private fun countRows(): Int = database().query("SELECT COUNT(*) FROM sets").use { cursor ->
        assertTrue(cursor.moveToFirst())
        cursor.getInt(0)
    }

    private fun enterSet() {
        compose.onNodeWithText("＋ セット追加").performClick()
        compose.onNodeWithText("重量（kg）").performTextInput("22.5")
        compose.onNodeWithText("回数").performTextReplacement("8")
    }

    private fun awaitSavedCount(count: Int) {
        compose.waitUntil(15000) {
            compose.onAllNodesWithText("$count セット · 1 種目").fetchSemanticsNodes().isNotEmpty()
        }
        compose.runOnIdle { assertFalse(vm.busy) }
        assertEquals(count, countRows())
    }

    @Test fun failedInsertKeepsDraftAndRetryPersistsExactlyOnce() {
        // Fail at SQLite INSERT, after UI validation and through the actual Room transaction.
        database().let { db ->
            db.execSQL("""
                CREATE TRIGGER ui_recovery_fail_insert BEFORE INSERT ON sets
                BEGIN SELECT RAISE(ABORT, 'injected save failure'); END
            """.trimIndent())
        }
        try {
            enterSet()
            compose.onNodeWithText("保存する").performClick()
            compose.waitUntil(15000) {
                compose.onAllNodesWithText("処理を確認してください").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("injected save failure", substring = true).assertExists()
            compose.runOnIdle {
                assertFalse(vm.busy)
                assertNotNull(vm.error)
                assertTrue(vm.rows.isEmpty())
            }
            assertEquals(0, countRows())
            compose.onNodeWithText("閉じる").performClick()
            compose.onNodeWithText("重量（kg）").assertTextContains("22.5")
            compose.onNodeWithText("回数").assertTextContains("8")
            compose.onNodeWithText("保存する").assertIsEnabled()
            compose.onNodeWithText("キャンセル").assertIsEnabled()
        } finally {
            database().let { it.execSQL("DROP TRIGGER IF EXISTS ui_recovery_fail_insert") }
        }

        compose.onNodeWithText("保存する").performClick()
        awaitSavedCount(1)
        compose.onNodeWithText("セットを追加").assertDoesNotExist()
        compose.runOnIdle {
            assertNull(vm.error)
            assertEquals(22500L, vm.rows.single().weightGrams)
            assertEquals(8, vm.rows.single().reps)
        }
        database().let { db ->
            db.query("SELECT weightGrams, reps FROM sets").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(22500L, cursor.getLong(0))
                assertEquals(8, cursor.getInt(1))
                assertFalse(cursor.moveToNext())
            }
        }
    }

    @Test fun cancelThenReturnKeepsInputUntilExplicitDiscard() {
        enterSet()
        compose.onNodeWithText("キャンセル").performClick()
        compose.onNodeWithText("入力に戻る").performClick()
        compose.onNodeWithText("重量（kg）").assertTextContains("22.5")
        compose.onNodeWithText("回数").assertTextContains("8")
        assertEquals(0, countRows())

        compose.onNodeWithText("キャンセル").performClick()
        compose.onNodeWithText("破棄する").performClick()
        compose.onNodeWithText("セットを追加").assertDoesNotExist()
        assertEquals(0, countRows())
        compose.runOnIdle { assertTrue(vm.rows.isEmpty()); assertFalse(vm.busy) }
    }

    @Test fun cancellingDeleteKeepsPersistedSet() {
        enterSet()
        compose.onNodeWithText("保存する").performClick()
        awaitSavedCount(1)
        val original = compose.runOnIdle { vm.rows.single() }
        compose.mainClock.advanceTimeBy(5000)
        compose.onNodeWithText("1セット記録しました").assertDoesNotExist()
        compose.onNodeWithTag("records").performScrollToIndex(1)
        compose.onNodeWithText("削除").performScrollTo().performClick()
        compose.onNodeWithText("このセットを削除？").assertExists()
        compose.onNodeWithText("キャンセル").performClick()
        compose.onNodeWithText("このセットを削除？").assertDoesNotExist()
        compose.runOnIdle { assertEquals(original, vm.rows.single()); assertFalse(vm.busy) }
        assertEquals(1, countRows())
    }
}
