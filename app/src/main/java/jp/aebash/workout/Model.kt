package jp.aebash.workout

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.annotation.StringRes
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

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
}
// name is the Japanese name of a built-in exercise, which also has en; one the user added has a single name,
// used in every language. Both names of a built-in are searchable whatever the display language.
// unknown: the stand-in for a set whose exercise is missing; its name comes from resources.
data class Exercise(val id: String, val name: String, val kind: Kind, val group: ExerciseGroup, val en: String? = null, val unknown: Boolean = false) {
    fun nameIn(lang: Lang) = if (lang == Lang.EN) en ?: name else name
    val names get() = listOfNotNull(name, en)
    fun matches(query: String) = (names + group.ja + group.en).any { it.contains(query.trim(), ignoreCase = true) }
    val custom get() = id.startsWith("custom-")
}
// Every name shown by any of the exercises, in either language.
fun List<Exercise>.names() = flatMapTo(HashSet()) { it.names }
fun List<Exercise>.nameTaken(name: String, exceptId: String) = any { it.id != exceptId && name in it.names }
// The stored form of an added exercise; the built-in dictionary stays in code.
@Entity(tableName = "exercises")
data class CustomExercise(@PrimaryKey val id: String, val name: String, val kind: Kind, val group: ExerciseGroup) {
    fun toExercise() = Exercise(id, name, kind, group)
}
fun Exercise.toCustom() = CustomExercise(id, name, kind, group)
@Composable @ReadOnlyComposable fun Exercise.label() = if (unknown) stringResource(R.string.exercise_unknown) else nameIn(currentLang())
@Composable @ReadOnlyComposable fun ExerciseGroup.text() = label(currentLang())
object Exercises {
    const val MAX_CUSTOM = 500
    val builtIn = listOf(
        Exercise("bench-press", "ベンチプレス", Kind.WEIGHT, ExerciseGroup.CHEST_SHOULDERS, "Bench press"),
        Exercise("incline-dumbbell-press", "インクラインダンベルプレス", Kind.WEIGHT, ExerciseGroup.CHEST_SHOULDERS, "Incline dumbbell press"),
        Exercise("chest-press", "チェストプレス", Kind.WEIGHT, ExerciseGroup.CHEST_SHOULDERS, "Chest press"),
        Exercise("push-up", "腕立て伏せ", Kind.BODYWEIGHT, ExerciseGroup.CHEST_SHOULDERS, "Push-up"),
        Exercise("side-raise", "サイドレイズ", Kind.WEIGHT, ExerciseGroup.CHEST_SHOULDERS, "Lateral raise"),
        Exercise("shoulder-press", "ショルダープレス", Kind.WEIGHT, ExerciseGroup.CHEST_SHOULDERS, "Shoulder press"),
        Exercise("lat-pulldown", "ラットプルダウン", Kind.WEIGHT, ExerciseGroup.BACK, "Lat pulldown"),
        Exercise("vertical-row", "バーティカルロウ", Kind.WEIGHT, ExerciseGroup.BACK, "Vertical row"),
        Exercise("one-arm-dumbbell-row", "ワンハンドダンベルロウ", Kind.WEIGHT, ExerciseGroup.BACK, "One-arm dumbbell row"),
        Exercise("dumbbell-curl", "ダンベルカール", Kind.WEIGHT, ExerciseGroup.ARMS, "Dumbbell curl"),
        Exercise("incline-dumbbell-curl", "インクラインダンベルカール", Kind.WEIGHT, ExerciseGroup.ARMS, "Incline dumbbell curl"),
        Exercise("barbell-curl", "バーベルカール", Kind.WEIGHT, ExerciseGroup.ARMS, "Barbell curl"),
        Exercise("barbell-squat", "バーベルスクワット", Kind.WEIGHT, ExerciseGroup.LEGS, "Barbell squat"),
        Exercise("bodyweight-squat", "パラレルスクワット", Kind.BODYWEIGHT, ExerciseGroup.LEGS, "Parallel squat"),
        Exercise("deadlift", "デッドリフト", Kind.WEIGHT, ExerciseGroup.LEGS, "Deadlift"),
        Exercise("leg-press", "レッグプレス", Kind.WEIGHT, ExerciseGroup.LEGS, "Leg press"),
        Exercise("leg-extension", "レッグエクステンション", Kind.WEIGHT, ExerciseGroup.LEGS, "Leg extension"),
        Exercise("seated-leg-curl", "シーテッドレッグカール", Kind.WEIGHT, ExerciseGroup.LEGS, "Seated leg curl"),
        Exercise("calf-raise", "カーフレイズ", Kind.WEIGHT, ExerciseGroup.LEGS, "Calf raise"),
        Exercise("plank", "プランク", Kind.TIME, ExerciseGroup.CORE, "Plank"),
        Exercise("crunch", "腹筋", Kind.BODYWEIGHT, ExerciseGroup.CORE, "Crunch"),
        Exercise("treadmill", "トレッドミル", Kind.CARDIO, ExerciseGroup.CARDIO, "Treadmill"),
        Exercise("pool-walking", "プールウォーキング", Kind.CARDIO, ExerciseGroup.CARDIO, "Pool walking"),
        Exercise("bike", "バイク", Kind.CARDIO, ExerciseGroup.CARDIO, "Bike"),
        Exercise("walking", "散歩", Kind.CARDIO, ExerciseGroup.CARDIO, "Walking"),
        Exercise("breaststroke", "平泳ぎ", Kind.CARDIO, ExerciseGroup.CARDIO, "Breaststroke")
    )
    private class Dictionary(val custom: List<Exercise>) {
        val all = builtIn + custom
        val find = dictionary(custom)
    }
    // Looks up an id among the built-in exercises and the given added ones.
    fun dictionary(custom: List<Exercise>): (String) -> Exercise? = (builtIn + custom).associateBy { it.id }::get
    // Mirror of the exercises table for display and input forms; the database and backup code check against
    // their own consistent view. Snapshot state so names recompose after a rename. Built once per change, so a
    // lookup per list row costs a map read.
    private var dictionary by mutableStateOf(Dictionary(emptyList()))
    var custom: List<Exercise>
        get() = dictionary.custom
        set(value) { dictionary = Dictionary(value) }
    val all get() = dictionary.all
    // Display never fails on a set whose exercise is missing; saving and sending still reject it through Rules.validate.
    fun get(id: String) = find(id) ?: Exercise(id, "", Kind.WEIGHT, ExerciseGroup.OTHER, unknown = true)
    fun find(id: String) = dictionary.find(id)
}

