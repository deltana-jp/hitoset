package jp.co.deltana.hitoset

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import java.util.Locale
import jp.co.deltana.hitoset.model.CUSTOM_ID_PREFIX
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.Exercises
import jp.co.deltana.hitoset.model.Kind
import jp.co.deltana.hitoset.model.Lang
import jp.co.deltana.hitoset.model.Metric
import jp.co.deltana.hitoset.model.Rules
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.model.plural
import jp.co.deltana.hitoset.model.referenceSetGroups
import jp.co.deltana.hitoset.model.summary
import jp.co.deltana.hitoset.model.text
import jp.co.deltana.hitoset.model.uiText
import jp.co.deltana.hitoset.ui.dateText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** English is the default language; Japanese is selected by the ja locale. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LocalizationTest {
    private fun resources(locale: Locale): Resources {
        val context: Context = ApplicationProvider.getApplicationContext()
        val config = Configuration(context.resources.configuration).apply { setLocale(locale) }
        return context.createConfigurationContext(config).resources
    }
    private val row =
        SetRecord(
            "00000000-0000-0000-0000-000000000001",
            ymd("2025-01-02"),
            "bench-press",
            22500,
            WeightUnit.KG,
            8,
            null,
            null,
            false,
            1_700_000_000_000L
        )

    @Test fun summariesAndPluralsInBothLanguages() {
        val en = resources(Locale.ENGLISH)
        val ja = resources(Locale.JAPANESE)
        assertEquals("22.5 kg × 8 reps", row.summary(Kind.WEIGHT).resolve(en))
        assertEquals("22.5 kg × 8回", row.summary(Kind.WEIGHT).resolve(ja))
        val lbRow = row.copy(weightMilli = 135000, weightUnit = WeightUnit.LB)
        assertEquals("135 lb × 8 reps", lbRow.summary(Kind.WEIGHT).resolve(en))
        assertEquals("135 lb × 8回", lbRow.summary(Kind.WEIGHT).resolve(ja))
        assertEquals("22.5 kg × 1 rep", row.copy(reps = 1).summary(Kind.WEIGHT).resolve(en))
        assertEquals("1 rep", Metric.MAX_REPS.text(1).resolve(en))
        val timed = row.copy(
            exerciseId = "plank",
            weightMilli = null,
            weightUnit = null,
            reps = null,
            seconds = 75
        )
        assertEquals("1 min 15 s", timed.summary(Kind.TIME).resolve(en))
        assertEquals("1分 15秒", timed.summary(Kind.TIME).resolve(ja))
        assertEquals("1 day", plural(R.plurals.count_days, 1).resolve(en))
        assertEquals("2 days", plural(R.plurals.count_days, 2).resolve(en))
        assertEquals("2日分", plural(R.plurals.count_days, 2).resolve(ja))
        assertEquals(Lang.JA, Lang.of(ja.configuration.locales[0]))
        assertEquals(Lang.EN, Lang.of(en.configuration.locales[0]))
        assertEquals(Lang.EN, Lang.of(Locale.FRENCH))
    }

    @Test fun referenceSetGroupsCompactConsecutiveLoads() {
        val en = resources(Locale.ENGLISH)
        val ja = resources(Locale.JAPANESE)
        val weighted = listOf(
            row.copy(id = "1", weightMilli = 40000, reps = 10, warmup = true),
            row.copy(id = "2", weightMilli = 80000, reps = 6, warmup = false),
            row.copy(id = "3", weightMilli = 80000, reps = 6, warmup = false),
            row.copy(id = "4", weightMilli = 80000, reps = 5, warmup = false),
            row.copy(id = "5", weightMilli = 40000, reps = 12, warmup = false),
            row.copy(id = "6", weightMilli = 40000, weightUnit = WeightUnit.LB, reps = 12)
        )
        val expectedWeighted = listOf("40 kg × 10", "80 kg × 6, 6, 5", "40 kg × 12", "40 lb × 12")
        assertEquals(
            expectedWeighted,
            referenceSetGroups(weighted, Kind.WEIGHT).map { it.resolve(ja) }
        )
        assertEquals(
            expectedWeighted,
            referenceSetGroups(weighted, Kind.WEIGHT).map { it.resolve(en) }
        )

        val bodyweight = listOf(
            row.copy(id = "b1", weightMilli = null, weightUnit = null, reps = 12),
            row.copy(id = "b2", weightMilli = null, weightUnit = null, reps = 10),
            row.copy(id = "b3", weightMilli = 10000, weightUnit = WeightUnit.KG, reps = 8),
            row.copy(id = "b4", weightMilli = 10000, weightUnit = WeightUnit.KG, reps = 8)
        )
        assertEquals(
            listOf("自重 × 12, 10", "自重＋10 kg × 8, 8"),
            referenceSetGroups(bodyweight, Kind.BODYWEIGHT).map { it.resolve(ja) }
        )
        assertEquals(
            listOf("Bodyweight × 12, 10", "Bodyweight + 10 kg × 8, 8"),
            referenceSetGroups(bodyweight, Kind.BODYWEIGHT).map { it.resolve(en) }
        )

        val timed = listOf(
            row.copy(id = "t1", weightMilli = null, weightUnit = null, reps = null, seconds = 45),
            row.copy(id = "t2", weightMilli = null, weightUnit = null, reps = null, seconds = 45),
            row.copy(id = "t3", weightMilli = null, weightUnit = null, reps = null, seconds = 75)
        )
        assertEquals(
            listOf("45秒", "45秒", "1分 15秒"),
            referenceSetGroups(timed, Kind.TIME).map { it.resolve(ja) }
        )
        assertEquals(
            listOf("45 s", "45 s", "1 min 15 s"),
            referenceSetGroups(timed, Kind.TIME).map { it.resolve(en) }
        )
        assertEquals(
            emptyList<String>(),
            referenceSetGroups(emptyList(), Kind.WEIGHT).map { it.resolve(ja) }
        )
    }

    @Test fun validationErrorsAreLocalizedWithNestedArguments() {
        val error =
            assertThrows(IllegalArgumentException::class.java) {
                Rules.positiveInt("0", 10000, R.string.reps_label)
            }
        assertEquals(
            "Reps must be a whole number from 1 to 10000",
            error.uiText().resolve(resources(Locale.ENGLISH))
        )
        assertEquals("回数 は1〜10000 の整数で入力してください", error.uiText().resolve(resources(Locale.JAPANESE)))
        assertEquals(
            "plain",
            IllegalStateException("plain").uiText().resolve(resources(Locale.ENGLISH))
        )
    }

    @Test fun exerciseNamesAndSearchCoverBothLanguages() {
        val bench = builtIn("bench-press")
        assertEquals("Bench press", bench.nameIn(Lang.EN))
        assertEquals("ベンチプレス", bench.nameIn(Lang.JA))
        assertTrue(Exercises.builtIn.all { it.name.isNotBlank() && !it.en.isNullOrBlank() })
        assertEquals(Exercises.builtIn.size, Exercises.builtIn.map { it.name }.distinct().size)
        assertEquals(Exercises.builtIn.size, Exercises.builtIn.map { it.en }.distinct().size)
        assertEquals(
            Exercises.builtIn.size * 2,
            Exercises.builtIn.flatMap { it.names }.distinct().size
        )
        assertTrue(bench.matches("bench") && bench.matches("ベンチ"))
    }

    @Test fun addedExerciseKeepsItsOneNameInEveryLanguage() {
        val own =
            Exercise(
                "${CUSTOM_ID_PREFIX}00000000-0000-0000-0000-000000000900",
                "斜め懸垂",
                Kind.BODYWEIGHT
            )
        assertEquals(own.nameIn(Lang.JA), own.nameIn(Lang.EN))
    }

    @Test fun datesAndMetricsFollowLocale() {
        // Dates follow the language and leave out the current year; the exact separators are the locale's to choose.
        val today = ymd("2026-11-19")
        dateText(ymd("2026-10-31"), today, Locale.JAPANESE, weekday = true).let {
            assertTrue(
                it,
                "10月31日" in it && "土" in it && "2026" !in it
            )
        }
        dateText(ymd("2026-10-31"), today, Locale.ENGLISH, weekday = true).let {
            assertTrue(
                it,
                "Oct 31" in it && "Sat" in it && "2026" !in it
            )
        }
        dateText(ymd("2025-10-31"), today, Locale.JAPANESE).let {
            assertTrue(
                it,
                "2025" in it && "10月31日" in it
            )
        }
        assertEquals("8 reps", Metric.MAX_REPS.text(8).resolve(resources(Locale.ENGLISH)))
        assertEquals(
            "1 min 15 s",
            Metric.TOTAL_DURATION.text(75).resolve(resources(Locale.ENGLISH))
        )
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-h800dp")
class EnglishAppFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun englishAppFlow() {
        compose.waitUntil(15000) {
            compose.onAllNodesWithText("Loading records").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText("Today · ", substring = true).assertExists()
        compose.awaitSetLines(0, "Set ")
        compose.openPicker("Other exercises", "Search exercises")
        compose.onAllNodes(
            hasText("Bench press") and hasAnyAncestor(isDialog())
        ).onFirst().performClick()
        compose.enterValues(
            "Weight (kg)" to "40",
            "Reps" to "10",
            change = "Change values",
            apply = "Apply"
        )
        compose.onNodeWithText("Record").performClick()
        compose.awaitSetLines(1, "Set ")
        compose.onNodeWithText("40 kg × 10 reps").assertExists()
        compose.onNodeWithContentDescription("Set 1").assertExists()
        compose.onNodeWithText("History").performClick()
        compose.onNodeWithText("By exercise").performClick()
        compose.onNodeWithText("Bench press").performClick()
        compose.onNodeWithText("Personal best (Max weight)").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Log").performClick()
        compose.onNodeWithContentDescription("Previous day").performClick()
        compose.onNodeWithText("Today").assertContentDescriptionEquals("Return to today")
            .performClick()
        compose.onNodeWithText("Today · ", substring = true).assertExists()
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Save backup").assertExists()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class WeightUnitDefaultTest {
    @Test fun defaultsFollowTheRegionsMeasurementSystem() {
        val myanmarExpected =
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) WeightUnit.LB else WeightUnit.KG
        listOf(
            Locale.US to WeightUnit.LB,
            Locale.forLanguageTag("en-LR") to WeightUnit.LB,
            Locale.forLanguageTag("my-MM") to myanmarExpected,
            Locale.UK to WeightUnit.KG,
            Locale.JAPAN to WeightUnit.KG,
            Locale.ENGLISH to WeightUnit.KG,
            null to WeightUnit.KG
        ).forEach { (locale, expected) ->
            assertEquals(
                "API ${Build.VERSION.SDK_INT}: $locale",
                expected,
                WeightUnit.systemDefault(locale)
            )
        }
    }
}
