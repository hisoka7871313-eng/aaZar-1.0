package com.example.system

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.view.KeyEvent
import java.net.URLEncoder
import java.util.Locale

/**
 * Executes real Android system utilities and hardware/app intents on behalf of aaZar.
 * No fake/simulated values; always reflects actual device state and Android APIs.
 */
object DeviceActionExecutor {

    @Volatile
    private var lastTorchOn: Boolean = false

    fun toggleFlashlight(context: Context, enable: Boolean?): String {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return "Kamera-/Taschenlampen-Dienst ist auf diesem Gerät nicht verfügbar."

        val cameraId = runCatching {
            cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull() ?: return "Keine Taschenlampe / kein Blitzlicht an diesem Gerät gefunden."

        val targetState = enable ?: !lastTorchOn
        return runCatching {
            cm.setTorchMode(cameraId, targetState)
            lastTorchOn = targetState
            if (targetState) "Taschenlampe eingeschaltet." else "Taschenlampe ausgeschaltet."
        }.getOrElse { err ->
            "Taschenlampe konnte nicht geschaltet werden: ${err.localizedMessage ?: "Kamera belegt"}"
        }
    }

    fun adjustVolume(context: Context, mode: String): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return "Audio-Steuerung nicht verfügbar."
        val normalized = mode.trim().uppercase(Locale.ROOT)
        return when (normalized) {
            "UP", "LOUDER", "LAUTER" -> {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                val pct = volumePercent(am, AudioManager.STREAM_MUSIC)
                "Medienlautstärke erhöht (ca. $pct%)."
            }
            "DOWN", "QUIETER", "LEISER" -> {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                val pct = volumePercent(am, AudioManager.STREAM_MUSIC)
                "Medienlautstärke verringert (ca. $pct%)."
            }
            "MAX", "FULL" -> {
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, max, AudioManager.FLAG_SHOW_UI)
                "Medienlautstärke auf 100% gestellt."
            }
            "MUTE", "STUMM", "LEISE_ALLES" -> {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                runCatching { am.ringerMode = AudioManager.RINGER_MODE_SILENT }
                "Ton stummgeschaltet."
            }
            "UNMUTE", "TON_AN" -> {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                runCatching { am.ringerMode = AudioManager.RINGER_MODE_NORMAL }
                "Ton wieder aktiviert."
            }
            "VIBRATE", "VIBRIEREN" -> {
                runCatching { am.ringerMode = AudioManager.RINGER_MODE_VIBRATE }
                "Klingelton auf Vibrieren gestellt."
            }
            else -> {
                val pct = volumePercent(am, AudioManager.STREAM_MUSIC)
                "Aktuelle Medienlautstärke: $pct%."
            }
        }
    }

    private fun volumePercent(am: AudioManager, stream: Int): Int {
        val cur = am.getStreamVolume(stream)
        val max = am.getStreamMaxVolume(stream).coerceAtLeast(1)
        return ((cur * 100f) / max).toInt()
    }

    fun mediaControl(context: Context, command: String): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return "Mediensteuerung nicht verfügbar."
        val normalized = command.trim().uppercase(Locale.ROOT)
        val keyCode = when (normalized) {
            "NEXT", "SKIP", "WEITER", "NAECHSTER" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "PREVIOUS", "PREV", "ZURUECK", "VORHERIGER" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "STOP" -> KeyEvent.KEYCODE_MEDIA_STOP
            "PAUSE" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "PLAY" -> KeyEvent.KEYCODE_MEDIA_PLAY
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        return runCatching {
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            when (keyCode) {
                KeyEvent.KEYCODE_MEDIA_NEXT -> "Nächster Titel abgespielt."
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "Vorheriger Titel gestartet."
                KeyEvent.KEYCODE_MEDIA_STOP -> "Medienwiedergabe gestoppt."
                else -> "Medienwiedergabe umgeschaltet (Play/Pause)."
            }
        }.getOrElse { err ->
            "Medienbefehl fehlgeschlagen: ${err.localizedMessage}"
        }
    }

    fun setTimer(context: Context, durationSeconds: Int, label: String?): String {
        val safeSeconds = durationSeconds.coerceIn(5, 24 * 3600)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, safeSeconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label?.takeIf { it.isNotBlank() } ?: "aaZar Timer")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            val mins = safeSeconds / 60
            val secs = safeSeconds % 60
            val timeDesc = if (mins > 0 && secs == 0) "$mins Min." else "${mins}m ${secs}s"
            "Timer ($timeDesc${if (!label.isNullOrBlank()) " – $label" else ""}) in der Uhr-App geöffnet."
        }.getOrElse {
            "Keine Uhr-App für Timer gefunden."
        }
    }

    fun setAlarm(context: Context, hour: Int, minute: Int, label: String?): String {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, safeHour)
            putExtra(AlarmClock.EXTRA_MINUTES, safeMinute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label?.takeIf { it.isNotBlank() } ?: "aaZar Wecker")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            String.format(Locale.GERMAN, "Wecker für %02d:%02d Uhr in der Uhr-App geöffnet.", safeHour, safeMinute)
        }.getOrElse {
            "Keine Uhr-App für Wecker gefunden."
        }
    }

    fun createCalendarEvent(context: Context, title: String, minutesFromNow: Int?): String {
        val startMs = System.currentTimeMillis() + ((minutesFromNow ?: 60).coerceAtLeast(5) * 60_000L)
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title.ifBlank { "aaZar Termin" })
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, startMs + 3_600_000L)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            "Kalender-Termin „${title.ifBlank { "Termin" }}“ vorbereitet."
        }.getOrElse {
            "Keine Kalender-App gefunden."
        }
    }

    fun openWebSearch(context: Context, queryOrUrl: String, platform: String): String {
        val cleaned = queryOrUrl.trim()
        if (cleaned.isBlank()) return "Kein Suchbegriff oder Link angegeben."

        val encoded = runCatching { URLEncoder.encode(cleaned, "UTF-8") }.getOrDefault(cleaned)
        val url = when {
            cleaned.startsWith("http://", ignoreCase = true) ||
                cleaned.startsWith("https://", ignoreCase = true) -> cleaned
            platform.equals("YOUTUBE", ignoreCase = true) ->
                "https://www.youtube.com/results?search_query=$encoded"
            platform.equals("MAPS", ignoreCase = true) ->
                "https://www.google.com/maps/search/?api=1&query=$encoded"
            platform.equals("SPOTIFY", ignoreCase = true) ->
                "https://open.spotify.com/search/$encoded"
            platform.equals("PLAYSTORE", ignoreCase = true) ->
                "https://play.google.com/store/search?q=$encoded&c=apps"
            else -> "https://www.google.com/search?q=$encoded"
        }

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            when (platform.uppercase(Locale.ROOT)) {
                "YOUTUBE" -> "YouTube-Suche für „$cleaned“ geöffnet."
                "MAPS" -> "Karten-Suche für „$cleaned“ geöffnet."
                "SPOTIFY" -> "Spotify-Suche für „$cleaned“ geöffnet."
                "PLAYSTORE" -> "Play Store Suche für „$cleaned“ geöffnet."
                else -> "Websuche/Link für „$cleaned“ geöffnet."
            }
        }.getOrElse {
            "Keine App zum Öffnen des Links gefunden."
        }
    }

    fun copyToClipboard(context: Context, text: String): String {
        val clean = text.trim()
        if (clean.isBlank()) return "Kein Text zum Kopieren angegeben."
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return "Zwischenablage nicht verfügbar."
        cm.setPrimaryClip(ClipData.newPlainText("aaZar", clean))
        return "In die Zwischenablage kopiert: „${clean.take(60)}“."
    }

    fun prepareDial(context: Context, phoneNumber: String): String {
        val digits = phoneNumber.filter { it.isDigit() || it == '+' || it == '#' || it == '*' }
        if (digits.isBlank()) return "Keine gültige Telefonnummer erkannt."
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            "Telefon-App mit Nummer $digits geöffnet (du entscheidest vor dem Anrufen)."
        }.getOrElse {
            "Telefon-App konnte nicht geöffnet werden."
        }
    }

    fun getDeviceHealthSummary(context: Context): String {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val batteryPct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        val isCharging = bm?.isCharging == true

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val availRamMb = memInfo.availMem / (1024L * 1024L)
        val totalRamMb = memInfo.totalMem / (1024L * 1024L)

        val statFs = StatFs(Environment.getDataDirectory().path)
        val availStorageGb = (statFs.availableBytes / (1024.0 * 1024.0 * 1024.0))
        val totalStorageGb = (statFs.totalBytes / (1024.0 * 1024.0 * 1024.0))

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val netText = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WLAN verbunden"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobilfunk aktiv"
            else -> "Online"
        }

        val batteryText = if (batteryPct in 0..100) {
            "$batteryPct%${if (isCharging) " (lädt)" else ""}"
        } else {
            "unbekannt"
        }

        return String.format(
            Locale.GERMAN,
            "Gerätestatus: Akku %s • RAM frei: %d/%d MB • Speicher frei: %.1f/%.1f GB • Netz: %s.",
            batteryText,
            availRamMb,
            totalRamMb,
            availStorageGb,
            totalStorageGb,
            netText
        )
    }
}
