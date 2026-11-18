package jp.aebash.workout

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import java.util.UUID

class WorkoutViewModel @JvmOverloads constructor(app: Application, private val db: WorkoutDb = WorkoutDb.open(app)) : AndroidViewModel(app) {
    private val records = Records(db)
    var rows by mutableStateOf<List<SetRecord>>(emptyList()); private set
    // The exercises by id, read together with the rows, so every set shown has its exercise.
    var catalog by mutableStateOf<Map<String, Exercise>>(emptyMap()); private set
    var ready by mutableStateOf(false); private set
    // Set while a backup file is read or written or a restore runs. Record edits are quick and safe to repeat, so they run without it.
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<UiText?>(null); private set
    var notice by mutableStateOf<UiText?>(null); private set
    var pendingImport by mutableStateOf<BackupData?>(null); private set
    private var lastDuplicate: Long? = null
    init {
        viewModelScope.launch {
            try { records.snapshots.collect { (sets, exercises) -> catalog = exercises.associateBy { it.id }; rows = sets; ready = true } }
            catch (e: Exception) { if (e is CancellationException) throw e; error = text(R.string.err_load_records, e.uiText()) }
        }
    }
    fun clearError() { error = null }
    fun clearNotice() { notice = null }
    private fun run(lock: Boolean = false, action: suspend () -> Unit) {
        if (lock) { if (busy) return; busy = true }
        viewModelScope.launch {
            try { action() }
            catch (e: Exception) {
                if (e is CancellationException) throw e
                error = text(R.string.err_failed, e.uiText())
            } finally { if (lock) busy = false }
        }
    }
    fun save(s: SetRecord, editing: Boolean, done: () -> Unit) = run {
        records.save(s, editing)
        notice = text(if (editing) R.string.notice_edited else R.string.notice_saved)
        done()
    }
    // Each copy is a new set, so a double tap would make two; taps within 700ms are dropped. Returns whether it was taken.
    fun duplicate(s: SetRecord, date: java.time.LocalDate): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastDuplicate?.let { now - it < 700 } == true || !ready) return false
        lastDuplicate = now
        save(s.copy(id = UUID.randomUUID().toString(), date = date), false) {}
        return true
    }
    fun delete(s: SetRecord, done: () -> Unit) = run { records.delete(s.id); notice = text(R.string.notice_deleted); done() }
    fun saveExercise(e: Exercise, done: () -> Unit) = run { catalog = records.saveExercise(e).associateBy { it.id }; notice = text(R.string.notice_exercise_saved); done() }
    fun deleteExercise(id: String, done: () -> Unit) = run { catalog = records.deleteExercise(id).associateBy { it.id }; notice = text(R.string.notice_exercise_deleted); done() }
    fun export(uri: Uri) = run(lock = true) {
        val json = records.backup().let { withContext(Dispatchers.Default) { Backup.encode(it.sets, it.exercises) } }
        withContext(Dispatchers.IO) {
            val stream = getApplication<Application>().contentResolver.openOutputStream(uri, "wt") ?: fail(R.string.err_open_file)
            stream.use { it.write(json.toByteArray(Charsets.UTF_8)); it.flush() }
        }
        notice = text(R.string.notice_exported)
    }
    fun previewImport(uri: Uri) = run(lock = true) {
        pendingImport = withContext(Dispatchers.IO) {
            val input = getApplication<Application>().contentResolver.openInputStream(uri) ?: fail(R.string.err_open_file)
            input.use { Backup.decode(Backup.read(it)) }
        }
    }
    fun cancelImport() { if (!busy) pendingImport = null }
    fun restore() {
        val incoming = pendingImport ?: return
        run(lock = true) { val count = records.restore(incoming); pendingImport = null; notice = plural(R.plurals.notice_restored, count) }
    }
    override fun onCleared() { db.close() }
}
