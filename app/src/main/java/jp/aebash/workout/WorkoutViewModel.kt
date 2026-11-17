package jp.aebash.workout

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import java.util.UUID

class WorkoutViewModel(app: Application) : AndroidViewModel(app) {
    private val db = WorkoutDb.open(app)
    private val records = Records(db)
    private val healthWriter = AndroidHealthWriter(app)
    private val healthSync = HealthSync(db, healthWriter) { Lang.of(getApplication<Application>().resources) }
    var healthLinks by mutableStateOf<List<HealthLink>>(emptyList()); private set
    var healthAvailable by mutableStateOf(false); private set
    var healthGranted by mutableStateOf(false); private set
    var healthAvailability by mutableStateOf<UiText>(text(R.string.hc_unchecked)); private set
    fun refreshHealth() { viewModelScope.launch {
        try {
            val status = healthWriter.availability()
            healthAvailable = status == androidx.health.connect.client.HealthConnectClient.SDK_AVAILABLE
            healthAvailability = when(status) {
                androidx.health.connect.client.HealthConnectClient.SDK_AVAILABLE -> text(R.string.hc_available)
                androidx.health.connect.client.HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> text(R.string.hc_update_required)
                else -> text(R.string.hc_unsupported)
            }
            healthGranted = healthAvailable && healthWriter.permitted()
        } catch (e: Exception) { if (e is CancellationException) throw e; healthGranted = false; healthAvailability = text(R.string.hc_connect_failed) }
    } }
    fun sendHealth(id: String, start: String, end: String, done: () -> Unit) = run(healthOperation = true) {
        healthSync.setTimes(id,start,end)
        healthSync.send(id)
        notice = text(R.string.notice_hc_sent)
        done()
    }
    fun forgetDeletedHealth(id: String, done: () -> Unit) = run(healthOperation = true) {
        healthSync.forgetDeleted(id); notice = text(R.string.notice_hc_forgotten); done()
    }
    fun deleteHealth(id: String, done: () -> Unit) = run(healthOperation = true) {
        healthSync.remove(id); notice = text(R.string.notice_hc_deleted); done()
    }
    var rows by mutableStateOf<List<SetRecord>>(emptyList()); private set
    var ready by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<UiText?>(null); private set
    var notice by mutableStateOf<UiText?>(null); private set
    var pendingImport by mutableStateOf<BackupData?>(null); private set
    private var lastDuplicate: Long? = null
    private var orphansReported = false
    init {
        viewModelScope.launch {
            try { healthSync.changes.collect { healthLinks = it } }
            catch (e: Exception) { if (e is CancellationException) throw e; error = text(R.string.err_hc_links_load) }
        }
        viewModelScope.launch {
            try { records.snapshots.collect { (sets, custom) ->
                Exercises.custom = custom; rows = sets; ready = true
                // Damaged data stays visible and deletable rather than blocking the whole app.
                val known = (Exercises.builtIn + custom).mapTo(HashSet()) { it.id }
                if (!orphansReported && sets.any { it.exerciseId !in known }) { orphansReported = true; error = text(R.string.err_orphan_sets) }
            } }
            catch (e: Exception) { if (e is CancellationException) throw e; error = text(R.string.err_load_records, e.uiText()) }
        }
    }
    fun clearError() { error = null }
    fun clearNotice() { notice = null }
    private fun run(healthOperation: Boolean = false, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try { action() }
            catch (e: Exception) {
                if (e is CancellationException) throw e
                error = text(if (healthOperation) R.string.err_hc_failed else R.string.err_failed, e.uiText())
            } finally { busy = false }
        }
    }
    fun save(s: SetRecord, editing: Boolean, done: () -> Unit) = run {
        records.save(s, editing)
        notice = text(if (editing) R.string.notice_edited else R.string.notice_saved)
        done()
    }
    fun duplicate(s: SetRecord, date: String) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastDuplicate?.let { now - it < 700 } == true || busy || !ready) return
        lastDuplicate = now
        save(s.copy(id = UUID.randomUUID().toString(), date = date, position = 0), false) {}
    }
    fun delete(s: SetRecord, done: () -> Unit) = run { records.delete(s.id); notice = text(R.string.notice_deleted); done() }
    fun saveExercise(e: Exercise, done: () -> Unit) = run { Exercises.custom = records.saveExercise(e); notice = text(R.string.notice_exercise_saved); done() }
    fun deleteExercise(id: String, done: () -> Unit) = run { Exercises.custom = records.deleteExercise(id); notice = text(R.string.notice_exercise_deleted); done() }
    fun export(uri: Uri) = run {
        val json = Backup.encode(records.all(), records.allExercises())
        withContext(Dispatchers.IO) {
            val stream = getApplication<Application>().contentResolver.openOutputStream(uri, "wt") ?: fail(R.string.err_open_file)
            stream.use { it.write(json.toByteArray(Charsets.UTF_8)); it.flush() }
        }
        notice = text(R.string.notice_exported)
    }
    fun previewImport(uri: Uri) = run {
        pendingImport = withContext(Dispatchers.IO) {
            val input = getApplication<Application>().contentResolver.openInputStream(uri) ?: fail(R.string.err_open_file)
            input.use { Backup.decode(Backup.read(it)) }
        }
    }
    fun cancelImport() { if (!busy) pendingImport = null }
    fun restore() {
        val incoming = pendingImport ?: return
        run { val count = records.restore(incoming.sets, incoming.exercises); pendingImport = null; notice = plural(R.plurals.notice_restored, count) }
    }
    override fun onCleared() { db.close() }
}
