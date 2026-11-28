package jp.co.deltana.hitoset

import java.time.LocalDate
import jp.co.deltana.hitoset.model.Metric
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.Side
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.model.approxWeightLabel
import jp.co.deltana.hitoset.model.estimateOneRepMax
import jp.co.deltana.hitoset.model.lastSet
import jp.co.deltana.hitoset.model.progress
import jp.co.deltana.hitoset.model.text
import jp.co.deltana.hitoset.model.weightLabel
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
        createdAt: Long = 1_700_000_000_000L + n * 1000L,
        unit: WeightUnit? = grams?.let { WeightUnit.KG }
    ) = SetRecord(id(n), date, exerciseId, grams, unit, reps, seconds, null, warmup, createdAt)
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
                ymd("2026-11-01") to WeightUnit.KG.exactKey(40000L),
                ymd("2026-11-02") to null,
                ymd("2026-11-03") to WeightUnit.KG.exactKey(45000L)
            ),
            p.days.map { it.date to it.value }
        )
        assertEquals(listOf(ymd("2026-11-01"), ymd("2026-11-03")), p.points.map { it.date })
        assertEquals(ymd("2026-11-03"), p.best?.date)
        assertEquals(weightLabel(45000L, WeightUnit.KG), p.best!!.text)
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
        assertEquals(80000L to id(1), estimateOneRepMax(sets)?.let { it.milli to it.set.id })
        assertEquals(70000L, estimateOneRepMax(sets.drop(1))?.milli)
        assertNull(estimateOneRepMax(sets.drop(2)))
    }

    @Test fun estimatedMaxIncludesTwelveRepsButExcludesThirteen() {
        val twelve = set(1, ymd("2026-11-01"), grams = 60000, reps = 12)
        val thirteen = set(2, ymd("2026-11-02"), grams = 100000, reps = 13)
        val estimate = estimateOneRepMax(listOf(twelve, thirteen))!!
        assertEquals(twelve, estimate.set)
        assertEquals(84000L, estimate.milli)
        assertNull(estimateOneRepMax(listOf(thirteen)))
    }

    @Test fun unilateralProgressAggregatesEachSideIndependently() {
        val exercise = builtIn("one-arm-dumbbell-row")
        val day = ymd("2026-11-01")
        val left = set(1, day, exercise.id, grams = 20000).copy(side = Side.LEFT)
        val right = set(2, day, exercise.id, grams = 30000).copy(side = Side.RIGHT)
        val laterLeft = set(3, day.plusDays(1), exercise.id, grams = 25000).copy(side = Side.LEFT)
        val rows = listOf(laterLeft, left, right)
        val leftProgress = progress(rows, exercise, Side.LEFT)
        val rightProgress = progress(rows, exercise, Side.RIGHT)
        assertEquals(listOf(listOf(left), listOf(laterLeft)), leftProgress.days.map { it.sets })
        assertEquals(
            listOf(20000L, 25000L).map(WeightUnit.KG::exactKey),
            leftProgress.points.map {
                it.value
            }
        )
        assertEquals(day.plusDays(1), leftProgress.best?.date)
        assertEquals(listOf(listOf(right)), rightProgress.days.map { it.sets })
        assertEquals(WeightUnit.KG.exactKey(30000L), rightProgress.best?.value)
        assertEquals(day, rightProgress.best?.date)
    }

    @Test fun displayUnitPrefersLatestWorkSetOverNewerWarmup() {
        val rows = listOf(
            set(3, ymd("2026-11-03"), warmup = true, unit = WeightUnit.KG),
            set(2, ymd("2026-11-02"), unit = WeightUnit.LB),
            set(1, ymd("2026-11-01"), unit = WeightUnit.KG)
        )
        val result = progress(rows, bench)
        assertEquals(WeightUnit.LB, result.displayUnit)
        assertEquals(ymd("2026-11-01"), result.best?.date)
        assertNull(result.days.last().value)
    }

    @Test fun warmupsAloneUseLatestUnitWithoutAnyBest() {
        val rows = listOf(
            set(2, ymd("2026-11-02"), warmup = true, unit = WeightUnit.LB),
            set(1, ymd("2026-11-01"), warmup = true, unit = WeightUnit.KG)
        )
        val result = progress(rows, bench)
        assertEquals(WeightUnit.LB, result.displayUnit)
        assertNull(result.best)
        assertEquals(emptyList<Long>(), result.points.map { it.value })
        assertEquals(listOf(null, null), result.days.map { it.value })
    }

    @Test fun estimatedMaxConvertsPoundsToKilogramsAfterEpley() {
        val row = set(1, ymd("2026-11-01"), grams = 62500, reps = 10, unit = WeightUnit.LB)
        val estimate = estimateOneRepMax(listOf(row), WeightUnit.KG)!!
        assertEquals(WeightUnit.KG, estimate.unit)
        assertEquals(377L, estimate.milli / 100)
    }

    @Test fun estimatedMaxConvertsKilogramsToPoundsAfterEpley() {
        val row = set(1, ymd("2026-11-01"), grams = 18500, reps = 12)
        val estimate = estimateOneRepMax(listOf(row), WeightUnit.LB)!!
        assertEquals(WeightUnit.LB, estimate.unit)
        assertEquals(570L, estimate.milli / 100)
    }

    @Test fun singleRepMaxTruncatesWhenConvertingUnits() {
        val pounds =
            set(1, ymd("2026-11-01"), grams = 62500, reps = 1, unit = WeightUnit.LB)
        val kilograms = set(2, ymd("2026-11-01"), grams = 18500, reps = 1)
        assertEquals(28349L, estimateOneRepMax(listOf(pounds), WeightUnit.KG)?.milli)
        assertEquals(40785L, estimateOneRepMax(listOf(kilograms), WeightUnit.LB)?.milli)
    }

    @Test fun mixedUnitsCompareByPhysicalWeightAndDisplayInLatestUnit() {
        val rows =
            listOf(
                // 50 kg > 100 lb (≈ 45.4 kg), and 120 lb (≈ 54.4 kg) > 50 kg.
                set(1, ymd("2026-11-01"), grams = 100000, reps = 8, unit = WeightUnit.LB),
                set(2, ymd("2026-11-02"), grams = 50000, reps = 8, unit = WeightUnit.KG),
                set(3, ymd("2026-11-03"), grams = 120000, reps = 8, unit = WeightUnit.LB)
            )
        val p = progress(rows, bench)
        assertEquals(WeightUnit.LB, p.displayUnit)
        assertEquals(ymd("2026-11-03"), p.best?.date)
        // Same-unit days keep exact value without conversion drift; different-unit days show approx.
        assertEquals(weightLabel(100000L, WeightUnit.LB), p.points[0].text)
        assertEquals(
            approxWeightLabel(WeightUnit.KG.convert(50000L, WeightUnit.LB), WeightUnit.LB),
            p.points[1].text
        )
        assertEquals(weightLabel(120000L, WeightUnit.LB), p.points[2].text)
        val est = estimateOneRepMax(rows, p.displayUnit)!!
        assertEquals(WeightUnit.LB, est.unit)
        assertEquals(id(3), est.set.id)
        assertEquals(152000L, est.milli)
    }
}
