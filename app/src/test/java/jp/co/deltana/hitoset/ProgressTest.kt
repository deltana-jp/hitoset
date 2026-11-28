package jp.co.deltana.hitoset

import jp.co.deltana.hitoset.model.Metric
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
    private val bench = builtIn("bench-press")

    @Test fun lastSetIsTheNewestWhateverTheDate() {
        val rows =
            listOf(
                testSet(1, ymd("2026-11-03")),
                testSet(2, ymd("2026-11-03")),
                testSet(3, ymd("2026-11-01")),
                testSet(4, ymd("2026-11-01"), "plank", null, null, 30)
            )
        assertEquals(testId(2), lastSet(rows, "bench-press", null)?.id)
        assertEquals(testId(3), lastSet(rows, "bench-press", null, ymd("2026-11-02"))?.id)
        assertNull(lastSet(rows, "deadlift", null))
    }

    @Test fun weightProgressIgnoresWarmupsAndKeepsDaysOldestFirst() {
        val rows =
            listOf(
                testSet(1, ymd("2026-11-03"), weightMilli = 45000),
                testSet(2, ymd("2026-11-01"), weightMilli = 60000, warmup = true),
                testSet(3, ymd("2026-11-01"), weightMilli = 40000),
                testSet(4, ymd("2026-11-02"), weightMilli = 50000, warmup = true),
                testSet(5, ymd("2026-11-05"), "deadlift")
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
                    testSet(1, ymd("2026-11-01"), squat.id, null, 20),
                    testSet(2, ymd("2026-11-01"), squat.id, null, 25)
                ),
                squat
            ).also {
                assertEquals(25L, it.best?.value)
            }.metric
        )
        val plank =
            listOf(
                testSet(1, ymd("2026-11-01"), "plank", null, null, 30),
                testSet(2, ymd("2026-11-01"), "plank", null, null, 45)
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
                testSet(1, ymd("2026-11-01"), "push-up", weightMilli = 10000, reps = 8),
                testSet(2, ymd("2026-11-02"), "push-up", weightMilli = null, reps = 12)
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
        val rows = listOf(testSet(1, ymd("2026-11-01")), testSet(2, ymd("2026-11-02")))
        val p = progress(rows, bench)
        assertEquals(ymd("2026-11-01"), p.best?.date)
    }

    @Test fun estimatedMaxUsesWorkSetsUpToTwelveReps() {
        val sets =
            listOf(
                testSet(1, ymd("2026-11-01"), weightMilli = 60000, reps = 10),
                testSet(2, ymd("2026-11-01"), weightMilli = 70000, reps = 1),
                testSet(3, ymd("2026-11-01"), weightMilli = 100000, reps = 5, warmup = true),
                testSet(4, ymd("2026-11-01"), weightMilli = 40000, reps = 30)
            )
        assertEquals(80000L to testId(1), estimateOneRepMax(sets)?.let { it.milli to it.set.id })
        assertEquals(70000L, estimateOneRepMax(sets.drop(1))?.milli)
        assertNull(estimateOneRepMax(sets.drop(2)))
    }

    @Test fun estimatedMaxIncludesTwelveRepsButExcludesThirteen() {
        val twelve = testSet(1, ymd("2026-11-01"), weightMilli = 60000, reps = 12)
        val thirteen = testSet(2, ymd("2026-11-02"), weightMilli = 100000, reps = 13)
        val estimate = estimateOneRepMax(listOf(twelve, thirteen))!!
        assertEquals(twelve, estimate.set)
        assertEquals(84000L, estimate.milli)
        assertNull(estimateOneRepMax(listOf(thirteen)))
    }

    @Test fun unilateralProgressAggregatesEachSideIndependently() {
        val exercise = builtIn("one-arm-dumbbell-row")
        val day = ymd("2026-11-01")
        val left = testSet(1, day, exercise.id, weightMilli = 20000).copy(side = Side.LEFT)
        val right = testSet(2, day, exercise.id, weightMilli = 30000).copy(side = Side.RIGHT)
        val laterLeft =
            testSet(3, day.plusDays(1), exercise.id, weightMilli = 25000).copy(side = Side.LEFT)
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
            testSet(3, ymd("2026-11-03"), warmup = true, weightUnit = WeightUnit.KG),
            testSet(2, ymd("2026-11-02"), weightUnit = WeightUnit.LB),
            testSet(1, ymd("2026-11-01"), weightUnit = WeightUnit.KG)
        )
        val result = progress(rows, bench)
        assertEquals(WeightUnit.LB, result.displayUnit)
        assertEquals(ymd("2026-11-01"), result.best?.date)
        assertNull(result.days.last().value)
    }

    @Test fun warmupsAloneUseLatestUnitWithoutAnyBest() {
        val rows = listOf(
            testSet(2, ymd("2026-11-02"), warmup = true, weightUnit = WeightUnit.LB),
            testSet(1, ymd("2026-11-01"), warmup = true, weightUnit = WeightUnit.KG)
        )
        val result = progress(rows, bench)
        assertEquals(WeightUnit.LB, result.displayUnit)
        assertNull(result.best)
        assertEquals(emptyList<Long>(), result.points.map { it.value })
        assertEquals(listOf(null, null), result.days.map { it.value })
    }

    @Test fun estimatedMaxConvertsPoundsToKilogramsAfterEpley() {
        val row = testSet(
            1,
            ymd("2026-11-01"),
            weightMilli = 62500,
            reps = 10,
            weightUnit = WeightUnit.LB
        )
        val estimate = estimateOneRepMax(listOf(row), WeightUnit.KG)!!
        assertEquals(WeightUnit.KG, estimate.unit)
        assertEquals(377L, estimate.milli / 100)
    }

    @Test fun estimatedMaxConvertsKilogramsToPoundsAfterEpley() {
        val row = testSet(1, ymd("2026-11-01"), weightMilli = 18500, reps = 12)
        val estimate = estimateOneRepMax(listOf(row), WeightUnit.LB)!!
        assertEquals(WeightUnit.LB, estimate.unit)
        assertEquals(570L, estimate.milli / 100)
    }

    @Test fun singleRepMaxTruncatesWhenConvertingUnits() {
        val pounds = testSet(
            1,
            ymd("2026-11-01"),
            weightMilli = 62500,
            reps = 1,
            weightUnit = WeightUnit.LB
        )
        val kilograms = testSet(2, ymd("2026-11-01"), weightMilli = 18500, reps = 1)
        assertEquals(28349L, estimateOneRepMax(listOf(pounds), WeightUnit.KG)?.milli)
        assertEquals(40785L, estimateOneRepMax(listOf(kilograms), WeightUnit.LB)?.milli)
    }

    @Test fun mixedUnitsCompareByPhysicalWeightAndDisplayInLatestUnit() {
        val lb = WeightUnit.LB
        val kg = WeightUnit.KG
        val rows =
            listOf(
                // 50 kg > 100 lb (≈ 45.4 kg), and 120 lb (≈ 54.4 kg) > 50 kg.
                testSet(1, ymd("2026-11-01"), weightMilli = 100000, reps = 8, weightUnit = lb),
                testSet(2, ymd("2026-11-02"), weightMilli = 50000, reps = 8, weightUnit = kg),
                testSet(3, ymd("2026-11-03"), weightMilli = 120000, reps = 8, weightUnit = lb)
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
        assertEquals(testId(3), est.set.id)
        assertEquals(152000L, est.milli)
    }
}
