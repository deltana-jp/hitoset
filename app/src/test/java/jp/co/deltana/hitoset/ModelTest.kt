package jp.co.deltana.hitoset

import java.time.LocalDate
import java.util.UUID
import jp.co.deltana.hitoset.model.Draft
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.Exercises
import jp.co.deltana.hitoset.model.Kind
import jp.co.deltana.hitoset.model.Rules
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.Side
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.model.exercisesByLastRecorded
import jp.co.deltana.hitoset.model.inheritedWeightUnit
import jp.co.deltana.hitoset.model.recentExercises
import jp.co.deltana.hitoset.model.recordChoices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelTest {
    private fun row(date: LocalDate, exerciseId: String) = SetRecord(
        UUID.randomUUID().toString(),
        date,
        exerciseId,
        null,
        null,
        10,
        null,
        null,
        false,
        1_700_000_000_000L
    )

    @Test fun exerciseSearchNormalizesKanaAndCharacterWidth() {
        listOf(
            "bench-press" to "べんち",
            "barbell-squat" to "すくわっと",
            "plank" to "ぷらんく",
            "bench-press" to "ﾍﾞﾝﾁ",
            "bench-press" to "ＢＥＮＣＨ",
            "bench-press" to "  べんち  ",
            "bench-press" to ""
        ).forEach { (id, query) ->
            assertTrue("$id should match $query", builtIn(id).matches(query))
        }
        val custom = Exercise("custom-kana", "べんちぷれす", Kind.WEIGHT)
        assertTrue(custom.matches("ベンチ"))
        assertTrue(custom.copy(name = "ﾍﾞﾝﾁ ＢＥＮＣＨ").matches("bench"))
        assertTrue(custom.copy(name = "ﾍﾞﾝﾁ ＢＥＮＣＨ").matches("べんち"))
    }

    @Test fun decimalWeightExact() {
        assertEquals(22500L, Rules.milliFromWeight("22.5", WeightUnit.KG))
        assertEquals(1001L, Rules.milliFromWeight("1.001", WeightUnit.KG))
        assertEquals(135500L, Rules.milliFromWeight("135.5", WeightUnit.LB))
        assertEquals(5000000L, Rules.milliFromWeight("5000", WeightUnit.LB))
    }

    @Test fun invalidWeightRejected() {
        listOf("NaN", "-1", "0", "1.0001", "2001", "1e3").forEach {
            assertThrows(Exception::class.java) { Rules.milliFromWeight(it, WeightUnit.KG) }
        }
        assertThrows(Exception::class.java) { Rules.milliFromWeight("5001", WeightUnit.LB) }
    }

    @Test fun draftStartInheritsUnitAcrossSidesAndPlainBodyweightSets() {
        val pullUp = builtIn("pull-up")
        val weighted = SetRecord(
            UUID.randomUUID().toString(),
            ymd("2026-10-01"),
            pullUp.id,
            25000,
            WeightUnit.LB,
            8,
            null,
            null,
            false,
            1000L
        )
        val plain = SetRecord(
            UUID.randomUUID().toString(),
            ymd("2026-10-02"),
            pullUp.id,
            null,
            null,
            12,
            null,
            null,
            false,
            2000L
        )
        // Newest day first, as stored in DB.
        val draft = Draft.start(listOf(plain, weighted), pullUp, null, ymd("2026-10-03"))
        assertEquals("", draft.weight)
        assertEquals(WeightUnit.LB, draft.weightUnit)
        assertEquals("12", draft.reps)

        val uni = builtIn("one-arm-dumbbell-row")
        val left = SetRecord(
            UUID.randomUUID().toString(),
            ymd("2026-10-01"),
            uni.id,
            45000,
            WeightUnit.LB,
            10,
            null,
            Side.LEFT,
            false,
            1000L
        )
        val rightDraft = Draft.start(listOf(left), uni, Side.RIGHT, ymd("2026-10-02"))
        assertEquals("45", rightDraft.weight)
        assertEquals(WeightUnit.LB, rightDraft.weightUnit)

        // When both sides have history in different units, follow the latest exercise-wide unit.
        val olderLeftKg = SetRecord(
            UUID.randomUUID().toString(),
            ymd("2026-10-01"),
            uni.id,
            20000,
            WeightUnit.KG,
            10,
            null,
            Side.LEFT,
            false,
            1000L
        )
        val newerRightLb = SetRecord(
            UUID.randomUUID().toString(),
            ymd("2026-10-02"),
            uni.id,
            45000,
            WeightUnit.LB,
            8,
            null,
            Side.RIGHT,
            false,
            2000L
        )
        val switchedLeft =
            Draft.start(listOf(newerRightLb, olderLeftKg), uni, Side.LEFT, ymd("2026-10-02"))
        assertEquals("45", switchedLeft.weight)
        assertEquals(WeightUnit.LB, switchedLeft.weightUnit)
        assertEquals("8", switchedLeft.reps)

        val fresh = Draft.start(
            emptyList(),
            builtIn("bench-press"),
            null,
            ymd("2026-10-02"),
            WeightUnit.LB
        )
        assertEquals("20", fresh.weight)
        assertEquals(WeightUnit.LB, fresh.weightUnit)
    }

    @Test fun unrecordedExerciseFallsBackToLatestWeightedUnitAcrossExercisesThenLocale() {
        val bench = builtIn("bench-press")
        val squat = builtIn("barbell-squat")
        val olderBenchKg = SetRecord(
            UUID.randomUUID().toString(),
            ymd("2026-10-01"),
            bench.id,
            60000,
            WeightUnit.KG,
            8,
            null,
            null,
            false,
            1000L
        )
        val newerSquatLb = SetRecord(
            UUID.randomUUID().toString(),
            ymd("2026-10-02"),
            squat.id,
            225000,
            WeightUnit.LB,
            5,
            null,
            null,
            false,
            2000L
        )
        val rows = listOf(newerSquatLb, olderBenchKg)

        // An unrecorded exercise inherits the most recent weighted unit across all exercises.
        val deadliftDraft = Draft.start(
            rows,
            builtIn("deadlift"),
            null,
            ymd("2026-10-03"),
            WeightUnit.KG
        )
        assertEquals("20", deadliftDraft.weight)
        assertEquals(WeightUnit.LB, deadliftDraft.weightUnit)

        // An exercise with its own history keeps its own latest unit over a newer set in another exercise.
        val benchDraft = Draft.start(rows, bench, null, ymd("2026-10-03"), WeightUnit.LB)
        assertEquals("60", benchDraft.weight)
        assertEquals(WeightUnit.KG, benchDraft.weightUnit)

        // Backfilling before the exercise's first record still prefers the exercise's own unit over another exercise.
        val earlierBenchDraft = Draft.start(rows, bench, null, ymd("2026-09-25"), WeightUnit.LB)
        assertEquals("10", earlierBenchDraft.weight)
        assertEquals(WeightUnit.KG, earlierBenchDraft.weightUnit)
        assertEquals(
            WeightUnit.KG,
            inheritedWeightUnit(rows, bench.id, ymd("2026-09-25"), WeightUnit.LB)
        )

        // With no weighted sets anywhere, falls back to the system default unit.
        val plainOnly = listOf(row(ymd("2026-10-02"), "push-up"))
        assertEquals(
            WeightUnit.LB,
            inheritedWeightUnit(plainOnly, "deadlift", ymd("2026-10-03"), WeightUnit.LB)
        )
        assertEquals(
            WeightUnit.KG,
            inheritedWeightUnit(rows, bench.id, ymd("2026-10-03"), WeightUnit.LB)
        )
        assertEquals(
            WeightUnit.LB,
            inheritedWeightUnit(rows, "deadlift", ymd("2026-10-03"), WeightUnit.KG)
        )

        // Timed sets ignore weightUnit differences when checking for edits.
        val timedKg = Draft(weightUnit = WeightUnit.KG, seconds = "30")
        val timedLb = timedKg.copy(weightUnit = WeightUnit.LB)
        assertEquals(false, timedKg.differsFrom(timedLb, Kind.TIME))
        assertEquals(false, timedKg.differsFrom(timedLb, Kind.CARDIO))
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
        assertEquals(emptyList<Exercise>(), recentExercises(rows, builtIns, limit = 0))
    }

    @Test fun recentAndRecordChoicesShareLastRecordedOrder() {
        val rows = listOf(
            row(ymd("2026-11-06"), "dips"),
            row(ymd("2026-11-06"), "bench-press"),
            row(ymd("2026-11-05"), "bench-press"),
            row(ymd("2026-11-05"), "plank"),
            row(ymd("2026-11-05"), "bench-press"),
            row(ymd("2026-11-04"), "deadlift")
        )
        assertEquals(
            listOf("bench-press", "dips", "plank", "deadlift"),
            recentExercises(rows, builtIns).map { it.id }
        )
        assertEquals(
            listOf("bench-press", "dips", "plank", "deadlift"),
            exercisesByLastRecorded(rows, Exercises.builtIn).take(4).map { it.id }
        )
        assertEquals(
            listOf("bench-press", "plank", "deadlift", "dips"),
            recordChoices(rows, builtIns, ymd("2026-11-06")).map { it.id }
        )
    }
}
