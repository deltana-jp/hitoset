package jp.aebash.workout

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class WorkoutViewModel(
    app: Application,
    private val db: WorkoutDb = WorkoutDb.open(app),
    private val saved: SavedStateHandle = SavedStateHandle()
) : AndroidViewModel(app) {
    private val records = Records(db)
    var rows by mutableStateOf<List<SetRecord>>(emptyList())
        private set

    // The exercises by id, read together with the rows, so every set shown has its exercise.
    var catalog by mutableStateOf<Map<String, Exercise>>(emptyMap())
        private set
    var exercises by mutableStateOf<List<Exercise>>(emptyList())
        private set
    var ready by mutableStateOf(false)
        private set

    // Set while a backup file is read or written or a restore runs, which take one at a time. Record edits are quick
    // and safe to repeat, so they run without it.
    var isBackupRunning by mutableStateOf(false)
        private set
    var error by mutableStateOf<UiText?>(null)
        private set
    var notice by mutableStateOf<UiText?>(null)
        private set
    var pendingImport by mutableStateOf<BackupData?>(null)
        private set
    var recording by mutableStateOf(false)
        private set
    var pickerOffered = false
    val drafts = mutableStateMapOf<Pair<String, Side?>, Draft>()

    // The chosen exercise of each day and side of each exercise outlive the process, as a values sheet restored with it
    // must still belong to them.
    private val selectedSaved: HashMap<String, String> = saved["selected"] ?: HashMap()
    private val sidesSaved: HashMap<String, String> = saved["sides"] ?: HashMap()
    private val selectedState = mutableStateMapOf<LocalDate, String>().apply {
        selectedSaved.forEach { (d, id) -> put(LocalDate.parse(d), id) }
    }
    private val sidesState = mutableStateMapOf<String, Side>().apply {
        sidesSaved.forEach { (id, s) -> put(id, Side.valueOf(s)) }
    }
    val selected: Map<LocalDate, String> get() = selectedState
    val sides: Map<String, Side> get() = sidesState
    fun select(date: LocalDate, exerciseId: String) {
        selectedState[date] = exerciseId
        selectedSaved[date.toString()] = exerciseId
        saved["selected"] = selectedSaved
    }
    fun chooseSide(exerciseId: String, side: Side) {
        sidesState[exerciseId] = side
        sidesSaved[exerciseId] = side.name
        saved["sides"] = sidesSaved
    }
    private val prefs = app.getSharedPreferences("ui", Context.MODE_PRIVATE)
    var recentCollapsed by mutableStateOf(prefs.getBoolean("recentCollapsed", false))
        private set
    fun toggleRecent() {
        recentCollapsed = !recentCollapsed
        prefs.edit().putBoolean("recentCollapsed", recentCollapsed).apply()
    }
    init {
        viewModelScope.launch {
            try {
                records.snapshots.collect { (sets, ordered) ->
                    exercises = ordered
                    catalog = ordered.associateBy { it.id }
                    rows = sets
                    ready = true
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                error = text(R.string.err_load_records, e.uiText())
            }
        }
    }
    fun clearError() {
        error = null
    }
    fun clearNotice() {
        notice = null
        undoable = null
    }

    // Each notice replaces the last, and only a delete's carries a way back.
    private fun announce(t: UiText, undo: DeletedSet? = null) {
        notice = t
        undoable = undo
    }
    private fun launchAction(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                error = text(R.string.err_failed, e.uiText())
            }
        }
    }
    private fun launchBackupTask(action: suspend () -> Unit) {
        if (isBackupRunning) return
        isBackupRunning = true
        launchAction {
            try {
                action()
            } finally {
                isBackupRunning = false
            }
        }
    }
    fun save(s: SetRecord, editing: Boolean, done: () -> Unit) = launchAction {
        records.save(s, editing)
        announce(text(if (editing) R.string.notice_edited else R.string.notice_saved))
        done()
    }

    // A tap while the last set is still being saved is dropped, so a double tap makes one set.
    fun record(s: SetRecord) {
        if (recording || !ready) return
        recording = true
        launchAction {
            try {
                records.save(s, false)
            } finally {
                recording = false
            }
        }
    }

    // The set the current notice can put back; it goes with that notice.
    var undoable by mutableStateOf<DeletedSet?>(null)
        private set
    fun delete(s: SetRecord, done: () -> Unit) = launchAction {
        val deleted = records.delete(s.id)
        announce(text(R.string.notice_deleted), deleted)
        done()
    }
    fun undoDelete(d: DeletedSet) = launchAction { records.undelete(d) }
    fun saveExercise(e: Exercise, done: () -> Unit) = launchAction {
        records.saveExercise(e)
        announce(text(R.string.notice_exercise_saved))
        done()
    }
    fun deleteExercise(id: String, done: () -> Unit) = launchAction {
        records.deleteExercise(id)
        announce(text(R.string.notice_exercise_deleted))
        done()
    }
    fun export(uri: Uri) = launchBackupTask {
        val json = records.backup().let { withContext(Dispatchers.Default) { Backup.encode(it) } }
        withContext(Dispatchers.IO) {
            val stream =
                getApplication<Application>().contentResolver.openOutputStream(uri, "wt")
                    ?: fail(R.string.err_open_file)
            stream.use {
                it.write(json.toByteArray(Charsets.UTF_8))
                it.flush()
            }
        }
        announce(text(R.string.notice_exported))
    }
    fun previewImport(uri: Uri) = launchBackupTask {
        pendingImport = withContext(Dispatchers.IO) {
            val input =
                getApplication<Application>().contentResolver.openInputStream(uri)
                    ?: fail(R.string.err_open_file)
            input.use { Backup.decode(Backup.read(it)) }
        }
    }
    fun cancelImport() {
        if (!isBackupRunning) pendingImport = null
    }
    fun restore() {
        val incoming = pendingImport ?: return
        launchBackupTask {
            val count = records.restore(incoming)
            pendingImport = null
            announce(plural(R.plurals.notice_restored, count))
        }
    }
    override fun onCleared() {
        db.close()
    }
}
