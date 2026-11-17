package jp.aebash.workout

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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
        Button(onClick = onExport, enabled = vm.ready && !vm.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.export_json)) }
        OutlinedButton(onClick = onRestore, enabled = vm.ready && !vm.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.restore_json)) }
        Text(stringResource(R.string.restore_note))
        Text(stringResource(R.string.units_note), style = MaterialTheme.typography.bodySmall)
    }
}