// The set a new entry starts from: the last one of that exercise on or before the date.
fun lastSet(rows: List<SetRecord>, exerciseId: String, date: String): SetRecord? =
    rows.filter { it.exerciseId == exerciseId && it.date <= date }
        .maxWithOrNull(compareBy<SetRecord> { it.date }.thenBy { it.position })

// Exercises already recorded, most recently used first. Unknown ids are skipped.
fun recentExercises(rows: List<SetRecord>, limit: Int = 6): List<Exercise> =
    rows.sortedWith(compareByDescending<SetRecord> { it.date }.thenByDescending { it.position })
        .map { it.exerciseId }
        .distinct()
        .mapNotNull { Exercises.find(it) }
        .take(limit)

@Entity(tableName = "sets")
data class SetRecord(
    @PrimaryKey val id: String,
    val date: String,
    val exerciseId: String,
    val position: Long,
    // Exact thousandths of kg. The exercise's kind says what it means: the load for a weight exercise (required),
    // the added load for a bodyweight one (null means bodyweight alone), and nothing for time or cardio.
    val weightGrams: Long?,
    val reps: Int?,
    val seconds: Int?,
    val perSide: Boolean,
    val warmup: Boolean
)

object Rules {
    fun date(value: String): String {
        need(Regex("\\d{4}-\\d{2}-\\d{2}").matches(value), R.string.err_date_required)
        val parsed = LocalDate.parse(value)
        need(parsed.year in 1900..2100, R.string.err_date_range)
        return parsed.toString()
    }
    fun grams(value: String): Long {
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
    fun exercise(e: Exercise): Exercise {
        val uuid = e.id.removePrefix("custom-")
        need(e.custom && runCatching { UUID.fromString(uuid).toString() }.getOrNull() == uuid, R.string.err_exercise_id)
        need(e.en == null && e.name == e.name.trim() && e.name.length in 1..40 && e.name.none { it.isISOControl() }, R.string.err_exercise_name)
        return e
    }
    // find is the dictionary to check against: stored data uses the database's or the file's, forms use Exercises::find.
    fun validate(s: SetRecord, find: (String) -> Exercise?): SetRecord {
        need(UUID.fromString(s.id).toString() == s.id, R.string.err_record_id)
        date(s.date)
        val ex = find(s.exerciseId) ?: fail(R.string.err_unknown_exercise)
        need(s.position in 0..1_000_000_000, R.string.err_position)
        if (s.weightGrams != null) need(s.weightGrams in 1..2_000_000, R.string.err_weight)
        when (ex.kind) {
            Kind.WEIGHT -> need(s.weightGrams != null, R.string.err_weight_required)
            Kind.BODYWEIGHT -> {}
            Kind.TIME, Kind.CARDIO -> need(s.weightGrams == null, R.string.err_weight_mismatch)
        }
        if (ex.kind.timed) {
            need(s.seconds != null && s.seconds in 1..86400 && s.reps == null, R.string.err_time)
            need(!s.perSide, R.string.err_time_fields)
            // A warm-up walk is still walking: cardio counts every minute, so it has no warm-up sets.
            if (ex.kind == Kind.CARDIO) need(!s.warmup, R.string.err_time_fields)
        } else need(s.reps != null && s.reps in 1..10000 && s.seconds == null, R.string.err_reps)
        return s
    }
}
fun kgText(grams: Long) = BigDecimal(grams).movePointLeft(3).stripTrailingZeros().toPlainString()
fun durationText(seconds: Long): UiText =
    if (seconds >= 60) text(R.string.duration_min_sec, seconds / 60, seconds % 60) else text(R.string.duration_sec, seconds)
// The kind tells a load from an added load, so the summary reads it from the exercise rather than the set.
fun SetRecord.summary(): UiText = if (seconds != null) durationText(seconds.toLong()) else {
    val bodyweight = Exercises.get(exerciseId).kind == Kind.BODYWEIGHT
    val weight = when {
        weightGrams == null -> text(R.string.weight_bodyweight)
        bodyweight -> text(R.string.weight_added, kgText(weightGrams))
        else -> text(R.string.weight_kg, kgText(weightGrams))
    }
    text(if (perSide) R.string.set_summary_per_side else R.string.set_summary, weight, reps ?: 0)
}
