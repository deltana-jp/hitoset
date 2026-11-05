package jp.aebash.workout

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable fun BackupScreen(vm: WorkoutViewModel, today: String, onExport: () -> Unit, onRestore: () -> Unit, onHealthPanel: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("バックアップ", style = MaterialTheme.typography.titleLarge)
        Text("${vm.rows.size} セットを端末に保存中。ログインや通信はありません。端末の故障やアプリ削除に備えて、定期的に書き出してください。")
        Button(onClick = onExport, enabled = vm.ready && !vm.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("JSONを書き出す") }
        OutlinedButton(onClick = onRestore, enabled = vm.ready && !vm.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("JSONから復元する") }
        Text("復元は追加方式です。同じID・内容の記録はスキップし、同じIDで内容が違う場合は全件を取り消します。今の記録を上書きしません。")
        HorizontalDivider()
        Text("Health Connect", style = MaterialTheme.typography.titleMedium)
        Text("実際の開始・終了時刻を確認した1セットだけ、端末内Health Connectへ送信できます。編集・削除後はここから反映してください。")
        Button(onClick = onHealthPanel, enabled = vm.ready && !vm.busy) { Text("連携・送信状態を確認") }
        if (vm.healthLinks.any { it.deleted || it.attempted && vm.rows.find { row -> row.id == it.setId }?.let { row -> !HealthMapping.isSent(row, it) } == true }) Text("Health Connectへの変更／削除反映待ちがあります")
        Text("ダンベルは片手分のkg、左右は片側の回数として記録します。時間種目は秒で保存します。", style = MaterialTheme.typography.bodySmall)
    }
}
