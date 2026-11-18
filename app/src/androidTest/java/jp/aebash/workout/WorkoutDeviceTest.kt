package jp.aebash.workout

import android.app.Application
import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.util.UUID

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
        compose.setContent { HitoTheme { WorkoutApp(vm!!) } }
        compose.waitUntil(15000) { vm!!.ready }
    }
    private fun capture(name: String) {
        compose.waitForIdle()
        val directory = File(app.filesDir, "ui-verification").apply { mkdirs() }
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        assertNotNull(bitmap)
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun repeatAddEditAndDeleteWhileSaveNoticeIsVisible() {
        val exercise = Exercise("custom-${id()}", "UI test bench", Kind.WEIGHT, ExerciseGroup.CHEST_SHOULDERS)
        launch(exercise = exercise)
        compose.onNodeWithText(label(R.string.add_exercise)).performClick()
        compose.onNodeWithText(label(R.string.picker_search)).performTextInput(exercise.name)
        compose.onNode(hasText(exercise.name) and !hasSetTextAction()).performClick()
        compose.onNodeWithText(label(R.string.weight_label)).performTextInput("40")
        compose.onNodeWithText(label(R.string.save)).performClick()
        compose.waitUntil(15000) { vm!!.rows.size == 1 && !vm!!.busy }
        val repeat = compose.onNodeWithText(label(R.string.duplicate_set)).performScrollTo()
        val notice = compose.onNodeWithText(label(R.string.notice_saved)).assertIsDisplayed()
        assertFalse(notice.fetchSemanticsNode().boundsInRoot.overlaps(repeat.fetchSemanticsNode().boundsInRoot))
        capture("notice-visible")
        repeat.performClick()
        compose.waitUntil(15000) { vm!!.rows.size == 2 && !vm!!.busy }
        compose.onNodeWithText(label(R.string.add_set)).performScrollTo()
        compose.onNodeWithText(label(R.string.notice_saved)).assertIsDisplayed()
        compose.onNodeWithText(label(R.string.add_set)).performClick()
        compose.onNodeWithText(label(R.string.reps_label)).assertTextContains("10")
        compose.onNodeWithText(label(R.string.cancel)).performClick()
        compose.onNodeWithText(label(R.string.discard_confirm)).assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.set_number, 1)).performScrollTo()
        compose.onNodeWithText(label(R.string.notice_saved)).assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.set_number, 1)).performClick()
        compose.onNodeWithText(label(R.string.reps_label)).performTextReplacement("8")
        compose.onNodeWithText(label(R.string.save)).performClick()
        compose.waitUntil(15000) { !vm!!.busy && vm!!.rows.any { it.reps == 8 } }
        compose.onNodeWithContentDescription(app.getString(R.string.set_actions, 1)).performScrollTo()
        compose.onNodeWithText(label(R.string.notice_edited)).assertIsDisplayed()
        compose.onNodeWithContentDescription(app.getString(R.string.set_actions, 1)).performClick()
        compose.onNodeWithText(label(R.string.delete)).performClick()
        compose.waitUntil(15000) { !vm!!.busy && vm!!.rows.size == 1 }
        compose.runOnIdle { assertEquals(10, vm!!.rows.single().reps) }
    }

    @Test fun cardioMinutesAndSecondsValidateAndSaveInDarkTheme() {
        var saved: SetRecord? = null
        val draftId = id()
        compose.setContent { HitoTheme(darkTheme = true) {
            SetEditor(draftId, date, Exercises.builtIn.single { it.id == "treadmill" }, null, false, {}, { saved = it })
        } }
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
        val good = SetRecord(id(), date, "bench-press", 40000, 10, null, false, false)
        launch(listOf(good))
        compose.onNodeWithText(label(R.string.settings)).performClick()
        val file = File(app.cacheDir, "ui-backup-${id()}.json")
        Intents.init()
        try {
            // Stub only the system destination picker; use the real button and file writer.
            Intents.intending(hasAction(Intent.ACTION_CREATE_DOCUMENT)).respondWith(
                Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(file))))
            compose.onNodeWithText(label(R.string.export_json)).performScrollTo().performClick()
            compose.waitUntil(15000) { !vm!!.busy && file.exists() && file.length() > 0 }
            Intents.intended(hasAction(Intent.ACTION_CREATE_DOCUMENT))
            assertEquals(listOf(good), Backup.decode(file.readText()).sets)
        } finally { Intents.release(); file.delete() }
    }
}
