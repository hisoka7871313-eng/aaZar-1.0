package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ScreenshotMonitor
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

@Composable
fun ScreenUnderstandScreen(
    state: AaZarDashboardState,
    onRequestScreenCapture: () -> Unit,
    onPickScreenshotFromGallery: () -> Unit,
    onCaptureUiSummary: () -> Unit,
    onAnalyzeScreen: (String) -> Unit,
    onClearCapturedScreen: () -> Unit,
    onExecuteSuggestion: (AssistantAction, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var question by rememberSaveable { mutableStateOf("") }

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
            // Consent & Privacy Guarantee Card
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = AaZarSurface,
                    border = BorderStroke(1.dp, AaZarBluePrimary.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = "Datenschutzgarantie",
                            tint = AaZarSuccess,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Freiwilliges Bildschirmverständnis",
                                style = MaterialTheme.typography.titleMedium,
                                color = AaZarTextPrimary
                            )
                            Text(
                                text = "Bildschirmaufnahmen erfolgen nur nach deiner ausdrücklichen Zustimmung im Systemdialog, bleiben ausschließlich temporär im Arbeitsspeicher und werden nicht gespeichert.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AaZarTextSecondary
                            )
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
                        Text(
                            text = "1. Kontext freiwillig bereitstellen",
                            style = MaterialTheme.typography.titleMedium,
                            color = AaZarTextPrimary
                        )

                        Button(
                            onClick = onRequestScreenCapture,
                            enabled = state.settings.allowScreenContextAnalysis,
                            colors = ButtonDefaults.buttonColors(containerColor = AaZarBluePrimary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("share_screen_capture_button")
                        ) {
                            Icon(Icons.Filled.ScreenshotMonitor, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Bildschirm einmalig freigeben")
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
