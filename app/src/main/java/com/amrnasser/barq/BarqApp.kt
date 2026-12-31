package com.amrnasser.barq

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.amrnasser.barq.data.ConfigStore
import com.amrnasser.barq.data.LibraryStore
import com.amrnasser.barq.engine.AiQueueManager
import com.amrnasser.barq.engine.DownloadQueueManager
import com.amrnasser.barq.service.DownloadForegroundService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BarqApp : Application() {
    companion object {
        lateinit var instance: BarqApp
            private set
    }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var configStore: ConfigStore
        private set
    lateinit var libraryStore: LibraryStore
        private set
    lateinit var aiQueueManager: AiQueueManager
        private set
    lateinit var queueManager: DownloadQueueManager
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        createNotificationChannels()

        configStore = ConfigStore(this)
        libraryStore = LibraryStore(this)
        aiQueueManager = AiQueueManager(this, configStore, libraryStore)
        queueManager = DownloadQueueManager(this, configStore, libraryStore, aiQueueManager)

        appScope.launch {
            configStore.load()
            libraryStore.load()
        }
        queueManager.initializeEngine()
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val dlChannel = NotificationChannel(
            DownloadForegroundService.CHANNEL_ID,
            "Barq Downloads & AI",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Active media download and AI vocal isolation progress"
            setShowBadge(false)
        }
        nm.createNotificationChannel(dlChannel)
    }
}