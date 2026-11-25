package jp.co.deltana.hitoset.data

import android.content.ContentResolver
import android.net.Uri
import java.io.BufferedOutputStream
import java.io.InputStream
import jp.co.deltana.hitoset.R
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.Exercises
import jp.co.deltana.hitoset.model.Rules
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.fail
import jp.co.deltana.hitoset.model.need
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream

// Validate the replacement records against both built-in and backed-up custom exercises.
class BackupData(val sets: List<SetRecord>, val customExercises: List<Exercise>) {
    init {
        customExercises.forEach(Rules::customExercise)
        val exerciseIds = HashSet<String>()
        customExercises.forEach {
            need(exerciseIds.add(it.id), R.string.err_duplicate_exercise_id)
        }
        val catalog = (Exercises.builtIn + customExercises).associateBy { it.id }
        sets.forEach { Rules.validate(it, catalog::get) }
        val setIds = HashSet<String>()
        sets.forEach { need(setIds.add(it.id), R.string.err_duplicate_id) }
    }
}

@Serializable private class BackupFile(
    val format: String,
    val version: Int,
    val exercises: List<Exercise>,
    val sets: List<SetRecord>
)

private class LimitedInputStream(private val input: InputStream, private val limit: Int) :
    InputStream() {
    private var count = 0

    override fun read(): Int {
        val value = input.read()
        if (value >= 0 && ++count > limit) fail(R.string.err_file_too_large)
        return value
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (off < 0 || len < 0 || off > b.size - len) throw IndexOutOfBoundsException()
        if (len == 0) return 0
        val read = input.read(b, off, minOf(len, limit - count + 1))
        if (read > 0) {
            count += read
            if (count > limit) fail(R.string.err_file_too_large)
        }
        return read
    }
}

object Backup {
    const val MAX_BYTES = 50 * 1024 * 1024
    const val VERSION = 1
    private const val FORMAT = "hitoset"

    @OptIn(ExperimentalSerializationApi::class)
    suspend fun save(resolver: ContentResolver, uri: Uri, data: BackupData) {
        withContext(Dispatchers.IO) {
            val stream = resolver.openOutputStream(uri, "wt") ?: fail(R.string.err_open_file)
            BufferedOutputStream(stream).use {
                Json.encodeToStream(
                    BackupFile(FORMAT, VERSION, data.customExercises, data.sets),
                    it
                )
                it.flush()
            }
        }
    }

    suspend fun load(resolver: ContentResolver, uri: Uri): BackupData =
        withContext(Dispatchers.IO) {
            val input = resolver.openInputStream(uri) ?: fail(R.string.err_open_file)
            input.use { decode(it) }
        }

    fun encode(data: BackupData): String =
        Json.encodeToString(BackupFile(FORMAT, VERSION, data.customExercises, data.sets))

    fun decode(text: String): BackupData = decode(text.byteInputStream())

    // The decoder checks the file structure; BackupData checks the records and their relationships.
    @OptIn(ExperimentalSerializationApi::class)
    fun decode(input: InputStream): BackupData {
        val file = try {
            Json.decodeFromStream<BackupFile>(LimitedInputStream(input, MAX_BYTES))
        } catch (_: SerializationException) {
            fail(R.string.err_backup_format)
        }
        need(file.format == FORMAT && file.version == VERSION, R.string.err_backup_format)
        return BackupData(file.sets, file.exercises)
    }
}
