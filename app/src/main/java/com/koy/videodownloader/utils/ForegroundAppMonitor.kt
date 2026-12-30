package com.koy.videodownloader.utils

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.koy.videodownloader.domain.model.ForegroundAppInfo
import com.koy.videodownloader.domain.model.MediaSourceType

/**
 * Identifies the foreground application solely for showing the relevant platform
 * badge in the Floating Detector when the user explicitly grants Usage Access.
 * Never intercepts traffic or uses AccessibilityService surveillance.
 */
class ForegroundAppMonitor(private val context: Context) {

    fun hasUsageStatsPermission(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun getCurrentForegroundApp(): ForegroundAppInfo {
        if (!hasUsageStatsPermission()) {
            return ForegroundAppInfo(hasUsagePermission = false)
        }
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return ForegroundAppInfo(hasUsagePermission = true)

        val end = System.currentTimeMillis()
        val start = end - 60_000L
        var lastPkg = ""

        runCatching {
            val events = usm.queryEvents(start, end)
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                @Suppress("DEPRECATION")
                if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                    event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
                ) {
                    val pkg = event.packageName
                    if (!pkg.isNullOrBlank() && pkg != context.packageName) {
                        lastPkg = pkg
                    }
                }
            }
        }

        if (lastPkg.isBlank()) {
            runCatching {
                val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, end - 300_000L, end)
                lastPkg = stats
                    ?.filter { it.packageName != context.packageName }
                    ?.maxByOrNull { it.lastTimeUsed }
                    ?.packageName
                    .orEmpty()
            }
        }

        if (lastPkg.isBlank()) {
            return ForegroundAppInfo(hasUsagePermission = true)
        }

        val label = resolveAppLabel(lastPkg)
        return ForegroundAppInfo(
            packageName = lastPkg,
            appLabel = label,
            sourceType = MediaSourceType.fromPackageName(lastPkg),
            hasUsagePermission = true,
        )
    }

    private fun resolveAppLabel(packageName: String): String {
        return runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(info).toString()
        }.getOrDefault(packageName)
    }

    companion object {
        fun createUsageAccessSettingsIntent(): Intent {
            return Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }
}
