package com.example.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.accessibility.AccessibilityBridge
import com.example.accessibility.LiveScreenSnapshot
import com.example.data.ai.AiConnectionStatus
import com.example.data.ai.AiInterpretationResult
import com.example.data.ai.AiRepository
import com.example.data.ai.AssistantAction
import com.example.data.ai.ChatTurn
import com.example.data.ai.FirebaseAiRepository
import com.example.data.ai.ScreenAnalysisResult
import com.example.data.local.AaZarDatabase
import com.example.data.local.AaZarSettings
import com.example.data.local.CommandHistoryEntity
import com.example.data.local.CommandHistoryRepository
import com.example.data.local.PrivacyPreferencesRepository
import com.example.notifications.DeviceNotificationItem
import com.example.notifications.NotificationBridge
import com.example.overlay.FloatingAssistantService
import com.example.overlay.OverlayCommandEvent
import com.example.overlay.OverlayStateBridge
import com.example.overlay.OverlayVisualEffect
import com.example.screencapture.ScreenCaptureBridge
import com.example.screencapture.ScreenCaptureService
import com.example.system.AppUsageStatsProvider
import com.example.system.DeviceStatsSummary
import com.example.system.PermissionChecker
import com.example.system.PermissionStatusSnapshot
import com.example.system.SupportedAppInfo
import com.example.voice.VoiceController
import com.example.voice.VoiceUiState
import com.example.voice.WakeWordBridge
import com.example.voice.WakeWordForegroundService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

sealed interface ChatUiState {
    data object Idle : ChatUiState
    data object Loading : ChatUiState
    data class Streaming(val partialText: String) : ChatUiState
    data class Error(val message: String, val retryPrompt: String? = null) : ChatUiState
}

sealed interface ScreenAnalysisUiState {
    data object Idle : ScreenAnalysisUiState
    data object Analyzing : ScreenAnalysisUiState
    data class Success(val result: ScreenAnalysisResult) : ScreenAnalysisUiState
    data class Error(val message: String) : ScreenAnalysisUiState
}

data class AaZarDashboardState(
    val settings: AaZarSettings = AaZarSettings(),
    val permissions: PermissionStatusSnapshot = PermissionChecker.snapshotPlaceholder(),
    val aiStatus: AiConnectionStatus = AiConnectionStatus(),
    val voiceState: VoiceUiState = VoiceUiState.Idle,
    val isAccessibilityConnected: Boolean = false,
    val isOverlayActive: Boolean = false,
    val isWakeWordActive: Boolean = false,
    val lastWakeWordSnippet: String? = null,
    val currentForegroundApp: String? = null,
    val accessibilityFeedback: String? = null,
    val isProcessingCommand: Boolean = false,
    val latestInterpretation: AiInterpretationResult? = null,
    val commandErrorMessage: String? = null,
    val executionMessage: String? = null,
    val pendingSensitiveConfirmation: AiInterpretationResult? = null,
    val chatMessages: List<ChatMessage> = emptyList(),
    val chatState: ChatUiState = ChatUiState.Idle,
    val capturedBitmap: Bitmap? = null,
    val captureStatusMessage: String? = null,
    val voluntaryUiTreeSummary: String? = null,
    val screenAnalysisState: ScreenAnalysisUiState = ScreenAnalysisUiState.Idle,
    val supportedApps: List<SupportedAppInfo> = emptyList(),
    val history: List<CommandHistoryEntity> = emptyList(),
    val emergencyBannerMessage: String? = null,
    val isNotificationListenerConnected: Boolean = false,
    val deviceNotifications: List<DeviceNotificationItem> = emptyList(),
    val deviceStats: DeviceStatsSummary = DeviceStatsSummary(),
    val highlightedScreenText: String? = null,
    val liveScreenSnapshot: LiveScreenSnapshot? = null
)

private fun PermissionChecker.snapshotPlaceholder() = PermissionStatusSnapshot()

class AaZarViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val aiRepository: AiRepository = FirebaseAiRepository()
    private val database = AaZarDatabase.getInstance(appContext)
    private val historyRepository = CommandHistoryRepository(database.commandHistoryDao())
    private val preferencesRepository = PrivacyPreferencesRepository(appContext)

    private var voiceTargetIsChat = false

    private val voiceController = VoiceController(appContext) { spokenText ->
        if (voiceTargetIsChat) {
            voiceTargetIsChat = false
            sendChatMessage(spokenText)
        } else {
            submitCommand(spokenText)
        }
    }

    private val _permissions = MutableStateFlow(PermissionChecker.snapshot(appContext))
    private val _supportedApps = MutableStateFlow(PermissionChecker.queryLaunchableApps(appContext))
    private val _isProcessingCommand = MutableStateFlow(false)
    private val _latestInterpretation = MutableStateFlow<AiInterpretationResult?>(null)
    private val _commandErrorMessage = MutableStateFlow<String?>(null)
    private val _executionMessage = MutableStateFlow<String?>(null)
    private val _pendingSensitive = MutableStateFlow<AiInterpretationResult?>(null)
    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    private val _chatState = MutableStateFlow<ChatUiState>(ChatUiState.Idle)
    private val _voluntaryUiTreeSummary = MutableStateFlow<String?>(null)
    private val _screenAnalysisState = MutableStateFlow<ScreenAnalysisUiState>(ScreenAnalysisUiState.Idle)
    private val _emergencyBanner = MutableStateFlow<String?>(null)
    private val _deviceStats = MutableStateFlow(DeviceStatsSummary())

    private var activeCommandJob: Job? = null
    private var activeChatJob: Job? = null
    private var activeScreenJob: Job? = null

    private val coreFlows = combine(
        preferencesRepository.settings,
        _permissions,
        aiRepository.connectionStatus,
        voiceController.voiceState,
        AccessibilityBridge.isConnected
    ) { settings, perms, aiStatus, voiceState, accConnected ->
        CoreSlice(settings, perms, aiStatus, voiceState, accConnected)
    }

    private val liveServiceFlows = combine(
        OverlayStateBridge.isOverlayActive,
        WakeWordBridge.isRunning,
        WakeWordBridge.lastHeardSnippet,
        AccessibilityBridge.currentPackage,
        AccessibilityBridge.lastActionFeedback
    ) { overlayActive, wakeRunning, wakeSnippet, pkg, accFeedback ->
        ServiceSlice(overlayActive, wakeRunning, wakeSnippet, pkg, accFeedback)
    }

    private val commandFlows = combine(
        _isProcessingCommand,
        _latestInterpretation,
        _commandErrorMessage,
        _executionMessage,
        _pendingSensitive
    ) { processing, interp, cmdErr, execMsg, sensitive ->
        CommandSlice(processing, interp, cmdErr, execMsg, sensitive)
    }

    private val chatAndBannerFlows = combine(
        _chatMessages,
        _chatState,
        _emergencyBanner,
        historyRepository.history
    ) { messages, chatState, banner, history ->
        ChatAndHistorySlice(messages, chatState, banner, history)
    }

    private val screenFlows = combine(
        ScreenCaptureBridge.capturedBitmap,
        ScreenCaptureBridge.captureStatus,
        _voluntaryUiTreeSummary,
        _screenAnalysisState,
        _supportedApps
    ) { bitmap, captureMsg, uiTree, analysisState, apps ->
        ScreenSlice(bitmap, captureMsg, uiTree, analysisState, apps)
    }

    private val insightsFlows = combine(
        NotificationBridge.isConnected,
        NotificationBridge.activeNotifications,
        _deviceStats,
        OverlayStateBridge.lastHighlightedLabel,
        AccessibilityBridge.liveScreenSnapshot
    ) { notifConnected, notifications, stats, highlighted, liveSnapshot ->
        InsightsSlice(notifConnected, notifications, stats, highlighted, liveSnapshot)
    }

    private val baseStateFlow = combine(
        coreFlows,
        liveServiceFlows,
        commandFlows,
        chatAndBannerFlows,
        screenFlows
    ) { core, svc, cmd, chatHist, scr ->
        AaZarDashboardState(
            settings = core.settings,
            permissions = core.perms,
            aiStatus = core.aiStatus,
            voiceState = core.voiceState,
            isAccessibilityConnected = core.accConnected,
            isOverlayActive = svc.overlayActive,
            isWakeWordActive = svc.wakeRunning,
            lastWakeWordSnippet = svc.wakeSnippet,
            currentForegroundApp = svc.pkg,
            accessibilityFeedback = svc.accFeedback,
            isProcessingCommand = cmd.processing,
            latestInterpretation = cmd.interp,
            commandErrorMessage = cmd.cmdError,
            executionMessage = cmd.execMsg,
            pendingSensitiveConfirmation = cmd.sensitive,
            chatMessages = chatHist.messages,
            chatState = chatHist.chatState,
            capturedBitmap = scr.bitmap,
            captureStatusMessage = scr.captureMsg,
            voluntaryUiTreeSummary = scr.uiTree,
            screenAnalysisState = scr.analysisState,
            supportedApps = scr.apps,
            history = chatHist.history,
            emergencyBannerMessage = chatHist.banner
        )
    }

    val uiState = combine(
        baseStateFlow,
        insightsFlows
    ) { base, insights ->
        base.copy(
            isNotificationListenerConnected = insights.notifConnected,
            deviceNotifications = insights.notifications,
            deviceStats = insights.stats,
            highlightedScreenText = insights.highlighted,
            liveScreenSnapshot = insights.liveSnapshot
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AaZarDashboardState(
            permissions = PermissionChecker.snapshot(appContext),
            supportedApps = PermissionChecker.queryLaunchableApps(appContext)
        )
    )

    init {
        observePreferredModel()
        observeOverlayEvents()
        observeWakeWordCommands()
        refreshSystemStatus()
    }

    private fun observePreferredModel() {
        viewModelScope.launch {
            preferencesRepository.settings
                .map { it.preferredGeminiModel }
                .distinctUntilChanged()
                .collectLatest { modelName ->
                    aiRepository.setPreferredModel(modelName)
                }
        }
    }

    fun setPreferredGeminiModel(modelName: String) {
        aiRepository.setPreferredModel(modelName)
        viewModelScope.launch {
            preferencesRepository.setPreferredGeminiModel(modelName)
        }
    }

    fun setAppCheckActive(active: Boolean) {
        aiRepository.setAppCheckActive(active)
    }

    private fun observeOverlayEvents() {
        viewModelScope.launch {
            OverlayStateBridge.events.collectLatest { event ->
                when (event) {
                    OverlayCommandEvent.EmergencyStopAll -> emergencyStopAll()
                    OverlayCommandEvent.OverlayDisabledByUser -> {
                        preferencesRepository.setFloatingDotEnabled(false)
                    }
                    OverlayCommandEvent.OpenVoiceAssistant -> {
                        if (PermissionChecker.snapshot(appContext).microphoneGranted) {
                            startVoiceListening(forChat = false)
                        }
                    }
                    OverlayCommandEvent.OpenChatAssistant -> Unit
                    OverlayCommandEvent.OpenScreenContext -> Unit
                }
            }
        }
    }

    private fun observeWakeWordCommands() {
        viewModelScope.launch {
            WakeWordBridge.detectedCommand.collectLatest { phrase ->
                if (!phrase.isNullOrBlank()) {
                    WakeWordBridge.consumeDetectedCommand()
                    submitCommand(phrase)
                }
            }
        }
        viewModelScope.launch {
            WakeWordBridge.wakeOnlyTriggered.collectLatest { triggered ->
                if (triggered) {
                    WakeWordBridge.consumeWakeOnly()
                    refreshSystemStatus()
                    if (_permissions.value.microphoneGranted) {
                        startVoiceListening(forChat = false)
                    }
                }
            }
        }
    }

    fun refreshSystemStatus() {
        _permissions.value = PermissionChecker.snapshot(appContext)
        val apps = PermissionChecker.queryLaunchableApps(appContext)
        _supportedApps.value = apps
        NotificationBridge.refreshNow()
        _deviceStats.value = AppUsageStatsProvider.collectSummary(
            context = appContext,
            totalAaZarCommandsCount = uiState.value.history.size,
            installedAppsCount = apps.size,
            activeNotificationsCount = NotificationBridge.activeNotifications.value.size
        )
    }

    fun checkNotificationsNow() {
        NotificationBridge.refreshNow()
        val summary = NotificationBridge.summarizeNotifications()
        _executionMessage.value = summary
        if (uiState.value.settings.ttsResponsesEnabled) {
            voiceController.speak(summary)
        }
    }

    fun triggerHopAround(hops: Int = 6) {
        viewModelScope.launch {
            if (!PermissionChecker.snapshot(appContext).overlayGranted) {
                _executionMessage.value = "Bitte erlaube zuerst „Über anderen Apps einblenden“, damit aaZar herumspringen kann."
                return@launch
            }
            if (!OverlayStateBridge.isOverlayActive.value) {
                FloatingAssistantService.start(appContext, uiState.value.settings.floatingDotSizeDp)
                preferencesRepository.setFloatingDotEnabled(true)
                delay(320)
            }
            OverlayStateBridge.emitVisualEffect(OverlayVisualEffect.HopAround(hops))
            _executionMessage.value = "aaZar springt über deinen Bildschirm."
        }
    }

    fun startVoiceListening(forChat: Boolean = false) {
        refreshSystemStatus()
        if (!_permissions.value.microphoneGranted) {
            _executionMessage.value = "Bitte erlaube zuerst den Mikrofon-Zugriff."
            return
        }
        voiceTargetIsChat = forChat
        _emergencyBanner.value = null
        OverlayStateBridge.updateStatus("Mikrofon aktiv")
        voiceController.startListening()
    }

    fun cancelVoiceOrCommand() {
        activeCommandJob?.cancel()
        activeChatJob?.cancel()
        activeCommandJob = null
        activeChatJob = null
        _isProcessingCommand.value = false
        _chatState.value = ChatUiState.Idle
        voiceController.cancelListeningAndSpeech()
        OverlayStateBridge.updateStatus("Bereit")
        _executionMessage.value = "Vorgang abgebrochen."
    }

    fun sendChatMessage(rawPrompt: String) {
        val trimmed = rawPrompt.trim()
        if (trimmed.isBlank()) return

        activeChatJob?.cancel()
        val priorHistory = _chatMessages.value.map { ChatTurn(isUser = it.isUser, text = it.text) }
        _chatMessages.value = _chatMessages.value + ChatMessage(isUser = true, text = trimmed)
        _chatState.value = ChatUiState.Loading
        OverlayStateBridge.updateStatus("Gemini antwortet…")

        activeChatJob = viewModelScope.launch {
            var latestReply = ""
            try {
                val liveSummary = if (uiState.value.settings.allowScreenContextAnalysis) {
                    AccessibilityBridge.captureVisibleUiSummaryOnRequest()
                } else null
                val promptForGemini = if (!liveSummary.isNullOrBlank()) {
                    "[Live-Bildschirmkontext:\n$liveSummary]\n\nNutzer: $trimmed"
                } else {
                    trimmed
                }
                aiRepository.streamChat(priorHistory, promptForGemini).collect { accumulated ->
                    latestReply = accumulated
                    _chatState.value = ChatUiState.Streaming(accumulated)
                }
                if (latestReply.isNotBlank()) {
                    _chatMessages.value = _chatMessages.value + ChatMessage(isUser = false, text = latestReply)
                    _chatState.value = ChatUiState.Idle
                    if (uiState.value.settings.ttsResponsesEnabled) {
                        voiceController.speak(latestReply)
                    }
                    recordHistoryIfAllowed(
                        command = trimmed,
                        intent = "Gemini Chat",
                        response = latestReply,
                        status = "Antwort erhalten",
                        sensitive = false,
                        placeholder = false
                    )
                } else {
                    _chatState.value = ChatUiState.Error("Leere Antwort von Gemini erhalten.", trimmed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _chatState.value = ChatUiState.Error(
                    message = e.localizedMessage ?: "Gemini-Chat fehlgeschlagen.",
                    retryPrompt = trimmed
                )
            } finally {
                OverlayStateBridge.updateStatus("Bereit")
            }
        }
    }

    fun clearChat() {
        activeChatJob?.cancel()
        _chatMessages.value = emptyList()
        _chatState.value = ChatUiState.Idle
    }

    fun submitCommand(rawCommand: String) {
        val trimmed = rawCommand.trim()
        if (trimmed.isBlank()) return

        activeCommandJob?.cancel()
        activeCommandJob = viewModelScope.launch {
            _isProcessingCommand.value = true
            _commandErrorMessage.value = null
            _emergencyBanner.value = null
            OverlayStateBridge.updateStatus("Analysiert…")

            try {
                val liveScreenContext = if (uiState.value.settings.allowScreenContextAnalysis) {
                    AccessibilityBridge.captureVisibleUiSummaryOnRequest() ?: _voluntaryUiTreeSummary.value
                } else {
                    null
                }
                val interpretation = aiRepository.interpretCommand(
                    commandText = trimmed,
                    activeScreenSummary = liveScreenContext
                )
                _latestInterpretation.value = interpretation

                if (uiState.value.settings.ttsResponsesEnabled) {
                    voiceController.speak(interpretation.assistantReply)
                }

                if (interpretation.isSensitive) {
                    _pendingSensitive.value = interpretation
                    _executionMessage.value = "Bestätigung erforderlich: ${interpretation.proposedAction.label}"
                    recordHistoryIfAllowed(
                        command = trimmed,
                        intent = interpretation.proposedAction.label,
                        response = interpretation.assistantReply,
                        status = "Wartet auf Bestätigung",
                        sensitive = true,
                        placeholder = interpretation.isPlaceholder
                    )
                } else {
                    val outcome = executeAction(interpretation.proposedAction)
                    _executionMessage.value = outcome
                    recordHistoryIfAllowed(
                        command = trimmed,
                        intent = interpretation.proposedAction.label,
                        response = interpretation.assistantReply,
                        status = outcome,
                        sensitive = false,
                        placeholder = interpretation.isPlaceholder
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val errMsg = e.localizedMessage ?: "Gemini-Anfrage fehlgeschlagen."
                _commandErrorMessage.value = errMsg
                _executionMessage.value = "Fehler: $errMsg"
            } finally {
                _isProcessingCommand.value = false
                OverlayStateBridge.updateStatus("Bereit")
            }
        }
    }

    fun executeActionDirectly(action: AssistantAction, requireConfirmation: Boolean = false) {
        if (requireConfirmation || action is AssistantAction.SensitiveActionDraft) {
            _pendingSensitive.value = AiInterpretationResult(
                recognizedCommand = action.label,
                assistantReply = "Diese Aktion wird vor der Ausführung angezeigt und benötigt deine Bestätigung.",
                proposedAction = action,
                isSensitive = true,
                sensitivityReason = "Wichtige oder bildschirmbezogene Bedienaktion – bitte prüfe das Ziel und bestätige ausdrücklich."
            )
            return
        }
        viewModelScope.launch {
            val outcome = executeAction(action)
            _executionMessage.value = outcome
            recordHistoryIfAllowed(
                command = action.label,
                intent = action.label,
                response = outcome,
                status = outcome,
                sensitive = false,
                placeholder = false
            )
        }
    }

    fun confirmSensitiveAction() {
        val pending = _pendingSensitive.value ?: return
        _pendingSensitive.value = null
        viewModelScope.launch {
            val status = when (val action = pending.proposedAction) {
                is AssistantAction.SensitiveActionDraft -> {
                    "Freigegeben durch Nutzer (${action.category.germanTitle}). Aus Sicherheitsgründen führt aaZar keine automatischen Zahlungen, Löschungen oder Nachrichtenversand ohne manuelle App-Interaktion aus."
                }
                else -> executeAction(action)
            }
            _executionMessage.value = status
            recordHistoryIfAllowed(
                command = pending.recognizedCommand,
                intent = pending.proposedAction.label,
                response = pending.assistantReply,
                status = status,
                sensitive = true,
                placeholder = pending.isPlaceholder
            )
        }
    }

    fun dismissSensitiveAction() {
        val pending = _pendingSensitive.value ?: return
        _pendingSensitive.value = null
        _executionMessage.value = "Aktion abgebrochen und nicht ausgeführt."
        viewModelScope.launch {
            recordHistoryIfAllowed(
                command = pending.recognizedCommand,
                intent = pending.proposedAction.label,
                response = "Vom Nutzer abgelehnt",
                status = "Abgelehnt",
                sensitive = true,
                placeholder = pending.isPlaceholder
            )
        }
    }

    private suspend fun executeAction(action: AssistantAction): String {
        return when (action) {
            is AssistantAction.AnswerOnly -> "Antwort von Gemini angezeigt."
            is AssistantAction.OpenApp -> {
                PermissionChecker.launchAppByName(appContext, action.appQuery).fold(
                    onSuccess = { appName -> "App „$appName“ geöffnet." },
                    onFailure = { err -> err.message ?: "App konnte nicht geöffnet werden." }
                )
            }
            is AssistantAction.NavigateBack -> {
                if (!AccessibilityBridge.isConnected.value) {
                    "Bedienungshilfe ist nicht aktiviert. Bitte in den Einstellungen einschalten."
                } else if (AccessibilityBridge.performBack()) {
                    "Zurück über Bedienungshilfe ausgeführt."
                } else {
                    "Zurück konnte nicht ausgeführt werden."
                }
            }
            is AssistantAction.NavigateHome -> {
                if (!AccessibilityBridge.isConnected.value) {
                    "Bedienungshilfe ist nicht aktiviert."
                } else if (AccessibilityBridge.performHome()) {
                    "Startbildschirm geöffnet."
                } else {
                    "Startbildschirm-Aktion fehlgeschlagen."
                }
            }
            is AssistantAction.NavigateRecents -> {
                if (!AccessibilityBridge.isConnected.value) {
                    "Bedienungshilfe ist nicht aktiviert."
                } else if (AccessibilityBridge.performRecents()) {
                    "Letzte Apps geöffnet."
                } else {
                    "Aktion fehlgeschlagen."
                }
            }
            is AssistantAction.Scroll -> {
                if (!AccessibilityBridge.isConnected.value) {
                    "Bedienungshilfe ist nicht aktiviert."
                } else if (AccessibilityBridge.performScroll(action.forward, action.steps)) {
                    if (action.forward) "Nach unten gescrollt." else "Nach oben gescrollt."
                } else {
                    "Kein scrollbarer Bereich gefunden."
                }
            }
            is AssistantAction.Swipe -> {
                if (!AccessibilityBridge.isConnected.value) {
                    "Bedienungshilfe ist nicht aktiviert."
                } else if (AccessibilityBridge.performSwipe(action.direction.name)) {
                    "Wischgeste (${action.direction.germanLabel}) ausgeführt."
                } else {
                    "Wischgeste fehlgeschlagen."
                }
            }
            is AssistantAction.TapCoordinates -> {
                if (!AccessibilityBridge.isConnected.value) {
                    "Bedienungshilfe ist nicht aktiviert."
                } else if (AccessibilityBridge.performTapRatio(action.xRatio, action.yRatio)) {
                    "Tipp-Geste ausgeführt."
                } else {
                    "Tipp-Geste fehlgeschlagen."
                }
            }
            is AssistantAction.ClickNodeByText -> {
                if (!AccessibilityBridge.isConnected.value) {
                    "Bedienungshilfe ist nicht aktiviert."
                } else if (AccessibilityBridge.clickNodeByText(action.targetText)) {
                    "Element „${action.targetText}“ angetippt."
                } else {
                    "Kein passendes Element „${action.targetText}“ auf dem Bildschirm gefunden."
                }
            }
            is AssistantAction.MoveDotTo -> {
                if (!_permissions.value.overlayGranted) {
                    "Bitte erlaube zuerst „Über anderen Apps einblenden“, damit aaZar sich direkt auf dem Bildschirm bewegen kann."
                } else {
                    if (!OverlayStateBridge.isOverlayActive.value) {
                        FloatingAssistantService.start(appContext, uiState.value.settings.floatingDotSizeDp)
                        preferencesRepository.setFloatingDotEnabled(true)
                        delay(320)
                    }
                    val moved = AccessibilityBridge.moveDotDirectlyTo(action.target, action.xRatio, action.yRatio)
                    if (moved) {
                        "aaZar ist direkt zu „${action.target}“ gegangen."
                    } else {
                        "Ziel „${action.target}“ konnte auf dem Bildschirm nicht gefunden werden."
                    }
                }
            }
            is AssistantAction.HighlightText -> {
                if (!AccessibilityBridge.isConnected.value) {
                    "Bedienungshilfe ist nicht aktiviert. Bitte zuerst einschalten."
                } else {
                    if (!OverlayStateBridge.isOverlayActive.value && _permissions.value.overlayGranted) {
                        FloatingAssistantService.start(appContext, uiState.value.settings.floatingDotSizeDp)
                    }
                    val match = AccessibilityBridge.highlightTextOnScreen(action.targetText)
                    if (match != null) {
                        "„${match.matchedText}“ auf dem Bildschirm markiert."
                    } else {
                        "Kein passender Text „${action.targetText}“ auf dem aktuellen Bildschirm gefunden."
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
                if (!_permissions.value.overlayGranted) {
                    "Bitte erlaube zuerst „Über anderen Apps einblenden“, damit aaZar Dinge auf deinen Bildschirm projizieren kann."
                } else {
                    if (!OverlayStateBridge.isOverlayActive.value) {
                        FloatingAssistantService.start(appContext, uiState.value.settings.floatingDotSizeDp)
                        preferencesRepository.setFloatingDotEnabled(true)
                        delay(320)
                    }
                    OverlayStateBridge.emitVisualEffect(
                        OverlayVisualEffect.ProjectOnScreen(
                            queryOrUrl = action.queryOrUrl,
                            isTextOnly = action.isTextOnly
                        )
                    )
                    "Projiziere „${action.queryOrUrl}“ auf deinen Bildschirm."
                }
            }
            is AssistantAction.ClearProjection -> {
                OverlayStateBridge.emitVisualEffect(OverlayVisualEffect.ClearProjection)
                "Bildschirm-Projektion ausgeblendet."
            }
            is AssistantAction.ReadScreenText -> {
                if (!AccessibilityBridge.isConnected.value) {
                    "Bedienungshilfe ist nicht aktiviert."
                } else {
                    val fullText = AccessibilityBridge.captureFullVisibleText()
                    if (fullText.isNullOrBlank()) {
                        "Kein lesbarer Bildschirmtext erkannt."
                    } else {
                        if (uiState.value.settings.ttsResponsesEnabled) {
                            voiceController.speak(fullText.take(450))
                        }
                        fullText
                    }
                }
            }
            is AssistantAction.HopOnScreen -> {
                triggerHopAround(action.hops)
                "aaZar springt auf dem Bildschirm herum."
            }
            is AssistantAction.ReadNotifications -> {
                NotificationBridge.refreshNow()
                val summary = NotificationBridge.summarizeNotifications()
                if (uiState.value.settings.ttsResponsesEnabled) {
                    voiceController.speak(summary)
                }
                summary
            }
            is AssistantAction.ShowStatistics -> {
                refreshSystemStatus()
                val summary = _deviceStats.value.toGermanSummary()
                if (uiState.value.settings.ttsResponsesEnabled) {
                    voiceController.speak(summary)
                }
                summary
            }
            is AssistantAction.SensitiveActionDraft -> "Wartet auf ausdrückliche Nutzerbestätigung."
        }
    }

    fun handleMediaProjectionResult(resultCode: Int, data: Intent?) {
        if (!uiState.value.settings.allowScreenContextAnalysis) {
            ScreenCaptureBridge.reportError("Bildschirmkontext-Analyse ist im Datenschutzbereich deaktiviert.")
            return
        }
        if (data == null) {
            ScreenCaptureBridge.reportError("Bildschirmfreigabe abgebrochen.")
            return
        }
        ScreenCaptureService.startOneShot(appContext, resultCode, data)
    }

    fun loadPickedScreenshotUri(uri: Uri) {
        if (!uiState.value.settings.allowScreenContextAnalysis) {
            ScreenCaptureBridge.reportError("Bildschirmkontext-Analyse ist im Datenschutzbereich deaktiviert.")
            return
        }
        viewModelScope.launch {
            runCatching {
                val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val source = ImageDecoder.createSource(appContext.contentResolver, uri)
                    ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                        decoder.isMutableRequired = false
                    }
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(appContext.contentResolver, uri)
                }
                ScreenCaptureBridge.deliverBitmap(bitmap)
            }.onFailure { err ->
                ScreenCaptureBridge.reportError("Bild konnte nicht geladen werden: ${err.localizedMessage}")
            }
        }
    }

    fun captureVoluntaryUiTree() {
        if (!uiState.value.settings.allowScreenContextAnalysis) {
            _screenAnalysisState.value = ScreenAnalysisUiState.Error(
                "Bildschirmkontext-Analyse ist im Datenschutzbereich deaktiviert."
            )
            return
        }
        if (!AccessibilityBridge.isConnected.value) {
            _screenAnalysisState.value = ScreenAnalysisUiState.Error(
                "Bedienungshilfe ist nicht aktiviert. Aktiviere sie unter Einstellungen -> Berechtigungen."
            )
            return
        }
        val summary = AccessibilityBridge.captureVisibleUiSummaryOnRequest()
        _voluntaryUiTreeSummary.value = summary ?: "Keine lesbaren Textelemente im aktuellen Fenster."
    }

    fun analyzeScreenContext(userQuestion: String) {
        if (!uiState.value.settings.allowScreenContextAnalysis) {
            _screenAnalysisState.value = ScreenAnalysisUiState.Error(
                "Bildschirmkontext-Analyse ist im Datenschutzbereich deaktiviert."
            )
            return
        }
        activeScreenJob?.cancel()
        activeScreenJob = viewModelScope.launch {
            _screenAnalysisState.value = ScreenAnalysisUiState.Analyzing
            try {
                val liveSummary = _voluntaryUiTreeSummary.value
                    ?: AccessibilityBridge.captureVisibleUiSummaryOnRequest()
                val result = aiRepository.analyzeScreenContext(
                    screenshotBitmap = ScreenCaptureBridge.capturedBitmap.value,
                    uiTreeSummary = liveSummary,
                    userQuestion = userQuestion.takeIf { it.isNotBlank() }
                )
                _screenAnalysisState.value = ScreenAnalysisUiState.Success(result)
                if (uiState.value.settings.ttsResponsesEnabled) {
                    voiceController.speak(result.contextSummary)
                }
                recordHistoryIfAllowed(
                    command = userQuestion.ifBlank { "Bildschirm verstehen" },
                    intent = "Gemini Bildschirmanalyse",
                    response = result.contextSummary,
                    status = "Analyse abgeschlossen",
                    sensitive = false,
                    placeholder = result.isPlaceholder
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _screenAnalysisState.value = ScreenAnalysisUiState.Error(
                    e.localizedMessage ?: "Gemini-Bildschirmanalyse fehlgeschlagen."
                )
            }
        }
    }

    fun clearCapturedScreen() {
        ScreenCaptureBridge.clearBitmap()
        _voluntaryUiTreeSummary.value = null
        _screenAnalysisState.value = ScreenAnalysisUiState.Idle
    }

    fun toggleFloatingDot(enabled: Boolean) {
        refreshSystemStatus()
        viewModelScope.launch {
            if (enabled) {
                if (!_permissions.value.overlayGranted) {
                    _executionMessage.value = "Bitte erlaube zuerst „Über anderen Apps einblenden“."
                    preferencesRepository.setFloatingDotEnabled(false)
                    return@launch
                }
                FloatingAssistantService.start(appContext, uiState.value.settings.floatingDotSizeDp)
                preferencesRepository.setFloatingDotEnabled(true)
            } else {
                FloatingAssistantService.stop(appContext)
                preferencesRepository.setFloatingDotEnabled(false)
            }
        }
    }

    fun setFloatingDotSize(sizeDp: Int) {
        viewModelScope.launch {
            preferencesRepository.setFloatingDotSizeDp(sizeDp)
            if (OverlayStateBridge.isOverlayActive.value) {
                FloatingAssistantService.start(appContext, sizeDp)
            }
        }
    }

    fun toggleWakeWordService(enabled: Boolean) {
        refreshSystemStatus()
        viewModelScope.launch {
            if (enabled) {
                if (!_permissions.value.microphoneGranted) {
                    _executionMessage.value = "Mikrofon-Berechtigung erforderlich für Aktivierungswort-Dienst."
                    preferencesRepository.setWakeWordEnabled(false)
                    return@launch
                }
                WakeWordForegroundService.start(appContext)
                preferencesRepository.setWakeWordEnabled(true)
            } else {
                WakeWordForegroundService.stop(appContext)
                preferencesRepository.setWakeWordEnabled(false)
            }
        }
    }

    fun setSaveCommandHistory(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setSaveCommandHistory(enabled) }
    }

    fun setAllowScreenContextAnalysis(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setAllowScreenContextAnalysis(enabled)
            if (!enabled) {
                clearCapturedScreen()
            }
        }
    }

    fun setTtsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setTtsEnabled(enabled)
            if (!enabled) {
                voiceController.cancelListeningAndSpeech()
            }
        }
    }

    fun deleteHistoryEntry(id: Long) {
        viewModelScope.launch { historyRepository.deleteEntry(id) }
    }

    fun clearAllHistory() {
        viewModelScope.launch { historyRepository.clearAll() }
    }

    fun clearAllLocalData() {
        viewModelScope.launch {
            clearCapturedScreen()
            clearChat()
            historyRepository.clearAll()
            _latestInterpretation.value = null
            _commandErrorMessage.value = null
            _executionMessage.value = "Alle lokalen Daten und Bildschirmpuffer wurden gelöscht."
        }
    }

    fun emergencyStopAll() {
        activeCommandJob?.cancel()
        activeChatJob?.cancel()
        activeScreenJob?.cancel()
        _isProcessingCommand.value = false
        _chatState.value = ChatUiState.Idle
        _pendingSensitive.value = null
        voiceController.cancelListeningAndSpeech()
        AccessibilityBridge.emergencyStopAllActions()
        WakeWordForegroundService.stop(appContext)
        ScreenCaptureService.stop(appContext)
        OverlayStateBridge.updateStatus("Gestoppt")
        viewModelScope.launch {
            preferencesRepository.setWakeWordEnabled(false)
        }
        _emergencyBanner.value = "Alle laufenden Aktionen, Gemini-Anfragen, Mikrofondienste und Gesten wurden sofort gestoppt."
        _executionMessage.value = "Not-Stopp ausgeführt."
    }

    fun dismissBanner() {
        _emergencyBanner.value = null
    }

    private suspend fun recordHistoryIfAllowed(
        command: String,
        intent: String,
        response: String,
        status: String,
        sensitive: Boolean,
        placeholder: Boolean
    ) {
        if (!uiState.value.settings.saveCommandHistory) return
        historyRepository.recordCommand(
            CommandHistoryEntity(
                commandText = command,
                recognizedIntent = intent,
                assistantResponse = response,
                executionStatus = status,
                wasSensitive = sensitive,
                wasPlaceholderAi = placeholder
            )
        )
    }

    override fun onCleared() {
        voiceController.release()
        super.onCleared()
    }

    private data class CoreSlice(
        val settings: AaZarSettings,
        val perms: PermissionStatusSnapshot,
        val aiStatus: AiConnectionStatus,
        val voiceState: VoiceUiState,
        val accConnected: Boolean
    )

    private data class ServiceSlice(
        val overlayActive: Boolean,
        val wakeRunning: Boolean,
        val wakeSnippet: String?,
        val pkg: String?,
        val accFeedback: String?
    )

    private data class CommandSlice(
        val processing: Boolean,
        val interp: AiInterpretationResult?,
        val cmdError: String?,
        val execMsg: String?,
        val sensitive: AiInterpretationResult?
    )

    private data class ChatAndHistorySlice(
        val messages: List<ChatMessage>,
        val chatState: ChatUiState,
        val banner: String?,
        val history: List<CommandHistoryEntity>
    )

    private data class ScreenSlice(
        val bitmap: Bitmap?,
        val captureMsg: String?,
        val uiTree: String?,
        val analysisState: ScreenAnalysisUiState,
        val apps: List<SupportedAppInfo>
    )

    private data class InsightsSlice(
        val notifConnected: Boolean,
        val notifications: List<DeviceNotificationItem>,
        val stats: DeviceStatsSummary,
        val highlighted: String?,
        val liveSnapshot: LiveScreenSnapshot?
    )
}
