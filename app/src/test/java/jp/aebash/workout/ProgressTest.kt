package jp.aebash.workout

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProgressTest {
    private fun id(n: Int) = "00000000-0000-0000-0000-%012d".format(n)
    private fun set(
        n: Int,
        date: LocalDate,
        exerciseId: String = "bench-press",
        grams: Long? = 40000,
        reps: Int? = 8,
        seconds: Int? = null,
        warmup: Boolean = false,
        createdAt: Long = 1_700_000_000_000L + n * 1000L
    ) = SetRecord(id(n), date, exerciseId, grams, reps, seconds, null, warmup, createdAt)
    private val bench = builtIn("bench-press")

    @Test fun lastSetIsTheNewestWhateverTheDate() {
        val rows =
            listOf(
                set(1, ymd("2026-11-03")),
                set(2, ymd("2026-11-03")),
                set(3, ymd("2026-11-01")),
                set(4, ymd("2026-11-01"), "plank", null, null, 30)
            )
        assertEquals(id(2), lastSet(rows, "bench-press", null)?.id)
        assertEquals(id(3), lastSet(rows, "bench-press", null, ymd("2026-11-02"))?.id)
        assertNull(lastSet(rows, "deadlift", null))
    }

    @Test fun weightProgressIgnoresWarmupsAndKeepsDaysOldestFirst() {
        val rows =
            listOf(
                set(1, ymd("2026-11-03"), grams = 45000),
                set(2, ymd("2026-11-01"), grams = 60000, warmup = true),
                set(3, ymd("2026-11-01"), grams = 40000),
                set(4, ymd("2026-11-02"), grams = 50000, warmup = true),
                set(5, ymd("2026-11-05"), "deadlift")
            )
        val p = progress(rows, bench)
        assertEquals(Metric.MAX_WEIGHT, p.metric)
        assertEquals(
            listOf(
                ymd("2026-11-01") to 40000L,
                ymd("2026-11-02") to null,
                ymd("2026-11-03") to 45000L
            ),
            p.days.map { it.date to it.value }
        )
        assertEquals(listOf(ymd("2026-11-01"), ymd("2026-11-03")), p.points.map { it.date })
        assertEquals(ymd("2026-11-03"), p.best?.date)
        assertEquals(text(R.string.weight_kg, "45"), p.metric.text(p.best!!.value))
    }

    @Test fun metricFollowsWhatWasRecorded() {
        val squat = builtIn("bodyweight-squat")
        assertEquals(
            Metric.MAX_REPS,
            progress(
                listOf(
                    set(1, ymd("2026-11-01"), squat.id, null, 20),
                    set(2, ymd("2026-11-01"), squat.id, null, 25)
                ),
                squat
            ).also {
                assertEquals(25L, it.best?.value)
            }.metric
        )
        val plank =
            listOf(
                set(1, ymd("2026-11-01"), "plank", null, null, 30),
                set(2, ymd("2026-11-01"), "plank", null, null, 45)
            )
        assertEquals(
            Metric.LONGEST_DURATION to 45L,
            progress(plank, builtIn("plank")).let {
                it.metric to
                    it.best?.value
            }
        )
        val bike = plank.map { it.copy(exerciseId = "bike") }
        assertEquals(
            Metric.TOTAL_DURATION to 75L,
            progress(bike, builtIn("bike")).let {
                it.metric to
                    it.best?.value
            }
        )
        assertNull(progress(emptyList(), bench).best)
    }

    @Test fun theKindAloneDecidesTheMetric() {
        assertEquals(Metric.MAX_WEIGHT, progress(emptyList(), bench).metric)
        val loaded =
            listOf(
                set(1, ymd("2026-11-01"), "push-up", grams = 10000, reps = 8),
                set(2, ymd("2026-11-02"), "push-up", grams = null, reps = 12)
            )
        assertEquals(
            Metric.MAX_REPS to 12L,
            progress(loaded, builtIn("push-up")).let {
                it.metric to
                    it.best?.value
            }
        )
    }

    @Test fun bestIsTheFirstDayTheValueWasReached() {
        val p = progress(listOf(set(1, ymd("2026-11-01")), set(2, ymd("2026-11-02"))), bench)
        assertEquals(ymd("2026-11-01"), p.best?.date)
    }

    @Test fun estimatedMaxUsesWorkSetsUpToTwelveReps() {
        val sets =
            listOf(
                set(1, ymd("2026-11-01"), grams = 60000, reps = 10),
                set(2, ymd("2026-11-01"), grams = 70000, reps = 1),
                set(3, ymd("2026-11-01"), grams = 100000, reps = 5, warmup = true),
                set(4, ymd("2026-11-01"), grams = 40000, reps = 30)
            )
        assertEquals(80000L to id(1), estimateOneRepMax(sets)?.let { it.first to it.second.id })
        assertEquals(70000L, estimateOneRepMax(sets.drop(1))?.first)
        assertNull(estimateOneRepMax(sets.drop(2)))
    }
}
