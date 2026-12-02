package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BubbleChart
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.FormatColorText
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.ScreenshotMonitor
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ai.AssistantAction
import com.example.data.ai.SwipeDirection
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
import com.example.ui.theme.AaZarObsidian
import com.example.ui.theme.AaZarOutline
import com.example.ui.theme.AaZarSuccess
import com.example.ui.theme.AaZarSurface
import com.example.ui.theme.AaZarSurfaceElevated
import com.example.ui.theme.AaZarTextPrimary
import com.example.ui.theme.AaZarTextSecondary
import com.example.ui.theme.AaZarWarning
import com.example.voice.VoiceUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    state: AaZarDashboardState,
    onOrbTap: () -> Unit,
    onSubmitCommand: (String) -> Unit,
    onExecuteAction: (AssistantAction) -> Unit,
    onToggleOverlay: (Boolean) -> Unit,
    onCheckNotifications: () -> Unit,
    onTriggerHopAround: () -> Unit,
    onOpenChatTab: () -> Unit,
    onOpenVoiceTab: () -> Unit,
    onOpenScreenTab: () -> Unit,
    onOpenHistoryTab: () -> Unit,
    onOpenSettingsTab: () -> Unit,
    onEmergencyStopAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    var quickInput by rememberSaveable { mutableStateOf("") }
    var showAllApps by rememberSaveable { mutableStateOf(false) }
    var appSearchQuery by rememberSaveable { mutableStateOf("") }
    val isVoiceListening = state.voiceState is VoiceUiState.Listening
    val rms = (state.voiceState as? VoiceUiState.Listening)?.rmsDb ?: 0f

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
            // 1. Minimalist Hero Card with Generated Neural Wave Background & Glowing Orb
            item {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = AaZarCharcoal),
                    border = BorderStroke(1.dp, AaZarOutline)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_aazar_hero),
                            contentDescription = "aaZar KI-Hintergrundgrafik",
                            contentScale = ContentScale.Crop,
                            alpha = 0.42f,
                            modifier = Modifier
                                .matchParentSize()
                        )
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            AaZarObsidian.copy(alpha = 0.94f),
                                            AaZarCharcoal.copy(alpha = 0.72f),
                                            Color.Transparent
                                        )
                                    )
                                )
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "aaZar",
                                        style = MaterialTheme.typography.displaySmall,
                                        color = AaZarTextPrimary
                                    )
                                    Text(
                                        text = "ausgesprochen „asa“ • Persönlicher Assistent",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = AaZarBlueBright
                                    )
                                }

                                AaZarOrb(
                                    isActive = isVoiceListening || state.isProcessingCommand || state.isWakeWordActive,
                                    rmsLevel = rms,
                                    size = 86.dp,
                                    onClick = onOrbTap
                                )
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StatusPill(
                                    label = if (state.aiStatus.isAppCheckActive) "Gemini Verbunden" else "Gemini Konfiguriert",
                                    active = state.aiStatus.isAppCheckActive,
                                    accentColor = if (state.aiStatus.isAppCheckActive) AaZarSuccess else AaZarWarning
                                )
                                StatusPill(
                                    label = if (state.isAccessibilityConnected) "Steuerung Aktiv" else "Steuerung Aus",
                                    active = state.isAccessibilityConnected,
                                    accentColor = AaZarSuccess
                                )
                                StatusPill(
                                    label = if (state.isOverlayActive) "Punkt Sichtbar" else "Punkt Aus",
                                    active = state.isOverlayActive,
                                    accentColor = AaZarCyanAccent
                                )
                                StatusPill(
                                    label = if (isVoiceListening || state.isWakeWordActive) "Mikrofon Aktiv" else "Mikrofon Bereit",
                                    active = isVoiceListening || state.isWakeWordActive,
                                    accentColor = AaZarBlueBright
                                )
                            }
                        }
                    }
                }
            }

            // 2. Gemini & App Check Status Banner
            item {
                FirebasePreviewNoticeBanner(
                    isAppCheckActive = state.aiStatus.isAppCheckActive,
                    modelName = state.aiStatus.modelName
                )
            }

            // 3. Quick Command Bar + Direct Gemini Chat CTA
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Schnellbefehl an Gemini",
                                style = MaterialTheme.typography.titleMedium,
                                color = AaZarTextPrimary
                            )
                            FilledTonalButton(
                                onClick = onOpenChatTab,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = AaZarBlueContainer,
                                    contentColor = AaZarCyanAccent
                                ),
                                modifier = Modifier.testTag("home_open_chat_button")
                            ) {
                                Text("Chat öffnen")
                            }
                        }

                        OutlinedTextField(
                            value = quickInput,
                            onValueChange = { quickInput = it },
                            placeholder = {
                                Text(
                                    "z. B. „Check Benachrichtigungen“, „Markiere Startseite“, „Spring herum“",
                                    color = AaZarTextSecondary
                                )
                            },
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
                                if (quickInput.isNotBlank()) {
                                    onSubmitCommand(quickInput)
                                    quickInput = ""
                                }
                            }),
                            trailingIcon = {
                                Row {
                                    IconButton(
                                        onClick = onOpenVoiceTab,
                                        modifier = Modifier.testTag("home_mic_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Mic,
                                            contentDescription = "Sprachbefehl öffnen",
                                            tint = AaZarCyanAccent
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (quickInput.isNotBlank()) {
                                                onSubmitCommand(quickInput)
                                                quickInput = ""
                                            }
                                        },
                                        modifier = Modifier.testTag("home_send_command_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Send,
                                            contentDescription = "Befehl senden",
                                            tint = AaZarBlueBright
                                        )
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("home_command_input")
                        )

                        AnimatedVisibility(
                            visible = state.isProcessingCommand ||
                                state.executionMessage != null ||
                                state.latestInterpretation != null
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = AaZarSurfaceElevated,
                                border = BorderStroke(1.dp, AaZarBluePrimary.copy(alpha = 0.35f))
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (state.isProcessingCommand) {
                                        Text(
                                            text = "Gemini verarbeitet deinen Befehl…",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = AaZarCyanAccent
                                        )
                                    }
                                    state.latestInterpretation?.let { interp ->
                                        Text(
                                            text = "Erkannt: ${interp.recognizedCommand}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AaZarCyanAccent
                                        )
                                        interp.thoughtSummary?.takeIf { it.isNotBlank() }?.let { thought ->
                                            Text(
                                                text = "Gedankengang: $thought",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = AaZarTextSecondary
                                            )
                                        }
                                        Text(
                                            text = interp.assistantReply,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = AaZarTextPrimary
                                        )
                                    }
                                    state.executionMessage?.let { msg ->
                                        Text(
                                            text = "Status: $msg",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = AaZarBlueBright
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Floating Blue Dot & Screen Understanding Quick Toggles
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Card(
                        onClick = {
                            if (state.permissions.overlayGranted) {
                                onToggleOverlay(!state.isOverlayActive)
                            } else {
                                onOpenSettingsTab()
                            }
                        },
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (state.isOverlayActive) AaZarBlueContainer else AaZarSurface
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (state.isOverlayActive) AaZarBluePrimary else AaZarOutline
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_floating_dot_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.BubbleChart,
                                contentDescription = "Schwebender Punkt",
                                tint = AaZarCyanAccent
                            )
                            Text(
                                text = "Schwebender Punkt",
                                style = MaterialTheme.typography.titleMedium,
                                color = AaZarTextPrimary
                            )
                            Text(
                                text = when {
                                    !state.permissions.overlayGranted -> "Overlay-Freigabe nötig"
                                    state.isOverlayActive -> "Aktiv • Zum Ausblenden tippen"
                                    else -> "Aus • Zum Starten tippen"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = AaZarTextSecondary
                            )
                        }
                    }

                    Card(
                        onClick = onOpenScreenTab,
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = AaZarSurface),
                        border = BorderStroke(1.dp, AaZarOutline),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_screen_understand_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ScreenshotMonitor,
                                contentDescription = "Bildschirm verstehen",
                                tint = AaZarBlueBright
                            )
                            Text(
                                text = "Bildschirm verstehen",
                                style = MaterialTheme.typography.titleMedium,
                                color = AaZarTextPrimary
                            )
                            Text(
                                text = "Freiwillig Kontext teilen & Vorschläge erhalten",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AaZarTextSecondary
                            )
                        }
                    }
                }
            }

            // 4b. Notifications & Live App Statistics Card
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.QueryStats,
                                    contentDescription = "Statistiken & Benachrichtigungen",
                                    tint = AaZarCyanAccent
                                )
                                Text(
                                    text = "Mitteilungen & Statistiken",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = AaZarTextPrimary
                                )
                            }
                            StatusPill(
                                label = "${state.supportedApps.size} Apps",
                                active = true,
                                accentColor = AaZarBlueBright
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = AaZarSurfaceElevated,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = if (state.permissions.notificationListenerEnabled) {
                                            "${state.deviceNotifications.size} aktiv"
                                        } else {
                                            "Freigabe aus"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (state.permissions.notificationListenerEnabled) AaZarSuccess else AaZarWarning
                                    )
                                    Text(
                                        text = "Benachrichtigungen",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AaZarTextSecondary
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = AaZarSurfaceElevated,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = if (state.deviceStats.usageAccessGranted) {
                                            state.deviceStats.formattedTotalScreenTime
                                        } else {
                                            "${state.history.size} Befehle"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = AaZarCyanAccent
                                    )
                                    Text(
                                        text = if (state.deviceStats.usageAccessGranted) "Bildschirmzeit heute" else "aaZar Aktivität",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AaZarTextSecondary
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    if (state.permissions.notificationListenerEnabled) {
                                        onCheckNotifications()
                                    } else {
                                        onOpenSettingsTab()
                                    }
                                },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = AaZarBlueContainer,
                                    contentColor = AaZarCyanAccent
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("home_check_notifications_button")
                            ) {
                                Icon(Icons.Filled.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (state.permissions.notificationListenerEnabled) "Mitteilungen" else "Freigeben")
                            }
                            FilledTonalButton(
                                onClick = onOpenHistoryTab,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = AaZarSurfaceElevated,
                                    contentColor = AaZarBlueBright
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("home_open_stats_button")
                            ) {
                                Icon(Icons.Filled.QueryStats, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Statistiken")
                            }
                        }
                    }
                }
            }

            // 5. Accessibility & Supported Apps Quick Controls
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AccessibilityNew,
                                    contentDescription = "Bedienungshilfe",
                                    tint = AaZarBlueBright
                                )
                                Text(
                                    text = "Android-Steuerung",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = AaZarTextPrimary
                                )
                            }
                            if (!state.isAccessibilityConnected) {
                                FilledTonalButton(
                                    onClick = onOpenSettingsTab,
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = AaZarBlueContainer,
                                        contentColor = AaZarBlueBright
                                    ),
                                    modifier = Modifier.testTag("home_enable_accessibility_button")
                                ) {
                                    Text("Aktivieren")
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AssistChip(
                                onClick = { onExecuteAction(AssistantAction.NavigateBack) },
                                label = { Text("Zurück") },
                                leadingIcon = {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = AaZarSurfaceElevated,
                                    labelColor = AaZarTextPrimary
                                ),
                                modifier = Modifier.testTag("quick_action_back")
                            )
                            AssistChip(
                                onClick = { onExecuteAction(AssistantAction.NavigateHome) },
                                label = { Text("Home") },
                                leadingIcon = {
                                    Icon(Icons.Filled.Home, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = AaZarSurfaceElevated,
                                    labelColor = AaZarTextPrimary
                                ),
                                modifier = Modifier.testTag("quick_action_home")
                            )
                            AssistChip(
                                onClick = { onExecuteAction(AssistantAction.Scroll(forward = true)) },
                                label = { Text("Scroll runter") },
                                leadingIcon = {
                                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = AaZarSurfaceElevated,
                                    labelColor = AaZarTextPrimary
                                )
                            )
                            AssistChip(
                                onClick = { onExecuteAction(AssistantAction.Scroll(forward = false)) },
                                label = { Text("Scroll hoch") },
                                leadingIcon = {
                                    Icon(Icons.Filled.KeyboardArrowUp, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = AaZarSurfaceElevated,
                                    labelColor = AaZarTextPrimary
                                )
                            )
                            AssistChip(
                                onClick = { onExecuteAction(AssistantAction.Swipe(SwipeDirection.LEFT)) },
                                label = { Text("Wischen links") },
                                leadingIcon = {
                                    Icon(Icons.Filled.ChevronLeft, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = AaZarSurfaceElevated,
                                    labelColor = AaZarTextPrimary
                                )
                            )
                            AssistChip(
                                onClick = { onExecuteAction(AssistantAction.Swipe(SwipeDirection.RIGHT)) },
                                label = { Text("Wischen rechts") },
                                leadingIcon = {
                                    Icon(Icons.Filled.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = AaZarSurfaceElevated,
                                    labelColor = AaZarTextPrimary
                                )
                            )
                            AssistChip(
                                onClick = { onExecuteAction(AssistantAction.TapCoordinates(0.5f, 0.5f)) },
                                label = { Text("Tippen (Mitte)") },
                                leadingIcon = {
                                    Icon(Icons.Filled.TouchApp, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = AaZarSurfaceElevated,
                                    labelColor = AaZarTextPrimary
                                )
                            )
                            AssistChip(
                                onClick = onTriggerHopAround,
                                label = { Text("Herumspringen") },
                                leadingIcon = {
                                    Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = AaZarSurfaceElevated,
                                    labelColor = AaZarCyanAccent
                                ),
                                modifier = Modifier.testTag("quick_action_hop")
                            )
                            AssistChip(
                                onClick = { onExecuteAction(AssistantAction.HighlightText("aaZar")) },
                                label = { Text("Text markieren") },
                                leadingIcon = {
                                    Icon(Icons.Filled.FormatColorText, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = AaZarSurfaceElevated,
                                    labelColor = AaZarCyanAccent
                                ),
                                modifier = Modifier.testTag("quick_action_highlight")
                            )
                            AssistChip(
                                onClick = { onExecuteAction(AssistantAction.ToggleFlashlight(null)) },
                                label = { Text("Taschenlampe") },
                                leadingIcon = {
                                    Icon(Icons.Filled.FlashlightOn, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = AaZarSurfaceElevated,
                                    labelColor = AaZarBlueBright
                                ),
                                modifier = Modifier.testTag("quick_action_flashlight")
                            )
                            AssistChip(
                                onClick = { onExecuteAction(AssistantAction.ShowDeviceHealth) },
                                label = { Text("Gerätestatus") },
                                leadingIcon = {
                                    Icon(Icons.Filled.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = AaZarSurfaceElevated,
                                    labelColor = AaZarCyanAccent
                                ),
                                modifier = Modifier.testTag("quick_action_device_health")
                            )
                        }

                        if (state.supportedApps.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Alle Apps auf dem Handy (${state.supportedApps.size})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AaZarTextSecondary
                                )
                                FilledTonalButton(
                                    onClick = { showAllApps = !showAllApps },
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = AaZarSurfaceElevated,
                                        contentColor = AaZarBlueBright
                                    ),
                                    modifier = Modifier.testTag("home_toggle_all_apps_button")
                                ) {
                                    Text(if (showAllApps) "Weniger" else "Alle öffnen")
                                }
                            }

                            AnimatedVisibility(visible = showAllApps) {
                                OutlinedTextField(
                                    value = appSearchQuery,
                                    onValueChange = { appSearchQuery = it },
                                    placeholder = { Text("App suchen…", color = AaZarTextSecondary) },
                                    leadingIcon = {
                                        Icon(Icons.Filled.Search, contentDescription = null, tint = AaZarBlueBright)
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = AaZarBluePrimary,
                                        unfocusedBorderColor = AaZarOutline,
                                        focusedTextColor = AaZarTextPrimary,
                                        unfocusedTextColor = AaZarTextPrimary
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("home_app_search_input")
                                )
                            }

                            val displayedApps = remember(state.supportedApps, showAllApps, appSearchQuery) {
                                if (showAllApps) {
                                    val q = appSearchQuery.trim()
                                    if (q.isBlank()) state.supportedApps
                                    else state.supportedApps.filter {
                                        it.label.contains(q, ignoreCase = true) ||
                                            it.packageName.contains(q, ignoreCase = true)
                                    }
                                } else {
                                    state.supportedApps.take(8)
                                }
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                displayedApps.forEach { app ->
                                    AssistChip(
                                        onClick = { onExecuteAction(AssistantAction.OpenApp(app.label)) },
                                        label = { Text(app.label) },
                                        leadingIcon = {
                                            Icon(Icons.Filled.Apps, contentDescription = null, modifier = Modifier.size(15.dp))
                                        },
                                        colors = AssistChipDefaults.assistChipColors(
                                            containerColor = AaZarCharcoal,
                                            labelColor = AaZarBlueBright
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 6. Emergency Stop All Actions Button
            item {
                EmergencyStopButton(
                    onStopAll = onEmergencyStopAll,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
