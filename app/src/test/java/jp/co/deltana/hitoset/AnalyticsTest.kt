package jp.co.deltana.hitoset

import android.app.Application
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.FirebaseApp
import java.io.File
import java.time.Instant
import java.time.LocalDate
import jp.co.deltana.hitoset.data.Analytics
import jp.co.deltana.hitoset.data.AnalyticsEvent
import jp.co.deltana.hitoset.data.Backup
import jp.co.deltana.hitoset.data.BackupData
import jp.co.deltana.hitoset.data.FirebaseAnalyticsTracker
import jp.co.deltana.hitoset.data.ProgressSource
import jp.co.deltana.hitoset.data.Records
import jp.co.deltana.hitoset.data.WorkoutDb
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.Kind
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.Side
import jp.co.deltana.hitoset.ui.WorkoutApp
import jp.co.deltana.hitoset.ui.WorkoutTheme
import jp.co.deltana.hitoset.ui.WorkoutViewModel
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private class FakeAnalytics : Analytics {
    val events = mutableListOf<Pair<String, Map<String, Any>>>()

    override fun log(event: AnalyticsEvent) {
        events += event.name to event.parameters
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AnalyticsTest {
    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: WorkoutDb
    private lateinit var vm: WorkoutViewModel
    private lateinit var analytics: FakeAnalytics
    private val today = LocalDate.of(2026, 10, 15)
    private val custom = Exercise("custom-${testId(51)}", "秘密の種目名", Kind.WEIGHT, unilateral = true)
    private lateinit var backup: File

    @Before fun setup() {
        db = WorkoutDb.open(app, null)
        analytics = FakeAnalytics()
        vm = WorkoutViewModel(app, db, analytics = analytics, today = { today })
        backup = File(app.cacheDir, "analytics-backup.json")
        await { vm.ready }
    }

    @After fun close() {
        vm.viewModelScope.cancel()
        db.close()
        backup.delete()
    }

    private fun await(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 15000
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            check(System.currentTimeMillis() < deadline) { "Timed out" }
            Thread.sleep(10)
        }
    }

    private fun saveExercise(exercise: Exercise) {
        var done = false
        vm.saveExercise(exercise) { done = true }
        await { done || vm.error != null }
    }

    @Test fun exerciseCreationSendsOnlyKindAndUnilateralAndRenamingIsExcluded() {
        Kind.entries.forEachIndexed { index, kind ->
            val exercise = custom.copy(
                id = "custom-${testId(50 + index)}",
                name = "秘密の種目名$index",
                kind = kind,
                unilateral = kind != Kind.CARDIO
            )
            saveExercise(exercise)
            assertNull(vm.error)
            assertEquals(
                "exercise_created" to mapOf(
                    "exercise_kind" to listOf("weight", "bodyweight", "time", "cardio")[index],
                    "unilateral" to exercise.unilateral
                ),
                analytics.events.last()
            )
            saveExercise(exercise.copy(name = "変更後$index"))
            assertNull(vm.error)
            assertEquals(index + 1, analytics.events.size)
        }
    }

    @Test fun failedExerciseCreationDoesNotSendAnEvent() {
        db.openHelper.writableDatabase.execSQL(
            """
            CREATE TRIGGER analytics_fail BEFORE INSERT ON exercises
            BEGIN SELECT RAISE(ABORT, 'private failure'); END
            """.trimIndent()
        )
        saveExercise(custom)
        assertNotNull(vm.error)
        assertTrue(analytics.events.isEmpty())
    }

    @Test fun recordSendsOnlyClassificationFlagsAndEditingDoesNotSendAnEvent() {
        saveExercise(custom)
        await { vm.catalog.containsKey(custom.id) }
        analytics.events.clear()
        val samples = listOf(
            testSet(1, today),
            testSet(2, today.minusDays(1), custom.id).copy(side = Side.LEFT),
            testSet(3, today.plusDays(1), "plank", weightMilli = null, reps = null, seconds = 123),
            testSet(4, today, "push-up", weightMilli = null),
            testSet(5, today, "running", weightMilli = null, reps = null, seconds = 456)
        )
        val kinds = listOf("weight", "weight", "time", "bodyweight", "cardio")
        samples.forEachIndexed { index, set ->
            vm.record(set)
            await { !vm.recording }
            assertNull(vm.error)
            assertEquals(
                "set_recorded" to mapOf(
                    "exercise_kind" to kinds[index],
                    "is_custom" to (index == 1),
                    "is_backfill" to (index == 1 || index == 2)
                ),
                analytics.events.last()
            )
            var edited = false
            vm.save(set, editing = true) { edited = true }
            await { edited || vm.error != null }
            assertNull(vm.error)
            assertEquals(index + 1, analytics.events.size)
        }
    }

    @Test fun failedRecordDoesNotSendAnEvent() {
        db.openHelper.writableDatabase.execSQL(
            """
            CREATE TRIGGER analytics_fail BEFORE INSERT ON sets
            BEGIN SELECT RAISE(ABORT, 'private failure'); END
            """.trimIndent()
        )
        vm.record(testSet(1, today))
        await { !vm.recording }
        assertNotNull(vm.error)
        assertTrue(analytics.events.isEmpty())
    }

    @Test fun progressCountsDistinctDaysForTheSelectedExerciseAndSendsOnlySourceAndFlag() {
        fun open(source: ProgressSource, expected: Boolean) {
            vm.openProgress("bench-press", source)
            assertEquals(
                "progress_opened" to mapOf(
                    "source" to source.name.lowercase(java.util.Locale.ROOT),
                    "has_chart" to expected
                ),
                analytics.events.last()
            )
        }
        open(ProgressSource.RECORD, false)
        val sets = listOf(
            testSet(1, today),
            testSet(2, today),
            testSet(3, today.minusDays(1), "barbell-squat"),
            testSet(4, today.minusDays(1))
        )
        sets.forEachIndexed { index, set ->
            var done = false
            vm.save(set, false) { done = true }
            await { done || vm.error != null }
            assertNull(vm.error)
            await { vm.rows.size == index + 1 }
            open(ProgressSource.DAY, index == 3)
        }
        open(ProgressSource.HISTORY, true)
        assertEquals(6, analytics.events.size)
    }

    private fun saveProgressRows(vararg sets: SetRecord) {
        sets.forEach { set ->
            var done = false
            vm.save(set, false) { done = true }
            await { done || vm.error != null }
            assertNull(vm.error)
        }
        await { sets.all { set -> vm.rows.any { it.id == set.id } } }
    }

    private fun assertHasChart(exerciseId: String, expected: Boolean) {
        vm.openProgress(exerciseId, ProgressSource.HISTORY)
        assertEquals(
            "progress_opened" to mapOf("source" to "history", "has_chart" to expected),
            analytics.events.last()
        )
    }

    @Test fun progressWithOnlyWarmupsOnTwoDaysHasNoChart() {
        saveProgressRows(
            testSet(1, today, warmup = true),
            testSet(2, today.minusDays(1), warmup = true)
        )
        assertHasChart("bench-press", false)
    }

    @Test fun unilateralProgressRequiresTwoValidDaysOnTheInitialLeftSide() {
        saveExercise(custom)
        await { vm.exercises.any { it.id == custom.id } }
        saveProgressRows(
            testSet(1, today, custom.id).copy(side = Side.LEFT),
            testSet(2, today.minusDays(1), custom.id).copy(side = Side.RIGHT)
        )
        assertHasChart(custom.id, false)
        saveProgressRows(testSet(3, today, custom.id).copy(side = Side.RIGHT))
        assertHasChart(custom.id, false)
        saveProgressRows(
            testSet(4, today.minusDays(1), custom.id, warmup = true).copy(side = Side.LEFT)
        )
        assertHasChart(custom.id, false)
        saveProgressRows(testSet(5, today.minusDays(1), custom.id).copy(side = Side.LEFT))
        assertHasChart(custom.id, true)
    }

    @Test fun missingExerciseHasNoChart() {
        assertHasChart("missing", false)
    }

    @Test fun successfulBackupsSendNoParametersAndPreviewAndCancellationSendNothing() {
        saveExercise(custom)
        await { vm.catalog.containsKey(custom.id) }
        vm.record(testSet(1, today, custom.id).copy(side = Side.LEFT))
        await { !vm.recording }
        assertNull(vm.error)
        analytics.events.clear()
        vm.export(Uri.fromFile(backup))
        await { !vm.isBackupRunning }
        assertNull(vm.error)
        assertEquals(listOf("backup_exported" to emptyMap<String, Any>()), analytics.events)
        vm.previewImport(Uri.fromFile(backup))
        await { !vm.isBackupRunning }
        vm.cancelImport()
        assertEquals(1, analytics.events.size)
        vm.restore()
        assertEquals(1, analytics.events.size)
        vm.previewImport(Uri.fromFile(backup))
        await { !vm.isBackupRunning }
        vm.restore()
        await { !vm.isBackupRunning }
        assertNull(vm.error)
        assertEquals("backup_restored" to emptyMap<String, Any>(), analytics.events.last())
        assertEquals(2, analytics.events.size)
    }

    @Test fun failedBackupsSendNothing() {
        vm.export(Uri.fromFile(File(backup, "missing/output.json")))
        await { !vm.isBackupRunning }
        assertNotNull(vm.error)
        assertTrue(analytics.events.isEmpty())
        vm.clearError()
        backup.writeText(Backup.encode(BackupData(listOf(testSet(1, today)), emptyList())))
        vm.previewImport(Uri.fromFile(backup))
        await { !vm.isBackupRunning }
        assertNotNull(vm.pendingImport)
        db.openHelper.writableDatabase.execSQL(
            """
            CREATE TRIGGER analytics_fail BEFORE INSERT ON sets
            BEGIN SELECT RAISE(ABORT, 'private failure'); END
            """.trimIndent()
        )
        vm.restore()
        await { !vm.isBackupRunning }
        assertNotNull(vm.error)
        assertTrue(analytics.events.isEmpty())
    }

    @Test fun feedbackOpenedHasFixedNameAndNoParameters() {
        assertEquals("feedback_opened", AnalyticsEvent.FeedbackOpened.name)
        assertTrue(AnalyticsEvent.FeedbackOpened.parameters.isEmpty())
    }

    @Test fun openingFeedbackSendsOnlyTheEventName() {
        vm.openFeedback()
        assertEquals(listOf("feedback_opened" to emptyMap<String, Any>()), analytics.events)
        vm.feedbackAddressCopied()
        assertEquals(1, analytics.events.size)
    }

    @Test fun trackerWithoutFirebaseConfigurationIsSafe() {
        assertTrue(FirebaseApp.getApps(app).isEmpty())
        val tracker = FirebaseAnalyticsTracker(app)
        tracker.log(AnalyticsEvent.BackupExported)
        tracker.log(AnalyticsEvent.SetRecorded(Kind.BODYWEIGHT, true, false))
        assertTrue(FirebaseApp.getApps(app).isEmpty())
    }

    @Test fun resubmittingTheSameSetRecordsOnce() {
        val set = testSet(1, today)
        repeat(2) {
            vm.record(set)
            await { !vm.recording }
            assertNull(vm.error)
        }
        assertEquals(listOf("set_recorded"), analytics.events.map { it.first })
        await { vm.rows.any { it.id == set.id } }
        assertEquals(1, vm.rows.count { it.id == set.id })
    }

    @Test fun analyticsFailuresDoNotBreakUserActions() {
        val failingVm = WorkoutViewModel(
            app,
            db,
            analytics = Analytics { error("analytics boom") },
            today = { today }
        )
        try {
            await { failingVm.ready }
            var createdDone = false
            failingVm.saveExercise(custom) { createdDone = true }
            await { createdDone || failingVm.error != null }
            assertTrue(createdDone)
            assertNull(failingVm.error)
            await { failingVm.catalog.containsKey(custom.id) }

            failingVm.record(testSet(1, today, custom.id).copy(side = Side.LEFT))
            await { !failingVm.recording }
            assertNull(failingVm.error)
            await { failingVm.rows.any { it.id == testId(1) } }

            failingVm.openProgress(custom.id, ProgressSource.RECORD)
            failingVm.openFeedback()

            failingVm.export(Uri.fromFile(backup))
            await { !failingVm.isBackupRunning }
            assertNull(failingVm.error)
            assertNotNull(failingVm.notice)

            failingVm.previewImport(Uri.fromFile(backup))
            await { !failingVm.isBackupRunning }
            assertNotNull(failingVm.pendingImport)
            failingVm.restore()
            await { !failingVm.isBackupRunning }
            assertNull(failingVm.error)
            assertNull(failingVm.pendingImport)
            assertNotNull(failingVm.notice)
        } finally {
            failingVm.viewModelScope.cancel()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja-h800dp")
class ProgressAnalyticsFlowTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var db: WorkoutDb
    private lateinit var vm: WorkoutViewModel
    private val analytics = FakeAnalytics()
    private val redraw = mutableIntStateOf(0)

    @Before fun setup() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(
            "${app.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        )
        db = WorkoutDb.open(app, null)
        runBlocking {
            Records(db).save(testSet(1, LocalDate.of(2026, 10, 15)), false)
        }
        vm = WorkoutViewModel(app, db, analytics = analytics)
        compose.setContent {
            val generation = redraw.intValue
            WorkoutTheme {
                WorkoutApp(
                    vm,
                    now = { Instant.parse("2026-10-15T12:00:00Z").plusSeconds(generation.toLong()) }
                )
            }
        }
        compose.waitUntil(15000) {
            compose.onAllNodes(isRoot()).fetchSemanticsNodes()
            vm.ready
        }
    }

    @After fun close() {
        compose.runOnIdle { vm.viewModelScope.cancel() }
        db.close()
    }

    private fun assertOpened(source: String, count: Int) {
        compose.runOnIdle {
            assertEquals(count, analytics.events.size)
            assertEquals(
                "progress_opened" to mapOf("source" to source, "has_chart" to false),
                analytics.events.last()
            )
            redraw.intValue++
        }
        compose.runOnIdle { assertEquals(count, analytics.events.size) }
        compose.onNodeWithContentDescription("戻る").performClick()
    }

    @Test fun feedbackTapLaunchesEmailWithVersionedSubjectAndSendsOnce() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        compose.onNodeWithContentDescription("設定").performClick()
        compose.onNodeWithText("フィードバックを送る").performScrollTo().performClick()
        compose.runOnIdle {
            val intent = shadowOf(app).nextStartedActivity
            assertNotNull(intent)
            assertEquals(Intent.ACTION_SENDTO, intent.action)
            val version = app.packageManager.getPackageInfo(app.packageName, 0).versionName
            val expectedSubject = "[ひとセット v$version] フィードバック"
            assertEquals(
                Uri.parse("mailto:support@deltana.co.jp?subject=${Uri.encode(expectedSubject)}"),
                intent.data
            )
            assertEquals(expectedSubject, intent.getStringExtra(Intent.EXTRA_SUBJECT))
            assertEquals(listOf("feedback_opened" to emptyMap<String, Any>()), analytics.events)
            redraw.intValue++
        }
        compose.runOnIdle { assertEquals(1, analytics.events.size) }
    }

    private fun feedbackWithoutEmailAppCopiesAddress(snackbarShown: Boolean) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).checkActivities(true)
        try {
            compose.onNodeWithContentDescription("設定").performClick()
            compose.onNodeWithText("フィードバックを送る").performScrollTo().performClick()
            compose.runOnIdle {
                val clipboard = app.getSystemService(ClipboardManager::class.java)
                assertEquals(
                    "support@deltana.co.jp",
                    clipboard.primaryClip!!.getItemAt(0).text.toString()
                )
                assertEquals(listOf("feedback_opened" to emptyMap<String, Any>()), analytics.events)
            }
            val snackbar = compose.onNodeWithText("メールアプリが見つからないため、アドレスをコピーしました")
            if (snackbarShown) snackbar.assertIsDisplayed() else snackbar.assertDoesNotExist()
        } finally {
            shadowOf(app).checkActivities(false)
        }
    }

    @Config(sdk = [32])
    @Test
    fun feedbackWithoutEmailAppCopiesAddressAndShowsSnackbarBeforeAndroid13() {
        feedbackWithoutEmailAppCopiesAddress(snackbarShown = true)
    }

    @Test fun feedbackWithoutEmailAppCopiesAddressAndLeavesTheNoticeToTheSystem() {
        feedbackWithoutEmailAppCopiesAddress(snackbarShown = false)
    }

    @Test fun reopeningUnilateralProgressStartsOnTheLeftLikeItsAnalytics() {
        val exercise = "ワンハンドダンベルロウ"
        fun set(n: Int, day: Int, side: Side) =
            testSet(n, LocalDate.of(2026, 10, day), "one-arm-dumbbell-row").copy(side = side)
        compose.runOnIdle {
            listOf(set(2, 15, Side.LEFT), set(3, 15, Side.RIGHT), set(4, 14, Side.RIGHT))
                .forEach { vm.save(it, false) {} }
        }
        compose.waitUntil(15000) {
            compose.onAllNodes(isRoot()).fetchSemanticsNodes()
            vm.rows.size == 4
        }
        compose.onNodeWithText("履歴").performClick()
        compose.onNodeWithText("種目別").performClick()
        compose.onNodeWithText(exercise).performClick()
        compose.onNodeWithTag("chart").assertDoesNotExist()
        compose.onNodeWithText("右").performClick()
        compose.onNodeWithTag("chart").assertIsDisplayed()
        compose.onNodeWithContentDescription("戻る").performClick()
        compose.onNodeWithText(exercise).performClick()
        compose.onNodeWithTag("chart").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(
                List(2) { "progress_opened" to mapOf("source" to "history", "has_chart" to false) },
                analytics.events
            )
        }
    }

    @Test fun openingFromEachScreenSendsOnceAndRecompositionSendsNothing() {
        compose.runOnIdle { assertTrue(analytics.events.isEmpty()) }
        compose.onNodeWithContentDescription("ベンチプレスの推移を見る").performClick()
        assertOpened("record", 1)
        compose.onNodeWithText("履歴").performClick()
        compose.onNodeWithText("ベンチプレス ×1").performClick()
        compose.onNodeWithContentDescription("ベンチプレスの推移を見る").performClick()
        assertOpened("day", 2)
        compose.onNodeWithContentDescription("履歴に戻る").performClick()
        compose.onNodeWithText("種目別").performClick()
        compose.onNodeWithText("ベンチプレス").performClick()
        assertOpened("history", 3)
    }
}
