package jp.aebash.workout

import androidx.annotation.StringRes
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

// How a set of the exercise is recorded; it decides which fields a set holds.
enum class Kind(@StringRes val label: Int) {
    WEIGHT(R.string.kind_weight),
    BODYWEIGHT(R.string.kind_bodyweight),
    TIME(R.string.kind_time),
    CARDIO(R.string.kind_cardio);

    // Measured in seconds rather than reps.
    val timed get() = this == TIME || this == CARDIO
    val allowsUnilateral get() = this != CARDIO

    // A warm-up walk is still walking: cardio counts every minute, so it has no warm-up sets.
    val allowsWarmup get() = this != CARDIO
}

// Every exercise is a row, the built-in ones included: they are put in when the database is created.
// name is the Japanese name of a built-in exercise, which also has en; one the user added has a single name,
// used in every language. Both names of a built-in are searchable whatever the display language.
@Serializable
@Entity(tableName = "exercises")
data class Exercise(
    @PrimaryKey val id: String,
    val name: String,
    val kind: Kind,
    val en: String? = null,
    val unilateral: Boolean = false
) {
    fun nameIn(lang: Lang) = if (lang == Lang.EN) en ?: name else name
    val names get() = listOfNotNull(name, en)
    fun matches(query: String) = names.any { it.contains(query.trim(), ignoreCase = true) }
    val custom get() = id.startsWith("custom-")
}

enum class Side(@StringRes val label: Int) { LEFT(R.string.side_left), RIGHT(R.string.side_right) }

fun Iterable<Exercise>.nameTaken(name: String, exceptId: String) = any {
    it.id != exceptId && name in it.names
}

// The database keeps every set to an exercise.
@Entity(
    tableName = "sets",
    foreignKeys = [
        ForeignKey(
            entity = Exercise::class,
            parentColumns = ["id"],
            childColumns = ["exerciseId"]
        )
    ],
    indices = [Index("exerciseId")]
)
@Serializable
data class SetRecord(
    @PrimaryKey val id: String,
    @Serializable(with = DateSerializer::class) val date: LocalDate,
    val exerciseId: String,
    // Exact thousandths of kg. The exercise's kind says what it means: the load for a weight exercise (required),
    // the added load for a bodyweight one (null means bodyweight alone), and nothing for time or cardio.
    val weightGrams: Long?,
    val reps: Int?,
    val seconds: Int?,
    val side: Side?,
    val warmup: Boolean
)

// A date in a backup file: ISO text, read strictly.
object DateSerializer : KSerializer<LocalDate> {
    override val descriptor = PrimitiveSerialDescriptor("LocalDate", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate) =
        encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder) = Rules.date(decoder.decodeString())
}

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
