package com.example.data.ai

import android.graphics.Bitmap
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import java.util.Locale

class PlaceholderAiRepository : AiRepository {

    private val _connectionStatus = MutableStateFlow(
        AiConnectionStatus(isFirebaseProvisioned = false, isAppCheckActive = false)
    )
    override val connectionStatus: StateFlow<AiConnectionStatus> = _connectionStatus.asStateFlow()

    override fun setAppCheckActive(active: Boolean) {
        _connectionStatus.value = _connectionStatus.value.copy(isAppCheckActive = active)
    }

    override fun setPreferredModel(modelName: String) {
        _connectionStatus.value = _connectionStatus.value.copy(modelName = modelName)
    }

    override fun streamChat(history: List<ChatTurn>, userMessage: String): Flow<String> = flow {
        delay(120)
        emit("[Vorschau-Antwort] $userMessage")
    }

    override suspend fun interpretCommand(
        commandText: String,
        activeScreenSummary: String?
    ): AiInterpretationResult {
        delay(220)
        val trimmed = commandText.trim()
        val normalized = trimmed.lowercase(Locale.GERMAN)
            .removePrefix("aazar")
            .removePrefix("asa")
            .trim(',', ':', ' ')

        // 1. Sensitive action guardrails (NEVER auto-executed without explicit user confirmation)
        detectSensitiveAction(normalized, trimmed)?.let { sensitive ->
            return sensitive
        }

        // 2. Clear screen projection
        if ((normalized.contains("projektion") || normalized.contains("projizierte")) &&
            (normalized.contains("schließ") || normalized.contains("entfern") ||
                normalized.contains("ausblend") || normalized.contains("weg"))
        ) {
            return AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "[Vorschau-Antwort] Ich blende die Projektion wieder aus.",
                proposedAction = AssistantAction.ClearProjection,
                isSensitive = false
            )
        }

