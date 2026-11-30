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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.CommandHistoryEntity
import com.example.ui.components.StatusPill
import com.example.ui.theme.AaZarBlueBright
import com.example.ui.theme.AaZarCyanAccent
import com.example.ui.theme.AaZarOutline
import com.example.ui.theme.AaZarSurface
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
    onDeleteEntry: (Long) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dateFormat = remember { SimpleDateFormat("dd.MM. HH:mm", Locale.GERMAN) }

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
