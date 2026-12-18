package com.example

import android.content.Intent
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.local.ChatType
import com.example.data.local.PeerChatEntity
import com.example.media.OngoingCallForegroundService
import com.example.p2p.AuthSignalingEvent
import com.example.p2p.CallSignalingEvent
import com.example.p2p.P2pPacket
import com.example.p2p.P2pTransportEngine
import com.example.p2p.PeykQrCodec
import com.example.ui.components.ActiveCallMiniBar
import com.example.ui.components.IncomingCallBanner
import com.example.ui.components.IncomingGameBanner
import com.example.ui.components.PeykQrCardModel
import com.example.ui.components.PeykRocketSplashScreen
import com.example.ui.navigation.CallRoute
import com.example.ui.navigation.ChatInfoRoute
import com.example.ui.navigation.ChatRoute
import com.example.ui.navigation.CreateRoomRoute
import com.example.ui.navigation.GamePlayRoute
import com.example.ui.navigation.GamesHubRoute
import com.example.ui.navigation.HomeRoute
import com.example.ui.navigation.MediaViewerRoute
import com.example.ui.navigation.QrScannerRoute
import com.example.ui.navigation.SettingsRoute
import com.example.ui.navigation.UserGuideRoute
import com.example.ui.screens.QrScannerScreen
import com.example.ui.screens.CallScreen
import com.example.ui.screens.ChatInfoScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.CreateRoomScreen
import com.example.ui.screens.GamePlayScreen
import com.example.ui.screens.GamesHubScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MediaViewerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.UserGuideScreen
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.LocalPeykSoundEngine
import com.example.ui.theme.LocalSoundEffectsEnabled
import com.example.ui.theme.PeykTheme
import com.example.ui.viewmodel.CallStage
import com.example.ui.viewmodel.CallViewModel
import com.example.ui.viewmodel.ChatInfoViewModel
import com.example.ui.viewmodel.ChatViewModel
import com.example.ui.viewmodel.CreateRoomViewModel
import com.example.ui.viewmodel.GamesViewModel
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch
import java.util.UUID

class MainActivity : ComponentActivity() {

    private var openActiveCallSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleNotificationIntent(intent)
        val container = (application as PeykApplication).container

        setContent {
            var showSplash by rememberSaveable { mutableStateOf(true) }
            var mountMainContent by rememberSaveable { mutableStateOf(!showSplash) }
            val onWarmUpMainContent = remember {
                {
                    mountMainContent = true
                }
            }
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
                            openActiveCallSignal = openActiveCallSignal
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
        }
    }
}

@Composable
private fun PeykMainShell(
    container: AppContainer,
    showSplash: Boolean,
    openActiveCallSignal: Int
) {
    val settings by container.prefsRepository.settingsFlow.collectAsStateWithLifecycle(
        initialValue = com.example.data.prefs.UserSettings()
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
            openActiveCallSignal = openActiveCallSignal
        )
    }
}

