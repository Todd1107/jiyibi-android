package com.example.accounting_app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction
import java.util.concurrent.TimeUnit

class TransactionDatabase(context: Context, name: String = "accounting_app.sqlite") : SQLiteOpenHelper(context, name, null, 3) {
    // Preserve the existing schema and incremental upgrades.
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS transactions (
            id TEXT PRIMARY KEY NOT NULL, note TEXT NOT NULL, category_id TEXT NOT NULL,
            category_name TEXT NOT NULL, amount_in_cents INTEGER NOT NULL, date INTEGER NOT NULL,
            icon_code_point INTEGER NOT NULL, type TEXT NOT NULL, deleted_at INTEGER,
            pending_confirmation INTEGER NOT NULL DEFAULT 0)""")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = ensureColumns(db)
    override fun onOpen(db: SQLiteDatabase) = ensureColumns(db)
    private fun ensureColumns(db: SQLiteDatabase) {
        val columns = db.rawQuery("PRAGMA table_info(transactions)", null).use {
            buildSet { while (it.moveToNext()) add(it.getString(1)) }
        }
        if ("deleted_at" !in columns) db.execSQL("ALTER TABLE transactions ADD COLUMN deleted_at INTEGER")
        if ("pending_confirmation" !in columns)
            db.execSQL("ALTER TABLE transactions ADD COLUMN pending_confirmation INTEGER NOT NULL DEFAULT 0")
    }

    fun read(now: Long = System.currentTimeMillis()): List<Entry> {
        val cutoff = now - TimeUnit.DAYS.toMillis(7)
        val db = writableDatabase
        val rows = db.rawQuery("""SELECT id, note, category_id, category_name, amount_in_cents,
            date, icon_code_point, type, deleted_at, pending_confirmation FROM transactions
            ORDER BY date DESC, rowid DESC""", null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) with(cursor) {
                    add(Entry(getString(0), getLong(4), getString(1),
                        Category(getString(2), getString(3), getInt(6), getString(7)), getLong(5),
                        if (isNull(8)) null else getLong(8), getInt(9) == 1))
                }
            }
        }
        if (rows.none { (it.deletedAt ?: Long.MAX_VALUE) < cutoff }) return rows
        // An optional cleanup failure should not prevent the ledger from opening.
        runCatching { db.delete("transactions", "deleted_at < ?", arrayOf(cutoff.toString())) }
        return rows.filter { (it.deletedAt ?: Long.MAX_VALUE) >= cutoff }
    }

    fun save(entry: Entry, editing: Boolean) {
        val db = writableDatabase
        if (editing) {
            check(db.update("transactions", entry.values(), "id = ? AND deleted_at IS NULL", arrayOf(entry.id)) == 1)
        } else db.insertOrThrow("transactions", null, entry.values())
    }

    enum class Action { Trash, Restore, Erase }
    fun change(ids: Set<String>, action: Action) {
        val now = System.currentTimeMillis()
        writableDatabase.transaction {
            ids.chunked(500).forEach { chunk ->
                val where = "id IN (" + chunk.joinToString { "?" } + ") AND deleted_at IS " +
                    if (action == Action.Trash) "NULL" else "NOT NULL"
                val args = chunk.toTypedArray()
                if (action == Action.Erase) delete("transactions", where, args)
                else update("transactions", ContentValues().apply {
                    if (action == Action.Trash) put("deleted_at", now) else putNull("deleted_at")
                }, where, args)
            }
        }
    }
}

fun Entry.values() = ContentValues().apply {
    require(cents > 0)
    put("id", id)
    put("note", note.ifBlank { category.name })
    put("category_id", category.id)
    put("category_name", category.name)
    put("amount_in_cents", cents)
    put("date", date)
    put("icon_code_point", category.code)
    put("type", category.type)
    put("pending_confirmation", 0)
}

