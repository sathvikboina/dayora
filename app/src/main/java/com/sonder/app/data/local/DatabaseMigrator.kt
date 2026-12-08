package com.sonder.app.data.local

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File

/**
 * Converts a v1/v2 plaintext `sonder.db` into a SQLCipher-encrypted database
 * without losing rows.
 *
 * The original plaintext file is upgraded to the current schema first, then an
 * encrypted copy is created, every app table is copied with matching ids, row
 * counts are verified, and only then is the encrypted file swapped into place.
 * Any failure leaves the plaintext database intact so the app still opens.
 */
object DatabaseMigrator {

    private const val DB_NAME = "sonder.db"
    private const val TEMP_NAME = "sonder_enc.db"

    fun migrateIfNeeded(context: Context, passphrase: ByteArray) {
        val dbFile = context.getDatabasePath(DB_NAME)
        val tempFile = context.getDatabasePath(TEMP_NAME)

        // A previous run created the encrypted file but could not rename it.
        if (!dbFile.exists() && tempFile.exists() && !isPlaintext(tempFile)) {
            swapIntoPlace(tempFile, dbFile)
            return
        }
        val safety = File(dbFile.parentFile, "$DB_NAME.plaintext.bak")
        if (!dbFile.exists() && safety.exists()) {
            safety.renameTo(dbFile)
        }
        if (!dbFile.exists() || !isPlaintext(dbFile)) return

        // Bring an older plaintext vault (v1) up to the current schema first.
        // This reuses MIGRATION_1_2 exactly, so the copy below only ever sees
        // v2 tables. Without it, a v1 file would have no `moment` table to
        // copy into and the first launch after updating would stay plaintext.
        upgradePlaintextSchema(context)

        cleanSidecars(tempFile)
        if (tempFile.exists()) tempFile.delete()

        val encrypted = Room.databaseBuilder(
            context.applicationContext,
            SonderDatabase::class.java,
            TEMP_NAME
        )
            .openHelperFactory(SupportOpenHelperFactory(passphrase))
            .addMigrations(SonderDatabase.MIGRATION_1_2, SonderDatabase.MIGRATION_2_3, SonderDatabase.MIGRATION_3_4, SonderDatabase.MIGRATION_4_5)
            .build()

        try {
            val target = encrypted.openHelper.writableDatabase
            val source = SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            try {
                copyAllTables(source, target)
            } finally {
                source.close()
            }
        } finally {
            encrypted.close()
        }

        // Re-open the encrypted file once to prove the key and schema work.
        val check = Room.databaseBuilder(
            context.applicationContext,
            SonderDatabase::class.java,
            TEMP_NAME
        )
            .openHelperFactory(SupportOpenHelperFactory(passphrase))
            .addMigrations(SonderDatabase.MIGRATION_1_2, SonderDatabase.MIGRATION_2_3, SonderDatabase.MIGRATION_3_4, SonderDatabase.MIGRATION_4_5)
            .build()
        try {
            check.openHelper.readableDatabase.query("SELECT COUNT(*) FROM moment").use { it.moveToFirst() }
        } finally {
            check.close()
        }

        // Keep a one-generation safety copy while swapping, then remove it so
        // no plaintext database is left behind.
        if (safety.exists()) safety.delete()
        dbFile.copyTo(safety, overwrite = true)
        dbFile.delete()
        cleanSidecars(dbFile)
        if (!tempFile.renameTo(dbFile)) {
            if (!dbFile.exists() && safety.exists()) safety.renameTo(dbFile)
            throw IllegalStateException("Could not install encrypted database")
        }
        safety.delete()
        cleanSidecars(tempFile)
    }

    /**
     * True when opening the live database without SQLCipher is safe: either no
     * vault exists yet (fresh install) or the existing file is still plaintext.
     * An encrypted file must never be handed to framework SQLite, because that
     * would look like an empty vault and could overwrite real data.
     */
    fun canOpenAsPlaintext(context: Context): Boolean {
        val file = context.getDatabasePath(DB_NAME)
        return !file.exists() || isPlaintext(file)
    }

    private fun upgradePlaintextSchema(context: Context) {
        val plaintext = Room.databaseBuilder(
            context.applicationContext,
            SonderDatabase::class.java,
            DB_NAME
        )
            .addMigrations(SonderDatabase.MIGRATION_1_2, SonderDatabase.MIGRATION_2_3, SonderDatabase.MIGRATION_3_4, SonderDatabase.MIGRATION_4_5)
            .build()
        try {
            // Opening (rather than querying) is what runs Room's upgrade.
            plaintext.openHelper.writableDatabase
        } finally {
            plaintext.close()
        }
    }

