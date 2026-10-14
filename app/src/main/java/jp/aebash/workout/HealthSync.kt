package jp.aebash.workout

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.ExerciseSegment
import androidx.health.connect.client.records.metadata.Metadata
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
        require(a.toLocalDate().toString() == row.date) { "開始日は記録の実施日に合わせてください" }
        val duration = Duration.between(a.toInstant(), b.toInstant())
        require(!duration.isNegative && !duration.isZero && duration <= Duration.ofDays(1)) { "終了は開始より後、24時間以内にしてください" }
        require(a.nano == 0 && b.nano == 0) { "時刻は秒単位で入力してください" }
        require(!b.toInstant().isAfter(now)) { "未来の運動は送信できません" }
        require(row.seconds == null || duration.seconds == row.seconds.toLong()) { "開始・終了の差を記録の秒数に合わせてください（休憩を含めません）" }
        return a to b
    }
    // Compare the transmitted payload, excluding transport identity/version and local-only fields.
    // An edit that makes the saved times invalid cannot count as successfully sent.
    fun snapshot(row: SetRecord, link: HealthLink): String = runCatching {
        val record = record(row, link)
        JSONArray(listOf(record.startTime.toString(), record.startZoneOffset.toString(),
            record.endTime.toString(), record.endZoneOffset.toString(), record.exerciseType, record.title,
            JSONArray(record.segments.map { segment -> JSONArray(listOf(segment.segmentType, segment.repetitions)) }))).toString()
    }.getOrDefault("")
    fun sessionLabel(row: SetRecord) = when (row.exerciseId) {
        "walking", "pool-walking" -> "ウォーキング"
        "bike" -> "サイクリング（屋内外未指定）"
        "treadmill", "breaststroke" -> "その他の運動（走行/歩行・屋内外を推測しません）"
        else -> "筋力トレーニング"
    }
    fun sessionType(row: SetRecord) = when(row.exerciseId) {
        "walking", "pool-walking" -> ExerciseSessionRecord.EXERCISE_TYPE_WALKING
        "treadmill" -> ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT
        "bike" -> ExerciseSessionRecord.EXERCISE_TYPE_BIKING
        "breaststroke" -> ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT
        else -> ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING
    }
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
    fun record(row: SetRecord, link: HealthLink, now: Instant = Instant.now()): ExerciseSessionRecord {
        Rules.validate(row)
        val (a,b) = times(row, link.start, link.end, now)
        return ExerciseSessionRecord(startTime = a.toInstant(), startZoneOffset = a.offset,
            endTime = b.toInstant(), endZoneOffset = b.offset,
            exerciseType = sessionType(row), title = Exercises.get(row.exerciseId).name + "（1セット）",
            metadata = Metadata.manualEntry(clientRecordId = link.clientId, clientRecordVersion = link.version),
            segments = segmentType(row)?.let { listOf(ExerciseSegment(a.toInstant(), b.toInstant(), it,
                repetitions = if (row.perSide) 0 else row.reps ?: 0)) } ?: emptyList())
    }
    fun isSent(row: SetRecord, link: HealthLink) = link.sentSnapshot.isNotEmpty() && link.sentSnapshot == snapshot(row, link)
    fun status(row: SetRecord?, link: HealthLink?): String = when {
        link == null -> "未送信・実時刻未設定"
        link.deleted -> "削除反映待ち（HCに残っている可能性）"
        row != null && isSent(row, link) -> "最終送信成功（HCの現在状態は未照合）"
        link.attempted -> "変更または再試行待ち（HCに旧内容が残る可能性）"
        else -> "時刻設定済み・未送信"
    }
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
        check(availability() == HealthConnectClient.SDK_AVAILABLE) { "Health Connectが未対応、未導入または更新待ちです" }
        return HealthConnectClient.getOrCreate(context)
    }
    override suspend fun permitted() = client().permissionController.getGrantedPermissions().containsAll(permissions)
    override suspend fun upsert(record: ExerciseSessionRecord) = client().insertRecords(listOf(record)).recordIdsList.single()
    override suspend fun delete(clientId: String) = client().deleteRecords(ExerciseSessionRecord::class, emptyList(), listOf(clientId))
}
class HealthSync(private val db: WorkoutDb, private val writer: HealthWriter) {
    // All explicit sync operations in one ViewModel are serialized. Local edits are transactionally rechecked after IO.
    private val mutex = Mutex()
    val changes = db.health().observe()
    suspend fun setTimes(id: String, start: String, end: String) = mutex.withLock {
        db.withTransaction {
            val row = requireNotNull(db.sets().find(id)) { "記録がありません" }
            HealthMapping.times(row,start,end)
            val old = db.health().find(id) ?: HealthLink(id)
            require(!old.deleted) { "先にHealth Connectの削除を反映してください" }
            db.health().put(old.copy(start = start, end = end))
        }
    }
    suspend fun send(id: String) = mutex.withLock {
        check(writer.permitted()) { "運動の書き込み権限がありません。ローカル記録はそのまま利用できます" }
        val (row, pending) = db.withTransaction {
            val row = requireNotNull(db.sets().find(id)) { "記録がありません" }
            val old = requireNotNull(db.health().find(id)) { "実際の開始・終了時刻を設定してください" }
            require(!old.deleted) { "先に削除を反映してください" }
            HealthMapping.record(row,old)
            val next = old.copy(version = Math.addExact(old.version,1), attempted = true, sentSnapshot = "")
            db.health().put(next) // Persist identity/version BEFORE external write, including uncertain failure.
            row to next
        }
        val remoteId = writer.upsert(HealthMapping.record(row,pending))
        db.withTransaction {
            val current = db.health().find(id)
            if (current == pending) db.health().put(pending.copy(recordId = remoteId, sentSnapshot = HealthMapping.snapshot(row,pending)))
        }
    }
    // Recovery for already-absent remote records on providers that reject repeated delete.
    // Only reachable after the user checks Health Connect itself and confirms absence.
    suspend fun forgetDeleted(id: String) = mutex.withLock {
        db.withTransaction {
            val link = requireNotNull(db.health().find(id))
            require(link.deleted) { "削除待ち以外の対応情報は解除できません" }
            db.health().remove(id)
        }
    }
    suspend fun remove(id: String) = mutex.withLock {
        val old = db.health().find(id) ?: return@withLock
        if (old.attempted) {
            db.health().put(old.copy(deleted = true))
            check(writer.permitted()) { "削除には運動の書き込み権限が必要です。削除待ちを保持しました" }
            writer.delete(old.clientId)
        }
        db.health().remove(id)
    }
}
