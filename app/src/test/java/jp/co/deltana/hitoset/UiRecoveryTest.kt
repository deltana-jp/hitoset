package jp.co.deltana.hitoset

import android.app.Application
import android.net.Uri
import android.os.Parcel
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import jp.co.deltana.hitoset.data.Backup
import jp.co.deltana.hitoset.data.BackupData
import jp.co.deltana.hitoset.data.WorkoutDb
import jp.co.deltana.hitoset.model.Draft
import jp.co.deltana.hitoset.model.Side
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.ui.DraftKey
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Exercises the real ViewModel and Room connection behind the app's screens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja-h800dp")
class UiRecoveryTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var db: WorkoutDb
    private lateinit var vm: WorkoutViewModel
    private lateinit var saved: SavedStateHandle

    @Before fun launch() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        db = WorkoutDb.open(app, null)
        saved = SavedStateHandle()
        vm = WorkoutViewModel(app, db, saved)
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

    private fun restoredHandle(handle: SavedStateHandle): SavedStateHandle {
        val parcel = Parcel.obtain()
        return try {
            parcel.writeBundle(handle.savedStateProvider().saveState())
            parcel.setDataPosition(0)
            val state = parcel.readBundle(Application::class.java.classLoader)
            SavedStateHandle.createHandle(state, null)
        } finally {
            parcel.recycle()
        }
    }

    @Test fun processRecreationRestoresSelectionSideAndDraftsAndRestoreClearsDrafts() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val day = ymd("2026-10-06")
        val exerciseId = "one-arm-dumbbell-row"
        val key = DraftKey(day, exerciseId, Side.LEFT)
        val otherKey = DraftKey(day.plusDays(1), "custom|exercise", null)
        val draft = Draft(weight = "22.5", weightUnit = WeightUnit.LB, reps = "8")
        compose.runOnIdle {
            vm.select(day, exerciseId)
            vm.chooseSide(exerciseId, Side.LEFT)
            vm.updateDraft(key.date, key.exerciseId, key.side, draft)
            vm.updateDraft(otherKey.date, otherKey.exerciseId, otherKey.side, Draft(seconds = "45"))
        }
        compose.runOnIdle {
            fun assertStandardValue(value: Any?) {
                when (value) {
                    is String -> Unit

                    is List<*> -> value.forEach(::assertStandardValue)

                    is Map<*, *> -> value.forEach { (key, entry) ->
                        assertStandardValue(key)
                        assertStandardValue(entry)
                    }

                    else -> throw AssertionError(
                        "Unexpected saved value: ${value?.javaClass?.name}"
                    )
                }
            }
            val state = saved.savedStateProvider().saveState()
            @Suppress("DEPRECATION")
            state.keySet().forEach { assertStandardValue(state.get(it)) }
            val entries = saved.get<ArrayList<ArrayList<String>>>("drafts")!!
            assertEquals(
                arrayListOf("2026-10-06", exerciseId, "LEFT", "22.5", "LB", "8", "", "", ""),
                entries.first()
            )
        }
        val handle = compose.runOnIdle { restoredHandle(saved) }
        val restored = compose.runOnIdle { WorkoutViewModel(app, db, handle) }
        try {
            compose.runOnIdle {
                assertEquals(exerciseId, restored.selected[day])
                assertEquals(Side.LEFT, restored.sides[exerciseId])
                assertEquals(vm.drafts.toMap(), restored.drafts.toMap())
                assertEquals(draft, restored.drafts[key])
            }
            val uri = Uri.parse("content://jp.co.deltana.hitoset.test/recovery-backup")
            shadowOf(app.contentResolver).registerInputStream(
                uri,
                Backup.encode(BackupData(emptyList(), emptyList())).byteInputStream()
            )
            compose.runOnIdle { restored.previewImport(uri) }
            compose.waitUntil(15000) {
                compose.onAllNodes(isRoot()).fetchSemanticsNodes()
                !restored.isBackupRunning
            }
            compose.runOnIdle {
                assertNull(restored.error)
                assertNotNull(restored.pendingImport)
                restored.restore()
            }
            compose.waitUntil(15000) {
                compose.onAllNodes(isRoot()).fetchSemanticsNodes()
                !restored.isBackupRunning
            }
            compose.runOnIdle {
                assertNull(restored.error)
                assertTrue(restored.drafts.isEmpty())
                val recreated = WorkoutViewModel(app, db, restoredHandle(handle))
                try {
                    assertTrue(recreated.drafts.isEmpty())
                } finally {
                    recreated.viewModelScope.cancel()
                }
            }
        } finally {
            compose.runOnIdle { restored.viewModelScope.cancel() }
        }
    }

    @Test fun draftsKeepThe32MostRecentlyUpdatedKeysAcrossRecreation() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val day = ymd("2026-10-06")
        compose.runOnIdle {
            repeat(32) { offset ->
                vm.updateDraft(
                    day.plusDays(offset.toLong()),
                    "bench-press",
                    null,
                    Draft(reps = "8")
                )
            }
            vm.updateDraft(day, "bench-press", null, Draft(reps = "9"))
            vm.updateDraft(day.plusDays(32), "bench-press", null, Draft(reps = "10"))
            assertEquals(32, vm.drafts.size)
            assertNull(vm.drafts[DraftKey(day.plusDays(1), "bench-press", null)])
        }
        val restored = compose.runOnIdle { WorkoutViewModel(app, db, restoredHandle(saved)) }
        try {
            compose.runOnIdle {
                assertEquals(vm.drafts.toMap(), restored.drafts.toMap())
                restored.updateDraft(day.plusDays(33), "bench-press", null, Draft(reps = "11"))
                assertEquals(32, restored.drafts.size)
                assertEquals("9", restored.drafts[DraftKey(day, "bench-press", null)]?.reps)
                assertNull(restored.drafts[DraftKey(day.plusDays(2), "bench-press", null)])
            }
        } finally {
            compose.runOnIdle { restored.viewModelScope.cancel() }
        }
    }

    @Test fun malformedSavedStateIsIgnored() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val key = DraftKey(ymd("2026-10-06"), "custom|exercise", null)
        val draft = Draft(reps = "8")
        val valid = arrayListOf("2026-10-06", "custom|exercise", "", "", "KG", "8", "", "", "")
        val handles = listOf(
            SavedStateHandle(
                mapOf("selected" to "wrong type", "sides" to 1, "drafts" to "wrong type")
            ),
            SavedStateHandle(
                mapOf(
                    "selected" to hashMapOf("invalid date" to "bench-press", 1 to "plank"),
                    "sides" to hashMapOf("bench-press" to "INVALID", "plank" to 1),
                    "drafts" to arrayListOf(
                        valid,
                        arrayListOf("2026-10-07", "bench-press", "", "", "KG", 8, "", "", ""),
                        arrayListOf("2026-10-07", "bench-press"),
                        ArrayList(valid).apply { this[0] = "invalid date" },
                        ArrayList(valid).apply { this[2] = "INVALID" },
                        ArrayList(valid).apply { this[4] = "INVALID" },
                        "not a list"
                    )
                )
            )
        )
        handles.forEachIndexed { index, handle ->
            compose.runOnIdle {
                val restored = WorkoutViewModel(app, db, handle)
                try {
                    assertTrue(restored.selected.isEmpty())
                    assertTrue(restored.sides.isEmpty())
                    val expected = if (index == 0) emptyMap() else mapOf(key to draft)
                    assertEquals(expected, restored.drafts)
                } finally {
                    restored.viewModelScope.cancel()
                }
            }
        }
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
            assertTrue(saved.get<List<*>>("drafts").orEmpty().isEmpty())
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
                assertTrue(vm.editingBusy)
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
            assertFalse(vm.editingBusy)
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
