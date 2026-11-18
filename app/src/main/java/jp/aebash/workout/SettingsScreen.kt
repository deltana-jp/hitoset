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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource

// Backup and app info, a page apart from the day-to-day recording screens.
@Composable fun SettingsScreen(enabled: Boolean, onBack: () -> Unit, onExport: () -> Unit, onRestore: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        BackHeader(stringResource(R.string.settings), stringResource(R.string.settings_back), onBack)
        Text(stringResource(R.string.backup_title), style = MaterialTheme.typography.titleMedium)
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

// A page title with the way back before it, as in a top app bar; actions go after the title.
@Composable fun BackHeader(title: String, backLabel: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.offset(x = (-12).dp)) { Icon(painterResource(R.drawable.ic_back), contentDescription = backLabel) }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        actions()
    }
}
