package com.example.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.example.AppContainer
import com.example.data.local.ChatType
import com.example.data.local.PeerChatEntity
import com.example.data.prefs.UserSettings
import com.example.p2p.P2pPacket
import com.example.p2p.P2pTransportEngine
import com.example.p2p.PeykQrCodec
import com.example.ui.components.PeykQrCardModel
import com.example.ui.screens.BotsHubScreen
import com.example.ui.screens.CallScreen
import com.example.ui.screens.ChatInfoScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.CreateRoomScreen
import com.example.ui.screens.GamePlayScreen
import com.example.ui.screens.GamesHubScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MediaViewerScreen
import com.example.ui.screens.PluginRuntimeScreen
import com.example.ui.screens.PluginsHubScreen
import com.example.ui.screens.QrScannerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.UserGuideScreen
import com.example.ui.viewmodel.BotsViewModel
import com.example.ui.viewmodel.CallStage
import com.example.ui.viewmodel.CallViewModel
import com.example.ui.viewmodel.ChatInfoViewModel
import com.example.ui.viewmodel.ChatViewModel
import com.example.ui.viewmodel.CreateRoomViewModel
import com.example.ui.viewmodel.GamesViewModel
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.PluginsViewModel
import com.example.ui.viewmodel.SettingsViewModel
import java.util.UUID

internal fun buildLocalAccountQrCardModel(
    container: AppContainer,
    displayName: String,
    avatarPath: String?
): PeykQrCardModel {
    val hint = container.transportEngine.getLocalQrShareHint()
    return PeykQrCardModel(
        title = displayName,
        badgeLabel = "اکانت شخصی پیک",
        subtitle = "شناسه: ${hint.localPeerId.take(8)} • ${hint.wifiDeviceName}",
        copyValue = hint.localPeerId,
        copyLabel = "شناسه اکانت پیک",
        qrPayload = PeykQrCodec.encodeAccount(
            peerId = hint.localPeerId,
            displayName = displayName,
            hint = hint
        ),
        avatarPath = avatarPath,
        isAccount = true
    )
}

internal fun buildChatQrCardModel(
    container: AppContainer,
    targetChat: PeerChatEntity,
    memberCount: Int,
    localDisplayName: String
): PeykQrCardModel {
    val hint = container.transportEngine.getLocalQrShareHint()
    return if (targetChat.chatType == ChatType.DIRECT) {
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
                "${memberCount.coerceAtLeast(targetChat.memberCount)} مشترک"
            } else {
                "${memberCount.coerceAtLeast(targetChat.memberCount)} عضو"
            },
            copyValue = targetChat.inviteLink,
            copyLabel = "لینک دعوت آفلاین",
            qrPayload = PeykQrCodec.encodeRoom(
                chat = targetChat,
                localDisplayName = localDisplayName,
                hint = hint
            ),
            avatarPath = targetChat.avatarPath,
            avatarColorIndex = targetChat.avatarColorIndex,
            chatType = targetChat.chatType,
            isAccount = false
        )
    }
}

