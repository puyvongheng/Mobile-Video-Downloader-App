package com.koy.videodownloader.utils

import java.util.Locale

object Formatters {

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.1f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "--"
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatEta(seconds: Int): String {
        if (seconds < 0) return "--"
        if (seconds == 0) return "0s"
        val hrs = seconds / 3600
        val mins = (seconds % 3600) / 60
        val secs = seconds % 60
        return when {
            hrs > 0 -> String.format(Locale.US, "%dh %dm", hrs, mins)
            mins > 0 -> String.format(Locale.US, "%dm %ds", mins, secs)
            else -> "${secs}s"
        }
    }

    fun formatDuration(seconds: Int): String {
        if (seconds <= 0) return "LIVE"
        val hrs = seconds / 3600
        val mins = (seconds % 3600) / 60
        val secs = seconds % 60
        return if (hrs > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    fun formatViews(views: Long): String {
        if (views <= 0L) return ""
        return when {
            views >= 1_000_000_000L -> String.format(Locale.US, "%.1fB views", views / 1_000_000_000.0)
            views >= 1_000_000L -> String.format(Locale.US, "%.1fM views", views / 1_000_000.0)
            views >= 1_000L -> String.format(Locale.US, "%.1fK views", views / 1_000.0)
            else -> "$views views"
        }
    }

    fun formatSpeedLimitKbps(kbps: Int): String {
        if (kbps <= 0) return "Unlimited"
        return if (kbps >= 1024 && kbps % 1024 == 0) {
            "${kbps / 1024} MB/s"
        } else if (kbps >= 1024) {
            String.format(Locale.US, "%.1f MB/s", kbps / 1024.0)
        } else {
            "$kbps KB/s"
        }
    }

    fun formatCount(count: Long): String {
        if (count <= 0L) return ""
        return when {
            count >= 1_000_000_000L -> String.format(Locale.US, "%.1fB", count / 1_000_000_000.0)
            count >= 1_000_000L -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
            count >= 1_000L -> String.format(Locale.US, "%.1fK", count / 1_000.0)
            else -> count.toString()
        }
    }

    fun estimateDataRateLabel(height: Int?): String {
        val h = height ?: return "~10 MB/min"
        return when {
            h <= 144 -> "~1 MB/min"
            h <= 240 -> "~2 MB/min"
            h <= 360 -> "~4 MB/min"
            h <= 480 -> "~8 MB/min"
            h <= 720 -> "~15 MB/min"
            h <= 1080 -> "~28 MB/min"
            h <= 1440 -> "~45 MB/min"
            else -> "~80 MB/min"
        }
    }
}
