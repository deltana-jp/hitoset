package jp.aebash.workout

import java.io.Serializable
import java.time.LocalDate

// The editor field an error belongs to. OTHER is shown below the fields: the date and the set as a whole.
enum class SetField { WEIGHT, REPS, SECONDS, MINUTES, CARDIO_SECONDS, OTHER }

class InvalidFieldException(val field: SetField, override val text: UiText) :
    IllegalArgumentException(text.toString()),
    Localized

// The set editor's fields as typed. The exercise's kind decides which of them are read: seconds for a hold,
// minutes and cardioSeconds for cardio, weight and reps otherwise.
data class SetForm(
    val date: LocalDate,
    val weight: String = "",
    val reps: String = "",
    val seconds: String = "",
    val minutes: String = "",
    val cardioSeconds: String = "",
    val side: Side? = null,
    val warmup: Boolean = false
)

private fun <T> SetField.check(block: () -> T): T = try {
    block()
} catch (e: RuntimeException) {
    throw InvalidFieldException(this, e.inputText())
}

// Reads the form into a set of ex, or throws InvalidFieldException naming the first field at fault.
fun SetForm.toRecord(id: String, ex: Exercise): SetRecord {
    val grams = SetField.WEIGHT.check {
        when (ex.kind) {
            Kind.WEIGHT -> Rules.gramsFromKg(weight)

            // An empty or zero added weight is bodyweight alone.
            Kind.BODYWEIGHT -> weight.takeIf {
                it.isNotBlank() && it.trim().toBigDecimalOrNull()?.signum() != 0
            }?.let(Rules::gramsFromKg)

            Kind.TIME, Kind.CARDIO -> null
        }
    }
    val count = if (ex.kind.timed) {
        null
    } else {
        SetField.REPS.check { Rules.positiveInt(reps, 10000, R.string.reps_label) }
    }
    val duration = when (ex.kind) {
        Kind.TIME -> SetField.SECONDS.check {
            Rules.positiveInt(seconds, 86400, R.string.seconds_name)
        }

        Kind.CARDIO -> {
            val min = SetField.MINUTES.check {
                minutes.toLongOrNull().also {
                    need(it != null && it in 0..1440, R.string.err_minutes)
                }!!
            }
            val sec = SetField.CARDIO_SECONDS.check {
                cardioSeconds.toLongOrNull().also {
                    need(it != null && it in 0..59, R.string.err_seconds_part)
                }!!
            }
            SetField.MINUTES.check {
                (min * 60 + sec).also { need(it in 1..86400, R.string.err_time) }.toInt()
            }
        }

        Kind.WEIGHT, Kind.BODYWEIGHT -> null
    }
    val record = SetRecord(
        id,
        date,
        ex.id,
        grams,
        count,
        duration,
        side,
        warmup && ex.kind.allowsWarmup
    )
    return SetField.OTHER.check { Rules.validate(record) { ex } }
}

// What the record dock holds for one exercise and side, as typed.
data class Draft(
    val weight: String = "",
    val reps: String = "",
    val seconds: String = "",
    val minutes: String = "",
    val cardioSeconds: String = ""
) : Serializable {
    fun form(date: LocalDate, side: Side?) =
        SetForm(date, weight, reps, seconds, minutes, cardioSeconds, side)
    companion object {
        // Where nothing has been recorded yet: values that make a valid set of the kind, to be changed before the first one.
        fun default(kind: Kind) = when (kind) {
            Kind.WEIGHT -> Draft(weight = "10", reps = "10")
            Kind.BODYWEIGHT -> Draft(reps = "10")
            Kind.TIME -> Draft(seconds = "30")
            Kind.CARDIO -> Draft(minutes = "10", cardioSeconds = "0")
        }

        // The values a new set of ex on side starts from: its newest set, then the other side's, then the default.
        fun start(rows: List<SetRecord>, ex: Exercise, side: Side?) = (
            lastSet(rows, ex.id, side)
                ?: side?.let { s ->
                    lastSet(rows, ex.id, Side.entries.first { it != s })
                }
            )?.let(::of)
            ?: default(ex.kind)
        fun of(s: SetRecord?) = if (s == null) {
            Draft()
        } else {
            Draft(
                weight = s.weightGrams?.let(::kgText).orEmpty(),
                reps = s.reps?.toString().orEmpty(),
                seconds = s.seconds?.toString().orEmpty(),
                minutes = s.seconds?.let {
                    (it / 60).toString()
                }.orEmpty(),
                cardioSeconds = s.seconds?.let {
                    (it % 60).toString()
                }.orEmpty()
            )
        }
    }
}
