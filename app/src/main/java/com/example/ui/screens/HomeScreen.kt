package com.example.ui.screens

import android.net.Uri
import android.net.wifi.p2p.WifiP2pDevice
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import com.example.R
import com.example.data.local.CallLogEntity
import com.example.data.local.ChatType
import com.example.data.local.PeerChatEntity
import com.example.data.local.PeykDatabase
import com.example.p2p.ScanReadinessState
import com.example.rating.CafeBazaarRatingHelper
import com.example.ui.components.AvatarCropInput
import com.example.ui.components.NearbyPeersRadarSection
import com.example.ui.components.PeykCenterNoticeHost
import com.example.ui.components.PeykQrCardModel
import com.example.ui.components.rememberProfileAvatarPicker
import com.example.ui.spotlight.PeykSpotlightSections
import com.example.ui.spotlight.SectionSpotlightAutoLauncher
import com.example.ui.spotlight.SpotlightTourOverlay
import com.example.ui.spotlight.rememberHomeSectionSpotlightSteps
import com.example.ui.spotlight.rememberSpotlightTourState
import com.example.ui.spotlight.spotlightOverlayRoot
import com.example.ui.theme.AppDarkMode
import com.example.ui.theme.ChatVisualStyle
import com.example.ui.viewmodel.ChatFolderFilter
import com.example.ui.viewmodel.HomeUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: HomeUiState,
    onOpenChat: (String) -> Unit,
    onDeleteChat: (String) -> Unit = {},
    onCreateGroup: () -> Unit,
    onCreateChannel: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectTab: (Int) -> Unit,
    onSelectFolder: (ChatFolderFilter) -> Unit,
    onDiscoverPeers: () -> Unit,
    onConnectPeer: (WifiP2pDevice) -> Unit,
    onCancelConnect: () -> Unit = {},
    onCreateHostGroup: () -> Unit,
    onDisconnectWifiDirect: () -> Unit,
    hasWifiPermissions: () -> Boolean,
    requiredWifiPermissions: () -> Array<String>,
    onRefreshScanReadiness: () -> ScanReadinessState = { uiState.scanReadiness },
    onUpdateDisplayName: (String) -> Unit,
    onUpdateProfileAvatar: (Uri) -> Unit,
    onUpdateProfileAvatarFile: (File) -> Unit,
    onRemoveProfileAvatar: () -> Unit,
    createAvatarCameraFile: () -> File,
    onSetVisualStyle: (ChatVisualStyle) -> Unit,
    onSetDarkMode: (AppDarkMode) -> Unit,
    onStartCallFromLog: (CallLogEntity) -> Unit,
    onClearCallLogs: () -> Unit,
    onOpenUserGuide: () -> Unit = {},
    onOpenGamesHub: () -> Unit = {},
    onOpenPluginsHub: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onClearFeedback: () -> Unit = {},
    onCompleteSpotlightTour: () -> Unit = {},
    onCompleteSpotlightSection: (String) -> Unit = { onCompleteSpotlightTour() },
    onRestartSpotlightTour: () -> Unit = {},
    suspendAutoSpotlightTour: Boolean = false,
    hasActiveCall: Boolean = false,
    onMarkRatingPromptShown: () -> Unit = {},
    onSnoozeRatingPrompt: () -> Unit = {},
    onMarkAppRated: () -> Unit = {},
    onNeverShowRatingPrompt: () -> Unit = {},
    onOpenQrScanner: () -> Unit = {},
    onBuildMyQrCardModel: (() -> PeykQrCardModel)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var isSearchVisible by remember { mutableStateOf(false) }
    var showFabMenu by remember { mutableStateOf(false) }
    var dialogState by remember { mutableStateOf<HomeDialogState>(HomeDialogState.None) }
    var hasAttemptedPermissionPrompt by remember { mutableStateOf(false) }
    var pendingAvatarCropInput by remember { mutableStateOf<AvatarCropInput?>(null) }
    var pendingDeleteChat by remember { mutableStateOf<PeerChatEntity?>(null) }
    var hasAutoPromptedRatingThisSession by rememberSaveable { mutableStateOf(false) }

    val activeSectionId = when (uiState.selectedTab) {
        0 -> PeykSpotlightSections.HOME_CHATS
        1 -> PeykSpotlightSections.HOME_NEARBY
        else -> PeykSpotlightSections.HOME_CALLS
    }
    val homeSpotlightSteps = rememberHomeSectionSpotlightSteps(activeSectionId)
    val spotlightState = rememberSpotlightTourState(
        steps = homeSpotlightSteps,
        onPersistCompleted = { onCompleteSpotlightSection(activeSectionId) }
    )
    SectionSpotlightAutoLauncher(
        sectionId = activeSectionId,
        spotlightState = spotlightState,
        completedSections = uiState.settings.completedSpotlightSections,
        isPreferencesHydrated = uiState.settings.isPreferencesHydrated,
        suspendAutoStart = suspendAutoSpotlightTour,
        restartTrigger = uiState.spotlightRestartTrigger
    )

    val showSnackbar: (String) -> Unit = remember(scope, snackbarHostState) {
        { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
    }

    val openCafeBazaarAndNotify = remember(context, onMarkAppRated, showSnackbar) {
        {
            val result = CafeBazaarRatingHelper.openCafeBazaarRatingPage(context)
            if (result != CafeBazaarRatingHelper.RatingOpenResult.FAILED) {
                onMarkAppRated()
                showSnackbar(context.getString(R.string.rate_bazaar_thanks))
            } else {
                showSnackbar(context.getString(R.string.rate_bazaar_open_failed))
            }
        }
    }

    LaunchedEffect(uiState.feedbackMessage) {
        val msg = uiState.feedbackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onClearFeedback()
    }

    val isHomeIdleForRating = uiState.selectedTab == 0 &&
        uiState.settings.isPreferencesHydrated &&
        !suspendAutoSpotlightTour &&
        !spotlightState.isActive &&
        !drawerState.isOpen &&
        !isSearchVisible &&
        !hasActiveCall &&
        !showFabMenu &&
        dialogState == HomeDialogState.None &&
        pendingAvatarCropInput == null &&
        !hasAutoPromptedRatingThisSession

    LaunchedEffect(
        isHomeIdleForRating,
        uiState.settings.ratingFirstLaunchAtMs,
        uiState.settings.ratingLaunchCount,
        uiState.settings.ratingPromptCount,
        uiState.settings.ratingSnoozeUntilMs,
        uiState.settings.ratingHasRated,
        uiState.settings.ratingNeverShowAgain
    ) {
        if (!isHomeIdleForRating) return@LaunchedEffect
        if (!CafeBazaarRatingHelper.shouldShowAutoPrompt(uiState.settings, System.currentTimeMillis())) {
            return@LaunchedEffect
        }
        delay(CafeBazaarRatingHelper.AUTO_PROMPT_DELAY_MS)
        if (!CafeBazaarRatingHelper.shouldShowAutoPrompt(uiState.settings, System.currentTimeMillis())) {
            return@LaunchedEffect
        }
        hasAutoPromptedRatingThisSession = true
        onMarkRatingPromptShown()
        dialogState = HomeDialogState.RateBazaar
    }

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    BackHandler(enabled = isSearchVisible) {
        isSearchVisible = false
        onSearchQueryChange("")
    }

    val avatarPicker = rememberProfileAvatarPicker(
        createCameraTempFile = createAvatarCameraFile,
        onCropInputReady = { pendingAvatarCropInput = it },
        onFeedback = showSnackbar,
        cameraEmptyMessage = "دوربین تصویری ذخیره نکرد؛ از گالری استفاده کنید"
    )

    val wifiPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        val updated = onRefreshScanReadiness()
        if (!updated.hasAllPermissions) {
            hasAttemptedPermissionPrompt = true
            dialogState = HomeDialogState.ScanPrerequisites
        } else if (updated.isReadyToScan) {
            dialogState = HomeDialogState.None
            onDiscoverPeers()
        } else {
            dialogState = HomeDialogState.ScanPrerequisites
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshScanReadiness()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun triggerPrincipledScan() {
        val readiness = onRefreshScanReadiness()
        if (readiness.isReadyToScan) {
            dialogState = HomeDialogState.None
            onDiscoverPeers()
        } else {
            dialogState = HomeDialogState.ScanPrerequisites
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .spotlightOverlayRoot(spotlightState)
    ) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = !spotlightState.isActive,
            modifier = Modifier.focusProperties { canFocus = !spotlightState.isActive },
            drawerContent = {
                HomeDrawerContent(
                    uiState = uiState,
                    onCloseDrawer = { scope.launch { drawerState.close() } },
                    onEditProfile = { dialogState = HomeDialogState.EditProfile },
                    onOpenMyQr = { dialogState = HomeDialogState.MyQr },
                    onToggleDarkMode = onSetDarkMode,
                    onOpenChat = onOpenChat,
                    onSelectTab = onSelectTab,
                    onOpenSettings = onOpenSettings,
                    onOpenGamesHub = onOpenGamesHub,
                    onOpenPluginsHub = onOpenPluginsHub,
                    onOpenUserGuide = onOpenUserGuide,
                    onRestartSpotlightTour = onRestartSpotlightTour,
                    onRateOnCafeBazaar = openCafeBazaarAndNotify,
                    onShowMessage = showSnackbar,
                    isDrawerVisible = drawerState.isOpen || drawerState.isAnimationRunning
                )
            }
        ) {
            Scaffold(
                contentWindowInsets = WindowInsets.statusBars,
                topBar = {
                    HomeTopBar(
                        uiState = uiState,
                        activeSectionId = activeSectionId,
                        isSearchVisible = isSearchVisible,
                        spotlightState = spotlightState,
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                        onSearchQueryChange = onSearchQueryChange,
                        onToggleSearch = {
                            if (isSearchVisible) {
                                isSearchVisible = false
                                onSearchQueryChange("")
                            } else {
                                isSearchVisible = true
                            }
                        },
                        onStartTour = { scope.launch { spotlightState.startIfReady(force = true) } }
                    )
                },
                bottomBar = {
                    HomeBottomBar(
                        selectedTab = uiState.selectedTab,
                        spotlightState = spotlightState,
                        onSelectTab = onSelectTab
                    )
                },
                floatingActionButton = {
                    if (uiState.selectedTab == 0) {
                        HomeFabMenu(
                            expanded = showFabMenu,
                            spotlightState = spotlightState,
                            onExpandChange = { showFabMenu = it },
                            onCreateGroup = onCreateGroup,
                            onCreateChannel = onCreateChannel,
                            onScanNearby = {
                                onSelectTab(1)
                                triggerPrincipledScan()
                            },
                            onOpenQrScanner = onOpenQrScanner
                        )
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    when (uiState.selectedTab) {
                        0 -> ChatsTabContent(
                            chats = uiState.chats,
                            selectedFolder = uiState.folderFilter,
                            searchQuery = uiState.searchQuery,
                            onSelectFolder = onSelectFolder,
                            activePeerId = if (uiState.activeConnection.isSocketConnected) uiState.activeConnection.peerId else null,
                            peerReachability = uiState.peerReachability,
                            onOpenChat = onOpenChat,
                            onChatLongClick = { chat ->
                                if (chat.peerId == PeykDatabase.SAVED_MESSAGES_ID) {
                                    showSnackbar("گفتگوی پیام‌های ذخیره‌شده قابل حذف نیست")
                                } else {
                                    pendingDeleteChat = chat
                                }
                            },
                            onJumpToNearby = { onSelectTab(1) },
                            spotlightState = spotlightState
                        )

                        1 -> {
                            val hasWifiPerms = remember(uiState.scanReadiness.hasAllPermissions) {
                                hasWifiPermissions()
                            }
                            NearbyPeersRadarSection(
                                uiState = uiState,
                                hasPermissions = hasWifiPerms,
                                onRequestPermissions = {
                                    val readiness = onRefreshScanReadiness()
                                    if (readiness.isReadyToScan) {
                                        onDiscoverPeers()
                                    } else {
                                        dialogState = HomeDialogState.ScanPrerequisites
                                    }
                                },
                                onDiscoverPeers = { triggerPrincipledScan() },
                                onConnectPeer = { device ->
                                    val readiness = onRefreshScanReadiness()
                                    val permsOk = hasWifiPermissions() || readiness.hasAllPermissions
                                    val wifiOk = readiness.isWifiEnabled || uiState.wifiState.isWifiP2pEnabled
                                    if (permsOk && wifiOk) {
                                        onConnectPeer(device)
                                    } else {
                                        dialogState = HomeDialogState.ScanPrerequisites
                                    }
                                },
                                onCancelConnect = onCancelConnect,
                                onCreateHostGroup = {
                                    val readiness = onRefreshScanReadiness()
                                    if (readiness.isReadyToScan) {
                                        onCreateHostGroup()
                                    } else {
                                        dialogState = HomeDialogState.ScanPrerequisites
                                    }
                                },
                                onDisconnect = onDisconnectWifiDirect,
                                onOpenActiveChat = { peerId -> onOpenChat(peerId) },
                                spotlightState = spotlightState
                            )
                        }

                        else -> CallsTabContent(
                            callLogs = uiState.callLogs,
                            onCallClick = onStartCallFromLog,
                            onClearLogs = onClearCallLogs,
                            spotlightState = spotlightState
                        )
                    }
                }
            }
        }

        PeykCenterNoticeHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.Center)
        )

        SpotlightTourOverlay(state = spotlightState)
    }

    HomeDialogsHost(
        dialogState = dialogState,
        pendingAvatarCropInput = pendingAvatarCropInput,
        uiState = uiState,
        hasAttemptedPermissionPrompt = hasAttemptedPermissionPrompt,
        requiredWifiPermissions = requiredWifiPermissions,
        onRefreshScanReadiness = onRefreshScanReadiness,
        onRequestWifiPermissions = { wifiPermissionLauncher.launch(requiredWifiPermissions()) },
        onDiscoverPeers = onDiscoverPeers,
        onSetDialogState = { dialogState = it },
        onPickAvatarGallery = avatarPicker.launchGallery,
        onPickAvatarCamera = avatarPicker.launchCamera,
        onRemoveProfileAvatar = onRemoveProfileAvatar,
        onUpdateDisplayName = onUpdateDisplayName,
        onUpdateProfileAvatarFile = onUpdateProfileAvatarFile,
        onClearPendingAvatarCrop = { pendingAvatarCropInput = null },
        onSetVisualStyle = onSetVisualStyle,
        onBuildMyQrCardModel = onBuildMyQrCardModel,
        onOpenQrScanner = onOpenQrScanner,
        onRateNow = openCafeBazaarAndNotify,
        onSnoozeRating = onSnoozeRatingPrompt,
        onNeverShowRating = onNeverShowRatingPrompt,
        onShowMessage = showSnackbar
    )

    pendingDeleteChat?.let { target ->
        val (titleText, bodyText) = when (target.chatType) {
            ChatType.GROUP -> "حذف گروه" to "آیا می‌خواهید گروه «${target.displayName}» و تمام پیام‌های آن از بخش چت‌ها حذف شود؟"
            ChatType.CHANNEL -> "حذف کانال" to "آیا می‌خواهید کانال «${target.displayName}» و تمام پیام‌های آن از بخش چت‌ها حذف شود؟"
            else -> "حذف گفتگو" to "آیا می‌خواهید گفتگوی «${target.displayName}» و تمام پیام‌های آن از بخش چت‌ها حذف شود؟"
        }
        AlertDialog(
            onDismissRequest = { pendingDeleteChat = null },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface,
            icon = {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = {
                Text(
                    text = titleText,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(text = bodyText)
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteChat(target.peerId)
                        pendingDeleteChat = null
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.testTag("confirm_delete_chat_button")
                ) {
                    Text("حذف", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteChat = null },
                    modifier = Modifier.testTag("cancel_delete_chat_button")
                ) {
                    Text("انصراف")
                }
            }
        )
    }
}
