package jp.co.deltana.hitoset.model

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

    // On a plain bodyweight set with no added weight, changing only the unit toggle leaves the saved set identical.
    fun differsFrom(other: Draft, kind: Kind): Boolean =
        if (kind == Kind.BODYWEIGHT && weight.isBlank() && other.weight.isBlank()) {
            copy(weightUnit = other.weightUnit) != other
        } else {
            this != other
        }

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
            val latestWeighted = lastWeightedSet(rows, ex.id, date)
            val inheritedUnit = latestWeighted?.weightUnit ?: defaultUnit
            val sameSide = lastSet(rows, ex.id, side, date)
            val otherSide = side?.let { lastSet(rows, ex.id, it.other, date) }
            // When the other side was logged more recently in a new unit, follow that latest
            // weighted set instead of reverting to the outdated unit on this side.
            val sourceSet = when {
                sameSide == null -> otherSide

                sameSide.weightUnit != null && sameSide.weightUnit != inheritedUnit ->
                    otherSide?.takeIf { it.weightUnit == inheritedUnit }
                        ?: latestWeighted
                        ?: sameSide

                else -> sameSide
            }
            return sourceSet?.let { of(it, inheritedUnit) } ?: default(ex.kind, inheritedUnit)
        }

        fun of(set: SetRecord, fallbackUnit: WeightUnit = WeightUnit.KG) = Draft(
            weight = set.weightMilli?.let(::weightText).orEmpty(),
            weightUnit = set.weightUnit ?: fallbackUnit,
            reps = set.reps?.toString().orEmpty(),
            seconds = set.seconds?.toString().orEmpty(),
            minutes = set.seconds?.let { (it / 60).toString() }.orEmpty(),
            cardioSeconds = set.seconds?.let { (it % 60).toString() }.orEmpty()
        )
    }
}
