package jp.co.deltana.hitoset.model

import java.io.Serializable
import java.time.LocalDate
import jp.co.deltana.hitoset.R

enum class SetField { WEIGHT, REPS, SECONDS, MINUTES, CARDIO_SECONDS, OTHER }

data class FieldError(val field: SetField, val message: String) : Serializable {
    fun messageFor(target: SetField): String? = message.takeIf { field == target }
}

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

// Reads the form into a set of exercise, or throws InvalidFieldException naming the first field at fault.
fun SetForm.toRecord(
    id: String,
    ex: Exercise,
    createdAt: Long = System.currentTimeMillis()
): SetRecord {
    val (weightMilli, parsedUnit) = parseWeight(ex.kind)
    val parsedReps = parseReps(ex.kind)
    val parsedSeconds = parseDurationSeconds(ex.kind)
    val record = SetRecord(
        id = id,
        date = date,
        exerciseId = ex.id,
        weightMilli = weightMilli,
        weightUnit = parsedUnit,
        reps = parsedReps,
        seconds = parsedSeconds,
        side = side,
        warmup = warmup && ex.kind.allowsWarmup,
        createdAt = createdAt
    )
    return SetField.OTHER.check { Rules.validate(record) { ex } }
}

private fun SetForm.parseWeight(kind: Kind): Pair<Long?, WeightUnit?> = SetField.WEIGHT.check {
    when (kind) {
        Kind.WEIGHT -> Rules.milliFromWeight(weight, weightUnit) to weightUnit

        // An empty or zero added weight is bodyweight alone.
        Kind.BODYWEIGHT -> if (Rules.hasNonZeroWeight(weight)) {
            Rules.milliFromWeight(weight, weightUnit) to weightUnit
        } else {
            null to null
        }

        Kind.TIME, Kind.CARDIO -> null to null
    }
}

private fun SetForm.parseReps(kind: Kind): Int? = if (kind.timed) {
    null
} else {
    SetField.REPS.check { Rules.positiveInt(reps, Rules.MAX_REPS, R.string.reps_label) }
}

private fun SetForm.parseDurationSeconds(kind: Kind): Int? = when (kind) {
    Kind.TIME -> SetField.SECONDS.check {
        Rules.positiveInt(seconds, Rules.MAX_SECONDS, R.string.seconds_name)
    }

    Kind.CARDIO -> {
        val parsedMinutes = SetField.MINUTES.check {
            val value = minutes.toLongOrNull()
            need(value != null && value in 0..Rules.MAX_MINUTES, R.string.err_minutes)
            value
        }
        val parsedSeconds = SetField.CARDIO_SECONDS.check {
            val value = cardioSeconds.toLongOrNull()
            need(value != null && value in 0..Rules.MAX_CARDIO_SECONDS, R.string.err_seconds_part)
            value
        }
        SetField.MINUTES.check {
            val totalSeconds = parsedMinutes * 60 + parsedSeconds
            need(totalSeconds in 1..Rules.MAX_SECONDS, R.string.err_time)
            totalSeconds.toInt()
        }
    }

    Kind.WEIGHT, Kind.BODYWEIGHT -> null
}
