package com.example.system

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.provider.Settings
import java.util.Calendar
import java.util.Locale

data class AppUsageEntry(
    val packageName: String,
    val appLabel: String,
    val totalForegroundMs: Long,
    val lastTimeUsed: Long
) {
    val formattedDuration: String
        get() = formatDuration(totalForegroundMs)

    companion object {
        fun formatDuration(ms: Long): String {
            val totalMinutes = (ms / 60_000L).coerceAtLeast(0L)
            val hours = totalMinutes / 60L
            val minutes = totalMinutes % 60L
            return when {
                hours > 0 -> "${hours}h ${minutes}m"
                totalMinutes > 0 -> "${totalMinutes} Min."
                else -> "< 1 Min."
            }
        }
    }
}

data class DeviceStatsSummary(
    val usageAccessGranted: Boolean = false,
    val totalScreenTimeTodayMs: Long = 0L,
    val topAppsToday: List<AppUsageEntry> = emptyList(),
    val installedLaunchableAppsCount: Int = 0,
    val activeNotificationsCount: Int = 0,
    val totalAaZarCommandsCount: Int = 0
) {
    val formattedTotalScreenTime: String
        get() = AppUsageEntry.formatDuration(totalScreenTimeTodayMs)

    fun toGermanSummary(): String {
        return buildString {
            append("Statistiken im Überblick:\n")
            append("• Erreichbare Apps auf dem Handy: $installedLaunchableAppsCount\n")
            append("• Aktive Benachrichtigungen: $activeNotificationsCount\n")
            append("• Ausgeführte aaZar-Befehle: $totalAaZarCommandsCount\n")
            if (usageAccessGranted) {
                append("• Bildschirmzeit heute: $formattedTotalScreenTime")
                if (topAppsToday.isNotEmpty()) {
                    append("\n• Top-Apps heute:\n")
                    topAppsToday.take(4).forEachIndexed { idx, app ->
                        append("  ${idx + 1}. ${app.appLabel}: ${app.formattedDuration}\n")
                    }
                }
            } else {
                append("• App-Nutzungszeit: Bitte unter System -> Berechtigungen „Nutzungsstatistiken“ freigeben.")
            }
        }.trim()
    }
}

object AppUsageStatsProvider {

    fun isUsageStatsPermissionGranted(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun openUsageStatsSettings(context: Context) {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun collectSummary(
        context: Context,
        totalAaZarCommandsCount: Int,
        installedAppsCount: Int,
        activeNotificationsCount: Int
    ): DeviceStatsSummary {
        val granted = isUsageStatsPermissionGranted(context)
        if (!granted) {
            return DeviceStatsSummary(
                usageAccessGranted = false,
                installedLaunchableAppsCount = installedAppsCount,
                activeNotificationsCount = activeNotificationsCount,
                totalAaZarCommandsCount = totalAaZarCommandsCount
            )
        }

        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return DeviceStatsSummary(
                usageAccessGranted = false,
                installedLaunchableAppsCount = installedAppsCount,
                activeNotificationsCount = activeNotificationsCount,
                totalAaZarCommandsCount = totalAaZarCommandsCount
            )

        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startOfDay = cal.timeInMillis

        val rawStats = runCatching {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startOfDay, now).orEmpty()
        }.getOrDefault(emptyList())

        val pm = context.packageManager
        val aggregated = LinkedHashMap<String, Long>()
        val lastUsedMap = LinkedHashMap<String, Long>()

        for (stat in rawStats) {
            val fg = stat.totalTimeInForeground
            if (fg <= 0L || stat.lastTimeUsed < startOfDay) continue
            aggregated[stat.packageName] = (aggregated[stat.packageName] ?: 0L) + fg
            val prevLast = lastUsedMap[stat.packageName] ?: 0L
            if (stat.lastTimeUsed > prevLast) {
                lastUsedMap[stat.packageName] = stat.lastTimeUsed
            }
        }

        val entries = aggregated.entries
            .map { (pkg, fgMs) ->
                val label = runCatching {
                    val info = pm.getApplicationInfo(pkg, 0)
                    pm.getApplicationLabel(info).toString().trim()
                }.getOrElse {
                    pkg.substringAfterLast('.').replaceFirstChar { c ->
                        if (c.isLowerCase()) c.titlecase(Locale.GERMAN) else c.toString()
                    }
                }
                AppUsageEntry(
                    packageName = pkg,
                    appLabel = label,
                    totalForegroundMs = fgMs,
                    lastTimeUsed = lastUsedMap[pkg] ?: 0L
                )
            }
            .sortedByDescending { it.totalForegroundMs }

        val totalMs = entries.sumOf { it.totalForegroundMs }
        return DeviceStatsSummary(
            usageAccessGranted = true,
            totalScreenTimeTodayMs = totalMs,
            topAppsToday = entries.take(8),
            installedLaunchableAppsCount = installedAppsCount,
            activeNotificationsCount = activeNotificationsCount,
            totalAaZarCommandsCount = totalAaZarCommandsCount
        )
    }
}
