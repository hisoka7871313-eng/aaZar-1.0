package com.example

import android.Manifest
import android.app.Application
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.example.ui.screens.CameraVisionScreen
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.ScreenshotMonitor
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.ScreenshotMonitor
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.ai.configureAppCheck
import com.example.system.PermissionChecker
import com.example.ui.AaZarViewModel
import com.example.ui.auth.authStateFlow
import com.example.ui.auth.signOutUser
import com.example.ui.components.SensitiveActionConfirmationDialog
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ScreenUnderstandScreen
import com.example.ui.screens.SettingsPrivacyScreen
import com.example.ui.screens.VoiceScreen
import com.example.ui.theme.AaZarBlueBright
import com.example.ui.theme.AaZarBlueContainer
import com.example.ui.theme.AaZarCharcoal
import com.example.ui.theme.AaZarCyanAccent
import com.example.ui.theme.AaZarDanger
import com.example.ui.theme.AaZarDangerContainer
import com.example.ui.theme.AaZarObsidian
import com.example.ui.theme.AaZarTextPrimary
import com.example.ui.theme.AaZarTextSecondary
import com.example.ui.theme.AaZarTheme
import com.example.voice.VoiceUiState
import com.example.voice.WakeWordBridge
import com.example.voice.WakeWordForegroundService
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {

    private var pendingDestination by mutableStateOf<String?>(null)
    private var pendingStartMicFromWake by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI, ViewModel, or Firebase calls
        val appCheckReady = configureAppCheck(this, intent)

        enableEdgeToEdge()
        pendingDestination = resolveDestinationFromIntent(intent)
        pendingStartMicFromWake = intent?.getBooleanExtra(WakeWordForegroundService.EXTRA_START_MIC_IMMEDIATELY, false) == true

        setContent {
            AaZarTheme {
                val context = LocalContext.current
                val scope = rememberCoroutineScope()
                val credentialManager = remember(context) { CredentialManager.create(context) }
                val observedAuthUser by Firebase.auth.authStateFlow().collectAsStateWithLifecycle(
                    initialValue = Firebase.auth.currentUser
                )
                var directAuthUser by remember { mutableStateOf(Firebase.auth.currentUser) }
                val lifecycleOwner = LocalLifecycleOwner.current

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            directAuthUser = Firebase.auth.currentUser
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                val signedInUser = observedAuthUser ?: directAuthUser
                if (signedInUser == null) {
                    AuthScreen(
                        onAuthSuccess = {
                            directAuthUser = Firebase.auth.currentUser
                        }
                    )
                } else {
                    key(signedInUser.uid) {
                        val application = context.applicationContext as Application
                        val userViewModel: AaZarViewModel = viewModel(
                            key = signedInUser.uid,
                            factory = AaZarViewModel.factory(
                                application = application,
                                userId = signedInUser.uid,
                                userEmail = signedInUser.email,
                                userName = signedInUser.displayName
                            )
                        )
                        AaZarApp(
                            appCheckReady = appCheckReady,
                            initialDestination = pendingDestination,
                            startMicFromWake = pendingStartMicFromWake,
                            onDestinationConsumed = { pendingDestination = null },
                            onWakeMicConsumed = { pendingStartMicFromWake = false },
                            onSignOut = {
                                signOutUser(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onBeforeAuthSignOut = { userViewModel.prepareForSignOut() },
                                    onSignOutComplete = { directAuthUser = null }
                                )
                            },
                            viewModel = userViewModel
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingDestination = resolveDestinationFromIntent(intent)
        pendingStartMicFromWake = intent.getBooleanExtra(WakeWordForegroundService.EXTRA_START_MIC_IMMEDIATELY, false)
    }

    private fun resolveDestinationFromIntent(intent: Intent?): String? {
        if (intent?.getBooleanExtra(WakeWordForegroundService.EXTRA_OPEN_VOICE, false) == true) {
            return DESTINATION_VOICE
        }
        return intent?.getStringExtra(EXTRA_DESTINATION)
    }

    companion object {
        const val EXTRA_DESTINATION = "extra_destination"
        const val DESTINATION_HOME = "home"
        const val DESTINATION_CHAT = "chat"
        const val DESTINATION_VOICE = "voice"
        const val DESTINATION_SCREEN = "screen"
        const val DESTINATION_CAMERA = "camera"
        const val DESTINATION_HISTORY = "history"
        const val DESTINATION_SETTINGS = "settings"
    }
}

private data class AaZarNavItem(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val NAV_ITEMS = listOf(
    AaZarNavItem(
        route = MainActivity.DESTINATION_HOME,
        labelRes = R.string.nav_home,
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
        testTag = "nav_home"
    ),
    AaZarNavItem(
        route = MainActivity.DESTINATION_VOICE,
        labelRes = R.string.nav_voice,
        selectedIcon = Icons.Filled.Mic,
        unselectedIcon = Icons.Outlined.Mic,
        testTag = "nav_voice"
    ),
    AaZarNavItem(
        route = MainActivity.DESTINATION_SCREEN,
        labelRes = R.string.nav_screen,
        selectedIcon = Icons.Filled.ScreenshotMonitor,
        unselectedIcon = Icons.Outlined.ScreenshotMonitor,
        testTag = "nav_screen"
    ),
    AaZarNavItem(
        route = MainActivity.DESTINATION_CAMERA,
        labelRes = R.string.nav_camera,
        selectedIcon = Icons.Filled.PhotoCamera,
        unselectedIcon = Icons.Outlined.PhotoCamera,
        testTag = "nav_camera"
    ),
    AaZarNavItem(
        route = MainActivity.DESTINATION_HISTORY,
        labelRes = R.string.nav_history,
        selectedIcon = Icons.Filled.History,
        unselectedIcon = Icons.Outlined.History,
        testTag = "nav_history"
    ),
    AaZarNavItem(
        route = MainActivity.DESTINATION_SETTINGS,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_settings"
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AaZarApp(
    appCheckReady: Boolean,
    initialDestination: String? = null,
    startMicFromWake: Boolean = false,
    onDestinationConsumed: () -> Unit = {},
    onWakeMicConsumed: () -> Unit = {},
    onSignOut: () -> Unit = {},
    viewModel: AaZarViewModel
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: MainActivity.DESTINATION_HOME
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(appCheckReady) {
        viewModel.setAppCheckActive(appCheckReady)
    }

    // Refresh permission snapshot whenever returning from System Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSystemStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val navigateToTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    // Navigate if launched from floating dot or wake-word service
    LaunchedEffect(initialDestination) {
        if (!initialDestination.isNullOrBlank() && initialDestination != MainActivity.DESTINATION_HOME) {
            navigateToTab(initialDestination)
            onDestinationConsumed()
        }
    }

    // Show emergency stop feedback in snackbar
    LaunchedEffect(state.emergencyBannerMessage) {
        val msg = state.emergencyBannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissBanner()
        }
    }

    // Show any Firestore error feedback clearly
    LaunchedEffect(state.cloudErrorMessage) {
        val err = state.cloudErrorMessage
        if (!err.isNullOrBlank()) {
            snackbarHostState.showSnackbar(err)
            viewModel.dismissCloudError()
        }
    }

    // Runtime Microphone Permission Launcher (Command vs Chat target)
    var pendingMicForChat by remember { mutableStateOf(false) }
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshSystemStatus()
        if (granted) {
            viewModel.startVoiceListening(forChat = pendingMicForChat)
        }
        pendingMicForChat = false
    }

    // Runtime Notification Permission Launcher (Android 13+)
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshSystemStatus()
    }

    // Voluntary MediaProjection Launcher (defaults to continuous 3rd-party screen capture)
    var pendingContinuousCapture by remember { mutableStateOf(true) }
    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.handleMediaProjectionResult(
            resultCode = result.resultCode,
            data = result.data,
            continuous = pendingContinuousCapture
        )
    }

    // Zero-permission Photo Picker for screenshot analysis
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { viewModel.loadPickedScreenshotUri(it) }
    }

    val startVoiceWithPermission: (Boolean) -> Unit = { forChat ->
        if (PermissionChecker.snapshot(context).microphoneGranted) {
            viewModel.startVoiceListening(forChat = forChat)
        } else {
            pendingMicForChat = forChat
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(startMicFromWake) {
        if (startMicFromWake) {
            WakeWordBridge.consumeWakeOnly()
            if (state.voiceState !is VoiceUiState.Listening) {
                startVoiceWithPermission(false)
            }
            onWakeMicConsumed()
        }
    }

    // Sensitive / Important Action Confirmation Gate
    state.pendingSensitiveConfirmation?.let { pending ->
        SensitiveActionConfirmationDialog(
            interpretation = pending,
            onConfirm = { viewModel.confirmSensitiveAction() },
            onDismiss = { viewModel.dismissSensitiveAction() }
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = AaZarObsidian,
            contentWindowInsets = WindowInsets.statusBars,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = AaZarObsidian,
                        titleContentColor = AaZarTextPrimary
                    ),
                    title = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "aaZar",
                                style = MaterialTheme.typography.headlineSmall,
                                color = AaZarTextPrimary
                            )
                            Text(
                                text = "• asa",
                                style = MaterialTheme.typography.titleMedium,
                                color = AaZarBlueBright
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { navigateToTab(MainActivity.DESTINATION_CHAT) },
                            modifier = Modifier.testTag("topbar_chat_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Chat,
                                contentDescription = "Gemini Chat öffnen",
                                tint = if (currentRoute == MainActivity.DESTINATION_CHAT) {
                                    AaZarCyanAccent
                                } else {
                                    AaZarBlueBright
                                }
                            )
                        }
                        FilledTonalButton(
                            onClick = { viewModel.emergencyStopAll() },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = AaZarDangerContainer,
                                contentColor = AaZarDanger
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .testTag("topbar_emergency_stop")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.StopCircle,
                                contentDescription = "Alle Aktionen stoppen",
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = " Stopp",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                )
            },
            bottomBar = {
                AnimatedVisibility(visible = !useNavRail) {
                    NavigationBar(
                        containerColor = AaZarCharcoal,
                        modifier = Modifier.navigationBarsPadding()
                    ) {
                        NAV_ITEMS.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(id = item.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(id = item.labelRes),
                                        maxLines = 1
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = AaZarBlueBright,
                                    selectedTextColor = AaZarBlueBright,
                                    indicatorColor = AaZarBlueContainer,
                                    unselectedIconColor = AaZarTextSecondary,
                                    unselectedTextColor = AaZarTextSecondary
                                ),
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = AaZarCharcoal,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        NAV_ITEMS.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(id = item.labelRes)
                                    )
                                },
                                label = { Text(stringResource(id = item.labelRes)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = AaZarBlueBright,
                                    selectedTextColor = AaZarBlueBright,
                                    indicatorColor = AaZarBlueContainer,
                                    unselectedIconColor = AaZarTextSecondary,
                                    unselectedTextColor = AaZarTextSecondary
                                ),
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = MainActivity.DESTINATION_HOME
                    ) {
                        composable(MainActivity.DESTINATION_HOME) {
                            HomeScreen(
                                state = state,
                                onOrbTap = { startVoiceWithPermission(false) },
                                onSubmitCommand = { viewModel.submitCommand(it) },
                                onExecuteAction = { viewModel.executeActionDirectly(it) },
                                onToggleOverlay = { viewModel.toggleFloatingDot(it) },
                                onCheckNotifications = { viewModel.checkNotificationsNow() },
                                onTriggerHopAround = { viewModel.triggerHopAround() },
                                onOpenChatTab = { navigateToTab(MainActivity.DESTINATION_CHAT) },
                                onOpenVoiceTab = { navigateToTab(MainActivity.DESTINATION_VOICE) },
                                onOpenScreenTab = { navigateToTab(MainActivity.DESTINATION_SCREEN) },
                                onOpenHistoryTab = { navigateToTab(MainActivity.DESTINATION_HISTORY) },
                                onOpenSettingsTab = { navigateToTab(MainActivity.DESTINATION_SETTINGS) },
                                onEmergencyStopAll = { viewModel.emergencyStopAll() }
                            )
                        }
                        composable(MainActivity.DESTINATION_CHAT) {
                            ChatScreen(
                                state = state,
                                onSendChatMessage = { viewModel.sendChatMessage(it) },
                                onStartVoiceForChat = { startVoiceWithPermission(true) },
                                onCancelVoice = { viewModel.cancelVoiceOrCommand() },
                                onToggleTts = { viewModel.setTtsEnabled(it) },
                                onClearChat = { viewModel.clearChat() },
                                onOpenMemorySettings = { navigateToTab(MainActivity.DESTINATION_SETTINGS) }
                            )
                        }
                        composable(MainActivity.DESTINATION_VOICE) {
                            VoiceScreen(
                                state = state,
                                onRequestMicAndListen = { startVoiceWithPermission(false) },
                                onCancelVoice = { viewModel.cancelVoiceOrCommand() },
                                onSubmitCommand = { viewModel.submitCommand(it) },
                                onToggleTts = { viewModel.setTtsEnabled(it) },
                                onToggleWakeWord = { enabled ->
                                    if (enabled && !PermissionChecker.snapshot(context).microphoneGranted) {
                                        pendingMicForChat = false
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    } else {
                                        viewModel.toggleWakeWordService(enabled)
                                    }
                                },
                                onEmergencyStopAll = { viewModel.emergencyStopAll() }
                            )
                        }
                        composable(MainActivity.DESTINATION_SCREEN) {
                            ScreenUnderstandScreen(
                                state = state,
                                onRequestContinuousScreenCapture = {
                                    pendingContinuousCapture = true
                                    val mpm = context.getSystemService(MediaProjectionManager::class.java)
                                    if (mpm != null) {
                                        mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
                                    } else {
                                        com.example.screencapture.ScreenCaptureBridge.reportError(
                                            "Bildschirmaufnahme wird von diesem Gerät nicht unterstützt."
                                        )
                                    }
                                },
                                onStopContinuousScreenCapture = { viewModel.stopContinuousScreenCapture() },
                                onPickScreenshotFromGallery = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onCaptureUiSummary = { viewModel.captureVoluntaryUiTree() },
                                onAnalyzeScreen = { viewModel.analyzeScreenContext(it) },
                                onClearCapturedScreen = { viewModel.clearCapturedScreen() },
                                onExecuteSuggestion = { action, isSensitive ->
                                    viewModel.executeActionDirectly(action, requireConfirmation = isSensitive)
                                }
                            )
                        }
                        composable(MainActivity.DESTINATION_CAMERA) {
                            CameraVisionScreen(
                                state = state,
                                onAnalyzeCameraBitmap = { _, prompt ->
                                    viewModel.analyzeScreenContext(prompt)
                                },
                                onProjectBitmap = { _, title ->
                                    com.example.overlay.OverlayStateBridge.emitVisualEffect(
                                        com.example.overlay.OverlayVisualEffect.ProjectOnScreen(
                                            queryOrUrl = title,
                                            title = title
                                        )
                                    )
                                }
                            )
                        }
                        composable(MainActivity.DESTINATION_HISTORY) {
                            HistoryScreen(
                                history = state.history,
                                saveHistoryEnabled = state.settings.saveCommandHistory,
                                deviceStats = state.deviceStats,
                                notifications = state.deviceNotifications,
                                notificationListenerEnabled = state.permissions.notificationListenerEnabled,
                                onOpenUsageStatsSettings = { PermissionChecker.openUsageStatsSettings(context) },
                                onOpenNotificationListenerSettings = { PermissionChecker.openNotificationListenerSettings(context) },
                                onRefreshStats = { viewModel.refreshSystemStatus() },
                                onDeleteEntry = { viewModel.deleteHistoryEntry(it) },
                                onClearAll = { viewModel.clearAllHistory() }
                            )
                        }
                        composable(MainActivity.DESTINATION_SETTINGS) {
                            SettingsPrivacyScreen(
                                state = state,
                                onSelectGeminiModel = { viewModel.setPreferredGeminiModel(it) },
                                onSavePersonalization = { name, tone, instr, noiseLevel ->
                                    viewModel.savePersonalizationProfile(name, tone, instr, noiseLevel)
                                },
                                onAddMemory = { text, cat, pinned ->
                                    viewModel.addMemory(text, cat, pinned = pinned)
                                },
                                onToggleMemoryPinned = { id, pinned ->
                                    viewModel.toggleMemoryPinned(id, pinned)
                                },
                                onDeleteMemory = { viewModel.deleteMemory(it) },
                                onSignOut = onSignOut,
                                onRequestMicPermission = {
                                    pendingMicForChat = false
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                onRequestNotificationPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                                onOpenOverlaySettings = { PermissionChecker.openOverlaySettings(context) },
                                onOpenAccessibilitySettings = { PermissionChecker.openAccessibilitySettings(context) },
                                onOpenNotificationListenerSettings = { PermissionChecker.openNotificationListenerSettings(context) },
                                onOpenUsageStatsSettings = { PermissionChecker.openUsageStatsSettings(context) },
                                onToggleOverlay = { viewModel.toggleFloatingDot(it) },
                                onDotSizeChange = { viewModel.setFloatingDotSize(it) },
                                onToggleTts = { viewModel.setTtsEnabled(it) },
                                onToggleWakeWord = { enabled ->
                                    if (enabled && !PermissionChecker.snapshot(context).microphoneGranted) {
                                        pendingMicForChat = false
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    } else {
                                        viewModel.toggleWakeWordService(enabled)
                                    }
                                },
                                onToggleSaveHistory = { viewModel.setSaveCommandHistory(it) },
                                onToggleAllowScreenAnalysis = { viewModel.setAllowScreenContextAnalysis(it) },
                                onClearAllLocalData = { viewModel.clearAllLocalData() },
                                onEmergencyStopAll = { viewModel.emergencyStopAll() }
                            )
                        }
                    }
                }
            }
        }
    }
}
