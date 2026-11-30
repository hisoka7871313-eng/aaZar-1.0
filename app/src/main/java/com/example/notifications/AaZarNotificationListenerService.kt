package com.example.notifications

import android.app.Notification
import android.content.ComponentName
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DeviceNotificationItem(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val postTime: Long,
    val isOngoing: Boolean
)

object NotificationBridge {

    private var serviceRef: WeakReference<AaZarNotificationListenerService>? = null

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _activeNotifications = MutableStateFlow<List<DeviceNotificationItem>>(emptyList())
    val activeNotifications: StateFlow<List<DeviceNotificationItem>> = _activeNotifications.asStateFlow()

    fun attach(service: AaZarNotificationListenerService) {
        serviceRef = WeakReference(service)
        _isConnected.value = true
        service.refreshActiveNotifications()
    }

    fun detach() {
        serviceRef = null
        _isConnected.value = false
    }

    fun updateNotifications(items: List<DeviceNotificationItem>) {
        _activeNotifications.value = items
    }

    fun refreshNow() {
        serviceRef?.get()?.refreshActiveNotifications()
    }

    fun summarizeNotifications(maxItems: Int = 6): String {
        val items = _activeNotifications.value.filterNot { it.isOngoing }.ifEmpty { _activeNotifications.value }
        if (items.isEmpty()) {
            return if (_isConnected.value) {
                "Aktuell liegen keine ungelesenen Benachrichtigungen vor."
            } else {
                "Benachrichtigungszugriff ist noch nicht aktiviert. Bitte unter System -> Berechtigungen freigeben."
            }
        }
        val formatter = SimpleDateFormat("HH:mm", Locale.GERMAN)
        return buildString {
            append("${items.size} aktive Benachrichtigung(en):\n")
            items.take(maxItems).forEachIndexed { index, item ->
                val time = formatter.format(Date(item.postTime))
                val snippet = item.text.ifBlank { item.title }.take(80)
                append("${index + 1}. [${item.appName} • $time] ${item.title}")
                if (item.text.isNotBlank() && item.text != item.title) {
                    append(": $snippet")
                }
                append('\n')
            }
        }.trim()
    }
}

class AaZarNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        NotificationBridge.attach(this)
    }

    override fun onListenerDisconnected() {
        NotificationBridge.detach()
        runCatching {
            requestRebind(ComponentName(this, AaZarNotificationListenerService::class.java))
        }
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refreshActiveNotifications()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refreshActiveNotifications()
    }

    fun refreshActiveNotifications() {
        val list = runCatching { activeNotifications.orEmpty().toList() }.getOrDefault(emptyList())
        val pm = applicationContext.packageManager
        val selfPkg = applicationContext.packageName

        val mapped = list
            .filter { it.packageName != selfPkg }
            .mapNotNull { sbn ->
                val extras = sbn.notification?.extras
                val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
                val text = (extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)
                    ?: extras?.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
                if (title.isBlank() && text.isBlank()) return@mapNotNull null

                val appLabel = resolveAppLabel(pm, sbn.packageName)
                DeviceNotificationItem(
                    key = sbn.key,
                    packageName = sbn.packageName,
                    appName = appLabel,
                    title = title.ifBlank { appLabel },
                    text = text,
                    postTime = sbn.postTime,
                    isOngoing = (sbn.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
                )
            }
            .sortedByDescending { it.postTime }

        NotificationBridge.updateNotifications(mapped)
    }

    private fun resolveAppLabel(pm: PackageManager, pkg: String): String {
        return runCatching {
            val info = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(info).toString().trim()
        }.getOrElse { pkg.substringAfterLast('.') }
    }
}
