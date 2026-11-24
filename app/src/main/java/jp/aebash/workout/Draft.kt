package jp.aebash.workout

import java.io.Serializable
import java.time.LocalDate

data class Draft(
    val weight: String = "",
    val weightUnit: WeightUnit = WeightUnit.KG,
    val reps: String = "",
    val seconds: String = "",
    val minutes: String = "",
    val cardioSeconds: String = ""
) : Serializable {
    fun form(date: LocalDate, side: Side?, warmup: Boolean = false) =
        SetForm(date, weight, reps, seconds, minutes, cardioSeconds, side, warmup, weightUnit)

    companion object {
        // Where nothing has been recorded yet: values that make a valid set of the kind, to be changed before the first one.
        fun default(kind: Kind, unit: WeightUnit = WeightUnit.KG) = when (kind) {
            Kind.WEIGHT -> Draft(weight = unit.defaultText, weightUnit = unit, reps = "10")
            Kind.BODYWEIGHT -> Draft(weightUnit = unit, reps = "10")
            Kind.TIME -> Draft(weightUnit = unit, seconds = "30")
            Kind.CARDIO -> Draft(weightUnit = unit, minutes = "10", cardioSeconds = "0")
        }

        fun start(
            rows: List<SetRecord>,
            ex: Exercise,
            side: Side?,
            date: LocalDate,
            defaultUnit: WeightUnit = WeightUnit.KG
        ): Draft {
            val unit = lastWeightUnit(rows, ex.id, date) ?: defaultUnit
            val last = lastSet(rows, ex.id, side, date)
                ?: side?.let { s -> lastSet(rows, ex.id, Side.entries.first { it != s }, date) }
            return last?.let { of(it, unit) } ?: default(ex.kind, unit)
        }

        fun of(s: SetRecord, fallbackUnit: WeightUnit = WeightUnit.KG) = Draft(
            weight = s.weightMilli?.let(::weightText).orEmpty(),
            weightUnit = s.weightUnit ?: fallbackUnit,
            reps = s.reps?.toString().orEmpty(),
            seconds = s.seconds?.toString().orEmpty(),
            minutes = s.seconds?.let { (it / 60).toString() }.orEmpty(),
            cardioSeconds = s.seconds?.let { (it % 60).toString() }.orEmpty()
        )
    }
}
