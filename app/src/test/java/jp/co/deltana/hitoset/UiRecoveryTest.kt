package jp.co.deltana.hitoset

import android.app.Application
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewModelScope
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import jp.co.deltana.hitoset.data.WorkoutDb
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.ui.WorkoutApp
import jp.co.deltana.hitoset.ui.WorkoutTheme
import jp.co.deltana.hitoset.ui.WorkoutViewModel
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Exercises the real ViewModel and Room connection behind the app's screens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja-h800dp")
class UiRecoveryTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var db: WorkoutDb
    private lateinit var vm: WorkoutViewModel

    @Before fun launch() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        db = WorkoutDb.open(app, null)
        vm = WorkoutViewModel(app, db)
        compose.setContent { WorkoutTheme { WorkoutApp(vm) } }
        // Reading the semantics lets Robolectric run the main looper, where the first load arrives.
        compose.waitUntil(15000) {
            compose.onAllNodes(isRoot()).fetchSemanticsNodes()
            vm.ready
        }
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
        compose.enterValues("重量（kg）" to "22.5", "回数" to "8")
    }

    private fun awaitSavedCount(count: Int) {
        compose.awaitSetLines(count)
        assertEquals(count, countRows())
    }

    @Test fun failedInsertKeepsDraftAndRetryPersistsExactlyOnce() {
        // Fail at SQLite INSERT, after UI validation and through the actual Room transaction.
        database().let { db ->
            db.execSQL(
                """
                CREATE TRIGGER ui_recovery_fail_insert BEFORE INSERT ON sets
                BEGIN SELECT RAISE(ABORT, 'injected save failure'); END
                """.trimIndent()
            )
        }
        try {
            enterSet()
            compose.onNodeWithText("記録する").performClick()
            compose.waitUntil(15000) {
                compose.onAllNodesWithText("完了できませんでした").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("injected save failure", substring = true).assertExists()
            compose.runOnIdle {
                assertNotNull(vm.error)
                assertTrue(vm.rows.isEmpty())
            }
            assertEquals(0, countRows())
            compose.onNodeWithText("閉じる").performClick()
            compose.onNodeWithText("22.5 kg").assertExists()
            compose.onNodeWithContentDescription("回数 8").assertExists()
            compose.waitUntil(15000) {
                compose.onAllNodes(
                    hasText("記録する") and isEnabled()
                ).fetchSemanticsNodes().isNotEmpty()
            }
        } finally {
            database().let { it.execSQL("DROP TRIGGER IF EXISTS ui_recovery_fail_insert") }
        }

        compose.onNodeWithText("記録する").performClick()
        awaitSavedCount(1)
        compose.runOnIdle {
            assertNull(vm.error)
            assertEquals(22500L, vm.rows.single().weightMilli)
            assertEquals(WeightUnit.KG, vm.rows.single().weightUnit)
            assertEquals(8, vm.rows.single().reps)
        }
        database().let { db ->
            db.query("SELECT weightMilli, weightUnit, reps FROM sets").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(22500L, cursor.getLong(0))
                assertEquals("KG", cursor.getString(1))
                assertEquals(8, cursor.getInt(2))
                assertFalse(cursor.moveToNext())
            }
        }
    }

    @Test fun repeatedDeleteKeepsUndoAndRestoresSet() {
        enterSet()
        compose.onNodeWithText("記録する").performClick()
        awaitSavedCount(1)
        val set = compose.runOnIdle { vm.rows.single() }
        var deleted = compose.runOnIdle { vm.undoable }
        var completed = 0
        compose.runOnIdle {
            vm.delete(set) {
                deleted = vm.undoable
                completed++
            }
            vm.delete(set) { completed++ }
        }
        compose.waitUntil(15000) {
            compose.onAllNodes(isRoot()).fetchSemanticsNodes()
            completed == 2
        }
        awaitSavedCount(0)
        compose.runOnIdle {
            assertNull(vm.error)
            assertNotNull(deleted)
            assertEquals(deleted, vm.undoable)
            vm.undoDelete(vm.undoable!!)
        }
        awaitSavedCount(1)
        compose.runOnIdle {
            assertNull(vm.error)
            assertEquals(set, vm.rows.single())
        }
    }

    @Test fun deleteRemovesPersistedSetWithoutConfirmation() {
        enterSet()
        compose.onNodeWithText("記録する").performClick()
        awaitSavedCount(1)
        compose.onNodeWithContentDescription("1 セット目").performClick()
        compose.onNodeWithText("削除").performClick()
        awaitSavedCount(0)
        compose.onNodeWithText("このセットを削除？").assertDoesNotExist()
        compose.runOnIdle { assertTrue(vm.rows.isEmpty()) }
        assertEquals(0, countRows())
    }
}
