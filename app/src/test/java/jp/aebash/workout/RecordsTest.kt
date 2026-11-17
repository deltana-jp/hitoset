package jp.aebash.workout

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class RecordsTest {
    private lateinit var db: WorkoutDb
    private lateinit var records: Records
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private fun sample(date: String = "2026-10-06", position: Long = 0) = SetRecord(UUID.randomUUID().toString(), date, "bench-press", position, 22500, 10, null, false, false)
    @Before fun setup() { db = Room.inMemoryDatabaseBuilder(context, WorkoutDb::class.java).allowMainThreadQueries().build(); records = Records(db) }
    @After fun close() { db.close() }
    @Test fun decimalWeightExact() { assertEquals(22500L, Rules.grams("22.5")); assertEquals(1001L, Rules.grams("1.001")) }
    @Test fun invalidWeightRejected() { listOf("NaN", "-1", "0", "1.0001", "2001", "1e3").forEach { assertThrows(Exception::class.java) { Rules.grams(it) } } }
    @Test fun decimalRepsRejected() { assertThrows(IllegalArgumentException::class.java) { Rules.positiveInt("1.5", 10000, R.string.reps_label) } }
    @Test fun dateBoundaryAndLeap() { assertEquals("2024-02-29", Rules.date("2024-02-29")); assertThrows(Exception::class.java) { Rules.date("2026-02-29") } }
    @Test fun seedKindsAndIds() { assertEquals(26, Exercises.all.size); assertEquals(26, Exercises.all.map { it.id }.distinct().size) }
    @Test fun theKindDecidesWhetherAWeightIsNeeded() = runBlocking {
        assertThrows(Exception::class.java) { runBlocking { records.save(sample().copy(weightGrams = null), false) } }
        val plain = sample().copy(exerciseId = "push-up", weightGrams = null)
        val loaded = sample().copy(exerciseId = "push-up", weightGrams = 10000)
        records.save(plain, false); records.save(loaded, false)
        assertEquals(setOf(null, 10000L), records.all().map { it.weightGrams }.toSet())
    }
    @Test fun sameDraftRepeatedOnce() = runBlocking { val s = sample(); repeat(10) { records.save(s, false) }; assertEquals(1, records.all().size) }
    @Test fun changedReplayedDraftIsNotSilentlyDropped() = runBlocking {
        val original = sample(); records.save(original, false)
        assertThrows(Exception::class.java) { runBlocking { records.save(original.copy(reps = 12), false) } }
        assertEquals(listOf(original), records.all())
    }
    @Test fun orderAndIndependentIds() = runBlocking {
        repeat(3) { records.save(sample(), false) }; assertEquals(listOf(0L, 1L, 2L), records.all().map { it.position })
    }
    @Test fun editPreservesIdAndOrder() = runBlocking {
        val s = sample(); records.save(s, false); records.save(sample(), false); records.save(s.copy(reps = 8), true)
        assertEquals(s.id, records.all().first().id); assertEquals(8, records.all().first().reps)
    }
    @Test fun moveDateAppends() = runBlocking {
        val a = sample(); val b = sample("2026-10-05"); records.save(a, false); records.save(b, false)
        records.save(a.copy(date = "2026-10-05"), true)
        assertEquals(listOf(b, a.copy(date = "2026-10-05", position = 1)), records.all())
    }
    @Test fun deleteSingleOnly() = runBlocking {
        val a = sample(); val b = sample(); records.save(a, false); records.save(b, false); records.delete(a.id); assertEquals(listOf(b.copy(position = 1)), records.all())
    }
    @Test fun invalidSavePreservesExisting() = runBlocking {
        val a = sample(); records.save(a, false)
        assertThrows(Exception::class.java) { runBlocking { records.save(a.copy(reps = 0), true) } }
        assertEquals(10, records.all().single().reps)
    }
    @Test fun missingEditDoesNotInsert() { assertThrows(Exception::class.java) { runBlocking { records.save(sample(), true) } } }
    @Test fun backupRoundTrip() = runBlocking {
        records.save(sample(), false)
        records.save(sample().copy(exerciseId = "plank", weightGrams = null, reps = null, seconds = 45), false)
        val original = records.all(); val decoded = decodeSets(Backup.encode(original)); assertEquals(original, decoded)
    }
    @Test fun restoreTwiceNoDuplicates() = runBlocking {
        val backup = listOf(sample(position = 0), sample(position = 1))
        assertEquals(2, records.restore(backup)); assertEquals(0, records.restore(backup)); assertEquals(2, records.all().size)
    }
    @Test fun importConflictRollsBackEarlierInsert() = runBlocking {
        val a = sample(position = 1); records.save(a, false)
        val incoming = listOf(sample(position = 0), a.copy(reps = 7))
        assertThrows(Exception::class.java) { runBlocking { records.restore(incoming) } }
        assertEquals(1, records.all().size); assertEquals(10, records.all().single().reps)
    }
    @Test fun corruptImportDoesNotChangeDatabase() = runBlocking {
        records.save(sample(), false)
        assertThrows(Exception::class.java) { decodeSets("{bad json") }; assertEquals(1, records.all().size)
    }
    @Test fun wrongVersionRejected() { assertThrows(Exception::class.java) { decodeSets("{\"format\":\"hitoset\",\"version\":2,\"sets\":[]}") } }
    @Test fun numericStringAndFractionRejected() {
        val json = Backup.encode(listOf(sample()))
        listOf(json.replace("22500", "\"22500\""), json.replace("22500", "22500.5")).forEach {
            assertThrows(Exception::class.java) { decodeSets(it) }
        }
    }
    @Test fun duplicateIdsRejected() { val a = sample(); assertThrows(Exception::class.java) { decodeSets(Backup.encode(listOf(a, a))) } }
    @Test fun oversizedImportRejected() { assertThrows(Exception::class.java) { Backup.read(ByteArray(Backup.MAX_BYTES + 1).inputStream()) } }
    @Test fun restoreIntoFreshDbKeepsMeaningAndOrder() = runBlocking {
        val source = listOf(sample(position = 2), sample(position = 6).copy(exerciseId = "push-up", weightGrams = null))
        val restored = decodeSets(Backup.encode(source))
        records.restore(restored)
        assertEquals(source.map { it.id }, records.all().map { it.id })
        assertEquals(source, records.all())
    }
    @Test fun restoreDeletedMiddleKeepsOrder() = runBlocking {
        repeat(3) { records.save(sample(), false) }
        val original = records.all()
        records.delete(original[1].id)
        records.restore(decodeSets(Backup.encode(original)))
        assertEquals(original, records.all())
    }
    @Test fun restorePositionCollisionAppends() = runBlocking {
        records.save(sample(), false)
        val incoming = sample()
        records.restore(listOf(incoming))
        assertEquals(listOf(0L, 1L), records.all().map { it.position })
        assertEquals(incoming.id, records.all().last().id)
    }
    @Test fun restartKeepsSavedRows() = runBlocking {
        val name = "restart-${UUID.randomUUID()}.db"
        val fileDb = Room.databaseBuilder(context, WorkoutDb::class.java, name).allowMainThreadQueries().build()
        val a = sample(); Records(fileDb).save(a, false); fileDb.close()
        val reopened = Room.databaseBuilder(context, WorkoutDb::class.java, name).allowMainThreadQueries().build()
        assertEquals(a, Records(reopened).all().single()); reopened.close(); context.deleteDatabase(name); Unit
    }
    @Test fun databaseWriteFailureKeepsEarlierRecords() = runBlocking {
        val original = sample(); records.save(original, false)
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_write BEFORE INSERT ON sets BEGIN SELECT RAISE(ABORT, 'simulated write failure'); END")
        assertThrows(Exception::class.java) { runBlocking { records.save(sample(), false) } }
        assertEquals(listOf(original), records.all())
    }
}
