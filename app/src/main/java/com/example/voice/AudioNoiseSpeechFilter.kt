package com.example.voice

import android.os.SystemClock
import java.util.Locale

data class VoiceNoiseTelemetry(
    val noiseFloorDb: Float = 2.0f,
    val currentRmsDb: Float = 0.0f,
    val isSpeechDetected: Boolean = false,
    val classificationLabel: String = "Bereit",
    val filteredCount: Int = 0,
    val filterLevel: Int = 2
)

enum class AudioClassification {
    SILENCE,
    BACKGROUND_NOISE,
    SPEECH_BURST
}

/**
 * Pure adaptive noise-floor & speech-burst discriminator for SpeechRecognizer RMS streams,
 * utterance confidence scores, and acoustic filler rejection.
 */
class AudioNoiseSpeechFilter(
    initialLevel: Int = 2,
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() }
) {
    @Volatile
    var filterLevel: Int = initialLevel.coerceIn(1, 3)
        private set

    private var noiseFloorDb: Float = 2.0f
    private var speechStartMs: Long = -1L
    private var hadSustainedSpeechBurst: Boolean = false
    private var filteredUtterances: Int = 0
    private var peakSnrDb: Float = 0f

    fun setFilterLevel(level: Int) {
        filterLevel = level.coerceIn(1, 3)
    }

    fun resetSession() {
        speechStartMs = -1L
        hadSustainedSpeechBurst = false
        peakSnrDb = 0f
    }

    fun onRmsSample(rawRmsDb: Float): VoiceNoiseTelemetry {
        val clamped = rawRmsDb.coerceIn(0f, 12f)
        val marginDb = snrMarginDbForLevel(filterLevel)
        val minBurstMs = minSpeechBurstMsForLevel(filterLevel)

        val snr = clamped - noiseFloorDb
        if (snr > peakSnrDb) {
            peakSnrDb = snr
        }

        val now = clockMs()
        val classification = when {
            clamped < 1.2f && snr < marginDb -> {
                // Quiet environment: converge adaptive floor quickly
                noiseFloorDb = (noiseFloorDb * 0.85f + clamped * 0.15f).coerceIn(0.5f, 7.5f)
                speechStartMs = -1L
                AudioClassification.SILENCE
            }

            snr >= marginDb -> {
                if (speechStartMs < 0L) {
                    speechStartMs = now
                }
                if (now - speechStartMs >= minBurstMs) {
                    hadSustainedSpeechBurst = true
                    AudioClassification.SPEECH_BURST
                } else {
                    AudioClassification.BACKGROUND_NOISE
                }
            }

            else -> {
                // Steady ambient noise slowly lifts the adaptive floor so background hum is ignored
                noiseFloorDb = (noiseFloorDb * 0.90f + clamped * 0.10f).coerceIn(0.5f, 8.0f)
                speechStartMs = -1L
                AudioClassification.BACKGROUND_NOISE
            }
        }

        val label = when (classification) {
            AudioClassification.SILENCE -> "Ruhig (Rauschpegel ${formatDb(noiseFloorDb)} dB)"
            AudioClassification.BACKGROUND_NOISE -> "Geräusch gefiltert (${formatDb(clamped)} dB)"
            AudioClassification.SPEECH_BURST -> "Sprache erkannt (+${formatDb(snr.coerceAtLeast(0f))} dB)"
        }

        return VoiceNoiseTelemetry(
            noiseFloorDb = noiseFloorDb,
            currentRmsDb = clamped,
            isSpeechDetected = classification == AudioClassification.SPEECH_BURST,
            classificationLabel = label,
            filteredCount = filteredUtterances,
            filterLevel = filterLevel
        )
    }

    fun acceptFinalUtterance(
        text: String,
        confidenceScores: FloatArray? = null
    ): Boolean {
        val cleaned = text.trim()
        if (cleaned.length < 2) {
            filteredUtterances++
            return false
        }

        val normalized = cleaned.lowercase(Locale.GERMAN)
            .replace(Regex("[^a-zäöüß0-9\\s]"), "")
            .trim()

        if (normalized in FILLER_NOISE_WORDS) {
            filteredUtterances++
            return false
        }

        val minConfidence = minConfidenceForLevel(filterLevel)
        if (confidenceScores != null && confidenceScores.isNotEmpty()) {
            val topConf = confidenceScores[0]
            // SpeechRecognizer uses -1f when confidence is unavailable on some devices
            if (topConf in 0f..1f && topConf < minConfidence) {
                filteredUtterances++
                return false
            }
        }

        // Strict mode rejects very quiet single-word noises when no real speech burst occurred
        if (filterLevel == 3 && !hadSustainedSpeechBurst && normalized.split(' ').size <= 1 && peakSnrDb < 2.2f) {
            filteredUtterances++
            return false
        }

        return true
    }

    fun currentTelemetry(classificationLabel: String? = null): VoiceNoiseTelemetry =
        VoiceNoiseTelemetry(
            noiseFloorDb = noiseFloorDb,
            currentRmsDb = noiseFloorDb,
            isSpeechDetected = hadSustainedSpeechBurst,
            classificationLabel = classificationLabel ?: "Bereit",
            filteredCount = filteredUtterances,
            filterLevel = filterLevel
        )

    companion object {
        private val FILLER_NOISE_WORDS = setOf(
            "äh", "ähm", "hm", "hmm", "hmmm", "mhm", "öh", "öhm", "pff", "tja", "shh", "pss", "tst"
        )

        fun snrMarginDbForLevel(level: Int): Float = when (level.coerceIn(1, 3)) {
            1 -> 1.4f
            3 -> 3.6f
            else -> 2.4f
        }

        fun minSpeechBurstMsForLevel(level: Int): Long = when (level.coerceIn(1, 3)) {
            1 -> 90L
            3 -> 240L
            else -> 150L
        }

        fun minConfidenceForLevel(level: Int): Float = when (level.coerceIn(1, 3)) {
            1 -> 0.30f
            3 -> 0.60f
            else -> 0.45f
        }

        private fun formatDb(v: Float): String = String.format(Locale.GERMAN, "%.1f", v)
    }
}
