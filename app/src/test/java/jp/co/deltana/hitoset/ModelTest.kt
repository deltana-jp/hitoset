package jp.co.deltana.hitoset

import java.time.LocalDate
import java.util.UUID
import jp.co.deltana.hitoset.model.Draft
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.Exercises
import jp.co.deltana.hitoset.model.InvalidStateException
import jp.co.deltana.hitoset.model.Kind
import jp.co.deltana.hitoset.model.Rules
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.Side
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.model.exercisesByLastRecorded
import jp.co.deltana.hitoset.model.inheritedWeightUnit
import jp.co.deltana.hitoset.model.recentExercises
import jp.co.deltana.hitoset.model.recentWeights
import jp.co.deltana.hitoset.model.recordChoices
import jp.co.deltana.hitoset.model.referenceSets
import jp.co.deltana.hitoset.model.setRuns
import jp.co.deltana.hitoset.model.sideNumbers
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
        assertEquals(1L, Rules.milliFromWeight("0.001", WeightUnit.KG))
        assertEquals(2_000_000L, Rules.milliFromWeight("2000", WeightUnit.KG))
        assertEquals(22500L, Rules.milliFromWeight(" 22.5 ", WeightUnit.KG))
        assertEquals(1001L, Rules.milliFromWeight("1.001", WeightUnit.KG))
        assertEquals(135500L, Rules.milliFromWeight("135.5", WeightUnit.LB))
        assertEquals(5000000L, Rules.milliFromWeight("5000", WeightUnit.LB))
    }

    @Test fun invalidWeightRejected() {
        listOf(
            "" to R.string.err_weight_required,
            "   " to R.string.err_weight_required,
            "0" to R.string.err_weight_range,
            "0.000" to R.string.err_weight_range,
            "-1" to R.string.err_weight_format,
            "1.0001" to R.string.err_weight_format,
            "2000.001" to R.string.err_weight_range,
            "2001" to R.string.err_weight_range,
            "NaN" to R.string.err_weight_format,
            "1e3" to R.string.err_weight_format,
            "abc" to R.string.err_weight_format
        ).forEach { (value, error) ->
            assertInputError("KG weight '$value'", error) {
                Rules.milliFromWeight(value, WeightUnit.KG)
            }
        }
        listOf("5000.001", "5001").forEach { value ->
            assertInputError("LB weight '$value'", R.string.err_weight_range) {
                Rules.milliFromWeight(value, WeightUnit.LB)
            }
        }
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
    }

    @Test fun draftDifferencesIgnoreUnitsOnlyWhenNoWeightIsRecorded() {
        listOf(Kind.TIME, Kind.CARDIO, Kind.BODYWEIGHT).forEach { kind ->
            val draft = Draft.default(kind)
            assertEquals(
                kind.name,
                false,
                draft.differsFrom(draft.copy(weightUnit = WeightUnit.LB), kind)
            )
            val changed = when (kind) {
                Kind.TIME -> draft.copy(seconds = "31")
                Kind.CARDIO -> draft.copy(minutes = "11")
                else -> draft.copy(reps = "11")
            }
            assertTrue(kind.name, draft.differsFrom(changed, kind))
        }
        val loaded = Draft(weight = "10", reps = "8")
        assertTrue(loaded.differsFrom(loaded.copy(weightUnit = WeightUnit.LB), Kind.BODYWEIGHT))
    }

    @Test fun positiveIntChecksBoundsAndFormat() {
        listOf("1" to 1, "10000" to 10000, " 42 " to 42).forEach { (value, expected) ->
            assertEquals(expected, Rules.positiveInt(value, 10000, R.string.reps_label))
        }
        listOf("0", "10001", "-1", "", "1.5", "2147483648").forEach { value ->
            assertInputError("integer '$value'", R.string.err_int_range) {
                Rules.positiveInt(value, 10000, R.string.reps_label)
            }
        }
    }

    @Test fun dateBoundaryAndLeap() {
        assertEquals(ymd("2024-02-29"), Rules.date("2024-02-29"))
        listOf("2026-02-29", "", "2026/10/06").forEach { value ->
            val error = assertThrows(value, InvalidStateException::class.java) { Rules.date(value) }
            assertErrorResource(value, R.string.err_date_required, error)
        }
    }

    @Test fun validationChecksYearAndSideBoundaries() {
        val plain = row(ymd("2026-10-06"), "push-up")
        listOf("1900-01-01", "2100-12-31").forEach { date ->
            val record = plain.copy(date = ymd(date))
            assertEquals(record, Rules.validate(record, builtIns::get))
        }
        listOf("1899-12-31", "2101-01-01").forEach { date ->
            assertInputError(date, R.string.err_date_range) {
                Rules.validate(plain.copy(date = ymd(date)), builtIns::get)
            }
        }
        val unilateral = plain.copy(
            exerciseId = "one-arm-dumbbell-row",
            weightMilli = 10000,
            weightUnit = WeightUnit.KG
        )
        assertInputError("missing side", R.string.err_side) {
            Rules.validate(unilateral, builtIns::get)
        }
        assertInputError("unexpected side", R.string.err_side) {
            Rules.validate(plain.copy(side = Side.LEFT), builtIns::get)
        }
        Side.entries.forEach { side ->
            val record = unilateral.copy(side = side)
            assertEquals(record, Rules.validate(record, builtIns::get))
        }
    }

    @Test fun customExerciseChecksIdentityNameAndUnilateralKind() {
        val valid = Exercise("custom-boundary", "a".repeat(40), Kind.BODYWEIGHT, unilateral = true)
        assertEquals(valid, Rules.customExercise(valid))
        listOf(
            "built-in id" to (valid.copy(id = "push-up") to R.string.err_exercise_id),
            "empty name" to (valid.copy(name = "") to R.string.err_exercise_name),
            "long name" to (valid.copy(name = "a".repeat(41)) to R.string.err_exercise_name),
            "leading space" to (valid.copy(name = " name") to R.string.err_exercise_name),
            "trailing space" to (valid.copy(name = "name ") to R.string.err_exercise_name),
            "newline" to (valid.copy(name = "a\nb") to R.string.err_exercise_name),
            "tab" to (valid.copy(name = "a\tb") to R.string.err_exercise_name),
            "English name" to (valid.copy(en = "Name") to R.string.err_exercise_name),
            "unilateral cardio" to (valid.copy(kind = Kind.CARDIO) to R.string.err_time_fields)
        ).forEach { (case, input) ->
            assertInputError(case, input.second) { Rules.customExercise(input.first) }
        }
    }

    @Test fun sideNumbersCountEachSideIndependently() {
        val base = row(ymd("2026-10-06"), "push-up")
        assertEquals(
            listOf(1, 1, 2, 2, 3),
            sideNumbers(
                listOf(Side.LEFT, Side.RIGHT, Side.LEFT, Side.RIGHT, Side.LEFT).map {
                    base.copy(side = it)
                }
            )
        )
        assertEquals(listOf(1, 2, 3), sideNumbers(List(3) { base }))
        assertEquals(emptyList<Int>(), sideNumbers(emptyList()))
    }

    @Test fun referenceSetsReturnAllSetsFromTheNearestPastDayInOrder() {
        val day = ymd("2026-10-06")
        val first = row(day.minusDays(1), "push-up")
        val second = first.copy(id = UUID.randomUUID().toString(), reps = 12)
        val rows = listOf(
            row(day.plusDays(1), "push-up"),
            row(day, "push-up"),
            first,
            row(day.minusDays(1), "plank"),
            second,
            row(day.minusDays(2), "push-up")
        )
        assertEquals(listOf(first, second), referenceSets(rows, "push-up", day))
        assertEquals(emptyList<SetRecord>(), referenceSets(rows, "push-up", day.minusDays(2)))
    }

    @Test fun theDaysOwnSetsNeitherReorderNorJoinItsChoices() {
        val day = ymd("2026-10-06")
        val exercises = Exercises.builtIn.take(7)
        val past = exercises.take(6).map { row(day.minusDays(1), it.id) }
        val before = recordChoices(past, builtIns, day).map { it.id }
        assertEquals(exercises.take(6).reversed().map { it.id }, before)
        val today = listOf(row(day, exercises[6].id), row(day, exercises[0].id))
        assertEquals(before, recordChoices(today + past, builtIns, day).map { it.id })
    }

    @Test fun recentWeightsFiltersBeforeTakingDistinctLoadsInRecordingOrder() {
        val date = ymd("2026-10-15")
        val bench = builtIn("bench-press")
        val rows = listOf(
            testSet(9, date.plusDays(1), weightMilli = 90000),
            testSet(4, date, weightMilli = 40000),
            testSet(5, date, weightMilli = 50000),
            testSet(6, date, weightMilli = 40000),
            testSet(7, date, weightMilli = 50000, weightUnit = WeightUnit.LB),
            testSet(8, date, "barbell-squat", 80000),
            testSet(1, date.minusDays(1), weightMilli = 10000),
            testSet(2, date.minusDays(1), weightMilli = 20000),
            testSet(3, date.minusDays(1), weightMilli = 30000)
        )
        assertEquals(
            listOf(40000L, 50000L, 30000L, 20000L).map { it to WeightUnit.KG },
            recentWeights(rows, bench, date, WeightUnit.KG, limit = 4)
        )
        assertEquals(
            listOf(50000L to WeightUnit.LB),
            recentWeights(rows, bench, date, WeightUnit.LB, limit = 4)
        )
    }

    @Test fun recentWeightsSkipsPlainBodyweightAndTimedExercises() {
        val date = ymd("2026-10-15")
        val pullUp = builtIn("pull-up")
        val rows = listOf(
            testSet(1, date, pullUp.id, 12000),
            testSet(2, date, pullUp.id, null)
        )
        assertEquals(
            listOf(12000L to WeightUnit.KG),
            recentWeights(rows, pullUp, date, WeightUnit.KG, limit = 3)
        )
        assertTrue(recentWeights(rows, pullUp, date, WeightUnit.LB, limit = 3).isEmpty())
        for (kind in listOf(Kind.TIME, Kind.CARDIO)) {
            val timed = pullUp.copy(kind = kind)
            assertTrue(recentWeights(rows, timed, date, WeightUnit.KG, limit = 4).isEmpty())
        }
    }

    @Test fun runsKeepOnlyConsecutiveSetsWithTheSameLoadUnitAndWarmupStatus() {
        val date = ymd("2026-10-15")
        val sets = listOf(
            testSet(1, date, warmup = true),
            testSet(2, date),
            testSet(3, date, reps = 7),
            testSet(4, date, weightUnit = WeightUnit.LB),
            testSet(5, date),
            testSet(6, date, weightMilli = 50000),
            testSet(7, date)
        )
        val runs = setRuns(sets)
        assertEquals(sets, runs.flatten())
        assertEquals(listOf(1, 2, 1, 1, 1, 1), runs.map { it.size })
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
            listOf("bench-press", "plank", "deadlift"),
            recordChoices(rows, builtIns, ymd("2026-11-06")).map { it.id }
        )
    }

    @Test fun aPastDayOffersWhatCameBeforeItAndOtherwiseWhatCameAfter() {
        val rows = listOf(
            row(ymd("2026-11-06"), "dips"),
            row(ymd("2026-11-05"), "plank"),
            row(ymd("2026-11-04"), "deadlift")
        )
        assertEquals(
            listOf("deadlift"),
            recordChoices(rows, builtIns, ymd("2026-11-05")).map { it.id }
        )
        assertEquals(
            listOf("dips", "plank"),
            recordChoices(rows, builtIns, ymd("2026-11-04")).map { it.id }
        )
    }
}
