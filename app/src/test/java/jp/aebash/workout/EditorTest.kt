package jp.aebash.workout

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja")
class EditorTest {
    @get:Rule val compose = createComposeRule()
    @Test fun saveNumericalSet() {
        var saved: SetRecord? = null
        compose.setContent { HitoTheme { SetEditor("00000000-0000-0000-0000-000000000001", "2026-10-06", "bench-press", null, false, false, {}, { saved = it }) } }
        compose.onNodeWithText("重量（kg）").performTextInput("22.5")
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle { assertEquals(22500L, saved?.weightGrams); assertEquals(10, saved?.reps) }
    }
    @Test fun cancelDoesNotSave() {
        var saved = false; var closed = false
        compose.setContent { HitoTheme { SetEditor("00000000-0000-0000-0000-000000000001", "2026-10-06", "bench-press", null, false, false, { closed = true }, { saved = true }) } }
        compose.onNodeWithText("キャンセル").performClick()
        compose.onNodeWithText("破棄する").performClick()
        compose.runOnIdle { assertFalse(saved); assertTrue(closed) }
    }
    @Test fun invalidInputStaysOpen() {
        var saved = false
        compose.setContent { HitoTheme { SetEditor("00000000-0000-0000-0000-000000000001", "2026-10-06", "bench-press", null, false, false, {}, { saved = true }) } }
        compose.onNodeWithText("保存する").performClick()
        compose.onNodeWithText("重量は小数3桁までの数値で入力してください").assertExists()
        compose.runOnIdle { assertFalse(saved) }
    }
    @Test fun timeSetSavesSeconds() {
        var saved: SetRecord? = null
        compose.setContent { HitoTheme { SetEditor("00000000-0000-0000-0000-000000000001", "2026-10-06", "plank", null, false, false, {}, { saved = it }) } }
        compose.onNodeWithText("時間（秒）").performTextReplacement("45")
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle { assertEquals(45, saved?.seconds); assertNull(saved?.reps); assertEquals("unknown", saved?.weightMode) }
    }
    @Test fun editingKeepsIdentity() {
        var saved: SetRecord? = null
        val old = SetRecord("00000000-0000-0000-0000-000000000001", "2026-10-06", "bench-press", 4, "kg", 40000, 8, null, false, false)
        compose.setContent { HitoTheme { SetEditor(old.id, old.date, old.exerciseId, old, false, true, {}, { saved = it }) } }
        compose.onNodeWithText("回数").performTextReplacement("6")
        compose.onNodeWithText("保存する").performClick()
        compose.runOnIdle { assertEquals(old.id, saved?.id); assertEquals(6, saved?.reps); assertEquals(4L, saved?.position) }
    }
    @Test fun busyPreventsResubmission() {
        compose.setContent { HitoTheme { SetEditor("00000000-0000-0000-0000-000000000001", "2026-10-06", "bench-press", null, true, false, {}, {}) } }
        compose.onNodeWithText("保存中…").assertIsNotEnabled()
        compose.onNodeWithText("キャンセル").assertIsNotEnabled()
    }
    @Test fun draftSurvivesSavedStateRestore() {
        val restoration = androidx.compose.ui.test.junit4.StateRestorationTester(compose)
        restoration.setContent { HitoTheme { SetEditor("00000000-0000-0000-0000-000000000001", "2026-10-06", "bench-press", null, false, false, {}, {}) } }
        compose.onNodeWithText("重量（kg）").performTextInput("17.5")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("重量（kg）").assertTextContains("17.5")
    }
}
