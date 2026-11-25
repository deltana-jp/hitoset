package jp.co.deltana.hitoset.model

import androidx.annotation.StringRes
import java.time.LocalDate
import jp.co.deltana.hitoset.R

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

private const val MAX_ONE_REP_MAX_REPS = 12
private const val EPLEY_DIVISOR = 30

private fun epley(weight: Long, reps: Int): Long =
    if (reps == 1) weight else weight * (EPLEY_DIVISOR + reps) / EPLEY_DIVISOR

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
    val chronologicalSets = byDay.values.flatten()
    val displayUnit = chronologicalSets.lastOrNull { !it.warmup && it.weightUnit != null }
        ?.weightUnit
        ?: chronologicalSets.lastOrNull { it.weightUnit != null }?.weightUnit
        ?: defaultUnit
    val days = byDay.map { (date, daySets) ->
        dayStatFor(date, daySets, metric, displayUnit)
    }
    return Progress(metric, days, displayUnit)
}

private fun dayStatFor(
    date: LocalDate,
    daySets: List<SetRecord>,
    metric: Metric,
    displayUnit: WeightUnit
): DayStat {
    val workSets = daySets.filterNot { it.warmup }
    return when (metric) {
        Metric.MAX_WEIGHT -> {
            val bestSet = workSets.filter { it.exactWeight != null }
                .maxByOrNull { it.exactWeight!! }
            val label = bestSet?.let { set ->
                if (set.weightUnit == displayUnit) {
                    weightLabel(set.weightMilli!!, displayUnit)
                } else {
                    approxWeightLabel(
                        set.weightUnit!!.convert(set.weightMilli!!, displayUnit),
                        displayUnit
                    )
                }
            }
            DayStat(date, daySets, bestSet?.exactWeight, label)
        }

        Metric.MAX_REPS -> {
            val value = workSets.mapNotNull { it.reps?.toLong() }.maxOrNull()
            DayStat(date, daySets, value, value?.let { metric.text(it, displayUnit) })
        }

        Metric.LONGEST_DURATION -> {
            val value = workSets.mapNotNull { it.seconds?.toLong() }.maxOrNull()
            DayStat(date, daySets, value, value?.let { metric.text(it, displayUnit) })
        }

        Metric.TOTAL_DURATION -> {
            val value = workSets.mapNotNull { it.seconds?.toLong() }
                .takeIf { it.isNotEmpty() }
                ?.sum()
            DayStat(date, daySets, value, value?.let { metric.text(it, displayUnit) })
        }
    }
}

// Epley estimate in displayUnit milli-units, with the source set. Limited to 12 reps, beyond which
// the formula overstates; a single is the lift itself. Only meaningful where the entered weight is
// the whole load, i.e. Metric.MAX_WEIGHT: added weight on a bodyweight exercise leaves out the body.
fun estimateOneRepMax(sets: List<SetRecord>, displayUnit: WeightUnit = WeightUnit.KG): OneRepMax? {
    val winner = sets.filter {
        !it.warmup &&
            it.weightMilli != null &&
            it.weightUnit != null &&
            (it.reps ?: 0) in 1..MAX_ONE_REP_MAX_REPS
    }.maxByOrNull { set ->
        epley(set.exactWeight!!, set.reps!!)
    } ?: return null
    val base = winner.weightUnit!!.convert(winner.weightMilli!!, displayUnit)
    return OneRepMax(epley(base, winner.reps!!), displayUnit, winner)
}
