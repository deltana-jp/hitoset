package jp.aebash.workout

import java.time.LocalDate

enum class SetField { WEIGHT, REPS, SECONDS, MINUTES, CARDIO_SECONDS, OTHER }

class InvalidFieldException(val field: SetField, override val text: UiText) :
    IllegalArgumentException(text.toString()),
    Localized

data class SetForm(
    val date: LocalDate,
    val weight: String = "",
    val reps: String = "",
    val seconds: String = "",
    val minutes: String = "",
    val cardioSeconds: String = "",
    val side: Side? = null,
    val warmup: Boolean = false,
    val weightUnit: WeightUnit = WeightUnit.KG
)

private fun <T> SetField.check(block: () -> T): T = try {
    block()
} catch (e: RuntimeException) {
    throw InvalidFieldException(this, e.inputText())
}

// Reads the form into a set of ex, or throws InvalidFieldException naming the first field at fault.
fun SetForm.toRecord(
    id: String,
    ex: Exercise,
    createdAt: Long = System.currentTimeMillis()
): SetRecord {
    val (milli, unit) = SetField.WEIGHT.check {
        when (ex.kind) {
            Kind.WEIGHT -> Rules.milliFromWeight(weight, weightUnit) to weightUnit

            // An empty or zero added weight is bodyweight alone.
            Kind.BODYWEIGHT -> weight.takeIf {
                it.isNotBlank() && it.trim().toBigDecimalOrNull()?.signum() != 0
            }?.let { Rules.milliFromWeight(it, weightUnit) to weightUnit } ?: (null to null)

            Kind.TIME, Kind.CARDIO -> null to null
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
                val m = minutes.toLongOrNull()
                need(m != null && m in 0..1440, R.string.err_minutes)
                m
            }
            val sec = SetField.CARDIO_SECONDS.check {
                val s = cardioSeconds.toLongOrNull()
                need(s != null && s in 0..59, R.string.err_seconds_part)
                s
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
        milli,
        unit,
        count,
        duration,
        side,
        warmup && ex.kind.allowsWarmup,
        createdAt
    )
    return SetField.OTHER.check { Rules.validate(record) { ex } }
}
