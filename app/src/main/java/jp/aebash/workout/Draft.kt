package jp.aebash.workout

import java.io.Serializable
import java.time.LocalDate

// What the record dock holds for one exercise and side, as typed.
data class Draft(
    val weight: String = "",
    val reps: String = "",
    val seconds: String = "",
    val minutes: String = "",
    val cardioSeconds: String = ""
) : Serializable {
    fun form(date: LocalDate, side: Side?, warmup: Boolean = false) =
        SetForm(date, weight, reps, seconds, minutes, cardioSeconds, side, warmup)
    companion object {
        // Where nothing has been recorded yet: values that make a valid set of the kind, to be changed before the first one.
        fun default(kind: Kind) = when (kind) {
            Kind.WEIGHT -> Draft(weight = "10", reps = "10")
            Kind.BODYWEIGHT -> Draft(reps = "10")
            Kind.TIME -> Draft(seconds = "30")
            Kind.CARDIO -> Draft(minutes = "10", cardioSeconds = "0")
        }

        // The values a new set of ex on side starts from: its newest set, then the other side's, then the default.
        fun start(rows: List<SetRecord>, ex: Exercise, side: Side?): Draft {
            val last = lastSet(rows, ex.id, side)
                ?: side?.let { s -> lastSet(rows, ex.id, Side.entries.first { it != s }) }
            return last?.let(::of) ?: default(ex.kind)
        }
        fun of(s: SetRecord) = Draft(
            weight = s.weightGrams?.let(::kgText).orEmpty(),
            reps = s.reps?.toString().orEmpty(),
            seconds = s.seconds?.toString().orEmpty(),
            minutes = s.seconds?.let { (it / 60).toString() }.orEmpty(),
            cardioSeconds = s.seconds?.let { (it % 60).toString() }.orEmpty()
        )
    }
}
