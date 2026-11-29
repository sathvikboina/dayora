package com.sonder.app.data.local

import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented proof that a v1 vault survives `MIGRATION_1_2` in place.
 * Run with `./gradlew connectedDebugAndroidTest` on a device/emulator.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        SonderDatabase::class.java
    )

    @Test
    fun migratesV1EntryTagAndEmbeddingIntoMoments() {
        helper.createDatabase(DB_NAME, 1).use { db ->
            db.execSQL(
                """
                INSERT INTO daily_entry
                (id, local_date, timezone_id, day_state, is_good_day, is_rain_room,
                 reason_text, ml_suggested_state, created_at, updated_at)
                VALUES (7, '2026-11-20', 'Asia/Kolkata', 'HEAVY', 0, 1,
                        'A hard day that still mattered', 'HEAVY', 1700000000000, 1700000000000)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO entry_tag
                (id, entry_id, tag, tag_type, source, user_confirmed)
                VALUES (3, 7, '  Arshi ', 'TOPIC', 'ML_AUTO', 1)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO entry_embedding
                (entry_id, model_version, vector_blob, computed_at)
                VALUES (7, 'old', X'0000803F', 1700000000000)
                """.trimIndent()
            )
        }

        helper.runMigrationsAndValidate(DB_NAME, 2, true, SonderDatabase.MIGRATION_1_2)
            .use { db ->
                db.query("SELECT * FROM moment WHERE id = 7").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("2026-11-20", cursor.getString(cursor.getColumnIndexOrThrow("local_date")))
                    assertEquals(1, cursor.getInt(cursor.getColumnIndexOrThrow("is_rain_room")))
                    assertEquals(
                        "A hard day that still mattered",
                        cursor.getString(cursor.getColumnIndexOrThrow("body_text"))
                    )
                }
                db.query("SELECT * FROM moment_tag WHERE moment_id = 7").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("Arshi", cursor.getString(cursor.getColumnIndexOrThrow("tag_name")))
                    assertEquals("THING", cursor.getString(cursor.getColumnIndexOrThrow("tag_type")))
                    assertEquals("ML_NOTICED", cursor.getString(cursor.getColumnIndexOrThrow("source")))
                }
                db.query("SELECT COUNT(*) FROM moment_embedding WHERE moment_id = 7").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(1, cursor.getInt(0))
                }
                db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='daily_entry'")
                    .use { cursor ->
                        assertEquals(0, cursor.count)
                    }
            }
    }

    @Test
    fun addsDayMoodTableForV2Vaults() {
        helper.createDatabase(DB_NAME, 2).close()

        helper.runMigrationsAndValidate(DB_NAME, 3, true, SonderDatabase.MIGRATION_2_3)
            .use { db ->
                db.execSQL(
                    "INSERT INTO day_mood (local_date, moods) VALUES ('2026-11-29', 'heavy,warm')"
                )
                db.query("SELECT moods FROM day_mood WHERE local_date = '2026-11-29'")
                    .use { cursor ->
                        assertTrue(cursor.moveToFirst())
                        assertEquals("heavy,warm", cursor.getString(0))
                    }
            }
    }

    private companion object {
        const val DB_NAME = "migration-test.db"
    }
}
