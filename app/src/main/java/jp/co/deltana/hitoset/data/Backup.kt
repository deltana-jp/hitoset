package jp.co.deltana.hitoset.data

import android.content.ContentResolver
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.InputStream
import jp.co.deltana.hitoset.R
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.Exercises
import jp.co.deltana.hitoset.model.Rules
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.fail
import jp.co.deltana.hitoset.model.need
import jp.co.deltana.hitoset.model.text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

// What a restore replaces everything with, so it is checked as a whole when made: against the built-in exercises and
// its own added ones, which are all it carries since the built-in ones come with the app.
class BackupData(val sets: List<SetRecord>, val customExercises: List<Exercise>) {
    init {
        customExercises.forEach(Rules::customExercise)
        need(
            customExercises.map { it.id }.distinct().size == customExercises.size,
            R.string.err_duplicate_exercise_id
        )
        val catalog = (Exercises.builtIn + customExercises).associateBy { it.id }
        sets.forEach { Rules.validate(it, catalog::get) }
        need(sets.map { it.id }.distinct().size == sets.size, R.string.err_duplicate_id)
    }
}

@Serializable private class BackupFile(
    val format: String,
    val version: Int,
    val exercises: List<Exercise>,
    val sets: List<SetRecord>
)

object Backup {
    // Only to refuse a wrong, huge file before reading it into memory; a backup is about 200 bytes a set.
    const val MAX_BYTES = 50 * 1024 * 1024
    const val VERSION = 1
    private const val FORMAT = "hitoset"
    private const val READ_BUFFER_BYTES = 8192

    suspend fun save(resolver: ContentResolver, uri: Uri, data: BackupData) {
        val text = withContext(Dispatchers.Default) { encode(data) }
        withContext(Dispatchers.IO) {
            val stream = resolver.openOutputStream(uri, "wt") ?: fail(R.string.err_open_file)
            stream.use {
                it.write(text.toByteArray(Charsets.UTF_8))
                it.flush()
            }
        }
    }

    suspend fun load(resolver: ContentResolver, uri: Uri): BackupData =
        withContext(Dispatchers.IO) {
            val input = resolver.openInputStream(uri) ?: fail(R.string.err_open_file)
            input.use { decode(read(it)) }
        }

    fun encode(data: BackupData): String =
        Json.encodeToString(BackupFile(FORMAT, VERSION, data.customExercises, data.sets))

    fun read(input: InputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(READ_BUFFER_BYTES)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            need(out.size() + count <= MAX_BYTES, R.string.err_file_too_large)
            out.write(buffer, 0, count)
        }
        return out.toByteArray().toString(Charsets.UTF_8)
    }

    // Missing or unknown fields, wrong types and trailing content are refused; BackupData checks the rest.
    fun decode(text: String): BackupData {
        val file = try {
            Json.decodeFromString<BackupFile>(text)
        } catch (_: SerializationException) {
            fail(R.string.err_backup_format)
        }
        need(file.format == FORMAT && file.version == VERSION, R.string.err_backup_format)
        return BackupData(file.sets, file.exercises)
    }
}
