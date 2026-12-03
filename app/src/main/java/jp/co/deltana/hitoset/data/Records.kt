package jp.co.deltana.hitoset.data

import androidx.room.withTransaction
import jp.co.deltana.hitoset.R
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.Exercises
import jp.co.deltana.hitoset.model.Rules
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.exercisesByLastRecorded
import jp.co.deltana.hitoset.model.nameTaken
import jp.co.deltana.hitoset.model.need
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class DeletedSet(val set: SetRecord, val rowid: Long)

class Records(private val db: WorkoutDb) {
    // A change to either table reads both in one transaction, so a set never arrives ahead of its exercise.
    val snapshots: Flow<Pair<List<SetRecord>, List<Exercise>>> = db.invalidationTracker.createFlow(
        "sets",
        "exercises"
    ).map {
        db.withTransaction {
            val sets = db.sets().all()
            sets to exercisesByLastRecorded(sets, Exercises.ordered(db.exercises().all()))
        }
    }
    suspend fun all() = db.sets().all()

    suspend fun allExercises() = Exercises.ordered(db.exercises().all())

    // The built-in exercises come with the app, so a backup carries only the added ones.
    suspend fun backup() = db.withTransaction {
        BackupData(db.sets().inOrderAdded(), db.exercises().all().filter { it.custom })
    }

    suspend fun save(record: SetRecord, editing: Boolean): Exercise? = db.withTransaction {
        val exercises = db.exercises().all().associateBy { it.id }
        Rules.validate(record, exercises::get)
        val existing = db.sets().find(record.id)
        if (editing) {
            need(existing != null, R.string.err_record_not_found)
            // An update keeps the row, and so its place among the sets of its day, even on another date.
            db.sets().update(record)
            null
        } else if (existing == null) {
            db.sets().insert(record)
            exercises.getValue(record.exerciseId)
        } else {
            // A repeated submission of the same draft is idempotent.
            need(existing == record, R.string.err_already_saved)
            null
        }
    }

    suspend fun delete(id: String): DeletedSet? = db.withTransaction {
        val set = db.sets().find(id) ?: return@withTransaction null
        val rowid = db.sets().rowidOf(id)!!
        db.sets().delete(id)
        DeletedSet(set, rowid)
    }

    suspend fun undelete(deleted: DeletedSet) = db.withTransaction {
        Rules.validate(deleted.set, db.exercises().all().associateBy { it.id }::get)
        if (db.sets().hasRowid(deleted.rowid)) {
            // Another insert reused the deleted row's id (e.g. after deleting the latest row);
            // createdAt still keeps the restored set in order.
            db.sets().insert(deleted.set)
        } else {
            with(deleted.set) {
                db.sets().insertAt(
                    deleted.rowid,
                    id,
                    date,
                    exerciseId,
                    weightMilli,
                    weightUnit,
                    reps,
                    seconds,
                    side,
                    warmup,
                    createdAt
                )
            }
        }
    }

    // Adds or renames. The kind decides which fields a set holds, so it is fixed once created.
    suspend fun saveExercise(exercise: Exercise) = db.withTransaction {
        Rules.customExercise(exercise)
        val all = db.exercises().all()
        val existing = all.find { it.id == exercise.id }
        need(
            existing == null ||
                (existing.kind == exercise.kind && existing.unilateral == exercise.unilateral),
            R.string.err_kind_fixed
        )
        if (existing == null || existing.name != exercise.name) {
            need(!all.nameTaken(exercise.name, exercise.id), R.string.err_exercise_name_taken)
        }
        db.exercises().put(exercise)
        existing == null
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