@Composable
private fun PeykNavApp(
    container: AppContainer,
    settings: com.example.data.prefs.UserSettings,
    showSplash: Boolean,
    openActiveCallSignal: Int
) {
    val visualStyle = settings.chatVisualStyle
    val completedSpotlightSections = settings.completedSpotlightSections
    val isPreferencesHydrated = settings.isPreferencesHydrated
    val navController = rememberNavController()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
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
    var activeAuthChallenge by remember { mutableStateOf<AuthSignalingEvent.ChallengeReceived?>(null) }
    var authChallengeError by remember { mutableStateOf<String?>(null) }
    var authChallengeBusy by remember { mutableStateOf(false) }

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

    LaunchedEffect(Unit) {
        container.transportEngine.callEvents.collect { event ->
            when (event) {
                is CallSignalingEvent.IncomingInvite -> {
                    incomingInvite = event
                }
                is CallSignalingEvent.Ended,
                is CallSignalingEvent.Rejected -> {
                    incomingInvite = null
                }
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
                    activeAuthChallenge = event
                    authChallengeError = null
                    authChallengeBusy = false
                }
                is AuthSignalingEvent.ResultReceived -> {
                    authChallengeBusy = false
                    if (event.accepted) {
                        activeAuthChallenge = null
                        authChallengeError = null
                    } else {
                        authChallengeError = event.message.ifBlank { "رمز عبور وارد شده اشتباه است." }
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
        NavHost(
            navController = navController,
            startDestination = HomeRoute
        ) {
            composable<HomeRoute> {
                val vm: HomeViewModel = viewModel(factory = HomeViewModel.Factory(container))
                val state by vm.uiState.collectAsStateWithLifecycle()
                HomeScreen(
                    uiState = state,
                    onOpenChat = { chatId ->
                        navController.navigate(ChatRoute(chatId))
                    },
                    onCreateGroup = {
                        navController.navigate(CreateRoomRoute(isChannel = false))
                    },
                    onCreateChannel = {
                        navController.navigate(CreateRoomRoute(isChannel = true))
                    },
                    onSearchQueryChange = vm::onSearchQueryChange,
                    onSelectTab = vm::onSelectTab,
                    onSelectFolder = vm::onSelectFolder,
                    onDiscoverPeers = vm::discoverPeers,
                    onConnectPeer = vm::connectToPeer,
                    onCancelConnect = vm::cancelConnect,
                    onCreateHostGroup = vm::createHostGroup,
                    onDisconnectWifiDirect = vm::disconnectWifiDirect,
                    hasWifiPermissions = vm::hasWifiPermissions,
                    requiredWifiPermissions = vm::requiredWifiPermissions,
                    onRefreshScanReadiness = vm::refreshScanReadiness,
                    onUpdateDisplayName = vm::setDisplayName,
                    onUpdateProfileAvatar = vm::updateProfileAvatar,
                    onUpdateProfileAvatarFile = vm::updateProfileAvatarFromFile,
                    onRemoveProfileAvatar = vm::removeProfileAvatar,
                    createAvatarCameraFile = vm::createAvatarCameraTempFile,
                    onSetVisualStyle = vm::setVisualStyle,
                    onSetDarkMode = vm::setDarkMode,
                    onStartCallFromLog = { log ->
                        val existing = activeCall
                        if (existing != null && existing.stage != CallStage.ENDED && existing.peerId == log.peerId) {
                            openOrRestoreCallRoute(
                                existing.callId,
                                existing.peerId,
                                existing.peerName,
                                existing.isVideo,
                                existing.isIncoming,
                                false
                            )
                        } else {
                            val peerConnected = state.activeConnection.isSocketConnected &&
                                (state.activeConnection.peerId == log.peerId ||
                                    container.transportEngine.getPeerIp(log.peerId) != null)
                            if (!peerConnected) {
                                vm.showFeedback("برای تماس با ${log.peerName} ابتدا از تب «دستگاه‌های نزدیک» متصل شوید.")
                            } else {
                                val callId = UUID.randomUUID().toString()
                                container.transportEngine.sendPacketToPeer(
                                    log.peerId,
                                    P2pPacket.CallInvite(
                                        callId = callId,
                                        callerName = state.settings.displayName,
                                        isVideo = log.isVideo
                                    )
                                )
                                openOrRestoreCallRoute(callId, log.peerId, log.peerName, log.isVideo, false, false)
                            }
                        }
                    },
                    onClearCallLogs = vm::clearCallLogs,
                    onClearFeedback = vm::clearFeedback,
                    onOpenUserGuide = {
                        navController.navigate(UserGuideRoute)
                    },
                    onOpenGamesHub = {
                        navController.navigate(GamesHubRoute())
                    },
                    onOpenSettings = {
                        navController.navigate(SettingsRoute)
                    },
                    onCompleteSpotlightSection = vm::completeSpotlightSection,
                    onRestartSpotlightTour = vm::restartSpotlightTour,
                    suspendAutoSpotlightTour = showSplash || requiresAppLock,
                    onOpenQrScanner = {
                        navController.navigate(QrScannerRoute)
                    },
                    onBuildMyQrCardModel = {
                        val hint = container.transportEngine.getLocalQrShareHint()
                        PeykQrCardModel(
                            title = state.settings.displayName,
                            badgeLabel = "اکانت شخصی پیک",
                            subtitle = "شناسه: ${hint.localPeerId.take(8)} • ${hint.wifiDeviceName}",
                            copyValue = hint.localPeerId,
                            copyLabel = "شناسه اکانت پیک",
                            qrPayload = PeykQrCodec.encodeAccount(
                                peerId = hint.localPeerId,
                                displayName = state.settings.displayName,
                                hint = hint
                            ),
                            avatarPath = state.settings.avatarPath,
                            isAccount = true
                        )
                    }
                )
            }

            composable<ChatRoute> { entry ->
                val route = entry.toRoute<ChatRoute>()
                val vm: ChatViewModel = viewModel(
                    key = "chat_${route.chatId}",
                    factory = ChatViewModel.Factory(route.chatId, container)
                )
                val state by vm.uiState.collectAsStateWithLifecycle()
                ChatScreen(
                    uiState = state,
                    visualStyle = visualStyle,
                    viewModel = vm,
                    onBack = { navController.popBackStack() },
                    onOpenChatInfo = {
                        navController.navigate(ChatInfoRoute(route.chatId))
                    },
                    onStartCall = { callId, peerId, peerName, isVideo ->
                        val existing = activeCall
                        if (existing != null && existing.stage != CallStage.ENDED && existing.peerId == peerId) {
                            openOrRestoreCallRoute(
                                existing.callId,
                                existing.peerId,
                                existing.peerName,
                                existing.isVideo,
                                existing.isIncoming,
                                false
                            )
                        } else {
                            openOrRestoreCallRoute(callId, peerId, peerName, isVideo, false, false)
                        }
                    },
                    onOpenMediaViewer = { filePath, title, isVideo ->
                        navController.navigate(MediaViewerRoute(filePath, title, isVideo))
                    },
                    onOpenGames = {
                        navController.navigate(GamesHubRoute(route.chatId))
                    },
                    completedSpotlightSections = completedSpotlightSections,
                    isPreferencesHydrated = isPreferencesHydrated,
                    onCompleteSpotlightSection = completeSection
                )
            }

            composable<CreateRoomRoute> { entry ->
                val route = entry.toRoute<CreateRoomRoute>()
                val vm: CreateRoomViewModel = viewModel(
                    key = "create_room_${route.isChannel}",
                    factory = CreateRoomViewModel.Factory(route.isChannel, container)
                )
                val peers by vm.directPeers.collectAsStateWithLifecycle()
                CreateRoomScreen(
                    isChannel = route.isChannel,
                    directPeers = peers,
                    onBack = { navController.popBackStack() },
                    onCreate = { title, desc, isPublic, signMsgs, slowSec, onlyAdmins, avatarUri, selected ->
                        vm.createRoom(
                            title = title,
                            description = desc,
                            isPublic = isPublic,
                            signMessages = signMsgs,
                            slowModeSec = slowSec,
                            onlyAdminsCanPost = onlyAdmins,
                            avatarUri = avatarUri,
                            selectedPeers = selected,
                            onCreated = { newChatId ->
                                navController.popBackStack()
                                navController.navigate(ChatRoute(newChatId))
                            }
                        )
                    },
                    completedSpotlightSections = completedSpotlightSections,
                    isPreferencesHydrated = isPreferencesHydrated,
                    onCompleteSpotlightSection = completeSection
                )
            }

            composable<ChatInfoRoute> { entry ->
                val route = entry.toRoute<ChatInfoRoute>()
                val vm: ChatInfoViewModel = viewModel(
                    key = "info_${route.chatId}",
                    factory = ChatInfoViewModel.Factory(route.chatId, container)
                )
                val state by vm.uiState.collectAsStateWithLifecycle()
                ChatInfoScreen(
                    uiState = state,
                    viewModel = vm,
                    onBack = { navController.popBackStack() },
                    onOpenMediaViewer = { filePath, title, isVideo ->
                        navController.navigate(MediaViewerRoute(filePath, title, isVideo))
                    },
                    onRoomDeleted = {
                        navController.popBackStack(HomeRoute, inclusive = false)
                    },
                    completedSpotlightSections = completedSpotlightSections,
                    isPreferencesHydrated = isPreferencesHydrated,
                    onCompleteSpotlightSection = completeSection,
                    onBuildChatQrCardModel = { targetChat: PeerChatEntity ->
                        val hint = container.transportEngine.getLocalQrShareHint()
                        if (targetChat.chatType == ChatType.DIRECT) {
                            PeykQrCardModel(
                                title = targetChat.displayName,
                                badgeLabel = "اکانت مخاطب پیک",
                                subtitle = "شناسه: ${targetChat.peerId.take(8)}",
                                copyValue = targetChat.peerId,
                                copyLabel = "شناسه کاربر پیک",
                                qrPayload = PeykQrCodec.encodeAccount(
                                    peerId = targetChat.peerId,
                                    displayName = targetChat.displayName
                                ),
                                avatarPath = targetChat.avatarPath,
                                avatarColorIndex = targetChat.avatarColorIndex,
                                chatType = ChatType.DIRECT,
                                isAccount = true
                            )
                        } else {
                            val badge = when {
                                targetChat.chatType == ChatType.CHANNEL && targetChat.isPublic -> "کانال عمومی پیک"
                                targetChat.chatType == ChatType.CHANNEL -> "کانال خصوصی پیک"
                                targetChat.isPublic -> "گروه عمومی پیک"
                                else -> "گروه خصوصی پیک"
                            }
                            PeykQrCardModel(
                                title = targetChat.displayName,
                                badgeLabel = badge,
                                subtitle = if (targetChat.chatType == ChatType.CHANNEL) {
                                    "${state.members.size.coerceAtLeast(targetChat.memberCount)} مشترک"
                                } else {
                                    "${state.members.size.coerceAtLeast(targetChat.memberCount)} عضو"
                                },
                                copyValue = targetChat.inviteLink,
                                copyLabel = "لینک دعوت آفلاین",
                                qrPayload = PeykQrCodec.encodeRoom(
                                    chat = targetChat,
                                    localDisplayName = settings.displayName,
                                    hint = hint
                                ),
                                avatarPath = targetChat.avatarPath,
                                avatarColorIndex = targetChat.avatarColorIndex,
                                chatType = targetChat.chatType,
                                isAccount = false
                            )
                        }
                    }
                )
            }

            composable<CallRoute> { entry ->
                val route = entry.toRoute<CallRoute>()
                val vm: CallViewModel = viewModel(
                    key = "call_${route.callId}",
                    factory = CallViewModel.Factory(
                        callId = route.callId,
                        peerId = route.peerId,
                        peerName = route.peerName,
                        isVideo = route.isVideo,
                        isIncoming = route.isIncoming,
                        autoAccept = route.autoAccept,
                        container = container
                    )
                )
                val state by vm.uiState.collectAsStateWithLifecycle()
                CallScreen(
                    uiState = state,
                    viewModel = vm,
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable<MediaViewerRoute> { entry ->
                val route = entry.toRoute<MediaViewerRoute>()
                MediaViewerScreen(
                    filePath = route.filePath,
                    title = route.title,
                    isVideo = route.isVideo,
                    onBack = { navController.popBackStack() },
                    onShare = { path ->
                        val mime = if (route.isVideo) "video/*" else "image/*"
                        container.chatRepository.shareFileWithSystem(path, mime)
                    }
                )
            }

            composable<UserGuideRoute> { entry ->
                val homeEntry = remember(entry) { navController.getBackStackEntry<HomeRoute>() }
                val homeVm: HomeViewModel = viewModel(
                    viewModelStoreOwner = homeEntry,
                    factory = HomeViewModel.Factory(container)
                )
                UserGuideScreen(
                    onBack = { navController.popBackStack() },
                    onGoToNearbyPeers = {
                        homeVm.onSelectTab(1)
                        navController.popBackStack()
                    },
                    onOpenGamesHub = {
                        navController.navigate(GamesHubRoute())
                    },
                    completedSpotlightSections = completedSpotlightSections,
                    isPreferencesHydrated = isPreferencesHydrated,
                    onCompleteSpotlightSection = completeSection
                )
            }

            composable<GamesHubRoute> { entry ->
                val route = entry.toRoute<GamesHubRoute>()
                val vm: GamesViewModel = viewModel(factory = GamesViewModel.Factory(container))
                val state by vm.uiState.collectAsStateWithLifecycle()
                GamesHubScreen(
                    uiState = state,
                    onBack = { navController.popBackStack() },
                    onImportPackageUri = vm::importPackage,
                    onInstallSampleGame = vm::installSampleGame,
                    onShareSampleTemplate = vm::shareSampleTemplatePackage,
                    onLaunchChess = { mode ->
                        vm.launchBuiltInChess(mode, route.chatId) { sessionId ->
                            navController.navigate(GamePlayRoute(sessionId))
                        }
                    },
                    onLaunchTicTacToe = { mode ->
                        vm.launchBuiltInTicTacToe(mode, route.chatId) { sessionId ->
                            navController.navigate(GamePlayRoute(sessionId))
                        }
                    },
                    onLaunchChuzan = { mode ->
                        vm.launchBuiltInChuzan(mode, route.chatId) { sessionId ->
                            navController.navigate(GamePlayRoute(sessionId))
                        }
                    },
                    onLaunchCustomGame = { game, multiplayer ->
                        vm.launchCustomGame(game, multiplayer, route.chatId) { sessionId ->
                            navController.navigate(GamePlayRoute(sessionId))
                        }
                    },
                    onShareInstalledGame = vm::shareInstalledGame,
                    onUninstallGame = vm::uninstallGame,
                    onOpenGuide = { navController.navigate(UserGuideRoute) },
                    onClearFeedback = vm::clearFeedback,
                    completedSpotlightSections = completedSpotlightSections,
                    isPreferencesHydrated = isPreferencesHydrated,
                    onCompleteSpotlightSection = completeSection
                )
            }

            composable<GamePlayRoute> {
                GamePlayScreen(
                    sessionManager = container.gameSessionManager,
                    onExit = { navController.popBackStack() }
                )
            }

            composable<SettingsRoute> {
                val vm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory(container))
                val state by vm.uiState.collectAsStateWithLifecycle()
                SettingsScreen(
                    uiState = state,
                    viewModel = vm,
                    onBack = { navController.popBackStack() },
                    onOpenUserGuide = { navController.navigate(UserGuideRoute) },
                    onOpenQrScanner = { navController.navigate(QrScannerRoute) },
                    onBuildMyQrCardModel = {
                        val hint = container.transportEngine.getLocalQrShareHint()
                        PeykQrCardModel(
                            title = state.settings.displayName,
                            badgeLabel = "اکانت شخصی پیک",
                            subtitle = "شناسه: ${hint.localPeerId.take(8)} • ${hint.wifiDeviceName}",
                            copyValue = hint.localPeerId,
                            copyLabel = "شناسه اکانت پیک",
                            qrPayload = PeykQrCodec.encodeAccount(
                                peerId = hint.localPeerId,
                                displayName = state.settings.displayName,
                                hint = hint
                            ),
                            avatarPath = state.settings.avatarPath,
                            isAccount = true
                        )
                    }
                )
            }

            composable<QrScannerRoute> {
                val hint = remember(settings.displayName) { container.transportEngine.getLocalQrShareHint() }
                val myQrModel = remember(settings.displayName, settings.avatarPath, hint) {
                    PeykQrCardModel(
                        title = settings.displayName,
                        badgeLabel = "اکانت شخصی پیک",
                        subtitle = "شناسه: ${hint.localPeerId.take(8)} • ${hint.wifiDeviceName}",
                        copyValue = hint.localPeerId,
                        copyLabel = "شناسه اکانت پیک",
                        qrPayload = PeykQrCodec.encodeAccount(
                            peerId = hint.localPeerId,
                            displayName = settings.displayName,
                            hint = hint
                        ),
                        avatarPath = settings.avatarPath,
                        isAccount = true
                    )
                }
                QrScannerScreen(
                    localPeerId = container.transportEngine.localDeviceId,
                    myQrCardModel = myQrModel,
                    onBack = { navController.popBackStack() },
                    onConnectAccountQr = { accountQr ->
                        val outcome = container.transportEngine.connectFromAccountQr(accountQr)
                        if (outcome == P2pTransportEngine.QrConnectOutcome.SCANNING_NEARBY) {
                            container.wifiDirectManager.logExternalEvent("QR: جستجوی دستگاه نزدیک ${accountQr.displayName}")
                        }
                        accountQr.peerId
                    },
                    onJoinRoomQr = { roomQr ->
                        container.transportEngine.joinAndConnectFromRoomQr(roomQr)
                        roomQr.chatId
                    },
                    onOpenChat = { targetChatId ->
                        navController.popBackStack()
                        navController.navigate(ChatRoute(targetChatId))
                    },
                    onFindInviteSlug = { slug ->
                        container.chatRepository.getRooms()
                            .firstOrNull { it.inviteLink.equals(slug, ignoreCase = true) }
                            ?.peerId
                    }
                )
            }
        }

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

    activeAuthChallenge?.let { challenge ->
        RemoteConnectionPasswordPromptDialog(
            peerName = challenge.displayName.ifBlank { "دستگاه مقابل" },
            errorMessage = authChallengeError,
            isBusy = authChallengeBusy,
            onDismiss = {
                activeAuthChallenge = null
                authChallengeError = null
                authChallengeBusy = false
            },
            onSubmit = { password ->
                authChallengeBusy = true
                authChallengeError = null
                container.transportEngine.submitConnectionPassword(challenge.peerId, password)
            }
        )
    }
}

@Composable
private fun AppLockPinGateOverlay(
    expectedPin: String,
    onUnlocked: () -> Unit
) {
    val palette = LocalChatPalette.current
    var pinInput by remember { mutableStateOf("") }
    var showPin by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = true) {}

    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                tonalElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 380.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(palette.accent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Pin,
                            contentDescription = "قفل برنامه",
                            tint = palette.accent,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Text(
                        text = "برنامه پیک قفل است",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "برای ورود و مشاهده پیام‌ها، کد PIN امنیتی را وارد کنید.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { raw ->
                            val clean = raw.filter { it.isDigit() }.take(8)
                            pinInput = clean
                            errorMsg = null
                            if (clean == expectedPin) {
                                onUnlocked()
                            }
                        },
                        label = { Text("کد PIN") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = if (showPin) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPin = !showPin }) {
                                Icon(
                                    imageVector = if (showPin) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (showPin) "مخفی کردن PIN" else "نمایش PIN"
                                )
                            }
                        },
                        isError = errorMsg != null,
                        supportingText = errorMsg?.let { err -> { Text(err) } },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("app_lock_gate_pin_input")
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Button(
                        onClick = {
                            if (pinInput == expectedPin) {
                                onUnlocked()
                            } else {
                                errorMsg = "کد PIN وارد شده نادرست است."
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("app_lock_gate_unlock_button")
                    ) {
                        Text("باز کردن قفل", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteConnectionPasswordPromptDialog(
    peerName: String,
    errorMessage: String?,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    val palette = LocalChatPalette.current
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        icon = {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                tint = palette.accent
            )
        },
        title = { Text("رمز عبور ارتباط با $peerName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "دستگاه «$peerName» برای برقراری ارتباط Wi-Fi Direct رمز عبور امنیتی تنظیم کرده است.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("رمز عبور ارتباط") },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (showPassword) "مخفی کردن رمز" else "نمایش رمز"
                            )
                        }
                    },
                    isError = errorMessage != null,
                    supportingText = errorMessage?.let { err -> { Text(err) } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("remote_auth_password_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(password.trim()) },
                enabled = !isBusy && password.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.onAccent
                ),
                modifier = Modifier.testTag("remote_auth_submit_button")
            ) {
                Text(if (isBusy) "در حال بررسی..." else "تایید و اتصال", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("انصراف")
            }
        }
    )
}
