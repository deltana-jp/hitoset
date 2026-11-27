package jp.co.deltana.hitoset.data

import android.app.Application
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
import java.util.WeakHashMap
import jp.co.deltana.hitoset.model.CUSTOM_ID_PREFIX
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.Exercises
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.Side
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.model.text

@Dao
interface SetDao {
    // Newest day first, each day in creation order (rowid breaks same-millisecond ties).
    // The rest of the app keeps to this order.
    @Query("SELECT * FROM sets ORDER BY date DESC, createdAt ASC, rowid ASC")
    suspend fun all(): List<SetRecord>

    // Every set in creation order, whatever its date, so backups keep the canonical order.
    @Query("SELECT * FROM sets ORDER BY createdAt ASC, rowid ASC")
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

    @Query("SELECT EXISTS(SELECT 1 FROM sets WHERE rowid = :rowid)")
    suspend fun hasRowid(rowid: Long): Boolean

    // Puts a deleted set back under its old row id, keeping its exact place even on same-ms ties.
    @Query(
        "INSERT INTO sets " +
            "(rowid, id, date, exerciseId, weightMilli, weightUnit, reps, seconds, side, " +
            "warmup, createdAt) " +
            "VALUES (:rowid, :id, :date, :exerciseId, :weightMilli, :weightUnit, :reps, " +
            ":seconds, :side, :warmup, :createdAt)"
    )
    suspend fun insertAt(
        rowid: Long,
        id: String,
        date: LocalDate,
        exerciseId: String,
        weightMilli: Long?,
        weightUnit: WeightUnit?,
        reps: Int?,
        seconds: Int?,
        side: Side?,
        warmup: Boolean,
        createdAt: Long
    )

    @Query("DELETE FROM sets")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM sets WHERE exerciseId = :exerciseId")
    suspend fun countFor(exerciseId: String): Int
}

@Dao
interface ExerciseDao {
    @Query("SELECT * FROM exercises ORDER BY rowid")
    suspend fun all(): List<Exercise>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(e: Exercise)

    // Not a REPLACE, which deletes the row first and so breaks the sets that refer to it.
    @Upsert suspend fun put(e: Exercise)

    @Query("DELETE FROM exercises WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM exercises WHERE id LIKE '$CUSTOM_ID_PREFIX%'")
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
        private val instances = WeakHashMap<Application, WorkoutDb>()

        fun shared(app: Application): WorkoutDb = synchronized(instances) {
            instances.getOrPut(app) { open(app) }
        }

        fun open(context: Context, name: String? = "hitoset.db"): WorkoutDb {
            val builder = if (name == null) {
                Room.inMemoryDatabaseBuilder(context, WorkoutDb::class.java)
            } else {
                Room.databaseBuilder(context, WorkoutDb::class.java, name)
            }
            return builder
                .addCallback(object : Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        if (!db.isReadOnly) syncBuiltIn(db)
                    }
                })
                .build()
        }

        // Keeps the built-in vocabulary in sync across app updates without touching custom rows
        // or changing an existing built-in's kind/unilateral contract.
        private fun syncBuiltIn(db: SupportSQLiteDatabase) {
            db.beginTransaction()
            try {
                Exercises.builtIn.forEach { exercise ->
                    db.execSQL(
                        "INSERT OR IGNORE INTO exercises " +
                            "(id, name, kind, en, unilateral) VALUES (?, ?, ?, ?, ?)",
                        arrayOf<Any?>(
                            exercise.id,
                            exercise.name,
                            exercise.kind.name,
                            exercise.en,
                            if (exercise.unilateral) 1 else 0
                        )
                    )
                    db.execSQL(
                        "UPDATE exercises SET name = ?, en = ? " +
                            "WHERE id = ? AND (name IS NOT ? OR en IS NOT ?)",
                        arrayOf<Any?>(
                            exercise.name,
                            exercise.en,
                            exercise.id,
                            exercise.name,
                            exercise.en
                        )
                    )
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }
}
