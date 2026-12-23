package com.example

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.prefs.UserSettings
import com.example.media.OngoingCallForegroundService
import com.example.p2p.AuthSignalingEvent
import com.example.p2p.CallSignalingEvent
import com.example.p2p.P2pPacket
import com.example.ui.components.ActiveCallMiniBar
import com.example.ui.components.IncomingCallBanner
import com.example.ui.components.IncomingGameBanner
import com.example.ui.components.PeykRocketSplashScreen
import com.example.ui.navigation.AppLockPinGateOverlay
import com.example.ui.navigation.AuthChallengeUiState
import com.example.ui.navigation.CallRoute
import com.example.ui.navigation.GamePlayRoute
import com.example.ui.navigation.PeykNavGraph
import com.example.ui.navigation.PluginsHubRoute
import com.example.ui.navigation.RemoteConnectionPasswordPromptDialog
import com.example.ui.theme.LocalPeykSoundEngine
import com.example.ui.theme.LocalSoundEffectsEnabled
import com.example.ui.theme.PeykTheme
import com.example.ui.viewmodel.CallStage
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var openActiveCallSignal by mutableIntStateOf(0)
    private var incomingPluginUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleNotificationIntent(intent)
        val container = (application as PeykApplication).container

        setContent {
            var showSplash by rememberSaveable { mutableStateOf(true) }
            var mountMainContent by rememberSaveable { mutableStateOf(!showSplash) }
            val onWarmUpMainContent = remember { { mountMainContent = true } }
            val onSplashFinished = remember {
                {
                    mountMainContent = true
                    showSplash = false
                }
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (mountMainContent || !showSplash) {
                        PeykMainShell(
                            container = container,
                            showSplash = showSplash,
                            openActiveCallSignal = openActiveCallSignal,
                            incomingPluginUri = incomingPluginUri,
                            onConsumeIncomingPluginUri = { incomingPluginUri = null }
                        )
                    }

                    AnimatedVisibility(
                        visible = showSplash,
                        exit = fadeOut(animationSpec = tween(durationMillis = 180))
                    ) {
                        PeykRocketSplashScreen(
                            onFinished = onSplashFinished,
                            onWarmUpMainContent = onWarmUpMainContent
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        if (intent == null) return
        val wantsCall = intent.action == OngoingCallForegroundService.ACTION_OPEN_ACTIVE_CALL ||
            intent.getBooleanExtra(OngoingCallForegroundService.EXTRA_OPEN_ACTIVE_CALL, false)
        if (wantsCall) {
            openActiveCallSignal++
            return
        }
        val pluginUri = extractPluginPackageUri(intent)
        if (pluginUri != null) {
            incomingPluginUri = pluginUri
        }
    }

    private fun extractPluginPackageUri(intent: Intent): Uri? {
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
            }
            else -> null
        }
    }
}

@Composable
private fun PeykMainShell(
    container: AppContainer,
    showSplash: Boolean,
    openActiveCallSignal: Int,
    incomingPluginUri: Uri?,
    onConsumeIncomingPluginUri: () -> Unit
) {
    val settings by container.prefsRepository.settingsFlow.collectAsStateWithLifecycle(
        initialValue = UserSettings()
    )
    PeykTheme(
        visualStyle = settings.chatVisualStyle,
        darkMode = settings.darkMode,
        fontScale = settings.fontScale
    ) {
        PeykNavApp(
            container = container,
            settings = settings,
            showSplash = showSplash,
            openActiveCallSignal = openActiveCallSignal,
            incomingPluginUri = incomingPluginUri,
            onConsumeIncomingPluginUri = onConsumeIncomingPluginUri
        )
    }
}

