package jp.co.deltana.hitoset.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import jp.co.deltana.hitoset.R
import jp.co.deltana.hitoset.data.Analytics
import jp.co.deltana.hitoset.data.AnalyticsEvent
import jp.co.deltana.hitoset.data.Backup
import jp.co.deltana.hitoset.data.BackupData
import jp.co.deltana.hitoset.data.DeletedSet
import jp.co.deltana.hitoset.data.NoOpAnalytics
import jp.co.deltana.hitoset.data.ProgressSource
import jp.co.deltana.hitoset.data.Records
import jp.co.deltana.hitoset.data.WorkoutDb
import jp.co.deltana.hitoset.model.Draft
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.Localized
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.Side
import jp.co.deltana.hitoset.model.UiText
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.model.lastSet
import jp.co.deltana.hitoset.model.plural
import jp.co.deltana.hitoset.model.progress
import jp.co.deltana.hitoset.model.text
import jp.co.deltana.hitoset.model.uiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

data class DraftKey(val date: LocalDate, val exerciseId: String, val side: Side?)

private data class PendingDraftClear(val setId: String, val draft: Draft)

private const val UI_PREFS_NAME = "ui"
private const val PREF_RECENT_COLLAPSED = "recentCollapsed"
private const val STATE_SELECTED = "selected"
private const val STATE_SIDES = "sides"
private const val STATE_DRAFTS = "drafts"
private const val MAX_DRAFTS = 32

