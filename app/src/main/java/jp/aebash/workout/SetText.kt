package jp.aebash.workout

import java.math.BigDecimal

fun kgText(grams: Long) = BigDecimal(grams).movePointLeft(3).stripTrailingZeros().toPlainString()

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
        weightGrams == null -> text(R.string.weight_bodyweight)
        bodyweight -> text(R.string.weight_added, kgText(weightGrams))
        else -> text(R.string.weight_kg, kgText(weightGrams))
    }
    text(R.string.set_summary, weight, reps ?: 0)
}
