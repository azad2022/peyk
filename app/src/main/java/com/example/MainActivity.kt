package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.p2p.CallSignalingEvent
import com.example.p2p.P2pPacket
import com.example.ui.components.IncomingCallBanner
import com.example.ui.components.IncomingGameBanner
import com.example.ui.components.PeykRocketSplashScreen
import com.example.ui.navigation.CallRoute
import com.example.ui.navigation.ChatInfoRoute
import com.example.ui.navigation.ChatRoute
import com.example.ui.navigation.CreateRoomRoute
import com.example.ui.navigation.GamePlayRoute
import com.example.ui.navigation.GamesHubRoute
import com.example.ui.navigation.HomeRoute
import com.example.ui.navigation.MediaViewerRoute
import com.example.ui.navigation.UserGuideRoute
import com.example.ui.screens.CallScreen
import com.example.ui.screens.ChatInfoScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.CreateRoomScreen
import com.example.ui.screens.GamePlayScreen
import com.example.ui.screens.GamesHubScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MediaViewerScreen
import com.example.ui.screens.UserGuideScreen
import com.example.ui.theme.PeykTheme
import com.example.ui.viewmodel.CallViewModel
import com.example.ui.viewmodel.ChatInfoViewModel
import com.example.ui.viewmodel.ChatViewModel
import com.example.ui.viewmodel.CreateRoomViewModel
import com.example.ui.viewmodel.GamesViewModel
import com.example.ui.viewmodel.HomeViewModel
import kotlinx.coroutines.launch
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PeykApplication).container

        setContent {
            val settings by container.prefsRepository.settingsFlow.collectAsStateWithLifecycle(
                initialValue = com.example.data.prefs.UserSettings()
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                PeykTheme(
                    visualStyle = settings.chatVisualStyle,
                    darkMode = settings.darkMode
                ) {
                    PeykNavApp(
                        container = container,
                        settings = settings
                    )
                }
            }
        }
    }
}

@Composable
private fun PeykNavApp(
    container: AppContainer,
    settings: com.example.data.prefs.UserSettings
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
    var incomingInvite by remember { mutableStateOf<CallSignalingEvent.IncomingInvite?>(null) }
    val incomingGameInvite by container.gameSessionManager.incomingInvite.collectAsStateWithLifecycle()
    var showSplash by rememberSaveable { mutableStateOf(true) }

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
                            navController.navigate(
                                CallRoute(
                                    callId = callId,
                                    peerId = log.peerId,
                                    peerName = log.peerName,
                                    isVideo = log.isVideo,
                                    isIncoming = false
                                )
                            )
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
                    onCompleteSpotlightSection = vm::completeSpotlightSection,
                    onRestartSpotlightTour = vm::restartSpotlightTour,
                    suspendAutoSpotlightTour = showSplash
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
                        navController.navigate(
                            CallRoute(
                                callId = callId,
                                peerId = peerId,
                                peerName = peerName,
                                isVideo = isVideo,
                                isIncoming = false
                            )
                        )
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
                    onCompleteSpotlightSection = completeSection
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
                    onLaunchNeonCity = { mode, playerCount ->
                        vm.launchBuiltInNeonCity(mode, playerCount, route.chatId) { sessionId ->
                            navController.navigate(GamePlayRoute(sessionId))
                        }
                    },
                    onLaunchTicTacToe = { mode ->
                        vm.launchBuiltInTicTacToe(mode, route.chatId) { sessionId ->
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
        }

        IncomingCallBanner(
            event = incomingInvite,
            onAccept = { invite ->
                incomingInvite = null
                container.transportEngine.sendPacket(P2pPacket.CallAccept(invite.callId))
                navController.navigate(
                    CallRoute(
                        callId = invite.callId,
                        peerId = invite.peerId,
                        peerName = invite.peerName,
                        isVideo = invite.isVideo,
                        isIncoming = true,
                        autoAccept = true
                    )
                )
            },
            onReject = { invite ->
                incomingInvite = null
                container.transportEngine.sendPacket(P2pPacket.CallReject(invite.callId))
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
        )

        IncomingGameBanner(
            invite = if (incomingInvite == null) incomingGameInvite else null,
            onAccept = { invite ->
                scope.launch {
                    val session = container.gameSessionManager.acceptIncomingInvite(invite)
                    navController.navigate(GamePlayRoute(session.sessionId))
                }
            },
            onReject = { invite ->
                container.gameSessionManager.dismissOrRejectInvite(invite)
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
        )

        AnimatedVisibility(
            visible = showSplash,
            exit = fadeOut(animationSpec = tween(durationMillis = 220))
        ) {
            PeykRocketSplashScreen(
                onFinished = { showSplash = false }
            )
        }
    }
}
