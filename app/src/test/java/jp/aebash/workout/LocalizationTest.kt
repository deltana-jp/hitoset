package jp.aebash.workout

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** English is the default language; Japanese is selected by the ja locale. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en")
class LocalizationTest {
    @get:Rule(order = 0) val applicationFactory = ApplicationFactoryIsolationRule()
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    private fun resources(locale: Locale): Resources {
        val context: Context = ApplicationProvider.getApplicationContext()
        val config = Configuration(context.resources.configuration).apply { setLocale(locale) }
        return context.createConfigurationContext(config).resources
    }
    private val row = SetRecord("00000000-0000-0000-0000-000000000001", "2025-01-02", "bench-press", 0,
        22500, 8, null, true, false)

    @Test fun summariesAndPluralsInBothLanguages() {
        val en = resources(Locale.ENGLISH); val ja = resources(Locale.JAPANESE)
        assertEquals("22.5 kg × 8 reps / per side", row.summary().resolve(en))
        assertEquals("22.5 kg × 8 回 / 片側", row.summary().resolve(ja))
        val timed = row.copy(exerciseId = "plank", weightGrams = null, reps = null, seconds = 75, perSide = false)
        assertEquals("1 min 15 s", timed.summary().resolve(en))
        assertEquals("1分 15秒", timed.summary().resolve(ja))
        assertEquals("1 set", plural(R.plurals.count_sets, 1).resolve(en))
        assertEquals("2 sets", plural(R.plurals.count_sets, 2).resolve(en))
        assertEquals("2 セット", plural(R.plurals.count_sets, 2).resolve(ja))
        assertEquals(Lang.JA, Lang.of(ja.configuration.locales[0])); assertEquals(Lang.EN, Lang.of(en.configuration.locales[0])); assertEquals(Lang.EN, Lang.of(Locale.FRENCH))
    }

    @Test fun validationErrorsAreLocalizedWithNestedArguments() {
        val error = assertThrows(IllegalArgumentException::class.java) { Rules.positiveInt("0", 10000, R.string.reps_label) }
        assertEquals("Reps must be a whole number from 1 to 10000", error.uiText().resolve(resources(Locale.ENGLISH)))
        assertEquals("回数 は1〜10000 の整数で入力してください", error.uiText().resolve(resources(Locale.JAPANESE)))
        assertEquals("plain", IllegalStateException("plain").uiText().resolve(resources(Locale.ENGLISH)))
    }

    @Test fun exerciseNamesAndSearchCoverBothLanguages() {
        val bench = Exercises.get("bench-press")
        assertEquals("Bench press", bench.nameIn(Lang.EN))
        assertEquals("ベンチプレス", bench.nameIn(Lang.JA))
        assertTrue(Exercises.builtIn.all { it.name.isNotBlank() && !it.en.isNullOrBlank() })
        assertEquals(Exercises.builtIn.size, Exercises.builtIn.map { it.en }.distinct().size)
        assertTrue(bench.matches("bench") && bench.matches("ベンチ") && bench.matches("Chest") && bench.matches("胸"))
    }

    @Test fun addedExerciseKeepsItsOneNameInEveryLanguage() {
        val own = Exercise("custom-00000000-0000-0000-0000-000000000900", "懸垂", Kind.BODYWEIGHT, ExerciseGroup.OTHER)
        assertEquals(own.nameIn(Lang.JA), own.nameIn(Lang.EN))
        assertEquals("Other", ExerciseGroup.OTHER.label(Lang.EN)); assertEquals("その他", ExerciseGroup.OTHER.label(Lang.JA))
        assertEquals("2026-10-31 (Sat)", dayLabel("2026-10-31", resources(Locale.ENGLISH)))
        assertEquals("2026-10-31（土）", dayLabel("2026-10-31", resources(Locale.JAPANESE)))
        assertEquals("8 reps", Metric.REPS.text(8).resolve(resources(Locale.ENGLISH)))
        assertEquals("1 min 15 s", Metric.TOTAL.text(75).resolve(resources(Locale.ENGLISH)))
    }

    @Test fun damagedDatesRemainVisibleInBothLanguages() {
        for (locale in listOf(Locale.ENGLISH, Locale.JAPANESE)) {
            for (date in listOf("2026-02-30", "not-a-date", "")) {
                assertEquals(date, dayLabel(date, resources(locale)))
            }
        }
    }

    @Test fun englishAppFlow() {
        compose.waitUntil(15000) { compose.onAllNodesWithText("Loading records").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Today's sets").assertExists()
        compose.onNodeWithText("0 sets · 0 exercises").assertExists()
        compose.onNodeWithText("+ Add exercise").performClick()
        compose.onAllNodes(hasText("Bench press") and hasAnyAncestor(isDialog())).onFirst().performClick()
        compose.onNodeWithText("Weight (kg)").performTextInput("40")
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(15000) { compose.onAllNodesWithText("1 set · 1 exercise").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("40 kg × 10 reps").assertExists()
        compose.onNodeWithText("Set 1").assertExists()
        compose.onNodeWithText("Copy last set").assertExists()
        compose.onNodeWithText("History").performClick()
        compose.onNodeWithText("By exercise").performClick()
        compose.onNodeWithText("Bench press").performClick()
        compose.onNodeWithText("Personal best (Max weight)").assertExists()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("Log").performClick()
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Save backup").assertExists()
    }
}
