package jp.aebash.workout

import java.time.LocalDate
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ModelTest {
    private fun row(date: LocalDate, exerciseId: String) = SetRecord(
        UUID.randomUUID().toString(),
        date,
        exerciseId,
        null,
        10,
        null,
        null,
        false,
        1_700_000_000_000L
    )

    @Test fun decimalWeightExact() {
        assertEquals(22500L, Rules.gramsFromKg("22.5"))
        assertEquals(1001L, Rules.gramsFromKg("1.001"))
    }

    @Test fun invalidWeightRejected() {
        listOf("NaN", "-1", "0", "1.0001", "2001", "1e3").forEach {
            assertThrows(Exception::class.java) { Rules.gramsFromKg(it) }
        }
    }

    @Test fun decimalRepsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            Rules.positiveInt("1.5", 10000, R.string.reps_label)
        }
    }

    @Test fun dateBoundaryAndLeap() {
        assertEquals(ymd("2024-02-29"), Rules.date("2024-02-29"))
        assertThrows(Exception::class.java) { Rules.date("2026-02-29") }
    }

    @Test fun recentKeepsLatestFirstWithoutDuplicates() {
        val rows = listOf(
            row(ymd("2026-11-05"), "bench-press"),
            row(ymd("2026-11-05"), "plank"),
            row(ymd("2026-11-04"), "deadlift"),
            row(ymd("2026-11-03"), "bench-press")
        )
        assertEquals(
            listOf("plank", "bench-press", "deadlift"),
            recentExercises(rows, builtIns).map { it.id }
        )
    }

    @Test fun recentHonoursLimit() {
        val rows = Exercises.builtIn.take(8).mapIndexed { i, e -> row(ymd("2026-11-05"), e.id) }
        assertEquals(6, recentExercises(rows, builtIns).size)
    }
}
