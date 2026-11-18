package jp.aebash.workout

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

// 日常の記録操作から分離したバックアップ設定。
@Composable fun SettingsScreen(vm: WorkoutViewModel, onBack: () -> Unit, onExport: () -> Unit, onRestore: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.settings_back)) }
        Text(stringResource(R.string.settings), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.backup_title), style = MaterialTheme.typography.titleMedium)
        Text(pluralStringResource(R.plurals.backup_stored, vm.rows.size, vm.rows.size))
        Text(stringResource(R.string.backup_format_note), style = MaterialTheme.typography.bodySmall)
        Button(onClick = onExport, enabled = vm.ready && !vm.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.export_json)) }
        OutlinedButton(onClick = onRestore, enabled = vm.ready && !vm.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.restore_json)) }
        Text(stringResource(R.string.restore_note))
        About()
    }
}

// Version, how data is handled, and the notices the bundled libraries require.
@Composable private fun About() {
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    var licenses by rememberSaveable { mutableStateOf(false) }
    HorizontalDivider()
    Text(stringResource(R.string.about_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.about_version, version))
    Text(stringResource(R.string.about_privacy))
    OutlinedButton(onClick = { licenses = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.about_licenses)) }
    if (licenses) {
        val text = remember { context.resources.openRawResource(R.raw.licenses).bufferedReader().use { it.readText() } }
        AlertDialog(onDismissRequest = { licenses = false }, title = { Text(stringResource(R.string.about_licenses)) },
            text = { Text(text, Modifier.verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodySmall) },
            confirmButton = { TextButton(onClick = { licenses = false }) { Text(stringResource(R.string.close)) } })
    }
}

@Composable fun ExportReview(plan: ExportPlan, busy: Boolean, onConfirm: () -> Unit, onClose: () -> Unit) {
    AlertDialog(onDismissRequest = { if (!busy) onClose() }, title = { Text(stringResource(R.string.export_review_title)) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.export_review_counts, plan.exportedCount, plan.excluded.size))
            Text(stringResource(R.string.export_review_body))
            if (plan.exportedCount == 0) Text(stringResource(R.string.export_nothing_valid))
            LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(plan.excluded) { excluded ->
                    Column {
                        Text(excluded.record.date, style = MaterialTheme.typography.labelLarge)
                        Text(Exercises.get(excluded.record.exerciseId).label())
                        Text(stringResource(R.string.export_excluded_identity, excluded.record.id, excluded.record.exerciseId), style = MaterialTheme.typography.bodySmall)
                        Text(excluded.reason.str(), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = onConfirm, enabled = !busy && plan.exportedCount > 0) { Text(stringResource(R.string.export_valid_only)) } },
        dismissButton = { TextButton(onClick = onClose, enabled = !busy) { Text(stringResource(R.string.cancel)) } })
}
