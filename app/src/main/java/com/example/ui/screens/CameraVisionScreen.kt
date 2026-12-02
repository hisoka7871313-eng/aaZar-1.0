package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.TextSnippet
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.ui.AaZarDashboardState
import com.example.ui.ScreenAnalysisUiState
import com.example.ui.theme.AaZarBlueBright
import com.example.ui.theme.AaZarBlueContainer
import com.example.ui.theme.AaZarBluePrimary
import com.example.ui.theme.AaZarCharcoal
import com.example.ui.theme.AaZarCyanAccent
import com.example.ui.theme.AaZarObsidian
import com.example.ui.theme.AaZarOutline
import com.example.ui.theme.AaZarSurface
import com.example.ui.theme.AaZarTextPrimary
import com.example.ui.theme.AaZarTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executor

enum class CameraVisionMode(
    val title: String,
    val icon: ImageVector,
    val promptTemplate: String
) {
    LIVE_QA(
        title = "Live Q&A",
        icon = Icons.Filled.CameraAlt,
        promptTemplate = "Beantworte detailliert und hilfreich jede Frage zu diesem Kamerabild."
    ),
    OBJECT_INFO(
        title = "Objekt-Erkennung",
        icon = Icons.Filled.Lightbulb,
        promptTemplate = "Erkenne alle Objekte, Pflanzen, Produkte oder Gegenstände auf diesem Kamerabild und liefere wissenswerte Hintergrundinformationen."
    ),
    OCR_TRANSLATE(
        title = "Text & Übersetzung",
        icon = Icons.Filled.Translate,
        promptTemplate = "Erkenne sämtlichen Text (OCR) auf diesem Bild, übersetze ihn falls nötig auf Deutsch und erkläre den Kontext."
    ),
    SCENE_ANALYSIS(
        title = "Tiefenanalyse",
        icon = Icons.Filled.AutoAwesome,
        promptTemplate = "Analysiere Szene, Licht, Komposition und Stimmung dieses Bildes professionell und gib nützliche Tipps."
    )
}

