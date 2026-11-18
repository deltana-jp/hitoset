package jp.aebash.workout

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import android.app.Application
import kotlinx.coroutines.cancel
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Exercises the real ViewModel and Room connection behind the app's screens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja")
class UiRecoveryTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var db: WorkoutDb
    private lateinit var vm: WorkoutViewModel

    @Before fun launch() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        db = WorkoutDb.open(app, null)
        vm = WorkoutViewModel(app, db)
        compose.setContent { HitoTheme { WorkoutApp(vm) } }
        // Reading the semantics lets Robolectric run the main looper, where the first load arrives.
        compose.waitUntil(15000) { compose.onAllNodes(isRoot()).fetchSemanticsNodes(); vm.ready }
        assertEquals(0, countRows())
    }
    @After fun close() {
        compose.runOnIdle { vm.viewModelScope.cancel() }
        db.close()
    }

    // The ViewModel's own connection, so an injected failure reaches the save it makes.
    private fun database(): SupportSQLiteDatabase = db.openHelper.writableDatabase

    private fun countRows(): Int = database().query("SELECT COUNT(*) FROM sets").use { cursor ->
        assertTrue(cursor.moveToFirst())
        cursor.getInt(0)
    }

    private fun enterSet() {
        compose.startSet()
        compose.onNodeWithText("重量（kg）").performTextInput("22.5")
        compose.onNodeWithText("回数").performTextReplacement("8")
    }

    private fun awaitSavedCount(count: Int) {
        compose.waitUntil(15000) {
            compose.onAllNodesWithText("$count セット · ${if (count == 0) 0 else 1} 種目").fetchSemanticsNodes().isNotEmpty()
        }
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

    @Test fun cancelDiscardsInputWithoutConfirmation() {
        enterSet()
        compose.onNodeWithText("キャンセル").performClick()
        compose.onNodeWithText("入力に戻る").assertDoesNotExist()
        compose.onNodeWithText("破棄する").assertDoesNotExist()
        compose.onNodeWithText("セットを追加").assertDoesNotExist()
        assertEquals(0, countRows())
        compose.runOnIdle { assertTrue(vm.rows.isEmpty()) }
    }

    @Test fun deleteRemovesPersistedSetWithoutConfirmation() {
        enterSet()
        compose.onNodeWithText("保存する").performClick()
        awaitSavedCount(1)
        compose.onNodeWithTag("records").performScrollToIndex(1)
        compose.onNodeWithContentDescription("1 セット目の操作").performScrollTo().performClick()
        compose.onNodeWithText("削除").performClick()
        awaitSavedCount(0)
        compose.onNodeWithText("このセットを削除？").assertDoesNotExist()
        compose.runOnIdle { assertTrue(vm.rows.isEmpty()) }
        assertEquals(0, countRows())
    }
}
