package jp.aebash.workout

import android.content.Context
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset

/** Real Room, transactions and migration; fake only the external Health Connect boundary. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35])
class HealthSyncTest {
    private lateinit var db: WorkoutDb
    private lateinit var records: Records
    private lateinit var writer: FakeWriter
    private lateinit var sync: HealthSync
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val row = SetRecord("00000000-0000-0000-0000-000000000001", "2025-01-02", "bench-press", 0,
        "kg", 22500, 8, null, false, true)
    private val start = "2025-01-02T10:00:00+09:00"
    private val end = "2025-01-02T10:00:45+09:00"
    private val now = Instant.parse("2025-01-03T00:00:00Z")

    private class FakeWriter : HealthWriter {
        var allowed = true
        var failureAfterUpsert: Throwable? = null
        var failureAfterDelete: Throwable? = null
        var duringUpsert: (suspend () -> Unit)? = null
        val writes = mutableListOf<ExerciseSessionRecord>()
        val deletes = mutableListOf<String>()
        val remote = mutableMapOf<String, ExerciseSessionRecord>()
        override suspend fun permitted() = allowed
        override suspend fun upsert(record: ExerciseSessionRecord): String {
            val id = requireNotNull(record.metadata.clientRecordId)
            writes += record
            // Models only the documented client-ID upsert boundary, not the HC SDK itself.
            val old = remote[id]
            if (old == null || old.metadata.clientRecordVersion < record.metadata.clientRecordVersion) remote[id] = record
            duringUpsert?.invoke()
            failureAfterUpsert?.let { throw it }
            return "remote-$id"
        }
        override suspend fun delete(clientId: String) {
            deletes += clientId
            remote.remove(clientId)
            failureAfterDelete?.let { throw it }
        }
    }

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, WorkoutDb::class.java).allowMainThreadQueries().build()
        records = Records(db)
        writer = FakeWriter()
        sync = HealthSync(db, writer)
    }
    @After fun close() { db.close() }
    private suspend fun prepare() {
        records.save(row, false)
        sync.setTimes(row.id, start, end)
    }
    private suspend fun link() = requireNotNull(db.health().find(row.id))
    private suspend fun fails(type: Class<out Throwable>, action: suspend () -> Unit) {
        try { action() } catch (e: Throwable) {
            assertTrue("Expected ${type.simpleName}, got ${e.javaClass.simpleName}", type.isInstance(e))
            return
        }
        fail("Expected ${type.simpleName}")
    }

    @Test fun migrationFromActualV1ShapePreservesEveryOldValueAndAddsEmptyLinks() = runBlocking {
        val name = "hc-migration-test.db"
        // Literal published v1 schema and identity hash, not the current generated schema.
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
            old.execSQL("CREATE TABLE sets (id TEXT NOT NULL, date TEXT NOT NULL, exerciseId TEXT NOT NULL, position INTEGER NOT NULL, weightMode TEXT NOT NULL, weightGrams INTEGER, reps INTEGER, seconds INTEGER, perSide INTEGER NOT NULL, warmup INTEGER NOT NULL, PRIMARY KEY(id))")
            old.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            old.execSQL("INSERT INTO room_master_table VALUES (42, '9ae9e6047d6dd0c007efb3ade34632ea')")
            old.execSQL("INSERT INTO sets VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", arrayOf<Any?>(row.id, row.date, row.exerciseId, 4L, "kg", 22500L, 8, null, 1, 1))
            old.execSQL("INSERT INTO sets VALUES ('00000000-0000-0000-0000-000000000002', '2025-01-01', 'plank', 7, 'unknown', NULL, NULL, 45, 0, 0)")
            old.version = 1
        }
        val upgraded = Room.databaseBuilder(context, WorkoutDb::class.java, name).addMigrations(MIGRATION_1_2, MIGRATION_2_3).allowMainThreadQueries().build()
        try {
            assertEquals(listOf(row.copy(position = 4, perSide = true),
                SetRecord("00000000-0000-0000-0000-000000000002", "2025-01-01", "plank", 7, "unknown", null, null, 45, false, false)), upgraded.sets().all())
            assertNull(upgraded.health().find(row.id))
            assertEquals(3, upgraded.openHelper.writableDatabase.version)
            val fresh = HealthLink(row.id, clientId = "new-migration-client")
            upgraded.health().put(fresh)
            assertEquals(fresh, upgraded.health().find(row.id))
        } finally { upgraded.close(); context.deleteDatabase(name) }
    }

    @Test fun oldJsonRestoresValuesWithoutImportingForeignHealthIdentity() = runBlocking {
        val oldJson = """{"format":"hitoset","version":1,"sets":[{"id":"00000000-0000-0000-0000-000000000001","date":"2025-01-02","exerciseId":"bench-press","position":0,"weightMode":"kg","weightGrams":22500,"reps":8,"seconds":null,"perSide":false,"warmup":true}]}"""
        assertEquals(1, records.restore(decodeSets(oldJson)))
        assertEquals(listOf(row), records.all())
        assertNull(db.health().find(row.id))
        // Unknown extra data in another device's JSON cannot seed HC tracking.
        val foreign = oldJson.dropLast(1) + """, "health_links":[{"setId":"${row.id}","clientId":"foreign-client","recordId":"foreign-record"}]}"""
        assertEquals(0, records.restore(decodeSets(foreign)))
        sync.setTimes(row.id, start, end)
        assertNotEquals("foreign-client", link().clientId)
        assertEquals("", link().recordId)
        sync.send(row.id)
        val exported = Backup.encode(records.all())
        assertFalse(exported.contains(link().clientId))
        assertFalse(exported.contains(link().recordId))
        assertFalse(exported.contains("health_links"))
    }

    @Test fun deniedPermissionDoesNotAttemptWriteOrAlterLocalRecord() = runBlocking {
        prepare()
        val before = link()
        writer.allowed = false // Also represents a permission dialog declined by the user.
        fails(IllegalStateException::class.java) { sync.send(row.id) }
        assertEquals(before, link())
        assertEquals(listOf(row), records.all())
        assertTrue(writer.writes.isEmpty())
        writer.allowed = true
        sync.send(row.id)
        assertEquals(before.clientId, writer.writes.single().metadata.clientRecordId)
        assertEquals(1L, writer.writes.single().metadata.clientRecordVersion)
    }

    @Test fun acceptedRemoteWriteWithLostReplyRetriesSameIdentityAtHigherVersion() = runBlocking {
        prepare()
        val id = link().clientId
        writer.failureAfterUpsert = IOException("response lost after acceptance")
        fails(IOException::class.java) { sync.send(row.id) }
        assertEquals(1, writer.remote.size)
        assertTrue(link().attempted)
        assertEquals(1L, link().version)
        assertEquals("", link().sentSnapshot)
        assertEquals(listOf(row), records.all())
        writer.failureAfterUpsert = null
        // Reconstruct orchestration to prove retry identity comes from Room, not its memory.
        HealthSync(db, writer).send(row.id)
        assertEquals(listOf(id, id), writer.writes.map { it.metadata.clientRecordId })
        assertEquals(listOf(1L, 2L), writer.writes.map { it.metadata.clientRecordVersion })
        assertEquals(1, writer.remote.size)
        assertEquals("remote-$id", link().recordId)
        assertEquals(HealthStatus.SENT, HealthMapping.status(row, link()))
    }

    @Test fun coroutineCancellationAfterRemoteAcceptanceKeepsRetryIdentity() = runBlocking {
        prepare()
        val id = link().clientId
        writer.failureAfterUpsert = CancellationException("cancelled while awaiting reply")
        fails(CancellationException::class.java) { sync.send(row.id) }
        assertEquals(id, link().clientId)
        assertTrue(link().attempted)
        assertEquals("", link().sentSnapshot)
        writer.failureAfterUpsert = null
        sync.send(row.id)
        assertEquals(listOf(1L, 2L), writer.writes.map { it.metadata.clientRecordVersion })
        assertEquals(1, writer.remote.size)
        assertEquals(listOf(row), records.all())
    }

    @Test fun uncertainWriteIdentitySurvivesClosingAndReopeningFileDatabase() = runBlocking {
        val name = "hc-uncertain-restart.db"
        var persistent = Room.databaseBuilder(context, WorkoutDb::class.java, name).allowMainThreadQueries().build()
        try {
            Records(persistent).save(row, false)
            val first = HealthSync(persistent, writer)
            first.setTimes(row.id, start, end)
            val identity = requireNotNull(persistent.health().find(row.id)).clientId
            writer.failureAfterUpsert = IOException("lost reply before application restart")
            fails(IOException::class.java) { first.send(row.id) }
            persistent.close()
            persistent = Room.databaseBuilder(context, WorkoutDb::class.java, name).allowMainThreadQueries().build()
            val restoredLink = requireNotNull(persistent.health().find(row.id))
            assertEquals(identity, restoredLink.clientId)
            assertTrue(restoredLink.attempted)
            assertEquals(1L, restoredLink.version)
            assertEquals("", restoredLink.sentSnapshot)
            assertEquals(listOf(row), Records(persistent).all())
            writer.failureAfterUpsert = null
            HealthSync(persistent, writer).send(row.id)
            assertEquals(listOf(identity, identity), writer.writes.map { it.metadata.clientRecordId })
            assertEquals(listOf(1L, 2L), writer.writes.map { it.metadata.clientRecordVersion })
            assertEquals(1, writer.remote.size)
        } finally { persistent.close(); context.deleteDatabase(name) }
    }

    @Test fun localEditMarksPreviouslySentRecordDirtyAndManualResendUsesSameIdentity() = runBlocking {
        prepare(); sync.send(row.id)
        val sent = link()
        val edited = row.copy(reps = 12, weightGrams = 25000)
        records.save(edited, true)
        assertEquals(1, writer.writes.size) // No implicit health write when editing locally.
        assertEquals(HealthStatus.RETRY_PENDING, HealthMapping.status(edited, link()))
        sync.send(row.id)
        assertEquals(sent.clientId, link().clientId)
        assertEquals(2L, link().version)
        assertEquals(12, writer.writes.last().segments.single().repetitions)
        assertEquals(HealthStatus.SENT, HealthMapping.status(edited, link()))
    }

    @Test fun localOnlyEditsKeepSentStatusWithoutAnotherHealthWrite() = runBlocking {
        prepare(); sync.send(row.id)
        val sent = link()
        val edited = row.copy(weightMode = "unknown", weightGrams = null, warmup = false, position = 9)
        records.save(edited, true)
        assertEquals(HealthStatus.SENT, HealthMapping.status(edited, link()))
        assertEquals(sent, link())
        assertEquals(1, writer.writes.size)
    }

    @Test fun omittedRepetitionsStaySentButTitleAndSentRepetitionsBecomeDirty() = runBlocking {
        val unsupported = row.copy(exerciseId = "incline-dumbbell-curl")
        records.save(unsupported, false); sync.setTimes(row.id, start, end); sync.send(row.id)
        assertEquals(HealthStatus.SENT, HealthMapping.status(unsupported.copy(reps = 12, perSide = true), link()))
        assertEquals(HealthStatus.RETRY_PENDING, HealthMapping.status(row, link()))
        records.save(row.copy(perSide = true), true); sync.send(row.id)
        assertEquals(HealthStatus.SENT, HealthMapping.status(row.copy(perSide = true, reps = 12), link()))
        assertEquals(HealthStatus.RETRY_PENDING, HealthMapping.status(row, link()))
    }

    @Test fun equivalentTimeNotationStaysSentButChangedOffsetOrInvalidDateDoesNot() = runBlocking {
        prepare(); sync.send(row.id)
        val sent = link()
        assertEquals(HealthStatus.SENT, HealthMapping.status(row, sent.copy(start = "2025-01-02T10:00+09:00")))
        assertEquals(HealthStatus.RETRY_PENDING, HealthMapping.status(row, sent.copy(start = "2025-01-02T01:00:00Z", end = "2025-01-02T01:00:45Z")))
        assertEquals(HealthStatus.RETRY_PENDING, HealthMapping.status(row.copy(date = "2025-01-03"), sent))
        assertNotEquals(HealthStatus.SENT, HealthMapping.status(row.copy(date = "2025-01-03"), sent.copy(sentSnapshot = "")))
    }

    @Test fun editDuringExternalWriteCannotMarkNewValuesAsSent() = runBlocking {
        prepare()
        val edited = row.copy(reps = 11)
        writer.duringUpsert = { records.save(edited, true) }
        sync.send(row.id)
        assertEquals(8, writer.writes.single().segments.single().repetitions)
        assertEquals(listOf(edited), records.all())
        assertEquals(HealthStatus.RETRY_PENDING, HealthMapping.status(edited, link()))
    }

    @Test fun editingActualTimesMarksDirtyWithoutImplicitExternalWrite() = runBlocking {
        prepare(); sync.send(row.id)
        val id = link().clientId
        sync.setTimes(row.id, "2025-01-02T11:00:00+09:00", "2025-01-02T11:00:45+09:00")
        assertEquals(HealthStatus.RETRY_PENDING, HealthMapping.status(row, link()))
        assertEquals(1, writer.writes.size)
        sync.send(row.id)
        assertEquals(id, writer.writes.last().metadata.clientRecordId)
        assertEquals(Instant.parse("2025-01-02T02:00:00Z"), writer.writes.last().startTime)
        assertEquals(2L, writer.writes.last().metadata.clientRecordVersion)
    }

    @Test fun localDeleteKeepsTombstoneUntilRemoteDeletionRetrySucceeds() = runBlocking {
        prepare(); sync.send(row.id)
        val id = link().clientId
        records.delete(row.id)
        assertTrue(records.all().isEmpty())
        assertTrue(link().deleted)
        assertEquals(1, writer.remote.size)
        writer.failureAfterDelete = IOException("delete reply lost")
        fails(IOException::class.java) { sync.remove(row.id) }
        assertTrue(link().deleted)
        assertEquals(id, link().clientId)
        assertTrue(writer.remote.isEmpty())
        writer.failureAfterDelete = null
        HealthSync(db, writer).remove(row.id)
        assertNull(db.health().find(row.id))
        assertEquals(listOf(id, id), writer.deletes)
        assertTrue(records.all().isEmpty())
    }

    @Test fun permissionRevocationPreservesLocalDeletionTombstone() = runBlocking {
        prepare(); sync.send(row.id); records.delete(row.id)
        val before = link()
        writer.allowed = false
        fails(IllegalStateException::class.java) { sync.remove(row.id) }
        assertEquals(before, link())
        assertTrue(writer.deletes.isEmpty())
        writer.allowed = true
        sync.remove(row.id)
        assertNull(db.health().find(row.id))
    }

    @Test fun explicitHealthDeleteWithDeniedPermissionPersistsDeletionIntent() = runBlocking {
        prepare(); sync.send(row.id)
        val id = link().clientId
        writer.allowed = false
        fails(IllegalStateException::class.java) { sync.remove(row.id) }
        assertTrue("A denied explicit HC deletion must remain retryable as a deletion", link().deleted)
        assertEquals(id, link().clientId)
        assertEquals(listOf(row), records.all())
        assertTrue(writer.deletes.isEmpty())
        writer.allowed = true
        sync.remove(row.id)
        assertNull(db.health().find(row.id))
        assertEquals(listOf(row), records.all())
    }

    @Test fun neverAttemptedLocalDeletionNeedsNoHealthPermissionOrRemoteCall() = runBlocking {
        prepare(); writer.allowed = false
        records.delete(row.id)
        assertNull(db.health().find(row.id))
        sync.remove(row.id)
        assertTrue(writer.writes.isEmpty())
        assertTrue(writer.deletes.isEmpty())
        assertTrue(records.all().isEmpty())
    }

    @Test fun deletionDuringSendRetainsTombstoneRatherThanSuccess() = runBlocking {
        prepare()
        writer.duringUpsert = { records.delete(row.id) }
        sync.send(row.id)
        assertTrue(records.all().isEmpty())
        assertTrue(link().deleted)
        assertEquals("", link().sentSnapshot)
        assertEquals(HealthStatus.DELETE_PENDING, HealthMapping.status(null, link()))
        sync.remove(row.id)
        assertTrue(writer.remote.isEmpty())
    }

    @Test fun offsetTimestampsAreMappedToExactInstantsWithoutInventedWeightOrDoubleReps() {
        val link = HealthLink(row.id, clientId = "test-client", start = start, end = end, version = 7)
        val record = HealthMapping.record(row, link, Lang.JA, now)
        assertEquals(Instant.parse("2025-01-02T01:00:00Z"), record.startTime)
        assertEquals(Instant.parse("2025-01-02T01:00:45Z"), record.endTime)
        assertEquals(ZoneOffset.ofHours(9), record.startZoneOffset)
        assertEquals(ZoneOffset.ofHours(9), record.endZoneOffset)
        assertEquals("test-client", record.metadata.clientRecordId)
        assertEquals(7L, record.metadata.clientRecordVersion)
        assertEquals(8, record.segments.single().repetitions)
        assertEquals(0, HealthMapping.record(row.copy(perSide = true), link, Lang.JA, now).segments.single().repetitions)
        assertTrue(HealthMapping.record(row.copy(exerciseId = "incline-dumbbell-curl"), link, Lang.JA, now).segments.isEmpty())
    }

    @Test fun titleFollowsLanguageAndSwitchingLanguageKeepsSentStatus() {
        val link = HealthLink(row.id, clientId = "test-client", start = start, end = end, version = 1)
        assertEquals("ベンチプレス（1セット）", HealthMapping.record(row, link, Lang.JA, now).title)
        assertEquals("Bench press (1 set)", HealthMapping.record(row, link, Lang.EN, now).title)
        // A record sent in either language stays "sent" after the UI language changes.
        for (lang in Lang.entries) {
            val sent = link.copy(attempted = true, sentSnapshot = HealthMapping.snapshot(row, link, lang))
            assertEquals(HealthStatus.SENT, HealthMapping.status(row, sent))
            assertEquals(HealthStatus.RETRY_PENDING, HealthMapping.status(row.copy(exerciseId = "deadlift"), sent))
        }
    }

    @Test fun sendUsesTheConfiguredLanguageForTheTitle() = runBlocking {
        prepare()
        HealthSync(db, writer) { Lang.EN }.send(row.id)
        assertEquals("Bench press (1 set)", writer.writes.last().title)
        assertEquals(HealthStatus.SENT, HealthMapping.status(row, link()))
    }

    @Test fun timedRecordDurationUsesInstantDifferenceAcrossOffsetChanges() {
        val timed = row.copy(exerciseId = "plank", weightMode = "unknown", weightGrams = null, reps = null, seconds = 45)
        val link = HealthLink(row.id, start = "2025-01-02T01:00:00+01:00", end = "2025-01-02T02:00:45+02:00")
        val result = HealthMapping.record(timed, link, Lang.JA, now)
        assertEquals(Instant.parse("2025-01-02T00:00:00Z"), result.startTime)
        assertEquals(Instant.parse("2025-01-02T00:00:45Z"), result.endTime)
        assertEquals(ZoneOffset.ofHours(1), result.startZoneOffset)
        assertEquals(ZoneOffset.ofHours(2), result.endZoneOffset)
    }

    @Test fun futureWrongDateWrongDurationAndSubsecondTimesRejected() {
        val timed = row.copy(exerciseId = "plank", weightMode = "unknown", weightGrams = null, reps = null, seconds = 45)
        assertThrows(IllegalArgumentException::class.java) { HealthMapping.times(row, start, end, Instant.parse("2025-01-02T01:00:44Z")) }
        assertThrows(IllegalArgumentException::class.java) { HealthMapping.times(row.copy(date = "2025-01-01"), start, end, now) }
        assertThrows(IllegalArgumentException::class.java) { HealthMapping.times(timed, start, "2025-01-02T10:00:46+09:00", now) }
        assertThrows(IllegalArgumentException::class.java) { HealthMapping.times(row, start, start, now) }
        assertThrows(IllegalArgumentException::class.java) { HealthMapping.times(row, end, start, now) }
        assertThrows(IllegalArgumentException::class.java) { HealthMapping.times(row, start, "2025-01-03T10:00:01+09:00", Instant.parse("2025-01-04T00:00:00Z")) }
        assertThrows(IllegalArgumentException::class.java) { HealthMapping.times(row, "2025-01-02T10:00:00.001+09:00", end, now) }
        HealthMapping.times(timed, start, end, Instant.parse("2025-01-02T01:00:45Z")) // Exact now is allowed.
    }

    @Test fun invalidTimeEditKeepsPreviousTimesAndNeverContactsWriter() = runBlocking {
        prepare()
        val before = link()
        fails(IllegalArgumentException::class.java) { sync.setTimes(row.id, end, start) }
        assertEquals(before, link())
        assertEquals(listOf(row), records.all())
        assertTrue(writer.writes.isEmpty())
    }

    @Test fun forgetDeletedRemovesOnlyConfirmedLocalLinkWithoutRemoteOperation() = runBlocking {
        prepare(); sync.send(row.id)
        writer.allowed = false
        fails(IllegalStateException::class.java) { sync.remove(row.id) }
        assertTrue(link().deleted)
        val writesBefore = writer.writes.toList()
        val remoteBefore = writer.remote.toMap()
        sync.forgetDeleted(row.id)
        assertNull(db.health().find(row.id))
        assertEquals(listOf(row), records.all())
        assertEquals(writesBefore, writer.writes)
        assertTrue(writer.deletes.isEmpty())
        // The operation trusts explicit user confirmation; it cannot delete HC data.
        assertEquals(remoteBefore, writer.remote)
    }

    @Test fun forgetDeletedRejectsUnsentAndSuccessfullySentNonDeletedLinks() = runBlocking {
        prepare()
        val unsent = link()
        fails(IllegalArgumentException::class.java) { sync.forgetDeleted(row.id) }
        assertEquals(unsent, link())
        assertTrue(writer.writes.isEmpty())
        sync.send(row.id)
        val sent = link()
        fails(IllegalArgumentException::class.java) { sync.forgetDeleted(row.id) }
        assertEquals(sent, link())
        assertEquals(1, writer.writes.size)
        assertTrue(writer.deletes.isEmpty())
        assertEquals(listOf(row), records.all())
    }

    @Test fun forgetDeletedForMissingLinkDoesNotAlterOtherSetsOrContactHealth() = runBlocking {
        prepare()
        val before = link()
        fails(IllegalArgumentException::class.java) { sync.forgetDeleted("00000000-0000-0000-0000-000000000099") }
        assertEquals(before, link())
        assertEquals(listOf(row), records.all())
        assertTrue(writer.writes.isEmpty())
        assertTrue(writer.deletes.isEmpty())
    }
}
