package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.ui.AaZarDashboardState
import com.example.ui.components.AaZarOrb
import com.example.ui.components.EmergencyStopButton
import com.example.ui.components.FirebasePreviewNoticeBanner
import com.example.ui.components.StatusPill
import com.example.ui.theme.AaZarBlueBright
import com.example.ui.theme.AaZarBlueContainer
import com.example.ui.theme.AaZarBluePrimary
import com.example.ui.theme.AaZarCharcoal
import com.example.ui.theme.AaZarCyanAccent
import com.example.ui.theme.AaZarDanger
import com.example.ui.theme.AaZarDangerContainer
import com.example.ui.theme.AaZarOutline
import com.example.ui.theme.AaZarSurface
import com.example.ui.theme.AaZarSurfaceElevated
import com.example.ui.theme.AaZarTextPrimary
import com.example.ui.theme.AaZarTextSecondary
import com.example.voice.VoiceUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceScreen(
    state: AaZarDashboardState,
    onRequestMicAndListen: () -> Unit,
    onCancelVoice: () -> Unit,
    onSubmitCommand: (String) -> Unit,
    onToggleTts: (Boolean) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onEmergencyStopAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    var manualInput by rememberSaveable { mutableStateOf("") }
    val listeningState = state.voiceState as? VoiceUiState.Listening
    val isListening = listeningState != null
    val isSpeaking = state.voiceState is VoiceUiState.Speaking
    val errorState = state.voiceState as? VoiceUiState.Error

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Visible active microphone banner whenever mic is active
            item {
                AnimatedVisibility(visible = isListening || state.isWakeWordActive) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = AaZarBlueContainer,
                        border = BorderStroke(1.dp, AaZarCyanAccent)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.GraphicEq,
                                    contentDescription = "Mikrofon aktiv",
                                    tint = AaZarCyanAccent
                                )
                                Column {
                                    Text(
                                        text = if (isListening) "Mikrofon aktiv – aaZar hört zu" else "Aktivierungswort „aaZar“ aktiv",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = AaZarTextPrimary
                                    )
                                    Text(
                                        text = listeningState?.partialText?.takeIf { it.isNotBlank() }
                                            ?: "Sprich deinen Befehl deutlich aus.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = AaZarBlueBright
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = onCancelVoice,
                                modifier = Modifier.testTag("voice_banner_cancel_button")
                            ) {
                                Text("Abbrechen")
                            }
                        }
                    }
                }
            }

            // Main Voice Orb & Mic Controls
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = AaZarSurface,
                    border = BorderStroke(1.dp, AaZarOutline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(
                                label = when {
                                    isListening -> "Hört zu…"
                                    state.isProcessingCommand -> "Verarbeitet…"
                                    isSpeaking -> "Spricht…"
                                    else -> "Sprachsteuerung bereit"
                                },
                                active = isListening || state.isProcessingCommand || isSpeaking,
                                accentColor = AaZarCyanAccent
                            )

                            IconButton(
                                onClick = { onToggleTts(!state.settings.ttsResponsesEnabled) },
                                modifier = Modifier.testTag("toggle_tts_button")
                            ) {
                                Icon(
                                    imageVector = if (state.settings.ttsResponsesEnabled) {
                                        Icons.AutoMirrored.Filled.VolumeUp
                                    } else {
                                        Icons.AutoMirrored.Filled.VolumeOff
                                    },
                                    contentDescription = "Sprachausgabe umschalten",
                                    tint = if (state.settings.ttsResponsesEnabled) AaZarBlueBright else AaZarTextSecondary
                                )
                            }
                        }

                        AaZarOrb(
                            isActive = isListening || state.isProcessingCommand,
                            rmsLevel = listeningState?.rmsDb ?: 0f,
                            size = 136.dp,
                            onClick = {
                                if (isListening) onCancelVoice() else onRequestMicAndListen()
                            }
                        )

                        // Live noise-vs-speech telemetry pill
                        val noise = state.voiceNoiseTelemetry
                        StatusPill(
                            label = "${noise.classificationLabel} • Filter ${noise.filterLevel}/3" +
                                if (noise.filteredCount > 0) " (${noise.filteredCount} gefiltert)" else "",
                            active = noise.isSpeechDetected,
                            accentColor = AaZarCyanAccent
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = {
                                    if (isListening) onCancelVoice() else onRequestMicAndListen()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isListening) AaZarDangerContainer else AaZarBluePrimary,
                                    contentColor = if (isListening) AaZarDanger else AaZarTextPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("voice_mic_action_button")
                            ) {
                                Icon(
                                    imageVector = if (isListening) Icons.Filled.MicOff else Icons.Filled.Mic,
                                    contentDescription = null
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (isListening) "Zuhören stoppen" else "Jetzt sprechen")
                            }

                            OutlinedButton(
                                onClick = onCancelVoice,
                                enabled = isListening || isSpeaking || state.isProcessingCommand,
                                modifier = Modifier
                                    .height(50.dp)
                                    .testTag("voice_cancel_button")
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Abbrechen")
                            }
                        }

                        if (errorState != null) {
                            Text(
                                text = errorState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = AaZarDanger
                            )
                        }
                    }
                }
            }

            // Text fallback + quick examples
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = AaZarSurface,
                    border = BorderStroke(1.dp, AaZarOutline)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Befehl direkt eingeben oder testen",
                            style = MaterialTheme.typography.titleMedium,
                            color = AaZarTextPrimary
                        )
                        OutlinedTextField(
                            value = manualInput,
                            onValueChange = { manualInput = it },
                            placeholder = { Text("Befehl an aaZar eingeben…", color = AaZarTextSecondary) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AaZarBluePrimary,
                                unfocusedBorderColor = AaZarOutline,
                                focusedTextColor = AaZarTextPrimary,
                                unfocusedTextColor = AaZarTextPrimary,
                                focusedContainerColor = AaZarCharcoal,
                                unfocusedContainerColor = AaZarCharcoal
                            ),
                            shape = RoundedCornerShape(14.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = {
                                if (manualInput.isNotBlank()) {
                                    onSubmitCommand(manualInput)
                                    manualInput = ""
                                }
                            }),
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        if (manualInput.isNotBlank()) {
                                            onSubmitCommand(manualInput)
                                            manualInput = ""
                                        }
                                    },
                                    modifier = Modifier.testTag("voice_send_text_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "Textbefehl ausführen",
                                        tint = AaZarBlueBright
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("voice_text_input")
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "Taschenlampe an",
                                "Timer 2 Minuten",
                                "Such auf YouTube Lofi",
                                "Gerätestatus",
                                "Merk dir dass ich Kaffee mag",
                                "Zurück",
                                "Sende Nachricht an Max"
                            ).forEach { example ->
                                AssistChip(
                                    onClick = { onSubmitCommand(example) },
                                    label = { Text(example) },
                                    colors = AssistChipDefaults.assistChipColors(
                                        containerColor = AaZarSurfaceElevated,
                                        labelColor = AaZarBlueBright
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // Recognized Command & AI Output Card
            item {
                FirebasePreviewNoticeBanner(
                    isAppCheckActive = state.aiStatus.isAppCheckActive,
                    modelName = state.aiStatus.modelName
                )
            }

            if (state.isProcessingCommand) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = AaZarSurfaceElevated,
                        border = BorderStroke(1.dp, AaZarBluePrimary.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = "Gemini analysiert deinen Sprachbefehl…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AaZarCyanAccent,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            if (state.commandErrorMessage != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = AaZarDangerContainer,
                        border = BorderStroke(1.dp, AaZarDanger.copy(alpha = 0.6f))
                    ) {
                        Text(
                            text = "Gemini-Fehler: ${state.commandErrorMessage}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AaZarTextPrimary,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            if (state.latestInterpretation != null) {
                item {
                    val interp = state.latestInterpretation
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = AaZarSurface,
                        border = BorderStroke(1.dp, AaZarBluePrimary.copy(alpha = 0.5f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Erkannter Befehl",
                                style = MaterialTheme.typography.labelSmall,
                                color = AaZarCyanAccent
                            )
                            Text(
                                text = "„${interp.recognizedCommand}“",
                                style = MaterialTheme.typography.titleLarge,
                                color = AaZarTextPrimary
                            )
                            interp.thoughtSummary?.takeIf { it.isNotBlank() }?.let { thought ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = AaZarCharcoal
                                ) {
                                    Text(
                                        text = "Gedankengang: $thought",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AaZarCyanAccent,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                            Text(
                                text = interp.assistantReply,
                                style = MaterialTheme.typography.bodyLarge,
                                color = AaZarTextSecondary
                            )
                            interp.rememberedFact?.takeIf { it.isNotBlank() }?.let { fact ->
                                Text(
                                    text = "Neu gemerkt: $fact",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AaZarCyanAccent
                                )
                            }
                            Text(
                                text = "Geplante Aktion: ${interp.proposedAction.label}",
                                style = MaterialTheme.typography.labelLarge,
                                color = AaZarBlueBright
                            )
                            state.executionMessage?.let { status ->
                                Text(
                                    text = "Ausführung: $status",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AaZarTextPrimary
                                )
                            }
                        }
                    }
                }
            }

            // Wake Word "aaZar" Opt-in Card with Android Limitation Transparency
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = AaZarSurface,
                    border = BorderStroke(1.dp, AaZarOutline)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Aktivierungswort „aaZar“ (Vordergrunddienst)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = AaZarTextPrimary
                                )
                                Text(
                                    text = if (state.isWakeWordActive) {
                                        "Aktiv – sichtbare Mikrofon-Benachrichtigung wird angezeigt."
                                    } else {
                                        "Aus – startet nur nach ausdrücklicher Aktivierung."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AaZarTextSecondary
                                )
                            }
                            Switch(
                                checked = state.settings.wakeWordEnabled,
                                onCheckedChange = onToggleWakeWord,
                                colors = SwitchDefaults.colors(checkedTrackColor = AaZarBluePrimary),
                                modifier = Modifier.testTag("wakeword_switch")
                            )
                        }

                        Text(
                            text = "Android-Hinweis: Drittanbieter-Apps erhalten aus Datenschutzgründen keinen Zugriff auf Androids stromsparenden DSP-Dauerlauscher (AlwaysOnHotwordDetector). Deshalb nutzt „aaZar“ bei Aktivierung einen transparenten Vordergrunddienst mit sichtbarer Benachrichtigung.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AaZarTextSecondary
                        )
                    }
                }
            }

            item {
                EmergencyStopButton(
                    onStopAll = onEmergencyStopAll,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
