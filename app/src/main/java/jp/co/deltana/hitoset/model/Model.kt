package jp.co.deltana.hitoset.model

import android.icu.util.LocaleData
import android.icu.util.ULocale
import android.os.Build
import androidx.annotation.StringRes
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer
import java.time.LocalDate
import java.util.Locale
import jp.co.deltana.hitoset.R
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

    val timed get() = this == TIME || this == CARDIO
    val allowsUnilateral get() = this != CARDIO

    // A warm-up walk is still walking: cardio counts every minute, so it has no warm-up sets.
    val allowsWarmup get() = this != CARDIO
}

const val CUSTOM_ID_PREFIX = "custom-"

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
    fun matches(query: String): Boolean {
        val normalized = query.normalizedForSearch()
        return normalized.isEmpty() || names.any { it.normalizedForSearch().contains(normalized) }
    }
    val custom get() = id.startsWith(CUSTOM_ID_PREFIX)
}

private fun String.normalizedForSearch(): String =
    Normalizer.normalize(trim(), Normalizer.Form.NFKC).lowercase(Locale.ROOT).map { char ->
        if (char in '\u3041'..'\u3096') (char.code + 0x60).toChar() else char
    }.joinToString("")

fun Iterable<Exercise>.nameTaken(name: String, exceptId: String) = any {
    it.id != exceptId && name in it.names
}

enum class Side(@StringRes val label: Int) {
    LEFT(R.string.side_left),
    RIGHT(R.string.side_right);

    val other: Side get() = if (this == LEFT) RIGHT else LEFT
}

// Exact integer scale in 10^-8 grams per milli-unit (1 kg = 1000 g, 1 lb = 453.59237 g).
// Keeping exact integer keys avoids rounding drift when comparing mixed kg/lb sets or 1RM.
enum class WeightUnit(@StringRes val label: Int, val maxUnits: Int, val exactScale: Long) {
    KG(R.string.unit_kg, 2000, 100_000_000L),
    LB(R.string.unit_lb, 5000, 45_359_237L);

    val maxMilli: Long get() = maxUnits * 1_000L
    val step: BigDecimal get() = if (this == KG) BigDecimal("2.5") else BigDecimal("5")
    val defaultText: String get() = if (this == KG) "10" else "20"
    val other: WeightUnit get() = if (this == KG) LB else KG

    fun exactKey(milli: Long): Long = milli * exactScale

    fun convert(milli: Long, to: WeightUnit): Long = if (this == to) {
        milli
    } else {
        BigDecimal(milli)
            .multiply(BigDecimal(exactScale))
            .divide(BigDecimal(to.exactScale), 0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    companion object {
        private val IMPERIAL_COUNTRIES = setOf("US", "LR", "MM")

        fun systemDefault(locale: Locale?): WeightUnit {
            if (locale == null || locale.country.isEmpty()) return KG
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val measurementSystem = LocaleData.getMeasurementSystem(ULocale.forLocale(locale))
                if (measurementSystem == LocaleData.MeasurementSystem.US) LB else KG
            } else {
                if (locale.country in IMPERIAL_COUNTRIES) LB else KG
            }
        }
    }
}

@Entity(
    tableName = "sets",
    foreignKeys = [
        ForeignKey(
            entity = Exercise::class,
            parentColumns = ["id"],
            childColumns = ["exerciseId"]
        )
    ],
    indices = [
        Index("exerciseId"),
        Index(value = ["date", "createdAt"], orders = [Index.Order.DESC, Index.Order.ASC])
    ]
)
@Serializable
data class SetRecord(
    @PrimaryKey val id: String,
    @Serializable(with = DateSerializer::class) val date: LocalDate,
    val exerciseId: String,
    // Exact thousandths of weightUnit. The exercise's kind says what it means: the load for a weight
    // exercise (required), the added load for a bodyweight one (null means bodyweight alone), and
    // nothing for time or cardio.
    val weightMilli: Long?,
    val weightUnit: WeightUnit?,
    val reps: Int?,
    val seconds: Int?,
    val side: Side?,
    val warmup: Boolean,
    val createdAt: Long
) {
    val exactWeight: Long? get() = weightMilli?.let { milli -> weightUnit?.exactKey(milli) }
}

object DateSerializer : KSerializer<LocalDate> {
    override val descriptor = PrimitiveSerialDescriptor("LocalDate", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate) =
        encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder) = Rules.date(decoder.decodeString())
}
