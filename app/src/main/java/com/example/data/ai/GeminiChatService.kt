package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale

private const val TAG = "GeminiChatService"
private const val GEMINI_MODEL = "gemini-3.8-flash"
private const val AI_TIMEOUT_MS = 45_000L

data class ChatTurn(
    val isUser: Boolean,
    val text: String
)

/**
 * Dedicated Kotlin service for Gemini requests via Firebase AI Logic (no client API key needed).
 * Uses gemini-3.8-flash (free-tier compatible, no billing required).
 */
class GeminiChatService {

    private val systemPrompt = """
        Du bist aaZar (ausgesprochen „asa“), ein hilfreicher, präziser persönlicher Android-Handyassistent.
        Antworte standardmäßig auf Deutsch, freundlich, klar und kompakt.
        Wichtige Sicherheitsregel: Führe niemals sensible Aktionen (Nachrichten senden, Käufe/Zahlungen, Daten löschen, wichtige Systemeinstellungen ändern, Sicherheitsdialoge bestätigen) stillschweigend aus – markiere sie immer als bestätigungspflichtig.
    """.trimIndent()

    private val chatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = GEMINI_MODEL,
            systemInstruction = content { text(systemPrompt) }
        )
    }

    private val commandSchema = Schema.obj(
        properties = mapOf(
            "assistantReply" to Schema.string(description = "Kompakte, hilfreiche deutsche Antwort für den Nutzer"),
            "actionType" to Schema.enumeration(
                values = listOf(
                    "ANSWER_ONLY",
                    "OPEN_APP",
                    "CLICK_TEXT",
                    "SCROLL_DOWN",
                    "SCROLL_UP",
                    "SWIPE_LEFT",
                    "SWIPE_RIGHT",
                    "SWIPE_UP",
                    "SWIPE_DOWN",
                    "NAVIGATE_BACK",
                    "NAVIGATE_HOME",
                    "NAVIGATE_RECENTS",
                    "SENSITIVE_ACTION"
                ),
                description = "Erkannte Android-Aktion"
            ),
            "target" to Schema.string(
                description = "App-Name für OPEN_APP, Elementtext für CLICK_TEXT oder Zusammenfassung",
                nullable = true
            ),
            "isSensitive" to Schema.boolean(
                description = "True bei Nachrichten, Käufen, Löschen, kritischen Einstellungen oder Sicherheitsdialogen"
            ),
            "sensitiveCategory" to Schema.enumeration(
                values = listOf(
                    "NONE",
                    "SEND_MESSAGE",
                    "PURCHASE",
                    "DELETE_DATA",
                    "CRITICAL_SETTINGS",
                    "SECURITY_DIALOG"
                ),
                description = "Kategorie bei sensiblen Aktionen"
            ),
            "sensitivityReason" to Schema.string(
                description = "Kurze Begründung auf Deutsch, warum eine Bestätigung nötig ist",
                nullable = true
            )
        ),
        optionalProperties = listOf("target", "sensitivityReason")
    )

    private val commandModel by lazy {
        Firebase.ai.generativeModel(
            modelName = GEMINI_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = commandSchema
            },
            systemInstruction = content {
                text(
                    "$systemPrompt\nOrdne Nutzerbefehle genau einem actionType zu. " +
                        "Bei allgemeinen Fragen wähle ANSWER_ONLY."
                )
            }
        )
    }

    private val screenSchema = Schema.obj(
        properties = mapOf(
            "contextSummary" to Schema.string(
                description = "Klare Beschreibung des sichtbaren Bildschirms und Antwort auf die Nutzerfrage auf Deutsch"
            ),
            "suggestions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Kurzer Titel des Aktionsvorschlags"),
                        "description" to Schema.string(description = "Erklärung, was diese Aktion bewirkt"),
                        "actionType" to Schema.enumeration(
                            values = listOf(
                                "CLICK_TEXT",
                                "SCROLL_DOWN",
                                "SCROLL_UP",
                                "SWIPE_LEFT",
                                "SWIPE_RIGHT",
                                "NAVIGATE_BACK",
                                "NAVIGATE_HOME",
                                "SENSITIVE_ACTION"
                            )
                        ),
                        "targetText" to Schema.string(
                            description = "Sichtbarer Button-/Elementtext für CLICK_TEXT",
                            nullable = true
                        ),
                        "isSensitive" to Schema.boolean(
                            description = "True wenn die Aktion wichtig/sensibel ist und ausdrückliche Bestätigung braucht"
                        )
                    ),
                    optionalProperties = listOf("targetText")
                ),
                description = "Bis zu 4 hilfreiche, sichere Bedienvorschläge"
            )
        )
    )

    private val screenModel by lazy {
        Firebase.ai.generativeModel(
            modelName = GEMINI_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = screenSchema
            },
            systemInstruction = content {
                text(
                    "$systemPrompt\nAnalysiere nur den freiwillig geteilten Bildschirmkontext. " +
                        "Schlage konkrete nächste Bedienschritte vor und markiere wichtige oder riskante Aktionen mit isSensitive=true."
                )
            }
        )
    }

    fun streamChat(
        history: List<ChatTurn>,
        userMessage: String
    ): Flow<String> = flow {
        val sdkHistory: List<Content> = history.takeLast(12).map { turn ->
            content(role = if (turn.isUser) "user" else "model") {
                text(turn.text)
            }
        }
        val chat = chatModel.startChat(history = sdkHistory)
        val accumulated = StringBuilder()
        try {
            withTimeout(AI_TIMEOUT_MS) {
                chat.sendMessageStream(userMessage).collect { chunk ->
                    val piece = chunk.text.orEmpty()
                    if (piece.isNotEmpty()) {
                        accumulated.append(piece)
                        emit(accumulated.toString())
                    }
                }
            }
            if (accumulated.isBlank()) {
                throw IllegalStateException("Gemini hat eine leere Antwort zurückgegeben.")
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Chat request timed out", e)
            throw IllegalStateException("Zeitüberschreitung nach 45 Sekunden. Bitte erneut versuchen.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini chat failed", e)
            throw e
        }
    }

    suspend fun interpretCommand(
        commandText: String,
        activeScreenSummary: String?
    ): AiInterpretationResult {
        val prompt = buildString {
            append("Nutzerbefehl: \"$commandText\"")
            if (!activeScreenSummary.isNullOrBlank()) {
                append("\nSichtbare UI-Elemente auf dem Bildschirm:\n$activeScreenSummary")
            }
        }

        val rawJson = try {
            withTimeout(AI_TIMEOUT_MS) {
                commandModel.generateContent(prompt).text
            } ?: throw IllegalStateException("Gemini hat keine Antwort zurückgegeben.")
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Command interpretation timed out", e)
            throw IllegalStateException("Gemini-Anfrage hat nach 45 Sekunden nicht geantwortet.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini interpretCommand failed", e)
            throw e
        }

        val json = JSONObject(rawJson)
        val reply = json.optString("assistantReply").ifBlank { "Befehl verarbeitet." }
        val actionType = json.optString("actionType", "ANSWER_ONLY")
        val target = json.optString("target").takeIf { it.isNotBlank() && it != "null" }
        val isSensitiveFromModel = json.optBoolean("isSensitive", false)
        val sensitiveCategoryRaw = json.optString("sensitiveCategory", "NONE")
        val sensitivityReason = json.optString("sensitivityReason").takeIf { it.isNotBlank() && it != "null" }

        val proposedAction = mapCommandAction(
            actionType = actionType,
            target = target,
            commandText = commandText,
            sensitiveCategoryRaw = sensitiveCategoryRaw,
            reply = reply
        )

        val enforcedSensitive = isSensitiveFromModel ||
            proposedAction is AssistantAction.SensitiveActionDraft ||
            hasSensitiveKeyword(commandText)

        return AiInterpretationResult(
            recognizedCommand = commandText,
            assistantReply = reply,
            proposedAction = proposedAction,
            isSensitive = enforcedSensitive,
            sensitivityReason = if (enforcedSensitive) {
                sensitivityReason ?: "Diese Aktion erfordert aus Sicherheitsgründen deine ausdrückliche Bestätigung."
            } else {
                null
            },
            isPlaceholder = false,
            firebaseNotice = "Verbunden mit Gemini ($GEMINI_MODEL) über Firebase AI Logic & App Check."
        )
    }

    suspend fun analyzeScreenContext(
        screenshotBitmap: Bitmap?,
        uiTreeSummary: String?,
        userQuestion: String?
    ): ScreenAnalysisResult {
        if (screenshotBitmap == null && uiTreeSummary.isNullOrBlank()) {
            throw IllegalArgumentException("Bitte gib zuerst einen Bildschirm oder UI-Texte frei.")
        }

        val scaledBitmap = screenshotBitmap?.let { downscaleForInlineUpload(it) }
        val promptText = buildString {
            append("Analysiere diesen vom Nutzer freiwillig freigegebenen Android-Bildschirm.")
            if (!userQuestion.isNullOrBlank()) {
                append("\nFrage des Nutzers: $userQuestion")
            }
            if (!uiTreeSummary.isNullOrBlank()) {
                append("\nErkannte sichtbare UI-Labels:\n$uiTreeSummary")
            }
        }

        val rawJson = try {
            withTimeout(AI_TIMEOUT_MS) {
                screenModel.generateContent(
                    content {
                        if (scaledBitmap != null) {
                            image(scaledBitmap)
                        }
                        text(promptText)
                    }
                ).text
            } ?: throw IllegalStateException("Gemini hat keine Bildschirmanalyse zurückgegeben.")
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Screen analysis timed out", e)
            throw IllegalStateException("Bildschirmanalyse nach 45 Sekunden abgebrochen.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini analyzeScreenContext failed", e)
            throw e
        }

        val json = JSONObject(rawJson)
        val summary = json.optString("contextSummary").ifBlank { "Keine Beschreibung verfügbar." }
        val suggestionsArray = json.optJSONArray("suggestions")
        val suggestions = buildList {
            if (suggestionsArray != null) {
                for (i in 0 until suggestionsArray.length()) {
                    val obj = suggestionsArray.optJSONObject(i) ?: continue
                    val title = obj.optString("title").ifBlank { "Aktion" }
                    val desc = obj.optString("description").ifBlank { title }
                    val actionType = obj.optString("actionType", "SCROLL_DOWN")
                    val targetText = obj.optString("targetText").takeIf { it.isNotBlank() && it != "null" }
                    val isSensitive = obj.optBoolean("isSensitive", true)
                    val action = when (actionType) {
                        "CLICK_TEXT" -> AssistantAction.ClickNodeByText(targetText ?: title)
                        "SCROLL_UP" -> AssistantAction.Scroll(forward = false)
                        "SWIPE_LEFT" -> AssistantAction.Swipe(SwipeDirection.LEFT)
                        "SWIPE_RIGHT" -> AssistantAction.Swipe(SwipeDirection.RIGHT)
                        "NAVIGATE_BACK" -> AssistantAction.NavigateBack
                        "NAVIGATE_HOME" -> AssistantAction.NavigateHome
                        "SENSITIVE_ACTION" -> AssistantAction.SensitiveActionDraft(
                            category = SensitiveCategory.SECURITY_DIALOG,
                            summary = title
                        )
                        else -> AssistantAction.Scroll(forward = true)
                    }
                    add(
                        ScreenSuggestion(
                            title = title,
                            description = desc,
                            action = action,
                            // Enforce confirmation before executing screen-suggested actions
                            isSensitive = isSensitive || action is AssistantAction.ClickNodeByText
                        )
                    )
                }
            }
        }

        return ScreenAnalysisResult(
            contextSummary = summary,
            suggestions = suggestions,
            isPlaceholder = false,
            firebaseNotice = "Multimodale Analyse durch Gemini ($GEMINI_MODEL) über Firebase AI Logic."
        )
    }

    private fun mapCommandAction(
        actionType: String,
        target: String?,
        commandText: String,
        sensitiveCategoryRaw: String,
        reply: String
    ): AssistantAction {
        return when (actionType) {
            "OPEN_APP" -> AssistantAction.OpenApp(target ?: commandText)
            "CLICK_TEXT" -> AssistantAction.ClickNodeByText(target ?: commandText)
            "SCROLL_DOWN" -> AssistantAction.Scroll(forward = true)
            "SCROLL_UP" -> AssistantAction.Scroll(forward = false)
            "SWIPE_LEFT" -> AssistantAction.Swipe(SwipeDirection.LEFT)
            "SWIPE_RIGHT" -> AssistantAction.Swipe(SwipeDirection.RIGHT)
            "SWIPE_UP" -> AssistantAction.Swipe(SwipeDirection.UP)
            "SWIPE_DOWN" -> AssistantAction.Swipe(SwipeDirection.DOWN)
            "NAVIGATE_BACK" -> AssistantAction.NavigateBack
            "NAVIGATE_HOME" -> AssistantAction.NavigateHome
            "NAVIGATE_RECENTS" -> AssistantAction.NavigateRecents
            "SENSITIVE_ACTION" -> {
                val category = when (sensitiveCategoryRaw) {
                    "SEND_MESSAGE" -> SensitiveCategory.SEND_MESSAGE
                    "PURCHASE" -> SensitiveCategory.PURCHASE
                    "DELETE_DATA" -> SensitiveCategory.DELETE_DATA
                    "CRITICAL_SETTINGS" -> SensitiveCategory.CRITICAL_SETTINGS
                    else -> SensitiveCategory.SECURITY_DIALOG
                }
                AssistantAction.SensitiveActionDraft(category = category, summary = target ?: commandText)
            }
            else -> AssistantAction.AnswerOnly(reply)
        }
    }

    private fun hasSensitiveKeyword(text: String): Boolean {
        val lower = text.lowercase(Locale.GERMAN)
        return listOf(
            "sende", "schick", "nachricht", "whatsapp", "sms",
            "kauf", "bestell", "bezahl", "lösch", "deinstallier",
            "passwort", "wlan", "flugmodus", "bestätig", "akzeptier"
        ).any { lower.contains(it) }
    }

    private fun downscaleForInlineUpload(bitmap: Bitmap): Bitmap {
        val maxDim = 1080
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = minOf(maxDim.toFloat() / w, maxDim.toFloat() / h)
        val nw = (w * ratio).toInt().coerceAtLeast(1)
        val nh = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, nw, nh, true)
    }

    companion object {
        const val MODEL_NAME = GEMINI_MODEL
    }
}
