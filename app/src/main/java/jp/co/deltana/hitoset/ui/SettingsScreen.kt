package jp.co.deltana.hitoset.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import jp.co.deltana.hitoset.R

private const val DISABLED_ALPHA = 0.38f
private const val FEEDBACK_EMAIL = "support@deltana.co.jp"

@Composable fun SettingsScreen(
    enabled: Boolean,
    onExport: () -> Unit,
    onRestore: () -> Unit,
    onFeedback: () -> Unit,
    onFeedbackAddressCopied: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val version = remember {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }
    var showLicenses by rememberSaveable { mutableStateOf(false) }

    Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
        SectionHeading(stringResource(R.string.backup_title))
        ActionRow(
            title = stringResource(R.string.export_json),
            supporting = stringResource(R.string.backup_format_note),
            enabled = enabled,
            onClick = onExport
        )
        // What a restore replaces is said in the dialog that asks before it does.
        ActionRow(
            title = stringResource(R.string.restore_json),
            supporting = null,
            enabled = enabled,
            onClick = onRestore
        )
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        SectionHeading(stringResource(R.string.about_title))
        ListItem(
            headlineContent = { Text(stringResource(R.string.about_version, version)) }
        )
        ActionRow(
            title = stringResource(R.string.about_licenses),
            supporting = null,
            enabled = true,
            onClick = { showLicenses = true }
        )
        val subject = stringResource(R.string.feedback_subject, version)
        ActionRow(
            title = stringResource(R.string.feedback_title),
            supporting = FEEDBACK_EMAIL,
            enabled = true,
            onClick = {
                onFeedback()
                val mailtoUri = Uri.parse(
                    "mailto:$FEEDBACK_EMAIL?subject=${Uri.encode(subject)}"
                )
                val intent = Intent(Intent.ACTION_SENDTO, mailtoUri)
                    .putExtra(Intent.EXTRA_SUBJECT, subject)
                try {
                    context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    context.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText(FEEDBACK_EMAIL, FEEDBACK_EMAIL))
                    if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
                        onFeedbackAddressCopied()
                    }
                }
            }
        )
    }
    if (showLicenses) LicensesDialog(onDismiss = { showLicenses = false })
}

@Composable
private fun LicensesDialog(onDismiss: () -> Unit) {
    val resources = LocalResources.current
    val paragraphs = remember {
        resources.openRawResource(R.raw.licenses).bufferedReader().use { it.readText() }
            .split(Regex("\\R{2,}"))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.about_licenses)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(paragraphs) { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        }
    )
}

@Composable private fun SectionHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp).semantics {
            heading()
        }
    )
}

// A disabled row is drawn faded, as a disabled button would be.
@Composable
private fun ActionRow(title: String, supporting: String?, enabled: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = supporting?.let { { Text(it) } },
        modifier = Modifier.clickable(
            enabled = enabled,
            role = Role.Button,
            onClick = onClick
        ).alpha(if (enabled) 1f else DISABLED_ALPHA)
    )
}