class WorkoutViewModel(
    app: Application,
    private val db: WorkoutDb = WorkoutDb.shared(app),
    private val saved: SavedStateHandle = SavedStateHandle(),
    private val analytics: Analytics = NoOpAnalytics,
    private val today: () -> LocalDate = { LocalDate.now() }
) : AndroidViewModel(app) {
    private val records = Records(db)
    private val resolver get() = getApplication<Application>().contentResolver
    private val prefs = app.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)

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

    private var activeEdits by mutableIntStateOf(0)
    val editingBusy: Boolean get() = activeEdits > 0

    // Backup operations run one at a time; record edits can run independently.
    var isBackupRunning by mutableStateOf(false)
        private set
    var pendingImport by mutableStateOf<BackupData?>(null)
        private set

    private var pickerOffered = false
    private val draftsSaved = LinkedHashMap<DraftKey, Draft>().apply {
        (saved.get<Any?>(STATE_DRAFTS) as? List<*>)?.forEach { entry ->
            val fields = entry as? List<*> ?: return@forEach
            if (fields.size != 9 || fields.any { it !is String }) return@forEach
            val values = fields.filterIsInstance<String>()
            runCatching {
                val key = DraftKey(
                    LocalDate.parse(values[0]),
                    values[1],
                    values[2].takeIf { it.isNotEmpty() }?.let(Side::valueOf)
                )
                val draft = Draft(
                    weight = values[3],
                    weightUnit = WeightUnit.valueOf(values[4]),
                    reps = values[5],
                    seconds = values[6],
                    minutes = values[7],
                    cardioSeconds = values[8]
                )
                put(key, draft)
            }
        }
        while (size > MAX_DRAFTS) remove(keys.first())
    }
    private val draftsState = mutableStateMapOf<DraftKey, Draft>().apply {
        putAll(draftsSaved)
    }
    private val pendingDraftClears = mutableMapOf<DraftKey, PendingDraftClear>()
    val drafts: Map<DraftKey, Draft> get() = draftsState

    var recentCollapsed by mutableStateOf(prefs.getBoolean(PREF_RECENT_COLLAPSED, false))
        private set

    // A restored values sheet must still belong to the same exercise, date and side.
    private val selectedSaved = HashMap<String, String>().apply {
        (saved.get<Any?>(STATE_SELECTED) as? Map<*, *>)?.forEach { (date, id) ->
            if (
                date is String && id is String &&
                runCatching { LocalDate.parse(date) }.isSuccess
            ) {
                put(date, id)
            }
        }
    }
    private val sidesSaved = HashMap<String, String>().apply {
        (saved.get<Any?>(STATE_SIDES) as? Map<*, *>)?.forEach { (id, side) ->
            if (
                id is String && side is String &&
                runCatching { Side.valueOf(side) }.isSuccess
            ) {
                put(id, side)
            }
        }
    }
    private val selectedState = mutableStateMapOf<LocalDate, String>().apply {
        selectedSaved.forEach { (dateText, id) -> put(LocalDate.parse(dateText), id) }
    }
    private val sidesState = mutableStateMapOf<String, Side>().apply {
        sidesSaved.forEach { (id, sideName) -> put(id, Side.valueOf(sideName)) }
    }
    val selected: Map<LocalDate, String> get() = selectedState
    val sides: Map<String, Side> get() = sidesState

    init {
        persistDrafts()
        viewModelScope.launch {
            try {
                records.snapshots.collect { (sets, ordered) ->
                    exercises = ordered
                    catalog = ordered.associateBy { it.id }
                    rows = sets
                    reconcilePendingDraftClears(sets)
                    ready = true
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                error = text(R.string.err_load_records, e.uiText())
            }
        }
    }

    // Clear the panel draft once the recorded set lands as the latest set, so a later edit to it
    // flows straight back into the panel without flickering.
    private fun reconcilePendingDraftClears(sets: List<SetRecord>) {
        val pending = pendingDraftClears.entries.iterator()
        while (pending.hasNext()) {
            val (key, expected) = pending.next()
            if (sets.any { it.id == expected.setId }) {
                pending.remove()
                val latestSetId = lastSet(sets, key.exerciseId, key.side, key.date)?.id
                if (latestSetId == expected.setId && draftsState[key] == expected.draft) {
                    draftsState.remove(key)
                    draftsSaved.remove(key)
                    persistDrafts()
                }
            }
        }
    }

    fun select(date: LocalDate, exerciseId: String) {
        selectedState[date] = exerciseId
        selectedSaved[date.toString()] = exerciseId
        saved[STATE_SELECTED] = selectedSaved
    }

    fun chooseSide(exerciseId: String, side: Side) {
        sidesState[exerciseId] = side
        sidesSaved[exerciseId] = side.name
        saved[STATE_SIDES] = sidesSaved
    }

    fun updateDraft(date: LocalDate, exerciseId: String, side: Side?, draft: Draft) {
        val key = DraftKey(date, exerciseId, side)
        draftsSaved.remove(key)
        draftsSaved[key] = draft
        draftsState[key] = draft
        while (draftsSaved.size > MAX_DRAFTS) {
            val oldest = draftsSaved.keys.first()
            draftsSaved.remove(oldest)
            draftsState.remove(oldest)
        }
        persistDrafts()
    }

    private fun persistDrafts() {
        saved[STATE_DRAFTS] = ArrayList(
            draftsSaved.map { (key, draft) ->
                arrayListOf(
                    key.date.toString(),
                    key.exerciseId,
                    key.side?.name.orEmpty(),
                    draft.weight,
                    draft.weightUnit.name,
                    draft.reps,
                    draft.seconds,
                    draft.minutes,
                    draft.cardioSeconds
                )
            }
        )
    }

    fun offerPicker(): Boolean {
        if (pickerOffered) return false
        pickerOffered = true
        return true
    }

    fun toggleRecent() {
        recentCollapsed = !recentCollapsed
        prefs.edit().putBoolean(PREF_RECENT_COLLAPSED, recentCollapsed).apply()
    }

    private fun logAnalytics(event: AnalyticsEvent) {
        try {
            analytics.log(event)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
        }
    }

    fun openProgress(exerciseId: String, source: ProgressSource) {
        val hasChart = exercises.find { it.id == exerciseId }?.let { ex ->
            progress(rows, ex, if (ex.unilateral) Side.LEFT else null).points.size >= 2
        } ?: false
        logAnalytics(AnalyticsEvent.ProgressOpened(source, hasChart))
    }

    fun openFeedback() {
        logAnalytics(AnalyticsEvent.FeedbackOpened)
    }

    fun feedbackAddressCopied() {
        announce(text(R.string.notice_feedback_copied))
    }

    fun clearError() {
        error = null
    }

    fun clearNotice() {
        notice = null
        undoable = null
    }

    private fun announce(message: UiText, undo: DeletedSet? = null) {
        notice = message
        undoable = undo
    }

    private fun launchAction(onFail: () -> Unit = {}, action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                onFail()
                error = when {
                    e is Localized -> e.text
                    !e.message.isNullOrBlank() -> text(R.string.err_failed, e.message!!)
                    else -> text(R.string.err_failed_generic)
                }
            }
        }
    }

    // A tap while the last set is still being saved is dropped, so a double tap makes one set.
    fun record(set: SetRecord) {
        if (recording || !ready) return
        recording = true
        val key = DraftKey(set.date, set.exerciseId, set.side)
        val pendingClear = draftsState[key]?.let { PendingDraftClear(set.id, it) }
        if (pendingClear != null) pendingDraftClears[key] = pendingClear
        launchAction {
            try {
                val exercise = records.save(set, editing = false)
                if (exercise != null) {
                    logAnalytics(
                        AnalyticsEvent.SetRecorded(
                            exercise.kind,
                            exercise.custom,
                            set.date != today()
                        )
                    )
                }
            } catch (e: Exception) {
                if (pendingClear != null && pendingDraftClears[key] == pendingClear) {
                    pendingDraftClears.remove(key)
                }
                throw e
            } finally {
                recording = false
            }
        }
    }

    fun save(set: SetRecord, editing: Boolean, done: () -> Unit) = launchAction {
        activeEdits++
        try {
            records.save(set, editing)
            done()
        } finally {
            activeEdits--
        }
    }

    fun delete(set: SetRecord, onFail: () -> Unit = {}, done: () -> Unit) = launchAction(onFail) {
        activeEdits++
        try {
            val deleted = records.delete(set.id)
            if (deleted != null) announce(text(R.string.notice_deleted), deleted)
            done()
        } finally {
            activeEdits--
        }
    }

    fun undoDelete(deleted: DeletedSet) = launchAction { records.undelete(deleted) }

    fun saveExercise(exercise: Exercise, done: () -> Unit) = launchAction {
        activeEdits++
        try {
            val created = records.saveExercise(exercise)
            if (created) {
                logAnalytics(AnalyticsEvent.ExerciseCreated(exercise.kind, exercise.unilateral))
            }
            done()
        } finally {
            activeEdits--
        }
    }

    fun deleteExercise(id: String, done: () -> Unit) = launchAction {
        activeEdits++
        try {
            records.deleteExercise(id)
            if (undoable?.set?.exerciseId == id) clearNotice()
            done()
        } finally {
            activeEdits--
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

    fun export(uri: Uri) = launchBackupTask {
        Backup.save(resolver, uri, records.backup())
        announce(text(R.string.notice_exported))
        logAnalytics(AnalyticsEvent.BackupExported)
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
            draftsSaved.clear()
            persistDrafts()
            pendingDraftClears.clear()
            pendingImport = null
            announce(plural(R.plurals.notice_restored, count))
            logAnalytics(AnalyticsEvent.BackupRestored)
        }
    }
}
