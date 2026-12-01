package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.ScreenshotMonitor
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.ai.AssistantAction
import com.example.ui.AaZarDashboardState
import com.example.ui.ScreenAnalysisUiState
import com.example.ui.components.FirebasePreviewNoticeBanner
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScreenUnderstandScreen(
    state: AaZarDashboardState,
    onRequestContinuousScreenCapture: () -> Unit,
    onStopContinuousScreenCapture: () -> Unit,
    onPickScreenshotFromGallery: () -> Unit,
    onCaptureUiSummary: () -> Unit,
    onAnalyzeScreen: (String) -> Unit,
    onClearCapturedScreen: () -> Unit,
    onExecuteSuggestion: (AssistantAction, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var question by rememberSaveable { mutableStateOf("") }
    val liveSnap = state.liveScreenSnapshot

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
            // Live Continuous Accessibility Screen Vision Card (NO confirmation popups needed)
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = AaZarSurface,
                    border = BorderStroke(1.dp, AaZarBluePrimary.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Visibility,
                                    contentDescription = "Live-Bildschirm",
                                    tint = if (state.isAccessibilityConnected) AaZarSuccess else AaZarCyanAccent
                                )
                                Text(
                                    text = "Live-Bildschirmerkennung",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = AaZarTextPrimary
                                )
                            }
                            StatusPill(
                                label = if (state.isAccessibilityConnected) "Dauerhaft aktiv" else "Bedienungshilfe aus",
                                active = state.isAccessibilityConnected,
                                accentColor = AaZarSuccess
                            )
                        }

                        Text(
                            text = if (state.isAccessibilityConnected) {
                                "aaZar liest über die Bedienungshilfe laufend alle sichtbaren Texte und drückbaren Buttons automatisch mit – ohne ständige Bestätigung."
                            } else {
                                "Aktiviere unter System -> Bedienungshilfe, damit aaZar deinen Bildschirm dauerhaft mitlesen und Buttons drücken kann."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = AaZarTextSecondary
                        )

                        if (liveSnap != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = AaZarCharcoal
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "${liveSnap.fullTextLines.size} Textzeilen • ${liveSnap.clickableElements.size} Buttons erkannt",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = AaZarCyanAccent
                                    )
                                    if (liveSnap.fullTextLines.isNotEmpty()) {
                                        Text(
                                            text = liveSnap.fullTextLines.take(8).joinToString("\n"),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AaZarTextPrimary,
                                            maxLines = 6
                                        )
                                    }
                                }
                            }

                            if (liveSnap.clickableElements.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    liveSnap.clickableElements.take(6).forEach { el ->
                                        AssistChip(
                                            onClick = {
                                                onExecuteSuggestion(
                                                    AssistantAction.TapCoordinates(el.centerXRatio, el.centerYRatio),
                                                    false
                                                )
                                            },
                                            label = { Text(el.label.take(20)) },
                                            leadingIcon = {
                                                Icon(Icons.Filled.TouchApp, contentDescription = null, modifier = Modifier.size(14.dp))
                                            },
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
                }
            }

            item {
                FirebasePreviewNoticeBanner(
                    isAppCheckActive = state.aiStatus.isAppCheckActive,
                    modelName = state.aiStatus.modelName
                )
            }

            // Voluntary Share Triggers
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
                                text = "1. Dauerhafte Bildschirmaufnahme (Drittanbieter-Apps)",
                                style = MaterialTheme.typography.titleMedium,
                                color = AaZarTextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            StatusPill(
                                label = if (state.isContinuousCaptureActive) "3.-App-Aufnahme aktiv" else "Inaktiv",
                                active = state.isContinuousCaptureActive,
                                accentColor = AaZarSuccess
                            )
                        }

                        Text(
                            text = "Nach einmaliger Android-Freigabe sieht aaZar den Bildschirm dauerhaft auch in fremden Apps im RAM (ohne Dateien zu speichern) – bis du Stopp drückst.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AaZarTextSecondary
                        )

                        Button(
                            onClick = {
                                if (state.isContinuousCaptureActive) {
                                    onStopContinuousScreenCapture()
                                } else {
                                    onRequestContinuousScreenCapture()
                                }
                            },
                            enabled = state.settings.allowScreenContextAnalysis,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.isContinuousCaptureActive) AaZarDanger else AaZarBluePrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("share_screen_capture_button")
                        ) {
                            Icon(Icons.Filled.ScreenshotMonitor, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (state.isContinuousCaptureActive) {
                                    "Dauerhafte Aufnahme stoppen"
                                } else {
                                    "Dauerhafte Aufnahme starten (Drittanbieter-Apps)"
                                }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilledTonalButton(
                                onClick = onPickScreenshotFromGallery,
                                enabled = state.settings.allowScreenContextAnalysis,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = AaZarBlueContainer,
                                    contentColor = AaZarBlueBright
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("pick_screenshot_button")
                            ) {
                                Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Screenshot")
                            }

                            FilledTonalButton(
                                onClick = onCaptureUiSummary,
                                enabled = state.settings.allowScreenContextAnalysis,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = AaZarSurfaceElevated,
                                    contentColor = AaZarTextPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("capture_ui_tree_button")
                            ) {
                                Icon(Icons.Filled.AccessibilityNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("UI-Texte")
                            }
                        }

                        state.captureStatusMessage?.let { status ->
                            Text(
                                text = status,
                                style = MaterialTheme.typography.bodyMedium,
                                color = AaZarCyanAccent
                            )
                        }
                    }
                }
            }

            // In-memory Bitmap / UI Tree Preview
            if (state.capturedBitmap != null || !state.voluntaryUiTreeSummary.isNullOrBlank()) {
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
                                    text = "Temporärer Kontext (nur RAM)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = AaZarTextPrimary
                                )
                                OutlinedButton(
                                    onClick = onClearCapturedScreen,
                                    modifier = Modifier.testTag("clear_screen_memory_button")
                                ) {
                                    Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Löschen")
                                }
                            }

                            state.capturedBitmap?.let { bmp ->
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Freigegebene Bildschirmaufnahme",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(210.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                            }

                            state.voluntaryUiTreeSummary?.let { tree ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = AaZarCharcoal
                                ) {
                                    Text(
                                        text = tree,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AaZarTextSecondary,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Question + Analyze Button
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
                            text = "2. Kontext mit aaZar auswerten",
                            style = MaterialTheme.typography.titleMedium,
                            color = AaZarTextPrimary
                        )
                        OutlinedTextField(
                            value = question,
                            onValueChange = { question = it },
                            placeholder = {
                                Text("Optionale Frage: z. B. „Was soll ich hier antippen?“", color = AaZarTextSecondary)
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AaZarBluePrimary,
                                unfocusedBorderColor = AaZarOutline,
                                focusedTextColor = AaZarTextPrimary,
                                unfocusedTextColor = AaZarTextPrimary,
                                focusedContainerColor = AaZarCharcoal,
                                unfocusedContainerColor = AaZarCharcoal
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("screen_question_input")
                        )

                        Button(
                            onClick = { onAnalyzeScreen(question) },
                            enabled = state.settings.allowScreenContextAnalysis &&
                                state.screenAnalysisState !is ScreenAnalysisUiState.Analyzing,
                            colors = ButtonDefaults.buttonColors(containerColor = AaZarBluePrimary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("analyze_screen_button")
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Bildschirm analysieren")
                        }
                    }
                }
            }

            // Analysis Result & Suggested Safe Actions
            when (val analysis = state.screenAnalysisState) {
                ScreenAnalysisUiState.Idle -> Unit
                ScreenAnalysisUiState.Analyzing -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = AaZarBlueBright)
                        }
                    }
                }
                is ScreenAnalysisUiState.Error -> {
                    item {
                        Text(
                            text = analysis.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = AaZarDanger
                        )
                    }
                }
                is ScreenAnalysisUiState.Success -> {
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = AaZarSurface,
                            border = BorderStroke(1.dp, AaZarBluePrimary.copy(alpha = 0.5f))
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Kontext-Zusammenfassung",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = AaZarCyanAccent
                                )
                                Text(
                                    text = analysis.result.contextSummary,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = AaZarTextPrimary
                                )
                            }
                        }
                    }

                    items(analysis.result.suggestions) { suggestion ->
                        Card(
                            onClick = { onExecuteSuggestion(suggestion.action, suggestion.isSensitive) },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = AaZarSurfaceElevated),
                            border = BorderStroke(1.dp, AaZarOutline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = suggestion.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = AaZarTextPrimary
                                    )
                                    Text(
                                        text = suggestion.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = AaZarTextSecondary
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Ausführen",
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
}
