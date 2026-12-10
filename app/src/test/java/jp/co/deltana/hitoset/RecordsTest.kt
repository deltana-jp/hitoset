package jp.co.deltana.hitoset

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import java.util.UUID
import jp.co.deltana.hitoset.data.Backup
import jp.co.deltana.hitoset.data.Records
import jp.co.deltana.hitoset.data.WorkoutDb
import jp.co.deltana.hitoset.model.CUSTOM_ID_PREFIX
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.Exercises
import jp.co.deltana.hitoset.model.Kind
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.WeightUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class RecordsTest {
    private lateinit var db: WorkoutDb
    private lateinit var records: Records
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private var clock = 1_700_000_000_000L
    private fun sample(
        date: LocalDate = ymd("2026-10-06"),
        createdAt: Long = ++clock,
        unit: WeightUnit = WeightUnit.KG
    ) = SetRecord(
        UUID.randomUUID().toString(),
        date,
        "bench-press",
        22500,
        unit,
        10,
        null,
        null,
        false,
        createdAt
    )

    @Before fun setup() {
        db = WorkoutDb.open(context, null)
        records = Records(db)
    }

    @After fun close() {
        db.close()
    }

    @Test fun sharedDatabaseUsesOneInstancePerApplication() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertSame(WorkoutDb.shared(app), WorkoutDb.shared(app))
    }

    @Test fun orderedSetsUseCompositeIndexWithoutTemporarySort() {
        val plan = db.openHelper.writableDatabase.query(
            "EXPLAIN QUERY PLAN SELECT * FROM sets ORDER BY date DESC, createdAt ASC, rowid ASC"
        ).use { cursor ->
            buildList {
                val detail = cursor.getColumnIndexOrThrow("detail")
                while (cursor.moveToNext()) add(cursor.getString(detail))
            }
        }
        assertTrue(plan.toString(), plan.any { it.contains("index_sets_date_createdAt") })
        assertFalse(plan.toString(), plan.any { it.contains("TEMP B-TREE", ignoreCase = true) })
    }

    @Test fun seedKindsAndIds() = runBlocking {
        assertEquals(53, Exercises.builtIn.map { it.id }.distinct().size)
        assertTrue(Exercises.builtIn.none { it.custom })
        assertEquals(Exercises.builtIn, records.allExercises())
    }

    @Test fun theKindDecidesWhetherAWeightIsNeeded() = runBlocking {
        assertInputError("missing weight", R.string.err_weight_required) {
            runBlocking {
                records.save(sample().copy(weightMilli = null, weightUnit = null), false)
            }
        }
        val plain = sample().copy(exerciseId = "push-up", weightMilli = null, weightUnit = null)
        val loaded = sample().copy(
            exerciseId = "push-up",
            weightMilli = 10000,
            weightUnit = WeightUnit.KG
        )
        records.save(plain, false)
        records.save(loaded, false)
        assertEquals(setOf(null, 10000L), records.all().map { it.weightMilli }.toSet())
    }

    @Test fun sameDraftRepeatedOnce() = runBlocking {
        val s = sample()
        assertEquals(s.exerciseId, records.save(s, false)?.id)
        repeat(9) { assertNull(records.save(s, false)) }
        assertEquals(1, records.all().size)
    }

    @Test fun changedReplayedDraftIsNotSilentlyDropped() = runBlocking {
        val original = sample()
        records.save(original, false)
        assertInputError("changed replay", R.string.err_already_saved) {
            runBlocking { records.save(original.copy(reps = 12), false) }
        }
        assertEquals(listOf(original), records.all())
    }

    @Test fun orderAndIndependentIds() = runBlocking {
        val added = List(3) { sample() }
        added.forEach { records.save(it, false) }
        assertEquals(added, records.all())
    }

    @Test fun setsOrderByCreatedAtEvenWhenInsertedOutOfOrder() = runBlocking {
        val later = sample(createdAt = 2_000L)
        val earlier = sample(createdAt = 1_000L)
        records.save(later, false)
        records.save(earlier, false)
        assertEquals(listOf(earlier, later), records.all())
        assertEquals(listOf(earlier, later), records.backup().sets)
    }

    @Test fun editPreservesIdAndOrder() = runBlocking {
        val s = sample()
        assertNotNull(records.save(s, false))
        records.save(sample(), false)
        assertNull(records.save(s.copy(reps = 8), true))
        assertEquals(s.id, records.all().first().id)
        assertEquals(8, records.all().first().reps)
    }

    @Test fun movedSetKeepsItsPlaceByWhenItWasAdded() = runBlocking {
        val a = sample()
        val b = sample(ymd("2026-10-05"))
        records.save(a, false)
        records.save(b, false)
        records.save(a.copy(date = ymd("2026-10-05")), true)
        assertEquals(listOf(a.copy(date = ymd("2026-10-05")), b), records.all())
    }

    @Test fun deleteSingleOnly() = runBlocking {
        val a = sample(unit = WeightUnit.LB)
        val b = sample()
        records.save(a, false)
        records.save(b, false)
        val deleted = records.delete(a.id)!!
        assertEquals(listOf(b), records.all())
        records.undelete(deleted)
        assertEquals(listOf(a, b), records.all())
    }

    @Test fun undeleteAfterDeletingLatestAndAddingNewSetKeepsOrder() = runBlocking {
        val a = sample()
        val b = sample()
        records.save(a, false)
        records.save(b, false)
        val deleted = records.delete(b.id)!!
        val c = sample()
        records.save(c, false)
        records.undelete(deleted)
        assertEquals(listOf(a, b, c), records.all())
    }

    @Test fun undeleteMiddleSameMillisecondKeepsExactPosition() = runBlocking {
        val sameTime = 1_700_000_000_000L
        val a = sample(createdAt = sameTime)
        val b = sample(createdAt = sameTime)
        val c = sample(createdAt = sameTime)
        records.save(a, false)
        records.save(b, false)
        records.save(c, false)
        val deleted = records.delete(b.id)!!
        val d = sample(createdAt = sameTime + 1)
        records.save(d, false)
        records.undelete(deleted)
        assertEquals(listOf(a, b, c, d), records.all())
    }

    @Test fun invalidSavePreservesExisting() = runBlocking {
        val a = sample()
        records.save(a, false)
        assertInputError("invalid reps", R.string.err_reps) {
            runBlocking { records.save(a.copy(reps = 0), true) }
        }
        assertEquals(10, records.all().single().reps)
    }

    @Test fun missingEditDoesNotInsert() {
        assertInputError("missing edit", R.string.err_record_not_found) {
            runBlocking { records.save(sample(), true) }
        }
    }

    @Test fun restoreReplacesEverySet() = runBlocking {
        records.save(sample(), false)
        val backup = listOf(sample(), sample())
        assertEquals(2, records.restore(backup))
        assertEquals(backup, records.all())
        assertEquals(2, records.restore(backup))
        assertEquals(backup, records.all())
    }

    @Test fun failedRestoreKeepsCurrentRecords() = runBlocking {
        val a = sample()
        records.save(a, false)
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_restore BEFORE INSERT ON sets BEGIN SELECT RAISE(ABORT, 'simulated write failure'); END"
        )
        assertThrows(SQLiteException::class.java) {
            runBlocking { records.restore(listOf(sample())) }
        }
        assertEquals(listOf(a), records.all())
    }

    @Test fun restoreIntoFreshDbKeepsEveryKindAndOrder() = runBlocking {
        val source = listOf(
            sample(),
            sample(unit = WeightUnit.LB),
            sample().copy(exerciseId = "push-up", weightMilli = null, weightUnit = null),
            sample().copy(
                exerciseId = "plank",
                weightMilli = null,
                weightUnit = null,
                reps = null,
                seconds = 45,
                warmup = true
            ),
            sample().copy(
                exerciseId = "treadmill",
                weightMilli = null,
                weightUnit = null,
                reps = null,
                seconds = 600
            )
        )
        records.restore(decodeSets(Backup.encode(source)))
        assertEquals(source, records.all())
    }

    @Test fun restoreDeletedMiddleKeepsOrder() = runBlocking {
        repeat(3) { records.save(sample(), false) }
        val original = records.all()
        records.delete(original[1].id)
        records.restore(decodeSets(Backup.encode(original)))
        assertEquals(original, records.all())
    }

    // Sets added on different days and later moved onto one day sit in the order they were added, after a restore too.
    @Test fun restoreKeepsTheOrderAddedAcrossDays() = runBlocking {
        val a = sample(ymd("2026-10-05"))
        val b = sample(ymd("2026-10-06"))
        records.save(a, false)
        records.save(b, false)
        val other = WorkoutDb.open(context, null)
        try {
            val copy = Records(other)
            copy.restore(Backup.decode(Backup.encode(records.backup())))
            listOf(records, copy).forEach { r ->
                r.save(a.copy(date = ymd("2026-10-07")), true)
                r.save(b.copy(date = ymd("2026-10-07")), true)
            }
            assertEquals(listOf(a.id, b.id), records.all().map { it.id })
            assertEquals(records.all(), copy.all())
        } finally {
            other.close()
        }
    }

    @Test fun restartKeepsSavedRows() = runBlocking {
        val name = "restart-${UUID.randomUUID()}.db"
        val fileDb = WorkoutDb.open(context, name)
        val a = sample()
        try {
            try {
                Records(fileDb).save(a, false)
            } finally {
                fileDb.close()
            }
            val reopened = WorkoutDb.open(context, name)
            try {
                assertEquals(a, Records(reopened).all().single())
            } finally {
                reopened.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test fun reopenSyncsBuiltInAdditionsAndRenamesWithoutTouchingUserData() = runBlocking {
        val name = "sync-${UUID.randomUUID()}.db"
        val custom = Exercise("${CUSTOM_ID_PREFIX}sync-test", "斜め懸垂", Kind.BODYWEIGHT)
        val a = sample()
        try {
            val fileDb = WorkoutDb.open(context, name)
            try {
                val r = Records(fileDb)
                r.saveExercise(custom)
                r.save(a, false)
                val raw = fileDb.openHelper.writableDatabase
                raw.execSQL("DELETE FROM exercises WHERE id = 'swimming'")
                raw.execSQL(
                    "UPDATE exercises SET name = '旧ベンチ', en = 'Old bench' " +
                        "WHERE id = 'bench-press'"
                )
            } finally {
                fileDb.close()
            }
            val reopened = WorkoutDb.open(context, name)
            try {
                val r = Records(reopened)
                assertEquals(Exercises.builtIn + custom, r.allExercises())
                assertEquals(listOf(a), r.all())
            } finally {
                reopened.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test fun databaseWriteFailureKeepsEarlierRecords() = runBlocking {
        val original = sample()
        records.save(original, false)
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_write BEFORE INSERT ON sets BEGIN SELECT RAISE(ABORT, 'simulated write failure'); END"
        )
        assertThrows(SQLiteException::class.java) { runBlocking { records.save(sample(), false) } }
        assertEquals(listOf(original), records.all())
    }

    // Exercises in the picker follow the same order as recentExercises: newest workout date first,
    // then the latest set added on that date, so backfilling an older day does not jump to the top.
    @Test fun exercisesByLastRecordedFollowWorkoutDateThenOrderOnThatDate() = runBlocking {
        records.save(sample(ymd("2026-10-05")).copy(exerciseId = "bench-press"), false)
        records.save(sample(ymd("2026-10-06")).copy(exerciseId = "barbell-squat"), false)
        records.save(sample(ymd("2026-10-06")).copy(exerciseId = "deadlift"), false)
        records.save(sample(ymd("2026-10-06")).copy(exerciseId = "barbell-squat"), false)
        records.save(
            sample(ymd("2026-10-03")).copy(
                exerciseId = "walking",
                weightMilli = null,
                weightUnit = null,
                reps = null,
                seconds = 600
            ),
            false
        )
        // Backfilling an older date for deadlift must not move it ahead of barbell-squat on 2026-10-06.
        records.save(sample(ymd("2026-10-02")).copy(exerciseId = "deadlift"), false)
        assertEquals(
            listOf("barbell-squat", "deadlift", "bench-press", "walking"),
            records.snapshots.first().second.take(4).map { it.id }
        )
    }
}
