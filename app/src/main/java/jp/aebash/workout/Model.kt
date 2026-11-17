package jp.aebash.workout

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
// 種目名は表示言語にかかわらず検索できるよう、両言語を辞書に保持する。
data class Exercise(val id: String, val ja: String, val en: String, val kind: String, val group: ExerciseGroup) {
    fun name(lang: Lang) = if (lang == Lang.JA) ja else en
    fun matches(query: String) = listOf(ja, en, group.ja, group.en).any { it.contains(query.trim(), ignoreCase = true) }
    // One the user added. It has a single name, used in every language.
    val custom get() = id.startsWith("custom-")
}
// The stored form of an added exercise; the built-in dictionary stays in code.
@Entity(tableName = "exercises")
data class CustomExercise(@PrimaryKey val id: String, val name: String, val kind: String, val group: String) {
    fun toExercise() = Exercise(id, name, name, kind, ExerciseGroup.entries.firstOrNull { it.name == group } ?: ExerciseGroup.OTHER)
}
fun Exercise.toCustom() = CustomExercise(id, ja, kind, group.name)
@Composable @ReadOnlyComposable fun Exercise.label() = name(currentLang())
@Composable @ReadOnlyComposable fun ExerciseGroup.text() = label(currentLang())
object Exercises {
    const val MAX_CUSTOM = 500
    val kinds = listOf("weight" to R.string.kind_weight, "bodyweight" to R.string.kind_bodyweight, "time" to R.string.kind_time, "cardio" to R.string.kind_cardio)
    val builtIn = listOf(
        Exercise("bench-press", "ベンチプレス", "Bench press", "weight", ExerciseGroup.CHEST_SHOULDERS),
        Exercise("incline-dumbbell-press", "インクラインダンベルプレス", "Incline dumbbell press", "weight", ExerciseGroup.CHEST_SHOULDERS),
        Exercise("chest-press", "チェストプレス", "Chest press", "weight", ExerciseGroup.CHEST_SHOULDERS),
        Exercise("push-up", "腕立て伏せ", "Push-up", "bodyweight", ExerciseGroup.CHEST_SHOULDERS),
        Exercise("side-raise", "サイドレイズ", "Lateral raise", "weight", ExerciseGroup.CHEST_SHOULDERS),
        Exercise("shoulder-press", "ショルダープレス", "Shoulder press", "weight", ExerciseGroup.CHEST_SHOULDERS),
        Exercise("lat-pulldown", "ラットプルダウン", "Lat pulldown", "weight", ExerciseGroup.BACK),
        Exercise("vertical-row", "バーティカルロウ", "Vertical row", "weight", ExerciseGroup.BACK),
        Exercise("one-arm-dumbbell-row", "ワンハンドダンベルロウ", "One-arm dumbbell row", "weight", ExerciseGroup.BACK),
        Exercise("dumbbell-curl", "ダンベルカール", "Dumbbell curl", "weight", ExerciseGroup.ARMS),
        Exercise("incline-dumbbell-curl", "インクラインダンベルカール", "Incline dumbbell curl", "weight", ExerciseGroup.ARMS),
        Exercise("barbell-curl", "バーベルカール", "Barbell curl", "weight", ExerciseGroup.ARMS),
        Exercise("barbell-squat", "バーベルスクワット", "Barbell squat", "weight", ExerciseGroup.LEGS),
        Exercise("bodyweight-squat", "パラレルスクワット", "Parallel squat", "bodyweight", ExerciseGroup.LEGS),
        Exercise("deadlift", "デッドリフト", "Deadlift", "weight", ExerciseGroup.LEGS),
        Exercise("leg-press", "レッグプレス", "Leg press", "weight", ExerciseGroup.LEGS),
        Exercise("leg-extension", "レッグエクステンション", "Leg extension", "weight", ExerciseGroup.LEGS),
        Exercise("seated-leg-curl", "シーテッドレッグカール", "Seated leg curl", "weight", ExerciseGroup.LEGS),
        Exercise("calf-raise", "カーフレイズ", "Calf raise", "weight", ExerciseGroup.LEGS),
        Exercise("plank", "プランク", "Plank", "time", ExerciseGroup.CORE),
        Exercise("crunch", "腹筋", "Crunch", "bodyweight", ExerciseGroup.CORE),
        Exercise("treadmill", "トレッドミル", "Treadmill", "cardio", ExerciseGroup.CARDIO),
        Exercise("pool-walking", "プールウォーキング", "Pool walking", "cardio", ExerciseGroup.CARDIO),
        Exercise("bike", "バイク", "Bike", "cardio", ExerciseGroup.CARDIO),
        Exercise("walking", "散歩", "Walking", "cardio", ExerciseGroup.CARDIO),
        Exercise("breaststroke", "平泳ぎ", "Breaststroke", "cardio", ExerciseGroup.CARDIO)
    )
    private class Dictionary(val custom: List<Exercise>) {
        val all = builtIn + custom
        val byId = all.associateBy { it.id }
    }
    // Mirror of the exercises table for display and input forms; the database and backup code check against
    // their own consistent view. Snapshot state so names recompose after a rename. Built once per change, so a
    // lookup per list row costs a map read.
    private var dictionary by mutableStateOf(Dictionary(emptyList()))
    var custom: List<Exercise>
        get() = dictionary.custom
        set(value) { dictionary = Dictionary(value) }
    val all get() = dictionary.all
    // Display never fails on a set whose exercise is missing; saving and sending still reject it through Rules.validate.
    fun get(id: String) = find(id) ?: Exercise(id, "不明な種目", "Unknown exercise", "weight", ExerciseGroup.OTHER)
    fun find(id: String) = dictionary.byId[id]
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
        need(e.ja == e.en && e.ja == e.ja.trim() && e.ja.length in 1..40 && e.ja.none { it.isISOControl() }, R.string.err_exercise_name)
        need(Exercises.kinds.any { it.first == e.kind }, R.string.err_exercise_kind)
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
            "weight" -> need(s.weightGrams != null, R.string.err_weight_required)
            "bodyweight" -> {}
            else -> need(s.weightGrams == null, R.string.err_weight_mismatch)
        }
        if (ex.kind in listOf("time", "cardio")) {
            need(s.seconds != null && s.seconds in 1..86400 && s.reps == null, R.string.err_time)
            need(!s.perSide, R.string.err_time_fields)
            // A warm-up walk is still walking: cardio counts every minute, so it has no warm-up sets.
            if (ex.kind == "cardio") need(!s.warmup, R.string.err_time_fields)
        } else need(s.reps != null && s.reps in 1..10000 && s.seconds == null, R.string.err_reps)
        return s
    }
}
fun kgText(grams: Long) = BigDecimal(grams).movePointLeft(3).stripTrailingZeros().toPlainString()
fun durationText(seconds: Long): UiText =
    if (seconds >= 60) text(R.string.duration_min_sec, seconds / 60, seconds % 60) else text(R.string.duration_sec, seconds)
// The kind tells a load from an added load, so the summary reads it from the exercise rather than the set.
fun SetRecord.summary(): UiText = if (seconds != null) durationText(seconds.toLong()) else {
    val bodyweight = Exercises.get(exerciseId).kind == "bodyweight"
    val weight = when {
        weightGrams == null -> text(R.string.weight_bodyweight)
        bodyweight -> text(R.string.weight_added, kgText(weightGrams))
        else -> text(R.string.weight_kg, kgText(weightGrams))
    }
    text(if (perSide) R.string.set_summary_per_side else R.string.set_summary, weight, reps ?: 0)
}
