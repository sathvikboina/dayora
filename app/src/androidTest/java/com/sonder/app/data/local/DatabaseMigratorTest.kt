package com.sonder.app.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseMigratorTest {

    @Test
    fun migrateIfNeeded_returnsTrueWhenNoPlaintextDbExists() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = context.getDatabasePath("sonder.db")
        if (dbFile.exists()) dbFile.delete()

        val result = DatabaseMigrator.migrateIfNeeded(context) { ByteArray(32) { 1 } }
        assertTrue(result)
        assertFalse(dbFile.exists())
    }
}
