package jp.aebash.workout

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.annotation.StringRes
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.math.BigDecimal
import java.time.LocalDate

enum class ExerciseGroup(val ja: String, val en: String) {
    CHEST_SHOULDERS("胸・肩", "Chest & shoulders"), BACK("背中", "Back"), ARMS("腕", "Arms"),
    LEGS("脚", "Legs"), CORE("体幹", "Core"), CARDIO("有酸素", "Cardio"), OTHER("その他", "Other");
    fun label(lang: Lang) = if (lang == Lang.JA) ja else en
}
// How a set of the exercise is recorded; it decides which fields a set holds.
enum class Kind(@StringRes val label: Int) {
    WEIGHT(R.string.kind_weight), BODYWEIGHT(R.string.kind_bodyweight), TIME(R.string.kind_time), CARDIO(R.string.kind_cardio);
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
data class Exercise(@PrimaryKey val id: String, val name: String, val kind: Kind, val group: ExerciseGroup, val en: String? = null, val unilateral: Boolean = false) {
    fun nameIn(lang: Lang) = if (lang == Lang.EN) en ?: name else name
    val names get() = listOfNotNull(name, en)
    fun matches(query: String) = (names + group.ja + group.en).any { it.contains(query.trim(), ignoreCase = true) }
    val custom get() = id.startsWith("custom-")
}
// Every name shown by any of the exercises, in either language.
enum class Side(@StringRes val label: Int) { LEFT(R.string.side_left), RIGHT(R.string.side_right) }

fun Iterable<Exercise>.names() = flatMapTo(HashSet()) { it.names }
fun Iterable<Exercise>.nameTaken(name: String, exceptId: String) = any { it.id != exceptId && name in it.names }
object Exercises {
    val builtIn = listOf(
        Exercise("bench-press", "ベンチプレス", Kind.WEIGHT, ExerciseGroup.CHEST_SHOULDERS, "Bench press"),
        Exercise("incline-dumbbell-press", "インクラインダンベルプレス", Kind.WEIGHT, ExerciseGroup.CHEST_SHOULDERS, "Incline dumbbell press"),
        Exercise("chest-press", "チェストプレス", Kind.WEIGHT, ExerciseGroup.CHEST_SHOULDERS, "Chest press"),
        Exercise("push-up", "腕立て伏せ", Kind.BODYWEIGHT, ExerciseGroup.CHEST_SHOULDERS, "Push-up"),
        Exercise("side-raise", "サイドレイズ", Kind.WEIGHT, ExerciseGroup.CHEST_SHOULDERS, "Lateral raise"),
        Exercise("one-arm-side-raise", "ワンハンドサイドレイズ", Kind.WEIGHT, ExerciseGroup.CHEST_SHOULDERS, "One-arm lateral raise", unilateral = true),
        Exercise("shoulder-press", "ショルダープレス", Kind.WEIGHT, ExerciseGroup.CHEST_SHOULDERS, "Shoulder press"),
        Exercise("lat-pulldown", "ラットプルダウン", Kind.WEIGHT, ExerciseGroup.BACK, "Lat pulldown"),
        Exercise("vertical-row", "バーティカルロウ", Kind.WEIGHT, ExerciseGroup.BACK, "Vertical row"),
        Exercise("one-arm-dumbbell-row", "ワンハンドダンベルロウ", Kind.WEIGHT, ExerciseGroup.BACK, "One-arm dumbbell row", unilateral = true),
        Exercise("dumbbell-curl", "ダンベルカール", Kind.WEIGHT, ExerciseGroup.ARMS, "Dumbbell curl"),
        Exercise("one-arm-dumbbell-curl", "ワンハンドダンベルカール", Kind.WEIGHT, ExerciseGroup.ARMS, "One-arm dumbbell curl", unilateral = true),
        Exercise("incline-dumbbell-curl", "インクラインダンベルカール", Kind.WEIGHT, ExerciseGroup.ARMS, "Incline dumbbell curl"),
        Exercise("barbell-curl", "バーベルカール", Kind.WEIGHT, ExerciseGroup.ARMS, "Barbell curl"),
        Exercise("barbell-squat", "バーベルスクワット", Kind.WEIGHT, ExerciseGroup.LEGS, "Barbell squat"),
        Exercise("bodyweight-squat", "パラレルスクワット", Kind.BODYWEIGHT, ExerciseGroup.LEGS, "Parallel squat"),
        Exercise("bulgarian-split-squat", "ブルガリアンスクワット", Kind.BODYWEIGHT, ExerciseGroup.LEGS, "Bulgarian split squat", unilateral = true),
        Exercise("deadlift", "デッドリフト", Kind.WEIGHT, ExerciseGroup.LEGS, "Deadlift"),
        Exercise("leg-press", "レッグプレス", Kind.WEIGHT, ExerciseGroup.LEGS, "Leg press"),
        Exercise("leg-extension", "レッグエクステンション", Kind.WEIGHT, ExerciseGroup.LEGS, "Leg extension"),
        Exercise("seated-leg-curl", "シーテッドレッグカール", Kind.WEIGHT, ExerciseGroup.LEGS, "Seated leg curl"),
        Exercise("calf-raise", "カーフレイズ", Kind.WEIGHT, ExerciseGroup.LEGS, "Calf raise"),
        Exercise("single-leg-calf-raise", "片脚カーフレイズ", Kind.WEIGHT, ExerciseGroup.LEGS, "Single-leg calf raise", unilateral = true),
        Exercise("plank", "プランク", Kind.TIME, ExerciseGroup.CORE, "Plank"),
        Exercise("side-plank", "サイドプランク", Kind.TIME, ExerciseGroup.CORE, "Side plank", unilateral = true),
        Exercise("crunch", "腹筋", Kind.BODYWEIGHT, ExerciseGroup.CORE, "Crunch"),
        Exercise("treadmill", "トレッドミル", Kind.CARDIO, ExerciseGroup.CARDIO, "Treadmill"),
        Exercise("pool-walking", "プールウォーキング", Kind.CARDIO, ExerciseGroup.CARDIO, "Pool walking"),
        Exercise("bike", "バイク", Kind.CARDIO, ExerciseGroup.CARDIO, "Bike"),
        Exercise("walking", "散歩", Kind.CARDIO, ExerciseGroup.CARDIO, "Walking"),
        Exercise("breaststroke", "平泳ぎ", Kind.CARDIO, ExerciseGroup.CARDIO, "Breaststroke")
    )
}

// rows here and below are in the database's order: newest day first, each day in the order its sets were added.

// The newest set of that exercise and side, whatever its date.
fun lastSet(rows: List<SetRecord>, exerciseId: String, side: Side?): SetRecord? {
    val sets = rows.filter { it.exerciseId == exerciseId && it.side == side }
    return sets.lastOrNull { it.date == sets.first().date }
}

// Exercises already recorded, most recently used first.
fun recentExercises(rows: List<SetRecord>, catalog: Map<String, Exercise>, limit: Int = 6): List<Exercise> =
    rows.asReversed().sortedByDescending { it.date }
        .map { it.exerciseId }
        .distinct()
        .map(catalog::getValue)
        .take(limit)

// The database keeps every set to an exercise.
@Entity(tableName = "sets",
    foreignKeys = [ForeignKey(entity = Exercise::class, parentColumns = ["id"], childColumns = ["exerciseId"])],
    indices = [Index("exerciseId")])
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
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder) = Rules.date(decoder.decodeString())
}