        // 3. Project image or note onto screen
        val hasImageWord = Regex("\\b(?:bild|bilder|foto|fotos)\\b").containsMatchIn(normalized)
        if (normalized.contains("projizier") ||
            (hasImageWord && (normalized.contains("bildschirm") || normalized.contains("netz") || normalized.contains("internet")))
        ) {
            val isTextNote = (normalized.contains("notiz") || normalized.contains("merksatz") || normalized.contains("text")) &&
                !hasImageWord && !normalized.contains("http")
            val query = trimmed
                .replaceFirst(Regex("^(?:[aA]a[zZ]ar[,:]?\\s*|[aA]sa[,:]?\\s*)?"), "")
                .replace(Regex("(?i)(?:projiziere?|zeig(?:e)?(?:\\s+mir)?|stelle)\\s+"), "")
                .replace(Regex("(?i)\\s+(?:auf\\s+(?:meinen|den|dem)\\s+bildschirm|aus\\s+dem\\s+(?:netz|internet))$"), "")
                .trim()
                .ifBlank { trimmed }
            return AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = if (isTextNote) {
                    "[Vorschau-Antwort] Ich projiziere deinen Text direkt auf den Bildschirm."
                } else {
                    "[Vorschau-Antwort] Ich suche nach „$query“ im Netz und projiziere das Bild auf deinen Bildschirm."
                },
                proposedAction = AssistantAction.ProjectOnScreen(queryOrUrl = query, isTextOnly = isTextNote),
                isSensitive = false
            )
        }

        // 4. Insert text into box / field
        parseInsertTextCommand(trimmed, normalized)?.let { insertAction ->
            return AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "[Vorschau-Antwort] Ich füge „${insertAction.textToInsert}“ direkt in das Eingabefeld ein.",
                proposedAction = insertAction,
                isSensitive = false
            )
        }

        // 5. Direct straight-line movement on screen (NO hopping)
        if ((normalized.startsWith("geh ") || normalized.startsWith("gehe ") ||
                normalized.startsWith("beweg") || normalized.startsWith("zeig auf ") ||
                normalized.contains("auf meinem bildschirm nach") || normalized.contains("auf dem bildschirm nach")) &&
            !normalized.contains("zurück") && !normalized.contains("startbildschirm") && !normalized.contains("home")
        ) {
            val target = trimmed
                .replaceFirst(Regex("^(?:[aA]a[zZ]ar[,:]?\\s*|[aA]sa[,:]?\\s*)?"), "")
                .replaceFirst(Regex("(?i)^(?:gehe?|bewege?\\s+dich|zeig)(?:\\s+(?:auf\\s+(?:meinem|dem|den)\\s+bildschirm))?\\s+(?:direkt\\s+)?(?:nach|zum|zur|zu|auf|in\\s+die|in\\s+den)?\\s*"), "")
                .trim()
                .ifBlank { "mitte" }
            return AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "[Vorschau-Antwort] Ich bewege mich direkt zu „$target“ (ohne herumzuspringen).",
                proposedAction = AssistantAction.MoveDotTo(target = target),
                isSensitive = false
            )
        }

        // 6. Safe Android navigation & gesture commands
        return when {
            normalized.contains("zurück") || normalized == "back" -> AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "[Vorschau-Antwort] Ich navigiere über die Bedienungshilfe einen Schritt zurück.",
                proposedAction = AssistantAction.NavigateBack,
                isSensitive = false
            )

            normalized.contains("startbildschirm") || normalized.contains("home") -> AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "[Vorschau-Antwort] Ich wechsle zum Startbildschirm.",
                proposedAction = AssistantAction.NavigateHome,
                isSensitive = false
            )

            normalized.contains("letzte apps") || normalized.contains("verlauf öffnen") || normalized.contains("recents") -> AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "[Vorschau-Antwort] Ich öffne die Übersicht der zuletzt genutzten Apps.",
                proposedAction = AssistantAction.NavigateRecents,
                isSensitive = false
            )

            normalized.contains("benachrichtigung") || normalized.contains("mitteilung") -> AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "[Vorschau-Antwort] Ich prüfe deine aktuellen Benachrichtigungen.",
                proposedAction = AssistantAction.ReadNotifications,
                isSensitive = false
            )

            normalized.contains("statistik") || normalized.contains("bildschirmzeit") || normalized.contains("nutzungszeit") -> AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "[Vorschau-Antwort] Ich zeige deine App- und Nutzungsstatistiken.",
                proposedAction = AssistantAction.ShowStatistics,
                isSensitive = false
            )

            normalized.contains("spring") || normalized.contains("hüpf") || normalized.contains("herumspring") -> AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "[Vorschau-Antwort] Der blaue Punkt springt über den Bildschirm.",
                proposedAction = AssistantAction.HopOnScreen(hops = 6),
                isSensitive = false
            )

            normalized.contains("markier") || normalized.contains("heb") -> {
                val target = trimmed
                    .replaceFirst(Regex("^(?:[aA]a[zZ]ar[,:]?\\s*|[aA]sa[,:]?\\s*)?(?:[mM]arkier[e]?|[hH]eb[e]?)\\s+"), "")
                    .replace(Regex("\\s+hervor$"), "")
                    .trim()
                    .ifBlank { "Einstellungen" }
                AiInterpretationResult(
                    recognizedCommand = trimmed,
                    assistantReply = "[Vorschau-Antwort] Ich markiere „$target“ auf dem Bildschirm.",
                    proposedAction = AssistantAction.HighlightText(target),
                    isSensitive = false
                )
            }

            normalized.contains("scroll") && (normalized.contains("hoch") || normalized.contains("oben")) -> AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "[Vorschau-Antwort] Ich scrolle auf dem aktuellen Bildschirm nach oben.",
                proposedAction = AssistantAction.Scroll(
                    forward = false,
                    steps = if (normalized.contains("durch")) 3 else 1
                ),
                isSensitive = false
            )

            normalized.contains("scroll") -> AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "[Vorschau-Antwort] Ich scrolle auf dem aktuellen Bildschirm nach unten.",
                proposedAction = AssistantAction.Scroll(
                    forward = true,
                    steps = if (normalized.contains("durch")) 3 else 1
                ),
                isSensitive = false
            )

            normalized.contains("wische") || normalized.contains("swipe") -> {
                val direction = when {
                    normalized.contains("links") -> SwipeDirection.LEFT
                    normalized.contains("rechts") -> SwipeDirection.RIGHT
                    normalized.contains("hoch") || normalized.contains("oben") -> SwipeDirection.UP
                    else -> SwipeDirection.DOWN
                }
                AiInterpretationResult(
                    recognizedCommand = trimmed,
                    assistantReply = "[Vorschau-Antwort] Ich führe eine Wischgeste nach ${direction.germanLabel.lowercase(Locale.GERMAN)} aus.",
                    proposedAction = AssistantAction.Swipe(direction),
                    isSensitive = false
                )
            }

            normalized.startsWith("öffne ") || normalized.startsWith("starte ") -> {
                val appQuery = trimmed
                    .replaceFirst(Regex("^(?:[aA]a[zZ]ar[,:]?\\s*|[aA]sa[,:]?\\s*)?(?:[öÖ]ffne|[sS]tarte)\\s+"), "")
                    .trim()
                    .ifBlank { "Einstellungen" }
                AiInterpretationResult(
                    recognizedCommand = trimmed,
                    assistantReply = "[Vorschau-Antwort] Ich versuche die unterstützte App „$appQuery“ zu öffnen.",
                    proposedAction = AssistantAction.OpenApp(appQuery),
                    isSensitive = false
                )
            }

            normalized.contains("lies") || normalized.contains("text auslesen") || normalized.contains("bildschirm vorlesen") ||
                (normalized.contains("was steht") && normalized.contains("bildschirm")) -> AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "[Vorschau-Antwort] Ich lese den gesamten sichtbaren Text vom aktuellen Bildschirm aus.",
                proposedAction = AssistantAction.ReadScreenText(question = trimmed),
                isSensitive = false
            )

            normalized.startsWith("tippe auf ") || normalized.startsWith("klicke auf ") ||
                normalized.startsWith("klick ") || normalized.startsWith("drück") -> {
                val target = trimmed
                    .replaceFirst(Regex("^(?:[aA]a[zZ]ar[,:]?\\s*|[aA]sa[,:]?\\s*)?(?:[tT]ippe|[kK]licke?|[dD]rück[e]?)(?:\\s+[aA]uf)?\\s+"), "")
                    .trim()
                AiInterpretationResult(
                    recognizedCommand = trimmed,
                    assistantReply = "[Vorschau-Antwort] Ich suche auf dem aktiven Bildschirm nach „$target“ und drücke darauf.",
                    proposedAction = AssistantAction.ClickNodeByText(target),
                    isSensitive = false
                )
            }

            else -> {
                val contextHint = if (!activeScreenSummary.isNullOrBlank()) {
                    " Aktiver Bildschirmkontext wurde berücksichtigt."
                } else ""
                AiInterpretationResult(
                    recognizedCommand = trimmed,
                    assistantReply = "[Vorschau-Antwort] Befehl „$trimmed“ verstanden.$contextHint " +
                        "Für freie KI-Dialoge und komplexe Planung mit Gemini wird Firebase AI Logic benötigt.",
                    proposedAction = AssistantAction.AnswerOnly(
                        "Vorschau-Modus aktiv – nutze Befehle wie „Geh nach oben rechts“, „Projiziere eine Katze“, „Füge Hallo in das Suchfeld ein“ oder aktiviere Firebase AI Logic."
                    ),
                    isSensitive = false
                )
            }
        }
    }

    private fun parseInsertTextCommand(trimmed: String, normalized: String): AssistantAction.InsertTextIntoBox? {
        val isBoxIntent = listOf("füg", "schreib", "gib", "trag", "tipp").any { normalized.contains(it) } &&
            listOf("kasten", "textkasten", "eingabefeld", "textfeld", "suchfeld", "suchleiste", "feld", "box", "einfüg", "ein").any {
                normalized.contains(it)
            }
        if (!isBoxIntent) return null

        val withoutPrefix = trimmed
            .replaceFirst(Regex("^(?:[aA]a[zZ]ar[,:]?\\s*|[aA]sa[,:]?\\s*)?"), "")
            .replaceFirst(Regex("(?i)^(?:füge?|schreibe?|gib|trage?|tippe?)\\s+"), "")
            .replace(Regex("(?i)\\s+ein$"), "")
            .trim()

        val splitMatch = Regex("(?i)\\s+(?:in\\s+(?:das|den|die)?|ins|in)\\s+(.+)$").find(withoutPrefix)
        val rawText = if (splitMatch != null) {
            withoutPrefix.substring(0, splitMatch.range.first).trim()
        } else {
            withoutPrefix
        }.removeSurrounding("\"")
            .removeSurrounding("'")
            .removeSurrounding("„", "“")
            .trim()

        if (rawText.isBlank()) return null
        val boxHint = splitMatch?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
        return AssistantAction.InsertTextIntoBox(
            textToInsert = rawText,
            targetBoxHint = boxHint
        )
    }

    override suspend fun analyzeScreenContext(
        screenshotBitmap: Bitmap?,
        uiTreeSummary: String?,
        userQuestion: String?
    ): ScreenAnalysisResult {
        delay(260)
        val hasBitmap = screenshotBitmap != null
        val dimensionsText = if (screenshotBitmap != null) {
            "${screenshotBitmap.width} × ${screenshotBitmap.height} px (nur im Arbeitsspeicher)"
        } else {
            "Kein Screenshot übergeben"
        }

        val visibleLabels = uiTreeSummary
            ?.lines()
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?.take(6)
            .orEmpty()

        val summary = buildString {
            append("[Vorschau-Analyse] ")
            if (hasBitmap) {
                append("Freigegebener Bildschirm erfasst ($dimensionsText). ")
            }
            if (visibleLabels.isNotEmpty()) {
                append("Erkannte UI-Elemente: ${visibleLabels.joinToString(", ")}. ")
            } else if (!hasBitmap) {
                append("Es liegen noch keine freigegebenen Bildschirmdaten vor. ")
            }
            if (!userQuestion.isNullOrBlank()) {
                append("Deine Frage: „$userQuestion“. ")
            }
            append("Für echtes multimodales Bildschirmverständnis über Gemini muss Firebase AI Logic aktiviert sein.")
        }

        val suggestions = buildList {
            visibleLabels.firstOrNull()?.let { firstLabel ->
                add(
                    ScreenSuggestion(
                        title = "Auf „$firstLabel“ tippen",
                        description = "Nutzt die Bedienungshilfe, um das sichtbare Element sicher anzutippen.",
                        action = AssistantAction.ClickNodeByText(firstLabel),
                        isSensitive = false
                    )
                )
            }
            add(
                ScreenSuggestion(
                    title = "Inhalt nach unten scrollen",
                    description = "Scrollt den aktuell sichtbaren Bereich weiter nach unten.",
                    action = AssistantAction.Scroll(forward = true),
                    isSensitive = false
                )
            )
            add(
                ScreenSuggestion(
                    title = "Einen Schritt zurück",
                    description = "Führt die sichere Systemaktion Zurück aus.",
                    action = AssistantAction.NavigateBack,
                    isSensitive = false
                )
            )
        }

        return ScreenAnalysisResult(
            contextSummary = summary,
            suggestions = suggestions,
            isPlaceholder = true
        )
    }

    private fun detectSensitiveAction(normalized: String, original: String): AiInterpretationResult? {
        val isBoxInsertWithoutSend = listOf(
            "in den kasten", "in das feld", "ins feld", "in das suchfeld", "ins suchfeld",
            "in die suchleiste", "in das eingabefeld", "in das textfeld", "in die box", "einfüg", "eintrag"
        ).any { normalized.contains(it) } &&
            !listOf("sende", "schick", "whatsapp", "sms", "abschicken").any { normalized.contains(it) }

        val match: Pair<SensitiveCategory, String>? = when {
            !isBoxInsertWithoutSend &&
                listOf("sende", "schick", "nachricht", "whatsapp", "sms", "mail", "schreib").any { normalized.contains(it) } &&
                !normalized.contains("benachrichtigung") ->
                SensitiveCategory.SEND_MESSAGE to "Das Versenden von Nachrichten erfordert aus Sicherheitsgründen deine ausdrückliche Freigabe."

            listOf("kauf", "bestell", "bezahl", "warenkorb", "überweis", "abo").any { normalized.contains(it) } ->
                SensitiveCategory.PURCHASE to "Käufe und Zahlungsaktionen werden von aaZar niemals ohne Bestätigung ausgeführt."

            listOf("lösch", "entfern", "deinstallier", "leere", "formatier").any {
                normalized.contains(it) && !normalized.contains("projektion")
            } -> SensitiveCategory.DELETE_DATA to "Das Löschen von Daten oder Apps ist unumkehrbar und erfordert eine Bestätigung."

            listOf("wlan", "bluetooth", "flugmodus", "passwort", "pin", "zurücksetzen", "berechtigung", "einstellung änder").any {
                normalized.contains(it)
            } -> SensitiveCategory.CRITICAL_SETTINGS to "Das Ändern wichtiger Systemeinstellungen muss ausdrücklich bestätigt werden."

            listOf("bestätig", "erlaub", "zustimm", "akzeptier", "sicherheitsdialog", "freigeben").any {
                normalized.contains(it)
            } -> SensitiveCategory.SECURITY_DIALOG to "Sicherheitsdialoge dürfen nicht automatisch bestätigt werden."

            else -> null
        }

        return match?.let { (category, reason) ->
            AiInterpretationResult(
                recognizedCommand = original,
                assistantReply = "[Vorschau-Antwort] Sensible Aktion erkannt (${category.germanTitle}). Bitte prüfe die Details und bestätige ausdrücklich.",
                proposedAction = AssistantAction.SensitiveActionDraft(
                    category = category,
                    summary = original
                ),
                isSensitive = true,
                sensitivityReason = reason
            )
        }
    }
}
