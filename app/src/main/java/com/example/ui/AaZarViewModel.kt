package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.accessibility.AccessibilityBridge
import com.example.accessibility.LiveScreenSnapshot
import com.example.data.ai.AiConnectionStatus
import com.example.data.ai.AiInterpretationResult
import com.example.data.ai.AiRepository
import com.example.data.ai.AiUserContext
import com.example.data.ai.AssistantAction
import com.example.data.ai.ChatTurn
import com.example.data.ai.FirebaseAiRepository
import com.example.data.ai.GeminiChatService
import com.example.data.ai.ScreenAnalysisResult
import com.example.data.cloud.AaZarCloudRepository
import com.example.data.cloud.AssistantTone
import com.example.data.cloud.MemoryCategory
import com.example.data.cloud.MemoryFact
import com.example.data.cloud.UserPersonalizationProfile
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
import com.example.system.DeviceActionExecutor
import com.example.system.DeviceStatsSummary
import com.example.system.PermissionChecker
import com.example.system.PermissionStatusSnapshot
import com.example.system.SupportedAppInfo
import com.example.voice.VoiceController
import com.example.voice.VoiceNoiseTelemetry
import com.example.voice.VoiceUiState
import com.example.voice.WakeWordBridge
import com.example.voice.WakeWordForegroundService
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val thoughtSummary: String? = null,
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
    val voiceNoiseTelemetry: VoiceNoiseTelemetry = VoiceNoiseTelemetry(),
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
    val isContinuousCaptureActive: Boolean = false,
    val voluntaryUiTreeSummary: String? = null,
    val screenAnalysisState: ScreenAnalysisUiState = ScreenAnalysisUiState.Idle,
    val supportedApps: List<SupportedAppInfo> = emptyList(),
    val history: List<CommandHistoryEntity> = emptyList(),
    val emergencyBannerMessage: String? = null,
    val isNotificationListenerConnected: Boolean = false,
    val deviceNotifications: List<DeviceNotificationItem> = emptyList(),
    val deviceStats: DeviceStatsSummary = DeviceStatsSummary(),
    val highlightedScreenText: String? = null,
    val liveScreenSnapshot: LiveScreenSnapshot? = null,
    val currentUserId: String = "",
    val currentUserEmail: String? = null,
    val userProfile: UserPersonalizationProfile = UserPersonalizationProfile(),
    val memories: List<MemoryFact> = emptyList(),
    val cloudErrorMessage: String? = null
)

private fun PermissionChecker.snapshotPlaceholder() = PermissionStatusSnapshot()

