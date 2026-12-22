package com.example.accounting_app

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.content.ComponentName
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.flow.MutableStateFlow
import java.lang.ref.WeakReference
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class PaymentNotificationListenerService : NotificationListenerService() {
    companion object {
        val connected = MutableStateFlow(false)
        val result = MutableStateFlow<String?>(null)

        private var listener = WeakReference<PaymentNotificationListenerService>(null)

        fun sync(context: android.content.Context) {
            val service = listener.get()
            if (service != null && connected.value) service.recoverAll()
            else reconnect(context)
        }

        fun reconnect(context: android.content.Context) {
            val settings = NotificationSettingsStore(context)
            if (connected.value || !settings.enabled || !settings.systemAccessEnabled()) return
            try {
                requestRebind(ComponentName(context, PaymentNotificationListenerService::class.java))
            } catch (_: SecurityException) {
                if (!settings.systemAccessEnabled()) settings.enabled = false
            }
        }
    }

    private val work = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writes = Mutex()

    override fun onListenerConnected() {
        super.onListenerConnected()
        listener = WeakReference(this)
        connected.value = true
        recoverAll()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (listener.get() === this) {
            listener.clear()
            connected.value = false
        }
        val settings = NotificationSettingsStore(applicationContext)
        if (!settings.systemAccessEnabled()) settings.enabled = false
        else reconnect(applicationContext)
    }

    override fun onDestroy() {
        if (listener.get() === this) {
            listener.clear()
            connected.value = false
        }
        work.cancel()
        super.onDestroy()
    }

    private fun allowed(pkg: String): Boolean {
        val settings = NotificationSettingsStore(applicationContext)
        if (!settings.enabled || pkg !in settings.allowedPackages()) return false
        if (!settings.systemAccessEnabled()) {
            settings.enabled = false
            return false
        }
        return settings.backgroundEnabled || MainActivity.inForeground
    }

    private fun recoverAll() {
        work.launch {
            writes.withLock {
                val settings = NotificationSettingsStore(applicationContext)
                if (!connected.value || !settings.enabled || settings.allowedPackages().isEmpty() ||
                    !settings.systemAccessEnabled() || (!settings.backgroundEnabled && !MainActivity.inForeground)) return@withLock
                val active = try {
                    activeNotifications ?: return@withLock
                } catch (_: RuntimeException) {
                    result.value = "通知补读暂不可用，请检查连接"
                    return@withLock
                }
                process(active.asList(), true)
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!allowed(sbn.packageName ?: return)) return
        work.launch { writes.withLock { process(listOf(sbn), false) } }
    }

    private fun process(items: List<StatusBarNotification>, replay: Boolean) {
        var added = 0
        var recognized = false
        try {
            NotificationImportDatabase(applicationContext).use { inbox ->
                for (sbn in items) {
                    if (!allowed(sbn.packageName) || sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) continue
                    val parsed = parse(sbn) ?: continue
                    recognized = true
                    val candidate = ImportCandidate(
                        sourcePackage = parsed.sourcePackage, amountInCents = parsed.amountInCents,
                        type = parsed.type, note = parsed.note, occurredAt = parsed.occurredAt,
                        confidence = parsed.confidence, dedupeKey = parsed.dedupeKey
                    )
                    if (allowed(sbn.packageName) && inbox.recoverNotification(candidate)) added++
                }
            }
            when {
                added > 0 -> result.value = if (replay) "自动补读 ${added} 笔，待确认" else "已添加到待确认账单"
                !replay -> result.value = if (recognized) "已跳过重复通知" else "已收到通知，未识别出明确的收支和金额"
            }
        } catch (_: android.database.sqlite.SQLiteException) {
            result.value = "候选账单保存失败，请检查存储空间"
        }
    }

    private fun parse(sbn: StatusBarNotification): ParsedPaymentNotification? {
        return try {
            parseNotification(sbn.notification, sbn.packageName, sbn.key, sbn.postTime)
        } catch (_: RuntimeException) {
            // A malformed remote bundle must not disconnect the listener.
            null
        }
    }

}

// Use only the newest message. Older chat history may contain unrelated payments.
internal fun parseNotification(notification: Notification, pkg: String, key: String, posted: Long): ParsedPaymentNotification? {
    val extras = notification.extras ?: return null
    fun field(name: String) = extras.getCharSequence(name)?.toString().orEmpty()
    val latest = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        ?.messages?.lastOrNull()
    val line = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.lastOrNull()?.toString()
    val title = field(Notification.EXTRA_TITLE_BIG).ifBlank { field(Notification.EXTRA_TITLE) }
    val body = latest?.text?.toString()?.takeIf { it.isNotBlank() } ?: line
    return PaymentNotificationParser.parse(
        pkg, key, title, body ?: field(Notification.EXTRA_TEXT),
        if (body == null) field(Notification.EXTRA_BIG_TEXT) else "",
        if (body == null) field(Notification.EXTRA_SUB_TEXT) else "",
        emptyList(), latest?.timestamp?.takeIf { it > 0 } ?: posted
    )
}
