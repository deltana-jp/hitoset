package jp.co.deltana.hitoset.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import jp.co.deltana.hitoset.R
import jp.co.deltana.hitoset.data.BackupData
import jp.co.deltana.hitoset.model.UiText
import jp.co.deltana.hitoset.model.text

@Composable fun RestoreDialog(
    data: BackupData,
    enabled: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val sets = data.sets.size
    val exercises = data.customExercises.size
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pluralStringResource(R.plurals.restore_title, sets, sets)) },
        text = {
            val includes = if (exercises == 0) {
                ""
            } else {
                pluralStringResource(R.plurals.restore_includes_exercises, exercises, exercises)
            }
            Text(includes + stringResource(R.string.restore_body))
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = enabled) {
                Text(stringResource(R.string.restore_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = enabled) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable fun DiscardDialog(onDiscard: () -> Unit, onKeep: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeep,
        title = { Text(stringResource(R.string.discard_title)) },
        confirmButton = {
            TextButton(onClick = onDiscard) { Text(stringResource(R.string.discard)) }
        },
        dismissButton = {
            TextButton(onClick = onKeep) { Text(stringResource(R.string.keep_editing)) }
        }
    )
}

@Composable fun ErrorDialog(message: UiText, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.error_title)) },
        text = { Text(message.str()) },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        }
    )
}
