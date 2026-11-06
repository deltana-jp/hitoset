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

@Composable fun BackupScreen(vm: WorkoutViewModel, today: String, onExport: () -> Unit, onRestore: () -> Unit, onHealthPanel: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.tab_backup), style = MaterialTheme.typography.titleLarge)
        Text(pluralStringResource(R.plurals.backup_stored, vm.rows.size, vm.rows.size))
        Button(onClick = onExport, enabled = vm.ready && !vm.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.export_json)) }
        OutlinedButton(onClick = onRestore, enabled = vm.ready && !vm.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.restore_json)) }
        Text(stringResource(R.string.restore_note))
        HorizontalDivider()
        Text("Health Connect", style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.hc_backup_note))
        Button(onClick = onHealthPanel, enabled = vm.ready && !vm.busy) { Text(stringResource(R.string.hc_open_panel)) }
        if (vm.healthLinks.any { it.deleted || it.attempted && vm.rows.find { row -> row.id == it.setId }?.let { row -> !HealthMapping.isSent(row, it) } == true }) Text(stringResource(R.string.hc_changes_pending))
        Text(stringResource(R.string.units_note), style = MaterialTheme.typography.bodySmall)
    }
}
