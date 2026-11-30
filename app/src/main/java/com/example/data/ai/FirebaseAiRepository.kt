package com.example.data.ai

import android.graphics.Bitmap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Production AiRepository backed by Firebase AI Logic (GeminiChatService).
 */
class FirebaseAiRepository(
    private val chatService: GeminiChatService = GeminiChatService()
) : AiRepository {

    private val _connectionStatus = MutableStateFlow(AiConnectionStatus())
    override val connectionStatus: StateFlow<AiConnectionStatus> = _connectionStatus.asStateFlow()

    override fun setAppCheckActive(active: Boolean) {
        _connectionStatus.value = if (active) {
            AiConnectionStatus(
                isFirebaseProvisioned = true,
                isAppCheckActive = true,
                modeTitle = "Firebase AI Logic & App Check aktiv",
                modelName = GeminiChatService.MODEL_NAME,
                statusDetail = "Sichere Gemini-Verbindung über Firebase AI Logic aktiv (keine privaten API-Schlüssel im APK, kostenlose Standard-Option)."
            )
        } else {
            AiConnectionStatus(
                isFirebaseProvisioned = true,
                isAppCheckActive = false,
                modeTitle = "App Check Warnung",
                modelName = GeminiChatService.MODEL_NAME,
                statusDetail = "Firebase ist konfiguriert, aber App Check konnte nicht vollständig initialisiert werden."
            )
        }
    }

    override fun streamChat(
        history: List<ChatTurn>,
        userMessage: String
    ): Flow<String> = chatService.streamChat(history, userMessage)

    override suspend fun interpretCommand(
        commandText: String,
        activeScreenSummary: String?
    ): AiInterpretationResult = chatService.interpretCommand(commandText, activeScreenSummary)

    override suspend fun analyzeScreenContext(
        screenshotBitmap: Bitmap?,
        uiTreeSummary: String?,
        userQuestion: String?
    ): ScreenAnalysisResult = chatService.analyzeScreenContext(screenshotBitmap, uiTreeSummary, userQuestion)
}
