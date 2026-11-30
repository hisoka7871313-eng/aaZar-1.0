package com.example.data.ai

import android.graphics.Bitmap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class AiConnectionStatus(
    val isFirebaseProvisioned: Boolean = true,
    val isAppCheckActive: Boolean = false,
    val modeTitle: String = "Firebase AI Logic aktiv",
    val modelName: String = GeminiChatService.MODEL_NAME,
    val statusDetail: String = "Verbunden mit Gemini über Firebase AI Logic & App Check (ohne fest eingebetteten API-Schlüssel)."
)

sealed interface AssistantAction {
    val label: String

    data class AnswerOnly(override val label: String = "Antwort anzeigen") : AssistantAction
    data class OpenApp(val appQuery: String, override val label: String = "App öffnen: $appQuery") : AssistantAction
    data class ClickNodeByText(val targetText: String, override val label: String = "Element antippen: $targetText") : AssistantAction
    data class HighlightText(val targetText: String, override val label: String = "Text markieren: $targetText") : AssistantAction
    data class InsertTextIntoBox(
        val textToInsert: String,
        val targetBoxHint: String? = null,
        override val label: String = "In Kasten einfügen: $textToInsert"
    ) : AssistantAction
    data class MoveDotTo(
        val target: String,
        val xRatio: Float? = null,
        val yRatio: Float? = null,
        override val label: String = "Direkt bewegen zu: $target"
    ) : AssistantAction
    data class ProjectOnScreen(
        val queryOrUrl: String,
        val isTextOnly: Boolean = false,
        override val label: String = "Auf Bildschirm projizieren: $queryOrUrl"
    ) : AssistantAction
    data object ClearProjection : AssistantAction {
        override val label: String = "Projektion ausblenden"
    }
    data class ReadScreenText(val question: String? = null, override val label: String = "Bildschirmtext auslesen") : AssistantAction
    data class HopOnScreen(val hops: Int = 5, override val label: String = "Auf Bildschirm herumspringen") : AssistantAction
    data object ReadNotifications : AssistantAction {
        override val label: String = "Benachrichtigungen prüfen"
    }
    data object ShowStatistics : AssistantAction {
        override val label: String = "Statistiken anzeigen"
    }
    data class TapCoordinates(val xRatio: Float, val yRatio: Float, override val label: String = "Auf Bildschirm tippen") : AssistantAction
    data class Scroll(
        val forward: Boolean,
        val steps: Int = 1,
        override val label: String = if (forward) "Nach unten scrollen" else "Nach oben scrollen"
    ) : AssistantAction
    data class Swipe(val direction: SwipeDirection, override val label: String = "Wischen: ${direction.germanLabel}") : AssistantAction
    data object NavigateBack : AssistantAction {
        override val label: String = "Zurück navigieren"
    }
    data object NavigateHome : AssistantAction {
        override val label: String = "Zum Startbildschirm"
    }
    data object NavigateRecents : AssistantAction {
        override val label: String = "Letzte Apps öffnen"
    }
    data class SensitiveActionDraft(
        val category: SensitiveCategory,
        val summary: String,
        override val label: String = "Sensible Aktion: ${category.germanTitle}"
    ) : AssistantAction
}

enum class SwipeDirection(val germanLabel: String) {
    LEFT("Links"),
    RIGHT("Rechts"),
    UP("Hoch"),
    DOWN("Runter")
}

enum class SensitiveCategory(val germanTitle: String) {
    SEND_MESSAGE("Nachricht versenden"),
    PURCHASE("Kauf oder Zahlung"),
    DELETE_DATA("Daten löschen"),
    CRITICAL_SETTINGS("Wichtige Einstellung ändern"),
    SECURITY_DIALOG("Sicherheitsdialog bestätigen")
}

data class AiInterpretationResult(
    val recognizedCommand: String,
    val assistantReply: String,
    val proposedAction: AssistantAction,
    val isSensitive: Boolean,
    val sensitivityReason: String? = null,
    val isPlaceholder: Boolean = false,
    val firebaseNotice: String = AiRepository.DEFAULT_FIREBASE_NOTICE
)

data class ScreenSuggestion(
    val title: String,
    val description: String,
    val action: AssistantAction,
    val isSensitive: Boolean = false
)

data class ScreenAnalysisResult(
    val contextSummary: String,
    val suggestions: List<ScreenSuggestion>,
    val isPlaceholder: Boolean = false,
    val firebaseNotice: String = AiRepository.DEFAULT_FIREBASE_NOTICE
)

interface AiRepository {
    val connectionStatus: StateFlow<AiConnectionStatus>

    fun setAppCheckActive(active: Boolean)

    fun setPreferredModel(modelName: String)

    fun streamChat(
        history: List<ChatTurn>,
        userMessage: String
    ): Flow<String>

    suspend fun interpretCommand(
        commandText: String,
        activeScreenSummary: String? = null
    ): AiInterpretationResult

    suspend fun analyzeScreenContext(
        screenshotBitmap: Bitmap?,
        uiTreeSummary: String?,
        userQuestion: String? = null
    ): ScreenAnalysisResult

    companion object {
        const val DEFAULT_FIREBASE_NOTICE =
            "Gemini (gemini-3.8-flash) über Firebase AI Logic & App Check – kostenloser Standard-Tarif."
    }
}
