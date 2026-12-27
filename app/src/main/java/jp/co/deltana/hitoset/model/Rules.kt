package jp.co.deltana.hitoset.model

import androidx.annotation.StringRes
import java.math.BigDecimal
import java.time.LocalDate
import jp.co.deltana.hitoset.R

object Rules {
    // The years a set may be dated in; the date picker caps selection at today within this span.
    val years = 1900..2100
    val MIN_DATE: LocalDate = LocalDate.of(years.first, 1, 1)

    const val MAX_REPS = 10_000
    const val MAX_SECONDS = 86_400
    const val MAX_MINUTES = 1_440
    const val MAX_CARDIO_SECONDS = 59
    const val MAX_EXERCISE_NAME_LENGTH = 40

    private val WEIGHT_PATTERN = Regex("[0-9]+(?:\\.[0-9]{1,3})?")

    fun date(value: String): LocalDate =
        runCatching { LocalDate.parse(value) }.getOrNull() ?: fail(R.string.err_date_required)

    fun milliFromWeight(value: String, unit: WeightUnit): Long {
        val trimmed = value.trim()
        need(trimmed.isNotEmpty(), R.string.err_weight_required)
        need(WEIGHT_PATTERN.matches(trimmed), R.string.err_weight_format)
        val result = BigDecimal(trimmed).movePointRight(3).longValueExact()
        need(
            result in 1..unit.maxMilli,
            R.string.err_weight_range,
            unit.maxUnits,
            text(unit.label)
        )
        return result
    }

    fun hasNonZeroWeight(value: String): Boolean {
        val trimmed = value.trim()
        return trimmed.isNotEmpty() && trimmed.toBigDecimalOrNull()?.signum() != 0
    }

    fun positiveInt(value: String, max: Int, @StringRes label: Int): Int {
        val number = value.trim().toIntOrNull()
        need(number != null && number in 1..max, R.string.err_int_range, text(label), max)
        return number
    }

    fun customExercise(exercise: Exercise): Exercise {
        need(exercise.custom, R.string.err_exercise_id)
        need(
            exercise.en == null &&
                exercise.name == exercise.name.trim() &&
                exercise.name.length in 1..MAX_EXERCISE_NAME_LENGTH &&
                exercise.name.none { it.isISOControl() },
            R.string.err_exercise_name
        )
        need(!exercise.unilateral || exercise.kind.allowsUnilateral, R.string.err_time_fields)
        return exercise
    }

    // find looks up the exercise to check against: stored data uses the database's or the file's, a form its own.
    fun validate(record: SetRecord, find: (String) -> Exercise?): SetRecord {
        need(record.date.year in years, R.string.err_date_range)
        val exercise = find(record.exerciseId) ?: fail(R.string.err_unknown_exercise)
        need((record.weightMilli == null) == (record.weightUnit == null), R.string.err_weight)
        if (record.weightMilli != null) {
            need(record.weightMilli in 1..record.weightUnit!!.maxMilli, R.string.err_weight)
        }
        when (exercise.kind) {
            Kind.WEIGHT -> need(record.weightMilli != null, R.string.err_weight_required)
            Kind.BODYWEIGHT -> {}
            Kind.TIME, Kind.CARDIO -> need(record.weightMilli == null, R.string.err_weight_mismatch)
        }
        if (exercise.kind.timed) {
            need(
                record.seconds != null && record.seconds in 1..MAX_SECONDS && record.reps == null,
                R.string.err_time
            )
        } else {
            need(
                record.reps != null && record.reps in 1..MAX_REPS && record.seconds == null,
                R.string.err_reps
            )
        }
        need((record.side != null) == exercise.unilateral, R.string.err_side)
        need(!record.warmup || exercise.kind.allowsWarmup, R.string.err_time_fields)
        need(record.createdAt >= 0, R.string.err_created_at)
        return record
    }
}
