package jp.aebash.workout

import androidx.annotation.StringRes
import java.time.LocalDate

enum class Metric(@StringRes val label: Int) {
    MAX_WEIGHT(R.string.metric_max_weight),
    MAX_REPS(R.string.metric_max_reps),
    LONGEST_DURATION(R.string.metric_longest_duration),
    TOTAL_DURATION(R.string.metric_total_duration)
}

fun Metric.text(value: Long, unit: WeightUnit = WeightUnit.KG): UiText = when (this) {
    Metric.MAX_WEIGHT -> weightLabel(value, unit)
    Metric.MAX_REPS -> text(R.string.reps_count, value.toInt())
    Metric.LONGEST_DURATION, Metric.TOTAL_DURATION -> durationText(value)
}

data class DayStat(
    val date: LocalDate,
    val sets: List<SetRecord>,
    val value: Long?,
    val text: UiText? = null
)

data class DayPoint(val date: LocalDate, val value: Long, val text: UiText)

class Progress(
    val metric: Metric,
    val days: List<DayStat>,
    val displayUnit: WeightUnit = WeightUnit.KG
) {
    val points = days.mapNotNull { d ->
        d.value?.let { v -> DayPoint(d.date, v, d.text ?: metric.text(v, displayUnit)) }
    }

    // The first day the best value was reached.
    val best = points.maxByOrNull { it.value }
}

data class OneRepMax(val milli: Long, val unit: WeightUnit, val set: SetRecord)

// days are oldest first.
fun progress(
    rows: List<SetRecord>,
    ex: Exercise,
    side: Side? = null,
    defaultUnit: WeightUnit = WeightUnit.KG
): Progress {
    val sets = rows.filter { it.exerciseId == ex.id && it.side == side }
    // The exercise's kind decides, not single sets: one weighted set must not hide every bodyweight day.
    val metric = when (ex.kind) {
        Kind.TIME -> Metric.LONGEST_DURATION
        Kind.CARDIO -> Metric.TOTAL_DURATION
        Kind.WEIGHT -> Metric.MAX_WEIGHT
        Kind.BODYWEIGHT -> Metric.MAX_REPS
    }
    val byDay = sets.groupBy { it.date }.toSortedMap()
    val displayUnit = byDay.values.flatten().lastOrNull { !it.warmup && it.weightUnit != null }
        ?.weightUnit
        ?: byDay.values.flatten().lastOrNull { it.weightUnit != null }?.weightUnit
        ?: defaultUnit
    return Progress(
        metric,
        byDay.map { (date, list) ->
            val work = list.filterNot { it.warmup }
            if (metric == Metric.MAX_WEIGHT) {
                val bestSet = work.filter { it.exactWeight != null }
                    .maxByOrNull { it.exactWeight!! }
                val label = bestSet?.let { s ->
                    if (s.weightUnit == displayUnit) {
                        weightLabel(s.weightMilli!!, displayUnit)
                    } else {
                        approxWeightLabel(
                            s.weightUnit!!.convert(s.weightMilli!!, displayUnit),
                            displayUnit
                        )
                    }
                }
                DayStat(date, list, bestSet?.exactWeight, label)
            } else {
                val value = when (metric) {
                    Metric.MAX_REPS -> work.mapNotNull { it.reps?.toLong() }.maxOrNull()

                    Metric.LONGEST_DURATION -> work.mapNotNull { it.seconds?.toLong() }.maxOrNull()

                    Metric.TOTAL_DURATION -> work.mapNotNull {
                        it.seconds?.toLong()
                    }.takeIf { it.isNotEmpty() }?.sum()

                    Metric.MAX_WEIGHT -> null
                }
                DayStat(date, list, value, value?.let { metric.text(it, displayUnit) })
            }
        },
        displayUnit
    )
}

// Epley estimate in displayUnit milli-units, with the source set. Limited to 12 reps, beyond which
// the formula overstates; a single is the lift itself. Only meaningful where the entered weight is
// the whole load, i.e. Metric.MAX_WEIGHT: added weight on a bodyweight exercise leaves out the body.
fun estimateOneRepMax(sets: List<SetRecord>, displayUnit: WeightUnit = WeightUnit.KG): OneRepMax? {
    val winner = sets.filter {
        !it.warmup && it.weightMilli != null && it.weightUnit != null && (it.reps ?: 0) in 1..12
    }.maxByOrNull { s ->
        val exact = s.exactWeight!!
        val reps = s.reps!!
        if (reps == 1) exact else exact * (30 + reps) / 30
    } ?: return null
    val base = winner.weightUnit!!.convert(winner.weightMilli!!, displayUnit)
    val reps = winner.reps!!
    val estimated = if (reps == 1) base else base * (30 + reps) / 30
    return OneRepMax(estimated, displayUnit, winner)
}
