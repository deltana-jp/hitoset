package jp.co.deltana.hitoset

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import java.time.LocalDate
import java.util.Locale
import jp.co.deltana.hitoset.data.Backup
import jp.co.deltana.hitoset.data.BackupData
import jp.co.deltana.hitoset.data.Records
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.Exercises
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.model.text
import jp.co.deltana.hitoset.ui.dateText
import jp.co.deltana.hitoset.ui.label

// Shorthand for the many tests that concern sets only; production code always handles exercises too.
fun decodeSets(text: String): List<SetRecord> = Backup.decode(text).sets
fun Backup.encode(sets: List<SetRecord>): String = encode(BackupData(sets, emptyList()))
suspend fun Records.restore(sets: List<SetRecord>): Int = restore(BackupData(sets, emptyList()))

// A date written the ISO way.
fun ymd(text: String): LocalDate = LocalDate.parse(text)

fun testId(n: Int): String = "00000000-0000-0000-0000-%012d".format(n)
fun testSet(
    n: Int,
    date: LocalDate,
    exerciseId: String = "bench-press",
    weightMilli: Long? = 40000,
    reps: Int? = 8,
    seconds: Int? = null,
    warmup: Boolean = false,
    createdAt: Long = 1_700_000_000_000L + n * 1000L,
    weightUnit: WeightUnit? = weightMilli?.let { WeightUnit.KG }
) = SetRecord(
    testId(n),
    date,
    exerciseId,
    weightMilli,
    weightUnit,
    reps,
    seconds,
    null,
    warmup,
    createdAt
)

// A built-in exercise by id.
val builtIns = Exercises.builtIn.associateBy { it.id }
fun builtIn(id: String): Exercise = builtIns.getValue(id)

// Chooses the exercise to record the way a user does: other exercises, then the exercise in the picker.
fun SemanticsNodeInteractionsProvider.startSet(exercise: String = "ベンチプレス") {
    openPicker()
    onNodeWithText("種目名で検索").performTextInput(exercise)
    onAllNodes(
        hasText(exercise) and hasAnyAncestor(isDialog()) and
            !androidx.compose.ui.test.hasSetTextAction()
    ).onFirst().performClick()
}

// Waits until the day on screen shows exactly this many set lines; each is read out by its number ("1 セット目", "Set 1").
fun ComposeTestRule.awaitSetLines(count: Int, label: String = "セット目") = waitUntil(15000) {
    onAllNodes(
        androidx.compose.ui.test.hasContentDescription(label, substring = true)
    ).fetchSemanticsNodes().size == count
}

// A date as the Japanese screens show it, against the given today (the real one when left out).
fun ja(date: String, today: String? = null, weekday: Boolean = false): String =
    dateText(ymd(date), today?.let(::ymd) ?: LocalDate.now(), Locale.JAPANESE, weekday)

// With nothing recorded the picker opens by itself; otherwise it opens from other exercises.
fun SemanticsNodeInteractionsProvider.openPicker(
    other: String = "ほかの種目",
    search: String = "種目名で検索"
) {
    if (onAllNodes(hasText(search)).fetchSemanticsNodes().isEmpty()) {
        onNodeWithText(other).performClick()
    }
}
fun SemanticsNodeInteractionsProvider.closePicker(
    close: String = "閉じる",
    search: String = "種目名で検索"
) {
    if (onAllNodes(hasText(search)).fetchSemanticsNodes().isNotEmpty()) {
        onNodeWithText(close).performClick()
    }
}

fun hasClickLabel(label: String) = SemanticsMatcher("click label $label") {
    it.config.getOrNull(SemanticsActions.OnClick)?.label == label
}

// Sets the values in the sheet, which opens by itself when there is nothing to start from.
fun SemanticsNodeInteractionsProvider.enterValues(
    vararg fields: Pair<String, String>,
    change: String = "値を変える",
    apply: String = "決定"
) {
    if (onAllNodes(hasText(apply)).fetchSemanticsNodes().isEmpty()) {
        onNode(hasClickLabel(change)).performClick()
    }
    fields.forEach { (label, value) -> onNodeWithText(label).performTextReplacement(value) }
    onNodeWithText(apply).performClick()
}
