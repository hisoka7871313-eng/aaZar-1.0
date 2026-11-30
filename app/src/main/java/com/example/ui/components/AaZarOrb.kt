package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ai.AiInterpretationResult
import com.example.ui.theme.AaZarBlueBright
import com.example.ui.theme.AaZarBlueContainer
import com.example.ui.theme.AaZarBluePrimary
import com.example.ui.theme.AaZarCyanAccent
import com.example.ui.theme.AaZarDanger
import com.example.ui.theme.AaZarDangerContainer
import com.example.ui.theme.AaZarOutline
import com.example.ui.theme.AaZarSurface
import com.example.ui.theme.AaZarTextPrimary
import com.example.ui.theme.AaZarTextSecondary
import com.example.ui.theme.AaZarWarning
import com.example.ui.theme.AaZarWarningContainer

@Composable
fun AaZarOrb(
    isActive: Boolean,
    rmsLevel: Float = 0f,
    size: Dp = 112.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "aazar_orb_pulse")
    val pulse by transition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isActive) 650 else 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_scale"
    )
    val haloAlpha by transition.animateFloat(
        initialValue = 0.28f,
        targetValue = 0.72f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isActive) 700 else 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_alpha"
    )

    val rmsBoost = if (isActive) (rmsLevel / 12f).coerceIn(0f, 1f) * 0.24f else 0f

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .semantics { contentDescription = "aaZar Assistentenpunkt aktivieren" }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = AaZarCyanAccent),
                role = Role.Button,
                onClick = onClick
            )
            .testTag("aazar_main_orb")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val baseRadius = this.size.minDimension / 2f

            // Outer ambient glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        (if (isActive) AaZarCyanAccent else AaZarBluePrimary).copy(alpha = haloAlpha),
                        Color.Transparent
                    ),
                    center = center,
                    radius = baseRadius * (0.95f + rmsBoost)
                ),
                radius = baseRadius * (0.95f + rmsBoost),
                center = center
            )

            // Orbital ring
            drawCircle(
                color = (if (isActive) AaZarCyanAccent else AaZarBlueBright).copy(alpha = 0.55f),
                radius = baseRadius * 0.72f * pulse,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )

            // Core glowing blue dot
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFBAE6FD),
                        AaZarCyanAccent,
                        AaZarBluePrimary,
                        Color(0xFF1E3A8A)
                    ),
                    center = Offset(center.x - baseRadius * 0.12f, center.y - baseRadius * 0.12f),
                    radius = baseRadius * 0.56f
                ),
                radius = baseRadius * (0.50f + rmsBoost * 0.35f),
                center = center
            )
        }
    }
}

@Composable
fun FirebasePreviewNoticeBanner(
    isAppCheckActive: Boolean = true,
    modelName: String = "gemini-3.8-flash",
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = AaZarBlueContainer.copy(alpha = 0.65f),
        border = BorderStroke(
            1.dp,
            if (isAppCheckActive) AaZarBluePrimary.copy(alpha = 0.5f) else AaZarWarning.copy(alpha = 0.55f)
        )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Info,
                contentDescription = "Gemini Verbindungsstatus",
                tint = if (isAppCheckActive) AaZarCyanAccent else AaZarWarning,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = if (isAppCheckActive) {
                    "Verbunden mit Gemini ($modelName) über Firebase AI Logic & App Check – ohne im APK eingebettete API-Schlüssel."
                } else {
                    "Firebase AI Logic konfiguriert ($modelName). Hinweis: App Check konnte beim Start nicht initialisiert werden."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = AaZarTextPrimary
            )
        }
    }
}

@Composable
fun EmergencyStopButton(
    onStopAll: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Button(
        onClick = onStopAll,
        colors = ButtonDefaults.buttonColors(
            containerColor = AaZarDangerContainer,
            contentColor = AaZarDanger
        ),
        border = BorderStroke(1.dp, AaZarDanger.copy(alpha = 0.65f)),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .height(if (compact) 48.dp else 52.dp)
            .testTag("emergency_stop_all_button")
    ) {
        Icon(
            imageVector = Icons.Filled.StopCircle,
            contentDescription = "Alle Aktionen sofort stoppen",
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(id = R.string.emergency_stop_all),
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
fun StatusPill(
    label: String,
    active: Boolean,
    accentColor: Color = AaZarBlueBright,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = if (active) accentColor.copy(alpha = 0.16f) else AaZarSurface,
        border = BorderStroke(1.dp, if (active) accentColor.copy(alpha = 0.55f) else AaZarOutline)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Canvas(modifier = Modifier.size(8.dp)) {
                drawCircle(color = if (active) accentColor else Color(0xFF64748B))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) AaZarTextPrimary else AaZarTextSecondary
            )
        }
    }
}

@Composable
fun SensitiveActionConfirmationDialog(
    interpretation: AiInterpretationResult,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AaZarSurface,
        titleContentColor = AaZarTextPrimary,
        textContentColor = AaZarTextSecondary,
        icon = {
            Icon(
                imageVector = Icons.Filled.Shield,
                contentDescription = "Sicherheitsbestätigung",
                tint = AaZarWarning,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = "Sensible Aktion bestätigen",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AaZarWarningContainer,
                    border = BorderStroke(1.dp, AaZarWarning.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = interpretation.sensitivityReason
                            ?: "Diese Aktion darf nicht ohne ausdrückliche Zustimmung ausgeführt werden.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AaZarTextPrimary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                Text(
                    text = "Erkannter Befehl: „${interpretation.recognizedCommand}“",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AaZarTextPrimary
                )
                Text(
                    text = "Geplante Aktion: ${interpretation.proposedAction.label}",
                    style = MaterialTheme.typography.labelLarge,
                    color = AaZarBlueBright
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = AaZarBluePrimary),
                modifier = Modifier.testTag("confirm_sensitive_action_button")
            ) {
                Text("Ausdrücklich bestätigen")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_sensitive_action_button")
            ) {
                Text("Abbrechen")
            }
        }
    )
}
