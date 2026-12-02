package com.example.overlay

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.accessibility.AccessibilityBridge
import com.example.data.ai.AiInterpretationResult
import com.example.data.ai.AiUserContext
import com.example.data.ai.AssistantAction
import com.example.data.ai.ChatTurn
import com.example.data.ai.GeminiChatService
import com.example.data.cloud.AaZarCloudRepository
import com.example.data.cloud.AssistantTone
import com.example.data.cloud.MemoryCategory
import com.example.data.cloud.MemoryFact
import com.example.data.cloud.UserPersonalizationProfile
import com.example.data.local.PrivacyPreferencesRepository
import com.example.notifications.NotificationBridge
import com.example.screencapture.ScreenCaptureBridge
import com.example.screencapture.ScreenCaptureService
import com.example.system.AppUsageStatsProvider
import com.example.system.DeviceActionExecutor
import com.example.system.PermissionChecker
import com.example.voice.AudioNoiseSpeechFilter
import com.example.voice.WakeWordBridge
import com.example.voice.WakeWordForegroundService
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.view.animation.AccelerateDecelerateInterpolator
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Floating electric-blue dot over other apps (SYSTEM_ALERT_WINDOW).
 * - Draggable anywhere on screen
 * - Tap opens a compact aaZar window with visible activity status, inline Chatfeld,
 *   Mikrofon-Button, Stopptaste, and quick controls.
 */
class FloatingAssistantService : Service(), TextToSpeech.OnInitListener {

    private lateinit var windowManager: WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val geminiChatService by lazy { GeminiChatService() }
    private val cloudRepository by lazy { AaZarCloudRepository(applicationContext) }
    private val chatHistory = mutableListOf<ChatTurn>()

    @Volatile
    private var cachedProfile: UserPersonalizationProfile? = null

    @Volatile
    private var cachedMemories: List<MemoryFact> = emptyList()