class AaZarViewModel(
    private val appContext: Context,
    private val cloudRepository: AaZarCloudRepository,
    private val currentUserId: String,
    private val currentUserEmail: String?,
    private val currentUserDisplayName: String?
) : ViewModel() {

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
    private val _supportedApps = MutableStateFlow<List<SupportedAppInfo>>(emptyList())
    private val _isProcessingCommand = MutableStateFlow(false)
    private val _latestInterpretation = MutableStateFlow<AiInterpretationResult?>(null)
    private val _commandErrorMessage = MutableStateFlow<String?>(null)
    private val _executionMessage = MutableStateFlow<String?>(null)
    private val _pendingSensitive = MutableStateFlow<AiInterpretationResult?>(null)
    private val _chatState = MutableStateFlow<ChatUiState>(ChatUiState.Idle)
    private val _voluntaryUiTreeSummary = MutableStateFlow<String?>(null)
    private val _screenAnalysisState = MutableStateFlow<ScreenAnalysisUiState>(ScreenAnalysisUiState.Idle)
    private val _emergencyBanner = MutableStateFlow<String?>(null)
    private val _deviceStats = MutableStateFlow(DeviceStatsSummary())
    private val _cloudError = MutableStateFlow<String?>(null)

    private var activeCommandJob: Job? = null
    private var activeChatJob: Job? = null
    private var activeScreenJob: Job? = null
    private var refreshStatusJob: Job? = null

    private fun rethrowIfPureCancellation(error: Throwable) {
        val hasFirestoreCause = generateSequence(error) { it.cause }
            .any { it is FirebaseFirestoreException }
        if (!hasFirestoreCause && error is CancellationException) {
            throw error
        }
    }

    private val profileFlow = cloudRepository.observeProfile(currentUserId)
        .map { loaded ->
            loaded ?: UserPersonalizationProfile(
                userId = currentUserId,
                displayName = currentUserDisplayName.orEmpty(),
                assistantTone = AssistantTone.FREUNDLICH_SCHLAU.name,
                noiseFilterLevel = 2,
                preferredModel = GeminiChatService.PRIMARY_MODEL
            )
        }
        .catch { error ->
            rethrowIfPureCancellation(error)
            _cloudError.value = "Profil-Synchronisierung fehlgeschlagen: ${error.localizedMessage ?: "Unbekannter Fehler"}"
            emit(
                UserPersonalizationProfile(
                    userId = currentUserId,
                    displayName = currentUserDisplayName.orEmpty()
                )
            )
        }

    private val memoriesFlow = cloudRepository.observeMemories(currentUserId)
        .catch { error ->
            rethrowIfPureCancellation(error)
            _cloudError.value = "Erinnerungen konnten nicht geladen werden: ${error.localizedMessage ?: "Fehler"}"
            emit(emptyList())
        }

    private val cloudChatMessagesFlow = cloudRepository.observeChatMessages(currentUserId)
        .map { cloudMsgs ->
            cloudMsgs.map { msg ->
                ChatMessage(
                    id = msg.id.ifBlank { "${msg.role}_${msg.createdAt?.seconds ?: 0}_${msg.text.hashCode()}" },
                    isUser = msg.isUserTurn,
                    text = msg.text,
                    thoughtSummary = msg.thoughtSummary,
                    timestamp = msg.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                )
            }
        }
        .catch { error ->
            rethrowIfPureCancellation(error)
            _cloudError.value = "Chat-Verlauf konnte nicht synchronisiert werden: ${error.localizedMessage ?: "Fehler"}"
            emit(emptyList())
        }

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
        cloudChatMessagesFlow,
        _chatState,
        _emergencyBanner,
        historyRepository.history
    ) { messages, chatState, banner, history ->
        ChatAndHistorySlice(messages, chatState, banner, history)
    }

    private val screenFlows = combine(
        ScreenCaptureBridge.capturedBitmap,
        ScreenCaptureBridge.captureStatus,
        ScreenCaptureBridge.isContinuousActive,
        _voluntaryUiTreeSummary,
        _screenAnalysisState,
        _supportedApps
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        ScreenSlice(
            bitmap = arr[0] as Bitmap?,
            captureMsg = arr[1] as String?,
            isContinuous = arr[2] as Boolean,
            uiTree = arr[3] as String?,
            analysisState = arr[4] as ScreenAnalysisUiState,
            apps = arr[5] as List<SupportedAppInfo>
        )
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

    private val cloudAndAudioFlows = combine(
        profileFlow,
        memoriesFlow,
        _cloudError,
        voiceController.noiseTelemetry
    ) { profile, memories, cloudErr, noiseTelemetry ->
        CloudAndAudioSlice(profile, memories, cloudErr, noiseTelemetry)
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
            isContinuousCaptureActive = scr.isContinuous,
            voluntaryUiTreeSummary = scr.uiTree,
            screenAnalysisState = scr.analysisState,
            supportedApps = scr.apps,
            history = chatHist.history,
            emergencyBannerMessage = chatHist.banner,
            currentUserId = currentUserId,
            currentUserEmail = currentUserEmail
        )
    }

    val uiState = combine(
        baseStateFlow,
        insightsFlows,
        cloudAndAudioFlows
    ) { base, insights, cloudAudio ->
        base.copy(
            isNotificationListenerConnected = insights.notifConnected,
            deviceNotifications = insights.notifications,
            deviceStats = insights.stats,
            highlightedScreenText = insights.highlighted,
            liveScreenSnapshot = insights.liveSnapshot,
            userProfile = cloudAudio.profile,
            memories = cloudAudio.memories,
            cloudErrorMessage = cloudAudio.cloudErr,
            voiceNoiseTelemetry = cloudAudio.noiseTelemetry
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AaZarDashboardState(
            permissions = PermissionChecker.snapshot(appContext),
            currentUserId = currentUserId,
            currentUserEmail = currentUserEmail,
            userProfile = UserPersonalizationProfile(
                userId = currentUserId,
                displayName = currentUserDisplayName.orEmpty()
            )
        )
    )

    init {
        observePreferredModel()
        observeCloudPersonalization()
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

    private fun observeCloudPersonalization() {
        viewModelScope.launch {
            profileFlow
                .map { it.noiseFilterLevel }
                .distinctUntilChanged()
                .collectLatest { level ->
                    voiceController.setNoiseFilterLevel(level)
                    WakeWordBridge.setNoiseFilterLevel(level)
                }
        }
    }

    private suspend fun buildAiUserContext(activeScreenSummary: String?): AiUserContext {
        val snapshot = uiState.value
        val allowScreen = snapshot.settings.allowScreenContextAnalysis
        val sortedMemories = snapshot.memories.sortedWith(
            compareByDescending<MemoryFact> { it.pinned }.thenByDescending { it.importance }
        )
        val healthSummary = withContext(Dispatchers.IO) {
            DeviceActionExecutor.getDeviceHealthSummary(appContext)
        }
        return AiUserContext(
            userDisplayName = snapshot.userProfile.displayName.ifBlank {
                currentUserDisplayName.orEmpty()
            },
            assistantTone = snapshot.userProfile.resolvedTone,
            customInstructions = snapshot.userProfile.customInstructions,
            memories = sortedMemories,
            recentChatHistory = snapshot.chatMessages.takeLast(14).map {
                ChatTurn(isUser = it.isUser, text = it.text)
            },
            activeScreenSummary = if (allowScreen) activeScreenSummary else null,
            liveScreenBitmap = if (allowScreen) ScreenCaptureBridge.capturedBitmap.value else null,
            deviceHealthSummary = healthSummary,
            installedAppsHint = snapshot.supportedApps.take(18).joinToString(", ") { it.label },
            activeNotificationsHint = if (snapshot.permissions.notificationListenerEnabled) {
                NotificationBridge.summarizeNotifications()
            } else null
        )
    }

    fun setPreferredGeminiModel(modelName: String) {
        aiRepository.setPreferredModel(modelName)
        viewModelScope.launch {
            preferencesRepository.setPreferredGeminiModel(modelName)
            val current = uiState.value.userProfile
            cloudRepository.saveOrUpdateProfile(current.copy(preferredModel = modelName))
        }
    }

    fun savePersonalizationProfile(
        displayName: String,
        tone: AssistantTone,
        customInstructions: String,
        noiseFilterLevel: Int
    ) {
        voiceController.setNoiseFilterLevel(noiseFilterLevel)
        WakeWordBridge.setNoiseFilterLevel(noiseFilterLevel)
        viewModelScope.launch {
            val current = uiState.value.userProfile
            val updated = current.copy(
                userId = currentUserId,
                displayName = displayName.trim().take(60),
                assistantTone = tone.name,
                customInstructions = customInstructions.trim().take(1000),
                noiseFilterLevel = noiseFilterLevel.coerceIn(1, 3),
                preferredModel = uiState.value.settings.preferredGeminiModel
            )
            cloudRepository.saveOrUpdateProfile(updated).onFailure { err ->
                _cloudError.value = "Profil konnte nicht gespeichert werden: ${err.localizedMessage}"
            }.onSuccess {
                _cloudError.value = null
                _executionMessage.value = "Personalisierung gespeichert."
            }
        }
    }

    fun addMemory(
        content: String,
        category: MemoryCategory = MemoryCategory.FAKT,
        importance: Int = 3,
        pinned: Boolean = false
    ) {
        val cleaned = content.trim()
        if (cleaned.isBlank()) return
        viewModelScope.launch {
            cloudRepository.addMemoryFact(
                content = cleaned,
                category = category,
                importance = importance,
                pinned = pinned
            ).onFailure { err ->
                _cloudError.value = "Erinnerung konnte nicht gespeichert werden: ${err.localizedMessage}"
            }.onSuccess {
                _cloudError.value = null
            }
        }
    }

    fun toggleMemoryPinned(memoryId: String, pinned: Boolean) {
        viewModelScope.launch {
            cloudRepository.toggleMemoryPinned(memoryId, pinned).onFailure { err ->
                _cloudError.value = "Pin-Status fehlgeschlagen: ${err.localizedMessage}"
            }
        }
    }

    fun deleteMemory(memoryId: String) {
        viewModelScope.launch {
            cloudRepository.deleteMemoryFact(memoryId).onFailure { err ->
                _cloudError.value = "Löschen fehlgeschlagen: ${err.localizedMessage}"
            }
        }
    }

    fun dismissCloudError() {
        _cloudError.value = null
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
        NotificationBridge.refreshNow()
        refreshStatusJob?.cancel()
        refreshStatusJob = viewModelScope.launch {
            refreshSystemStatsInternal()
        }
    }

    private suspend fun refreshSystemStatsInternal() {
        _permissions.value = PermissionChecker.snapshot(appContext)
        NotificationBridge.refreshNow()
        val historyCount = uiState.value.history.size
        val notifCount = NotificationBridge.activeNotifications.value.size
        val (apps, stats) = withContext(Dispatchers.IO) {
            val loadedApps = PermissionChecker.queryLaunchableApps(appContext)
            val collectedStats = AppUsageStatsProvider.collectSummary(
                context = appContext,
                totalAaZarCommandsCount = historyCount,
                installedAppsCount = loadedApps.size,
                activeNotificationsCount = notifCount
            )
            loadedApps to collectedStats
        }
        _supportedApps.value = apps
        _deviceStats.value = stats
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
        val priorHistory = uiState.value.chatMessages.map { ChatTurn(isUser = it.isUser, text = it.text) }
        _chatState.value = ChatUiState.Loading
        OverlayStateBridge.updateStatus("aaZar denkt…")

        activeChatJob = viewModelScope.launch {
            viewModelScope.launch {
                cloudRepository.saveChatMessage(isUser = true, text = trimmed).onFailure { err ->
                    _cloudError.value = "Nachricht konnte nicht synchronisiert werden: ${err.localizedMessage}"
                }
            }

            var latestRaw = ""
            try {
                val liveSummary = if (uiState.value.settings.allowScreenContextAnalysis) {
                    AccessibilityBridge.captureVisibleUiSummaryOnRequest()
                } else null
                val userContext = buildAiUserContext(liveSummary)

                aiRepository.streamChat(priorHistory, trimmed, userContext).collect { accumulated ->
                    latestRaw = accumulated
                    val (cleanedPartial, _) = GeminiChatService.extractMemoryTag(accumulated)
                    _chatState.value = ChatUiState.Streaming(cleanedPartial)
                }
                val (cleanReply, extractedMemory) = GeminiChatService.extractMemoryTag(latestRaw)
                if (cleanReply.isNotBlank()) {
                    _chatState.value = ChatUiState.Idle
                    viewModelScope.launch {
                        cloudRepository.saveChatMessage(isUser = false, text = cleanReply)
                        if (extractedMemory != null) {
                            val cat = MemoryCategory.fromRaw(extractedMemory.first)
                            cloudRepository.addMemoryFact(
                                content = extractedMemory.second,
                                category = cat,
                                importance = 4
                            )
                        }
                    }
                    if (uiState.value.settings.ttsResponsesEnabled) {
                        voiceController.speak(cleanReply)
                    }
                    recordHistoryIfAllowed(
                        command = trimmed,
                        intent = "Gemini Chat",
                        response = cleanReply,
                        status = "Antwort gespeichert",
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
        _chatState.value = ChatUiState.Idle
        viewModelScope.launch {
            cloudRepository.clearChatMessages().onFailure { err ->
                _cloudError.value = "Chat-Verlauf konnte nicht geleert werden: ${err.localizedMessage}"
            }
        }
    }

    fun submitCommand(rawCommand: String) {
        val trimmed = rawCommand.trim()
        if (trimmed.isBlank()) return

        activeCommandJob?.cancel()
        activeCommandJob = viewModelScope.launch {
            _isProcessingCommand.value = true
            _commandErrorMessage.value = null
            _emergencyBanner.value = null
            OverlayStateBridge.updateStatus("aaZar denkt nach…")

            try {
                val liveScreenContext = if (uiState.value.settings.allowScreenContextAnalysis) {
                    AccessibilityBridge.captureVisibleUiSummaryOnRequest() ?: _voluntaryUiTreeSummary.value
                } else {
                    null
                }
                val userContext = buildAiUserContext(liveScreenContext)
                val interpretation = aiRepository.interpretCommand(
                    commandText = trimmed,
                    activeScreenSummary = liveScreenContext,
                    userContext = userContext
                )
                _latestInterpretation.value = interpretation

                viewModelScope.launch {
                    cloudRepository.saveChatMessage(isUser = true, text = trimmed)
                    cloudRepository.saveChatMessage(
                        isUser = false,
                        text = interpretation.assistantReply,
                        thoughtSummary = interpretation.thoughtSummary
                    )

                    val autoFact = interpretation.rememberedFact?.takeIf { it.isNotBlank() }
                    if (autoFact != null) {
                        cloudRepository.addMemoryFact(
                            content = autoFact,
                            category = MemoryCategory.fromRaw(interpretation.rememberedCategory),
                            importance = 4
                        )
                    }
                }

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
            is AssistantAction.LongPressTarget -> {
                if (!AccessibilityBridge.isConnected.value) {
                    "Bedienungshilfe ist nicht aktiviert."
                } else if (AccessibilityBridge.longPressNodeByText(action.targetText)) {
                    "Element „${action.targetText}“ lange gedrückt."
                } else {
                    "Element „${action.targetText}“ konnte nicht lange gedrückt werden."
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
                        preferencesRepository.setFloatingDotEnabled(true)
                        delay(320)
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
                refreshSystemStatsInternal()
                val summary = _deviceStats.value.toGermanSummary()
                if (uiState.value.settings.ttsResponsesEnabled) {
                    voiceController.speak(summary)
                }
                summary
            }
            is AssistantAction.ShowDeviceHealth -> DeviceActionExecutor.getDeviceHealthSummary(appContext)
            is AssistantAction.ToggleFlashlight -> DeviceActionExecutor.toggleFlashlight(appContext, action.enable)
            is AssistantAction.AdjustVolume -> DeviceActionExecutor.adjustVolume(appContext, action.mode)
            is AssistantAction.MediaControl -> DeviceActionExecutor.mediaControl(appContext, action.command)
            is AssistantAction.SetTimer -> DeviceActionExecutor.setTimer(appContext, action.durationSeconds, action.timerLabel)
            is AssistantAction.SetAlarm -> DeviceActionExecutor.setAlarm(appContext, action.hour, action.minute, action.alarmLabel)
            is AssistantAction.CreateCalendarEvent -> DeviceActionExecutor.createCalendarEvent(appContext, action.title, action.minutesFromNow)
            is AssistantAction.OpenWebSearch -> DeviceActionExecutor.openWebSearch(appContext, action.queryOrUrl, action.platform)
            is AssistantAction.CopyToClipboard -> DeviceActionExecutor.copyToClipboard(appContext, action.text)
            is AssistantAction.PrepareDial -> DeviceActionExecutor.prepareDial(appContext, action.phoneNumber)
            is AssistantAction.SaveMemory -> {
                cloudRepository.addMemoryFact(
                    content = action.content,
                    category = MemoryCategory.fromRaw(action.category),
                    importance = 4
                ).fold(
                    onSuccess = { "Dauerhaft gemerkt: „${action.content}“." },
                    onFailure = { "Konnte Erinnerung nicht speichern: ${it.localizedMessage}" }
                )
            }
            is AssistantAction.WaitMillis -> {
                delay(action.durationMs)
                "Kurz gewartet (${action.durationMs}ms)."
            }
            is AssistantAction.MultiStepPlan -> {
                val outcomes = mutableListOf<String>()
                for ((idx, step) in action.steps.withIndex()) {
                    if (step is AssistantAction.SensitiveActionDraft) {
                        _pendingSensitive.value = AiInterpretationResult(
                            recognizedCommand = step.label,
                            assistantReply = "Mehrstufen-Plan pausiert vor sensibler Aktion.",
                            proposedAction = step,
                            isSensitive = true
                        )
                        outcomes.add("${idx + 1}. Bestätigung erforderlich")
                        break
                    }
                    outcomes.add("${idx + 1}. ${executeAction(step)}")
                    if (step !is AssistantAction.WaitMillis) {
                        delay(260L)
                    }
                }
                outcomes.joinToString("\n")
            }
            is AssistantAction.SensitiveActionDraft -> "Wartet auf ausdrückliche Nutzerbestätigung."
        }
    }

    fun handleMediaProjectionResult(resultCode: Int, data: Intent?, continuous: Boolean = true) {
        if (!uiState.value.settings.allowScreenContextAnalysis) {
            ScreenCaptureBridge.reportError("Bildschirmkontext-Analyse ist im Datenschutzbereich deaktiviert.")
            return
        }
        if (data == null) {
            ScreenCaptureBridge.reportError("Bildschirmfreigabe abgebrochen.")
            return
        }
        if (continuous) {
            ScreenCaptureService.startContinuous(appContext, resultCode, data)
        } else {
            ScreenCaptureService.startOneShot(appContext, resultCode, data)
        }
    }

    fun stopContinuousScreenCapture() {
        ScreenCaptureService.stop(appContext)
    }

    fun loadPickedScreenshotUri(uri: Uri) {
        if (!uiState.value.settings.allowScreenContextAnalysis) {
            ScreenCaptureBridge.reportError("Bildschirmkontext-Analyse ist im Datenschutzbereich deaktiviert.")
            return
        }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        val source = ImageDecoder.createSource(appContext.contentResolver, uri)
                        ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                            decoder.isMutableRequired = false
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        MediaStore.Images.Media.getBitmap(appContext.contentResolver, uri)
                    }
                }
            }.onSuccess { bitmap ->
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
                val userContext = buildAiUserContext(liveSummary)
                val result = aiRepository.analyzeScreenContext(
                    screenshotBitmap = ScreenCaptureBridge.capturedBitmap.value,
                    uiTreeSummary = liveSummary,
                    userQuestion = userQuestion.takeIf { it.isNotBlank() },
                    userContext = userContext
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
        ScreenCaptureService.stop(appContext)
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
                WakeWordBridge.setNoiseFilterLevel(uiState.value.userProfile.noiseFilterLevel)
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
            historyRepository.clearAll()
            cloudRepository.deleteAllUserCloudData()
            _latestInterpretation.value = null
            _commandErrorMessage.value = null
            _executionMessage.value = "Alle lokalen Daten, Erinnerungen, Chatverlauf und Bildschirmpuffer wurden gelöscht."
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
        _emergencyBanner.value = "Alle laufenden Aktionen, Gemini-Anfragen, Bildschirmaufnahme und Mikrofondienste wurden gestoppt."
        _executionMessage.value = "Not-Stopp ausgeführt."
    }

    suspend fun prepareForSignOut() {
        withContext(NonCancellable) {
            activeCommandJob?.cancel()
            activeChatJob?.cancel()
            activeScreenJob?.cancel()
            voiceController.cancelListeningAndSpeech()
            WakeWordForegroundService.stop(appContext)
            ScreenCaptureService.stop(appContext)
            FloatingAssistantService.stop(appContext)
            preferencesRepository.setWakeWordEnabled(false)
            preferencesRepository.setFloatingDotEnabled(false)
        }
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
        val isContinuous: Boolean,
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

    private data class CloudAndAudioSlice(
        val profile: UserPersonalizationProfile,
        val memories: List<MemoryFact>,
        val cloudErr: String?,
        val noiseTelemetry: VoiceNoiseTelemetry
    )

    companion object {
        fun factory(
            application: Application,
            userId: String,
            userEmail: String?,
            userName: String?
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val context = application.applicationContext
                AaZarViewModel(
                    appContext = context,
                    cloudRepository = AaZarCloudRepository(context),
                    currentUserId = userId,
                    currentUserEmail = userEmail,
                    currentUserDisplayName = userName
                )
            }
        }
    }
}
