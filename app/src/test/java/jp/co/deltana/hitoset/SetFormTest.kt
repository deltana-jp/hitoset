package jp.co.deltana.hitoset

import jp.co.deltana.hitoset.model.InvalidFieldException
import jp.co.deltana.hitoset.model.SetField
import jp.co.deltana.hitoset.model.SetForm
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.model.toRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SetFormTest {
    private val id = "00000000-0000-0000-0000-000000000001"
    private val created = 1_700_000_000_000L
    private fun read(form: SetForm, exerciseId: String) =
        form.toRecord(id, builtIn(exerciseId), created)
    private fun fieldOf(form: SetForm, exerciseId: String) =
        assertThrows(InvalidFieldException::class.java) { read(form, exerciseId) }.field

    @Test fun weightSetReadsLoadAndReps() {
        val s =
            read(
                SetForm(ymd("2026-10-06"), weight = "22.5", reps = "8", warmup = true),
                "bench-press"
            )
        assertEquals(
            SetRecord(
                id,
                ymd("2026-10-06"),
                "bench-press",
                22_500,
                WeightUnit.KG,
                8,
                null,
                null,
                true,
                created
            ),
            s
        )
        val lb =
            read(
                SetForm(
                    ymd("2026-10-06"),
                    weight = "135",
                    reps = "5",
                    weightUnit = WeightUnit.LB
                ),
                "bench-press"
            )
        assertEquals(135_000L, lb.weightMilli)
        assertEquals(WeightUnit.LB, lb.weightUnit)
    }

    @Test fun bodyweightTreatsEmptyOrZeroAsNoAddedLoad() {
        val empty = read(SetForm(ymd("2026-10-06"), weight = "", reps = "12"), "push-up")
        assertNull(empty.weightMilli)
        assertNull(empty.weightUnit)
        val zero = read(
            SetForm(ymd("2026-10-06"), weight = "0.0", reps = "12", weightUnit = WeightUnit.LB),
            "push-up"
        )
        assertNull(zero.weightMilli)
        assertNull(zero.weightUnit)
        val loaded = read(
            SetForm(ymd("2026-10-06"), weight = "25", reps = "12", weightUnit = WeightUnit.LB),
            "push-up"
        )
        assertEquals(25_000L, loaded.weightMilli)
        assertEquals(WeightUnit.LB, loaded.weightUnit)
    }

    @Test fun holdReadsSeconds() {
        val s = read(SetForm(ymd("2026-10-06"), weight = "9", reps = "9", seconds = "45"), "plank")
        assertEquals(45, s.seconds)
        assertNull(s.reps)
        assertNull(s.weightMilli)
        assertNull(s.weightUnit)
    }

    @Test fun cardioAddsMinutesAndSecondsAndHasNoWarmup() {
        val s =
            read(
                SetForm(ymd("2026-10-06"), minutes = "12", cardioSeconds = "30", warmup = true),
                "treadmill"
            )
        assertEquals(750, s.seconds)
        assertFalse(s.warmup)
    }

    @Test fun errorsNameTheFieldAtFault() {
        assertEquals(
            SetField.OTHER,
            fieldOf(SetForm(ymd("1899-12-31"), weight = "20", reps = "8"), "bench-press")
        )
        assertEquals(
            SetField.WEIGHT,
            fieldOf(SetForm(ymd("2026-10-06"), weight = "", reps = "8"), "bench-press")
        )
        assertEquals(
            SetField.WEIGHT,
            fieldOf(SetForm(ymd("2026-10-06"), weight = "1.2345", reps = "8"), "bench-press")
        )
        assertEquals(
            SetField.REPS,
            fieldOf(SetForm(ymd("2026-10-06"), weight = "20", reps = "0"), "bench-press")
        )
        assertEquals(SetField.SECONDS, fieldOf(SetForm(ymd("2026-10-06"), seconds = "x"), "plank"))
        assertEquals(
            SetField.MINUTES,
            fieldOf(SetForm(ymd("2026-10-06"), minutes = "", cardioSeconds = "0"), "treadmill")
        )
        assertEquals(
            SetField.CARDIO_SECONDS,
            fieldOf(SetForm(ymd("2026-10-06"), minutes = "1", cardioSeconds = "60"), "treadmill")
        )
        // A total of zero is the minutes' fault: that is the field to change.
        assertEquals(
            SetField.MINUTES,
            fieldOf(SetForm(ymd("2026-10-06"), minutes = "0", cardioSeconds = "0"), "treadmill")
        )
    }
}
