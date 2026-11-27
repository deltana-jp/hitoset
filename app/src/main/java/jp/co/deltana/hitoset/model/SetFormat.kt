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

// kind is that of the set's exercise; it tells a load from an added load, which the set alone cannot.
fun SetRecord.summary(kind: Kind): UiText = if (seconds != null) {
    durationText(seconds.toLong())
} else {
    val bodyweight = kind == Kind.BODYWEIGHT
    val weight = when {
        weightMilli == null -> text(R.string.weight_bodyweight)

        bodyweight -> text(
            R.string.weight_added,
            weightText(weightMilli),
            text(weightUnit!!.label)
        )

        else -> weightLabel(weightMilli, weightUnit!!)
    }
    val count = reps ?: 0
    plural(R.plurals.set_summary, count, weight, count)
}
