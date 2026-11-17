package jp.aebash.workout

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Independent review fixtures: expected values are not produced by the encoder or formatter. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class ReviewRegressionTest {
    private lateinit var db: WorkoutDb
    private lateinit var records: Records
    private val day = "2026-10-06"
    private fun id(n: Int) = "00000000-0000-0000-0000-${n.toString().padStart(12, '0')}"
    private fun weight(n: Int, position: Long = 0, date: String = day) =
        SetRecord(id(n), date, "bench-press", position, 22500, 8, null, true, true)

    @Before fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, WorkoutDb::class.java).allowMainThreadQueries().build()
        records = Records(db)
    }
    @After fun close() { db.close() }

    // Deliberately handwritten public interchange format, independent of Backup.encode.
    private val fixture = """
        {"format":"hitoset","version":3,"exercises":[],"sets":[
          {"id":"00000000-0000-0000-0000-000000000001","date":"2026-10-06","exerciseId":"bench-press","position":0,"weightGrams":22500,"reps":8,"seconds":null,"perSide":true,"warmup":true},
          {"id":"00000000-0000-0000-0000-000000000002","date":"2026-10-06","exerciseId":"bodyweight-squat","position":2,"weightGrams":null,"reps":12,"seconds":null,"perSide":false,"warmup":false},
          {"id":"00000000-0000-0000-0000-000000000003","date":"2026-10-06","exerciseId":"plank","position":4,"weightGrams":null,"reps":null,"seconds":45,"perSide":false,"warmup":true},
          {"id":"00000000-0000-0000-0000-000000000004","date":"2026-10-06","exerciseId":"treadmill","position":6,"weightGrams":null,"reps":null,"seconds":600,"perSide":false,"warmup":false},
          {"id":"00000000-0000-0000-0000-000000000005","date":"2026-10-06","exerciseId":"push-up","position":8,"weightGrams":10000,"reps":10,"seconds":null,"perSide":false,"warmup":false}
        ]}
    """.trimIndent()

    private fun expected() = listOf(
        weight(1),
        SetRecord(id(2), day, "bodyweight-squat", 2, null, 12, null, false, false),
        SetRecord(id(3), day, "plank", 4, null, null, 45, false, true),
        SetRecord(id(4), day, "treadmill", 6, null, null, 600, false, false),
        SetRecord(id(5), day, "push-up", 8, 10000, 10, null, false, false)
    )

    @Test fun handwrittenFixtureRestoresEveryFieldForAllFourKinds() = runBlocking {
        val decoded = decodeSets(fixture)
        assertEquals(expected(), decoded)
        assertEquals(5, records.restore(decoded))
        assertEquals(expected(), records.all())
        // Export interoperability remains necessary, but is not the only oracle.
        assertEquals(expected(), decodeSets(Backup.encode(records.all())))
        assertEquals(0, records.restore(decodeSets(fixture)))
        assertEquals(expected(), records.all())
    }

    private suspend fun rejectsWithoutChangingRows(text: String) {
        val before = records.all()
        var rejected = false
        try { records.restore(decodeSets(text)) } catch (_: Exception) { rejected = true }
        assertTrue("Invalid fixture must be rejected", rejected)
        assertEquals(before, records.all())
        assertEquals(before, decodeSets(Backup.encode(records.all())))
    }

    @Test fun unknownExerciseRejectedBeforeAnyInsert() = runBlocking {
        records.save(weight(90), false)
        rejectsWithoutChangingRows(fixture.replace("treadmill", "not-a-known-exercise"))
    }

    @Test fun missingRequiredFieldsRejected() = runBlocking {
        records.save(weight(90), false)
        listOf("\"weightGrams\":22500,", "\"seconds\":null,", "\"warmup\":true", "\"date\":\"2026-10-06\",").forEach { field ->
            // Keep syntax valid when removing the last property.
            val bad = if (field == "\"warmup\":true") fixture.replace(",\"warmup\":true", "") else fixture.replace(field, "")
            rejectsWithoutChangingRows(bad)
        }
    }

    @Test fun wrongJsonTypesRejected() = runBlocking {
        records.save(weight(90), false)
        listOf(
            fixture.replace("\"perSide\":true", "\"perSide\":\"true\""),
            fixture.replace("\"warmup\":true", "\"warmup\":1"),
            fixture.replace("\"reps\":8", "\"reps\":\"8\""),
            fixture.replace("\"weightGrams\":22500", "\"weightGrams\":22500.5"),
            fixture.replace("\"position\":0", "\"position\":null"),
            fixture.replace("\"exerciseId\":\"treadmill\"", "\"exerciseId\":42")
        ).forEach { rejectsWithoutChangingRows(it) }
    }

    @Test fun sameDayPositionCollisionInsideFileRejected() = runBlocking {
        records.save(weight(90), false)
        rejectsWithoutChangingRows(fixture.replace("\"position\":2", "\"position\":0"))
    }

    @Test fun duplicateIdentityInsideFileRejected() = runBlocking {
        records.save(weight(90), false)
        rejectsWithoutChangingRows(fixture.replace(id(2), id(1)))
    }

    @Test fun trailingGarbageOrSecondDocumentRejected() = runBlocking {
        records.save(weight(90), false)
        rejectsWithoutChangingRows(fixture + " garbage")
        rejectsWithoutChangingRows(fixture + " {}")
        assertEquals(expected(), decodeSets(fixture + " \n\t"))
    }

    @Test fun duplicateObjectKeysRejectedEvenWhenValuesAgree() = runBlocking {
        records.save(weight(90), false)
        rejectsWithoutChangingRows(fixture.replace("\"version\":3", "\"version\":3,\"version\":3"))
        rejectsWithoutChangingRows(fixture.replace("\"reps\":8", "\"reps\":99,\"reps\":8"))
    }

    @Test fun kindAndNumericBoundaryViolationsRejected() = runBlocking {
        records.save(weight(90), false)
        listOf(
            fixture.replace("\"seconds\":45", "\"seconds\":0"),
            fixture.replace("\"seconds\":600", "\"seconds\":86401"),
            fixture.replace("\"reps\":8", "\"reps\":10001"),
            fixture.replace("\"weightGrams\":22500", "\"weightGrams\":0"),
            fixture.replace("\"weightGrams\":22500", "\"weightGrams\":2000001"),
            fixture.replace("\"date\":\"2026-10-06\"", "\"date\":\"2026-02-29\""),
            fixture.replace("\"reps\":null,\"seconds\":45", "\"reps\":8,\"seconds\":45"),
            // The kind decides what a weight means: a weight exercise needs one, time and cardio take none,
            // and a cardio minute is never a warm-up.
            fixture.replace("\"weightGrams\":22500", "\"weightGrams\":null"),
            fixture.replace("\"position\":4,\"weightGrams\":null", "\"position\":4,\"weightGrams\":1000"),
            fixture.replace("\"seconds\":600,\"perSide\":false,\"warmup\":false", "\"seconds\":600,\"perSide\":false,\"warmup\":true")
        ).forEach { rejectsWithoutChangingRows(it) }
    }

    private suspend fun assertUnchangedAndExportable(before: List<SetRecord>) {
        assertEquals(before, records.all())
        assertEquals(before, decodeSets(Backup.encode(records.all())))
    }

    @Test fun newSaveAtPositionLimitCannotPersistInvalidPosition() = runBlocking {
        records.restore(listOf(weight(1, 1_000_000_000)))
        val before = records.all()
        assertThrows(IllegalArgumentException::class.java) { runBlocking { records.save(weight(2), false) } }
        assertUnchangedAndExportable(before)
    }

    @Test fun dateMoveAtPositionLimitKeepsOriginalDateAndContent() = runBlocking {
        records.restore(listOf(weight(1, 1_000_000_000)))
        val moving = weight(2, date = "2026-10-05")
        records.save(moving, false)
        val before = records.all()
        assertThrows(IllegalArgumentException::class.java) { runBlocking { records.save(moving.copy(date = day), true) } }
        assertUnchangedAndExportable(before)
    }

    @Test fun restorePositionOverflowRollsBackEarlierInsert() = runBlocking {
        records.restore(listOf(weight(1, 1_000_000_000)))
        val before = records.all()
        // First item can be inserted; the second requires an out-of-range appended position.
        val incoming = listOf(weight(2, 0), weight(3, 1_000_000_000))
        assertThrows(IllegalArgumentException::class.java) { runBlocking { records.restore(incoming) } }
        assertUnchangedAndExportable(before)
    }
}
