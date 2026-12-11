package com.vihan.commandwrite

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Spark's private on-device database.
 *
 * Lives in app-private storage (no exported provider, allowBackup=false).
 * It stores only AES-GCM ciphertext + IV for API keys — never plain keys,
 * never message text — and nothing here is shared with any server. The
 * encryption key itself stays in the Android Keystore.
 */
class SparkDb(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE secrets (" +
                "slot TEXT PRIMARY KEY, cipher TEXT NOT NULL, " +
                "iv TEXT NOT NULL, updated_at INTEGER NOT NULL)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        // v1 only; future migrations must never drop the secrets table.
    }

    /** Synchronous, transactional write. Returns true only if committed. */
    fun putSecret(slot: String, cipher: String, iv: String): Boolean {
        val db = writableDatabase
        db.beginTransaction()
        return try {
            val values = ContentValues().apply {
                put("slot", slot)
                put("cipher", cipher)
                put("iv", iv)
                put("updated_at", System.currentTimeMillis())
            }
            val row = db.insertWithOnConflict(
                "secrets", null, values, SQLiteDatabase.CONFLICT_REPLACE
            )
            if (row == -1L) return false
            db.setTransactionSuccessful()
            true
        } catch (e: Exception) {
            false
        } finally {
            db.endTransaction()
        }
    }

    fun getSecret(slot: String): Pair<String, String>? {
        return try {
            readableDatabase.query(
                "secrets", arrayOf("cipher", "iv"), "slot=?",
                arrayOf(slot), null, null, null
            ).use { c ->
                if (c.moveToFirst()) c.getString(0) to c.getString(1) else null
            }
        } catch (e: Exception) {
            null
        }
    }

    fun hasSecret(slot: String): Boolean = getSecret(slot) != null

    fun removeSecret(slot: String): Boolean = try {
        writableDatabase.delete("secrets", "slot=?", arrayOf(slot)) >= 0
    } catch (e: Exception) {
        false
    }

    companion object {
        private const val DB_NAME = "spark.db"
        private const val DB_VERSION = 1

        @Volatile private var instance: SparkDb? = null

        fun get(context: Context): SparkDb =
            instance ?: synchronized(this) {
                instance ?: SparkDb(context).also { instance = it }
            }
    }
}
