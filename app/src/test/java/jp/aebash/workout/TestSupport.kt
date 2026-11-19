package jp.aebash.workout

import java.time.LocalDate

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick

// Shorthand for the many tests that concern sets only; production code always handles exercises too.
fun decodeSets(text: String): List<SetRecord> = Backup.decode(text).sets
fun Backup.encode(sets: List<SetRecord>): String = encode(BackupData(sets, emptyList()))
suspend fun Records.restore(sets: List<SetRecord>): Int = restore(BackupData(sets, emptyList()))
// A date written the ISO way.
fun ymd(text: String): LocalDate = LocalDate.parse(text)
// A built-in exercise by id.
val builtIns = Exercises.builtIn.associateBy { it.id }
fun builtIn(id: String): Exercise = builtIns.getValue(id)

// Opens the editor for a new set the way a user does: the bottom button, then the exercise in the picker.
fun SemanticsNodeInteractionsProvider.startSet(exercise: String = "ベンチプレス") {
    onNodeWithText("種目を追加").performClick()
    onAllNodes(hasText(exercise) and hasAnyAncestor(isDialog())).onFirst().performClick()
}

// Waits until the day on screen shows exactly this many set lines; each is read out by its number ("1 セット目", "Set 1").
fun androidx.compose.ui.test.junit4.ComposeTestRule.awaitSetLines(count: Int, label: String = "セット目") =
    waitUntil(15000) { onAllNodes(androidx.compose.ui.test.hasContentDescription(label, substring = true)).fetchSemanticsNodes().size == count }

// A date as the Japanese screens show it, against the given today (the real one when left out).
fun ja(date: String, today: String? = null, weekday: Boolean = false): String =
    dateText(ymd(date), today?.let(::ymd) ?: LocalDate.now(), java.util.Locale.JAPANESE, weekday)
