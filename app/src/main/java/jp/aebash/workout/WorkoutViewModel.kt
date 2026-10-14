package jp.aebash.workout

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import java.util.UUID

class WorkoutViewModel(app: Application) : AndroidViewModel(app) {
    private val db = WorkoutDb.open(app)
    private val records = Records(db)
    private val healthWriter = AndroidHealthWriter(app)
    private val healthSync = HealthSync(db, healthWriter)
    var healthLinks by mutableStateOf<List<HealthLink>>(emptyList()); private set
    var healthAvailable by mutableStateOf(false); private set
    var healthGranted by mutableStateOf(false); private set
    var healthAvailability by mutableStateOf("未確認"); private set
    fun refreshHealth() { viewModelScope.launch {
        try {
            val status = healthWriter.availability()
            healthAvailable = status == androidx.health.connect.client.HealthConnectClient.SDK_AVAILABLE
            healthAvailability = when(status) {
                androidx.health.connect.client.HealthConnectClient.SDK_AVAILABLE -> "Health Connectを利用できます"
                androidx.health.connect.client.HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> "Health Connectの導入・更新が必要です"
                else -> "この端末ではHealth Connectを利用できません"
            }
            healthGranted = healthAvailable && healthWriter.permitted()
        } catch (e: Exception) { if (e is CancellationException) throw e; healthGranted = false; healthAvailability = "Health Connectに接続できません。ローカル記録は利用できます" }
    } }
    fun sendHealth(id: String, start: String, end: String, done: () -> Unit) = run(healthOperation = true) {
        healthSync.setTimes(id,start,end)
        healthSync.send(id)
        notice = "Health Connectへの送信が完了しました"
        done()
    }
    fun forgetDeletedHealth(id: String, done: () -> Unit) = run(healthOperation = true) {
        healthSync.forgetDeleted(id); notice = "確認に基づき端末の削除待ちを解除しました（HC操作なし）"; done()
    }
    fun deleteHealth(id: String, done: () -> Unit) = run(healthOperation = true) {
        healthSync.remove(id); notice = "Health Connectの対応記録を削除しました"; done()
    }
    var rows by mutableStateOf<List<SetRecord>>(emptyList()); private set
    var ready by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var notice by mutableStateOf<String?>(null); private set
    var pendingImport by mutableStateOf<List<SetRecord>?>(null); private set
    private var lastDuplicate: Long? = null
    init {
        viewModelScope.launch {
            try { healthSync.changes.collect { healthLinks = it } }
            catch (e: Exception) { if (e is CancellationException) throw e; error = "Health Connectの対応情報を読めません" }
        }
        viewModelScope.launch {
            try { records.changes.collect { rows = it; ready = true } }
            catch (e: Exception) { if (e is CancellationException) throw e; error = "記録を読めません。アプリを再起動してください。${e.message.orEmpty()}" }
        }
    }
    fun clearError() { error = null }
    fun clearNotice() { notice = null }
    private fun run(healthOperation: Boolean = false, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try { action() }
            catch (e: Exception) {
                if (e is CancellationException) throw e
                error = (if (healthOperation) "Health Connect処理が完了しませんでした。反映済みの可能性があります。連携画面の状態を確認して再試行してください。" else "処理が完了しませんでした。入力・保存先を確認してください。") + "\n${e.message.orEmpty()}"
            } finally { busy = false }
        }
    }
    fun save(s: SetRecord, editing: Boolean, done: () -> Unit) = run {
        records.save(s, editing)
        notice = if (editing) "訂正しました" else "1セット記録しました"
        done()
    }
    fun duplicate(s: SetRecord, date: String) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastDuplicate?.let { now - it < 700 } == true || busy || !ready) return
        lastDuplicate = now
        save(s.copy(id = UUID.randomUUID().toString(), date = date, position = 0), false) {}
    }
    fun delete(s: SetRecord, done: () -> Unit) = run { records.delete(s.id); notice = "削除しました"; done() }
    fun export(uri: Uri) = run {
        val text = Backup.encode(records.all())
        withContext(Dispatchers.IO) {
            val stream = getApplication<Application>().contentResolver.openOutputStream(uri, "wt") ?: error("ファイルを開けません")
            stream.use { it.write(text.toByteArray(Charsets.UTF_8)); it.flush() }
        }
        notice = "バックアップを書き出しました"
    }
    fun previewImport(uri: Uri) = run {
        pendingImport = withContext(Dispatchers.IO) {
            val input = getApplication<Application>().contentResolver.openInputStream(uri) ?: error("ファイルを開けません")
            input.use { Backup.decode(Backup.read(it)) }
        }
    }
    fun cancelImport() { if (!busy) pendingImport = null }
    fun restore() {
        val incoming = pendingImport ?: return
        run { val count = records.restore(incoming); pendingImport = null; notice = "$count 件を復元しました（同じ記録は重複しません）" }
    }
    override fun onCleared() { db.close() }
}
