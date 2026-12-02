package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.ui.auth.attemptAutoSignIn
import com.example.ui.auth.onGoogleSignInClicked
import com.example.ui.components.AaZarOrb
import com.example.ui.theme.AaZarBlueBright
import com.example.ui.theme.AaZarBlueContainer
import com.example.ui.theme.AaZarBluePrimary
import com.example.ui.theme.AaZarCharcoal
import com.example.ui.theme.AaZarCyanAccent
import com.example.ui.theme.AaZarDanger
import com.example.ui.theme.AaZarDangerContainer
import com.example.ui.theme.AaZarObsidian
import com.example.ui.theme.AaZarOutline
import com.example.ui.theme.AaZarSurface
import com.example.ui.theme.AaZarTextPrimary
import com.example.ui.theme.AaZarTextSecondary

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var isCheckingAutoSignIn by remember { mutableStateOf(true) }
    var isLoadingButton by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                isCheckingAutoSignIn = false
                onAuthSuccess()
            },
            onUnauthenticated = {
                isCheckingAutoSignIn = false
            },
            scope = scope
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(AaZarObsidian, AaZarCharcoal, AaZarObsidian)
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_aazar_hero),
                    contentDescription = "aaZar KI Banner",
                    contentScale = ContentScale.Crop,
                    alpha = 0.35f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AaZarOrb(
                        isActive = isLoadingButton || isCheckingAutoSignIn,
                        rmsLevel = if (isLoadingButton) 6f else 2f,
                        size = 84.dp,
                        onClick = {}
                    )
                    Text(
                        text = "aaZar • asa",
                        style = MaterialTheme.typography.headlineMedium,
                        color = AaZarTextPrimary
                    )
                    Text(
                        text = "Dein persönlicher, mitdenkender Android-KI-Assistent",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AaZarBlueBright,
                        textAlign = TextAlign.Center
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = AaZarSurface,
                border = BorderStroke(1.dp, AaZarOutline)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FeatureRow(
                        icon = Icons.Filled.Psychology,
                        title = "Langzeit-Gedächtnis & Personalisierung",
                        subtitle = "aaZar merkt sich Chat-Verläufe, Vorlieben und deinen persönlichen Stil sicher in der Cloud."
                    )
                    FeatureRow(
                        icon = Icons.Filled.AutoAwesome,
                        title = "Mitdenkende KI & mehrstufige Aktionen",
                        subtitle = "Versteht natürliche Sprache, denkt voraus und steuert Apps, Timer, Medien und Systemfunktionen."
                    )
                    FeatureRow(
                        icon = Icons.Filled.GraphicEq,
                        title = "Stimmen- & Geräuschfilter",
                        subtitle = "Unterscheidet echte Sprache von Hintergrundgeräuschen und sieht auf Wunsch Drittanbieter-Apps live."
                    )
                    FeatureRow(
                        icon = Icons.Filled.Security,
                        title = "Voller Datenschutz per Google-Konto",
                        subtitle = "Deine Erinnerungen sind per Firebase Security Rules ausschließlich an dein Konto gebunden."
                    )
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AaZarDangerContainer,
                    border = BorderStroke(1.dp, AaZarDanger.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AaZarTextPrimary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    )
                }
            }

            Button(
                onClick = {
                    errorMessage = null
                    isLoadingButton = true
                    onGoogleSignInClicked(
                        context = context,
                        credentialManager = credentialManager,
                        onAuthSuccess = {
                            isLoadingButton = false
                            onAuthSuccess()
                        },
                        onAuthError = { msg ->
                            isLoadingButton = false
                            errorMessage = msg
                        },
                        scope = scope,
                        onAuthCancelled = { cancelMsg ->
                            isLoadingButton = false
                            errorMessage = cancelMsg
                        }
                    )
                },
                enabled = !isLoadingButton && !isCheckingAutoSignIn,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AaZarBluePrimary,
                    contentColor = AaZarTextPrimary
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("google_sign_in_button")
            ) {
                if (isLoadingButton || isCheckingAutoSignIn) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = AaZarTextPrimary,
                        strokeWidth = 2.5.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(if (isCheckingAutoSignIn) "Prüfe Anmeldung…" else "Melde mit Google an…")
                } else {
                    Icon(
                        imageVector = Icons.Filled.Login,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Mit Google anmelden",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudDone,
                    contentDescription = null,
                    tint = AaZarCyanAccent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Firebase Firestore & Gemini AI Logic geschützt",
                    style = MaterialTheme.typography.labelMedium,
                    color = AaZarTextSecondary
                )
            }
        }
    }
}

@Composable
private fun FeatureRow(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = AaZarBlueContainer,
            modifier = Modifier.size(38.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = AaZarCyanAccent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = AaZarTextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = AaZarTextSecondary
            )
        }
    }
}
