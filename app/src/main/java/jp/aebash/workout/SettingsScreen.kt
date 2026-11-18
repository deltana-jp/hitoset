package jp.aebash.workout

import androidx.compose.foundation.layout.*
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
@Composable fun SettingsScreen(storedCount: Int, enabled: Boolean, onBack: () -> Unit, onExport: () -> Unit, onRestore: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.settings_back)) }
        Text(stringResource(R.string.settings), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.backup_title), style = MaterialTheme.typography.titleMedium)
        Text(pluralStringResource(R.plurals.backup_stored, storedCount, storedCount))
        Text(stringResource(R.string.backup_format_note), style = MaterialTheme.typography.bodySmall)
        Button(onClick = onExport, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.export_json)) }
        OutlinedButton(onClick = onRestore, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.restore_json)) }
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
