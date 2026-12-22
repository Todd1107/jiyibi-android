package com.example.accounting_app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction
import kotlinx.coroutines.flow.MutableSharedFlow
import java.util.UUID

enum class Source { notification, screenOcr, receiptOcr }
data class ImportCandidate(
    val id: String = UUID.randomUUID().toString(),
    val sourcePackage: String = "",
    val amountInCents: Long,
    val type: String,
    val note: String,
    val occurredAt: Long,
    val confidence: Double,
    val dedupeKey: String,
    val source: Source = Source.notification,
    val evidence: String = "",
    val orderId: String? = null,
    val status: String = "pending"
) {
    fun draft() = Entry(id, amountInCents, note, other(type), occurredAt)
}

class NotificationImportDatabase(context: Context, name: String = "notification_import.sqlite") :
    SQLiteOpenHelper(context, name, null, 1) {
    companion object {
        val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS import_candidates (
            id TEXT PRIMARY KEY NOT NULL, source_package TEXT NOT NULL, amount_in_cents INTEGER NOT NULL,
            type TEXT NOT NULL, note TEXT NOT NULL, occurred_at INTEGER NOT NULL, confidence REAL NOT NULL,
            dedupe_key TEXT NOT NULL UNIQUE, status TEXT NOT NULL, created_at INTEGER NOT NULL)""")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    override fun onOpen(db: SQLiteDatabase) {
        // A missing detail row identifies a notification from either app version.
        db.execSQL("""CREATE TABLE IF NOT EXISTS ocr_details (
            id TEXT PRIMARY KEY NOT NULL, source TEXT NOT NULL, evidence TEXT NOT NULL)""")
    }

    fun insertCandidate(candidate: ImportCandidate): Boolean = insertAll(listOf(candidate)).isNotEmpty()
    // Pre-2.0.7 builds hashed the notification body. Check the original event
    // as well as the current unique key, including ignored and confirmed rows.
    fun recoverNotification(candidate: ImportCandidate): Boolean {
        require(candidate.source == Source.notification)
        val seen = readableDatabase.rawQuery("""
            SELECT 1 FROM import_candidates c
            WHERE source_package=? AND occurred_at=? AND amount_in_cents=? AND type=?
              AND NOT EXISTS (SELECT 1 FROM ocr_details o WHERE o.id=c.id)
            LIMIT 1
        """, arrayOf(candidate.sourcePackage, candidate.occurredAt.toString(),
            candidate.amountInCents.toString(), candidate.type)).use { it.moveToFirst() }
        return !seen && insertCandidate(candidate)
    }

    fun insertAll(items: List<ImportCandidate>): List<ImportCandidate> {
        val added = writableDatabase.transaction {
            items.filter { item ->
                require(item.amountInCents > 0)
                val values = ContentValues().apply {
                    put("id", item.id)
                    put("source_package", item.sourcePackage)
                    put("amount_in_cents", item.amountInCents)
                    put("type", item.type)
                    put("note", item.note)
                    put("occurred_at", item.occurredAt)
                    put("confidence", item.confidence)
                    put("dedupe_key", item.dedupeKey)
                    put("status", "pending")
                    put("created_at", System.currentTimeMillis())
                }
                val inserted = insertWithOnConflict("import_candidates", null, values,
                    SQLiteDatabase.CONFLICT_IGNORE) != -1L
                if (inserted && item.source != Source.notification) {
                    execSQL("INSERT INTO ocr_details VALUES(?,?,?)", arrayOf(item.id, item.source.name, item.evidence))
                }
                inserted
            }
        }
        if (added.isNotEmpty()) changes.tryEmit(Unit)
        return added
    }

    fun pending(): List<ImportCandidate> = readableDatabase.rawQuery("""
        SELECT c.id, source_package, amount_in_cents, type, note, occurred_at, confidence,
            dedupe_key, source, evidence FROM import_candidates c LEFT JOIN ocr_details o ON c.id=o.id
            WHERE status='pending' ORDER BY occurred_at DESC, c.rowid ASC""", null).use { cursor ->
        buildList {
            while (cursor.moveToNext()) with(cursor) {
                add(ImportCandidate(getString(0), getString(1), getLong(2), getString(3), getString(4),
                    getLong(5), getDouble(6), getString(7), Source.valueOf(getString(8) ?: "notification"),
                    getString(9).orEmpty()))
            }
        }
    }

    fun ignore(id: String) {
        writableDatabase.execSQL("UPDATE import_candidates SET status='ignored' WHERE id=? AND status='pending'", arrayOf(id))
    }

    // Use one SQLite transaction across both databases. Never replace an existing transaction.
    fun confirm(ledger: TransactionDatabase, candidate: ImportCandidate, entry: Entry, editId: String? = null) {
        require(entry.id == (editId ?: candidate.id))
        val db = writableDatabase
        db.execSQL("ATTACH DATABASE ? AS ledger", arrayOf(ledger.writableDatabase.path))
        try {
            db.transaction {
                val status = ContentValues().apply { put("status", "confirmed") }
                check(update("import_candidates", status, "id=? AND status='pending'", arrayOf(candidate.id)) == 1)
                if (editId == null) insertOrThrow("ledger.transactions", null, entry.values())
                else check(update("ledger.transactions", entry.values(), "id=? AND deleted_at IS NULL", arrayOf(editId)) == 1)
            }
        } finally {
            db.execSQL("DETACH DATABASE ledger")
        }
    }
}

