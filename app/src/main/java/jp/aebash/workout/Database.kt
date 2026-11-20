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
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.LocalDate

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