object Rules {
    // The years a set may be dated in; the date picker offers the same span.
    val years = 1900..2100
    fun date(value: String): LocalDate = runCatching { LocalDate.parse(value) }.getOrNull() ?: fail(R.string.err_date_required)
    // Kilograms as typed, to exact grams.
    fun gramsFromKg(value: String): Long {
        need(value.isNotBlank(), R.string.err_weight_required)
        need(Regex("[0-9]+(?:\\.[0-9]{1,3})?").matches(value.trim()), R.string.err_weight_format)
        val result = BigDecimal(value.trim()).movePointRight(3).longValueExact()
        need(result in 1..2_000_000, R.string.err_weight_range)
        return result
    }
    fun positiveInt(value: String, max: Int, @StringRes label: Int): Int {
        val number = value.trim().toIntOrNull()
        need(number != null && number in 1..max, R.string.err_int_range, text(label), max)
        return number
    }
    // Only an added exercise is ever checked: the built-in ones come with the app.
    fun customExercise(e: Exercise): Exercise {
        need(e.custom, R.string.err_exercise_id)
        need(e.en == null && e.name == e.name.trim() && e.name.length in 1..40 && e.name.none { it.isISOControl() }, R.string.err_exercise_name)
        need(!e.unilateral || e.kind.allowsUnilateral, R.string.err_time_fields)
        return e
    }
    // find looks up the exercise to check against: stored data uses the database's or the file's, a form its own.
    fun validate(s: SetRecord, find: (String) -> Exercise?): SetRecord {
        need(s.date.year in years, R.string.err_date_range)
        val ex = find(s.exerciseId) ?: fail(R.string.err_unknown_exercise)
        if (s.weightGrams != null) need(s.weightGrams in 1..2_000_000, R.string.err_weight)
        when (ex.kind) {
            Kind.WEIGHT -> need(s.weightGrams != null, R.string.err_weight_required)
            Kind.BODYWEIGHT -> {}
            Kind.TIME, Kind.CARDIO -> need(s.weightGrams == null, R.string.err_weight_mismatch)
        }
        if (ex.kind.timed) need(s.seconds != null && s.seconds in 1..86400 && s.reps == null, R.string.err_time)
        else need(s.reps != null && s.reps in 1..10000 && s.seconds == null, R.string.err_reps)
        need((s.side != null) == ex.unilateral, R.string.err_side)
        need(!s.warmup || ex.kind.allowsWarmup, R.string.err_time_fields)
        return s
    }
}
fun kgText(grams: Long) = BigDecimal(grams).movePointLeft(3).stripTrailingZeros().toPlainString()
fun durationText(seconds: Long): UiText =
    if (seconds >= 60) text(R.string.duration_min_sec, seconds / 60, seconds % 60) else text(R.string.duration_sec, seconds)
// kind is that of the set's exercise; it tells a load from an added load, which the set alone cannot.
fun SetRecord.summary(kind: Kind): UiText = if (seconds != null) durationText(seconds.toLong()) else {
    val bodyweight = kind == Kind.BODYWEIGHT
    val weight = when {
        weightGrams == null -> text(R.string.weight_bodyweight)
        bodyweight -> text(R.string.weight_added, kgText(weightGrams))
        else -> text(R.string.weight_kg, kgText(weightGrams))
    }
    text(R.string.set_summary, weight, reps ?: 0)
}
