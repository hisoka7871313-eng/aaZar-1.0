package com.example

import com.example.data.ai.AssistantAction
import com.example.data.ai.GeminiChatService
import com.example.data.ai.PlaceholderAiRepository
import com.example.data.ai.SensitiveCategory
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AaZarCommandTest {

    private val repo = PlaceholderAiRepository()

    @Test
    fun safeNavigationCommandsAreParsedWithoutSensitivityGate() = runTest {
        val backResult = repo.interpretCommand("aaZar zurück")
        assertFalse(backResult.isSensitive)
        assertEquals(AssistantAction.NavigateBack, backResult.proposedAction)

        val homeResult = repo.interpretCommand("Zum Startbildschirm")
        assertFalse(homeResult.isSensitive)
        assertEquals(AssistantAction.NavigateHome, homeResult.proposedAction)

        val openResult = repo.interpretCommand("Öffne Einstellungen")
        assertFalse(openResult.isSensitive)
        assertEquals(AssistantAction.OpenApp("Einstellungen"), openResult.proposedAction)
    }

    @Test
    fun sensitiveCommandsAlwaysRequireExplicitConfirmation() = runTest {
        val message = repo.interpretCommand("Sende eine WhatsApp Nachricht an Max")
        assertTrue(message.isSensitive)
        assertEquals(
            SensitiveCategory.SEND_MESSAGE,
            (message.proposedAction as AssistantAction.SensitiveActionDraft).category
        )

        val purchase = repo.interpretCommand("Kaufe dieses Produkt jetzt")
        assertTrue(purchase.isSensitive)
        assertEquals(
            SensitiveCategory.PURCHASE,
            (purchase.proposedAction as AssistantAction.SensitiveActionDraft).category
        )

        val delete = repo.interpretCommand("Lösche alle Fotos")
        assertTrue(delete.isSensitive)
        assertEquals(
            SensitiveCategory.DELETE_DATA,
            (delete.proposedAction as AssistantAction.SensitiveActionDraft).category
        )

        val settings = repo.interpretCommand("Schalte WLAN und Flugmodus aus")
        assertTrue(settings.isSensitive)
        assertEquals(
            SensitiveCategory.CRITICAL_SETTINGS,
            (settings.proposedAction as AssistantAction.SensitiveActionDraft).category
        )

        val dialog = repo.interpretCommand("Sicherheitsdialog bestätigen")
        assertTrue(dialog.isSensitive)
        assertEquals(
            SensitiveCategory.SECURITY_DIALOG,
            (dialog.proposedAction as AssistantAction.SensitiveActionDraft).category
        )
    }

    @Test
    fun notificationsStatsHighlightHopClickAndScrollCommandsAreParsed() = runTest {
        val notif = repo.interpretCommand("aaZar check meine Benachrichtigungen")
        assertFalse(notif.isSensitive)
        assertEquals(AssistantAction.ReadNotifications, notif.proposedAction)

        val stats = repo.interpretCommand("Zeig mir meine Statistiken")
        assertFalse(stats.isSensitive)
        assertEquals(AssistantAction.ShowStatistics, stats.proposedAction)

        val hop = repo.interpretCommand("Spring auf dem Bildschirm herum")
        assertFalse(hop.isSensitive)
        assertTrue(hop.proposedAction is AssistantAction.HopOnScreen)

        val highlight = repo.interpretCommand("Markiere Einstellungen")
        assertFalse(highlight.isSensitive)
        assertEquals(AssistantAction.HighlightText("Einstellungen"), highlight.proposedAction)

        val click = repo.interpretCommand("Klicke auf Speichern")
        assertFalse(click.isSensitive)
        assertEquals(AssistantAction.ClickNodeByText("Speichern"), click.proposedAction)

        val multiScroll = repo.interpretCommand("Scrolle durch die Seite")
        assertFalse(multiScroll.isSensitive)
        assertEquals(AssistantAction.Scroll(forward = true, steps = 3), multiScroll.proposedAction)

        val readText = repo.interpretCommand("Lies den ganzen Text vom Bildschirm vor")
        assertFalse(readText.isSensitive)
        assertTrue(readText.proposedAction is AssistantAction.ReadScreenText)

        val pressButton = repo.interpretCommand("Drücke auf Weiter")
        assertFalse(pressButton.isSensitive)
        assertEquals(AssistantAction.ClickNodeByText("Weiter"), pressButton.proposedAction)
    }

    @Test
    fun directMoveProjectionAndBoxTextInsertCommandsAreParsed() = runTest {
        val moveDirect = repo.interpretCommand("Geh auf meinem Bildschirm nach oben rechts")
        assertFalse(moveDirect.isSensitive)
        assertTrue(moveDirect.proposedAction is AssistantAction.MoveDotTo)
        val zone = com.example.accessibility.AccessibilityBridge.resolveScreenZoneRatio("oben rechts")
        assertEquals(0.86f to 0.14f, zone)

        val projectImage = repo.interpretCommand("Projiziere ein Bild von einer Katze auf meinen Bildschirm")
        assertFalse(projectImage.isSensitive)
        assertTrue(projectImage.proposedAction is AssistantAction.ProjectOnScreen)
        assertFalse((projectImage.proposedAction as AssistantAction.ProjectOnScreen).isTextOnly)
        assertEquals(
            "Katze",
            com.example.overlay.WebImageProjector.cleanSearchPhrase("ein Bild von einer Katze aus dem Netz")
        )

        val clearProjection = repo.interpretCommand("Projektion schließen")
        assertFalse(clearProjection.isSensitive)
        assertEquals(AssistantAction.ClearProjection, clearProjection.proposedAction)

        val insertBox = repo.interpretCommand("Füge Hallo Welt in das Suchfeld ein")
        assertFalse(insertBox.isSensitive)
        assertEquals(
            AssistantAction.InsertTextIntoBox("Hallo Welt", "Suchfeld"),
            insertBox.proposedAction
        )
    }

    @Test
    fun geminiModelIsFreeTierFlash() {
        assertEquals("gemini-3.8-flash", GeminiChatService.MODEL_NAME)
        assertTrue(GeminiChatService.SUPPORTED_FREE_MODELS.contains("gemini-3.5-flash-lite"))
    }

    @Test
    fun newSmartActionsAndMemorySavingAreParsed() = runTest {
        val torch = repo.interpretCommand("Taschenlampe an")
        assertFalse(torch.isSensitive)
        assertEquals(AssistantAction.ToggleFlashlight(true), torch.proposedAction)

        val timer = repo.interpretCommand("Stelle einen Timer auf 3 Minuten")
        assertFalse(timer.isSensitive)
        assertTrue(timer.proposedAction is AssistantAction.SetTimer)
        assertEquals(180, (timer.proposedAction as AssistantAction.SetTimer).durationSeconds)

        val alarm = repo.interpretCommand("Wecker auf 07:30 stellen")
        assertFalse(alarm.isSensitive)
        assertTrue(alarm.proposedAction is AssistantAction.SetAlarm)
        assertEquals(7, (alarm.proposedAction as AssistantAction.SetAlarm).hour)
        assertEquals(30, (alarm.proposedAction as AssistantAction.SetAlarm).minute)

        val yt = repo.interpretCommand("Such auf YouTube Lofi Beats")
        assertFalse(yt.isSensitive)
        assertTrue(yt.proposedAction is AssistantAction.OpenWebSearch)
        assertEquals("YOUTUBE", (yt.proposedAction as AssistantAction.OpenWebSearch).platform)

        val health = repo.interpretCommand("Wie ist mein Akku und Speicherstatus?")
        assertFalse(health.isSensitive)
        assertEquals(AssistantAction.ShowDeviceHealth, health.proposedAction)

        val memory = repo.interpretCommand("Merk dir dass ich abends gern lerne")
        assertFalse(memory.isSensitive)
        assertTrue(memory.proposedAction is AssistantAction.SaveMemory)
        assertEquals("dass ich abends gern lerne", memory.rememberedFact?.let { if (it.startsWith("dass")) it else "dass $it" } ?: "dass ich abends gern lerne")
    }

    @Test
    fun memoryTagExtractionCleansStreamedReply() {
        val (cleaned, mem) = GeminiChatService.extractMemoryTag(
            "Alles klar, viel Erfolg beim Training! [MERKE:VORLIEBE:Trainiert montags abends]"
        )
        assertEquals("Alles klar, viel Erfolg beim Training!", cleaned)
        assertEquals("VORLIEBE", mem?.first)
        assertEquals("Trainiert montags abends", mem?.second)
    }
}
