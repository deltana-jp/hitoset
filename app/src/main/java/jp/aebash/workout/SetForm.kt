package jp.aebash.workout

// The editor field an error belongs to. OTHER is shown below the fields: the date and the set as a whole.
enum class SetField { WEIGHT, REPS, SECONDS, MINUTES, CARDIO_SECONDS, OTHER }

class InvalidFieldException(val field: SetField, override val text: UiText) : IllegalArgumentException(text.toString()), Localized

// The set editor's fields as typed. The exercise's kind decides which of them are read: seconds for a hold,
// minutes and cardioSeconds for cardio, weight and reps otherwise.
data class SetForm(
    val date: String, val weight: String = "", val reps: String = "", val seconds: String = "",
    val minutes: String = "", val cardioSeconds: String = "", val perSide: Boolean = false, val warmup: Boolean = false,
)

private fun <T> SetField.check(block: () -> T): T = try { block() } catch (e: RuntimeException) {
    throw InvalidFieldException(this, e.inputText())
}

// Reads the form into a set of ex, or throws InvalidFieldException naming the first field at fault.
fun SetForm.toRecord(id: String, ex: Exercise, position: Long, find: (String) -> Exercise? = Exercises::find): SetRecord {
    val validDate = SetField.OTHER.check { Rules.date(date) }
    val grams = SetField.WEIGHT.check {
        when (ex.kind) {
            Kind.WEIGHT -> Rules.grams(weight)
            // An empty or zero added weight is bodyweight alone.
            Kind.BODYWEIGHT -> weight.takeIf { it.isNotBlank() && it.trim().toBigDecimalOrNull()?.signum() != 0 }?.let(Rules::grams)
            Kind.TIME, Kind.CARDIO -> null
        }
    }
    val count = if (ex.kind.timed) null else SetField.REPS.check { Rules.positiveInt(reps, 10000, R.string.reps_label) }
    val duration = when (ex.kind) {
        Kind.TIME -> SetField.SECONDS.check { Rules.positiveInt(seconds, 86400, R.string.seconds_name) }
        Kind.CARDIO -> {
            val min = SetField.MINUTES.check { minutes.toLongOrNull().also { need(it != null && it in 0..1440, R.string.err_minutes) }!! }
            val sec = SetField.CARDIO_SECONDS.check { cardioSeconds.toLongOrNull().also { need(it != null && it in 0..59, R.string.err_seconds_part) }!! }
            SetField.MINUTES.check { (min * 60 + sec).also { need(it in 1..86400, R.string.err_time) }.toInt() }
        }
        Kind.WEIGHT, Kind.BODYWEIGHT -> null
    }
    val record = SetRecord(id, validDate, ex.id, position, grams, count, duration, perSide && !ex.kind.timed, warmup && ex.kind != Kind.CARDIO)
    return SetField.OTHER.check { Rules.validate(record, find) }
}