    private fun copyAllTables(source: SQLiteDatabase, target: androidx.sqlite.db.SupportSQLiteDatabase) {
        val tables = ArrayList<String>()
        source.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' " +
                "AND name NOT LIKE 'sqlite_%' AND name != 'room_master_table' " +
                "AND name != 'android_metadata'",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) tables += cursor.getString(0)
        }
        // Parents before children so foreign keys stay satisfied.
        val preferred = listOf(
            "moment", "moment_tag", "moment_photo", "chapter",
            "open_when_envelope", "emergent_day_weather", "day_mood",
            "dismissed_suggestion", "moment_chapter_override"
        )
        // Only copy tables the current schema actually has. An older vault may
        // still carry retired tables (for example moment_embedding from v2.x);
        // the schema upgrade above has already decided what survives.
        val targetTables = ArrayList<String>()
        target.query(
            "SELECT name FROM sqlite_master WHERE type='table' " +
                "AND name NOT LIKE 'sqlite_%' AND name != 'room_master_table' " +
                "AND name != 'android_metadata'"
        ).use { cursor ->
            while (cursor.moveToNext()) targetTables += cursor.getString(0)
        }
        val copyable = tables.filter { it in targetTables }
        val ordered = preferred.filter { it in copyable } +
            copyable.filter { it !in preferred }.sorted()

        target.execSQL("PRAGMA foreign_keys = OFF")
        target.beginTransaction()
        try {
            ordered.forEach { table ->
                copyTable(source, target, table)
            }
            target.setTransactionSuccessful()
        } finally {
            target.endTransaction()
            target.execSQL("PRAGMA foreign_keys = ON")
        }

        ordered.forEach { table ->
            val oldCount = count(source, table)
            val newCount = count(target, table)
            check(oldCount == newCount) {
                "Encryption copy mismatch for $table ($oldCount != $newCount)"
            }
        }
    }

    private fun copyTable(
        source: SQLiteDatabase,
        target: androidx.sqlite.db.SupportSQLiteDatabase,
        table: String
    ) {
        source.rawQuery("SELECT * FROM `$table`", null).use { cursor ->
            if (cursor.columnCount == 0) return
            val columns = (0 until cursor.columnCount).map { cursor.getColumnName(it) }
            val placeholders = columns.joinToString(",") { "?" }
            val sql = "INSERT OR REPLACE INTO `$table` (${columns.joinToString(",") { "`$it`" }}) " +
                "VALUES ($placeholders)"
            val statement = target.compileStatement(sql)
            while (cursor.moveToNext()) {
                statement.clearBindings()
                for (i in 0 until cursor.columnCount) {
                    when (cursor.getType(i)) {
                        Cursor.FIELD_TYPE_NULL -> statement.bindNull(i + 1)
                        Cursor.FIELD_TYPE_INTEGER -> statement.bindLong(i + 1, cursor.getLong(i))
                        Cursor.FIELD_TYPE_FLOAT -> statement.bindDouble(i + 1, cursor.getDouble(i))
                        Cursor.FIELD_TYPE_STRING -> statement.bindString(i + 1, cursor.getString(i))
                        Cursor.FIELD_TYPE_BLOB -> statement.bindBlob(i + 1, cursor.getBlob(i))
                        else -> statement.bindNull(i + 1)
                    }
                }
                statement.executeInsert()
            }
            statement.close()
        }
    }

    private fun count(db: SQLiteDatabase, table: String): Long =
        db.rawQuery("SELECT COUNT(*) FROM `$table`", null).use {
            if (it.moveToFirst()) it.getLong(0) else 0L
        }

    private fun count(db: androidx.sqlite.db.SupportSQLiteDatabase, table: String): Long =
        db.query("SELECT COUNT(*) FROM `$table`").use {
            if (it.moveToFirst()) it.getLong(0) else 0L
        }

    private fun isPlaintext(file: File): Boolean {
        if (!file.exists() || file.length() < 16L) return true
        return runCatching {
            file.inputStream().use { stream ->
                val header = ByteArray(16)
                val read = stream.read(header)
                read == 16 && String(header, Charsets.US_ASCII) == "SQLite format 3\u0000"
            }
        }.getOrDefault(true)
    }

    private fun swapIntoPlace(temp: File, target: File) {
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
        cleanSidecars(target)
    }

    private fun cleanSidecars(file: File) {
        listOf("-wal", "-shm", "-journal").forEach { suffix ->
            File(file.absolutePath + suffix).delete()
        }
    }
}
