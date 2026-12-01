package com.example.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.ai.GeminiChatService
import com.example.data.cloud.AssistantTone
import com.example.data.cloud.MemoryCategory
import com.example.ui.AaZarDashboardState
import com.example.ui.components.EmergencyStopButton
import com.example.ui.components.StatusPill
import com.example.ui.theme.AaZarBlueBright
import com.example.ui.theme.AaZarBlueContainer
import com.example.ui.theme.AaZarBluePrimary
import com.example.ui.theme.AaZarCharcoal
import com.example.ui.theme.AaZarCyanAccent
import com.example.ui.theme.AaZarDanger
import com.example.ui.theme.AaZarOutline
import com.example.ui.theme.AaZarSuccess
import com.example.ui.theme.AaZarSurface
import com.example.ui.theme.AaZarSurfaceElevated
import com.example.ui.theme.AaZarTextPrimary
import com.example.ui.theme.AaZarTextSecondary
import com.example.ui.theme.AaZarWarning
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsPrivacyScreen(
    state: AaZarDashboardState,
    onSelectGeminiModel: (String) -> Unit,
    onSavePersonalization: (String, AssistantTone, String, Int) -> Unit,
    onAddMemory: (String, MemoryCategory, Boolean) -> Unit,
    onToggleMemoryPinned: (String, Boolean) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onSignOut: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationListenerSettings: () -> Unit,
    onOpenUsageStatsSettings: () -> Unit,
    onToggleOverlay: (Boolean) -> Unit,
    onDotSizeChange: (Int) -> Unit,
    onToggleTts: (Boolean) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onToggleSaveHistory: (Boolean) -> Unit,
    onToggleAllowScreenAnalysis: (Boolean) -> Unit,
    onClearAllLocalData: () -> Unit,
    onEmergencyStopAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    var displayNameInput by rememberSaveable { mutableStateOf(state.userProfile.displayName) }
    var selectedTone by remember { mutableStateOf(state.userProfile.resolvedTone) }
    var customInstrInput by rememberSaveable { mutableStateOf(state.userProfile.customInstructions) }
    var noiseLevel by rememberSaveable { mutableIntStateOf(state.userProfile.noiseFilterLevel) }

    LaunchedEffect(
        state.userProfile.displayName,
        state.userProfile.assistantTone,
        state.userProfile.customInstructions,
        state.userProfile.noiseFilterLevel
    ) {
        displayNameInput = state.userProfile.displayName
        selectedTone = state.userProfile.resolvedTone
        customInstrInput = state.userProfile.customInstructions
        noiseLevel = state.userProfile.noiseFilterLevel
    }

    var newMemoryText by rememberSaveable { mutableStateOf("") }
    var newMemoryCategory by remember { mutableStateOf(MemoryCategory.FAKT) }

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
            // 0. Google Account & Cloud Sync
            item {
                SectionCard(title = "Google-Konto & Cloud-Sync") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Person,
                                contentDescription = "Angemeldetes Konto",
                                tint = AaZarCyanAccent
                            )
                            Column {
                                Text(
                                    text = state.userProfile.displayName.ifBlank { "Google-Konto verbunden" },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = AaZarTextPrimary
                                )
                                Text(
                                    text = state.currentUserEmail ?: "UID: ${state.currentUserId.take(12)}…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AaZarTextSecondary
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = onSignOut,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AaZarDanger),
                            border = BorderStroke(1.dp, AaZarDanger.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("settings_sign_out_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Abmelden")
                        }
                    }
                    Text(
                        text = "Deine Erinnerungen, Vorlieben und der Chat-Verlauf werden sicher in Firebase Firestore synchronisiert.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AaZarTextSecondary
                    )
                }
            }

            // 1. Personalization & Adaptive Audio Noise Filter
            item {
                SectionCard(title = "KI-Personalisierung & Störgeräusch-Filter") {
                    OutlinedTextField(
                        value = displayNameInput,
                        onValueChange = { displayNameInput = it },
                        label = { Text("Wie soll aaZar dich nennen?") },
                        singleLine = true,
                        colors = settingsFieldColors(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_display_name_input")
                    )

                    Text(
                        text = "Gesprächsstil von aaZar",
                        style = MaterialTheme.typography.labelLarge,
                        color = AaZarTextPrimary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AssistantTone.entries.forEach { tone ->
                            FilterChip(
                                selected = selectedTone == tone,
                                onClick = { selectedTone = tone },
                                label = { Text(tone.germanTitle) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AaZarBlueContainer,
                                    selectedLabelColor = AaZarBlueBright
                                )
                            )
                        }
                    }

                    OutlinedTextField(
                        value = customInstrInput,
                        onValueChange = { customInstrInput = it },
                        label = { Text("Eigene Regeln / Hinweise für die KI") },
                        placeholder = { Text("z. B. Antworte kurz, erinnere mich abends ans Lernen…", color = AaZarTextSecondary) },
                        maxLines = 3,
                        colors = settingsFieldColors(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_custom_instructions_input")
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val levelLabel = when (noiseLevel) {
                            1 -> "Locker (ruhige Räume)"
                            3 -> "Streng (laute Umgebung / TV / Straße)"
                            else -> "Ausgewogen (Standard)"
                        }
                        Text(
                            text = "Sprache-vs-Geräusch-Filter: Stufe $noiseLevel – $levelLabel",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AaZarTextPrimary
                        )
                        Slider(
                            value = noiseLevel.toFloat(),
                            onValueChange = { noiseLevel = it.roundToInt().coerceIn(1, 3) },
                            valueRange = 1f..3f,
                            steps = 1,
                            colors = SliderDefaults.colors(
                                thumbColor = AaZarCyanAccent,
                                activeTrackColor = AaZarBluePrimary
                            )
                        )
                    }

                    Button(
                        onClick = {
                            onSavePersonalization(displayNameInput, selectedTone, customInstrInput, noiseLevel)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AaZarBluePrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_save_personalization_button")
                    ) {
                        Text("Personalisierung & Filter speichern")
                    }
                }
            }

            // 2. Long-Term Memory Manager (Cloud)
            item {
                SectionCard(title = "Langzeit-Gedächtnis (${state.memories.size})") {
                    Text(
                        text = "aaZar merkt sich wichtige Dinge automatisch aus Gesprächen oder du trägst sie hier direkt ein.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AaZarTextSecondary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newMemoryText,
                            onValueChange = { newMemoryText = it },
                            placeholder = { Text("Neuen Fakt merken…", color = AaZarTextSecondary) },
                            singleLine = true,
                            colors = settingsFieldColors(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_new_memory_input")
                        )
                        FilledTonalButton(
                            onClick = {
                                if (newMemoryText.isNotBlank()) {
                                    onAddMemory(newMemoryText, newMemoryCategory, false)
                                    newMemoryText = ""
                                }
                            },
                            enabled = newMemoryText.isNotBlank(),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = AaZarBlueContainer,
                                contentColor = AaZarCyanAccent
                            ),
                            modifier = Modifier
                                .height(52.dp)
                                .testTag("settings_add_memory_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Merker hinzufügen")
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MemoryCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = newMemoryCategory == cat,
                                onClick = { newMemoryCategory = cat },
                                label = { Text(cat.germanTitle) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AaZarBlueContainer,
                                    selectedLabelColor = AaZarCyanAccent
                                )
                            )
                        }
                    }

                    if (state.memories.isEmpty()) {
                        Text(
                            text = "Noch keine gespeicherten Erinnerungen. Schreib z. B. im Chat: „Merk dir dass ich montags Training habe.“",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AaZarTextSecondary
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.memories.take(15).forEach { memory ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = AaZarSurfaceElevated,
                                    border = BorderStroke(
                                        1.dp,
                                        if (memory.pinned) AaZarCyanAccent.copy(alpha = 0.6f) else AaZarOutline
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            modifier = Modifier.weight(1f),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Psychology,
                                                contentDescription = null,
                                                tint = if (memory.pinned) AaZarCyanAccent else AaZarBlueBright,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Column {
                                                Text(
                                                    text = memory.resolvedCategory.germanTitle,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = AaZarCyanAccent
                                                )
                                                Text(
                                                    text = memory.content,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = AaZarTextPrimary
                                                )
                                            }
                                        }
                                        Row {
                                            IconButton(
                                                onClick = { onToggleMemoryPinned(memory.id, !memory.pinned) }
                                            ) {
                                                Icon(
                                                    imageVector = if (memory.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                                    contentDescription = if (memory.pinned) "Lösen" else "Anheften",
                                                    tint = if (memory.pinned) AaZarCyanAccent else AaZarTextSecondary
                                                )
                                            }
                                            IconButton(
                                                onClick = { onDeleteMemory(memory.id) }
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Delete,
                                                    contentDescription = "Erinnerung löschen",
                                                    tint = AaZarDanger
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Gemini Connection Status
            item {
                SectionCard(title = "Gemini-Verbindungsstatus") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (state.aiStatus.isAppCheckActive) Icons.Filled.CloudDone else Icons.Filled.CloudOff,
                                contentDescription = "Gemini Status",
                                tint = if (state.aiStatus.isAppCheckActive) AaZarSuccess else AaZarWarning
                            )
                            Column {
                                Text(
                                    text = state.aiStatus.modeTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = AaZarTextPrimary
                                )
                                Text(
                                    text = "Modell: ${state.aiStatus.modelName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AaZarCyanAccent
                                )
                            }
                        }
                        StatusPill(
                            label = if (state.aiStatus.isAppCheckActive) "Verbunden" else "Prüfen",
                            active = state.aiStatus.isAppCheckActive,
                            accentColor = if (state.aiStatus.isAppCheckActive) AaZarSuccess else AaZarWarning
                        )
                    }
                    Text(
                        text = state.aiStatus.statusDetail + " Es sind keine privaten API-Schlüssel im APK-Code eingebettet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AaZarTextSecondary
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Bevorzugtes kostenloses Gemini-Modell",
                            style = MaterialTheme.typography.labelLarge,
                            color = AaZarTextPrimary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val primarySelected = state.settings.preferredGeminiModel == GeminiChatService.PRIMARY_MODEL
                            val liteSelected = state.settings.preferredGeminiModel == GeminiChatService.FALLBACK_MODEL
                            FilterChip(
                                selected = primarySelected,
                                onClick = { onSelectGeminiModel(GeminiChatService.PRIMARY_MODEL) },
                                label = { Text("3.8-flash (Standard)") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AaZarBlueContainer,
                                    selectedLabelColor = AaZarBlueBright
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("model_chip_flash")
                            )
                            FilterChip(
                                selected = liteSelected,
                                onClick = { onSelectGeminiModel(GeminiChatService.FALLBACK_MODEL) },
                                label = { Text("3.5-flash-lite (Ausweich)") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AaZarBlueContainer,
                                    selectedLabelColor = AaZarCyanAccent
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("model_chip_lite")
                            )
                        }
                    }
                }
            }

            // 4. Permissions Overview
            item {
                SectionCard(title = "Berechtigungsübersicht") {
                    PermissionRow(
                        icon = Icons.Filled.Mic,
                        title = "Mikrofon (Spracheingabe)",
                        description = "Für Sprache-zu-Text und optionales Aktivierungswort „aaZar“.",
                        granted = state.permissions.microphoneGranted,
                        actionLabel = if (state.permissions.microphoneGranted) "Erteilt" else "Erlauben",
                        onAction = onRequestMicPermission,
                        testTag = "perm_mic_button"
                    )
                    PermissionRow(
                        icon = Icons.Filled.Layers,
                        title = "Über anderen Apps einblenden",
                        description = "Zeigt den kleinen blauen schwebenden Punkt über anderen Apps.",
                        granted = state.permissions.overlayGranted,
                        actionLabel = if (state.permissions.overlayGranted) "Einstellung" else "Freigeben",
                        onAction = onOpenOverlaySettings,
                        testTag = "perm_overlay_button"
                    )
                    PermissionRow(
                        icon = Icons.Filled.AccessibilityNew,
                        title = "Bedienungshilfe (AccessibilityService)",
                        description = "Ermöglicht Tippen, Wischen, Scrollen, Zurück und Home auf Befehl.",
                        granted = state.isAccessibilityConnected,
                        actionLabel = if (state.isAccessibilityConnected) "Aktiv" else "Öffnen",
                        onAction = onOpenAccessibilitySettings,
                        testTag = "perm_accessibility_button"
                    )
                    PermissionRow(
                        icon = Icons.Filled.Notifications,
                        title = "Benachrichtigungen",
                        description = "Zeigt sichtbare Hinweise für aktive Mikrofon-, Aufnahme- oder Overlay-Dienste.",
                        granted = state.permissions.notificationsGranted,
                        actionLabel = if (state.permissions.notificationsGranted) "Erteilt" else "Erlauben",
                        onAction = onRequestNotificationPermission,
                        testTag = "perm_notif_button"
                    )
                    PermissionRow(
                        icon = Icons.Filled.NotificationsActive,
                        title = "Benachrichtigungen checken",
                        description = "Erlaubt aaZar, eingehende Handy-Mitteilungen anderer Apps zu lesen und vorzulesen.",
                        granted = state.permissions.notificationListenerEnabled,
                        actionLabel = if (state.permissions.notificationListenerEnabled) "Aktiv" else "Freigeben",
                        onAction = onOpenNotificationListenerSettings,
                        testTag = "perm_notif_listener_button"
                    )
                    PermissionRow(
                        icon = Icons.Filled.QueryStats,
                        title = "App-Nutzungsstatistiken",
                        description = "Zeigt Bildschirmzeit, meistgenutzte Apps und Live-Statistiken.",
                        granted = state.permissions.usageStatsGranted,
                        actionLabel = if (state.permissions.usageStatsGranted) "Aktiv" else "Freigeben",
                        onAction = onOpenUsageStatsSettings,
                        testTag = "perm_usage_stats_button"
                    )
                }
            }

            // 5. Floating Blue Dot Settings
            item {
                SectionCard(title = "Schwebender Assistent (blauer Punkt)") {
                    SettingSwitchRow(
                        title = "Schwebenden blauen Punkt anzeigen",
                        subtitle = if (state.permissions.overlayGranted) {
                            "Verschiebbar, antippen für Schnellmenü & Stopptaste."
                        } else {
                            "Bitte oben zuerst die Overlay-Berechtigung freigeben."
                        },
                        checked = state.isOverlayActive,
                        onCheckedChange = onToggleOverlay,
                        testTag = "settings_overlay_switch"
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Punktgröße: ${state.settings.floatingDotSizeDp} dp",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AaZarTextPrimary
                        )
                        Slider(
                            value = state.settings.floatingDotSizeDp.toFloat(),
                            onValueChange = { onDotSizeChange(it.roundToInt()) },
                            valueRange = 44f..72f,
                            colors = SliderDefaults.colors(
                                thumbColor = AaZarCyanAccent,
                                activeTrackColor = AaZarBluePrimary
                            )
                        )
                    }
                }
            }

            // 6. Voice & Wake Word Settings
            item {
                SectionCard(title = "Sprache & Aktivierungswort") {
                    SettingSwitchRow(
                        title = "Antworten vorlesen (Text-zu-Sprache)",
                        subtitle = "aaZar liest erkannte Aktionen und Hinweise auf Deutsch vor.",
                        checked = state.settings.ttsResponsesEnabled,
                        onCheckedChange = onToggleTts,
                        testTag = "settings_tts_switch"
                    )
                    SettingSwitchRow(
                        title = "Aktivierungswort „aaZar“ (Vordergrunddienst)",
                        subtitle = "Läuft sichtbar mit Benachrichtigung und Störgeräusch-Filter.",
                        checked = state.settings.wakeWordEnabled,
                        onCheckedChange = onToggleWakeWord,
                        testTag = "settings_wakeword_switch"
                    )
                }
            }

            // 7. Privacy Center
            item {
                SectionCard(title = "Datenschutzbereich") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Security,
                            contentDescription = null,
                            tint = AaZarSuccess
                        )
                        Text(
                            text = "Bestätigungspflicht für sensible Aktionen ist immer aktiv (Nachrichten, Käufe, Löschen, Systemeinstellungen, Sicherheitsdialoge).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AaZarTextPrimary
                        )
                    }

                    SettingSwitchRow(
                        title = "Befehlsverlauf lokal speichern",
                        subtitle = "Speichert Befehle lokal in Room sowie Chat & Erinnerungen in deinem Google-Konto.",
                        checked = state.settings.saveCommandHistory,
                        onCheckedChange = onToggleSaveHistory,
                        testTag = "privacy_history_switch"
                    )

                    SettingSwitchRow(
                        title = "Bildschirmkontext-Analyse (auch in Drittanbieter-Apps)",
                        subtitle = "Bildschirmaufnahmen bleiben nur temporär im RAM und werden nie als Bilddatei gespeichert.",
                        checked = state.settings.allowScreenContextAnalysis,
                        onCheckedChange = onToggleAllowScreenAnalysis,
                        testTag = "privacy_screen_switch"
                    )

                    OutlinedButton(
                        onClick = onClearAllLocalData,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AaZarDanger),
                        border = BorderStroke(1.dp, AaZarDanger.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("privacy_wipe_all_button")
                    ) {
                        Icon(Icons.Filled.DeleteForever, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Alle Daten, Erinnerungen & Verlauf löschen")
                    }
                }
            }

            // 8. Install Guide on Android Phone
            item {
                SectionCard(title = "Installation auf deinem Android-Handy") {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.InstallMobile,
                            contentDescription = null,
                            tint = AaZarBlueBright
                        )
                        Text(
                            text = "1. Pushe das Projekt zu GitHub und lade das fertige APK aus dem Workflow-Artefakt.\n" +
                                "2. Installiere die APK auf deinem Android-Handy und melde dich mit deinem Google-Konto an.\n" +
                                "3. Aktiviere in den Einstellungen: Mikrofon, Overlay-Berechtigung und Bedienungshilfe.",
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

@Composable
private fun settingsFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = AaZarBluePrimary,
    unfocusedBorderColor = AaZarOutline,
    focusedTextColor = AaZarTextPrimary,
    unfocusedTextColor = AaZarTextPrimary,
    focusedContainerColor = AaZarCharcoal,
    unfocusedContainerColor = AaZarCharcoal
)

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = AaZarSurface,
        border = BorderStroke(1.dp, AaZarOutline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = AaZarBlueBright
            )
            content()
        }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (granted) AaZarSuccess else AaZarBlueBright,
                modifier = Modifier.size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = AaZarTextPrimary
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AaZarTextSecondary
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        FilledTonalButton(
            onClick = onAction,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = if (granted) AaZarSuccess.copy(alpha = 0.16f) else AaZarBlueContainer,
                contentColor = if (granted) AaZarSuccess else AaZarBlueBright
            ),
            modifier = Modifier.testTag(testTag)
        ) {
            Text(actionLabel)
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = AaZarTextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = AaZarTextSecondary
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = AaZarBluePrimary),
            modifier = Modifier.testTag(testTag)
        )
    }
}
