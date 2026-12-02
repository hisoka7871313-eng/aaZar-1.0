package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.example.ui.ChatUiState
import com.example.ui.components.StatusPill
import com.example.ui.theme.AaZarBlueBright
import com.example.ui.theme.AaZarBlueContainer
import com.example.ui.theme.AaZarBluePrimary
import com.example.ui.theme.AaZarCharcoal
import com.example.ui.theme.AaZarCyanAccent
import com.example.ui.theme.AaZarDanger
import com.example.ui.theme.AaZarDangerContainer
import com.example.ui.theme.AaZarOutline
import com.example.ui.theme.AaZarSuccess
import com.example.ui.theme.AaZarSurface
import com.example.ui.theme.AaZarSurfaceElevated
import com.example.ui.theme.AaZarTextPrimary
import com.example.ui.theme.AaZarTextSecondary
import com.example.voice.VoiceUiState

@Composable
fun ChatScreen(
    state: AaZarDashboardState,
    onSendChatMessage: (String) -> Unit,
    onStartVoiceForChat: () -> Unit,
    onCancelVoice: () -> Unit,
    onToggleTts: (Boolean) -> Unit,
    onClearChat: () -> Unit,
    onOpenMemorySettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var inputText by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val isListening = state.voiceState is VoiceUiState.Listening
    val isLoading = state.chatState is ChatUiState.Loading || state.chatState is ChatUiState.Streaming

    LaunchedEffect(state.chatMessages.size, state.chatState) {
        val hasFooter = state.chatState !is ChatUiState.Idle
        val hasEmptyCard = state.chatMessages.isEmpty() && !hasFooter
        val totalItems = (if (hasEmptyCard) 1 else 0) + state.chatMessages.size + (if (hasFooter) 1 else 0)
        if (totalItems > 0) {
            val targetIndex = totalItems - 1
            if (state.chatState is ChatUiState.Streaming) {
                listState.scrollToItem(targetIndex)
            } else {
                listState.animateScrollToItem(targetIndex)
            }
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
        ) {
            // Top Status Strip inside Chat
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill(
                        label = if (state.aiStatus.isAppCheckActive) {
                            "Gemini ${state.aiStatus.modelName}"
                        } else {
                            "Gemini (App Check prüfen)"
                        },
                        active = state.aiStatus.isAppCheckActive,
                        accentColor = AaZarSuccess
                    )
                    AssistChip(
                        onClick = onOpenMemorySettings,
                        label = { Text("${state.memories.size} Merker") },
                        leadingIcon = {
                            Icon(Icons.Filled.Psychology, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = AaZarSurfaceElevated,
                            labelColor = AaZarCyanAccent
                        ),
                        modifier = Modifier.testTag("chat_memories_chip")
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { onToggleTts(!state.settings.ttsResponsesEnabled) },
                        modifier = Modifier.testTag("chat_tts_toggle")
                    ) {
                        Icon(
                            imageVector = if (state.settings.ttsResponsesEnabled) {
                                Icons.AutoMirrored.Filled.VolumeUp
                            } else {
                                Icons.AutoMirrored.Filled.VolumeOff
                            },
                            contentDescription = "Antworten vorlesen umschalten",
                            tint = if (state.settings.ttsResponsesEnabled) AaZarCyanAccent else AaZarTextSecondary
                        )
                    }
                    if (state.chatMessages.isNotEmpty()) {
                        IconButton(
                            onClick = onClearChat,
                            modifier = Modifier.testTag("chat_clear_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteSweep,
                                contentDescription = "Chat leeren",
                                tint = AaZarTextSecondary
                            )
                        }
                    }
                }
            }

            // Messages List
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.chatMessages.isEmpty() && state.chatState is ChatUiState.Idle) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = AaZarSurface,
                            border = BorderStroke(1.dp, AaZarOutline)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = AaZarCyanAccent,
                                    modifier = Modifier.size(34.dp)
                                )
                                Text(
                                    text = "aaZar Gemini Chat",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = AaZarTextPrimary
                                )
                                Text(
                                    text = "Stelle Fragen oder gib natürliche Befehle per Text oder Mikrofon. Antworten erscheinen live per Gemini (${state.aiStatus.modelName}).",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AaZarTextSecondary
                                )
                            }
                        }
                    }
                }

                items(state.chatMessages, key = { it.id }) { msg ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
                    ) {
                        Surface(
                            shape = RoundedCornerShape(
                                topStart = 18.dp,
                                topEnd = 18.dp,
                                bottomStart = if (msg.isUser) 18.dp else 4.dp,
                                bottomEnd = if (msg.isUser) 4.dp else 18.dp
                            ),
                            color = if (msg.isUser) AaZarBlueContainer else AaZarSurface,
                            border = BorderStroke(
                                1.dp,
                                if (msg.isUser) AaZarBluePrimary.copy(alpha = 0.6f) else AaZarOutline
                            ),
                            modifier = Modifier.widthIn(max = 520.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (msg.isUser) "Du" else "aaZar • ${state.userProfile.resolvedTone.germanTitle}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (msg.isUser) AaZarBlueBright else AaZarCyanAccent
                                )
                                msg.thoughtSummary?.takeIf { it.isNotBlank() }?.let { thought ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = AaZarCharcoal
                                    ) {
                                        Text(
                                            text = "Gedankengang: $thought",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AaZarTextSecondary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = AaZarTextPrimary
                                )
                            }
                        }
                    }
                }

                when (val chatState = state.chatState) {
                    ChatUiState.Loading -> {
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = AaZarSurfaceElevated,
                                border = BorderStroke(1.dp, AaZarOutline)
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = AaZarCyanAccent,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "aaZar denkt mit Gemini nach…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = AaZarTextSecondary
                                    )
                                }
                            }
                        }
                    }
                    is ChatUiState.Streaming -> {
                        item {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = AaZarSurface,
                                border = BorderStroke(1.dp, AaZarBluePrimary.copy(alpha = 0.5f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "aaZar • Gemini (live)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AaZarCyanAccent
                                    )
                                    Text(
                                        text = chatState.partialText,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = AaZarTextPrimary
                                    )
                                }
                            }
                        }
                    }
                    is ChatUiState.Error -> {
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = AaZarDangerContainer,
                                border = BorderStroke(1.dp, AaZarDanger.copy(alpha = 0.6f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.ErrorOutline,
                                            contentDescription = "Fehler",
                                            tint = AaZarDanger
                                        )
                                        Text(
                                            text = chatState.message,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = AaZarTextPrimary
                                        )
                                    }
                                    chatState.retryPrompt?.let { retry ->
                                        TextButton(onClick = { onSendChatMessage(retry) }) {
                                            Text("Erneut", color = AaZarBlueBright)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    ChatUiState.Idle -> Unit
                }
            }

            // Bottom Input Bar
            Surface(
                color = AaZarCharcoal,
                border = BorderStroke(1.dp, AaZarOutline)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (isListening) onCancelVoice() else onStartVoiceForChat()
                        },
                        modifier = Modifier.testTag("chat_mic_button")
                    ) {
                        Icon(
                            imageVector = if (isListening) Icons.Filled.MicOff else Icons.Filled.Mic,
                            contentDescription = if (isListening) "Mikrofon stoppen" else "Per Sprache fragen",
                            tint = if (isListening) AaZarDanger else AaZarCyanAccent
                        )
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text(
                                if (isListening) "Höre zu…" else "Nachricht an aaZar…",
                                color = AaZarTextSecondary
                            )
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AaZarBluePrimary,
                            unfocusedBorderColor = AaZarOutline,
                            focusedTextColor = AaZarTextPrimary,
                            unfocusedTextColor = AaZarTextPrimary,
                            focusedContainerColor = AaZarSurface,
                            unfocusedContainerColor = AaZarSurface
                        ),
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = {
                            if (inputText.isNotBlank() && !isLoading) {
                                onSendChatMessage(inputText)
                                inputText = ""
                            }
                        }),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_text_input")
                    )

                    Spacer(modifier = Modifier.width(2.dp))
                    IconButton(
                        enabled = inputText.isNotBlank() && !isLoading,
                        onClick = {
                            if (inputText.isNotBlank()) {
                                onSendChatMessage(inputText)
                                inputText = ""
                            }
                        },
                        modifier = Modifier.testTag("chat_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "An Gemini senden",
                            tint = if (inputText.isNotBlank() && !isLoading) AaZarBlueBright else AaZarTextSecondary
                        )
                    }
                }
            }
        }
    }
}
