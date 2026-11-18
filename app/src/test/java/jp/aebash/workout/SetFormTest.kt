package jp.aebash.workout

import org.junit.Assert.*
import org.junit.Test

class SetFormTest {
    private val id = "00000000-0000-0000-0000-000000000001"
    private fun read(form: SetForm, exerciseId: String) = form.toRecord(id, Exercises.get(exerciseId), 3)
    private fun fieldOf(form: SetForm, exerciseId: String) =
        assertThrows(InvalidFieldException::class.java) { read(form, exerciseId) }.field

    @Test fun weightSetReadsLoadAndReps() {
        val s = read(SetForm("2026-10-06", weight = "22.5", reps = "8", perSide = true, warmup = true), "bench-press")
        assertEquals(SetRecord(id, "2026-10-06", "bench-press", 3, 22_500, 8, null, true, true), s)
    }
    @Test fun bodyweightTreatsEmptyOrZeroAsNoAddedLoad() {
        assertNull(read(SetForm("2026-10-06", weight = "", reps = "12"), "push-up").weightGrams)
        assertNull(read(SetForm("2026-10-06", weight = "0.0", reps = "12"), "push-up").weightGrams)
        assertEquals(5_000L, read(SetForm("2026-10-06", weight = "5", reps = "12"), "push-up").weightGrams)
    }
    @Test fun holdReadsSecondsAndDropsPerSide() {
        val s = read(SetForm("2026-10-06", weight = "9", reps = "9", seconds = "45", perSide = true), "plank")
        assertEquals(45, s.seconds); assertNull(s.reps); assertNull(s.weightGrams); assertFalse(s.perSide)
    }
    @Test fun cardioAddsMinutesAndSecondsAndHasNoWarmup() {
        val s = read(SetForm("2026-10-06", minutes = "12", cardioSeconds = "30", warmup = true), "treadmill")
        assertEquals(750, s.seconds); assertFalse(s.warmup)
    }
    @Test fun errorsNameTheFieldAtFault() {
        assertEquals(SetField.OTHER, fieldOf(SetForm("2026-13-01", weight = "20", reps = "8"), "bench-press"))
        assertEquals(SetField.WEIGHT, fieldOf(SetForm("2026-10-06", weight = "", reps = "8"), "bench-press"))
        assertEquals(SetField.WEIGHT, fieldOf(SetForm("2026-10-06", weight = "1.2345", reps = "8"), "bench-press"))
        assertEquals(SetField.REPS, fieldOf(SetForm("2026-10-06", weight = "20", reps = "0"), "bench-press"))
        assertEquals(SetField.SECONDS, fieldOf(SetForm("2026-10-06", seconds = "x"), "plank"))
        assertEquals(SetField.MINUTES, fieldOf(SetForm("2026-10-06", minutes = "", cardioSeconds = "0"), "treadmill"))
        assertEquals(SetField.CARDIO_SECONDS, fieldOf(SetForm("2026-10-06", minutes = "1", cardioSeconds = "60"), "treadmill"))
        // A total of zero is the minutes' fault: that is the field to change.
        assertEquals(SetField.MINUTES, fieldOf(SetForm("2026-10-06", minutes = "0", cardioSeconds = "0"), "treadmill"))
        assertEquals(SetField.OTHER, fieldOf(SetForm("2026-10-06", weight = "20", reps = "8"), "custom-00000000-0000-0000-0000-000000000999"))
    }
}