    private var rootContainer: LinearLayout? = null
    private var menuPanel: LinearLayout? = null
    private var statusBadgeView: TextView? = null
    private var statusDotView: View? = null
    private var dotStatusRing: View? = null
    private var responseView: TextView? = null
    private var responseScrollView: ScrollView? = null
    private var confirmContainer: LinearLayout? = null
    private var confirmSummaryView: TextView? = null
    private var chatInputField: EditText? = null
    private var micButtonView: TextView? = null
    private var dotPulseAnimator: ObjectAnimator? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var isMenuExpanded = false
    private var dotSizeDp = 54
    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var isListening = false
    private var activeAiJob: Job? = null
    private var hopJob: Job? = null
    private var hopAnimator: ValueAnimator? = null
    private var projectionJob: Job? = null
    private var highlightOverlayView: FrameLayout? = null
    private var highlightClearRunnable: Runnable? = null
    private var projectionOverlayView: LinearLayout? = null
    private var projectionParams: WindowManager.LayoutParams? = null
    private var pendingSensitiveAction: AiInterpretationResult? = null
    private val noiseFilter = AudioNoiseSpeechFilter(initialLevel = WakeWordBridge.noiseFilterLevel.value)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        textToSpeech = TextToSpeech(applicationContext, this)
        serviceScope.launch {
            OverlayStateBridge.statusLabel.collect { label ->
                updateVisibleStatusUi(label)
            }
        }
        serviceScope.launch {
            PrivacyPreferencesRepository(applicationContext).settings
                .map { it.preferredGeminiModel }
                .distinctUntilChanged()
                .collect { modelName ->
                    geminiChatService.setPreferredModel(modelName)
                }
        }
        serviceScope.launch {
            OverlayStateBridge.visualEffects.collect { effect ->
                handleVisualEffect(effect)
            }
        }
        Firebase.auth.currentUser?.uid?.let { uid ->
            serviceScope.launch {
                cloudRepository.observeProfile(uid)
                    .catch { emit(null) }
                    .collectLatest { profile -> cachedProfile = profile }
            }
            serviceScope.launch {
                cloudRepository.observeMemories(uid)
                    .catch { emit(emptyList()) }
                    .collectLatest { memories -> cachedMemories = memories }
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = textToSpeech?.setLanguage(Locale.GERMAN)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                textToSpeech?.language = Locale.getDefault()
            }
            ttsReady = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            OverlayStateBridge.emitEvent(OverlayCommandEvent.OverlayDisabledByUser)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        dotSizeDp = intent?.getIntExtra(EXTRA_DOT_SIZE_DP, 54)?.coerceIn(44, 72) ?: 54

        ensureChannel()
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val micGranted = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                val fgsType = if (micGranted) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                }
                startForeground(NOTIFICATION_ID, notification, fgsType)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                runCatching {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    )
                }.onFailure {
                    stopSelf()
                    return START_NOT_STICKY
                }
            } else {
                stopSelf()
                return START_NOT_STICKY
            }
        }

        if (rootContainer == null) {
            attachFloatingView()
        } else {
            updateVisibleStatusUi(OverlayStateBridge.statusLabel.value)
        }
        OverlayStateBridge.setOverlayActive(true)
        OverlayStateBridge.updateStatus("Bereit")
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopInlineMic()
        activeAiJob?.cancel()
        hopJob?.cancel()
        hopAnimator?.cancel()
        projectionJob?.cancel()
        clearScreenHighlight()
        clearScreenProjection()
        runCatching {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        }
        textToSpeech = null
        serviceScope.cancel()
        dotPulseAnimator?.cancel()
        dotPulseAnimator = null
        rootContainer?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        rootContainer = null
        menuPanel = null
        statusBadgeView = null
        statusDotView = null
        dotStatusRing = null
        responseView = null
        responseScrollView = null
        confirmContainer = null
        confirmSummaryView = null
        pendingSensitiveAction = null
        chatInputField = null
        micButtonView = null
        OverlayStateBridge.setOverlayActive(false)
        super.onDestroy()
    }

    private fun attachFloatingView() {
        if (!::windowManager.isInitialized) {
            windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        }

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(20)
            y = dp(220)
        }
        layoutParams = params

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.START
        }

        // Small glowing round electric-blue dot
        val dotSizePx = dp(dotSizeDp)
        val dotWrapper = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dotSizePx, dotSizePx)
            contentDescription = "aaZar schwebender Assistentenpunkt"
        }

        val outerHalo = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(dotSizePx, dotSizePx)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#383B82F6"))
                setStroke(dp(2), Color.parseColor("#FF38BDF8"))
            }
        }
        dotStatusRing = outerHalo

        val innerSizePx = dp((dotSizeDp * 0.64f).toInt())
        val innerOrb = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(innerSizePx, innerSizePx, Gravity.CENTER)
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.parseColor("#FF22D3EE"),
                    Color.parseColor("#FF3B82F6"),
                    Color.parseColor("#FF1D4ED8")
                )
            ).apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(1), Color.parseColor("#CCFFFFFF"))
            }
        }

        // Tiny visible activity dot on the corner of the blue orb
        val miniIndicator = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(10), dp(10), Gravity.BOTTOM or Gravity.END).apply {
                marginEnd = dp(3)
                bottomMargin = dp(3)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#FF10B981"))
                setStroke(dp(1), Color.parseColor("#FF06080D"))
            }
        }
        statusDotView = miniIndicator

        dotWrapper.addView(outerHalo)
        dotWrapper.addView(innerOrb)
        dotWrapper.addView(miniIndicator)

        dotPulseAnimator = ObjectAnimator.ofPropertyValuesHolder(
            outerHalo,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 0.92f, 1.08f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.92f, 1.08f),
            PropertyValuesHolder.ofFloat(View.ALPHA, 0.72f, 1.0f)
        ).apply {
            duration = 1400L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            start()
        }

        val panel = buildAaZarFloatingWindow().apply {
            visibility = View.GONE
        }
        menuPanel = panel

        // Draggable touch handling + tap to expand/collapse
        val (screenW, screenH) = screenDimensions()
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        dotWrapper.setOnTouchListener { _, event ->
            val currentParams = layoutParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = currentParams.x
                    initialY = currentParams.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > dp(5) || abs(dy) > dp(5)) {
                        moved = true
                    }
                    currentParams.x = (initialX + dx).coerceIn(0, (screenW - dotSizePx).coerceAtLeast(0))
                    currentParams.y = (initialY + dy).coerceIn(dp(24), (screenH - dotSizePx - dp(24)).coerceAtLeast(dp(24)))
                    runCatching { windowManager.updateViewLayout(container, currentParams) }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        toggleMenu()
                    }
                    true
                }

                else -> false
            }
        }

        container.addView(dotWrapper)
        container.addView(panel)
        rootContainer = container
        windowManager.addView(container, params)
    }

    private fun buildAaZarFloatingWindow(): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val lp = LinearLayout.LayoutParams(dp(288), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            }
            layoutParams = lp
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F50B1018"))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.parseColor("#FF3B82F6"))
            }
        }

        // Header: Visible Activity Status + Close Button
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val statusBadge = TextView(this).apply {
            text = "aaZar • ${OverlayStateBridge.statusLabel.value}"
            setTextColor(Color.parseColor("#FF60A5FA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(Typeface.DEFAULT_BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        statusBadgeView = statusBadge

        val closeBtn = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#FF94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(4), dp(4), dp(4))
            contentDescription = "aaZar Fenster schließen"
            setOnClickListener { collapseMenu() }
        }
        headerRow.addView(statusBadge)
        headerRow.addView(closeBtn)
        panel.addView(headerRow)

        // Compact Gemini Response Area
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
            }
            visibility = View.GONE
        }
        val replyText = TextView(this).apply {
            text = ""
            setTextColor(Color.parseColor("#FFF1F5F9"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF131A26"))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.parseColor("#FF1F2B3E"))
            }
        }
        scroll.addView(replyText)
        responseScrollView = scroll
        responseView = replyText
        panel.addView(scroll)

        // Inline Sensitive Action Confirmation Bar (shown only when Gemini detects a sensitive action)
        val confirmBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
            }
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF241610"))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.parseColor("#FFF59E0B"))
            }
            visibility = View.GONE
        }

        val confirmSummary = TextView(this).apply {
            text = ""
            setTextColor(Color.parseColor("#FFFDE68A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        confirmSummaryView = confirmSummary
        confirmBox.addView(confirmSummary)

        val confirmButtonsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
            }
        }
        confirmButtonsRow.addView(
            createCompactButton("Bestätigen", "#FFF59E0B", "#FF0B1018") {
                confirmPendingOverlayAction()
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(4)
            }
        )
        confirmButtonsRow.addView(
            createCompactButton("Abbrechen", "#FF1E293B", "#FFE2E8F0") {
                dismissPendingOverlayAction()
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4)
            }
        )
        confirmBox.addView(confirmButtonsRow)
        confirmContainer = confirmBox
        panel.addView(confirmBox)

        // Inline Chatfeld + Send Button
        val chatRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
            }
        }

        val inputField = EditText(this).apply {
            hint = "Chat mit aaZar…"
            setHintTextColor(Color.parseColor("#FF64748B"))
            setTextColor(Color.parseColor("#FFF1F5F9"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_SEND
            maxLines = 2
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF131A26"))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.parseColor("#FF2563EB"))
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    val msg = text?.toString()?.trim().orEmpty()
                    if (msg.isNotBlank()) {
                        setText("")
                        sendInlineGeminiMessage(msg)
                    }
                    true
                } else {
                    false
                }
            }
        }
        chatInputField = inputField

        val sendBtn = TextView(this).apply {
            text = "Senden"
            setTextColor(Color.parseColor("#FFF1F5F9"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(Typeface.DEFAULT_BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(9), dp(10), dp(9))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF3B82F6"))
                cornerRadius = dp(12).toFloat()
            }
            setOnClickListener {
                val msg = inputField.text?.toString()?.trim().orEmpty()
                if (msg.isNotBlank()) {
                    inputField.setText("")
                    hideSoftKeyboard(inputField)
                    sendInlineGeminiMessage(msg)
                }
            }
        }

        chatRow.addView(inputField)
        chatRow.addView(sendBtn)
        panel.addView(chatRow)

        // Primary Action Row: Mikrofon-Button + Stopptaste
        val primaryControlsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
            }
        }

        val micBtn = createCompactButton("Mikrofon", "#FF1E3A8A", "#FFE0F2FE") {
            if (isListening) {
                stopInlineMic()
                OverlayStateBridge.updateStatus("Bereit")
            } else {
                startInlineMic()
            }
        }
        micButtonView = micBtn
        primaryControlsRow.addView(
            micBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(4)
            }
        )

        val stopBtn = createCompactButton("Stopp", "#FF7F1D1D", "#FFFEE2E2") {
            executeEmergencyStop()
        }
        primaryControlsRow.addView(
            stopBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4)
            }
        )
        panel.addView(primaryControlsRow)

        // Accessibility Quick Navigation Row (Zurück / Home / App)
        val navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
            }
        }

        navRow.addView(
            createCompactButton("Zurück", "#FF162032", "#FFE2E8F0") {
                val ok = AccessibilityBridge.performBack()
                OverlayStateBridge.updateStatus(if (ok) "Zurück" else "Hilfe nötig")
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(3)
            }
        )

        navRow.addView(
            createCompactButton("Home", "#FF162032", "#FFE2E8F0") {
                val ok = AccessibilityBridge.performHome()
                OverlayStateBridge.updateStatus(if (ok) "Home" else "Hilfe nötig")
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(3)
                marginEnd = dp(3)
            }
        )

        navRow.addView(
            createCompactButton("Vollbild", "#FF162032", "#FF93C5FD") {
                OverlayStateBridge.emitEvent(OverlayCommandEvent.OpenChatAssistant)
                openMainScreen(MainActivity.DESTINATION_CHAT)
                collapseMenu()
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(3)
            }
        )
        panel.addView(navRow)

        // Extra Quick Row: Herumspringen + Mitteilungen
        val smartRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
            }
        }

        smartRow.addView(
            createCompactButton("Herumspringen", "#FF162032", "#FF38BDF8") {
                OverlayStateBridge.emitVisualEffect(OverlayVisualEffect.HopAround(hops = 6))
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(3)
            }
        )

        smartRow.addView(
            createCompactButton("Mitteilungen", "#FF162032", "#FF22D3EE") {
                NotificationBridge.refreshNow()
                val summary = NotificationBridge.summarizeNotifications()
                showResponseText("aaZar:\n$summary")
                speakIfReady(summary)
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(2)
                marginEnd = dp(2)
            }
        )

        smartRow.addView(
            createCompactButton("Text lesen", "#FF162032", "#FF60A5FA") {
                val fullText = AccessibilityBridge.captureFullVisibleText()
                val result = fullText ?: "Kein lesbarer Bildschirmtext erkannt (Bedienungshilfe prüfen)."
                showResponseText("aaZar:\n$result")
                speakIfReady(result.take(400))
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(3)
            }
        )
        panel.addView(smartRow)

        // Deactivate Overlay Button
        panel.addView(
            createMenuButton("Punkt ausblenden", "#FF1E293B", "#FF94A3B8") {
                OverlayStateBridge.emitEvent(OverlayCommandEvent.OverlayDisabledByUser)
                stopSelf()
            }
        )

        return panel
    }

    private fun sendInlineGeminiMessage(prompt: String) {
        activeAiJob?.cancel()
        pendingSensitiveAction = null
        confirmContainer?.visibility = View.GONE
        OverlayStateBridge.updateStatus("aaZar denkt…")
        showResponseText("Du: $prompt\n\naaZar denkt nach…")

        activeAiJob = serviceScope.launch {
            try {
                val settings = runCatching {
                    PrivacyPreferencesRepository(applicationContext).settings.first()
                }.getOrNull()
                val screenSummary = if (AccessibilityBridge.isConnected.value && settings?.allowScreenContextAnalysis != false) {
                    AccessibilityBridge.captureVisibleUiSummaryOnRequest()
                } else null
                val liveBitmap = if (settings?.allowScreenContextAnalysis != false) {
                    ScreenCaptureBridge.capturedBitmap.value
                } else null
                NotificationBridge.refreshNow()
                val currentUser = Firebase.auth.currentUser
                val sortedMemories = cachedMemories.sortedWith(
                    compareByDescending<MemoryFact> { it.pinned }.thenByDescending { it.importance }
                )
                val (healthSummary, installedHint) = withContext(Dispatchers.IO) {
                    val health = DeviceActionExecutor.getDeviceHealthSummary(this@FloatingAssistantService)
                    val appsHint = PermissionChecker.queryLaunchableApps(this@FloatingAssistantService)
                        .take(16).joinToString(", ") { it.label }
                    health to appsHint
                }
                val userContext = AiUserContext(
                    userDisplayName = cachedProfile?.displayName?.takeIf { it.isNotBlank() }
                        ?: currentUser?.displayName.orEmpty(),
                    assistantTone = cachedProfile?.resolvedTone ?: AssistantTone.FREUNDLICH_SCHLAU,
                    customInstructions = cachedProfile?.customInstructions.orEmpty(),
                    memories = sortedMemories,
                    recentChatHistory = chatHistory.takeLast(8),
                    activeScreenSummary = screenSummary,
                    liveScreenBitmap = liveBitmap,
                    deviceHealthSummary = healthSummary,
                    installedAppsHint = installedHint,
                    activeNotificationsHint = NotificationBridge.summarizeNotifications()
                )

                val interpretation = geminiChatService.interpretCommand(
                    commandText = prompt,
                    activeScreenSummary = screenSummary,
                    userContext = userContext
                )

                if (currentUser != null) {
                    serviceScope.launch {
                        cloudRepository.saveChatMessage(isUser = true, text = prompt)
                        interpretation.rememberedFact?.takeIf { it.isNotBlank() }?.let { fact ->
                            cloudRepository.addMemoryFact(
                                content = fact,
                                category = MemoryCategory.fromRaw(interpretation.rememberedCategory),
                                importance = 4
                            )
                        }
                    }
                }

                val thoughtLine = interpretation.thoughtSummary?.let { "Gedankengang: $it\n" }.orEmpty()
                val proposed = interpretation.proposedAction
                if (interpretation.isSensitive || proposed is AssistantAction.SensitiveActionDraft) {
                    pendingSensitiveAction = interpretation
                    val reason = interpretation.sensitivityReason
                        ?: "Wichtige Aktion – bitte vor Ausführung ausdrücklich bestätigen."
                    confirmSummaryView?.text = "Bestätigung nötig: ${proposed.label}\n$reason"
                    confirmContainer?.visibility = View.VISIBLE

                    appendInlineHistory(prompt, interpretation.assistantReply)
                    if (currentUser != null) {
                        serviceScope.launch {
                            cloudRepository.saveChatMessage(
                                isUser = false,
                                text = interpretation.assistantReply,
                                thoughtSummary = interpretation.thoughtSummary
                            )
                        }
                    }
                    showResponseText("${thoughtLine}aaZar: ${interpretation.assistantReply}")
                    speakIfReady(interpretation.assistantReply)
                    OverlayStateBridge.updateStatus("Bestätigung nötig")
                    return@launch
                }

                if (proposed !is AssistantAction.AnswerOnly) {
                    val outcome = executeSafeOverlayAction(proposed)
                    appendInlineHistory(prompt, interpretation.assistantReply)
                    if (currentUser != null) {
                        serviceScope.launch {
                            cloudRepository.saveChatMessage(
                                isUser = false,
                                text = interpretation.assistantReply,
                                thoughtSummary = interpretation.thoughtSummary
                            )
                        }
                    }
                    showResponseText("${thoughtLine}aaZar: ${interpretation.assistantReply}\nStatus: $outcome")
                    speakIfReady(interpretation.assistantReply)
                    OverlayStateBridge.updateStatus("Bereit")
                    return@launch
                }

                var latestRawReply = ""
                geminiChatService.streamChat(chatHistory, prompt, userContext).collect { partial ->
                    latestRawReply = partial
                    val (cleaned, _) = GeminiChatService.extractMemoryTag(partial)
                    showResponseText("${thoughtLine}aaZar: $cleaned")
                }
                val (cleanReply, extractedMem) = GeminiChatService.extractMemoryTag(latestRawReply)
                if (cleanReply.isNotBlank()) {
                    appendInlineHistory(prompt, cleanReply)
                    if (currentUser != null) {
                        serviceScope.launch {
                            cloudRepository.saveChatMessage(isUser = false, text = cleanReply)
                            extractedMem?.let { (catRaw, fact) ->
                                cloudRepository.addMemoryFact(
                                    content = fact,
                                    category = MemoryCategory.fromRaw(catRaw),
                                    importance = 4
                                )
                            }
                        }
                    }
                    speakIfReady(cleanReply)
                    OverlayStateBridge.updateStatus("Bereit")
                } else {
                    showResponseText("Keine Antwort von Gemini erhalten.")
                    OverlayStateBridge.updateStatus("Fehler")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showResponseText("Fehler: ${e.localizedMessage ?: "Anfrage fehlgeschlagen"}")
                OverlayStateBridge.updateStatus("Fehler")
            }
        }
    }

    private fun confirmPendingOverlayAction() {
        val pending = pendingSensitiveAction ?: return
        pendingSensitiveAction = null
        confirmContainer?.visibility = View.GONE
        serviceScope.launch {
            val outcome = when (val action = pending.proposedAction) {
                is AssistantAction.SensitiveActionDraft -> {
                    "Freigegeben (${action.category.germanTitle}). Aus Sicherheitsgründen führt aaZar keine automatischen Zahlungen, Löschungen oder Nachrichten ohne manuelle App-Interaktion aus."
                }
                else -> executeSafeOverlayAction(action)
            }
            showResponseText("aaZar: $outcome")
            speakIfReady(outcome)
            OverlayStateBridge.updateStatus("Bereit")
        }
    }

    private fun dismissPendingOverlayAction() {
        if (pendingSensitiveAction == null) return
        pendingSensitiveAction = null
        confirmContainer?.visibility = View.GONE
        showResponseText("aaZar: Sensible Aktion abgebrochen und nicht ausgeführt.")
        OverlayStateBridge.updateStatus("Bereit")
    }

    private suspend fun executeSafeOverlayAction(action: AssistantAction): String {
        return when (action) {
            is AssistantAction.AnswerOnly -> "Antwort angezeigt."
            is AssistantAction.OpenApp -> {
                PermissionChecker.launchAppByName(this, action.appQuery).fold(
                    onSuccess = { appName -> "App „$appName“ geöffnet." },
                    onFailure = { err -> err.message ?: "App konnte nicht geöffnet werden." }
                )
            }
            is AssistantAction.NavigateBack -> {
                if (!AccessibilityBridge.isConnected.value) "Bedienungshilfe ist nicht aktiviert."
                else if (AccessibilityBridge.performBack()) "Zurück ausgeführt."
                else "Zurück fehlgeschlagen."
            }
            is AssistantAction.NavigateHome -> {
                if (!AccessibilityBridge.isConnected.value) "Bedienungshilfe ist nicht aktiviert."
                else if (AccessibilityBridge.performHome()) "Startbildschirm geöffnet."
                else "Startbildschirm fehlgeschlagen."
            }
            is AssistantAction.NavigateRecents -> {
                if (!AccessibilityBridge.isConnected.value) "Bedienungshilfe ist nicht aktiviert."
                else if (AccessibilityBridge.performRecents()) "Letzte Apps geöffnet."
                else "Aktion fehlgeschlagen."
            }
            is AssistantAction.Scroll -> {
                if (!AccessibilityBridge.isConnected.value) "Bedienungshilfe ist nicht aktiviert."
                else if (AccessibilityBridge.performScroll(action.forward, action.steps)) {
                    if (action.forward) "Nach unten gescrollt." else "Nach oben gescrollt."
                } else "Kein scrollbarer Bereich gefunden."
            }
            is AssistantAction.Swipe -> {
                if (!AccessibilityBridge.isConnected.value) "Bedienungshilfe ist nicht aktiviert."
                else if (AccessibilityBridge.performSwipe(action.direction.name)) {
                    "Wischgeste (${action.direction.germanLabel}) ausgeführt."
                } else "Wischgeste fehlgeschlagen."
            }
            is AssistantAction.TapCoordinates -> {
                if (!AccessibilityBridge.isConnected.value) "Bedienungshilfe ist nicht aktiviert."
                else if (AccessibilityBridge.performTapRatio(action.xRatio, action.yRatio)) {
                    "Tipp-Geste ausgeführt."
                } else "Tipp-Geste fehlgeschlagen."
            }
            is AssistantAction.MoveDotTo -> {
                collapseMenu()
                val moved = AccessibilityBridge.moveDotDirectlyTo(action.target, action.xRatio, action.yRatio)
                if (moved) {
                    "Direkt zu „${action.target}“ bewegt."
                } else {
                    "Ziel „${action.target}“ auf dem Bildschirm nicht gefunden."
                }
            }
            is AssistantAction.ClickNodeByText -> {
                if (!AccessibilityBridge.isConnected.value) "Bedienungshilfe ist nicht aktiviert."
                else if (AccessibilityBridge.clickNodeByText(action.targetText)) {
                    "Element „${action.targetText}“ angetippt."
                } else "Element „${action.targetText}“ nicht gefunden."
            }
            is AssistantAction.LongPressTarget -> {
                if (!AccessibilityBridge.isConnected.value) "Bedienungshilfe ist nicht aktiviert."
                else if (AccessibilityBridge.longPressNodeByText(action.targetText)) {
                    "Element „${action.targetText}“ lange gedrückt."
                } else "Element „${action.targetText}“ nicht lange drückbar."
            }
            is AssistantAction.HighlightText -> {
                if (!AccessibilityBridge.isConnected.value) {
                    "Bedienungshilfe ist nicht aktiviert."
                } else {
                    val match = AccessibilityBridge.highlightTextOnScreen(action.targetText)
                    if (match != null) {
                        "„${match.matchedText}“ auf dem Bildschirm markiert."
                    } else {
                        "Kein passendes Element „${action.targetText}“ auf dem Bildschirm gefunden."
                    }
                }
            }
            is AssistantAction.InsertTextIntoBox -> {
                if (!AccessibilityBridge.isConnected.value) {
                    "Bedienungshilfe ist nicht aktiviert."
                } else {
                    AccessibilityBridge.insertTextIntoBox(action.textToInsert, action.targetBoxHint).message
                }
            }
            is AssistantAction.ProjectOnScreen -> {
                OverlayStateBridge.emitVisualEffect(
                    OverlayVisualEffect.ProjectOnScreen(
                        queryOrUrl = action.queryOrUrl,
                        isTextOnly = action.isTextOnly
                    )
                )
                "Projiziere „${action.queryOrUrl}“ auf den Bildschirm."
            }
            is AssistantAction.ClearProjection -> {
                OverlayStateBridge.emitVisualEffect(OverlayVisualEffect.ClearProjection)
                "Projektion ausgeblendet."
            }
            is AssistantAction.ReadScreenText -> {
                if (!AccessibilityBridge.isConnected.value) {
                    "Bedienungshilfe ist nicht aktiviert."
                } else {
                    AccessibilityBridge.captureFullVisibleText()
                        ?: "Aktuell ist kein Text auf dem Bildschirm lesbar."
                }
            }
            is AssistantAction.HopOnScreen -> {
                OverlayStateBridge.emitVisualEffect(OverlayVisualEffect.HopAround(action.hops))
                "aaZar springt über den Bildschirm."
            }
            is AssistantAction.ReadNotifications -> {
                NotificationBridge.refreshNow()
                NotificationBridge.summarizeNotifications()
            }
            is AssistantAction.ShowStatistics -> {
                NotificationBridge.refreshNow()
                val notifCount = NotificationBridge.activeNotifications.value.size
                val historyCount = chatHistory.size
                val stats = withContext(Dispatchers.IO) {
                    val appsCount = PermissionChecker.queryLaunchableApps(this@FloatingAssistantService).size
                    AppUsageStatsProvider.collectSummary(
                        context = this@FloatingAssistantService,
                        totalAaZarCommandsCount = historyCount,
                        installedAppsCount = appsCount,
                        activeNotificationsCount = notifCount
                    )
                }
                stats.toGermanSummary()
            }
            is AssistantAction.ShowDeviceHealth -> DeviceActionExecutor.getDeviceHealthSummary(this)
            is AssistantAction.ToggleFlashlight -> DeviceActionExecutor.toggleFlashlight(this, action.enable)
            is AssistantAction.AdjustVolume -> DeviceActionExecutor.adjustVolume(this, action.mode)
            is AssistantAction.MediaControl -> DeviceActionExecutor.mediaControl(this, action.command)
            is AssistantAction.SetTimer -> DeviceActionExecutor.setTimer(this, action.durationSeconds, action.timerLabel)
            is AssistantAction.SetAlarm -> DeviceActionExecutor.setAlarm(this, action.hour, action.minute, action.alarmLabel)
            is AssistantAction.CreateCalendarEvent -> DeviceActionExecutor.createCalendarEvent(this, action.title, action.minutesFromNow)
            is AssistantAction.OpenWebSearch -> DeviceActionExecutor.openWebSearch(this, action.queryOrUrl, action.platform)
            is AssistantAction.CopyToClipboard -> DeviceActionExecutor.copyToClipboard(this, action.text)
            is AssistantAction.PrepareDial -> DeviceActionExecutor.prepareDial(this, action.phoneNumber)
            is AssistantAction.SaveMemory -> {
                if (Firebase.auth.currentUser != null) {
                    cloudRepository.addMemoryFact(
                        content = action.content,
                        category = MemoryCategory.fromRaw(action.category),
                        importance = 4
                    ).fold(
                        onSuccess = { "Dauerhaft gemerkt: „${action.content}“." },
                        onFailure = { "Erinnerung konnte nicht gespeichert werden: ${it.localizedMessage}" }
                    )
                } else {
                    "Bitte zuerst mit Google anmelden, um Erinnerungen in der Cloud zu speichern."
                }
            }
            is AssistantAction.WaitMillis -> {
                delay(action.durationMs)
                "Kurz gewartet (${action.durationMs}ms)."
            }
            is AssistantAction.MultiStepPlan -> {
                val results = mutableListOf<String>()
                for ((idx, step) in action.steps.withIndex()) {
                    if (step is AssistantAction.SensitiveActionDraft) {
                        results.add("Schritt ${idx + 1}: Bestätigung erforderlich")
                        break
                    }
                    results.add("${idx + 1}. ${executeSafeOverlayAction(step)}")
                    if (step !is AssistantAction.WaitMillis) {
                        delay(260L)
                    }
                }
                results.joinToString("\n")
            }
            is AssistantAction.SensitiveActionDraft -> "Wartet auf Bestätigung."
        }
    }

    private fun speakIfReady(text: String) {
        if (ttsReady && text.isNotBlank()) {
            textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
        }
    }

    private fun startInlineMic() {
        val micGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!micGranted) {
            showResponseText("Mikrofon-Berechtigung fehlt. Öffne aaZar zum Freigeben.")
            openMainScreen(MainActivity.DESTINATION_VOICE)
            collapseMenu()
            return
        }

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            showResponseText("Spracherkennung auf diesem Gerät nicht verfügbar. Nutze das Chatfeld.")
            return
        }

        stopInlineMic()
        WakeWordBridge.setPausedByPrimaryMic(true)
        runCatching { textToSpeech?.stop() }
        noiseFilter.setFilterLevel(WakeWordBridge.noiseFilterLevel.value)
        noiseFilter.resetSession()

        val sr = SpeechRecognizer.createSpeechRecognizer(applicationContext)
        speechRecognizer = sr
        isListening = true
        micButtonView?.text = "Hört zu…"
        OverlayStateBridge.updateStatus("Mikrofon aktiv")
        showResponseText("Ich höre zu… Sprich jetzt.")

        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                val telemetry = noiseFilter.onRmsSample(rmsdB)
                if (telemetry.isSpeechDetected) {
                    OverlayStateBridge.updateStatus("Sprache erkannt")
                }
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}

            override fun onError(error: Int) {
                releaseInlineRecognizer()
                isListening = false
                WakeWordBridge.setPausedByPrimaryMic(false)
                micButtonView?.text = "Mikrofon"
                OverlayStateBridge.updateStatus("Bereit")
                showResponseText("Keine Sprache erkannt (Code $error). Bitte erneut versuchen.")
            }

            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.trim().orEmpty()
                val confidences = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                releaseInlineRecognizer()
                isListening = false
                WakeWordBridge.setPausedByPrimaryMic(false)
                micButtonView?.text = "Mikrofon"
                if (spoken.isNotBlank() && noiseFilter.acceptFinalUtterance(spoken, confidences)) {
                    sendInlineGeminiMessage(spoken)
                } else if (spoken.isNotBlank()) {
                    OverlayStateBridge.updateStatus("Geräusch gefiltert")
                    showResponseText("Nur Hintergrundgeräusch erkannt und gefiltert.")
                } else {
                    OverlayStateBridge.updateStatus("Bereit")
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty()
                if (partial.isNotBlank() && noiseFilter.currentTelemetry().isSpeechDetected) {
                    showResponseText("Erkannt: $partial")
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1400L)
        }
        runCatching { sr.startListening(intent) }.onFailure { err ->
            releaseInlineRecognizer()
            isListening = false
            WakeWordBridge.setPausedByPrimaryMic(false)
            micButtonView?.text = "Mikrofon"
            OverlayStateBridge.updateStatus("Fehler")
            showResponseText("Mikrofon-Start fehlgeschlagen: ${err.localizedMessage}")
        }
    }

    private fun stopInlineMic() {
        isListening = false
        WakeWordBridge.setPausedByPrimaryMic(false)
        micButtonView?.text = "Mikrofon"
        releaseInlineRecognizer()
    }

    private fun releaseInlineRecognizer() {
        speechRecognizer?.let {
            runCatching { it.cancel() }
            runCatching { it.destroy() }
        }
        speechRecognizer = null
    }

    private fun appendInlineHistory(userPrompt: String, assistantReply: String) {
        chatHistory.add(ChatTurn(isUser = true, text = userPrompt))
        chatHistory.add(ChatTurn(isUser = false, text = assistantReply))
        while (chatHistory.size > 30) {
            chatHistory.removeAt(0)
        }
    }

    private fun executeEmergencyStop() {
        activeAiJob?.cancel()
        activeAiJob = null
        hopJob?.cancel()
        hopJob = null
        hopAnimator?.cancel()
        hopAnimator = null
        projectionJob?.cancel()
        projectionJob = null
        clearScreenHighlight()
        clearScreenProjection()
        pendingSensitiveAction = null
        confirmContainer?.visibility = View.GONE
        stopInlineMic()
        runCatching { textToSpeech?.stop() }
        AccessibilityBridge.emergencyStopAllActions()
        WakeWordForegroundService.stop(this)
        ScreenCaptureService.stop(this)
        OverlayStateBridge.updateStatus("Gestoppt")
        OverlayStateBridge.emitEvent(OverlayCommandEvent.EmergencyStopAll)
        showResponseText("Alle laufenden Aktionen wurden gestoppt.")
    }

    private fun handleVisualEffect(effect: OverlayVisualEffect) {
        if (!::windowManager.isInitialized || rootContainer == null) return
        when (effect) {
            is OverlayVisualEffect.HopAround -> startHopSequence(effect.hops)
            is OverlayVisualEffect.MoveToPoint -> {
                hopJob?.cancel()
                val dotPx = dp(dotSizeDp)
                animateDotTo(
                    rawTargetX = (effect.xPx - dotPx / 2f).toInt(),
                    rawTargetY = (effect.yPx - dotPx / 2f).toInt(),
                    arcHeightDp = 0
                )
                effect.statusHint?.let { hint ->
                    OverlayStateBridge.updateStatus(hint)
                }
            }
            is OverlayVisualEffect.MoveToRatio -> {
                hopJob?.cancel()
                val (screenW, screenH) = screenDimensions()
                val dotPx = dp(dotSizeDp)
                val targetX = (screenW * effect.xRatio.coerceIn(0.04f, 0.96f) - dotPx / 2f).toInt()
                val targetY = (screenH * effect.yRatio.coerceIn(0.06f, 0.94f) - dotPx / 2f).toInt()
                animateDotTo(targetX, targetY, arcHeightDp = 0)
                effect.statusHint?.let { hint ->
                    OverlayStateBridge.updateStatus(hint)
                }
            }
            is OverlayVisualEffect.HighlightRect -> showScreenHighlight(effect)
            OverlayVisualEffect.ClearHighlight -> clearScreenHighlight()
            is OverlayVisualEffect.ProjectOnScreen -> showScreenProjection(effect)
            OverlayVisualEffect.ClearProjection -> clearScreenProjection()
        }
    }

    private fun startHopSequence(hops: Int) {
        hopJob?.cancel()
        collapseMenu()
        OverlayStateBridge.updateStatus("Springt…")
        val (screenW, screenH) = screenDimensions()
        val dotPx = dp(dotSizeDp)
        val minX = dp(16)
        val maxX = (screenW - dotPx - dp(16)).coerceAtLeast(minX + 1)
        val minY = dp(80)
        val maxY = (screenH - dotPx - dp(90)).coerceAtLeast(minY + 1)

        hopJob = serviceScope.launch {
            try {
                val safeHops = hops.coerceIn(2, 10)
                repeat(safeHops) { index ->
                    val targetX = Random.nextInt(minX, maxX)
                    val targetY = Random.nextInt(minY, maxY)
                    animateDotTo(targetX, targetY, arcHeightDp = 56)
                    delay(if (index == safeHops - 1) 400L else 430L)
                }
                OverlayStateBridge.updateStatus("Bereit")
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    private fun animateDotTo(rawTargetX: Int, rawTargetY: Int, arcHeightDp: Int) {
        val params = layoutParams ?: return
        val container = rootContainer ?: return
        val (screenW, screenH) = screenDimensions()
        val dotPx = dp(dotSizeDp)
        val targetX = rawTargetX.coerceIn(dp(8), (screenW - dotPx - dp(8)).coerceAtLeast(dp(8)))
        val targetY = rawTargetY.coerceIn(dp(48), (screenH - dotPx - dp(48)).coerceAtLeast(dp(48)))
        val startX = params.x
        val startY = params.y
        val arcPx = dp(arcHeightDp)

        hopAnimator?.cancel()
        hopAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 360L
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                val bounceOffset = (sin(t * Math.PI) * arcPx).toInt()
                params.x = (startX + ((targetX - startX) * t)).toInt()
                params.y = ((startY + ((targetY - startY) * t)).toInt() - bounceOffset)
                    .coerceIn(dp(24), (screenH - dotPx - dp(24)).coerceAtLeast(dp(24)))
                runCatching { windowManager.updateViewLayout(container, params) }
            }
            start()
        }
    }

    private fun showScreenHighlight(effect: OverlayVisualEffect.HighlightRect) {
        clearScreenHighlight()
        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val pad = dp(6)
        val width = (effect.right - effect.left + pad * 2).coerceAtLeast(dp(64))
        val height = (effect.bottom - effect.top + pad * 2).coerceAtLeast(dp(38))
        val x = (effect.left - pad).coerceAtLeast(0)
        val y = (effect.top - pad).coerceAtLeast(0)

        val overlayBox = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#3322D3EE"))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(3), Color.parseColor("#FF22D3EE"))
            }
        }

        val tagView = TextView(this).apply {
            text = "aaZar: ${effect.label.take(28)}"
            setTextColor(Color.parseColor("#FF06080D"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(Typeface.DEFAULT_BOLD)
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF22D3EE"))
                cornerRadius = dp(8).toFloat()
            }
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            )
        }
        overlayBox.addView(tagView)

        val params = WindowManager.LayoutParams(
            width,
            height,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
        }

        runCatching {
            windowManager.addView(overlayBox, params)
            highlightOverlayView = overlayBox
            val runnable = Runnable { clearScreenHighlight() }
            highlightClearRunnable = runnable
            mainHandler.postDelayed(runnable, 6500L)
        }
    }

    private fun clearScreenHighlight() {
        highlightClearRunnable?.let { mainHandler.removeCallbacks(it) }
        highlightClearRunnable = null
        highlightOverlayView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        highlightOverlayView = null
    }

    private fun showScreenProjection(effect: OverlayVisualEffect.ProjectOnScreen) {
        clearScreenProjection()
        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val (screenW, screenH) = screenDimensions()
        val cardWidthPx = dp(280).coerceAtMost((screenW * 0.86f).toInt())

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F50B1018"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(2), Color.parseColor("#FF38BDF8"))
            }
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val titleView = TextView(this).apply {
            val cleanTitle = effect.title ?: WebImageProjector.cleanSearchPhrase(effect.queryOrUrl)
            text = "aaZar Projektion • ${cleanTitle.take(22)}"
            setTextColor(Color.parseColor("#FF38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(Typeface.DEFAULT_BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        var isLarge = false
        val imageView = ImageView(this).apply {
            visibility = View.GONE
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(210)
            ).apply {
                topMargin = dp(8)
            }
        }

        val resizeBtn = TextView(this).apply {
            text = "⤢"
            setTextColor(Color.parseColor("#FFE2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(8), dp(2), dp(8), dp(2))
            contentDescription = "Projektion vergrößern oder verkleinern"
            setOnClickListener {
                isLarge = !isLarge
                val lp = imageView.layoutParams
                lp.height = dp(if (isLarge) 320 else 210)
                imageView.layoutParams = lp
                projectionParams?.let { p ->
                    p.width = dp(if (isLarge) 336 else 280).coerceAtMost((screenW * 0.92f).toInt())
                    runCatching { windowManager.updateViewLayout(card, p) }
                }
            }
        }

        val closeBtn = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#FF94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(dp(8), dp(2), dp(4), dp(2))
            contentDescription = "Projektion schließen"
            setOnClickListener {
                OverlayStateBridge.emitVisualEffect(OverlayVisualEffect.ClearProjection)
            }
        }

        headerRow.addView(titleView)
        if (!effect.isTextOnly) {
            headerRow.addView(resizeBtn)
        }
        headerRow.addView(closeBtn)
        card.addView(headerRow)

        val messageView = TextView(this).apply {
            text = if (effect.isTextOnly) effect.queryOrUrl else "Lade Bild aus dem Netz…"
            setTextColor(Color.parseColor("#FFF1F5F9"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (effect.isTextOnly) 15f else 12.5f)
            setPadding(dp(4), dp(8), dp(4), dp(4))
        }
        card.addView(messageView)
        card.addView(imageView)

        val params = WindowManager.LayoutParams(
            cardWidthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = ((screenW - cardWidthPx) / 2).coerceAtLeast(dp(12))
            y = dp(90).coerceAtMost((screenH * 0.4f).toInt())
        }
        projectionParams = params

        // Draggable projection card
        var startX = 0
        var startY = 0
        var touchStartX = 0f
        var touchStartY = 0f
        card.setOnTouchListener { _, ev ->
            val p = projectionParams ?: return@setOnTouchListener false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = p.x
                    startY = p.y
                    touchStartX = ev.rawX
                    touchStartY = ev.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    p.x = (startX + (ev.rawX - touchStartX).toInt()).coerceIn(0, (screenW - dp(80)).coerceAtLeast(0))
                    p.y = (startY + (ev.rawY - touchStartY).toInt()).coerceIn(dp(24), (screenH - dp(80)).coerceAtLeast(dp(24)))
                    runCatching { windowManager.updateViewLayout(card, p) }
                    true
                }
                else -> false
            }
        }

        runCatching {
            windowManager.addView(card, params)
            projectionOverlayView = card
        }

        if (!effect.isTextOnly) {
            projectionJob?.cancel()
            projectionJob = serviceScope.launch {
                val result = WebImageProjector.fetchImageForProjection(effect.queryOrUrl)
                if (projectionOverlayView !== card) return@launch
                if (result.bitmap != null) {
                    imageView.setImageBitmap(result.bitmap)
                    imageView.visibility = View.VISIBLE
                    messageView.visibility = View.GONE
                    titleView.text = "aaZar • ${result.resolvedTitle.take(24)}"
                } else {
                    messageView.text = result.errorMessage ?: "Bild konnte nicht geladen werden."
                }
            }
        }
    }

    private fun clearScreenProjection() {
        projectionJob?.cancel()
        projectionJob = null
        projectionOverlayView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        projectionOverlayView = null
        projectionParams = null
    }

    private fun showResponseText(text: String) {
        responseScrollView?.visibility = View.VISIBLE
        responseView?.text = text
        responseScrollView?.let { sv ->
            val maxHeight = dp(120)
            sv.post {
                if (sv.height > maxHeight) {
                    val lp = sv.layoutParams
                    lp.height = maxHeight
                    sv.layoutParams = lp
                }
                sv.fullScroll(View.FOCUS_DOWN)
            }
        }
    }

    private fun updateVisibleStatusUi(status: String) {
        mainHandler.post {
            statusBadgeView?.text = "aaZar • $status"
            val indicatorColor = when {
                status.contains("Mikrofon", ignoreCase = true) || status.contains("denkt", ignoreCase = true) -> "#FF22D3EE"
                status.contains("Gestoppt", ignoreCase = true) || status.contains("Fehler", ignoreCase = true) -> "#FFEF4444"
                else -> "#FF10B981"
            }
            (statusDotView?.background as? GradientDrawable)?.setColor(Color.parseColor(indicatorColor))
            val ringColor = when {
                status.contains("Mikrofon", ignoreCase = true) -> "#FF22D3EE"
                status.contains("Gestoppt", ignoreCase = true) -> "#FFEF4444"
                else -> "#FF38BDF8"
            }
            (dotStatusRing?.background as? GradientDrawable)?.setStroke(dp(2), Color.parseColor(ringColor))
        }
    }

    private fun createMenuButton(
        label: String,
        bgHex: String,
        textHex: String,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(Color.parseColor(textHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(Typeface.DEFAULT_BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(9), dp(10), dp(9))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
            }
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = dp(12).toFloat()
            }
            setOnClickListener { onClick() }
        }
    }

    private fun createCompactButton(
        label: String,
        bgHex: String,
        textHex: String,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(Color.parseColor(textHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(Typeface.DEFAULT_BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(9), dp(8), dp(9))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.parseColor("#FF334155"))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun toggleMenu() {
        if (isMenuExpanded) {
            collapseMenu()
        } else {
            expandMenu()
        }
    }

    private fun expandMenu() {
        isMenuExpanded = true
        menuPanel?.visibility = View.VISIBLE
        updateVisibleStatusUi(OverlayStateBridge.statusLabel.value)
        // Allow focus so the user can type into the inline Chatfeld over other apps
        updateWindowFocusable(focusable = true)
    }

    private fun collapseMenu() {
        isMenuExpanded = false
        chatInputField?.let { hideSoftKeyboard(it) }
        menuPanel?.visibility = View.GONE
        updateWindowFocusable(focusable = false)
    }

    private fun updateWindowFocusable(focusable: Boolean) {
        val params = layoutParams ?: return
        val container = rootContainer ?: return
        params.flags = if (focusable) {
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        }
        runCatching { windowManager.updateViewLayout(container, params) }
    }

    private fun hideSoftKeyboard(view: View) {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    private fun openMainScreen(destination: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_DESTINATION, destination)
        }
        startActivity(intent)
    }

    private fun screenDimensions(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = windowManager.currentWindowMetrics.bounds
            b.width() to b.height()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels to dm.heightPixels
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "aaZar Schwebender Assistent",
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openPending = PendingIntent.getActivity(
            this,
            20,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopPending = PendingIntent.getService(
            this,
            21,
            Intent(this, FloatingAssistantService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.overlay_notification_title))
            .setContentText(getString(R.string.overlay_notification_text))
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Deaktivieren", stopPending)
            .build()
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    companion object {
        const val CHANNEL_ID = "aazar_floating_dot_channel"
        const val NOTIFICATION_ID = 4101
        const val ACTION_STOP = "com.example.overlay.ACTION_STOP_OVERLAY"
        const val EXTRA_DOT_SIZE_DP = "extra_dot_size_dp"

        fun start(context: Context, dotSizeDp: Int = 54) {
            val intent = Intent(context, FloatingAssistantService::class.java).apply {
                putExtra(EXTRA_DOT_SIZE_DP, dotSizeDp)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingAssistantService::class.java))
        }
    }
}
