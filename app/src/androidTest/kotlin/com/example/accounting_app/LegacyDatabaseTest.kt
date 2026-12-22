package com.example.accounting_app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class LegacyDatabaseTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun preserveAllThreeVersions() {
        for (version in 1..3) {
            val name = "fixture-" + UUID.randomUUID()
            val now = System.currentTimeMillis()
            try {
                app.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
                    old.execSQL("""CREATE TABLE transactions(id TEXT PRIMARY KEY NOT NULL, note TEXT NOT NULL,
                        category_id TEXT NOT NULL, category_name TEXT NOT NULL, amount_in_cents INTEGER NOT NULL,
                        date INTEGER NOT NULL, icon_code_point INTEGER NOT NULL, type TEXT NOT NULL)""")
                    old.execSQL("INSERT INTO transactions VALUES ('transaction-123','测试','food','餐饮',12345,123456,123,'expense')")
                    if (version >= 2) {
                        old.execSQL("ALTER TABLE transactions ADD COLUMN deleted_at INTEGER")
                        old.execSQL("UPDATE transactions SET deleted_at=?", arrayOf(now))
                    }
                    if (version >= 3) old.execSQL("ALTER TABLE transactions ADD COLUMN pending_confirmation INTEGER NOT NULL DEFAULT 1")
                    old.version = version
                }
                TransactionDatabase(app, name).use { db ->
                    val entry = db.read(now).single()
                    assertEquals("transaction-123", entry.id)
                    assertEquals(12345L, entry.cents)
                    assertEquals(123456L, entry.date)
                    assertEquals(version == 3, entry.pending)
                    assertEquals(version >= 2, entry.deletedAt == now)
                    val ids = setOf(entry.id)
                    if (version >= 2) db.change(ids, TransactionDatabase.Action.Restore)
                    db.save(entry.copy(cents = 555), true)
                    val updated = db.read().single()
                    assertEquals(555L, updated.cents)
                    assertFalse(updated.pending)
                    assertNull(updated.deletedAt)
                    db.change(ids, TransactionDatabase.Action.Trash)
                    assertTrue(db.read(now + 8 * 86400000L).isEmpty())
                }
            } finally { app.deleteDatabase(name) }
        }
    }

    @Test fun messagingStyleUsesLatestPaymentOnly() {
        val style = androidx.core.app.NotificationCompat.MessagingStyle(
            androidx.core.app.Person.Builder().setName("我").build()
        )
        val sender = androidx.core.app.Person.Builder().setName("支付助手").build()
        style.addMessage("已支付 88元", 1000L, sender)
        style.addMessage("收款到账 15.09元", 2000L, sender)
        val builder = androidx.core.app.NotificationCompat.Builder(app, "fixture").setStyle(style)
        val parsed = requireNotNull(parseNotification(builder.build(), "com.tencent.mm", "key", 3000L))
        assertEquals(1509L, parsed.amountInCents)
        assertEquals("income", parsed.type)
        assertEquals(2000L, parsed.occurredAt)
        style.addMessage("您有一条新消息", 4000L, sender)
        assertNull(parseNotification(builder.build(), "com.tencent.mm", "key", 5000L))
    }

    @Test fun recoveryKeepsOriginalTimeAndRespectsPreviousDecisions() {
        val name = "fixture-" + UUID.randomUUID()
        val pending = name + "-recovery"
        val item = ImportCandidate(sourcePackage = "com.eg.android.AlipayGphone", amountInCents = 1680L,
            type = "expense", note = "支付宝", occurredAt = 1000L, confidence = .78, dedupeKey = "original")
        fun replay() = item.copy(id = "replay", dedupeKey = "updated-format")
        try {
            TransactionDatabase(app, name).use { ledger ->
                NotificationImportDatabase(app, pending).use { inbox ->
                    assertTrue(inbox.recoverNotification(item))
                    assertEquals(item, inbox.pending().single())
                    assertFalse(inbox.recoverNotification(replay()))
                    inbox.confirm(ledger, item, item.draft())
                    assertFalse(inbox.recoverNotification(replay()))
                    val other = item.copy(id = "later", occurredAt = 2000L, dedupeKey = "later")
                    assertTrue(inbox.recoverNotification(other))
                    inbox.ignore(other.id)
                    assertFalse(inbox.recoverNotification(other.copy(id = "retry", dedupeKey = "retry")))
                    assertTrue(inbox.pending().isEmpty())
                    assertEquals(1000L, ledger.read().single().date)
                }
            }
        } finally {
            app.deleteDatabase(name)
            app.deleteDatabase(pending)
        }
    }

    @Test fun legacyNotificationAndAtomicConfirmation() {
        val name = "fixture-" + UUID.randomUUID()
        val pending = name + "-inbox"
        try {
            app.openOrCreateDatabase(pending, Context.MODE_PRIVATE, null).use { old ->
                old.execSQL("""CREATE TABLE import_candidates (id TEXT PRIMARY KEY NOT NULL,
                    source_package TEXT NOT NULL, amount_in_cents INTEGER NOT NULL, type TEXT NOT NULL,
                    note TEXT NOT NULL, occurred_at INTEGER NOT NULL, confidence REAL NOT NULL,
                    dedupe_key TEXT NOT NULL UNIQUE, status TEXT NOT NULL, created_at INTEGER NOT NULL)""")
                old.execSQL("INSERT INTO import_candidates VALUES('old','com.tencent.mm',100,'income','测试',11000,0.9,'one','pending',11111)")
                old.version = 1
            }
            TransactionDatabase(app, name).use { ledger ->
                NotificationImportDatabase(app, pending).use { inbox ->
                    val notification = inbox.pending().single()
                    assertEquals(Source.notification, notification.source)
                    assertFalse(inbox.insertCandidate(notification.copy(id = "other")))
                    assertTrue(runCatching { inbox.confirm(ledger, notification, notification.draft().copy(cents = 0)) }.isFailure)
                    assertEquals(1, inbox.pending().size)
                    inbox.confirm(ledger, notification, notification.draft())
                    assertTrue(inbox.pending().isEmpty())
                    assertEquals(11000L, ledger.read().single().date)
                    assertTrue(runCatching { inbox.confirm(ledger, notification, notification.draft()) }.isFailure)
                    val item = notification.copy(id = "ocr", source = Source.receiptOcr, dedupeKey = "two", evidence = "实付")
                    assertTrue(inbox.insertCandidate(item))
                    assertEquals(item, inbox.pending().single())
                    inbox.ignore(item.id)
                    assertTrue(inbox.pending().isEmpty())
                    assertEquals(1, ledger.read().size)
                }
            }
        } finally {
            app.deleteDatabase(name)
            app.deleteDatabase(pending)
        }
    }

    @Test fun localInferenceAndCleanup() {
        val ocr = LocalOcr(app)
        val file = ocr.temp()
        val bitmap = Bitmap.createBitmap(900, 620, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 68f }
        canvas.drawText("测试商店", 100f, 150f, paint)
        canvas.drawText("合计  28.50", 100f, 380f, paint)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        val result = runBlocking { ocr.read(null, file) }
        assertFalse(file.exists())
        assertEquals(2850L, result.single().amountInCents)
    }
}
