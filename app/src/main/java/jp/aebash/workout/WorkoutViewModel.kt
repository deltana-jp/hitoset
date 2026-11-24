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
import kotlinx.coroutines.launch

data class DraftKey(val date: LocalDate, val exerciseId: String, val side: Side?)

class WorkoutViewModel(
    app: Application,
    private val db: WorkoutDb = WorkoutDb.open(app),
    private val saved: SavedStateHandle = SavedStateHandle()
) : AndroidViewModel(app) {
    private val records = Records(db)
    private val resolver get() = getApplication<Application>().contentResolver
    private val prefs = app.getSharedPreferences("ui", Context.MODE_PRIVATE)

    var rows by mutableStateOf<List<SetRecord>>(emptyList())
        private set

    // The exercises by id, read together with the rows, so every set shown has its exercise.
    var catalog by mutableStateOf<Map<String, Exercise>>(emptyMap())
        private set
    var exercises by mutableStateOf<List<Exercise>>(emptyList())
        private set
    var ready by mutableStateOf(false)
        private set

    var error by mutableStateOf<UiText?>(null)
        private set
    var notice by mutableStateOf<UiText?>(null)
        private set

    var undoable by mutableStateOf<DeletedSet?>(null)
        private set
    var recording by mutableStateOf(false)
        private set

    // Set while a backup file is read or written or a restore runs, which take one at a time. Record edits are quick
    // and safe to repeat, so they run without it.
    var isBackupRunning by mutableStateOf(false)
        private set
    var pendingImport by mutableStateOf<BackupData?>(null)
        private set

    private var pickerOffered = false
    private val draftsState = mutableStateMapOf<DraftKey, Draft>()
    private val pendingDraftClears = mutableMapOf<DraftKey, Pair<String, Draft>>()
    val drafts: Map<DraftKey, Draft> get() = draftsState
    var recentCollapsed by mutableStateOf(prefs.getBoolean("recentCollapsed", false))
        private set
    var defaultWeightUnit by mutableStateOf(
        prefs.getString("defaultWeightUnit", null)
            ?.let { runCatching { WeightUnit.valueOf(it) }.getOrNull() }
            ?: WeightUnit.systemDefault(app.resources.configuration.locales[0])
    )
        private set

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

    init {
        viewModelScope.launch {
            try {
                records.snapshots.collect { (sets, ordered) ->
                    exercises = ordered
                    catalog = ordered.associateBy { it.id }
                    rows = sets
                    // Clear the dock draft once the recorded set lands as the latest set, so a later edit to it
                    // flows straight back into the dock without flickering.
                    val pending = pendingDraftClears.entries.iterator()
                    while (pending.hasNext()) {
                        val (key, expected) = pending.next()
                        val (setId, draftAtRecord) = expected
                        if (sets.any { it.id == setId }) {
                            pending.remove()
                            if (lastSet(sets, key.exerciseId, key.side, key.date)?.id == setId &&
                                draftsState[key] == draftAtRecord
                            ) {
                                draftsState.remove(key)
                            }
                        }
                    }
                    ready = true
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                error = text(R.string.err_load_records, e.uiText())
            }
        }
    }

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
    fun updateDraft(date: LocalDate, exerciseId: String, side: Side?, draft: Draft) {
        draftsState[DraftKey(date, exerciseId, side)] = draft
    }

    fun offerPicker(): Boolean {
        if (pickerOffered) return false
        pickerOffered = true
        return true
    }

    fun toggleRecent() {
        recentCollapsed = !recentCollapsed
        prefs.edit().putBoolean("recentCollapsed", recentCollapsed).apply()
    }

    fun chooseDefaultWeightUnit(unit: WeightUnit) {
        defaultWeightUnit = unit
        prefs.edit().putString("defaultWeightUnit", unit.name).apply()
    }

    fun clearError() {
        error = null
    }
    fun clearNotice() {
        notice = null
        undoable = null
    }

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

    // A tap while the last set is still being saved is dropped, so a double tap makes one set.
    fun record(s: SetRecord) {
        if (recording || !ready) return
        recording = true
        val key = DraftKey(s.date, s.exerciseId, s.side)
        val entry = draftsState[key]?.let { s.id to it }
        if (entry != null) pendingDraftClears[key] = entry
        launchAction {
            try {
                records.save(s, editing = false)
            } catch (e: Exception) {
                if (entry != null && pendingDraftClears[key] == entry) {
                    pendingDraftClears.remove(key)
                }
                throw e
            } finally {
                recording = false
            }
        }
    }
    fun save(s: SetRecord, editing: Boolean, done: () -> Unit) = launchAction {
        records.save(s, editing)
        announce(text(if (editing) R.string.notice_edited else R.string.notice_saved))
        done()
    }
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
    fun export(uri: Uri) = launchBackupTask {
        Backup.save(resolver, uri, records.backup())
        announce(text(R.string.notice_exported))
    }
    fun previewImport(uri: Uri) = launchBackupTask {
        pendingImport = Backup.load(resolver, uri)
    }
    fun cancelImport() {
        if (!isBackupRunning) pendingImport = null
    }
    fun restore() {
        val incoming = pendingImport ?: return
        launchBackupTask {
            val count = records.restore(incoming)
            draftsState.clear()
            pendingDraftClears.clear()
            pendingImport = null
            announce(plural(R.plurals.notice_restored, count))
        }
    }

    override fun onCleared() {
        db.close()
    }
}
