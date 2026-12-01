package com.example.data.ai

import android.graphics.Bitmap
import com.example.data.cloud.AssistantTone
import com.example.data.cloud.MemoryFact
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class AiConnectionStatus(
    val isFirebaseProvisioned: Boolean = true,
    val isAppCheckActive: Boolean = false,
    val modeTitle: String = "Firebase AI Logic aktiv",
    val modelName: String = GeminiChatService.MODEL_NAME,
    val statusDetail: String = "Verbunden mit Gemini über Firebase AI Logic & App Check (ohne fest eingebetteten API-Schlüssel)."
)

/**
 * Rich personalization + memory + live-screen + device context fed into Gemini so aaZar
 * understands colloquial intent, thinks proactively, and remembers everything across chats.
 */
data class AiUserContext(
    val userDisplayName: String = "",
    val assistantTone: AssistantTone = AssistantTone.FREUNDLICH_SCHLAU,
    val customInstructions: String = "",
    val memories: List<MemoryFact> = emptyList(),
    val recentChatHistory: List<ChatTurn> = emptyList(),
    val activeScreenSummary: String? = null,
    val liveScreenBitmap: Bitmap? = null,
    val deviceHealthSummary: String? = null,
    val installedAppsHint: String? = null,
    val activeNotificationsHint: String? = null
)

sealed interface AssistantAction {
    val label: String

    data class AnswerOnly(override val label: String = "Antwort anzeigen") : AssistantAction
    data class OpenApp(val appQuery: String, override val label: String = "App öffnen: $appQuery") : AssistantAction
    data class ClickNodeByText(val targetText: String, override val label: String = "Element antippen: $targetText") : AssistantAction
    data class LongPressTarget(val targetText: String, override val label: String = "Lange drücken: $targetText") : AssistantAction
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
    data object ShowDeviceHealth : AssistantAction {
        override val label: String = "Gerätestatus prüfen"
    }
    data class ToggleFlashlight(
        val enable: Boolean? = null,
        override val label: String = when (enable) {
            true -> "Taschenlampe an"
            false -> "Taschenlampe aus"
            null -> "Taschenlampe umschalten"
        }
    ) : AssistantAction
    data class AdjustVolume(
        val mode: String,
        override val label: String = "Lautstärke: $mode"
    ) : AssistantAction
    data class MediaControl(
        val command: String,
        override val label: String = "Mediensteuerung: $command"
    ) : AssistantAction
    data class SetTimer(
        val durationSeconds: Int,
        val timerLabel: String? = null,
        override val label: String = "Timer stellen (${durationSeconds}s)"
    ) : AssistantAction
    data class SetAlarm(
        val hour: Int,
        val minute: Int,
        val alarmLabel: String? = null,
        override val label: String = String.format("Wecker %02d:%02d", hour, minute)
    ) : AssistantAction
    data class CreateCalendarEvent(
        val title: String,
        val minutesFromNow: Int? = null,
        override val label: String = "Kalender-Termin: $title"
    ) : AssistantAction
    data class OpenWebSearch(
        val queryOrUrl: String,
        val platform: String = "WEB",
        override val label: String = "$platform-Suche: $queryOrUrl"
    ) : AssistantAction
    data class CopyToClipboard(
        val text: String,
        override val label: String = "In Zwischenablage kopieren"
    ) : AssistantAction
    data class PrepareDial(
        val phoneNumber: String,
        override val label: String = "Nummer wählen: $phoneNumber"
    ) : AssistantAction
    data class SaveMemory(
        val content: String,
        val category: String = "FAKT",
        override val label: String = "Erinnerung speichern"
    ) : AssistantAction
    data class WaitMillis(
        val durationMs: Long = 600L,
        override val label: String = "Kurz warten (${durationMs}ms)"
    ) : AssistantAction
    data class MultiStepPlan(
        val planTitle: String,
        val steps: List<AssistantAction>,
        override val label: String = "Mehrstufen-Plan: $planTitle (${steps.size} Schritte)"
    ) : AssistantAction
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
    val thoughtSummary: String? = null,
    val rememberedFact: String? = null,
    val rememberedCategory: String? = null,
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
        userMessage: String,
        userContext: AiUserContext = AiUserContext()
    ): Flow<String>

    suspend fun interpretCommand(
        commandText: String,
        activeScreenSummary: String? = null,
        userContext: AiUserContext = AiUserContext(activeScreenSummary = activeScreenSummary)
    ): AiInterpretationResult

    suspend fun analyzeScreenContext(
        screenshotBitmap: Bitmap?,
        uiTreeSummary: String?,
        userQuestion: String? = null,
        userContext: AiUserContext = AiUserContext()
    ): ScreenAnalysisResult

    companion object {
        const val DEFAULT_FIREBASE_NOTICE =
            "Gemini (gemini-3.8-flash) über Firebase AI Logic & App Check – kostenloser Standard-Tarif."
    }
}
