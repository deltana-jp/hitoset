package jp.aebash.workout

import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream

class BackupData(val sets: List<SetRecord>, val exercises: List<Exercise>)
data class ExcludedSet(val record: SetRecord, val reason: UiText)
data class ExportPlan(val json: String, val exportedCount: Int, val excluded: List<ExcludedSet>)

object Backup {
    const val MAX_BYTES = 5 * 1024 * 1024
    const val MAX_RECORDS = 20000
    // The file carries its own exercises, so it is checked against those and never against this device's list.
    private fun dictionary(exercises: List<Exercise>): (String) -> Exercise? = (Exercises.builtIn + exercises).associateBy { it.id }::get
    fun encode(records: List<SetRecord>, exercises: List<Exercise>): String {
        need(records.size <= MAX_RECORDS, R.string.err_backup_too_many)
        need(exercises.size <= Exercises.MAX_CUSTOM, R.string.err_too_many_exercises, Exercises.MAX_CUSTOM)
        val find = dictionary(exercises)
        val rows = JSONArray()
        records.forEach { s ->
            Rules.validate(s, find)
            rows.put(JSONObject().put("id", s.id).put("date", s.date).put("exerciseId", s.exerciseId)
                .put("position", s.position).put("weightMode", s.weightMode)
                .put("weightGrams", s.weightGrams ?: JSONObject.NULL).put("reps", s.reps ?: JSONObject.NULL)
                .put("seconds", s.seconds ?: JSONObject.NULL).put("perSide", s.perSide).put("warmup", s.warmup))
        }
        // Without added exercises the file stays v1, which every earlier release can still restore.
        val root = JSONObject().put("format", "hitoset").put("version", if (exercises.isEmpty()) 1 else 2)
        if (exercises.isNotEmpty()) root.put("exercises", JSONArray().also { list ->
            exercises.forEach { e -> list.put(JSONObject().put("id", Rules.exercise(e).id).put("name", e.ja).put("kind", e.kind).put("group", e.group.name)) }
        })
        val result = root.put("sets", rows).toString(2)
        need(result.toByteArray(Charsets.UTF_8).size <= MAX_BYTES, R.string.err_backup_too_large)
        return result
    }
    // Recovery is explicit: callers must show every excluded record before writing this plan.
    // encode/decode remain strict, so the resulting file can be restored by the normal importer.
    fun exportPlan(records: List<SetRecord>, exercises: List<Exercise>): ExportPlan {
        val find = dictionary(exercises)
        val valid = mutableListOf<SetRecord>()
        val excluded = mutableListOf<ExcludedSet>()
        val ids = HashSet<String>()
        val positions = HashSet<Pair<String, Long>>()
        records.forEach { record ->
            try {
                Rules.validate(record, find)
                need(record.id !in ids, R.string.err_duplicate_id)
                need((record.date to record.position) !in positions, R.string.err_duplicate_position)
                ids.add(record.id)
                positions.add(record.date to record.position)
                valid.add(record)
            } catch (e: RuntimeException) {
                excluded.add(ExcludedSet(record, (e as? Localized)?.text ?: text(R.string.export_invalid_set)))
            }
        }
        return ExportPlan(encode(valid, exercises), valid.size, excluded.toList())
    }
    fun read(input: InputStream): String {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            need(out.size() + count <= MAX_BYTES, R.string.err_file_too_large)
            out.write(buffer, 0, count)
        }
        val bytes = out.toByteArray()
        need(bytes.size <= MAX_BYTES, R.string.err_file_too_large)
        return bytes.toString(Charsets.UTF_8)
    }
    fun decode(text: String): BackupData {
        need(text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES, R.string.err_file_too_large)
        validateJson(text)
        val root = JSONObject(text)
        need(root.get("format") == "hitoset" && integer(root, "version") in 1L..2L, R.string.err_backup_format)
        val exercises = if (integer(root, "version") == 1L) emptyList() else root.getJSONArray("exercises").let { list ->
            need(list.length() <= Exercises.MAX_CUSTOM, R.string.err_too_many_exercises, Exercises.MAX_CUSTOM)
            (0 until list.length()).map { i ->
                val o = list.getJSONObject(i)
                fun string(key: String) = (o.get(key) as? String) ?: fail(R.string.err_bad_string, key)
                val group = string("group").let { name -> ExerciseGroup.entries.firstOrNull { it.name == name } } ?: fail(R.string.err_exercise_group)
                Rules.exercise(Exercise(string("id"), string("name"), string("name"), string("kind"), group))
            }
        }
        need(exercises.map { it.id }.distinct().size == exercises.size, R.string.err_duplicate_exercise_id)
        val find = dictionary(exercises)
        val rows = root.getJSONArray("sets")
        need(rows.length() <= MAX_RECORDS, R.string.err_too_many_records)
        val result = (0 until rows.length()).map { i ->
            val o = rows.getJSONObject(i)
            fun optional(key: String): Long? {
                need(o.has(key), R.string.err_missing_field, key)
                return if (o.isNull(key)) null else integer(o, key)
            }
            fun optionalInt(key: String): Int? = optional(key)?.let {
                need(it in Int.MIN_VALUE..Int.MAX_VALUE, R.string.err_number_range); it.toInt()
            }
            fun string(key: String) = (o.get(key) as? String) ?: fail(R.string.err_bad_string, key)
            fun bool(key: String) = (o.get(key) as? Boolean) ?: fail(R.string.err_bad_bool, key)
            Rules.validate(SetRecord(string("id"), string("date"), string("exerciseId"), integer(o, "position"),
                string("weightMode"), optional("weightGrams"), optionalInt("reps"), optionalInt("seconds"), bool("perSide"), bool("warmup")), find)
        }
        need(result.map { it.id }.distinct().size == result.size, R.string.err_duplicate_id)
        need(result.map { it.date to it.position }.distinct().size == result.size, R.string.err_duplicate_position)
        return BackupData(result, exercises)
    }
    // Android JSONObject accepts trailing content and duplicate keys; reject both before decoding.
    private fun validateJson(text: String) {
        android.util.JsonReader(java.io.StringReader(text)).use { reader ->
            reader.isLenient = false
            fun value(depth: Int) {
                need(depth <= 16, R.string.err_json_depth)
                when (reader.peek()) {
                    android.util.JsonToken.BEGIN_OBJECT -> {
                        reader.beginObject()
                        val keys = mutableSetOf<String>()
                        while (reader.hasNext()) {
                            need(keys.add(reader.nextName()), R.string.err_json_duplicate_key)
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
                    else -> fail(R.string.err_json_invalid)
                }
            }
            value(0)
            need(reader.peek() == android.util.JsonToken.END_DOCUMENT, R.string.err_json_trailing)
        }
    }
    private fun integer(o: JSONObject, key: String): Long {
        val value = o.get(key)
        need(value is Int || value is Long, R.string.err_bad_integer, key)
        return (value as Number).toLong()
    }
}
