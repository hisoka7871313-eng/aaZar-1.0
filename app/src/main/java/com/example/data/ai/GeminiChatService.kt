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
import org.json.JSONException
import org.json.JSONObject
import java.util.Locale

private const val TAG = "GeminiChatService"
private const val AI_TIMEOUT_MS = 45_000L

data class ChatTurn(
    val isUser: Boolean,
    val text: String
)

/**
 * Dedicated Kotlin service for Gemini requests via Firebase AI Logic (no client API key needed).
 * Personalizes every request with long-term memories, tone preferences, live screen snapshots,
 * multi-step autonomous reasoning, and free-tier automatic model fallback.
 */
class GeminiChatService {

    @Volatile
    private var preferredModel: String = PRIMARY_MODEL

    private val _activeModelName = MutableStateFlow(PRIMARY_MODEL)
    val activeModelName: StateFlow<String> = _activeModelName.asStateFlow()

    private val stepSchema = Schema.obj(
        properties = mapOf(
            "actionType" to Schema.enumeration(
                values = listOf(
                    "OPEN_APP",
                    "WAIT",
                    "CLICK_TEXT",
                    "LONG_PRESS",
                    "INSERT_TEXT",
                    "COPY_TO_CLIPBOARD",
                    "SCROLL_DOWN",
                    "SCROLL_UP",
                    "OPEN_WEB_SEARCH",
                    "TOGGLE_FLASHLIGHT",
                    "ADJUST_VOLUME",
                    "MEDIA_CONTROL",
                    "SET_TIMER",
                    "SET_ALARM",
                    "CREATE_CALENDAR_EVENT",
                    "SAVE_MEMORY",
                    "HIGHLIGHT_TEXT",
                    "PROJECT_IMAGE",
                    "PROJECT_TEXT",
                    "NAVIGATE_BACK",
                    "NAVIGATE_HOME"
                ),
                description = "Einzelschritt innerhalb eines autonomen Mehrstufen-Plans"
            ),
            "target" to Schema.string(
                description = "Zielwert des Schritts (App-Name, Suchtext, einzufügender Text, Plattform-Query, Fakt etc.)",
                nullable = true
            ),
            "secondaryTarget" to Schema.string(
                description = "Optionaler Zusatzwert (z. B. Zielkasten bei INSERT_TEXT, Plattform WEB/YOUTUBE/MAPS/SPOTIFY/PLAYSTORE, Kategorie FAKT/VORLIEBE/AUFGABE/KONTEXT)",
                nullable = true
            ),
            "numericValue" to Schema.integer(
                description = "Optionale Zahl: Wartezeit in ms (WAIT), Sekunden (SET_TIMER), HHMM z.B. 730 für 07:30 (SET_ALARM), Minuten ab jetzt (CREATE_CALENDAR_EVENT)",
                nullable = true
            )
        ),
        optionalProperties = listOf("target", "secondaryTarget", "numericValue")
    )

