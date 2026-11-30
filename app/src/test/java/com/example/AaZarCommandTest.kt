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
    fun geminiModelIsFreeTierFlash() {
        assertEquals("gemini-3.8-flash", GeminiChatService.MODEL_NAME)
    }
}
