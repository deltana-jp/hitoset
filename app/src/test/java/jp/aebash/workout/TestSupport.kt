package jp.aebash.workout

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick

// Shorthand for the many tests that concern sets only; production code always handles exercises too.
fun decodeSets(text: String): List<SetRecord> = Backup.decode(text).sets
fun Backup.encode(sets: List<SetRecord>): String = encode(sets, emptyList())
suspend fun Records.restore(sets: List<SetRecord>): Int = restore(sets, emptyList())

// Opens the editor for a new set the way a user does: the bottom button, then the exercise in the picker.
fun SemanticsNodeInteractionsProvider.startSet(exercise: String = "ベンチプレス") {
    onNodeWithText("＋ 種目を追加").performClick()
    onAllNodes(hasText(exercise) and hasAnyAncestor(isDialog())).onFirst().performClick()
}