    private val commandSchema = Schema.obj(
        properties = mapOf(
            "thoughtSummary" to Schema.string(
                description = "1–2 kurze deutsche Sätze darüber, was der Nutzer umgangssprachlich oder implizit eigentlich meint und warum dieser Plan sinnvoll ist"
            ),
            "assistantReply" to Schema.string(
                description = "Hilfreiche, natürliche, auf den Nutzer zugeschnittene deutsche Antwort"
            ),
            "actionType" to Schema.enumeration(
                values = listOf(
                    "ANSWER_ONLY",
                    "MULTI_STEP_PLAN",
                    "OPEN_APP",
                    "CLICK_TEXT",
                    "LONG_PRESS",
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
                    "SHOW_DEVICE_HEALTH",
                    "TOGGLE_FLASHLIGHT",
                    "ADJUST_VOLUME",
                    "MEDIA_CONTROL",
                    "SET_TIMER",
                    "SET_ALARM",
                    "CREATE_CALENDAR_EVENT",
                    "OPEN_WEB_SEARCH",
                    "COPY_TO_CLIPBOARD",
                    "PREPARE_DIAL",
                    "SAVE_MEMORY",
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
                description = "Erkannte Android-Aktion oder MULTI_STEP_PLAN bei zusammengesetzten Zielen"
            ),
            "target" to Schema.string(
                description = "Hauptziel je nach Aktion: App-Name, Button/#ID, Text zum Einfügen/Markieren/Kopieren, Suchbegriff, Nummer (PREPARE_DIAL), 'ON'/'OFF'/'TOGGLE' (FLASHLIGHT), 'UP'/'DOWN'/'MUTE'/'MAX' (VOLUME), 'PLAY_PAUSE'/'NEXT'/'PREVIOUS' (MEDIA), oder Erinnerungsfakt (SAVE_MEMORY)",
                nullable = true
            ),
            "secondaryTarget" to Schema.string(
                description = "Zusatzparameter: Zielkasten bei INSERT_TEXT, Plattform (WEB/YOUTUBE/MAPS/SPOTIFY/PLAYSTORE) bei OPEN_WEB_SEARCH, Label bei Timer/Wecker, oder Speicher-Kategorie",
                nullable = true
            ),
            "numericValue" to Schema.integer(
                description = "Optionale Ganzzahl: Sekunden für SET_TIMER, HHMM (z.B. 730 = 07:30) für SET_ALARM, Minuten ab jetzt für CREATE_CALENDAR_EVENT",
                nullable = true
            ),
            "rememberedFact" to Schema.string(
                description = "Wenn der Nutzer nebenbei eine dauerhaft wichtige Info über sich, Vorlieben, Kontakte, Namen oder Aufgaben verrät: kurzer merksamer Satz. Sonst null.",
                nullable = true
            ),
            "rememberedCategory" to Schema.enumeration(
                values = listOf("NONE", "FAKT", "VORLIEBE", "AUFGABE", "KONTEXT"),
                description = "Kategorie für rememberedFact oder NONE"
            ),
            "steps" to Schema.array(
                items = stepSchema,
                description = "Geordnete Liste von Teilschritten, falls actionType = MULTI_STEP_PLAN (z. B. OPEN_APP -> WAIT -> INSERT_TEXT)"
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
        optionalProperties = listOf(
            "target",
            "secondaryTarget",
            "numericValue",
            "rememberedFact",
            "steps",
            "sensitivityReason"
        )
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

    private fun buildBaseSystemPrompt(userContext: AiUserContext): String = buildString {
        appendLine("Du bist aaZar (ausgesprochen „asa“), ein hochintelligenter, vorausschauender, persönlicher Android-Handyassistent.")
        appendLine("Sprachstil: ${userContext.assistantTone.promptGuidance}")
        if (userContext.userDisplayName.isNotBlank()) {
            appendLine("Name des Nutzers: ${userContext.userDisplayName}.")
        }
        if (userContext.customInstructions.isNotBlank()) {
            appendLine("Persönliche Sonderwünsche des Nutzers: ${userContext.customInstructions}")
        }
        if (userContext.memories.isNotEmpty()) {
            appendLine("\nLANGZEIT-GEDÄCHTNIS (das weißt du dauerhaft über den Nutzer):")
            userContext.memories.take(25).forEach { mem ->
                val pinMark = if (mem.pinned) "[WICHTIG] " else ""
                appendLine("- $pinMark(${mem.resolvedCategory.germanTitle}) ${mem.content}")
            }
        }
        if (!userContext.deviceHealthSummary.isNullOrBlank()) {
            appendLine("\nAKTUELLER GERÄTEZUSTAND: ${userContext.deviceHealthSummary}")
        }
        if (!userContext.installedAppsHint.isNullOrBlank()) {
            appendLine("BEKANNTE APPS AUF DEM GERÄT: ${userContext.installedAppsHint}")
        }
        if (!userContext.activeNotificationsHint.isNullOrBlank()) {
            appendLine("AKTUELLE BENACHRICHTIGUNGEN: ${userContext.activeNotificationsHint}")
        }
        if (!userContext.activeScreenSummary.isNullOrBlank()) {
            appendLine("\nLIVE-BILDSCHIRMKONTEXT:\n${userContext.activeScreenSummary.take(2200)}")
        }
        appendLine(
            "\nWICHTIGE SICHERHEITSREGEL: Führe niemals sensible Aktionen (Nachrichten endgültig absenden, " +
                "Käufe/Zahlungen, Daten löschen, kritische Systemeinstellungen wie Flugmodus/WLAN ändern, " +
                "Sicherheitsdialoge bestätigen) stillschweigend aus – markiere sie immer als bestätigungspflichtig."
        )
    }.trim()

    private fun createChatModel(modelName: String, userContext: AiUserContext): GenerativeModel {
        val chatInstruction = buildBaseSystemPrompt(userContext) + "\n\n" +
            "Verstehe Umgangssprache, Slang, Abkürzungen und auch leicht fehlerhafte Spracherkennung (z. B. Dialekt oder kleine Versprecher) sinngemäß.\n" +
            "Denke mit, erkenne implizite Absichten und gib konkrete, nützliche Antworten auf Deutsch.\n" +
            "Wenn dir ein Bildschirmbild mitgesendet wird, beziehe es direkt mit ein.\n" +
            "Wenn der Nutzer im Gespräch einen wichtigen neuen Fakt, eine Vorliebe oder eine Aufgabe über sich nennt, " +
            "hänge ganz am Ende deiner Antwort optional genau ein Tag an: [MERKE:FAKT|VORLIEBE|AUFGABE|KONTEXT:Kurzer Satz]."
        return Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = content { text(chatInstruction) }
        )
    }

    private fun createCommandModel(modelName: String, userContext: AiUserContext): GenerativeModel {
        val commandInstruction = buildBaseSystemPrompt(userContext) + "\n\n" +
            "DENKPROZESS & SPRACHVERSTÄNDNIS:\n" +
            "1. Analysiere in thoughtSummary (1–2 knappe Sätze), was der Nutzer mit Umgangssprache, unvollständigen Sätzen oder möglicher STT-Unschärfe wirklich will (z. B. 'mach mal hell hier' -> Taschenlampe anschalten; 'spieglein' oder 'akku check' -> Gerätestatus; 'yo mach wecker für halb 8' -> Wecker 07:30).\n" +
            "2. Wenn ein Ziel mehrere logische Schritte braucht (z. B. 'Öffne YouTube und such nach Lofi', 'Öffne Notizen und schreib Einkaufsliste rein', 'Merk dir X und öffne Y'), nutze actionType = MULTI_STEP_PLAN mit passenden steps (füge nach OPEN_APP einen WAIT-Schritt mit numericValue=900 ein!).\n" +
            "3. Erkenne neue persönliche Fakten/Vorlieben automatisch und trage sie in rememberedFact + rememberedCategory ein.\n" +
            "4. Verfügbare Einzel-Aktionen:\n" +
            "- OPEN_APP: App starten (target = App-Name).\n" +
            "- CLICK_TEXT / LONG_PRESS: Auf Button/Element tippen oder lange drücken (target = Text oder #ID).\n" +
            "- TAP_COORDINATES / MOVE_DOT_TO: Koordinate ('xPct,yPct') oder Zone ('oben rechts', '#ID').\n" +
            "- HIGHLIGHT_TEXT / INSERT_TEXT: Markieren oder in Kasten einfügen (secondaryTarget = Feldname/#ID).\n" +
            "- PROJECT_IMAGE / PROJECT_TEXT / CLEAR_PROJECTION: Auf Bildschirm projizieren oder ausblenden.\n" +
            "- READ_SCREEN_TEXT / READ_NOTIFICATIONS / SHOW_STATISTICS / SHOW_DEVICE_HEALTH: Auslesen/Prüfen.\n" +
            "- TOGGLE_FLASHLIGHT: target = 'ON', 'OFF' oder 'TOGGLE'.\n" +
            "- ADJUST_VOLUME: target = 'UP', 'DOWN', 'MUTE', 'UNMUTE' oder 'MAX'.\n" +
            "- MEDIA_CONTROL: target = 'PLAY_PAUSE', 'NEXT', 'PREVIOUS' oder 'STOP'.\n" +
            "- SET_TIMER: numericValue = Dauer in Sekunden, secondaryTarget = Label.\n" +
            "- SET_ALARM: numericValue = HHMM (z.B. 730 für 07:30, 1415 für 14:15), secondaryTarget = Label.\n" +
            "- CREATE_CALENDAR_EVENT: target = Titel, numericValue = Minuten ab jetzt.\n" +
            "- OPEN_WEB_SEARCH: target = Suchbegriff oder URL, secondaryTarget = 'WEB' | 'YOUTUBE' | 'MAPS' | 'SPOTIFY' | 'PLAYSTORE'.\n" +
            "- COPY_TO_CLIPBOARD: target = zu kopierender Text.\n" +
            "- PREPARE_DIAL: target = Telefonnummer (öffnet nur Wählfeld, ruft nicht ungefragt an).\n" +
            "- SAVE_MEMORY: target = zu merkender Fakt, secondaryTarget = 'FAKT'|'VORLIEBE'|'AUFGABE'|'KONTEXT'.\n" +
            "- SCROLL_DOWN / SCROLL_UP / SWIPE_* / NAVIGATE_* / HOP_ON_SCREEN / ANSWER_ONLY."
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = commandSchema
            },
            systemInstruction = content { text(commandInstruction) }
        )
    }

    private fun createScreenModel(modelName: String, userContext: AiUserContext): GenerativeModel {
        val screenInstruction = buildBaseSystemPrompt(userContext) + "\n\n" +
            "Analysiere den freigegebenen Bildschirmkontext (Screenshot + UI-Elemente). " +
            "Berücksichtige dabei auch die Erinnerungen des Nutzers und beantworte seine Frage präzise. " +
            "Schlage bis zu 4 konkrete nächste Bedienschritte vor und markiere riskante Aktionen mit isSensitive=true."
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = screenSchema
            },
            systemInstruction = content { text(screenInstruction) }
        )
    }

    private fun orderedCandidates(): List<String> {
        val first = preferredModel
        val second = if (first == PRIMARY_MODEL) FALLBACK_MODEL else PRIMARY_MODEL
        return listOf(first, second).distinct()
    }

    fun streamChat(
        history: List<ChatTurn>,
        userMessage: String,
        userContext: AiUserContext = AiUserContext()
    ): Flow<String> = flow {
        val effectiveHistory = if (history.isNotEmpty()) history else userContext.recentChatHistory
        val sdkHistory: List<Content> = effectiveHistory.takeLast(18).map { turn ->
            content(role = if (turn.isUser) "user" else "model") {
                text(turn.text)
            }
        }
        val scaledBitmap = userContext.liveScreenBitmap?.let { downscaleForInlineUpload(it) }
        val userContent = content(role = "user") {
            if (scaledBitmap != null) {
                image(scaledBitmap)
            }
            text(userMessage)
        }
        val candidates = orderedCandidates()
        var lastException: Exception? = null

        for ((index, modelName) in candidates.withIndex()) {
            val accumulated = StringBuilder()
            try {
                _activeModelName.value = modelName
                val chat = createChatModel(modelName, userContext).startChat(history = sdkHistory)
                withTimeout(AI_TIMEOUT_MS) {
                    chat.sendMessageStream(userContent).collect { chunk ->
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
                    throw translateGeminiError(e)
                }
                Log.w(TAG, "Switching from $modelName to fallback model ${candidates[index + 1]}")
            }
        }

        throw translateGeminiError(lastException ?: IllegalStateException("Gemini-Anfrage fehlgeschlagen."))
    }

    suspend fun interpretCommand(
        commandText: String,
        activeScreenSummary: String? = null,
        userContext: AiUserContext = AiUserContext(activeScreenSummary = activeScreenSummary)
    ): AiInterpretationResult {
        val mergedContext = if (userContext.activeScreenSummary.isNullOrBlank() && !activeScreenSummary.isNullOrBlank()) {
            userContext.copy(activeScreenSummary = activeScreenSummary)
        } else {
            userContext
        }

        val scaledBitmap = mergedContext.liveScreenBitmap?.let { downscaleForInlineUpload(it) }
        val prompt = buildString {
            if (mergedContext.recentChatHistory.isNotEmpty()) {
                appendLine("LETZTE GESPRÄCHSZÜGE (für Kontextbezüge wie 'mach das weiter', 'nochmal', 'darauf klicken'):")
                mergedContext.recentChatHistory.takeLast(6).forEach { turn ->
                    val roleLabel = if (turn.isUser) "Nutzer" else "aaZar"
                    appendLine("$roleLabel: ${turn.text.take(260)}")
                }
                appendLine()
            }
            append("Aktueller Nutzerbefehl: \"$commandText\"")
        }

        val (usedModel, rawJson) = executeWithModelFallback { modelName ->
            createCommandModel(modelName, mergedContext).generateContent(
                content {
                    if (scaledBitmap != null) {
                        image(scaledBitmap)
                    }
                    text(prompt)
                }
            ).text ?: throw IllegalStateException("Gemini hat keine Antwort zurückgegeben.")
        }

        val json = parseJsonObjectSafely(rawJson)
        val thoughtSummary = json.optString("thoughtSummary").takeIf { it.isNotBlank() && it != "null" }
        val reply = json.optString("assistantReply").ifBlank { "Befehl verarbeitet." }
        val actionType = json.optString("actionType", "ANSWER_ONLY")
        val target = json.optString("target").takeIf { it.isNotBlank() && it != "null" }
        val secondaryTarget = json.optString("secondaryTarget").takeIf { it.isNotBlank() && it != "null" }
        val numericValue = if (json.has("numericValue") && !json.isNull("numericValue")) {
            json.optInt("numericValue")
        } else null
        val rememberedFact = json.optString("rememberedFact").takeIf { it.isNotBlank() && it != "null" }
        val rememberedCategory = json.optString("rememberedCategory", "NONE")
            .takeIf { it.isNotBlank() && it != "NONE" && it != "null" }
        val isSensitiveFromModel = json.optBoolean("isSensitive", false)
        val sensitiveCategoryRaw = json.optString("sensitiveCategory", "NONE")
        val sensitivityReason = json.optString("sensitivityReason").takeIf { it.isNotBlank() && it != "null" }

        val proposedAction = if (actionType == "MULTI_STEP_PLAN") {
            val stepsArray = json.optJSONArray("steps")
            val parsedSteps = buildList {
                if (stepsArray != null) {
                    for (i in 0 until stepsArray.length()) {
                        val sObj = stepsArray.optJSONObject(i) ?: continue
                        val sType = sObj.optString("actionType", "ANSWER_ONLY")
                        val sTarget = sObj.optString("target").takeIf { it.isNotBlank() && it != "null" }
                        val sSecondary = sObj.optString("secondaryTarget").takeIf { it.isNotBlank() && it != "null" }
                        val sNum = if (sObj.has("numericValue") && !sObj.isNull("numericValue")) {
                            sObj.optInt("numericValue")
                        } else null
                        if (sType == "WAIT") {
                            add(AssistantAction.WaitMillis((sNum ?: 800).toLong().coerceIn(200L, 4000L)))
                        } else {
                            add(
                                mapCommandAction(
                                    actionType = sType,
                                    target = sTarget,
                                    secondaryTarget = sSecondary,
                                    numericValue = sNum,
                                    commandText = sTarget ?: commandText,
                                    sensitiveCategoryRaw = "NONE",
                                    reply = reply
                                )
                            )
                        }
                    }
                }
            }
            if (parsedSteps.size >= 2) {
                AssistantAction.MultiStepPlan(
                    planTitle = thoughtSummary?.take(48) ?: commandText.take(40),
                    steps = parsedSteps.take(6)
                )
            } else if (parsedSteps.size == 1) {
                parsedSteps.first()
            } else {
                AssistantAction.AnswerOnly(reply)
            }
        } else {
            mapCommandAction(
                actionType = actionType,
                target = target,
                secondaryTarget = secondaryTarget,
                numericValue = numericValue,
                commandText = commandText,
                sensitiveCategoryRaw = sensitiveCategoryRaw,
                reply = reply
            )
        }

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
            thoughtSummary = thoughtSummary,
            rememberedFact = rememberedFact,
            rememberedCategory = rememberedCategory,
            isPlaceholder = false,
            firebaseNotice = "Verbunden mit Gemini ($usedModel) über Firebase AI Logic & App Check."
        )
    }

    suspend fun analyzeScreenContext(
        screenshotBitmap: Bitmap?,
        uiTreeSummary: String?,
        userQuestion: String?,
        userContext: AiUserContext = AiUserContext()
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
            createScreenModel(modelName, userContext).generateContent(
                content {
                    if (scaledBitmap != null) {
                        image(scaledBitmap)
                    }
                    text(promptText)
                }
            ).text ?: throw IllegalStateException("Gemini hat keine Bildschirmanalyse zurückgegeben.")
        }

        val json = parseJsonObjectSafely(rawJson)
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
                    throw translateGeminiError(e)
                }
                Log.w(TAG, "Switching from $modelName to fallback model ${candidates[index + 1]}")
            }
        }

        throw translateGeminiError(lastError ?: IllegalStateException("Gemini-Anfrage fehlgeschlagen."))
    }

    private fun parseJsonObjectSafely(raw: String): JSONObject {
        return try {
            JSONObject(raw)
        } catch (e: JSONException) {
            val start = raw.indexOf('{')
            val end = raw.lastIndexOf('}')
            if (start >= 0 && end > start) {
                try {
                    JSONObject(raw.substring(start, end + 1))
                } catch (inner: JSONException) {
                    Log.e(TAG, "Malformed JSON from Gemini: ${raw.take(240)}", inner)
                    throw IllegalStateException("Gemini-Antwort hatte ein ungültiges Format. Bitte erneut versuchen.")
                }
            } else {
                Log.e(TAG, "Non-JSON response from Gemini: ${raw.take(240)}", e)
                throw IllegalStateException("Gemini-Antwort konnte nicht verarbeitet werden. Bitte erneut versuchen.")
            }
        }
    }

    private fun translateGeminiError(error: Exception): Exception {
        val raw = error.message.orEmpty()
        val lower = raw.lowercase(Locale.ROOT)
        val friendly = when {
            lower.contains("appcheck") || lower.contains("app check") || lower.contains("403") ->
                "Firebase App Check hat die Anfrage abgelehnt (${raw.take(120)})."
            lower.contains("unknownhost") || lower.contains("unable to resolve host") || lower.contains("network") ->
                "Keine stabile Internetverbindung zu Gemini."
            isQuotaOrHighDemandError(error) ->
                "Gemini-Gratislimit oder Serverauslastung vorübergehend erreicht. Bitte kurz warten."
            else -> return error
        }
        return IllegalStateException(friendly, error)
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
        numericValue: Int?,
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
            "LONG_PRESS" -> AssistantAction.LongPressTarget(target ?: commandText)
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
            "SHOW_DEVICE_HEALTH" -> AssistantAction.ShowDeviceHealth
            "TOGGLE_FLASHLIGHT" -> {
                val enable = when (target?.trim()?.uppercase(Locale.ROOT)) {
                    "ON", "AN", "TRUE", "EIN" -> true
                    "OFF", "AUS", "FALSE" -> false
                    else -> null
                }
                AssistantAction.ToggleFlashlight(enable = enable)
            }
            "ADJUST_VOLUME" -> AssistantAction.AdjustVolume(
                mode = target?.trim()?.uppercase(Locale.ROOT) ?: "UP"
            )
            "MEDIA_CONTROL" -> AssistantAction.MediaControl(
                command = target?.trim()?.uppercase(Locale.ROOT) ?: "PLAY_PAUSE"
            )
            "SET_TIMER" -> AssistantAction.SetTimer(
                durationSeconds = (numericValue ?: 60).coerceIn(1, 86400),
                timerLabel = secondaryTarget ?: target
            )
            "SET_ALARM" -> {
                val hhmm = numericValue ?: 700
                val h = (hhmm / 100).coerceIn(0, 23)
                val m = (hhmm % 100).coerceIn(0, 59)
                AssistantAction.SetAlarm(
                    hour = h,
                    minute = m,
                    alarmLabel = secondaryTarget ?: target
                )
            }
            "CREATE_CALENDAR_EVENT" -> AssistantAction.CreateCalendarEvent(
                title = target ?: commandText,
                minutesFromNow = numericValue
            )
            "OPEN_WEB_SEARCH" -> AssistantAction.OpenWebSearch(
                queryOrUrl = target ?: commandText,
                platform = secondaryTarget?.uppercase(Locale.ROOT) ?: "WEB"
            )
            "COPY_TO_CLIPBOARD" -> AssistantAction.CopyToClipboard(
                text = target ?: reply
            )
            "PREPARE_DIAL" -> AssistantAction.PrepareDial(
                phoneNumber = target ?: commandText
            )
            "SAVE_MEMORY" -> AssistantAction.SaveMemory(
                content = target ?: commandText,
                category = secondaryTarget?.uppercase(Locale.ROOT) ?: "FAKT"
            )
            "WAIT" -> AssistantAction.WaitMillis((numericValue ?: 800).toLong().coerceIn(200L, 4000L))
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
        if (proposed is AssistantAction.ToggleFlashlight ||
            proposed is AssistantAction.AdjustVolume ||
            proposed is AssistantAction.MediaControl ||
            proposed is AssistantAction.SetTimer ||
            proposed is AssistantAction.SetAlarm ||
            proposed is AssistantAction.CreateCalendarEvent ||
            proposed is AssistantAction.OpenWebSearch ||
            proposed is AssistantAction.CopyToClipboard ||
            proposed is AssistantAction.ShowDeviceHealth ||
            proposed is AssistantAction.SaveMemory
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

        private val MEMORY_TAG_REGEX = Regex("\\[MERKE:(FAKT|VORLIEBE|AUFGABE|KONTEXT):([^\\]]+)]\\s*$")

        /**
         * Strips an optional trailing [MERKE:CATEGORY:Fact] tag from streamed chat text.
         */
        fun extractMemoryTag(rawText: String): Pair<String, Pair<String, String>?> {
            val match = MEMORY_TAG_REGEX.find(rawText.trimEnd()) ?: return rawText to null
            val category = match.groupValues[1]
            val fact = match.groupValues[2].trim()
            val cleaned = rawText.substring(0, match.range.first).trimEnd()
            return if (fact.isNotBlank()) cleaned to (category to fact) else cleaned to null
        }
    }
}