@Composable
fun PeykNavGraph(
    navController: NavHostController,
    container: AppContainer,
    settings: UserSettings,
    suspendAutoSpotlightTour: Boolean,
    hasActiveCall: Boolean,
    activeCallPeerId: String?,
    activeCallId: String?,
    activeCallPeerName: String?,
    activeCallIsVideo: Boolean,
    activeCallIsIncoming: Boolean,
    onCompleteSpotlightSection: (String) -> Unit,
    onOpenOrRestoreCallRoute: (
        callId: String,
        peerId: String,
        peerName: String,
        isVideo: Boolean,
        isIncoming: Boolean,
        autoAccept: Boolean
    ) -> Unit,
    incomingPluginPackageUri: android.net.Uri? = null,
    onConsumeIncomingPluginPackageUri: () -> Unit = {}
) {
    val visualStyle = settings.chatVisualStyle
    val completedSpotlightSections = settings.completedSpotlightSections
    val isPreferencesHydrated = settings.isPreferencesHydrated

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
                onDeleteChat = vm::deleteChat,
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
                    if (hasActiveCall && activeCallId != null && activeCallPeerId == log.peerId) {
                        onOpenOrRestoreCallRoute(
                            activeCallId,
                            activeCallPeerId,
                            activeCallPeerName ?: log.peerName,
                            activeCallIsVideo,
                            activeCallIsIncoming,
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
                            onOpenOrRestoreCallRoute(callId, log.peerId, log.peerName, log.isVideo, false, false)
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
                onOpenPluginsHub = {
                    navController.navigate(PluginsHubRoute)
                },
                onOpenSettings = {
                    navController.navigate(SettingsRoute)
                },
                onCompleteSpotlightSection = vm::completeSpotlightSection,
                onRestartSpotlightTour = vm::restartSpotlightTour,
                suspendAutoSpotlightTour = suspendAutoSpotlightTour,
                hasActiveCall = hasActiveCall,
                onMarkRatingPromptShown = vm::markRatingPromptShown,
                onSnoozeRatingPrompt = vm::snoozeRatingPrompt,
                onMarkAppRated = vm::markAppRated,
                onNeverShowRatingPrompt = vm::neverShowRatingPrompt,
                onOpenQrScanner = {
                    navController.navigate(QrScannerRoute)
                },
                onBuildMyQrCardModel = {
                    buildLocalAccountQrCardModel(
                        container = container,
                        displayName = state.settings.displayName,
                        avatarPath = state.settings.avatarPath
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
            val scope = rememberCoroutineScope()
            val installedPlugins by container.pluginPackageManager.installedPluginsFlow
                .collectAsStateWithLifecycle(initialValue = emptyList())
            val chatPluginConfigsFlow = remember(route.chatId) {
                container.pluginPackageManager.observeChatPluginConfigs(route.chatId)
            }
            val chatPluginConfigs by chatPluginConfigsFlow
                .collectAsStateWithLifecycle(initialValue = emptyList())
            val enabledPluginIdsInChat = remember(chatPluginConfigs) {
                chatPluginConfigs.filter { it.isEnabled }.map { it.pluginId }.toSet()
            }
            ChatScreen(
                uiState = state,
                visualStyle = visualStyle,
                viewModel = vm,
                onBack = { navController.popBackStack() },
                onOpenChatInfo = {
                    navController.navigate(ChatInfoRoute(route.chatId))
                },
                onStartCall = { callId, peerId, peerName, isVideo ->
                    val currentCall = container.callSessionManager.activeCall.value
                    if (currentCall != null && currentCall.stage != CallStage.ENDED && currentCall.peerId == peerId) {
                        onOpenOrRestoreCallRoute(
                            currentCall.callId,
                            currentCall.peerId,
                            currentCall.peerName,
                            currentCall.isVideo,
                            currentCall.isIncoming,
                            false
                        )
                    } else {
                        onOpenOrRestoreCallRoute(callId, peerId, peerName, isVideo, false, false)
                    }
                },
                onOpenMediaViewer = { filePath, title, isVideo ->
                    navController.navigate(MediaViewerRoute(filePath, title, isVideo))
                },
                onOpenGames = {
                    navController.navigate(GamesHubRoute(route.chatId))
                },
                onOpenBots = {
                    navController.navigate(BotsHubRoute(route.chatId))
                },
                onOpenPluginsHub = {
                    navController.navigate(PluginsHubRoute)
                },
                onLaunchPlugin = { pluginId, chatId, sessionId, cardActionId ->
                    navController.navigate(
                        PluginRuntimeRoute(
                            pluginId = pluginId,
                            chatId = chatId,
                            sessionId = sessionId,
                            cardActionId = cardActionId
                        )
                    )
                },
                installedPlugins = installedPlugins,
                enabledPluginIdsInChat = enabledPluginIdsInChat,
                onTogglePluginInChat = { pluginId, enabled ->
                    scope.launch {
                        val targetChat = container.chatRepository.getChat(route.chatId)
                        val isRoom = targetChat?.chatType == ChatType.GROUP || targetChat?.chatType == ChatType.CHANNEL
                        if (isRoom) {
                            val role = targetChat?.myRole
                            if (role != com.example.data.local.MemberRole.OWNER &&
                                role != com.example.data.local.MemberRole.ADMIN
                            ) {
                                return@launch
                            }
                        }
                        val saved = container.pluginPackageManager.setPluginEnabledForChat(
                            chatId = route.chatId,
                            pluginId = pluginId,
                            enabled = enabled,
                            enabledByPeerId = container.transportEngine.localDeviceId
                        )
                        if (isRoom && saved != null) {
                            container.transportEngine.broadcastChatPluginConfigSync(saved)
                        }
                    }
                },
                onOpenChat = { targetChatId ->
                    if (targetChatId != route.chatId) {
                        navController.navigate(ChatRoute(targetChatId))
                    }
                },
                completedSpotlightSections = completedSpotlightSections,
                isPreferencesHydrated = isPreferencesHydrated,
                onCompleteSpotlightSection = onCompleteSpotlightSection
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
                onCompleteSpotlightSection = onCompleteSpotlightSection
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
                onOpenBotsHub = {
                    navController.navigate(BotsHubRoute(route.chatId))
                },
                completedSpotlightSections = completedSpotlightSections,
                isPreferencesHydrated = isPreferencesHydrated,
                onCompleteSpotlightSection = onCompleteSpotlightSection,
                onBuildChatQrCardModel = { targetChat: PeerChatEntity ->
                    buildChatQrCardModel(
                        container = container,
                        targetChat = targetChat,
                        memberCount = state.members.size,
                        localDisplayName = settings.displayName
                    )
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
                onCompleteSpotlightSection = onCompleteSpotlightSection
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
                onLaunchPeykRacing = { multiplayer ->
                    vm.launchBundledPeykRacing(multiplayer, route.chatId) { sessionId ->
                        navController.navigate(GamePlayRoute(sessionId))
                    }
                },
                onLaunchPeykMensch = { multiplayer ->
                    vm.launchBundledPeykMensch(multiplayer, route.chatId) { sessionId ->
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
                onCompleteSpotlightSection = onCompleteSpotlightSection
            )
        }

        composable<BotsHubRoute> { entry ->
            val route = entry.toRoute<BotsHubRoute>()
            val vm: BotsViewModel = viewModel(
                key = "bots_${route.chatId ?: "global"}",
                factory = BotsViewModel.Factory(route.chatId, container)
            )
            val state by vm.uiState.collectAsStateWithLifecycle()
            BotsHubScreen(
                uiState = state,
                onBack = { navController.popBackStack() },
                onImportPackageUri = vm::importPackage,
                onInstallSampleBot = vm::installSampleBot,
                onShareSampleTemplate = vm::shareSampleTemplatePackage,
                onShareInstalledBot = vm::shareInstalledBot,
                onAttachBotToGroup = vm::attachBotToGroup,
                onUninstallBot = vm::uninstallBot,
                onClearFeedback = vm::clearFeedback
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
                onOpenBotsHub = { navController.navigate(BotsHubRoute()) },
                onOpenQrScanner = { navController.navigate(QrScannerRoute) },
                onBuildMyQrCardModel = {
                    buildLocalAccountQrCardModel(
                        container = container,
                        displayName = state.settings.displayName,
                        avatarPath = state.settings.avatarPath
                    )
                }
            )
        }

        composable<QrScannerRoute> {
            val myQrModel = remember(settings.displayName, settings.avatarPath) {
                buildLocalAccountQrCardModel(
                    container = container,
                    displayName = settings.displayName,
                    avatarPath = settings.avatarPath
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
                        .firstOrNull { com.example.p2p.PeykInviteLinkParser.matchesInviteLink(it.inviteLink, slug) }
                        ?.peerId
                }
            )
        }

        composable<PluginsHubRoute> {
            val vm: PluginsViewModel = viewModel(factory = PluginsViewModel.Factory(container))
            val state by vm.uiState.collectAsStateWithLifecycle()
            PluginsHubScreen(
                uiState = state,
                incomingPackageUri = incomingPluginPackageUri,
                onConsumeIncomingPackageUri = onConsumeIncomingPluginPackageUri,
                onBack = { navController.popBackStack() },
                onInspectPackageUri = vm::inspectPackageUri,
                onConfirmPendingInstall = vm::confirmPendingInstall,
                onDismissPendingPreview = vm::dismissPendingPreview,
                onLaunchPlugin = { pluginId ->
                    navController.navigate(PluginRuntimeRoute(pluginId))
                },
                onLaunchPluginSession = { pluginId, chatId, sessionId ->
                    navController.navigate(
                        PluginRuntimeRoute(
                            pluginId = pluginId,
                            chatId = chatId.takeIf { it.isNotBlank() },
                            sessionId = sessionId
                        )
                    )
                },
                onTogglePluginEnabled = vm::togglePluginEnabled,
                onToggleCapabilityPermission = vm::toggleCapabilityPermission,
                onClearErrorLogs = vm::clearAllErrorLogs,
                onUninstallPlugin = vm::uninstallPlugin,
                onSharePlugin = vm::shareInstalledPlugin,
                onShareStarterTemplate = vm::shareStarterTemplate,
                onEnsureOfficialPlugin = vm::ensureOfficialPlugin,
                onRefreshMetrics = vm::refreshStorageMetrics,
                onClearFeedback = vm::clearFeedback,
                completedSpotlightSections = completedSpotlightSections,
                isPreferencesHydrated = isPreferencesHydrated,
                onCompleteSpotlightSection = onCompleteSpotlightSection
            )
        }

        composable<PluginRuntimeRoute> { entry ->
            val route = entry.toRoute<PluginRuntimeRoute>()
            PluginRuntimeScreen(
                pluginId = route.pluginId,
                container = container,
                darkMode = settings.darkMode,
                chatId = route.chatId,
                sessionId = route.sessionId,
                cardActionId = route.cardActionId,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
