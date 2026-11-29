package com.sonder.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.sonder.app.ml.EmbeddingEngine
import com.sonder.app.ml.EmbeddingWorker

class SonderApp : Application() {

    override fun onCreate() {
        super.onCreate()
        // sqlcipher-android ships the native library but intentionally does not
        // load it automatically, so every process that touches the vault must
        // request it. Loading is idempotent.
        runCatching { System.loadLibrary("sqlcipher") }
        EmbeddingEngine.init(this)
        EmbeddingWorker.enqueue(this)
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_REMINDER,
            "Quiet evening reminder",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "One optional, gentle evening nudge. No streaks, no guilt."
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_REMINDER = "sonder_reminder"
    }
}
