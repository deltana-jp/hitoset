package jp.aebash.workout

import org.junit.Assert.*
import androidx.compose.ui.test.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35], qualifiers = "ja")
class ExportRecoveryTest {
    private val good = SetRecord("00000000-0000-0000-0000-000000000001", "2026-10-06", "bench-press", 0,
        "kg", 22500, 8, null, false, false)
    private fun row(n: Int) = good.copy(id = "00000000-0000-0000-0000-${n.toString().padStart(12, '0')}", position = n.toLong())

    @Test fun validBackupNeedsNoExclusionsAndRoundTrips() {
        val plan = Backup.exportPlan(listOf(good), emptyList())
        assertTrue(plan.excluded.isEmpty())
        assertEquals(1, plan.exportedCount)
        assertEquals(listOf(good), Backup.decode(plan.json).sets)
    }
    @Test fun missingExerciseAndInvalidValuesAreIdentifiedWithoutChangingInput() {
        val orphan = row(2).copy(exerciseId = "missing-exercise")
        val invalid = row(3).copy(reps = 0)
        val malformedDate = row(4).copy(date = "2026-02-30")
        val source = listOf(good, orphan, invalid, malformedDate)
        val plan = Backup.exportPlan(source, emptyList())
        assertEquals(listOf(good), Backup.decode(plan.json).sets)
        assertEquals(listOf(orphan, invalid, malformedDate), plan.excluded.map { it.record })
        assertEquals(4, source.size)
        assertThrows(Exception::class.java) { Backup.encode(source, emptyList()) }
    }
    @Test fun duplicateIdentityOrPositionCannotMakeAnUnrestorableRecoveryFile() {
        val duplicateId = good.copy(position = 1)
        val duplicatePosition = row(2).copy(position = 0)
        val plan = Backup.exportPlan(listOf(good, duplicateId, duplicatePosition), emptyList())
        assertEquals(2, plan.excluded.size)
        assertEquals(listOf(good), Backup.decode(plan.json).sets)
    }
    @Test fun customExercisesRemainInTheRecoveryBackup() {
        val custom = Exercise("custom-00000000-0000-0000-0000-000000000009", "懸垂", "懸垂", "bodyweight", ExerciseGroup.BACK)
        val set = good.copy(exerciseId = custom.id, weightMode = "bodyweight", weightGrams = null)
        val plan = Backup.exportPlan(listOf(set, row(2).copy(exerciseId = "missing")), listOf(custom))
        val restored = Backup.decode(plan.json)
        assertEquals(listOf(set), restored.sets)
        assertEquals(listOf(custom), restored.exercises)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja")
class ExportReviewTest {
    @get:org.junit.Rule val compose = androidx.compose.ui.test.junit4.createComposeRule()
    @Test fun cannotSaveWhenAllRecordsAreInvalid() {
        val orphan = SetRecord("00000000-0000-0000-0000-000000000001", "2026-10-06", "missing", 0,
            "kg", 22500, 8, null, false, false)
        val plan = Backup.exportPlan(listOf(orphan), emptyList())
        var closed = false
        var confirmed = false
        compose.setContent { HitoTheme { ExportReview(plan, false, { confirmed = true }, { closed = true }) } }
        compose.onNodeWithText("正常な記録だけ保存").assertIsNotEnabled()
        compose.onNodeWithText("保存できる記録がありません。閉じて記録を確認してください。").assertExists()
        compose.onNodeWithText("キャンセル").performClick()
        compose.runOnIdle { assertTrue(closed); assertFalse(confirmed) }
    }
}
