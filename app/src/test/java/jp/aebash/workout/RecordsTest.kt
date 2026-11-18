package jp.aebash.workout

import java.time.LocalDate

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
    private fun sample(date: LocalDate = ymd("2026-10-06")) = SetRecord(UUID.randomUUID().toString(), date, "bench-press", 22500, 10, null, false, false)
    @Before fun setup() { db = WorkoutDb.open(context, null); records = Records(db) }
    @After fun close() { db.close() }
    @Test fun decimalWeightExact() { assertEquals(22500L, Rules.grams("22.5")); assertEquals(1001L, Rules.grams("1.001")) }
    @Test fun invalidWeightRejected() { listOf("NaN", "-1", "0", "1.0001", "2001", "1e3").forEach { assertThrows(Exception::class.java) { Rules.grams(it) } } }
    @Test fun decimalRepsRejected() { assertThrows(IllegalArgumentException::class.java) { Rules.positiveInt("1.5", 10000, R.string.reps_label) } }
    @Test fun dateBoundaryAndLeap() { assertEquals(ymd("2024-02-29"), Rules.date("2024-02-29")); assertThrows(Exception::class.java) { Rules.date("2026-02-29") } }
    @Test fun seedKindsAndIds() = runBlocking {
        assertEquals(26, Exercises.builtIn.map { it.id }.distinct().size)
        assertEquals(Exercises.builtIn, records.allExercises())
    }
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
        val added = List(3) { sample() }; added.forEach { records.save(it, false) }; assertEquals(added, records.all())
    }
    @Test fun editPreservesIdAndOrder() = runBlocking {
        val s = sample(); records.save(s, false); records.save(sample(), false); records.save(s.copy(reps = 8), true)
        assertEquals(s.id, records.all().first().id); assertEquals(8, records.all().first().reps)
    }
    @Test fun movedSetKeepsItsPlaceByWhenItWasAdded() = runBlocking {
        val a = sample(); val b = sample(ymd("2026-10-05")); records.save(a, false); records.save(b, false)
        records.save(a.copy(date = ymd("2026-10-05")), true)
        assertEquals(listOf(a.copy(date = ymd("2026-10-05")), b), records.all())
    }
    @Test fun deleteSingleOnly() = runBlocking {
        val a = sample(); val b = sample(); records.save(a, false); records.save(b, false); records.delete(a.id); assertEquals(listOf(b), records.all())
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
    @Test fun restoreReplacesEverySet() = runBlocking {
        records.save(sample(), false)
        val backup = listOf(sample(), sample())
        assertEquals(2, records.restore(backup)); assertEquals(backup, records.all())
        assertEquals(2, records.restore(backup)); assertEquals(backup, records.all())
    }
    @Test fun failedRestoreKeepsCurrentRecords() = runBlocking {
        val a = sample(); records.save(a, false)
        // The database itself refuses two sets with one id.
        val twice = sample()
        assertThrows(Exception::class.java) { runBlocking { records.restore(listOf(twice, twice)) } }
        assertEquals(listOf(a), records.all())
    }
    @Test fun corruptImportDoesNotChangeDatabase() = runBlocking {
        records.save(sample(), false)
        assertThrows(Exception::class.java) { decodeSets("{bad json") }; assertEquals(1, records.all().size)
    }
    @Test fun wrongVersionRejected() { assertThrows(Exception::class.java) { decodeSets("{\"format\":\"hitoset\",\"version\":2,\"sets\":[]}") } }
    @Test fun fractionRejected() {
        val json = Backup.encode(listOf(sample()))
        listOf(json.replace("22500", "22500.5")).forEach {
            assertThrows(Exception::class.java) { decodeSets(it) }
        }
    }
    @Test fun duplicateIdsRejected() { val a = sample(); assertThrows(Exception::class.java) { decodeSets(Backup.encode(listOf(a, a))) } }
    @Test fun oversizedImportRejected() { assertThrows(Exception::class.java) { Backup.read(ByteArray(Backup.MAX_BYTES + 1).inputStream()) } }
    @Test fun restoreIntoFreshDbKeepsMeaningAndOrder() = runBlocking {
        val source = listOf(sample(), sample().copy(exerciseId = "push-up", weightGrams = null))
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
    @Test fun restartKeepsSavedRows() = runBlocking {
        val name = "restart-${UUID.randomUUID()}.db"
        val fileDb = WorkoutDb.open(context, name)
        val a = sample(); Records(fileDb).save(a, false); fileDb.close()
        val reopened = WorkoutDb.open(context, name)
        assertEquals(a, Records(reopened).all().single()); reopened.close(); context.deleteDatabase(name); Unit
    }
    @Test fun databaseWriteFailureKeepsEarlierRecords() = runBlocking {
        val original = sample(); records.save(original, false)
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_write BEFORE INSERT ON sets BEGIN SELECT RAISE(ABORT, 'simulated write failure'); END")
        assertThrows(Exception::class.java) { runBlocking { records.save(sample(), false) } }
        assertEquals(listOf(original), records.all())
    }
}
