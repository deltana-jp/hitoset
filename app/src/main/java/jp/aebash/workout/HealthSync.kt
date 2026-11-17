package jp.aebash.workout

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.ExerciseSegment
import androidx.health.connect.client.records.metadata.Metadata
import androidx.annotation.StringRes
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import org.json.JSONArray
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.*
import java.util.UUID

// Deliberately not part of JSON backup. No foreign key: deleted rows retain a retryable tombstone.
@Entity(tableName = "health_links")
data class HealthLink(
    @PrimaryKey val setId: String,
    val clientId: String = "hitoset-" + UUID.randomUUID(),
    val start: String = "",
    val end: String = "",
    val version: Long = 0,
    val attempted: Boolean = false,
    val deleted: Boolean = false,
    val sentSnapshot: String = "",
    val recordId: String = ""
)
@Dao interface HealthDao {
    @Query("SELECT * FROM health_links") fun observe(): Flow<List<HealthLink>>
    @Query("SELECT * FROM health_links WHERE setId = :id") suspend fun find(id: String): HealthLink?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(link: HealthLink)
    @Query("DELETE FROM health_links WHERE setId = :id") suspend fun remove(id: String)
}
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS health_links (setId TEXT NOT NULL, clientId TEXT NOT NULL, start TEXT NOT NULL, end TEXT NOT NULL, version INTEGER NOT NULL, attempted INTEGER NOT NULL, deleted INTEGER NOT NULL, sentSnapshot TEXT NOT NULL, recordId TEXT NOT NULL, PRIMARY KEY(setId))")
    }
}
object HealthMapping {
    fun times(row: SetRecord, start: String, end: String, now: Instant = Instant.now()): Pair<OffsetDateTime, OffsetDateTime> {
        val a = OffsetDateTime.parse(start); val b = OffsetDateTime.parse(end)
        need(a.toLocalDate().toString() == row.date, R.string.err_hc_start_date)
        val duration = Duration.between(a.toInstant(), b.toInstant())
        need(!duration.isNegative && !duration.isZero && duration <= Duration.ofDays(1), R.string.err_hc_duration)
        need(a.nano == 0 && b.nano == 0, R.string.err_hc_whole_seconds)
        need(!b.toInstant().isAfter(now), R.string.err_hc_future)
        need(row.seconds == null || duration.seconds == row.seconds.toLong(), R.string.err_hc_match_seconds)
        return a to b
    }
    // Compare the transmitted payload, excluding transport identity/version and local-only fields.
    // An edit that makes the saved times invalid cannot count as successfully sent.
    fun snapshot(row: SetRecord, link: HealthLink, lang: Lang): String = runCatching {
        val record = record(row, link, lang)
        JSONArray(listOf(record.startTime.toString(), record.startZoneOffset.toString(),
            record.endTime.toString(), record.endZoneOffset.toString(), record.exerciseType, record.title,
            JSONArray(record.segments.map { segment -> JSONArray(listOf(segment.segmentType, segment.repetitions)) }))).toString()
    }.getOrDefault("")
    @StringRes fun sessionLabel(row: SetRecord) = when (row.exerciseId) {
        "walking", "pool-walking" -> R.string.hc_type_walking
        "bike" -> R.string.hc_type_biking
        "treadmill", "breaststroke" -> R.string.hc_type_other
        else -> if (customCardio(row)) R.string.hc_type_other else R.string.hc_type_strength
    }
    // The title is written in the UI language at send time. 1.1.0 always wrote the Japanese form.
    fun title(row: SetRecord, lang: Lang): String = Exercises.get(row.exerciseId).name(lang).let {
        if (lang == Lang.JA) "$it（1セット）" else "$it (1 set)"
    }
    fun sessionType(row: SetRecord) = when(row.exerciseId) {
        "walking", "pool-walking" -> ExerciseSessionRecord.EXERCISE_TYPE_WALKING
        "treadmill" -> ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT
        "bike" -> ExerciseSessionRecord.EXERCISE_TYPE_BIKING
        "breaststroke" -> ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT
        else -> if (customCardio(row)) ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT else ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING
    }
    // A user's own cardio exercise says nothing about its activity; never call it strength training.
    private fun customCardio(row: SetRecord) = Exercises.find(row.exerciseId)?.let { it.custom && it.kind == "cardio" } == true
    // Only exact dictionary matches. Unsupported/ambiguous exercises retain their title, not a guessed segment.
    fun segmentType(row: SetRecord): Int? = when(row.exerciseId) {
        "bench-press" -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_BENCH_PRESS
        "deadlift" -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_DEADLIFT
        "lat-pulldown" -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_LAT_PULL_DOWN
        "leg-press" -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_LEG_PRESS
        "leg-extension" -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_LEG_EXTENSION
        "seated-leg-curl" -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_LEG_CURL
        "barbell-squat" -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_SQUAT
        "shoulder-press" -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_SHOULDER_PRESS
        "side-raise" -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_LATERAL_RAISE
        "one-arm-dumbbell-row" -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_DUMBBELL_ROW
        "barbell-curl" -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_ARM_CURL
        "plank" -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_PLANK
        "crunch" -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_CRUNCH
        "bodyweight-squat" -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_SQUAT
        "walking" -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_WALKING
        "bike" -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_BIKING
        "breaststroke" -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_SWIMMING_BREASTSTROKE
        else -> null
    }
    fun record(row: SetRecord, link: HealthLink, lang: Lang, now: Instant = Instant.now()): ExerciseSessionRecord {
        Rules.validate(row, Exercises::find)
        val (a,b) = times(row, link.start, link.end, now)
        return ExerciseSessionRecord(startTime = a.toInstant(), startZoneOffset = a.offset,
            endTime = b.toInstant(), endZoneOffset = b.offset,
            exerciseType = sessionType(row), title = title(row, lang),
            metadata = Metadata.manualEntry(clientRecordId = link.clientId, clientRecordVersion = link.version),
            segments = segmentType(row)?.let { listOf(ExerciseSegment(a.toInstant(), b.toInstant(), it,
                repetitions = if (row.perSide) 0 else row.reps ?: 0)) } ?: emptyList())
    }
    // Switching the UI language alone must not turn a sent record into "changed": accept the title in any language.
    fun isSent(row: SetRecord, link: HealthLink) = link.sentSnapshot.isNotEmpty() &&
        Lang.entries.any { link.sentSnapshot == snapshot(row, link, it) }
    fun status(row: SetRecord?, link: HealthLink?): HealthStatus = when {
        link == null -> HealthStatus.NO_TIME
        link.deleted -> HealthStatus.DELETE_PENDING
        row != null && isSent(row, link) -> HealthStatus.SENT
        link.attempted -> HealthStatus.RETRY_PENDING
        else -> HealthStatus.UNSENT
    }
}
enum class HealthStatus(@param:StringRes val label: Int) {
    NO_TIME(R.string.hc_status_no_time), DELETE_PENDING(R.string.hc_status_delete_pending), SENT(R.string.hc_status_sent),
    RETRY_PENDING(R.string.hc_status_retry_pending), UNSENT(R.string.hc_status_unsent)
}
interface HealthWriter {
    suspend fun permitted(): Boolean
    suspend fun upsert(record: ExerciseSessionRecord): String
    suspend fun delete(clientId: String)
}
class AndroidHealthWriter(private val context: Context) : HealthWriter {
    companion object { val permissions = setOf(HealthPermission.getWritePermission(ExerciseSessionRecord::class)) }
    fun availability() = HealthConnectClient.getSdkStatus(context)
    private fun client(): HealthConnectClient {
        ensure(availability() == HealthConnectClient.SDK_AVAILABLE, R.string.err_hc_unavailable)
        return HealthConnectClient.getOrCreate(context)
    }
    override suspend fun permitted() = client().permissionController.getGrantedPermissions().containsAll(permissions)
    override suspend fun upsert(record: ExerciseSessionRecord) = client().insertRecords(listOf(record)).recordIdsList.single()
    override suspend fun delete(clientId: String) = client().deleteRecords(ExerciseSessionRecord::class, emptyList(), listOf(clientId))
}
class HealthSync(private val db: WorkoutDb, private val writer: HealthWriter, private val lang: () -> Lang = { Lang.current() }) {
    // All explicit sync operations in one ViewModel are serialized. Local edits are transactionally rechecked after IO.
    private val mutex = Mutex()
    val changes = db.health().observe()
    suspend fun setTimes(id: String, start: String, end: String) = mutex.withLock {
        db.withTransaction {
            val row = needNotNull(db.sets().find(id), R.string.err_no_record)
            HealthMapping.times(row,start,end)
            val old = db.health().find(id) ?: HealthLink(id)
            need(!old.deleted, R.string.err_hc_apply_delete_first)
            db.health().put(old.copy(start = start, end = end))
        }
    }
    suspend fun send(id: String) = mutex.withLock {
        ensure(writer.permitted(), R.string.err_hc_no_permission)
        val (row, pending) = db.withTransaction {
            val row = needNotNull(db.sets().find(id), R.string.err_no_record)
            val old = needNotNull(db.health().find(id), R.string.err_hc_set_times)
            need(!old.deleted, R.string.err_hc_apply_delete_first)
            // What leaves the device is checked against the stored exercises, not only the in-memory mirror.
            Rules.validate(row, (Exercises.builtIn + db.exercises().all().map { it.toExercise() }).associateBy { it.id }::get)
            HealthMapping.record(row,old,lang())
            val next = old.copy(version = Math.addExact(old.version,1), attempted = true, sentSnapshot = "")
            db.health().put(next) // Persist identity/version BEFORE external write, including uncertain failure.
            row to next
        }
        val language = lang()
        val remoteId = writer.upsert(HealthMapping.record(row,pending,language))
        db.withTransaction {
            val current = db.health().find(id)
            if (current == pending) db.health().put(pending.copy(recordId = remoteId, sentSnapshot = HealthMapping.snapshot(row,pending,language)))
        }
    }
    // Recovery for already-absent remote records on providers that reject repeated delete.
    // Only reachable after the user checks Health Connect itself and confirms absence.
    suspend fun forgetDeleted(id: String) = mutex.withLock {
        db.withTransaction {
            val link = requireNotNull(db.health().find(id))
            need(link.deleted, R.string.err_hc_forget_not_deleted)
            db.health().remove(id)
        }
    }
    suspend fun remove(id: String) = mutex.withLock {
        val old = db.health().find(id) ?: return@withLock
        if (old.attempted) {
            db.health().put(old.copy(deleted = true))
            ensure(writer.permitted(), R.string.err_hc_delete_permission)
            writer.delete(old.clientId)
        }
        db.health().remove(id)
    }
}
