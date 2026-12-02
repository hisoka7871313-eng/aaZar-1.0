package com.example.system

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import com.example.accessibility.AaZarAccessibilityService
import com.example.notifications.AaZarNotificationListenerService
import java.util.Locale

data class PermissionStatusSnapshot(
    val microphoneGranted: Boolean = false,
    val overlayGranted: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val notificationsGranted: Boolean = true,
    val notificationListenerEnabled: Boolean = false,
    val usageStatsGranted: Boolean = false
)

data class SupportedAppInfo(
    val label: String,
    val packageName: String
)

object PermissionChecker {

    private val germanAppAliases: Map<String, List<String>> = mapOf(
        "kamera" to listOf("camera", "kamera", "foto"),
        "camera" to listOf("camera", "kamera"),
        "rechner" to listOf("calculator", "rechner", "calc"),
        "taschenrechner" to listOf("calculator", "rechner", "calc"),
        "uhr" to listOf("clock", "uhr", "wecker"),
        "wecker" to listOf("clock", "uhr", "wecker"),
        "kalender" to listOf("calendar", "kalender"),
        "galerie" to listOf("gallery", "galerie", "photos", "fotos", "miui.gallery"),
        "fotos" to listOf("photos", "fotos", "gallery", "galerie"),
        "dateien" to listOf("files", "dateien", "file manager", "dateimanager"),
        "telefon" to listOf("phone", "telefon", "dialer", "anrufe"),
        "nachrichten" to listOf("messages", "nachrichten", "messaging", "sms"),
        "kontakte" to listOf("contacts", "kontakte"),
        "musik" to listOf("music", "musik", "yt music", "spotify"),
        "browser" to listOf("chrome", "browser", "firefox", "mi browser", "opera", "edge"),
        "mail" to listOf("gmail", "mail", "outlook"),
        "notizen" to listOf("notes", "notizen", "keep")
    )

    fun snapshot(context: Context): PermissionStatusSnapshot {
        val mic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val overlay = Settings.canDrawOverlays(context)

        val notifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        return PermissionStatusSnapshot(
            microphoneGranted = mic,
            overlayGranted = overlay,
            accessibilityEnabled = isAccessibilityServiceEnabled(context),
            notificationsGranted = notifications,
            notificationListenerEnabled = isNotificationListenerEnabled(context),
            usageStatsGranted = AppUsageStatsProvider.isUsageStatsPermissionGranted(context)
        )
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            ?: return false
        val expectedComponent = ComponentName(context, AaZarAccessibilityService::class.java)
        val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        if (enabledServices.any {
                it.resolveInfo?.serviceInfo?.let { si ->
                    ComponentName(si.packageName, si.name) == expectedComponent
                } == true
            }
        ) {
            return true
        }
        val flatName = expectedComponent.flattenToString()
        val enabledSetting = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabledSetting.split(':').any { it.equals(flatName, ignoreCase = true) }
    }

    fun isNotificationListenerEnabled(context: Context): Boolean {
        val expectedComponent = ComponentName(context, AaZarNotificationListenerService::class.java)
        val flatName = expectedComponent.flattenToString()
        val shortFlatName = expectedComponent.flattenToShortString()
        val enabledListeners = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        return enabledListeners.split(':').any {
            it.equals(flatName, ignoreCase = true) || it.equals(shortFlatName, ignoreCase = true)
        }
    }

    fun openOverlaySettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure { openAppDetailsSettings(context) }
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure { openAppDetailsSettings(context) }
    }

    fun openNotificationListenerSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure { openAppDetailsSettings(context) }
    }

    fun openUsageStatsSettings(context: Context) {
        runCatching { AppUsageStatsProvider.openUsageStatsSettings(context) }
            .onFailure { openAppDetailsSettings(context) }
    }

    fun openAppDetailsSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun queryLaunchableApps(context: Context): List<SupportedAppInfo> {
        val pm = context.packageManager
        val categories = listOf(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_INFO)
        val collected = LinkedHashMap<String, SupportedAppInfo>()

        for (category in categories) {
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(category)
            }
            val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, 0)
            }
            for (info in resolveInfos) {
                val pkg = info.activityInfo?.packageName ?: continue
                if (pkg == context.packageName) continue
                if (collected.containsKey(pkg)) continue
                val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
                if (label.isNotBlank()) {
                    collected[pkg] = SupportedAppInfo(label = label, packageName = pkg)
                }
            }
        }

        return collected.values.sortedBy { it.label.lowercase(Locale.GERMAN) }
    }

    fun launchAppByName(context: Context, query: String): Result<String> {
        val cleanedQuery = query.trim().lowercase(Locale.GERMAN)
        if (cleanedQuery.isBlank()) {
            return Result.failure(IllegalArgumentException("Kein App-Name angegeben."))
        }

        if (cleanedQuery in listOf("einstellungen", "settings", "systemeinstellungen")) {
            val settingsIntent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settingsIntent)
            return Result.success("Einstellungen")
        }

        val apps = queryLaunchableApps(context)
        val candidateTerms = buildList {
            add(cleanedQuery)
            germanAppAliases[cleanedQuery]?.let { addAll(it) }
            cleanedQuery.split(' ').filter { it.length >= 3 }.forEach { token ->
                add(token)
                germanAppAliases[token]?.let { addAll(it) }
            }
        }.distinct()

        val match = candidateTerms.firstNotNullOfOrNull { term ->
            apps.firstOrNull { it.label.lowercase(Locale.GERMAN) == term }
                ?: apps.firstOrNull {
                    val labelLower = it.label.lowercase(Locale.GERMAN)
                    labelLower.contains(term) || term.contains(labelLower)
                }
                ?: apps.firstOrNull {
                    it.packageName.lowercase(Locale.ROOT).contains(term)
                }
        } ?: return Result.failure(IllegalStateException("Keine App für „$query“ gefunden."))

        val launchIntent = context.packageManager.getLaunchIntentForPackage(match.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: return Result.failure(IllegalStateException("App „${match.label}“ kann nicht gestartet werden."))

        context.startActivity(launchIntent)
        return Result.success(match.label)
    }
}
