package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "GeminiChatService"
private const val AI_TIMEOUT_MS = 45_000L

data class ChatTurn(
    val isUser: Boolean,
    val text: String
)

/**
 * Dedicated Kotlin service for Gemini requests via Firebase AI Logic (no client API key needed).
 * Uses free-tier models (gemini-3.8-flash with automatic fallback to gemini-3.5-flash-lite).
 */
class GeminiChatService {

    @Volatile
    private var preferredModel: String = PRIMARY_MODEL

    private val _activeModelName = MutableStateFlow(PRIMARY_MODEL)
    val activeModelName: StateFlow<String> = _activeModelName.asStateFlow()

    private val chatModels = ConcurrentHashMap<String, GenerativeModel>()
    private val commandModels = ConcurrentHashMap<String, GenerativeModel>()
    private val screenModels = ConcurrentHashMap<String, GenerativeModel>()

    private val systemPrompt = """
        Du bist aaZar (ausgesprochen „asa“), ein hilfreicher, präziser persönlicher Android-Handyassistent.
        Antworte standardmäßig auf Deutsch, freundlich, klar und kompakt.
        Wichtige Sicherheitsregel: Führe niemals sensible Aktionen (Nachrichten senden, Käufe/Zahlungen, Daten löschen, wichtige Systemeinstellungen ändern, Sicherheitsdialoge bestätigen) stillschweigend aus – markiere sie immer als bestätigungspflichtig.
    """.trimIndent()

