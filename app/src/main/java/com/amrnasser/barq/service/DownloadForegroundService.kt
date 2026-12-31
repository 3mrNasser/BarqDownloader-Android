package com.amrnasser.barq.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.amrnasser.barq.BarqApp
import com.amrnasser.barq.MainActivity
import com.amrnasser.barq.R
import com.amrnasser.barq.models.DownloadStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class DownloadForegroundService : Service() {
    companion object {
        const val CHANNEL_ID = "barq_downloads_channel"
        const val NOTIF_ID = 4101
        const val ACTION_PAUSE_ALL = "com.amrnasser.barq.ACTION_PAUSE_ALL"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastUpdateMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Barq::DownloadWakeLock")?.apply {
            setReferenceCounted(false)
            acquire(2 * 60 * 60 * 1000L)
        }
        startForegroundSafely(buildNotification("Barq", "جاري التحضير...", 0, true))

        scope.launch {
            combine(
                BarqApp.instance.queueManager.tasks,
                BarqApp.instance.aiQueueManager.state,
                BarqApp.instance.aiQueueManager.benchState
            ) { list, aiState, benchState ->
                Triple(list, aiState, benchState)
            }.collectLatest { (list, aiState, benchState) ->
                val active = list.filter { it.status == DownloadStatus.DOWNLOADING }
                val queued = list.filter { it.status == DownloadStatus.QUEUED }
                val aiBusy = aiState.isRunning || aiState.queuedIds.isNotEmpty() || benchState.isRunning

                if (active.isEmpty() && queued.isEmpty() && !aiBusy) {
                    releaseWakeLock()
                    ServiceCompat.stopForeground(this@DownloadForegroundService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return@collectLatest
                }

                val now = System.currentTimeMillis()
                if (now - lastUpdateMs < 400L) return@collectLatest
                lastUpdateMs = now

                val isAr = BarqApp.instance.configStore.current().language != "en"
                val notif = when {
                    active.isNotEmpty() || queued.isNotEmpty() -> {
                        val first = active.firstOrNull() ?: queued.first()
                        val title = if (active.size > 1) {
                            if (isAr) "برق • جاري معالجة ${active.size} ملفات" else "Barq • Processing ${active.size} items"
                        } else {
                            first.effectiveName.take(45)
                        }
                        val text = if (active.isNotEmpty()) {
                            "${first.stageText} • ${first.detailText}"
                        } else {
                            if (isAr) "في الانتظار (${queued.size})" else "Queued (${queued.size})"
                        }
                        buildNotification(title, text, first.progress, first.isIndeterminate)
                    }
                    aiState.isRunning -> {
                        val title = if (isAr) "برق AI • ${aiState.activeTitle.take(36)}" else "Barq AI • ${aiState.activeTitle.take(36)}"
                        buildNotification(title, aiState.statusText, aiState.progress, aiState.progress <= 0)
                    }
                    else -> {
                        val title = if (isAr) "برق AI • اختبار السرعة" else "Barq AI • Speed Benchmark"
                        buildNotification(title, benchState.statusText, benchState.progress, benchState.progress <= 0)
                    }
                }
                getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, notif)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_PAUSE_ALL) {
            BarqApp.instance.queueManager.pauseAll()
            BarqApp.instance.aiQueueManager.cancelCurrent()
            BarqApp.instance.aiQueueManager.clearQueue()
            releaseWakeLock()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun startForegroundSafely(notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else 0
        ServiceCompat.startForeground(this, NOTIF_ID, notification, type)
    }

    private fun buildNotification(title: String, text: String, progress: Int, indeterminate: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val pauseIntent = PendingIntent.getService(
            this, 1,
            Intent(this, DownloadForegroundService::class.java).setAction(ACTION_PAUSE_ALL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val isAr = BarqApp.instance.configStore.current().language != "en"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_barq_logo)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress.coerceIn(0, 100), indeterminate)
            .setContentIntent(openIntent)
            .addAction(0, if (isAr) "إيقاف الكل" else "Stop All", pauseIntent)
            .build()
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
    }

    override fun onDestroy() {
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }
}