@Composable
private fun PeykNavApp(
    container: AppContainer,
    settings: UserSettings,
    showSplash: Boolean,
    openActiveCallSignal: Int,
    incomingPluginUri: Uri?,
    onConsumeIncomingPluginUri: () -> Unit
) {
    val isPreferencesHydrated = settings.isPreferencesHydrated
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    val completeSection: (String) -> Unit = remember(container, scope) {
        { sectionId ->
            scope.launch {
                container.prefsRepository.markSpotlightSectionCompleted(sectionId)
            }
        }
    }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val isOnCallRoute = navBackStackEntry?.destination?.hasRoute<CallRoute>() == true
    val activeCall by container.callSessionManager.activeCall.collectAsStateWithLifecycle()

    var incomingInvite by remember { mutableStateOf<CallSignalingEvent.IncomingInvite?>(null) }
    val incomingGameInvite by container.gameSessionManager.incomingInvite.collectAsStateWithLifecycle()
    var isAppUnlocked by rememberSaveable { mutableStateOf(false) }
    var authChallengeState by remember { mutableStateOf<AuthChallengeUiState?>(null) }
    var hasRecordedLaunchForRating by rememberSaveable { mutableStateOf(false) }

    val requiresAppLock = isPreferencesHydrated && settings.appLockEnabled && !isAppUnlocked

    val openOrRestoreCallRoute: (
        callId: String,
        peerId: String,
        peerName: String,
        isVideo: Boolean,
        isIncoming: Boolean,
        autoAccept: Boolean
    ) -> Unit = remember(navController, container) {
        { callId, peerId, peerName, isVideo, isIncoming, autoAccept ->
            container.callSessionManager.restoreCall()
            navController.navigate(
                CallRoute(
                    callId = callId,
                    peerId = peerId,
                    peerName = peerName,
                    isVideo = isVideo,
                    isIncoming = isIncoming,
                    autoAccept = autoAccept
                )
            ) {
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!hasRecordedLaunchForRating) {
            hasRecordedLaunchForRating = true
            container.prefsRepository.recordAppLaunchForRating()
        }
    }

    LaunchedEffect(isPreferencesHydrated) {
        if (isPreferencesHydrated && !settings.appLockEnabled) {
            isAppUnlocked = true
        }
    }

    LaunchedEffect(openActiveCallSignal) {
        if (openActiveCallSignal > 0) {
            val ongoing = container.callSessionManager.activeCall.value
            if (ongoing != null && ongoing.stage != CallStage.ENDED && !isOnCallRoute) {
                openOrRestoreCallRoute(
                    ongoing.callId,
                    ongoing.peerId,
                    ongoing.peerName,
                    ongoing.isVideo,
                    ongoing.isIncoming,
                    false
                )
            }
        }
    }

    LaunchedEffect(incomingPluginUri, requiresAppLock) {
        if (incomingPluginUri != null && !requiresAppLock) {
            navController.navigate(PluginsHubRoute) {
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(Unit) {
        container.transportEngine.callEvents.collect { event ->
            when (event) {
                is CallSignalingEvent.IncomingInvite -> incomingInvite = event
                is CallSignalingEvent.Ended,
                is CallSignalingEvent.Rejected -> incomingInvite = null
                else -> Unit
            }
        }
    }

    LaunchedEffect(incomingInvite?.callId, settings.callRingtoneEnabled) {
        val invite = incomingInvite
        if (invite != null && settings.callRingtoneEnabled) {
            container.soundEngine.startIncomingRingtone(invite.isVideo)
        } else {
            container.soundEngine.stopIncomingRingtone()
        }
    }

    LaunchedEffect(incomingGameInvite?.sessionId, incomingInvite?.callId, settings.soundEffectsEnabled) {
        val gameInv = incomingGameInvite
        if (incomingInvite == null && gameInv != null && settings.soundEffectsEnabled) {
            container.soundEngine.startIncomingGameRingtone()
        } else {
            container.soundEngine.stopGameInviteTone()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            container.soundEngine.stopIncomingRingtone()
            container.soundEngine.stopGameInviteTone()
        }
    }

    LaunchedEffect(Unit) {
        container.transportEngine.authEvents.collect { event ->
            when (event) {
                is AuthSignalingEvent.ChallengeReceived -> {
                    authChallengeState = AuthChallengeUiState(challenge = event)
                }
                is AuthSignalingEvent.ResultReceived -> {
                    authChallengeState = if (event.accepted) {
                        null
                    } else {
                        authChallengeState?.copy(
                            isBusy = false,
                            errorMessage = event.message.ifBlank { "رمز عبور وارد شده اشتباه است." }
                        )
                    }
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalSoundEffectsEnabled provides settings.soundEffectsEnabled,
        LocalPeykSoundEngine provides container.soundEngine
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            PeykNavGraph(
                navController = navController,
                container = container,
                settings = settings,
                suspendAutoSpotlightTour = showSplash || requiresAppLock,
                hasActiveCall = activeCall != null && activeCall?.stage != CallStage.ENDED,
                activeCallPeerId = activeCall?.peerId,
                activeCallId = activeCall?.callId,
                activeCallPeerName = activeCall?.peerName,
                activeCallIsVideo = activeCall?.isVideo ?: false,
                activeCallIsIncoming = activeCall?.isIncoming ?: false,
                onCompleteSpotlightSection = completeSection,
                onOpenOrRestoreCallRoute = openOrRestoreCallRoute,
                incomingPluginPackageUri = if (!requiresAppLock) incomingPluginUri else null,
                onConsumeIncomingPluginPackageUri = onConsumeIncomingPluginUri
            )

            if (!isOnCallRoute) {
                ActiveCallMiniBar(
                    callState = activeCall,
                    onRestore = {
                        val call = activeCall
                        if (call != null && call.stage != CallStage.ENDED) {
                            openOrRestoreCallRoute(
                                call.callId,
                                call.peerId,
                                call.peerName,
                                call.isVideo,
                                call.isIncoming,
                                false
                            )
                        }
                    },
                    onToggleMute = { container.callSessionManager.toggleMute() },
                    onEndCall = { container.callSessionManager.endCall() },
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }

            IncomingCallBanner(
                event = incomingInvite,
                onAccept = { invite ->
                    incomingInvite = null
                    container.soundEngine.stopIncomingRingtone()
                    container.transportEngine.sendPacket(P2pPacket.CallAccept(invite.callId))
                    openOrRestoreCallRoute(
                        invite.callId,
                        invite.peerId,
                        invite.peerName,
                        invite.isVideo,
                        true,
                        true
                    )
                },
                onReject = { invite ->
                    incomingInvite = null
                    container.soundEngine.stopIncomingRingtone()
                    container.soundEngine.playCallEnded()
                    container.transportEngine.sendPacket(P2pPacket.CallReject(invite.callId))
                },
                modifier = Modifier.fillMaxSize()
            )

            IncomingGameBanner(
                invite = if (incomingInvite == null) incomingGameInvite else null,
                onAccept = { invite ->
                    container.soundEngine.stopGameInviteTone()
                    scope.launch {
                        val session = container.gameSessionManager.acceptIncomingInvite(invite)
                        navController.navigate(GamePlayRoute(session.sessionId))
                    }
                },
                onReject = { invite ->
                    container.soundEngine.stopGameInviteTone()
                    container.gameSessionManager.dismissOrRejectInvite(invite)
                },
                modifier = Modifier.fillMaxSize()
            )

            if (!showSplash && requiresAppLock) {
                AppLockPinGateOverlay(
                    expectedPin = settings.appLockPin,
                    onUnlocked = { isAppUnlocked = true }
                )
            }
        }
    }

    authChallengeState?.let { state ->
        RemoteConnectionPasswordPromptDialog(
            peerName = state.challenge.displayName.ifBlank { "دستگاه مقابل" },
            errorMessage = state.errorMessage,
            isBusy = state.isBusy,
            onDismiss = { authChallengeState = null },
            onSubmit = { password ->
                authChallengeState = state.copy(isBusy = true, errorMessage = null)
                container.transportEngine.submitConnectionPassword(state.challenge.peerId, password)
            }
        )
    }
}