    private val commandSchema = Schema.obj(
        properties = mapOf(
            "assistantReply" to Schema.string(description = "Kompakte, hilfreiche deutsche Antwort für den Nutzer"),
            "actionType" to Schema.enumeration(
                values = listOf(
                    "ANSWER_ONLY",
                    "OPEN_APP",
                    "CLICK_TEXT",
                    "TAP_COORDINATES",
                    "MOVE_DOT_TO",
                    "HIGHLIGHT_TEXT",
                    "INSERT_TEXT",
                    "PROJECT_IMAGE",
                    "PROJECT_TEXT",
                    "CLEAR_PROJECTION",
                    "READ_SCREEN_TEXT",
                    "HOP_ON_SCREEN",
                    "READ_NOTIFICATIONS",
                    "SHOW_STATISTICS",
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
                description = "App-Name (OPEN_APP), Button/ID (CLICK_TEXT), Zielposition/Element (MOVE_DOT_TO z.B. 'oben rechts' oder '50,80' oder '#3'), Suchtext (HIGHLIGHT_TEXT), Bild-URL/Suchbegriff (PROJECT_IMAGE), Notiztext (PROJECT_TEXT), oder einzufügender Text (INSERT_TEXT)",
                nullable = true
            ),
            "secondaryTarget" to Schema.string(
                description = "Optionaler Zielkasten/-feldname oder #ID für INSERT_TEXT (z.B. 'Suchfeld' oder '#2')",
                nullable = true
            ),
            "isSensitive" to Schema.boolean(
                description = "True bei Nachrichten absenden, Käufen, Löschen, Passwörtern, kritischen Einstellungen oder Sicherheitsdialogen"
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
        optionalProperties = listOf("target", "secondaryTarget", "sensitivityReason")
    )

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

    fun setPreferredModel(modelName: String) {
        val valid = if (modelName in SUPPORTED_FREE_MODELS) modelName else PRIMARY_MODEL
        preferredModel = valid
        _activeModelName.value = valid
    }

    private fun getChatModel(modelName: String): GenerativeModel {
        return chatModels.getOrPut(modelName) {
            Firebase.ai.generativeModel(
                modelName = modelName,
                systemInstruction = content { text(systemPrompt) }
            )
        }
    }

    private fun getCommandModel(modelName: String): GenerativeModel {
        return commandModels.getOrPut(modelName) {
            Firebase.ai.generativeModel(
                modelName = modelName,
                generationConfig = generationConfig {
                    responseMimeType = "application/json"
                    responseSchema = commandSchema
                },
                systemInstruction = content {
                    text(
                        "$systemPrompt\nOrdne Nutzerbefehle genau einem actionType zu:\n" +
                            "- OPEN_APP: Wenn der Nutzer eine App öffnen will (target = App-Name).\n" +
                            "- CLICK_TEXT: Wenn der Nutzer auf einen Button/Element drücken will (target = Button-Text oder #ID).\n" +
                            "- TAP_COORDINATES: Wenn ein Button nur eine Position hat (target = 'xPct,yPct', z. B. '85,90').\n" +
                            "- MOVE_DOT_TO: Wenn der schwebende Punkt direkt zu einer Position auf dem Bildschirm (z. B. 'oben rechts', 'mitte', 'unten links', '30,75') oder einem Element (#ID / Name) gehen soll, OHNE zu springen.\n" +
                            "- HIGHLIGHT_TEXT: Wenn der Nutzer etwas auf dem Bildschirm farbig markieren/hervorheben will (target = Suchtext, #ID oder 'Suchfeld').\n" +
                            "- INSERT_TEXT: Wenn der Nutzer Text in ein Eingabefeld / einen Kasten einfügen oder schreiben will (target = einzufügender Text, secondaryTarget = optionaler Feldname oder #ID).\n" +
                            "- PROJECT_IMAGE: Wenn der Nutzer ein Bild aus dem Internet auf den Bildschirm projizieren/anzeigen will (target = klarer Bild-Suchbegriff wie 'Katze' oder direkte HTTPS-URL).\n" +
                            "- PROJECT_TEXT: Wenn der Nutzer eine Text-Notiz/Info dauerhaft auf den Bildschirm projizieren will (target = anzuzeigender Text).\n" +
                            "- CLEAR_PROJECTION: Wenn das projizierte Bild/Fenster wieder ausgeblendet werden soll.\n" +
                            "- READ_SCREEN_TEXT: Wenn der Nutzer den gesamten Text auf dem Bildschirm auslesen/vorlesen lassen will.\n" +
                            "- HOP_ON_SCREEN: NUR wenn der Nutzer ausdrücklich sagt, dass der Punkt herumspringen/hüpfen soll.\n" +
                            "- READ_NOTIFICATIONS: Wenn der Nutzer Benachrichtigungen checken will.\n" +
                            "- SHOW_STATISTICS: Wenn der Nutzer App-/Nutzungsstatistiken sehen will.\n" +
                            "- SCROLL_DOWN / SCROLL_UP: Zum Scrollen oder Durchblättern.\n" +
                            "- Bei allgemeinen Fragen wähle ANSWER_ONLY."
                    )
                }
            )
        }
    }

    private fun getScreenModel(modelName: String): GenerativeModel {
        return screenModels.getOrPut(modelName) {
            Firebase.ai.generativeModel(
                modelName = modelName,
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
    }

    private fun orderedCandidates(): List<String> {
        val first = preferredModel
        val second = if (first == PRIMARY_MODEL) FALLBACK_MODEL else PRIMARY_MODEL
        return listOf(first, second).distinct()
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
        val candidates = orderedCandidates()
        var lastException: Exception? = null

        for ((index, modelName) in candidates.withIndex()) {
            val accumulated = StringBuilder()
            try {
                _activeModelName.value = modelName
                val chat = getChatModel(modelName).startChat(history = sdkHistory)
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
                return@flow
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat request timed out on $modelName", e)
                lastException = IllegalStateException("Zeitüberschreitung nach 45 Sekunden. Bitte erneut versuchen.")
                if (index == candidates.lastIndex) throw lastException
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini chat failed on $modelName", e)
                lastException = e
                val canFallback = index < candidates.lastIndex &&
                    accumulated.isEmpty() &&
                    isQuotaOrHighDemandError(e)
                if (!canFallback) {
                    throw e
                }
                Log.w(TAG, "Switching from $modelName to fallback model ${candidates[index + 1]}")
            }
        }

        throw lastException ?: IllegalStateException("Gemini-Anfrage fehlgeschlagen.")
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

        val (usedModel, rawJson) = executeWithModelFallback { modelName ->
            getCommandModel(modelName).generateContent(prompt).text
                ?: throw IllegalStateException("Gemini hat keine Antwort zurückgegeben.")
        }

        val json = JSONObject(rawJson)
        val reply = json.optString("assistantReply").ifBlank { "Befehl verarbeitet." }
        val actionType = json.optString("actionType", "ANSWER_ONLY")
        val target = json.optString("target").takeIf { it.isNotBlank() && it != "null" }
        val secondaryTarget = json.optString("secondaryTarget").takeIf { it.isNotBlank() && it != "null" }
        val isSensitiveFromModel = json.optBoolean("isSensitive", false)
        val sensitiveCategoryRaw = json.optString("sensitiveCategory", "NONE")
        val sensitivityReason = json.optString("sensitivityReason").takeIf { it.isNotBlank() && it != "null" }

        val proposedAction = mapCommandAction(
            actionType = actionType,
            target = target,
            secondaryTarget = secondaryTarget,
            commandText = commandText,
            sensitiveCategoryRaw = sensitiveCategoryRaw,
            reply = reply
        )

        val enforcedSensitive = isSensitiveFromModel ||
            proposedAction is AssistantAction.SensitiveActionDraft ||
            hasSensitiveKeyword(commandText, proposedAction)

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
            firebaseNotice = "Verbunden mit Gemini ($usedModel) über Firebase AI Logic & App Check."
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

        val (usedModel, rawJson) = executeWithModelFallback { modelName ->
            getScreenModel(modelName).generateContent(
                content {
                    if (scaledBitmap != null) {
                        image(scaledBitmap)
                    }
                    text(promptText)
                }
            ).text ?: throw IllegalStateException("Gemini hat keine Bildschirmanalyse zurückgegeben.")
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
            firebaseNotice = "Multimodale Analyse durch Gemini ($usedModel) über Firebase AI Logic."
        )
    }

    private suspend fun <T> executeWithModelFallback(block: suspend (String) -> T): Pair<String, T> {
        val candidates = orderedCandidates()
        var lastError: Exception? = null

        for ((index, modelName) in candidates.withIndex()) {
            try {
                _activeModelName.value = modelName
                val result = withTimeout(AI_TIMEOUT_MS) {
                    block(modelName)
                }
                return modelName to result
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini request timed out on $modelName", e)
                lastError = IllegalStateException("Gemini-Anfrage hat nach 45 Sekunden nicht geantwortet.")
                if (index == candidates.lastIndex) throw lastError
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini request failed on $modelName", e)
                lastError = e
                val canFallback = index < candidates.lastIndex && isQuotaOrHighDemandError(e)
                if (!canFallback) {
                    throw e
                }
                Log.w(TAG, "Switching from $modelName to fallback model ${candidates[index + 1]}")
            }
        }

        throw lastError ?: IllegalStateException("Gemini-Anfrage fehlgeschlagen.")
    }

    private fun isQuotaOrHighDemandError(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            val combined = "${current::class.java.simpleName} ${current.message.orEmpty()}"
                .lowercase(Locale.ROOT)
            if (listOf(
                    "quota",
                    "rate",
                    "429",
                    "exceeded",
                    "resource_exhausted",
                    "high demand",
                    "overloaded",
                    "503",
                    "unavailable",
                    "busy",
                    "try again later"
                ).any { combined.contains(it) }
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }

    private fun mapCommandAction(
        actionType: String,
        target: String?,
        secondaryTarget: String?,
        commandText: String,
        sensitiveCategoryRaw: String,
        reply: String
    ): AssistantAction {
        val multiScroll = commandText.lowercase(Locale.GERMAN).let {
            it.contains("durch") || it.contains("mehr") || it.contains("weiter")
        }
        return when (actionType) {
            "OPEN_APP" -> AssistantAction.OpenApp(target ?: commandText)
            "CLICK_TEXT" -> AssistantAction.ClickNodeByText(target ?: commandText)
            "TAP_COORDINATES" -> {
                val coords = parseCoordinateTarget(target)
                AssistantAction.TapCoordinates(coords.first, coords.second)
            }
            "MOVE_DOT_TO" -> {
                val rawTarget = target ?: commandText
                val parsed = parseCoordinateTargetOrNull(rawTarget)
                AssistantAction.MoveDotTo(
                    target = rawTarget,
                    xRatio = parsed?.first,
                    yRatio = parsed?.second
                )
            }
            "HIGHLIGHT_TEXT" -> AssistantAction.HighlightText(target ?: commandText)
            "INSERT_TEXT" -> AssistantAction.InsertTextIntoBox(
                textToInsert = target ?: "",
                targetBoxHint = secondaryTarget
            )
            "PROJECT_IMAGE" -> AssistantAction.ProjectOnScreen(
                queryOrUrl = target ?: commandText,
                isTextOnly = false
            )
            "PROJECT_TEXT" -> AssistantAction.ProjectOnScreen(
                queryOrUrl = target ?: commandText,
                isTextOnly = true
            )
            "CLEAR_PROJECTION" -> AssistantAction.ClearProjection
            "READ_SCREEN_TEXT" -> AssistantAction.ReadScreenText(question = commandText)
            "HOP_ON_SCREEN" -> AssistantAction.HopOnScreen(hops = 6)
            "READ_NOTIFICATIONS" -> AssistantAction.ReadNotifications
            "SHOW_STATISTICS" -> AssistantAction.ShowStatistics
            "SCROLL_DOWN" -> AssistantAction.Scroll(forward = true, steps = if (multiScroll) 3 else 1)
            "SCROLL_UP" -> AssistantAction.Scroll(forward = false, steps = if (multiScroll) 3 else 1)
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

    private fun parseCoordinateTarget(target: String?): Pair<Float, Float> {
        return parseCoordinateTargetOrNull(target) ?: (0.5f to 0.5f)
    }

    private fun parseCoordinateTargetOrNull(target: String?): Pair<Float, Float>? {
        val cleaned = target.orEmpty().trim()
        if (cleaned.startsWith("#")) return null
        val parts = cleaned.split(',', ';', ' ')
            .mapNotNull { it.trim().removeSuffix("%").toFloatOrNull() }
        if (parts.size >= 2) {
            val x = if (parts[0] > 1f) parts[0] / 100f else parts[0]
            val y = if (parts[1] > 1f) parts[1] / 100f else parts[1]
            return x.coerceIn(0.05f, 0.95f) to y.coerceIn(0.05f, 0.95f)
        }
        return null
    }

    private fun hasSensitiveKeyword(text: String, proposed: AssistantAction): Boolean {
        val lower = text.lowercase(Locale.GERMAN)
        if (lower.contains("benachrichtigung") && !lower.contains("sende") && !lower.contains("schick")) {
            return false
        }
        if (proposed is AssistantAction.InsertTextIntoBox &&
            !listOf("passwort", "pin", "sende", "schick", "kauf", "bezahl", "überweis").any { lower.contains(it) }
        ) {
            return false
        }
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
        const val PRIMARY_MODEL = "gemini-3.8-flash"
        const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        const val MODEL_NAME = PRIMARY_MODEL
        val SUPPORTED_FREE_MODELS = listOf(PRIMARY_MODEL, FALLBACK_MODEL)
    }
}
