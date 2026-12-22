package com.example.accounting_app

import android.app.Application
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import java.io.File

class LedgerModel(app: Application) : AndroidViewModel(app) {
    private val ledger = TransactionDatabase(app)
    private val inbox = NotificationImportDatabase(app)
    private val io = Dispatchers.IO.limitedParallelism(1)
    val settings = NotificationSettingsStore(app)
    val ocr = LocalOcr(app)
    private val prefs = app.getSharedPreferences("ocr_settings", 0)
    var camera by mutableStateOf(prefs.getBoolean("camera_visible", true))
        private set
    var gallery by mutableStateOf(prefs.getBoolean("gallery_visible", true))
        private set
    var access by mutableStateOf(false)
    var enabled by mutableStateOf(false)
    var background by mutableStateOf(settings.backgroundEnabled)
    var allowed by mutableStateOf(settings.allowedPackages())
    var entries by mutableStateOf(emptyList<Entry>())
        private set
    var candidates by mutableStateOf(emptyList<ImportCandidate>())
        private set
    var scanning by mutableStateOf(false)
    var saving by mutableStateOf(false)
    var loadError by mutableStateOf(false)
    var scanned by mutableStateOf(emptyList<ImportCandidate>())

    init {
        viewModelScope.launch {
            NotificationImportDatabase.changes.collect { refreshInbox() }
        }
        viewModelScope.launch(io) {
            ocr.cache.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86400000L }
                ?.forEach { it.delete() }
        }
    }

    fun visibility(photo: Boolean, value: Boolean) {
        if (photo) camera = value else gallery = value
        prefs.edit().putBoolean(if (photo) "camera_visible" else "gallery_visible", value).apply()
    }
    fun message(text: String) = Toast.makeText(getApplication(), text, Toast.LENGTH_SHORT).show()
    fun reload() {
        access = settings.systemAccessEnabled()
        if (!access && settings.enabled) settings.enabled = false
        enabled = settings.enabled
        if (enabled) PaymentNotificationListenerService.sync(getApplication())
        viewModelScope.launch {
            refreshLedger()
            refreshInbox()
        }
    }
    private suspend fun refreshLedger() {
        runCatching { withContext(io) { ledger.read() } }
            .onSuccess { entries = it; loadError = false }.onFailure { loadError = true }
    }
    private suspend fun refreshInbox() {
        runCatching { withContext(io) { inbox.pending() } }
            .onSuccess { candidates = it }.onFailure { message("候选账单读取失败") }
    }
    private fun write(done: () -> Unit, operation: () -> Unit) {
        if (saving) return
        saving = true
        viewModelScope.launch {
            try {
                withContext(io) { operation() }
                refreshLedger()
                refreshInbox()
                done()
            } catch (_: Exception) {
                message("写入失败，请重试")
            } finally {
                saving = false
            }
        }
    }
    fun save(entry: Entry, existing: Entry?, candidate: ImportCandidate?, done: () -> Unit) = write(done) {
        if (candidate == null) ledger.save(entry, existing != null)
        else inbox.confirm(ledger, candidate, entry, existing?.id)
    }
    fun change(ids: Set<String>, action: TransactionDatabase.Action, done: () -> Unit) =
        write(done) { ledger.change(ids, action) }
    fun ignore(id: String) = write({}) { inbox.ignore(id) }
    fun scan(uri: Uri? = null, photo: File? = null) {
        if (scanning) {
            photo?.delete()
            return message("正在识别上一张图片")
        }
        scanning = true
        viewModelScope.launch {
            try {
                val results = ocr.read(uri, photo)
                if (results.isEmpty()) message("未识别到有效金额，请核对图片或手动填写")
                else {
                    val fresh = withContext(io) { inbox.insertAll(results) }
                    if (fresh.isEmpty()) message("已导入过这张图片，请查看待确认账单")
                    else scanned = fresh
                    refreshInbox()
                }
            } catch (_: Exception) {
                message("本地识别失败，请重试或手动填写")
            } finally {
                scanning = false
            }
        }
    }
    override fun onCleared() {
        CoroutineScope(io).launch {
            ledger.close()
            inbox.close()
        }
    }
}
