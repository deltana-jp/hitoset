package jp.aebash.workout

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.InputStream

// exercises are the added ones only: the built-in ones come with the app.
class BackupData(val sets: List<SetRecord>, val exercises: List<Exercise>)

@Serializable private class BackupFile(val format: String, val version: Int, val exercises: List<Exercise>, val sets: List<SetRecord>)

object Backup {
    // Only to refuse a wrong, huge file before reading it into memory; a backup is about 200 bytes a set.
    const val MAX_BYTES = 50 * 1024 * 1024
    const val VERSION = 1
    private const val FORMAT = "hitoset"

    // The database already holds only valid sets, so encoding checks nothing.
    // Keys it does not know are skipped, such as the position of a set in a file from an earlier build.
    private val json = Json { ignoreUnknownKeys = true }
    fun encode(records: List<SetRecord>, exercises: List<Exercise>): String =
        json.encodeToString(BackupFile(FORMAT, VERSION, exercises, records))
    fun read(input: InputStream): String {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            need(out.size() + count <= MAX_BYTES, R.string.err_file_too_large)
            out.write(buffer, 0, count)
        }
        return out.toByteArray().toString(Charsets.UTF_8)
    }
    // Missing fields, wrong types and trailing content are refused, and the file is checked as a whole against the built-in exercises and its own, so restoring it can replace everything.
    fun decode(text: String): BackupData {
        val file = try { json.decodeFromString<BackupFile>(text) } catch (_: SerializationException) { fail(R.string.err_backup_format) }
        need(file.format == FORMAT && file.version == VERSION, R.string.err_backup_format)
        file.exercises.forEach(Rules::exercise)
        need(file.exercises.map { it.id }.distinct().size == file.exercises.size, R.string.err_duplicate_exercise_id)
        val catalog = (Exercises.builtIn + file.exercises).associateBy { it.id }
        file.exercises.forEach { need(!catalog.values.nameTaken(it.name, it.id), R.string.err_exercise_name_taken) }
        file.sets.forEach { Rules.validate(it, catalog::get) }
        need(file.sets.map { it.id }.distinct().size == file.sets.size, R.string.err_duplicate_id)
        return BackupData(file.sets, file.exercises)
    }
}
