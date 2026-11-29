package jp.co.deltana.hitoset

import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.viewModelScope
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import java.util.UUID
import jp.co.deltana.hitoset.data.Backup
import jp.co.deltana.hitoset.data.WorkoutDb
import jp.co.deltana.hitoset.model.CUSTOM_ID_PREFIX
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.Exercises
import jp.co.deltana.hitoset.model.Kind
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.ui.SetEditor
import jp.co.deltana.hitoset.ui.WorkoutApp
import jp.co.deltana.hitoset.ui.WorkoutTheme
import jp.co.deltana.hitoset.ui.WorkoutViewModel
import jp.co.deltana.hitoset.ui.label
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Real-device UI tests use their own in-memory database; installed workout records are never touched. */
@RunWith(AndroidJUnit4::class)
class WorkoutDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val app get() = instrumentation.targetContext.applicationContext as Application
    private lateinit var db: WorkoutDb
    private var vm: WorkoutViewModel? = null
    private val date get() = LocalDate.now()
    private fun label(id: Int) = app.getString(id)
    private fun id() = UUID.randomUUID().toString()

    @Before fun setup() {
        db = WorkoutDb.open(app, null)
    }

    @After fun cleanup() {
        instrumentation.runOnMainSync { vm?.viewModelScope?.cancel() }
        db.close()
    }
    private fun launch(rows: List<SetRecord> = emptyList(), exercise: Exercise? = null) {
        runBlocking {
            exercise?.let { db.exercises().put(it) }
            rows.forEach { db.sets().insert(it) }
        }
        instrumentation.runOnMainSync { vm = WorkoutViewModel(app, db) }
        compose.setContent { WorkoutTheme { WorkoutApp(vm!!) } }
        compose.waitUntil(15000) { vm!!.ready }
    }
    private fun capture(name: String) {
        compose.waitForIdle()
        val directory = File(app.filesDir, "ui-verification").apply { mkdirs() }
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        assertNotNull(bitmap)
        File(directory, "$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }

    private fun pickerOpen() = compose.onAllNodes(
        hasText(label(R.string.picker_search))
    ).fetchSemanticsNodes().isNotEmpty()
    private fun setRow(n: Int) =
        compose.onNodeWithContentDescription(app.getString(R.string.set_number, n))
    private fun hasClickLabel(label: String) = SemanticsMatcher("click label $label") {
        it.config.getOrNull(SemanticsActions.OnClick)?.label == label
    }

    @Test fun recordRepeatEditAndDeleteWithNoticeClearOfRecordButton() {
        val exercise = Exercise("$CUSTOM_ID_PREFIX${id()}", "UI test bench", Kind.WEIGHT)
        launch(exercise = exercise)
        if (!pickerOpen()) compose.onNodeWithText(label(R.string.other_exercises)).performClick()
        compose.onNodeWithText(label(R.string.picker_search)).performTextInput(exercise.name)
        compose.onNode(
            hasText(exercise.name) and hasAnyAncestor(isDialog()) and !hasSetTextAction()
        ).performClick()
        compose.onNode(hasClickLabel(label(R.string.change_values))).performClick()
        val unit = WeightUnit.systemDefault(app.resources.configuration.locales[0])
        val weightLabel = app.getString(R.string.weight_label, label(unit.label))
        compose.onNodeWithText(weightLabel).performTextReplacement("40")
        compose.onNodeWithText(label(R.string.reps_label)).performTextReplacement("10")
        compose.onNodeWithText(label(R.string.apply)).performClick()
        val record = compose.onNodeWithText(label(R.string.record))
        record.performClick()
        compose.waitUntil(15000) { vm!!.rows.size == 1 }
        record.performClick()
        compose.waitUntil(15000) { vm!!.rows.size == 2 }
        compose.runOnIdle { assertEquals(listOf(10, 10), vm!!.rows.map { it.reps }) }
        val recordBoundsBefore = record.fetchSemanticsNode().boundsInRoot
        setRow(1).performClick()
        compose.onNodeWithText(label(R.string.reps_label)).performTextReplacement("8")
        compose.onNodeWithText(label(R.string.save)).performClick()
        compose.waitUntil(15000) { vm!!.rows.any { it.reps == 8 } }
        setRow(1).performClick()
        compose.onNodeWithText(label(R.string.delete)).performClick()
        compose.waitUntil(15000) { vm!!.rows.size == 1 }
        val notice = compose.onNodeWithText(label(R.string.notice_deleted)).assertIsDisplayed()
        assertEquals(recordBoundsBefore, record.fetchSemanticsNode().boundsInRoot)
        assertFalse(
            notice.fetchSemanticsNode().boundsInRoot.overlaps(
                record.fetchSemanticsNode().boundsInRoot
            )
        )
        capture("notice-visible")
        compose.runOnIdle { assertEquals(10, vm!!.rows.single().reps) }
    }

    @Test fun cardioMinutesAndSecondsValidateAndSaveInDarkTheme() {
        var saved: SetRecord? = null
        val existing = SetRecord(id(), date, "treadmill", null, null, null, 600, null, false, 1000L)
        compose.setContent {
            WorkoutTheme(darkTheme = true) {
                SetEditor(
                    Exercises.builtIn.single { it.id == "treadmill" },
                    existing,
                    {},
                    { saved = it },
                    {}
                )
            }
        }
        compose.onNodeWithText(label(R.string.minutes_label)).performTextReplacement("30")
        compose.onNodeWithText(label(R.string.seconds_label)).performTextReplacement("60")
        compose.onNodeWithText(label(R.string.save)).performClick()
        compose.onNodeWithText(label(R.string.err_seconds_part)).assertIsDisplayed()
        compose.onNodeWithText(label(R.string.seconds_label)).performTextReplacement("0")
        capture("cardio-dark")
        compose.onNodeWithText(label(R.string.save)).performClick()
        compose.runOnIdle { assertEquals(1800, saved?.seconds) }
    }

    @Test fun backupIsWrittenToTheChosenFile() {
        val good =
            SetRecord(id(), date, "bench-press", 40000, WeightUnit.KG, 10, null, null, false, 1000L)
        launch(listOf(good))
        compose.onNodeWithContentDescription(label(R.string.settings)).performClick()
        val file = File(app.cacheDir, "ui-backup-${id()}.json")
        Intents.init()
        try {
            // Stub only the system destination picker; use the real button and file writer.
            Intents.intending(hasAction(Intent.ACTION_CREATE_DOCUMENT)).respondWith(
                Instrumentation.ActivityResult(
                    Activity.RESULT_OK,
                    Intent().setData(Uri.fromFile(file))
                )
            )
            compose.onNodeWithText(label(R.string.export_json)).performScrollTo().performClick()
            compose.waitUntil(15000) { !vm!!.isBackupRunning && file.exists() && file.length() > 0 }
            Intents.intended(hasAction(Intent.ACTION_CREATE_DOCUMENT))
            assertEquals(listOf(good), Backup.decode(file.readText()).sets)
        } finally {
            Intents.release()
            file.delete()
        }
    }
}
