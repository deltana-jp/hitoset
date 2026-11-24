package jp.aebash.workout

import androidx.annotation.StringRes
import java.math.BigDecimal
import java.time.LocalDate

object Rules {
    // The years a set may be dated in; the date picker offers the same span.
    val years = 1900..2100
    fun date(value: String): LocalDate =
        runCatching { LocalDate.parse(value) }.getOrNull() ?: fail(R.string.err_date_required)

    fun milliFromWeight(value: String, unit: WeightUnit): Long {
        need(value.isNotBlank(), R.string.err_weight_required)
        need(Regex("[0-9]+(?:\\.[0-9]{1,3})?").matches(value.trim()), R.string.err_weight_format)
        val result = BigDecimal(value.trim()).movePointRight(3).longValueExact()
        need(
            result in 1..unit.maxMilli,
            R.string.err_weight_range,
            unit.maxUnits,
            text(unit.label)
        )
        return result
    }
    fun positiveInt(value: String, max: Int, @StringRes label: Int): Int {
        val number = value.trim().toIntOrNull()
        need(number != null && number in 1..max, R.string.err_int_range, text(label), max)
        return number
    }

    fun customExercise(e: Exercise): Exercise {
        need(e.custom, R.string.err_exercise_id)
        need(
            e.en == null && e.name == e.name.trim() && e.name.length in 1..40 &&
                e.name.none { it.isISOControl() },
            R.string.err_exercise_name
        )
        need(!e.unilateral || e.kind.allowsUnilateral, R.string.err_time_fields)
        return e
    }

    // find looks up the exercise to check against: stored data uses the database's or the file's, a form its own.
    fun validate(s: SetRecord, find: (String) -> Exercise?): SetRecord {
        need(s.date.year in years, R.string.err_date_range)
        val ex = find(s.exerciseId) ?: fail(R.string.err_unknown_exercise)
        need((s.weightMilli == null) == (s.weightUnit == null), R.string.err_weight)
        if (s.weightMilli != null) {
            need(s.weightMilli in 1..s.weightUnit!!.maxMilli, R.string.err_weight)
        }
        when (ex.kind) {
            Kind.WEIGHT -> need(s.weightMilli != null, R.string.err_weight_required)
            Kind.BODYWEIGHT -> {}
            Kind.TIME, Kind.CARDIO -> need(s.weightMilli == null, R.string.err_weight_mismatch)
        }
        if (ex.kind.timed) {
            need(s.seconds != null && s.seconds in 1..86400 && s.reps == null, R.string.err_time)
        } else {
            need(s.reps != null && s.reps in 1..10000 && s.seconds == null, R.string.err_reps)
        }
        need((s.side != null) == ex.unilateral, R.string.err_side)
        need(!s.warmup || ex.kind.allowsWarmup, R.string.err_time_fields)
        need(s.createdAt >= 0, R.string.err_created_at)
        return s
    }
}
