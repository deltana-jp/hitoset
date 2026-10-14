package jp.aebash.workout

import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream

object Backup {
    const val MAX_BYTES = 5 * 1024 * 1024
    const val MAX_RECORDS = 20000
    fun encode(records: List<SetRecord>): String {
        require(records.size <= MAX_RECORDS) { "記録数がバックアップ上限を超えています" }
        val rows = JSONArray()
        records.forEach { s ->
            Rules.validate(s)
            rows.put(JSONObject().put("id", s.id).put("date", s.date).put("exerciseId", s.exerciseId)
                .put("position", s.position).put("weightMode", s.weightMode)
                .put("weightGrams", s.weightGrams ?: JSONObject.NULL).put("reps", s.reps ?: JSONObject.NULL)
                .put("seconds", s.seconds ?: JSONObject.NULL).put("perSide", s.perSide).put("warmup", s.warmup))
        }
        val result = JSONObject().put("format", "hitoset").put("version", 1).put("sets", rows).toString(2)
        require(result.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "バックアップが5MBを超えています" }
        return result
    }
    fun read(input: InputStream): String {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(out.size() + count <= MAX_BYTES) { "ファイルが5MBを超えています" }
            out.write(buffer, 0, count)
        }
        val bytes = out.toByteArray()
        require(bytes.size <= MAX_BYTES) { "ファイルが5MBを超えています" }
        return bytes.toString(Charsets.UTF_8)
    }
    fun decode(text: String): List<SetRecord> {
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "ファイルが5MBを超えています" }
        validateJson(text)
        val root = JSONObject(text)
        require(root.get("format") == "hitoset" && integer(root, "version") == 1L) { "ひとセット形式 v1 のファイルを選んでください" }
        val rows = root.getJSONArray("sets")
        require(rows.length() <= MAX_RECORDS) { "記録が多すぎます" }
        val result = (0 until rows.length()).map { i ->
            val o = rows.getJSONObject(i)
            fun optional(key: String): Long? {
                require(o.has(key)) { "項目 $key がありません" }
                return if (o.isNull(key)) null else integer(o, key)
            }
            fun optionalInt(key: String): Int? = optional(key)?.let {
                require(it in Int.MIN_VALUE..Int.MAX_VALUE) { "数値が範囲外です" }; it.toInt()
            }
            fun string(key: String) = (o.get(key) as? String) ?: error("文字列 $key が不正です")
            fun bool(key: String) = (o.get(key) as? Boolean) ?: error("真偽値 $key が不正です")
            Rules.validate(SetRecord(string("id"), string("date"), string("exerciseId"), integer(o, "position"),
                string("weightMode"), optional("weightGrams"), optionalInt("reps"), optionalInt("seconds"), bool("perSide"), bool("warmup")))
        }
        require(result.map { it.id }.distinct().size == result.size) { "IDが重複しています" }
        require(result.map { it.date to it.position }.distinct().size == result.size) { "セット順が重複しています" }
        return result
    }
    // Android JSONObject accepts trailing content and duplicate keys; reject both before decoding.
    private fun validateJson(text: String) {
        android.util.JsonReader(java.io.StringReader(text)).use { reader ->
            reader.isLenient = false
            fun value(depth: Int) {
                require(depth <= 16) { "JSONの入れ子が深すぎます" }
                when (reader.peek()) {
                    android.util.JsonToken.BEGIN_OBJECT -> {
                        reader.beginObject()
                        val keys = mutableSetOf<String>()
                        while (reader.hasNext()) {
                            require(keys.add(reader.nextName())) { "JSONの項目名が重複しています" }
                            value(depth + 1)
                        }
                        reader.endObject()
                    }
                    android.util.JsonToken.BEGIN_ARRAY -> {
                        reader.beginArray()
                        while (reader.hasNext()) value(depth + 1)
                        reader.endArray()
                    }
                    android.util.JsonToken.STRING, android.util.JsonToken.NUMBER -> reader.nextString()
                    android.util.JsonToken.BOOLEAN -> reader.nextBoolean()
                    android.util.JsonToken.NULL -> reader.nextNull()
                    else -> error("JSONが不正です")
                }
            }
            value(0)
            require(reader.peek() == android.util.JsonToken.END_DOCUMENT) { "JSONの末尾が不正です" }
        }
    }
    private fun integer(o: JSONObject, key: String): Long {
        val value = o.get(key)
        require(value is Int || value is Long) { "整数 $key が不正です" }
        return (value as Number).toLong()
    }
}
