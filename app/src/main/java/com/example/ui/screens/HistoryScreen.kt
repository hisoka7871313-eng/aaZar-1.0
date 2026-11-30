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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.CommandHistoryEntity
import com.example.notifications.DeviceNotificationItem
import com.example.system.DeviceStatsSummary
import com.example.ui.components.StatusPill
import com.example.ui.theme.AaZarBlueBright
import com.example.ui.theme.AaZarBlueContainer
import com.example.ui.theme.AaZarBluePrimary
import com.example.ui.theme.AaZarCharcoal
import com.example.ui.theme.AaZarCyanAccent
import com.example.ui.theme.AaZarOutline
import com.example.ui.theme.AaZarSuccess
import com.example.ui.theme.AaZarSurface
import com.example.ui.theme.AaZarSurfaceElevated
import com.example.ui.theme.AaZarTextMuted
import com.example.ui.theme.AaZarTextPrimary
import com.example.ui.theme.AaZarTextSecondary
import com.example.ui.theme.AaZarWarning
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    history: List<CommandHistoryEntity>,
    saveHistoryEnabled: Boolean,
    deviceStats: DeviceStatsSummary,
    notifications: List<DeviceNotificationItem>,
    notificationListenerEnabled: Boolean,
    onOpenUsageStatsSettings: () -> Unit,
    onOpenNotificationListenerSettings: () -> Unit,
    onRefreshStats: () -> Unit,
    onDeleteEntry: (Long) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dateFormat = remember { SimpleDateFormat("dd.MM. HH:mm", Locale.GERMAN) }
    val timeOnlyFormat = remember { SimpleDateFormat("HH:mm", Locale.GERMAN) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Live Device & App Usage Statistics Card
            item {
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
                                    contentDescription = "Statistiken",
                                    tint = AaZarCyanAccent
                                )
                                Text(
                                    text = "App- & Systemstatistiken",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = AaZarTextPrimary
                                )
                            }
                            FilledTonalButton(
                                onClick = onRefreshStats,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = AaZarBlueContainer,
                                    contentColor = AaZarBlueBright
                                ),
                                modifier = Modifier.testTag("stats_refresh_button")
                            ) {
                                Text("Aktualisieren")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatTile(
                                label = "Bildschirmzeit heute",
                                value = if (deviceStats.usageAccessGranted) deviceStats.formattedTotalScreenTime else "Gesperrt",
                                modifier = Modifier.weight(1f)
                            )
                            StatTile(
                                label = "Erreichbare Apps",
                                value = "${deviceStats.installedLaunchableAppsCount}",
                                modifier = Modifier.weight(1f)
                            )
                            StatTile(
                                label = "Mitteilungen",
                                value = "${deviceStats.activeNotificationsCount}",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (!deviceStats.usageAccessGranted) {
                            OutlinedButton(
                                onClick = onOpenUsageStatsSettings,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("stats_grant_usage_button")
                            ) {
                                Text("Nutzungsstatistiken für Top-Apps freigeben")
                            }
                        } else if (deviceStats.topAppsToday.isEmpty()) {
                            Text(
                                text = "Heute wurden noch keine längeren App-Nutzungszeiten aufgezeichnet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AaZarTextSecondary
                            )
                        } else {
                            val maxMs = deviceStats.topAppsToday.maxOf { it.totalForegroundMs }.coerceAtLeast(1L)
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Meistgenutzte Apps heute",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = AaZarBlueBright
                                )
                                deviceStats.topAppsToday.take(5).forEach { app ->
                                    val progress = (app.totalForegroundMs.toFloat() / maxMs.toFloat()).coerceIn(0.05f, 1f)
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = app.appLabel,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = AaZarTextPrimary
                                            )
                                            Text(
                                                text = app.formattedDuration,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = AaZarCyanAccent
                                            )
                                        }
                                        LinearProgressIndicator(
                                            progress = { progress },
                                            color = AaZarBluePrimary,
                                            trackColor = AaZarCharcoal,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Active Device Notifications Summary Card
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = AaZarSurface,
                    border = BorderStroke(1.dp, AaZarOutline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                    imageVector = Icons.Filled.NotificationsActive,
                                    contentDescription = "Benachrichtigungen",
                                    tint = if (notificationListenerEnabled) AaZarSuccess else AaZarWarning
                                )
                                Text(
                                    text = "Aktive Benachrichtigungen",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = AaZarTextPrimary
                                )
                            }
                            StatusPill(
                                label = if (notificationListenerEnabled) "${notifications.size} aktiv" else "Aus",
                                active = notificationListenerEnabled,
                                accentColor = if (notificationListenerEnabled) AaZarSuccess else AaZarWarning
                            )
                        }

                        if (!notificationListenerEnabled) {
                            OutlinedButton(
                                onClick = onOpenNotificationListenerSettings,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("history_enable_notif_listener_button")
                            ) {
                                Text("Benachrichtigungszugriff aktivieren")
                            }
                        } else if (notifications.isEmpty()) {
                            Text(
                                text = "Keine aktiven Benachrichtigungen von anderen Apps.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AaZarTextSecondary
                            )
                        } else {
                            notifications.take(5).forEach { notif ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = AaZarSurfaceElevated
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = notif.appName,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = AaZarCyanAccent
                                            )
                                            Text(
                                                text = timeOnlyFormat.format(Date(notif.postTime)),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AaZarTextMuted
                                            )
                                        }
                                        Text(
                                            text = notif.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = AaZarTextPrimary
                                        )
                                        if (notif.text.isNotBlank()) {
                                            Text(
                                                text = notif.text,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = AaZarTextSecondary,
                                                maxLines = 2
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Command History Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Befehlsverlauf",
                            style = MaterialTheme.typography.headlineMedium,
                            color = AaZarTextPrimary
                        )
                        Text(
                            text = if (saveHistoryEnabled) {
                                "${history.size} lokal gespeicherte Einträge"
                            } else {
                                "Verlaufsspeicherung im Datenschutzbereich pausiert"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = AaZarTextSecondary
                        )
                    }

                    if (history.isNotEmpty()) {
                        OutlinedButton(
                            onClick = onClearAll,
                            modifier = Modifier.testTag("clear_history_button")
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Alle löschen")
                        }
                    }
                }
            }

            if (history.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = AaZarSurface,
                        border = BorderStroke(1.dp, AaZarOutline)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.History,
                                contentDescription = null,
                                tint = AaZarBlueBright,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = "Noch keine Befehle im Verlauf",
                                style = MaterialTheme.typography.titleMedium,
                                color = AaZarTextPrimary
                            )
                            Text(
                                text = "Sprich oder tippe einen Befehl an aaZar, um ihn hier transparent nachzuverfolgen.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AaZarTextSecondary
                            )
                        }
                    }
                }
            } else {
                items(history, key = { it.id }) { item ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = AaZarSurface,
                        border = BorderStroke(1.dp, AaZarOutline)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = dateFormat.format(Date(item.timestamp)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AaZarTextMuted
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (item.wasSensitive) {
                                        StatusPill(
                                            label = "Sensibel",
                                            active = true,
                                            accentColor = AaZarWarning
                                        )
                                    }
                                    if (item.wasPlaceholderAi) {
                                        StatusPill(
                                            label = "Vorschau",
                                            active = true,
                                            accentColor = AaZarCyanAccent
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteEntry(item.id) },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Delete,
                                            contentDescription = "Eintrag löschen",
                                            tint = AaZarTextSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            Text(
                                text = "„${item.commandText}“",
                                style = MaterialTheme.typography.titleMedium,
                                color = AaZarTextPrimary
                            )
                            Text(
                                text = "Aktion: ${item.recognizedIntent}",
                                style = MaterialTheme.typography.labelLarge,
                                color = AaZarBlueBright
                            )
                            Text(
                                text = item.assistantResponse,
                                style = MaterialTheme.typography.bodyMedium,
                                color = AaZarTextSecondary
                            )
                            Text(
                                text = "Status: ${item.executionStatus}",
                                style = MaterialTheme.typography.labelSmall,
                                color = AaZarCyanAccent
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = AaZarSurfaceElevated,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = AaZarCyanAccent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = AaZarTextSecondary
            )
        }
    }
}
