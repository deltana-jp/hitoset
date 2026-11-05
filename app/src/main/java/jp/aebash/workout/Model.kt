package jp.aebash.workout

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

data class Exercise(val id: String, val name: String, val kind: String, val group: String)
object Exercises {
    val all = listOf(
        Exercise("bench-press", "ベンチプレス", "weight", "胸・肩"),
        Exercise("incline-dumbbell-press", "インクラインダンベルプレス", "weight", "胸・肩"),
        Exercise("chest-press", "チェストプレス", "weight", "胸・肩"),
        Exercise("push-up", "腕立て伏せ", "bodyweight", "胸・肩"),
        Exercise("side-raise", "サイドレイズ", "weight", "胸・肩"),
        Exercise("shoulder-press", "ショルダープレス", "weight", "胸・肩"),
        Exercise("lat-pulldown", "ラットプルダウン", "weight", "背中"),
        Exercise("vertical-row", "バーティカルロウ", "weight", "背中"),
        Exercise("one-arm-dumbbell-row", "ワンハンドダンベルロウ", "weight", "背中"),
        Exercise("dumbbell-curl", "ダンベルカール", "weight", "腕"),
        Exercise("incline-dumbbell-curl", "インクラインダンベルカール", "weight", "腕"),
        Exercise("barbell-curl", "バーベルカール", "weight", "腕"),
        Exercise("barbell-squat", "バーベルスクワット", "weight", "脚"),
        Exercise("bodyweight-squat", "パラレルスクワット", "bodyweight", "脚"),
        Exercise("deadlift", "デッドリフト", "weight", "脚"),
        Exercise("leg-press", "レッグプレス", "weight", "脚"),
        Exercise("leg-extension", "レッグエクステンション", "weight", "脚"),
        Exercise("seated-leg-curl", "シーテッドレッグカール", "weight", "脚"),
        Exercise("calf-raise", "カーフレイズ", "weight", "脚"),
        Exercise("plank", "プランク", "time", "体幹"),
        Exercise("crunch", "腹筋", "bodyweight", "体幹"),
        Exercise("treadmill", "トレッドミル", "cardio", "有酸素"),
        Exercise("pool-walking", "プールウォーキング", "cardio", "有酸素"),
        Exercise("bike", "バイク", "cardio", "有酸素"),
        Exercise("walking", "散歩", "cardio", "有酸素"),
        Exercise("breaststroke", "平泳ぎ", "cardio", "有酸素")
    )
    fun get(id: String) = all.firstOrNull { it.id == id } ?: error("対応していない種目です")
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
        require(Regex("\\d{4}-\\d{2}-\\d{2}").matches(value)) { "日付を選んでください" }
        val parsed = LocalDate.parse(value)
        require(parsed.year in 1900..2100) { "日付は1900〜2100年にしてください" }
        return parsed.toString()
    }
    fun grams(value: String): Long {
        require(Regex("[0-9]+(?:\\.[0-9]{1,3})?").matches(value.trim())) { "重量は小数3桁までの数値で入力してください" }
        val result = BigDecimal(value.trim()).movePointRight(3).longValueExact()
        require(result in 1..2_000_000) { "重量は0より大きく2000kg以下にしてください" }
        return result
    }
    fun positiveInt(value: String, max: Int, label: String): Int {
        val number = value.trim().toIntOrNull()
        require(number != null && number in 1..max) { "$label は1〜$max の整数で入力してください" }
        return number
    }
    fun validate(s: SetRecord): SetRecord {
        require(UUID.fromString(s.id).toString() == s.id) { "記録IDが不正です" }
        date(s.date)
        val ex = Exercises.get(s.exerciseId)
        require(s.position in 0..1_000_000_000) { "セット順が不正です" }
        require(s.weightMode in listOf("kg", "bodyweight", "unknown")) { "重量区分が不正です" }
        if (s.weightMode == "kg") require(s.weightGrams != null && s.weightGrams in 1..2_000_000) { "重量が不正です" }
        else require(s.weightGrams == null) { "重量区分と数値が一致しません" }
        if (ex.kind in listOf("time", "cardio")) {
            require(s.seconds != null && s.seconds in 1..86400 && s.reps == null) { "時間が不正です" }
            require(!s.perSide && s.weightMode == "unknown") { "時間種目の項目が不正です" }
        } else require(s.reps != null && s.reps in 1..10000 && s.seconds == null) { "回数が不正です" }
        return s
    }
}
fun kgText(grams: Long) = BigDecimal(grams).movePointLeft(3).stripTrailingZeros().toPlainString()
fun SetRecord.summary(): String = if (seconds != null) {
    if (seconds >= 60) "${seconds / 60}分 ${seconds % 60}秒" else "${seconds}秒"
} else {
    val weight = when (weightMode) { "kg" -> "${kgText(weightGrams!!)} kg"; "bodyweight" -> "自重"; else -> "重量未入力" }
    "$weight × $reps 回${if (perSide) " / 片側" else ""}"
}
