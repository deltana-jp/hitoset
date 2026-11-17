package jp.aebash.workout

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Dao
interface SetDao {
    @Query("SELECT * FROM sets ORDER BY date DESC, position ASC, id ASC")
    suspend fun all(): List<SetRecord>
    @Query("SELECT * FROM sets WHERE id = :id")
    suspend fun find(id: String): SetRecord?
    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM sets WHERE date = :date")
    suspend fun next(date: String): Long
    @Query("SELECT COUNT(*) FROM sets WHERE date = :date AND position = :position")
    suspend fun positionCount(date: String, position: Long): Int
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(s: SetRecord)
    @Update suspend fun update(s: SetRecord): Int
    @Query("DELETE FROM sets WHERE id = :id") suspend fun delete(id: String)
    @Query("SELECT COUNT(*) FROM sets WHERE exerciseId = :exerciseId") suspend fun countFor(exerciseId: String): Int
}
@Dao
interface ExerciseDao {
    @Query("SELECT * FROM exercises ORDER BY name, id") suspend fun all(): List<CustomExercise>
    @Query("SELECT * FROM exercises WHERE id = :id") suspend fun find(id: String): CustomExercise?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(e: CustomExercise)
    @Query("DELETE FROM exercises WHERE id = :id") suspend fun delete(id: String)
}
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS exercises (id TEXT NOT NULL, name TEXT NOT NULL, kind TEXT NOT NULL, `group` TEXT NOT NULL, PRIMARY KEY(id))")
    }
}

@Database(entities = [SetRecord::class, HealthLink::class, CustomExercise::class], version = 3, exportSchema = true)
abstract class WorkoutDb : RoomDatabase() {
    abstract fun sets(): SetDao
    abstract fun health(): HealthDao
    abstract fun exercises(): ExerciseDao
    companion object {
        fun open(context: Context) = Room.databaseBuilder(context, WorkoutDb::class.java, "hitoset.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()
    }
}

class Records(private val db: WorkoutDb) {
    // A change to either table reads both in one transaction, so a set never arrives ahead of its exercise.
    val snapshots: Flow<Pair<List<SetRecord>, List<Exercise>>> = db.invalidationTracker.createFlow("sets", "exercises")
        .map { db.withTransaction { db.sets().all() to stored() } }
    suspend fun all() = db.sets().all()
    suspend fun allExercises() = stored()
    private suspend fun stored() = db.exercises().all().map { it.toExercise() }
    // Call inside a transaction: the dictionary a set is checked against must match what is stored.
    private suspend fun dictionary(): (String) -> Exercise? = (Exercises.builtIn + stored()).associateBy { it.id }::get
    suspend fun save(record: SetRecord, editing: Boolean) = db.withTransaction {
        val find = dictionary()
        Rules.validate(record, find)
        val old = db.sets().find(record.id)
        if (editing) {
            need(old != null, R.string.err_record_not_found)
            val position = if (old.date == record.date) old.position else db.sets().next(record.date)
            db.sets().update(Rules.validate(record.copy(position = position), find))
        } else {
            // A repeated submission of the same draft is idempotent.
            if (old == null) db.sets().insert(Rules.validate(record.copy(position = db.sets().next(record.date)), find))
            else need(old.copy(position = record.position) == record, R.string.err_already_saved)
        }
    }
    suspend fun delete(id: String) = db.withTransaction {
        db.health().find(id)?.let { link ->
            if (link.attempted) db.health().put(link.copy(deleted = true)) else db.health().remove(id)
        }
        db.sets().delete(id)
    }
    // A name is taken if any exercise shows it in either language.
    private fun names(list: List<Exercise>) = list.flatMapTo(HashSet()) { listOf(it.ja, it.en) }
    // Adds or renames. The kind decides which fields a set holds, so it is fixed once created.
    suspend fun saveExercise(e: Exercise): List<Exercise> = db.withTransaction {
        Rules.exercise(e)
        val stored = stored()
        val old = stored.find { it.id == e.id }
        need(old == null || old.kind == e.kind, R.string.err_kind_fixed)
        need(old != null || stored.size < Exercises.MAX_CUSTOM, R.string.err_too_many_exercises, Exercises.MAX_CUSTOM)
        need(e.ja !in names((Exercises.builtIn + stored).filter { it.id != e.id }), R.string.err_exercise_name_taken)
        db.exercises().put(e.toCustom())
        stored()
    }
    suspend fun deleteExercise(id: String): List<Exercise> = db.withTransaction {
        need(db.sets().countFor(id) == 0, R.string.err_exercise_in_use)
        db.exercises().delete(id)
        stored()
    }
    suspend fun restore(records: List<SetRecord>, exercises: List<Exercise>): Int = db.withTransaction {
        need(records.size <= Backup.MAX_RECORDS, R.string.err_too_many_records)
        need(records.map { it.id }.distinct().size == records.size, R.string.err_duplicate_id)
        need(exercises.map { it.id }.distinct().size == exercises.size, R.string.err_duplicate_exercise_id)
        // A known exercise keeps this device's name and group, so an old backup never undoes a rename.
        // A new one whose name is taken, e.g. the same exercise added separately on two devices, gets a numbered
        // name: both stay tellable apart and the user can rename either.
        val taken = names(Exercises.builtIn + stored())
        for (e in exercises) {
            Rules.exercise(e)
            val old = db.exercises().find(e.id)
            if (old != null) need(old.kind == e.kind, R.string.err_exercise_kind_conflict)
            else {
                var name = e.ja
                var n = 2
                while (!taken.add(name)) name = " (${n++})".let { suffix -> e.ja.take(40 - suffix.length).trimEnd() + suffix }
                db.exercises().put(Rules.exercise(e.copy(ja = name, en = name)).toCustom())
            }
        }
        need(db.exercises().all().size <= Exercises.MAX_CUSTOM, R.string.err_too_many_exercises, Exercises.MAX_CUSTOM)
        val find = dictionary()
        records.forEach { Rules.validate(it, find) }
        var added = 0
        for (record in records.sortedWith(compareBy<SetRecord> { it.date }.thenBy { it.position }.thenBy { it.id })) {
            val old = db.sets().find(record.id)
            if (old != null) {
                need(old.copy(position = record.position) == record, R.string.err_restore_conflict)
            } else {
                val position = if (db.sets().positionCount(record.date, record.position) == 0) record.position else db.sets().next(record.date)
                db.sets().insert(Rules.validate(record.copy(position = position), find))
                added++
            }
        }
        added
    }
}
