package com.example

import com.example.voice.AudioNoiseSpeechFilter
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioNoiseSpeechFilterTest {

    @Test
    fun steadyBackgroundNoiseIsFilteredWhileSpeechBurstPasses() {
        var fakeTimeMs = 1000L
        val filter = AudioNoiseSpeechFilter(initialLevel = 2, clockMs = { fakeTimeMs })

        // Simulate steady ambient fan/room hum at ~2.5 dB
        repeat(8) {
            fakeTimeMs += 60L
            val t = filter.onRmsSample(2.5f)
            assertFalse("Steady ambient hum should not count as speech", t.isSpeechDetected)
        }

        // Now simulate a genuine speech burst (+4.5 dB above ambient floor) sustained > 160ms
        fakeTimeMs += 80L
        filter.onRmsSample(7.0f)
        fakeTimeMs += 180L
        val speechTelemetry = filter.onRmsSample(7.2f)
        assertTrue("Sustained vocal burst above SNR margin should be classified as speech", speechTelemetry.isSpeechDetected)
    }

    @Test
    fun fillerWordsAndLowConfidenceNoiseUtterancesAreRejected() {
        val filter = AudioNoiseSpeechFilter(initialLevel = 2, clockMs = { 5000L })

        assertFalse(filter.acceptFinalUtterance("ähm", floatArrayOf(0.8f)))
        assertFalse(filter.acceptFinalUtterance("hm", floatArrayOf(0.9f)))
        assertFalse(filter.acceptFinalUtterance("zufälliges TV Geräusch", floatArrayOf(0.28f)))
        assertTrue(filter.acceptFinalUtterance("Taschenlampe an", floatArrayOf(0.87f)))
    }
}
