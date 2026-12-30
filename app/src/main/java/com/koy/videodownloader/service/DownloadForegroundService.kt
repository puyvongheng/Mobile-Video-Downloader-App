package com.koy.videodownloader.service

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import com.koy.videodownloader.KoyApplication
import com.koy.videodownloader.notification.DownloadNotificationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class DownloadForegroundService : Service() {

    companion object {
        const val ACTION_START = "com.koy.videodownloader.service.START"
        const val ACTION_STOP = "com.koy.videodownloader.service.STOP"
        private const val WAKE_LOCK_TAG = "KoyVideoDownloader::DownloadWakeLock"
        private const val WAKE_LOCK_TIMEOUT_MS = 60L * 60L * 1000L // 1 hour safety timeout
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var observerJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var isForeground = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        promoteToForeground()
        startObservingDownloads()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopGracefully()
            return START_NOT_STICKY
        }
        promoteToForeground()

        val app = application as KoyApplication
        serviceScope.launch {
            app.container.downloadCoordinator.dispatchQueue()
        }
        return START_STICKY
    }

    private fun promoteToForeground() {
        if (isForeground) return
        val app = application as KoyApplication
        val notification = app.container.notificationManager.buildIdleForegroundNotification()
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            DownloadNotificationManager.FOREGROUND_NOTIFICATION_ID,
            notification,
            serviceType,
        )
        isForeground = true
    }

    private fun startObservingDownloads() {
        val app = application as KoyApplication
        val repository = app.container.downloadRepository
        val notificationManager = app.container.notificationManager

        observerJob?.cancel()
        observerJob = serviceScope.launch {
            repository.observeManagerItems().collectLatest { items ->
                val active = items.filter { it.status.isActive }
                if (active.isNotEmpty()) {
                    acquireWakeLockIfNeeded()
                    notificationManager.updateForegroundNotification(active)
                } else {
                    releaseWakeLock()
                    stopGracefully()
                }
            }
        }
    }

    private fun acquireWakeLockIfNeeded() {
        if (wakeLock?.isHeld == true) return
        runCatching {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
                setReferenceCounted(false)
                acquire(WAKE_LOCK_TIMEOUT_MS)
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null
    }

    private fun stopGracefully() {
        releaseWakeLock()
        if (isForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            isForeground = false
        }
        stopSelf()
    }

    override fun onDestroy() {
        releaseWakeLock()
        observerJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }
}
