package jp.aebash.workout

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// A deleted set with the row id that kept its place in the day.
class DeletedSet(val set: SetRecord, val rowid: Long)

class Records(private val db: WorkoutDb) {
    // A change to either table reads both in one transaction, so a set never arrives ahead of its exercise.
    val snapshots: Flow<Pair<List<SetRecord>, List<Exercise>>> = db.invalidationTracker.createFlow(
        "sets",
        "exercises"
    )
        .map { db.withTransaction { db.sets().all() to db.exercises().byLastRecorded() } }
    suspend fun all() = db.sets().all()
    suspend fun allExercises() = db.exercises().all()

    // The built-in exercises come with the app, so a backup carries only the added ones.
    suspend fun backup() = db.withTransaction {
        BackupData(db.sets().inOrderAdded(), db.exercises().all().filter { it.custom })
    }
    suspend fun save(record: SetRecord, editing: Boolean) = db.withTransaction {
        val exercises = db.exercises().all().associateBy { it.id }
        Rules.validate(record, exercises::get)
        val old = db.sets().find(record.id)
        if (editing) {
            need(old != null, R.string.err_record_not_found)
            // An update keeps the row, and so its place among the sets of its day, even on another date.
            db.sets().update(record)
        } else if (old == null) {
            db.sets().insert(record)
        } else {
            // A repeated submission of the same draft is idempotent.
            need(old == record, R.string.err_already_saved)
        }
    }

    // Returns what undoing the delete needs, or null when the set was already gone.
    suspend fun delete(id: String): DeletedSet? = db.withTransaction {
        val set = db.sets().find(id) ?: return@withTransaction null
        val rowid = db.sets().rowidOf(id)!!
        db.sets().delete(id)
        DeletedSet(set, rowid)
    }
    suspend fun undelete(d: DeletedSet) = db.withTransaction {
        Rules.validate(d.set, db.exercises().all().associateBy { it.id }::get)
        with(d.set) {
            db.sets().insertAt(
                d.rowid,
                id,
                date,
                exerciseId,
                weightGrams,
                reps,
                seconds,
                side,
                warmup
            )
        }
    }

    // Adds or renames. The kind decides which fields a set holds, so it is fixed once created.
    suspend fun saveExercise(e: Exercise) = db.withTransaction {
        Rules.customExercise(e)
        val all = db.exercises().all()
        val old = all.find { it.id == e.id }
        need(
            old == null || (old.kind == e.kind && old.unilateral == e.unilateral),
            R.string.err_kind_fixed
        )
        need(!all.nameTaken(e.name, e.id), R.string.err_exercise_name_taken)
        db.exercises().put(e)
    }
    suspend fun deleteExercise(id: String) = db.withTransaction {
        need(db.sets().countFor(id) == 0, R.string.err_exercise_in_use)
        db.exercises().delete(id)
    }

    // Replaces every set and added exercise with those of a backup, which BackupData has checked as a whole.
    // The sets go in as listed, which a backup lists in the order they were added.
    suspend fun restore(data: BackupData): Int = db.withTransaction {
        db.sets().deleteAll()
        db.exercises().deleteCustom()
        data.customExercises.forEach { db.exercises().insert(it) }
        data.sets.forEach { db.sets().insert(it) }
        data.sets.size
    }
}