@Composable
fun CameraVisionScreen(
    state: AaZarDashboardState,
    onAnalyzeCameraBitmap: (Bitmap, String) -> Unit,
    onProjectBitmap: (Bitmap, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraGranted = granted
    }

    var selectedMode by remember { mutableStateOf(CameraVisionMode.LIVE_QA) }
    var customPrompt by remember { mutableStateOf("") }
    var isAnalyzing by remember { mutableStateOf(false) }
    var analysisResultText by remember { mutableStateOf<String?>(null) }
    var lastCapturedBitmap by remember { mutableStateOf<Bitmap?>(null) }

    var imageCapture: ImageCapture? by remember { mutableStateOf(null) }
    val cameraExecutor: Executor = remember { ContextCompat.getMainExecutor(context) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(AaZarObsidian, AaZarCharcoal, AaZarObsidian)
                )
            )
            .padding(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Kamera-KI & AR Vision",
                        style = MaterialTheme.typography.titleLarge,
                        color = AaZarTextPrimary
                    )
                    Text(
                        text = "Dauerhafter KI-Zugriff, Live-Fragen & Bildschirm-Projektion",
                        style = MaterialTheme.typography.bodySmall,
                        color = AaZarCyanAccent
                    )
                }
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = AaZarCyanAccent,
                    modifier = Modifier.size(28.dp)
                )
            }

            if (!cameraGranted) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = AaZarSurface,
                    border = BorderStroke(1.dp, AaZarOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CameraAlt,
                            contentDescription = null,
                            tint = AaZarBlueBright,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "Kameraberechtigung erforderlich",
                            style = MaterialTheme.typography.titleMedium,
                            color = AaZarTextPrimary
                        )
                        Text(
                            text = "Damit aaZar deine Umgebung sehen und Fragen dazu beantworten kann, wird Zugriff auf die Kamera benötigt.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AaZarTextSecondary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            colors = ButtonDefaults.buttonColors(containerColor = AaZarBluePrimary),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("grant_camera_permission_button")
                        ) {
                            Text("Kamerazugriff erlauben")
                        }
                    }
                }
            } else {
                // Live Camera Preview Card
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = AaZarSurface,
                    border = BorderStroke(1.dp, AaZarOutline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AndroidView(
                            factory = { ctx ->
                                val previewView = PreviewView(ctx)
                                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                                cameraProviderFuture.addListener({
                                    val cameraProvider = cameraProviderFuture.get()
                                    val preview = Preview.Builder().build().also {
                                        it.setSurfaceProvider(previewView.surfaceProvider)
                                    }
                                    imageCapture = ImageCapture.Builder().build()
                                    val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
                                    try {
                                        cameraProvider.unbindAll()
                                        cameraProvider.bindToLifecycle(
                                            lifecycleOwner,
                                            cameraSelector,
                                            preview,
                                            imageCapture
                                        )
                                    } catch (exc: Exception) {
                                        // Ignore binding errors
                                    }
                                }, cameraExecutor)
                                previewView
                            },
                            modifier = Modifier.fillMaxSize()
                        )

                        // Live Badge Overlay
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = AaZarObsidian.copy(alpha = 0.75f),
                            border = BorderStroke(1.dp, AaZarCyanAccent.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(AaZarCyanAccent)
                                )
                                Text(
                                    text = "LIVE KI-KAMERA",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AaZarCyanAccent
                                )
                            }
                        }
                    }
                }

                // Mode Selector Chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CameraVisionMode.values().forEach { mode ->
                        val selected = selectedMode == mode
                        FilterChip(
                            selected = selected,
                            onClick = { selectedMode = mode },
                            label = { Text(mode.title, maxLines = 1) },
                            leadingIcon = {
                                Icon(
                                    imageVector = mode.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AaZarBlueContainer,
                                selectedLabelColor = AaZarBlueBright,
                                containerColor = AaZarSurface,
                                labelColor = AaZarTextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                selectedBorderColor = AaZarBlueBright,
                                borderColor = AaZarOutline
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("camera_mode_${mode.name.lowercase()}")
                        )
                    }
                }

                // Custom Prompt Input
                OutlinedTextField(
                    value = customPrompt,
                    onValueChange = { customPrompt = it },
                    placeholder = {
                        Text(
                            text = "Optionale Zusatzfrage an die Kamera (z. B. 'Was kostet das?' oder 'Erkläre mir dieses Bauteil')",
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AaZarBlueBright,
                        unfocusedBorderColor = AaZarOutline,
                        focusedTextColor = AaZarTextPrimary,
                        unfocusedTextColor = AaZarTextPrimary,
                        cursorColor = AaZarBlueBright
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("camera_custom_prompt_input")
                )

                // Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = {
                            val cap = imageCapture
                            if (cap != null && !isAnalyzing) {
                                isAnalyzing = true
                                analysisResultText = null
                                cap.takePicture(
                                    cameraExecutor,
                                    object : ImageCapture.OnImageCapturedCallback() {
                                        override fun onCaptureSuccess(image: androidx.camera.core.ImageProxy) {
                                            val bitmap = image.toBitmap()
                                            image.close()
                                            lastCapturedBitmap = bitmap
                                            val prompt = if (customPrompt.isNotBlank()) customPrompt else selectedMode.promptTemplate
                                            scope.launch {
                                                try {
                                                    onAnalyzeCameraBitmap(bitmap, prompt)
                                                    isAnalyzing = false
                                                } catch (e: Exception) {
                                                    isAnalyzing = false
                                                    analysisResultText = "Analyse fehlgeschlagen: ${e.localizedMessage}"
                                                }
                                            }
                                        }

                                        override fun onError(exception: ImageCaptureException) {
                                            isAnalyzing = false
                                            analysisResultText = "Kamerabild konnte nicht aufgenommen werden: ${exception.localizedMessage}"
                                        }
                                    }
                                )
                            }
                        },
                        enabled = !isAnalyzing,
                        colors = ButtonDefaults.buttonColors(containerColor = AaZarBluePrimary),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("camera_analyze_button")
                    ) {
                        if (isAnalyzing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = AaZarTextPrimary,
                                strokeWidth = 2.5.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Analysiere Bild...")
                        } else {
                            Icon(imageVector = selectedMode.icon, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Kamera analysieren",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                    }

                    if (lastCapturedBitmap != null) {
                        Button(
                            onClick = {
                                lastCapturedBitmap?.let { bmp ->
                                    onProjectBitmap(bmp, selectedMode.title)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AaZarCharcoal),
                            border = BorderStroke(1.dp, AaZarCyanAccent),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .height(52.dp)
                                .testTag("camera_project_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ScreenShare,
                                contentDescription = null,
                                tint = AaZarCyanAccent
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Projizieren", color = AaZarCyanAccent)
                        }
                    }
                }

                // AI Result Card
                val latestResult = state.screenAnalysisState
                if (latestResult is ScreenAnalysisUiState.Success || !analysisResultText.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = AaZarSurface,
                        border = BorderStroke(1.dp, AaZarCyanAccent.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AutoAwesome,
                                        contentDescription = null,
                                        tint = AaZarCyanAccent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "KI-Auswertung & Infos",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = AaZarCyanAccent
                                    )
                                }
                            }

                            val resultText = when (latestResult) {
                                is ScreenAnalysisUiState.Success -> latestResult.result.contextSummary
                                else -> analysisResultText.orEmpty()
                            }

                            Text(
                                text = resultText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = AaZarTextPrimary
                            )

                            if (latestResult is ScreenAnalysisUiState.Success && latestResult.result.suggestions.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Vorgeschlagene nächste Schritte:",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AaZarBlueBright
                                )
                                latestResult.result.suggestions.forEach { suggestion ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = AaZarCharcoal,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Text(
                                                text = suggestion.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = AaZarTextPrimary
                                            )
                                            Text(
                                                text = suggestion.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = AaZarTextSecondary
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
    }
}
