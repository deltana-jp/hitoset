package jp.aebash.workout

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.Upsert
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Dao
interface SetDao {
    // Newest day first, each day in the order its sets were added. The rest of the app keeps to this order.
    @Query("SELECT * FROM sets ORDER BY date DESC, rowid ASC")
    suspend fun all(): List<SetRecord>

    // Every set in the order it was added, whatever its date, so a restore that inserts them in turn keeps that order.
    @Query("SELECT * FROM sets ORDER BY rowid")
    suspend fun inOrderAdded(): List<SetRecord>

    @Query("SELECT * FROM sets WHERE id = :id")
    suspend fun find(id: String): SetRecord?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(s: SetRecord)

    @Update suspend fun update(s: SetRecord): Int

    @Query("DELETE FROM sets WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT rowid FROM sets WHERE id = :id")
    suspend fun rowidOf(id: String): Long?

    // Puts a deleted set back under its old row id, and so in its old place among the sets of its day.
    @Query(
        "INSERT INTO sets (rowid, id, date, exerciseId, weightGrams, reps, seconds, side, warmup) VALUES (:rowid, :id, :date, :exerciseId, :weightGrams, :reps, :seconds, :side, :warmup)"
    )
    suspend fun insertAt(
        rowid: Long,
        id: String,
        date: LocalDate,
        exerciseId: String,
        weightGrams: Long?,
        reps: Int?,
        seconds: Int?,
        side: Side?,
        warmup: Boolean
    )

    @Query("DELETE FROM sets")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM sets WHERE exerciseId = :exerciseId")
    suspend fun countFor(exerciseId: String): Int
}

@Dao
interface ExerciseDao {
    // The built-in exercises first, in the order they were put in, then the added ones as they were added.
    @Query("SELECT * FROM exercises ORDER BY rowid")
    suspend fun all(): List<Exercise>

    @Query(
        "SELECT e.* FROM exercises e LEFT JOIN (SELECT exerciseId, MAX(rowid) AS lastRowid FROM sets GROUP BY exerciseId) s ON s.exerciseId = e.id ORDER BY s.lastRowid IS NULL, s.lastRowid DESC, e.rowid"
    )
    suspend fun byLastRecorded(): List<Exercise>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(e: Exercise)

    // Not a REPLACE, which deletes the row first and so breaks the sets that refer to it.
    @Upsert suspend fun put(e: Exercise)

    @Query("DELETE FROM exercises WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM exercises WHERE id LIKE 'custom-%'")
    suspend fun deleteCustom()
}

// Dates are stored as ISO text, which sorts in date order.
class Converters {
    @TypeConverter fun date(text: String): LocalDate = LocalDate.parse(text)

    @TypeConverter fun text(date: LocalDate) = date.toString()
}

@Database(entities = [SetRecord::class, Exercise::class], version = 1, exportSchema = true)
@TypeConverters(Converters::class)
abstract class WorkoutDb : RoomDatabase() {
    abstract fun sets(): SetDao
    abstract fun exercises(): ExerciseDao
    companion object {
        // A null name opens one in memory, for tests.
        fun open(context: Context, name: String? = "hitoset.db"): WorkoutDb = (
            if (name == null) {
                Room.inMemoryDatabaseBuilder(context, WorkoutDb::class.java)
            } else {
                Room.databaseBuilder(context, WorkoutDb::class.java, name)
            }
            )
            .addCallback(object : Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) = seed(db)
            })
            .build()
        private fun seed(db: SupportSQLiteDatabase) = Exercises.builtIn.forEach { e ->
            db.execSQL(
                "INSERT INTO exercises (id, name, kind, en, unilateral) VALUES (?, ?, ?, ?, ?)",
                arrayOf<Any?>(e.id, e.name, e.kind.name, e.en, if (e.unilateral) 1 else 0)
            )
        }
    }
}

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
        }
        // A repeated submission of the same draft is idempotent.
        else if (old == null) {
            db.sets().insert(record)
        } else {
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
