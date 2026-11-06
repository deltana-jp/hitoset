package jp.aebash.workout

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.annotation.StringRes
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

enum class ExerciseGroup(val ja: String, val en: String) {
    CHEST_SHOULDERS("胸・肩", "Chest & shoulders"), BACK("背中", "Back"), ARMS("腕", "Arms"),
    LEGS("脚", "Legs"), CORE("体幹", "Core"), CARDIO("有酸素", "Cardio");
    fun label(lang: Lang) = if (lang == Lang.JA) ja else en
}
// Names are dictionary data in every supported language (not UI resources), so that Health Connect
// titles can be compared across languages without a Context.
data class Exercise(val id: String, val ja: String, val en: String, val kind: String, val group: ExerciseGroup) {
    fun name(lang: Lang) = if (lang == Lang.JA) ja else en
    fun matches(query: String) = listOf(ja, en, group.ja, group.en).any { it.contains(query.trim(), ignoreCase = true) }
}
@Composable @ReadOnlyComposable fun Exercise.label() = name(currentLang())
@Composable @ReadOnlyComposable fun ExerciseGroup.text() = label(currentLang())
object Exercises {
    val all = listOf(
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
    fun get(id: String) = all.firstOrNull { it.id == id } ?: fail(R.string.err_unknown_exercise)
    fun find(id: String) = all.firstOrNull { it.id == id }
}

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
    // kg: exact thousandths of kg; bodyweight and unknown have no weight value.
    val weightMode: String,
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
    fun validate(s: SetRecord): SetRecord {
        need(UUID.fromString(s.id).toString() == s.id, R.string.err_record_id)
        date(s.date)
        val ex = Exercises.get(s.exerciseId)
        need(s.position in 0..1_000_000_000, R.string.err_position)
        need(s.weightMode in listOf("kg", "bodyweight", "unknown"), R.string.err_weight_mode)
        if (s.weightMode == "kg") need(s.weightGrams != null && s.weightGrams in 1..2_000_000, R.string.err_weight)
        else need(s.weightGrams == null, R.string.err_weight_mismatch)
        if (ex.kind in listOf("time", "cardio")) {
            need(s.seconds != null && s.seconds in 1..86400 && s.reps == null, R.string.err_time)
            need(!s.perSide && s.weightMode == "unknown", R.string.err_time_fields)
        } else need(s.reps != null && s.reps in 1..10000 && s.seconds == null, R.string.err_reps)
        return s
    }
}
fun kgText(grams: Long) = BigDecimal(grams).movePointLeft(3).stripTrailingZeros().toPlainString()
fun SetRecord.summary(): UiText = if (seconds != null) {
    if (seconds >= 60) text(R.string.duration_min_sec, seconds / 60, seconds % 60) else text(R.string.duration_sec, seconds)
} else {
    val weight = when (weightMode) {
        "kg" -> text(R.string.weight_kg, kgText(weightGrams!!)); "bodyweight" -> text(R.string.weight_bodyweight); else -> text(R.string.weight_unknown)
    }
    text(if (perSide) R.string.set_summary_per_side else R.string.set_summary, weight, reps ?: 0)
}
