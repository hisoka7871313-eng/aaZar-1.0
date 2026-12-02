package com.example.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.overlay.OverlayStateBridge
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

object WakeWordBridge {
    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _isPausedByPrimaryMic = MutableStateFlow(false)
    val isPausedByPrimaryMic: StateFlow<Boolean> = _isPausedByPrimaryMic.asStateFlow()

    private val _lastHeardSnippet = MutableStateFlow<String?>(null)
    val lastHeardSnippet: StateFlow<String?> = _lastHeardSnippet.asStateFlow()

    private val _detectedCommand = MutableStateFlow<String?>(null)
    val detectedCommand: StateFlow<String?> = _detectedCommand.asStateFlow()

    private val _wakeOnlyTriggered = MutableStateFlow(false)
    val wakeOnlyTriggered: StateFlow<Boolean> = _wakeOnlyTriggered.asStateFlow()

    private val _noiseFilterLevel = MutableStateFlow(2)
    val noiseFilterLevel: StateFlow<Int> = _noiseFilterLevel.asStateFlow()

    fun setPausedByPrimaryMic(paused: Boolean) {
        _isPausedByPrimaryMic.value = paused
    }

    fun setNoiseFilterLevel(level: Int) {
        _noiseFilterLevel.value = level.coerceIn(1, 3)
    }

    fun setRunning(running: Boolean) {
        _isRunning.value = running
    }

    fun updateSnippet(text: String?) {
        _lastHeardSnippet.value = text
    }

    fun publishDetectedCommand(command: String) {
        _detectedCommand.value = command
    }

    fun consumeDetectedCommand() {
        _detectedCommand.value = null
    }

    fun triggerWakeOnly() {
        _wakeOnlyTriggered.value = true
    }

    fun consumeWakeOnly() {
        _wakeOnlyTriggered.value = false
    }
}

/**
 * Visible foreground microphone service for opt-in "aaZar" wake-word listening
 * with adaptive background noise vs. speech filtering.
 */
class WakeWordForegroundService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var recognizer: SpeechRecognizer? = null
    private var isActive = false
    private val noiseFilter = AudioNoiseSpeechFilter(initialLevel = WakeWordBridge.noiseFilterLevel.value)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        serviceScope.launch {
            WakeWordBridge.isPausedByPrimaryMic.collect { paused ->
                if (!isActive) return@collect
                if (paused) {
                    mainHandler.removeCallbacksAndMessages(null)
                    recognizer?.let {
                        runCatching { it.cancel() }
                        runCatching { it.destroy() }
                    }
                    recognizer = null
                } else {
                    scheduleNextListenCycle(450L)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val micGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!micGranted) {
            stopSelf()
            return START_NOT_STICKY
        }

        ensureChannel()
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: SecurityException) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (!isActive) {
            isActive = true
            WakeWordBridge.setRunning(true)
            if (!WakeWordBridge.isPausedByPrimaryMic.value) {
                scheduleNextListenCycle(150L)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        isActive = false
        serviceScope.cancel()
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.post {
            recognizer?.let {
                runCatching { it.cancel() }
                runCatching { it.destroy() }
            }
            recognizer = null
        }
        WakeWordBridge.setRunning(false)
        WakeWordBridge.updateSnippet(null)
        super.onDestroy()
    }

    private fun scheduleNextListenCycle(delayMs: Long) {
        if (!isActive || WakeWordBridge.isPausedByPrimaryMic.value) return
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({ startWakeWordPass() }, delayMs)
    }

    private fun startWakeWordPass() {
        if (!isActive || WakeWordBridge.isPausedByPrimaryMic.value) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            stopSelf()
            return
        }

        noiseFilter.setFilterLevel(WakeWordBridge.noiseFilterLevel.value)
        noiseFilter.resetSession()

        recognizer?.let {
            runCatching { it.cancel() }
            runCatching { it.destroy() }
        }

        val sr = SpeechRecognizer.createSpeechRecognizer(applicationContext)
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                noiseFilter.onRmsSample(rmsdB)
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}

            override fun onError(error: Int) {
                val backoff = if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 2000L else 900L
                scheduleNextListenCycle(backoff)
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                val confidences = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                val text = matches.firstOrNull()?.trim().orEmpty()
                var nextDelayMs = 450L

                if (text.isNotBlank()) {
                    if (!noiseFilter.acceptFinalUtterance(text, confidences)) {
                        WakeWordBridge.updateSnippet("[Störgeräusch ignoriert]")
                        scheduleNextListenCycle(nextDelayMs)
                        return
                    }

                    WakeWordBridge.updateSnippet(text)
                    val lower = text.lowercase(Locale.GERMAN)
                    if (lower.contains("aazar") || lower.contains("asa") || lower.contains("azar")) {
                        OverlayStateBridge.updateStatus("aaZar erkannt")
                        val strippedCommand = text.replaceFirst(
                            Regex("^(?i)(hey\\s+|ok\\s+|hallo\\s+)?(aazar|azar|asa)[,:]?\\s*"),
                            ""
                        ).trim()

                        if (strippedCommand.isNotBlank()) {
                            WakeWordBridge.publishDetectedCommand(strippedCommand)
                            openAssistantVoice(startMicImmediately = false)
                            nextDelayMs = 1800L
                        } else {
                            WakeWordBridge.triggerWakeOnly()
                            openAssistantVoice(startMicImmediately = true)
                            nextDelayMs = 5500L
                        }
                    }
                }
                scheduleNextListenCycle(nextDelayMs)
            }

            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching { sr.startListening(intent) }
            .onFailure { scheduleNextListenCycle(1500L) }
    }

    private fun openAssistantVoice(startMicImmediately: Boolean) {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EXTRA_OPEN_VOICE, true)
            putExtra(EXTRA_START_MIC_IMMEDIATELY, startMicImmediately)
        }
        runCatching { startActivity(openIntent) }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "aaZar Mikrofon-Aktivierungswort",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Zeigt an, wenn aaZar sichtbar auf das Aktivierungswort hört."
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openPending = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopPending = PendingIntent.getService(
            this,
            11,
            Intent(this, WakeWordForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.wakeword_notification_title))
            .setContentText(getString(R.string.wakeword_notification_text))
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_media_pause, "Stoppen", stopPending)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "aazar_wakeword_channel"
        const val NOTIFICATION_ID = 4102
        const val ACTION_STOP = "com.example.voice.ACTION_STOP_WAKEWORD"
        const val EXTRA_OPEN_VOICE = "extra_open_voice"
        const val EXTRA_START_MIC_IMMEDIATELY = "extra_start_mic_immediately"

        fun start(context: Context) {
            val intent = Intent(context, WakeWordForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WakeWordForegroundService::class.java))
        }
    }
}
