package com.example.data.ai

import android.graphics.Bitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Production AiRepository backed by Firebase AI Logic (GeminiChatService).
 */
class FirebaseAiRepository(
    private val chatService: GeminiChatService = GeminiChatService()
) : AiRepository {

    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _connectionStatus = MutableStateFlow(AiConnectionStatus())
    override val connectionStatus: StateFlow<AiConnectionStatus> = _connectionStatus.asStateFlow()

    init {
        repoScope.launch {
            chatService.activeModelName.collect { activeModel ->
                _connectionStatus.value = _connectionStatus.value.copy(modelName = activeModel)
            }
        }
    }

    override fun setAppCheckActive(active: Boolean) {
        val currentModel = chatService.activeModelName.value
        _connectionStatus.value = if (active) {
            AiConnectionStatus(
                isFirebaseProvisioned = true,
                isAppCheckActive = true,
                modeTitle = "Firebase AI Logic & App Check aktiv",
                modelName = currentModel,
                statusDetail = "Sichere Gemini-Verbindung über Firebase AI Logic aktiv (keine privaten API-Schlüssel im APK, automatischer Free-Tier-Fallback auf ${GeminiChatService.FALLBACK_MODEL})."
            )
        } else {
            AiConnectionStatus(
                isFirebaseProvisioned = true,
                isAppCheckActive = false,
                modeTitle = "App Check Warnung",
                modelName = currentModel,
                statusDetail = "Firebase ist konfiguriert, aber App Check konnte nicht vollständig initialisiert werden."
            )
        }
    }

    override fun setPreferredModel(modelName: String) {
        chatService.setPreferredModel(modelName)
        _connectionStatus.value = _connectionStatus.value.copy(modelName = chatService.activeModelName.value)
    }

    override fun streamChat(
        history: List<ChatTurn>,
        userMessage: String,
        userContext: AiUserContext
    ): Flow<String> = chatService.streamChat(history, userMessage, userContext)

    override suspend fun interpretCommand(
        commandText: String,
        activeScreenSummary: String?,
        userContext: AiUserContext
    ): AiInterpretationResult = chatService.interpretCommand(commandText, activeScreenSummary, userContext)

    override suspend fun analyzeScreenContext(
        screenshotBitmap: Bitmap?,
        uiTreeSummary: String?,
        userQuestion: String?,
        userContext: AiUserContext
    ): ScreenAnalysisResult = chatService.analyzeScreenContext(screenshotBitmap, uiTreeSummary, userQuestion, userContext)
}
