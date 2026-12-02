package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

sealed interface VoiceUiState {
    data object Idle : VoiceUiState
    data class Listening(val partialText: String = "", val rmsDb: Float = 0f) : VoiceUiState
    data class Speaking(val text: String) : VoiceUiState
    data class Error(val message: String) : VoiceUiState
}

class VoiceController(
    private val context: Context,
    private val onFinalSpeechResult: (String) -> Unit
) : TextToSpeech.OnInitListener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private val noiseFilter = AudioNoiseSpeechFilter(initialLevel = 2)

    private val _voiceState = MutableStateFlow<VoiceUiState>(VoiceUiState.Idle)
    val voiceState: StateFlow<VoiceUiState> = _voiceState.asStateFlow()

    private val _noiseTelemetry = MutableStateFlow(noiseFilter.currentTelemetry())
    val noiseTelemetry: StateFlow<VoiceNoiseTelemetry> = _noiseTelemetry.asStateFlow()

    val isSpeechRecognitionAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(context)

    init {
        textToSpeech = TextToSpeech(context.applicationContext, this)
    }

    fun setNoiseFilterLevel(level: Int) {
        noiseFilter.setFilterLevel(level)
        _noiseTelemetry.value = noiseFilter.currentTelemetry("Filterstufe ${level.coerceIn(1, 3)} aktiv")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = textToSpeech?.setLanguage(Locale.GERMAN)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                textToSpeech?.language = Locale.getDefault()
            }
            textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    mainHandler.post {
                        if (_voiceState.value is VoiceUiState.Speaking) {
                            _voiceState.value = VoiceUiState.Idle
                        }
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    mainHandler.post {
                        if (_voiceState.value is VoiceUiState.Speaking) {
                            _voiceState.value = VoiceUiState.Idle
                        }
                    }
                }
            })
            ttsReady = true
        }
    }

    fun startListening() {
        mainHandler.post {
            if (!isSpeechRecognitionAvailable) {
                _voiceState.value = VoiceUiState.Error(
                    "Spracherkennung ist auf diesem Gerät nicht verfügbar. Nutze alternativ das Textfeld."
                )
                return@post
            }

            stopSpeakingInternal()
            destroyRecognizerInternal()
            WakeWordBridge.setPausedByPrimaryMic(true)
            noiseFilter.resetSession()

            val recognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _voiceState.value = VoiceUiState.Listening()
                    _noiseTelemetry.value = noiseFilter.currentTelemetry("Hört zu…")
                }

                override fun onBeginningOfSpeech() {}

                override fun onRmsChanged(rmsdB: Float) {
                    val telemetry = noiseFilter.onRmsSample(rmsdB)
                    _noiseTelemetry.value = telemetry
                    val current = _voiceState.value
                    if (current is VoiceUiState.Listening) {
                        _voiceState.value = current.copy(rmsDb = telemetry.currentRmsDb)
                    }
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    destroyRecognizerInternal()
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_AUDIO -> "Audioaufnahme fehlgeschlagen."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Mikrofon-Berechtigung fehlt."
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Netzwerkfehler bei der Spracherkennung."
                        SpeechRecognizer.ERROR_NO_MATCH -> "Kein Sprachbefehl erkannt (Hintergrundgeräusche ausgeblendet)."
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Spracherkennung ist momentan belegt."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Keine Spracheingabe empfangen."
                        else -> "Spracherkennung unterbrochen (Code $error)."
                    }
                    WakeWordBridge.setPausedByPrimaryMic(false)
                    _noiseTelemetry.value = noiseFilter.currentTelemetry("Bereit")
                    _voiceState.value = VoiceUiState.Error(msg)
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val confidences = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                    val recognized = matches?.firstOrNull()?.trim().orEmpty()
                    destroyRecognizerInternal()
                    WakeWordBridge.setPausedByPrimaryMic(false)
                    _voiceState.value = VoiceUiState.Idle

                    if (recognized.isBlank()) {
                        _voiceState.value = VoiceUiState.Error("Keine verständliche Sprache erkannt.")
                        return
                    }

                    if (!noiseFilter.acceptFinalUtterance(recognized, confidences)) {
                        _noiseTelemetry.value = noiseFilter.currentTelemetry("Störgeräusch herausgefiltert")
                        _voiceState.value = VoiceUiState.Error(
                            "Nur Hintergrundgeräusch oder undeutliches Signal erkannt – ignoriert."
                        )
                        return
                    }

                    _noiseTelemetry.value = noiseFilter.currentTelemetry("Sprachbefehl klar verstanden")
                    onFinalSpeechResult(recognized)
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    val current = _voiceState.value
                    if (current is VoiceUiState.Listening && noiseFilter.currentTelemetry().isSpeechDetected) {
                        _voiceState.value = current.copy(partialText = partial)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1400L)
            }
            _voiceState.value = VoiceUiState.Listening()
            runCatching { recognizer.startListening(intent) }.onFailure { err ->
                destroyRecognizerInternal()
                WakeWordBridge.setPausedByPrimaryMic(false)
                _noiseTelemetry.value = noiseFilter.currentTelemetry("Fehler")
                _voiceState.value = VoiceUiState.Error(
                    "Spracherkennung konnte nicht gestartet werden: ${err.localizedMessage ?: "Unbekannter Fehler"}"
                )
            }
        }
    }

    fun cancelListeningAndSpeech() {
        mainHandler.post {
            destroyRecognizerInternal()
            stopSpeakingInternal()
            WakeWordBridge.setPausedByPrimaryMic(false)
            _voiceState.value = VoiceUiState.Idle
            _noiseTelemetry.value = noiseFilter.currentTelemetry("Gestoppt")
        }
    }

    fun speak(text: String) {
        mainHandler.post {
            if (!ttsReady || text.isBlank()) return@post
            val clean = text.replace("[Vorschau-Antwort]", "Vorschau:").trim()
            _voiceState.value = VoiceUiState.Speaking(clean)
            textToSpeech?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
        }
    }

    fun resetError() {
        if (_voiceState.value is VoiceUiState.Error) {
            _voiceState.value = VoiceUiState.Idle
        }
    }

    fun release() {
        mainHandler.post {
            destroyRecognizerInternal()
            WakeWordBridge.setPausedByPrimaryMic(false)
            textToSpeech?.stop()
            textToSpeech?.shutdown()
            textToSpeech = null
        }
    }

    private fun destroyRecognizerInternal() {
        speechRecognizer?.let {
            runCatching { it.cancel() }
            runCatching { it.destroy() }
        }
        speechRecognizer = null
    }

    private fun stopSpeakingInternal() {
        if (ttsReady) {
            runCatching { textToSpeech?.stop() }
        }
    }
}
