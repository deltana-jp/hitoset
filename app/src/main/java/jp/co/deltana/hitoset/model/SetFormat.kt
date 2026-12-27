package jp.co.deltana.hitoset.model

import java.math.BigDecimal
import java.math.RoundingMode
import jp.co.deltana.hitoset.R

fun weightText(milli: Long) =
    BigDecimal(milli).movePointLeft(3).stripTrailingZeros().toPlainString()

fun approxWeightText(milli: Long) = BigDecimal(milli)
    .movePointLeft(3)
    .setScale(1, RoundingMode.HALF_UP)
    .stripTrailingZeros()
    .toPlainString()

fun weightLabel(milli: Long, unit: WeightUnit): UiText =
    text(R.string.weight_value, weightText(milli), text(unit.label))

fun approxWeightLabel(milli: Long, unit: WeightUnit): UiText =
    text(R.string.weight_approx, approxWeightText(milli), text(unit.label))

fun durationText(seconds: Long): UiText = if (seconds >= 60) {
    text(R.string.duration_min_sec, seconds / 60, seconds % 60)
} else {
    text(R.string.duration_sec, seconds)
}

fun SetRecord.loadLabel(kind: Kind): UiText = when {
    weightMilli == null -> text(R.string.weight_bodyweight)

    kind == Kind.BODYWEIGHT -> text(
        R.string.weight_added,
        weightText(weightMilli),
        text(weightUnit!!.label)
    )

    else -> weightLabel(weightMilli, weightUnit!!)
}

// kind is that of the set's exercise; it tells a load from an added load, which the set alone cannot.
fun SetRecord.summary(kind: Kind): UiText = if (seconds != null) {
    durationText(seconds.toLong())
} else {
    val count = reps ?: 0
    plural(R.plurals.set_summary, count, loadLabel(kind), count)
}

// Compact notation for the previous session header: consecutive rep sets at the same load share one group.
fun referenceSetGroups(sets: List<SetRecord>, kind: Kind): List<UiText> {
    val groups = mutableListOf<UiText>()
    var i = 0
    while (i < sets.size) {
        val first = sets[i]
        val sec = first.seconds
        if (sec != null) {
            groups.add(durationText(sec.toLong()))
            i++
        } else {
            val reps = mutableListOf(first.reps ?: 0)
            var j = i + 1
            while (
                j < sets.size &&
                sets[j].seconds == null &&
                sets[j].weightMilli == first.weightMilli &&
                sets[j].weightUnit == first.weightUnit
            ) {
                reps.add(sets[j].reps ?: 0)
                j++
            }
            groups.add(
                text(
                    R.string.reference_set_group,
                    first.loadLabel(kind),
                    reps.joinToString(", ")
                )
            )
            i = j
        }
    }
    return groups
}

// Left before right, each side in recorded order; a run ends where the side, load or warm-up changes.
fun setRuns(sets: List<SetRecord>): List<List<SetRecord>> {
    val runs = mutableListOf<MutableList<SetRecord>>()
    for (set in sets.sortedBy { it.side }) {
        val previous = runs.lastOrNull()?.last()
        if (
            previous != null &&
            previous.side == set.side &&
            previous.weightMilli == set.weightMilli &&
            previous.weightUnit == set.weightUnit &&
            previous.warmup == set.warmup
        ) {
            runs.last().add(set)
        } else {
            runs.add(mutableListOf(set))
        }
    }
    return runs
}
