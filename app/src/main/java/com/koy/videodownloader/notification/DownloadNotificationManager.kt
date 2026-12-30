package com.koy.videodownloader.notification

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.koy.videodownloader.MainActivity
import com.koy.videodownloader.R
import com.koy.videodownloader.data.local.DownloadEntity
import com.koy.videodownloader.domain.model.DownloadStatus
import com.koy.videodownloader.receiver.DownloadActionReceiver
import com.koy.videodownloader.utils.Formatters

class DownloadNotificationManager(private val context: Context) {

    companion object {
        const val CHANNEL_PROGRESS_ID = "koy_download_progress"
        const val CHANNEL_COMPLETE_ID = "koy_download_complete"
        const val CHANNEL_OVERLAY_ID = "koy_floating_assistant"
        const val FOREGROUND_NOTIFICATION_ID = 41001
        const val OVERLAY_NOTIFICATION_ID = 41002
        private const val TASK_NOTIFICATION_BASE = 42000
    }

    init {
        createChannels()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val progressChannel = NotificationChannel(
            CHANNEL_PROGRESS_ID,
            context.getString(R.string.notification_channel_progress),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.notification_channel_progress_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }

        val completeChannel = NotificationChannel(
            CHANNEL_COMPLETE_ID,
            context.getString(R.string.notification_channel_complete),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notification_channel_complete_desc)
        }

        val overlayChannel = NotificationChannel(
            CHANNEL_OVERLAY_ID,
            "Floating Assistant",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps the draggable Floating Downloader Assistant available over other apps"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }

        nm.createNotificationChannel(progressChannel)
        nm.createNotificationChannel(completeChannel)
        nm.createNotificationChannel(overlayChannel)
    }

    private fun openAppIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_TAB, "downloads")
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun actionPendingIntent(action: String, taskId: String, requestCodeSalt: Int): PendingIntent {
        val intent = Intent(context, DownloadActionReceiver::class.java).apply {
            this.action = action
            putExtra(DownloadActionReceiver.EXTRA_TASK_ID, taskId)
        }
        val reqCode = (taskId.hashCode() * 31) + requestCodeSalt
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun buildFloatingAssistantNotification(stopPendingIntent: PendingIntent): Notification {
        return NotificationCompat.Builder(context, CHANNEL_OVERLAY_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Koy Floating Assistant active")
            .setContentText("Tap to open app or close overlay (downloads continue independently)")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent())
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "Close Overlay", stopPendingIntent)
            .build()
    }

    fun buildIdleForegroundNotification(): Notification {
        return NotificationCompat.Builder(context, CHANNEL_PROGRESS_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Koy Video Downloader")
            .setContentText("Preparing downloads…")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent())
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    fun buildActiveNotification(tasks: List<DownloadEntity>): Notification {
        val primary = tasks.firstOrNull { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PROCESSING }
            ?: tasks.firstOrNull()
            ?: return buildIdleForegroundNotification()

        val activeCount = tasks.count { it.status.isActive }
        val title = if (activeCount > 1) {
            "${primary.title} (+${activeCount - 1} more)"
        } else {
            primary.title
        }

        val statusText = when (primary.status) {
            DownloadStatus.PROCESSING -> "Processing media with FFmpeg… ${primary.progress.toInt()}%"
            DownloadStatus.PAUSING -> "Pausing download…"
            DownloadStatus.PAUSED -> "Paused · ${Formatters.formatBytes(primary.downloadedBytes)}"
            DownloadStatus.QUEUED -> "Queued for download…"
            DownloadStatus.ANALYZING -> "Analyzing video…"
            else -> buildString {
                append("${primary.progress.toInt()}%")
                if (primary.speedBytesPerSec > 0) {
                    append(" · ${Formatters.formatSpeed(primary.speedBytesPerSec)}")
                }
                if (primary.etaSeconds >= 0) {
                    append(" · ETA ${Formatters.formatEta(primary.etaSeconds)}")
                }
            }
        }

        val indeterminate = primary.status == DownloadStatus.QUEUED ||
            primary.status == DownloadStatus.ANALYZING ||
            (primary.status == DownloadStatus.DOWNLOADING && primary.totalBytes <= 0L && primary.progress <= 0f)

        val builder = NotificationCompat.Builder(context, CHANNEL_PROGRESS_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent())
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(100, primary.progress.toInt().coerceIn(0, 100), indeterminate)

        if (primary.status.canPause) {
            builder.addAction(
                0,
                "Pause",
                actionPendingIntent(DownloadActionReceiver.ACTION_PAUSE, primary.taskId, 1),
            )
        } else if (primary.status.canResume) {
            builder.addAction(
                0,
                "Resume",
                actionPendingIntent(DownloadActionReceiver.ACTION_RESUME, primary.taskId, 2),
            )
        }

        if (primary.status.canCancel) {
            builder.addAction(
                0,
                "Cancel",
                actionPendingIntent(DownloadActionReceiver.ACTION_CANCEL, primary.taskId, 3),
            )
        }

        return builder.build()
    }

    private fun safeNotify(notificationId: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
        } else if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return
        }
        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Permission revoked at runtime.
        }
    }

    fun updateForegroundNotification(tasks: List<DownloadEntity>) {
        safeNotify(FOREGROUND_NOTIFICATION_ID, buildActiveNotification(tasks))
    }

    fun showCompletedNotification(entity: DownloadEntity, notificationsEnabled: Boolean) {
        if (!notificationsEnabled) return
        val notification = NotificationCompat.Builder(context, CHANNEL_COMPLETE_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Download complete")
            .setContentText("${entity.title} (${entity.selectedFormat.uppercase()})")
            .setAutoCancel(true)
            .setContentIntent(openAppIntent())
            .build()
        safeNotify(TASK_NOTIFICATION_BASE + (entity.taskId.hashCode() and 0x0FFF), notification)
    }

    fun showFailedNotification(entity: DownloadEntity, notificationsEnabled: Boolean) {
        if (!notificationsEnabled) return
        val notification = NotificationCompat.Builder(context, CHANNEL_COMPLETE_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Download failed")
            .setContentText(entity.errorMessage ?: entity.title)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent())
            .addAction(
                0,
                "Retry",
                actionPendingIntent(DownloadActionReceiver.ACTION_RETRY, entity.taskId, 4),
            )
            .build()
        safeNotify(TASK_NOTIFICATION_BASE + (entity.taskId.hashCode() and 0x0FFF), notification)
    }
}
