package jp.aebash.workout

import androidx.annotation.StringRes
import java.time.LocalDate

// What one day of an exercise is measured by. Warm-up sets never count toward it.
enum class Metric(@StringRes val label: Int) {
    MAX_WEIGHT(R.string.metric_max_weight),
    MAX_REPS(R.string.metric_max_reps),
    LONGEST_DURATION(R.string.metric_longest_duration),
    TOTAL_DURATION(R.string.metric_total_duration)
}

fun Metric.text(value: Long): UiText = when (this) {
    Metric.MAX_WEIGHT -> text(R.string.weight_kg, kgText(value))
    Metric.MAX_REPS -> text(R.string.reps_count, value.toInt())
    Metric.LONGEST_DURATION, Metric.TOTAL_DURATION -> durationText(value)
}

// value is null on a day with nothing to measure, e.g. only warm-ups or no weight entered.
data class DayStat(val date: LocalDate, val sets: List<SetRecord>, val value: Long?)

data class DayPoint(val date: LocalDate, val value: Long)

class Progress(val metric: Metric, val days: List<DayStat>) {
    val points = days.mapNotNull { d -> d.value?.let { DayPoint(d.date, it) } }

    // The first day the best value was reached.
    val best = points.maxByOrNull { it.value }
}

// days are oldest first.
fun progress(rows: List<SetRecord>, ex: Exercise, side: Side? = null): Progress {
    val sets = rows.filter { it.exerciseId == ex.id && it.side == side }
    // The exercise's kind decides, not single sets: one weighted set must not hide every bodyweight day.
    val metric = when (ex.kind) {
        Kind.TIME -> Metric.LONGEST_DURATION
        Kind.CARDIO -> Metric.TOTAL_DURATION
        Kind.WEIGHT -> Metric.MAX_WEIGHT
        Kind.BODYWEIGHT -> Metric.MAX_REPS
    }
    return Progress(
        metric,
        sets.groupBy { it.date }.toSortedMap().map { (date, list) ->
            val work = list.filterNot { it.warmup }
            DayStat(
                date,
                list,
                when (metric) {
                    Metric.MAX_WEIGHT -> work.mapNotNull { it.weightGrams }.maxOrNull()

                    Metric.MAX_REPS -> work.mapNotNull { it.reps?.toLong() }.maxOrNull()

                    Metric.LONGEST_DURATION -> work.mapNotNull { it.seconds?.toLong() }.maxOrNull()

                    Metric.TOTAL_DURATION -> work.mapNotNull {
                        it.seconds?.toLong()
                    }.takeIf { it.isNotEmpty() }?.sum()
                }
            )
        }
    )
}

// Epley estimate in grams, with the set it comes from. Limited to 12 reps, beyond which the formula overstates;
// a single is the lift itself. Only meaningful where the entered weight is the whole load, i.e. Metric.MAX_WEIGHT:
// added weight on a bodyweight exercise leaves out the body.
fun estimateOneRepMax(sets: List<SetRecord>): Pair<Long, SetRecord>? =
    sets.filter { !it.warmup && it.weightGrams != null && (it.reps ?: 0) in 1..12 }
        .map {
            (if (it.reps == 1) it.weightGrams!! else it.weightGrams!! * (30 + it.reps!!) / 30) to
                it
        }
        .maxByOrNull { it.first }
