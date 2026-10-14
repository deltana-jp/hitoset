package jp.aebash.workout

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface SetDao {
    @Query("SELECT * FROM sets ORDER BY date DESC, position ASC, id ASC")
    fun observe(): Flow<List<SetRecord>>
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
}

@Database(entities = [SetRecord::class, HealthLink::class], version = 2, exportSchema = true)
abstract class WorkoutDb : RoomDatabase() {
    abstract fun sets(): SetDao
    abstract fun health(): HealthDao
    companion object {
        fun open(context: Context) = Room.databaseBuilder(context, WorkoutDb::class.java, "hitoset.db").addMigrations(MIGRATION_1_2).build()
    }
}

class Records(private val db: WorkoutDb) {
    val changes = db.sets().observe()
    suspend fun all() = db.sets().all()
    suspend fun save(record: SetRecord, editing: Boolean) = db.withTransaction {
        Rules.validate(record)
        val old = db.sets().find(record.id)
        if (editing) {
            require(old != null) { "記録が見つかりません。閉じて再確認してください" }
            val position = if (old.date == record.date) old.position else db.sets().next(record.date)
            db.sets().update(Rules.validate(record.copy(position = position)))
        } else {
            // A repeated submission of the same draft is idempotent.
            if (old == null) db.sets().insert(Rules.validate(record.copy(position = db.sets().next(record.date))))
            else require(old.copy(position = record.position) == record) {
                "この入力はすでに保存済みです。閉じて記録の「訂正」から変更してください"
            }
        }
    }
    suspend fun delete(id: String) = db.withTransaction {
        db.health().find(id)?.let { link ->
            if (link.attempted) db.health().put(link.copy(deleted = true)) else db.health().remove(id)
        }
        db.sets().delete(id)
    }
    suspend fun restore(records: List<SetRecord>): Int = db.withTransaction {
        require(records.size <= Backup.MAX_RECORDS) { "記録が多すぎます" }
        require(records.map { it.id }.distinct().size == records.size) { "IDが重複しています" }
        records.forEach { Rules.validate(it) }
        var added = 0
        for (record in records.sortedWith(compareBy<SetRecord> { it.date }.thenBy { it.position }.thenBy { it.id })) {
            val old = db.sets().find(record.id)
            if (old != null) {
                require(old.copy(position = record.position) == record) { "同じIDの異なる記録があります。復元を中止しました" }
            } else {
                val position = if (db.sets().positionCount(record.date, record.position) == 0) record.position else db.sets().next(record.date)
                db.sets().insert(Rules.validate(record.copy(position = position)))
                added++
            }
        }
        added
    }
}
