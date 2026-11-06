package jp.aebash.workout

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.HealthConnectClient
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.*

class HealthPrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { HitoTheme { Surface { Column(Modifier.padding(24.dp).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.hc_privacy_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.hc_privacy))
            Button(onClick = { finish() }) { Text(stringResource(R.string.close)) }
        } } } }
    }
}
@Composable fun HealthPanel(vm: WorkoutViewModel, close: () -> Unit) {
    val context = LocalContext.current
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmForget by remember { mutableStateOf<HealthLink?>(null) }
    var confirmDelete by remember { mutableStateOf<HealthLink?>(null) }
    var launchError by remember { mutableStateOf<Int?>(null) }
    val permissions = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        vm.refreshHealth()
    }
    LaunchedEffect(Unit) { vm.refreshHealth() }
    // Permissions can also change while Settings is open.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) vm.refreshHealth()
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }
    Dialog(onDismissRequest = { if (!vm.busy) close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().fillMaxHeight(.94f).padding(8.dp), shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(16.dp)) {
                Text("Health Connect", style = MaterialTheme.typography.headlineSmall)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.hc_privacy))
                    Text(vm.healthAvailability.str())
                    Text(stringResource(R.string.hc_permission, stringResource(if (vm.healthGranted) R.string.hc_permission_granted else R.string.hc_permission_denied)))
                    if (vm.healthAvailable) OutlinedButton(onClick = {
                        try { permissions.launch(AndroidHealthWriter.permissions) }
                        catch (_: Exception) { launchError = R.string.hc_err_permission_screen }
                    }, enabled = !vm.busy) { Text(stringResource(R.string.hc_check_permission)) }
                    OutlinedButton(onClick = {
                        try {
                            val intent = if (vm.healthAvailable) Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
                            else Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata"))
                            context.startActivity(intent)
                        } catch (_: Exception) { launchError = R.string.hc_err_settings }
                    }) { Text(stringResource(R.string.hc_settings)) }
                    launchError?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                    Text(stringResource(R.string.hc_scope_note))
                    Text(stringResource(R.string.hc_restore_note))
                    vm.healthLinks.filter { it.deleted }.forEach { link ->
                        Card { Column(Modifier.padding(12.dp)) {
                            Text(stringResource(R.string.hc_delete_pending_item, link.start.ifBlank { link.setId }))
                            Text(stringResource(R.string.hc_may_remain))
                            Text(stringResource(R.string.hc_ids, link.clientId, link.recordId.ifBlank { stringResource(R.string.hc_no_response) }))
                            OutlinedButton(onClick = { confirmDelete = link }, enabled = !vm.busy) { Text(stringResource(R.string.hc_retry_delete)) }
                            TextButton(onClick = { confirmForget = link }, enabled = !vm.busy) { Text(stringResource(R.string.hc_confirmed_deleted)) }
                        } }
                    }
                    vm.rows.forEach { row ->
                        val link = vm.healthLinks.find { it.setId == row.id }
                        Card { Column(Modifier.padding(12.dp)) {
                            Text("${row.date} · ${Exercises.get(row.exerciseId).label()}")
                            Text(row.summary().str())
                            Text(stringResource(HealthMapping.status(row,link).label))
                            if (link != null) Text(stringResource(R.string.hc_ids, link.clientId, link.recordId.ifBlank { stringResource(R.string.hc_not_received) }), style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(onClick = { selected = row.id }, enabled = !vm.busy && link?.deleted != true) { Text(stringResource(R.string.hc_review)) }
                            if (link?.attempted == true && !link.deleted) TextButton(onClick = { confirmDelete = link }, enabled = !vm.busy) { Text(stringResource(R.string.hc_delete_remote)) }
                        } }
                    }
                }
                TextButton(onClick = close, enabled = !vm.busy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.close)) }
            }
        }
    }
    confirmForget?.let { link -> AlertDialog(onDismissRequest = { if (!vm.busy) confirmForget = null },
        title = { Text(stringResource(R.string.hc_forget_title)) },
        text = { Text(stringResource(R.string.hc_forget_body)) },
        confirmButton = { TextButton(onClick = { vm.forgetDeletedHealth(link.setId) { confirmForget = null } }, enabled = !vm.busy) { Text(stringResource(R.string.hc_forget_confirm)) } },
        dismissButton = { TextButton(onClick = { confirmForget = null }, enabled = !vm.busy) { Text(stringResource(R.string.cancel)) } }) }
    selected?.let { id -> vm.rows.find { it.id == id }?.let { row ->
        HealthTimeEditor(row, vm.healthLinks.find { it.setId == id }, vm, { selected = null })
    } }
    confirmDelete?.let { link -> AlertDialog(onDismissRequest = { if (!vm.busy) confirmDelete = null }, title = { Text(stringResource(R.string.hc_delete_title)) },
        text = { Text(stringResource(R.string.hc_delete_body)) },
        confirmButton = { TextButton(onClick = { vm.deleteHealth(link.setId) { confirmDelete = null } }, enabled = !vm.busy) { Text(stringResource(R.string.hc_delete_confirm)) } },
        dismissButton = { TextButton(onClick = { confirmDelete = null }, enabled = !vm.busy) { Text(stringResource(R.string.cancel)) } }) }
}
@Composable fun HealthTimeEditor(row: SetRecord, link: HealthLink?, vm: WorkoutViewModel, close: () -> Unit) {
    fun parsed(value: String?) = value?.takeIf { it.isNotBlank() }?.let(OffsetDateTime::parse)
    val context = LocalContext.current
    val oldStart = parsed(link?.start); val oldEnd = parsed(link?.end)
    var start by rememberSaveable(row.id) { mutableStateOf(oldStart?.toLocalTime()?.toString() ?: "") }
    var end by rememberSaveable(row.id) { mutableStateOf(oldEnd?.toLocalTime()?.toString() ?: "") }
    var endDate by rememberSaveable(row.id) { mutableStateOf(oldEnd?.toLocalDate()?.toString() ?: row.date) }
    var startOffset by rememberSaveable(row.id) { mutableStateOf(oldStart?.offset?.toString() ?: OffsetDateTime.now().offset.toString()) }
    var endOffset by rememberSaveable(row.id) { mutableStateOf(oldEnd?.offset?.toString() ?: OffsetDateTime.now().offset.toString()) }
    var error by rememberSaveable(row.id) { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Pair<String,String>?>(null) }
    val pickEnd = rememberDatePicker(endDate) { endDate = it }
    Dialog(onDismissRequest = { if (!vm.busy) close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().fillMaxHeight(.94f).imePadding().padding(8.dp), shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.hc_time_title), style = MaterialTheme.typography.titleLarge)
                Text("${row.date} · ${Exercises.get(row.exerciseId).label()}\n${row.summary().str()}")
                Text(stringResource(R.string.hc_time_note))
                TextButton(onClick = {
                    val t = runCatching { LocalTime.parse(start) }.getOrDefault(LocalTime.NOON)
                    android.app.TimePickerDialog(context, { _, h, m -> start = LocalTime.of(h,m,t.second).toString() }, t.hour,t.minute,true).show()
                }, enabled = !vm.busy) { Text(stringResource(R.string.hc_pick_start)) }
                OutlinedTextField(start,{ start=it },label={ Text(stringResource(R.string.hc_start_label, row.date)) },singleLine=true,enabled=!vm.busy)
                TextButton(onClick=pickEnd,enabled=!vm.busy) { Text(stringResource(R.string.hc_end_date, endDate)) }
                TextButton(onClick = {
                    val t = runCatching { LocalTime.parse(end) }.getOrDefault(LocalTime.NOON)
                    android.app.TimePickerDialog(context, { _, h, m -> end = LocalTime.of(h,m,t.second).toString() }, t.hour,t.minute,true).show()
                }, enabled = !vm.busy) { Text(stringResource(R.string.hc_pick_end)) }
                OutlinedTextField(end,{ end=it },label={ Text(stringResource(R.string.hc_end_label)) },singleLine=true,enabled=!vm.busy)
                Text(stringResource(R.string.hc_offset_note))
                OutlinedTextField(startOffset,{startOffset=it},label={Text(stringResource(R.string.hc_start_offset))},singleLine=true,enabled=!vm.busy)
                OutlinedTextField(endOffset,{endOffset=it},label={Text(stringResource(R.string.hc_end_offset))},singleLine=true,enabled=!vm.busy)
                if (error) Text(stringResource(R.string.hc_time_error),color=MaterialTheme.colorScheme.error)
                Button(onClick={
                    try {
                        val a=OffsetDateTime.of(LocalDate.parse(row.date),LocalTime.parse(start),ZoneOffset.of(startOffset)).toString()
                        val b=OffsetDateTime.of(LocalDate.parse(endDate),LocalTime.parse(end),ZoneOffset.of(endOffset)).toString()
                        HealthMapping.times(row,a,b); preview=a to b; error=false
                    } catch (_: Exception) { error=true }
                },enabled=!vm.busy) { Text(stringResource(R.string.hc_preview)) }
                TextButton(onClick=close,enabled=!vm.busy) { Text(stringResource(R.string.cancel)) }
            }
        }
    }
    preview?.let { (a,b) ->
        val segment=HealthMapping.segmentType(row)
        AlertDialog(onDismissRequest={if(!vm.busy)preview=null},title={Text(stringResource(R.string.hc_send_title))},
            text={Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.hc_send_record, HealthMapping.title(row, currentLang()), a, b, stringResource(HealthMapping.sessionLabel(row)), HealthMapping.sessionType(row)))
                Text(if(segment==null) stringResource(R.string.hc_no_segment) else stringResource(R.string.hc_segment, segment, if(row.perSide || row.reps==null) stringResource(R.string.hc_reps_unspecified) else row.reps.toString()))
                Text(stringResource(R.string.hc_send_source, context.applicationInfo.loadLabel(context.packageManager), context.packageName))
                Text(stringResource(R.string.hc_send_update_note))
            }},confirmButton={TextButton(onClick={vm.sendHealth(row.id,a,b){preview=null;close()}},enabled=!vm.busy && vm.healthGranted){Text(stringResource(R.string.hc_send_confirm))}},
            dismissButton={TextButton(onClick={preview=null},enabled=!vm.busy){Text(stringResource(R.string.back))}})
    }
}
