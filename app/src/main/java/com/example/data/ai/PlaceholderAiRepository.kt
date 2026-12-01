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

    override fun streamChat(
        history: List<ChatTurn>,
        userMessage: String,
        userContext: AiUserContext
    ): Flow<String> = flow {
        delay(120)
        val greetingPrefix = if (userContext.userDisplayName.isNotBlank()) {
            "Hey ${userContext.userDisplayName}! "
        } else ""
        val memoryHint = if (userContext.memories.isNotEmpty()) {
            " (${userContext.memories.size} gespeicherte Erinnerungen aktiv)"
        } else ""
        emit("[Vorschau-Antwort] $greetingPrefix$userMessage$memoryHint")
    }

    override suspend fun interpretCommand(
        commandText: String,
        activeScreenSummary: String?,
        userContext: AiUserContext
    ): AiInterpretationResult {
        delay(180)
        val trimmed = commandText.trim()
        val normalized = trimmed.lowercase(Locale.GERMAN)
            .removePrefix("aazar")
            .removePrefix("asa")
            .trim(',', ':', ' ')

        // 1. Sensitive action guardrails (NEVER auto-executed without explicit user confirmation)
        detectSensitiveAction(normalized, trimmed)?.let { sensitive ->
            return sensitive
        }

        // 2. Save memory explicitly ("merk dir ...", "vergiss nicht ...")
        if (normalized.startsWith("merk dir ") || normalized.startsWith("merke dir ") ||
            normalized.startsWith("speicher dir ") || normalized.startsWith("vergiss nicht ")
        ) {
            val fact = trimmed
                .replaceFirst(Regex("^(?:[aA]a[zZ]ar[,:]?\\s*|[aA]sa[,:]?\\s*)?"), "")
                .replaceFirst(Regex("(?i)^(?:merk(?:e)?\\s+dir|speicher(?:e)?\\s+dir|vergiss\\s+nicht)[,:]?\\s*(?:dass\\s+)?"), "")
                .trim()
                .ifBlank { trimmed }
            val category = if (normalized.contains("mag ") || normalized.contains("lieblings")) "VORLIEBE" else "FAKT"
            return AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Alles klar, das habe ich mir dauerhaft gemerkt: „$fact“.",
                proposedAction = AssistantAction.SaveMemory(content = fact, category = category),
                isSensitive = false,
                thoughtSummary = "Der Nutzer möchte eine persönliche Information langfristig speichern.",
                rememberedFact = fact,
                rememberedCategory = category,
                isPlaceholder = true
            )
        }

        // 3. Flashlight
        if (normalized.contains("taschenlampe") || normalized.contains("licht an") || normalized.contains("licht aus") ||
            normalized.contains("mach mal hell")
        ) {
            val enable = when {
                Regex("\\b(?:aus|weg)\\b").containsMatchIn(normalized) -> false
                Regex("\\b(?:an|ein|hell)\\b").containsMatchIn(normalized) -> true
                else -> null
            }
            val label = when (enable) {
                true -> "Ich schalte die Taschenlampe ein."
                false -> "Ich schalte die Taschenlampe wieder aus."
                null -> "Ich schalte die Taschenlampe um."
            }
            return AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = label,
                proposedAction = AssistantAction.ToggleFlashlight(enable = enable),
                isSensitive = false,
                thoughtSummary = "Kamera-LED/Taschenlampe soll direkt auf Hardware-Ebene geschaltet werden.",
                isPlaceholder = true
            )
        }

        // 4. Device Health
        if (Regex("\\b(?:akku|akkustand|batterie|speicher|speicherplatz|arbeitsspeicher|gerätestatus|systemstatus|ram)\\b")
                .containsMatchIn(normalized)
        ) {
            return AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Ich prüfe Akku, Arbeitsspeicher, Speicherplatz und Netzstatus deines Geräts.",
                proposedAction = AssistantAction.ShowDeviceHealth,
                isSensitive = false,
                thoughtSummary = "Der Nutzer fragt implizit oder explizit nach Hardware- und Systemwerten.",
                isPlaceholder = true
            )
        }

        // 5. Volume & Media Control
        if (normalized.contains("lauter") || normalized.contains("leiser") || normalized.contains("stumm") ||
            normalized.contains("lautlos") || normalized.contains("ton aus") || normalized.contains("maximale lautstärke")
        ) {
            val mode = when {
                normalized.contains("stumm") || normalized.contains("lautlos") || normalized.contains("ton aus") -> "MUTE"
                normalized.contains("maxim") || normalized.contains("ganz laut") -> "MAX"
                normalized.contains("leiser") -> "DOWN"
                else -> "UP"
            }
            return AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Ich passe die Medienlautstärke entsprechend an ($mode).",
                proposedAction = AssistantAction.AdjustVolume(mode),
                isSensitive = false,
                thoughtSummary = "AudioManager-Steuerung für Medienlautstärke erkannt.",
                isPlaceholder = true
            )
        }

        if (normalized.contains("nächster song") || normalized.contains("nächstes lied") || normalized.contains("skip") ||
            normalized.contains("vorheriger song") || normalized.contains("musik paus") || normalized.contains("musik weiter") ||
            normalized.contains("wiedergabe paus")
        ) {
            val cmd = when {
                normalized.contains("nächst") || normalized.contains("skip") -> "NEXT"
                normalized.contains("vorher") || normalized.contains("zurück") -> "PREVIOUS"
                else -> "PLAY_PAUSE"
            }
            return AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Ich steuere die aktuelle Medienwiedergabe ($cmd).",
                proposedAction = AssistantAction.MediaControl(cmd),
                isSensitive = false,
                thoughtSummary = "Medientaste für laufenden Player erkannt.",
                isPlaceholder = true
            )
        }

        // 6. Timer & Alarm
        if (normalized.contains("timer") || normalized.contains("countdown")) {
            val minutes = Regex("(\\d+)\\s*(?:min|minute|minuten)").find(normalized)?.groupValues?.get(1)?.toIntOrNull()
            val seconds = Regex("(\\d+)\\s*(?:sek|sekunde|sekunden)").find(normalized)?.groupValues?.get(1)?.toIntOrNull()
            val totalSeconds = when {
                minutes != null -> minutes * 60
                seconds != null -> seconds
                else -> 60
            }
            return AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Ich stelle einen Timer auf $totalSeconds Sekunden.",
                proposedAction = AssistantAction.SetTimer(totalSeconds, "aaZar Timer"),
                isSensitive = false,
                thoughtSummary = "Timer-Dauer aus Sprache extrahiert ($totalSeconds Sekunden).",
                isPlaceholder = true
            )
        }

        if (normalized.contains("wecker")) {
            val timeMatch = Regex("(\\d{1,2})[:.](\\d{2})").find(normalized)
            val hourOnly = Regex("(\\d{1,2})\\s*uhr").find(normalized)
            val hour = timeMatch?.groupValues?.get(1)?.toIntOrNull()
                ?: hourOnly?.groupValues?.get(1)?.toIntOrNull() ?: 7
            val minute = timeMatch?.groupValues?.get(2)?.toIntOrNull() ?: 0
            return AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = String.format("Ich richte den Wecker für %02d:%02d Uhr ein.", hour.coerceIn(0, 23), minute.coerceIn(0, 59)),
                proposedAction = AssistantAction.SetAlarm(hour.coerceIn(0, 23), minute.coerceIn(0, 59), "aaZar Wecker"),
                isSensitive = false,
                thoughtSummary = "Uhrzeit für Android-Wecker erkannt.",
                isPlaceholder = true
            )
        }

        // 7. Calendar & Clipboard & Safe Dial
        if (normalized.contains("termin") || normalized.contains("kalender")) {
            val title = trimmed
                .replaceFirst(Regex("(?i)^(?:erstelle?|trag(?:e)?|mach)\\s+(?:einen?\\s+)?(?:termin|kalendereintrag)\\s*"), "")
                .trim()
                .ifBlank { "Neuer Termin" }
            return AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Ich bereite den Kalendereintrag „$title“ vor.",
                proposedAction = AssistantAction.CreateCalendarEvent(title = title, minutesFromNow = 60),
                isSensitive = false,
                thoughtSummary = "Kalendereintrag wird über CalendarContract geöffnet.",
                isPlaceholder = true
            )
        }

        if (normalized.contains("zwischenablage") || normalized.startsWith("kopier")) {
            val copyText = trimmed
                .replaceFirst(Regex("(?i)^(?:kopiere?|pack(?:e)?)\\s+"), "")
                .replace(Regex("(?i)\\s+(?:in\\s+die\\s+zwischenablage)$"), "")
                .trim()
                .ifBlank { trimmed }
            return AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Ich habe „$copyText“ in deine Zwischenablage kopiert.",
                proposedAction = AssistantAction.CopyToClipboard(copyText),
                isSensitive = false,
                thoughtSummary = "Text soll direkt per ClipboardManager kopiert werden.",
                isPlaceholder = true
            )
        }

        if (normalized.startsWith("wähle ") || normalized.startsWith("ruf an ")) {
            val number = trimmed.replace(Regex("[^0-9+*#]"), "")
            if (number.length >= 3) {
                return AiInterpretationResult(
                    recognizedCommand = trimmed,
                    assistantReply = "Ich gebe die Nummer $number in das Wählfeld ein (ohne direkt anzurufen).",
                    proposedAction = AssistantAction.PrepareDial(number),
                    isSensitive = false,
                    thoughtSummary = "Sichere ACTION_DIAL-Vorbereitung der Telefonnummer.",
                    isPlaceholder = true
                )
            }
        }

        // 8. Web / YouTube / Maps / Spotify / Play Store Search
        if (normalized.contains("youtube") && (normalized.contains("such") || normalized.contains("spiel") || normalized.contains("zeig"))) {
            val q = trimmed
                .replaceFirst(Regex("(?i).*(?:youtube|such(?:e)?\\s+(?:auf\\s+youtube\\s+)?nach|spiel(?:e)?)\\s+"), "")
                .trim().ifBlank { trimmed }
            return AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Ich suche auf YouTube nach „$q“.",
                proposedAction = AssistantAction.OpenWebSearch(q, "YOUTUBE"),
                isSensitive = false,
                thoughtSummary = "YouTube-Suche direkt über App/Web-Intent gestartet.",
                isPlaceholder = true
            )
        }

        if (normalized.contains("maps") || normalized.contains("navigier") || normalized.contains("route zu")) {
            val q = trimmed
                .replaceFirst(Regex("(?i).*(?:maps|navigier(?:e)?\\s+(?:zu|nach)|route\\s+(?:zu|nach)|such(?:e)?\\s+(?:auf\\s+maps)?)\\s+"), "")
                .trim().ifBlank { trimmed }
            return AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Ich öffne Google Maps für „$q“.",
                proposedAction = AssistantAction.OpenWebSearch(q, "MAPS"),
                isSensitive = false,
                thoughtSummary = "Karten- bzw. Routensuche erkannt.",
                isPlaceholder = true
            )
        }

        if (normalized.startsWith("google ") || normalized.startsWith("such nach ") || normalized.startsWith("suche nach ")) {
            val q = trimmed
                .replaceFirst(Regex("(?i)^(?:google|such(?:e)?\\s+nach)\\s+"), "")
                .trim().ifBlank { trimmed }
            return AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Ich suche im Web nach „$q“.",
                proposedAction = AssistantAction.OpenWebSearch(q, "WEB"),
                isSensitive = false,
                thoughtSummary = "Direkte Websuche wird geöffnet.",
                isPlaceholder = true
            )
        }

        // 9. Clear screen projection
        if ((normalized.contains("projektion") || normalized.contains("projizierte")) &&
            (normalized.contains("schließ") || normalized.contains("entfern") ||
                normalized.contains("ausblend") || normalized.contains("weg"))
        ) {
            return AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Ich blende die Projektion wieder aus.",
                proposedAction = AssistantAction.ClearProjection,
                isSensitive = false,
                isPlaceholder = true
            )
        }

        // 10. Project image or note onto screen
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
                    "Ich projiziere deinen Text direkt auf den Bildschirm."
                } else {
                    "Ich suche nach „$query“ im Netz und projiziere das Bild auf deinen Bildschirm."
                },
                proposedAction = AssistantAction.ProjectOnScreen(queryOrUrl = query, isTextOnly = isTextNote),
                isSensitive = false,
                isPlaceholder = true
            )
        }

        // 11. Insert text into box / field
        parseInsertTextCommand(trimmed, normalized)?.let { insertAction ->
            return AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Ich füge „${insertAction.textToInsert}“ direkt in das Eingabefeld ein.",
                proposedAction = insertAction,
                isSensitive = false,
                isPlaceholder = true
            )
        }

        // 12. Direct straight-line movement on screen (NO hopping)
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
                assistantReply = "Ich bewege mich direkt zu „$target“ (ohne herumzuspringen).",
                proposedAction = AssistantAction.MoveDotTo(target = target),
                isSensitive = false,
                isPlaceholder = true
            )
        }

        // 13. Long press & Safe Android navigation / gesture commands
        return when {
            normalized.contains("lange drück") || normalized.contains("gedrückt halt") -> {
                val target = trimmed
                    .replaceFirst(Regex("(?i)^.*?(?:auf|element)\\s+"), "")
                    .replace(Regex("(?i)\\s*(?:lange\\s+drücken|gedrückt\\s+halten)$"), "")
                    .trim()
                    .ifBlank { trimmed }
                AiInterpretationResult(
                    recognizedCommand = trimmed,
                    assistantReply = "Ich halte „$target“ auf dem Bildschirm gedrückt.",
                    proposedAction = AssistantAction.LongPressTarget(target),
                    isSensitive = false,
                    isPlaceholder = true
                )
            }

            normalized.contains("zurück") || normalized == "back" -> AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Ich navigiere über die Bedienungshilfe einen Schritt zurück.",
                proposedAction = AssistantAction.NavigateBack,
                isSensitive = false,
                isPlaceholder = true
            )

            normalized.contains("startbildschirm") || normalized.contains("home") -> AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Ich wechsle zum Startbildschirm.",
                proposedAction = AssistantAction.NavigateHome,
                isSensitive = false,
                isPlaceholder = true
            )

            normalized.contains("letzte apps") || normalized.contains("verlauf öffnen") || normalized.contains("recents") -> AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Ich öffne die Übersicht der zuletzt genutzten Apps.",
                proposedAction = AssistantAction.NavigateRecents,
                isSensitive = false,
                isPlaceholder = true
            )

            normalized.contains("benachrichtigung") || normalized.contains("mitteilung") -> AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Ich prüfe deine aktuellen Benachrichtigungen.",
                proposedAction = AssistantAction.ReadNotifications,
                isSensitive = false,
                isPlaceholder = true
            )

            normalized.contains("statistik") || normalized.contains("bildschirmzeit") || normalized.contains("nutzungszeit") -> AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Ich zeige deine App- und Nutzungsstatistiken.",
                proposedAction = AssistantAction.ShowStatistics,
                isSensitive = false,
                isPlaceholder = true
            )

            normalized.contains("spring") || normalized.contains("hüpf") || normalized.contains("herumspring") -> AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Der blaue Punkt springt über den Bildschirm.",
                proposedAction = AssistantAction.HopOnScreen(hops = 6),
                isSensitive = false,
                isPlaceholder = true
            )

            normalized.contains("markier") || normalized.contains("heb") -> {
                val target = trimmed
                    .replaceFirst(Regex("^(?:[aA]a[zZ]ar[,:]?\\s*|[aA]sa[,:]?\\s*)?(?:[mM]arkier[e]?|[hH]eb[e]?)\\s+"), "")
                    .replace(Regex("\\s+hervor$"), "")
                    .trim()
                    .ifBlank { "Einstellungen" }
                AiInterpretationResult(
                    recognizedCommand = trimmed,
                    assistantReply = "Ich markiere „$target“ auf dem Bildschirm.",
                    proposedAction = AssistantAction.HighlightText(target),
                    isSensitive = false,
                    isPlaceholder = true
                )
            }

            normalized.contains("scroll") && (normalized.contains("hoch") || normalized.contains("oben")) -> AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Ich scrolle auf dem aktuellen Bildschirm nach oben.",
                proposedAction = AssistantAction.Scroll(
                    forward = false,
                    steps = if (normalized.contains("durch")) 3 else 1
                ),
                isSensitive = false,
                isPlaceholder = true
            )

            normalized.contains("scroll") -> AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Ich scrolle auf dem aktuellen Bildschirm nach unten.",
                proposedAction = AssistantAction.Scroll(
                    forward = true,
                    steps = if (normalized.contains("durch")) 3 else 1
                ),
                isSensitive = false,
                isPlaceholder = true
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
                    assistantReply = "Ich führe eine Wischgeste nach ${direction.germanLabel.lowercase(Locale.GERMAN)} aus.",
                    proposedAction = AssistantAction.Swipe(direction),
                    isSensitive = false,
                    isPlaceholder = true
                )
            }

            normalized.startsWith("öffne ") || normalized.startsWith("starte ") -> {
                val appQuery = trimmed
                    .replaceFirst(Regex("^(?:[aA]a[zZ]ar[,:]?\\s*|[aA]sa[,:]?\\s*)?(?:[öÖ]ffne|[sS]tarte)\\s+"), "")
                    .trim()
                    .ifBlank { "Einstellungen" }
                AiInterpretationResult(
                    recognizedCommand = trimmed,
                    assistantReply = "Ich öffne die App „$appQuery“.",
                    proposedAction = AssistantAction.OpenApp(appQuery),
                    isSensitive = false,
                    isPlaceholder = true
                )
            }

            normalized.contains("lies") || normalized.contains("text auslesen") || normalized.contains("bildschirm vorlesen") ||
                (normalized.contains("was steht") && normalized.contains("bildschirm")) -> AiInterpretationResult(
                recognizedCommand = trimmed,
                assistantReply = "Ich lese den gesamten sichtbaren Text vom aktuellen Bildschirm aus.",
                proposedAction = AssistantAction.ReadScreenText(question = trimmed),
                isSensitive = false,
                isPlaceholder = true
            )

            normalized.startsWith("tippe auf ") || normalized.startsWith("klicke auf ") ||
                normalized.startsWith("klick ") || normalized.startsWith("drück") -> {
                val target = trimmed
                    .replaceFirst(Regex("^(?:[aA]a[zZ]ar[,:]?\\s*|[aA]sa[,:]?\\s*)?(?:[tT]ippe|[kK]licke?|[dD]rück[e]?)(?:\\s+[aA]uf)?\\s+"), "")
                    .trim()
                AiInterpretationResult(
                    recognizedCommand = trimmed,
                    assistantReply = "Ich suche auf dem aktiven Bildschirm nach „$target“ und drücke darauf.",
                    proposedAction = AssistantAction.ClickNodeByText(target),
                    isSensitive = false,
                    isPlaceholder = true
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
                        "Vorschau-Modus aktiv – nutze Befehle wie „Taschenlampe an“, „Timer 2 Minuten“, „Merk dir ...“ oder aktiviere Firebase AI Logic."
                    ),
                    isSensitive = false,
                    isPlaceholder = true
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
        userQuestion: String?,
        userContext: AiUserContext
    ): ScreenAnalysisResult {
        delay(200)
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
                sensitivityReason = reason,
                isPlaceholder = true
            )
        }
    }
}
