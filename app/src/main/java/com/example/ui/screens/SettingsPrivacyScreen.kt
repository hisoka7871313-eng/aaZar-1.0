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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.ai.GeminiChatService
import com.example.ui.AaZarDashboardState
import com.example.ui.components.EmergencyStopButton
import com.example.ui.components.StatusPill
import com.example.ui.theme.AaZarBlueBright
import com.example.ui.theme.AaZarBlueContainer
import com.example.ui.theme.AaZarBluePrimary
import com.example.ui.theme.AaZarCyanAccent
import com.example.ui.theme.AaZarDanger
import com.example.ui.theme.AaZarOutline
import com.example.ui.theme.AaZarSuccess
import com.example.ui.theme.AaZarSurface
import com.example.ui.theme.AaZarTextPrimary
import com.example.ui.theme.AaZarTextSecondary
import com.example.ui.theme.AaZarWarning
import kotlin.math.roundToInt

@Composable
fun SettingsPrivacyScreen(
    state: AaZarDashboardState,
    onSelectGeminiModel: (String) -> Unit,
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
            // 1. Gemini Connection Status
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
                        Text(
                            text = "Beide Modelle nutzen das kostenlose Free-Tier (keine Abrechnung). Bei Tageslimit oder Überlastung wechselt aaZar automatisch auf ${GeminiChatService.FALLBACK_MODEL}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AaZarTextSecondary
                        )
                    }
                }
            }

            // 2. Permissions Overview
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
                        description = "Zeigt sichtbare Hinweise für aktive Mikrofon- oder Overlay-Dienste.",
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

            // 3. Floating Blue Dot Settings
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

            // 4. Voice & Wake Word Settings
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
                        subtitle = "Läuft sichtbar mit Benachrichtigung, da Android dauerhaftes Hintergrund-Lauschen einschränkt.",
                        checked = state.settings.wakeWordEnabled,
                        onCheckedChange = onToggleWakeWord,
                        testTag = "settings_wakeword_switch"
                    )
                }
            }

            // 5. Privacy Center (Datenschutzbereich)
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
                        subtitle = "Speichert Befehle nur lokal auf diesem Gerät (Room-Datenbank).",
                        checked = state.settings.saveCommandHistory,
                        onCheckedChange = onToggleSaveHistory,
                        testTag = "privacy_history_switch"
                    )

                    SettingSwitchRow(
                        title = "Freiwillige Bildschirmkontext-Analyse erlauben",
                        subtitle = "Bildschirmaufnahmen werden niemals dauerhaft gespeichert, sondern sofort aus dem RAM entfernt.",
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
                        Text("Alle lokalen Daten & Speicher löschen")
                    }
                }
            }

            // 6. Install Guide on Android Phone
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
                            text = "1. Öffne in Google AI Studio das Menü/Einstellungen und wähle „APK exportieren“ (oder ZIP/GitHub-Export).\n" +
                                "2. Lade die erzeugte APK-Datei auf dein Android-Handy herunter und tippe darauf (Installation aus dieser Quelle ggf. erlauben).\n" +
                                "3. Öffne aaZar und aktiviere in dieser Reihenfolge: Mikrofon, Overlay-Berechtigung und Bedienungshilfe.",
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
