package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.wifi.p2p.WifiP2pDevice
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings as SettingsIcon
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.compose.foundation.lazy.LazyRow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.local.CallLogEntity
import com.example.data.local.CallStatus
import com.example.data.local.ChatType
import com.example.data.local.PeerChatEntity
import com.example.data.local.PeykDatabase
import com.example.data.repository.ChatRepository
import com.example.p2p.ScanReadinessState
import com.example.p2p.mesh.PeerLinkKind
import com.example.p2p.mesh.PeerReachability
import com.example.ui.components.AnimatedDrawerRocket3DIcon
import com.example.ui.components.AvatarCropDialog
import com.example.ui.components.AvatarCropInput
import com.example.ui.components.MessageStatusTicks
import com.example.ui.components.NearbyPeersRadarSection
import com.example.ui.components.PeerAvatar
import com.example.ui.components.PeykCenterNoticeHost
import com.example.ui.components.PeykQrCardModel
import com.example.ui.components.PeykQrCodeDialog
import com.example.ui.components.ScanPrerequisitesDialog
import com.example.ui.components.formatTimeShort
import com.example.R
import com.example.ui.spotlight.PeykSpotlightSections
import com.example.ui.spotlight.SectionSpotlightAutoLauncher
import com.example.ui.spotlight.SpotlightTourOverlay
import com.example.ui.spotlight.SpotlightTourState
import com.example.ui.spotlight.rememberHomeSectionSpotlightSteps
import com.example.ui.spotlight.rememberSpotlightTourState
import com.example.ui.spotlight.spotlightOverlayRoot
import com.example.ui.spotlight.spotlightTarget
import com.example.ui.theme.AppDarkMode
import com.example.ui.theme.CallRejectRed
import com.example.ui.theme.ChatVisualStyle
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.YekanBakhDisplayFontFamily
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
    onOpenSettings: () -> Unit = {},
    onClearFeedback: () -> Unit = {},
    onCompleteSpotlightTour: () -> Unit = {},
    onCompleteSpotlightSection: (String) -> Unit = { onCompleteSpotlightTour() },
    onRestartSpotlightTour: () -> Unit = {},
    suspendAutoSpotlightTour: Boolean = false,
    onOpenQrScanner: () -> Unit = {},
    onBuildMyQrCardModel: (() -> PeykQrCardModel)? = null
) {
    val palette = LocalChatPalette.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var isSearchVisible by remember { mutableStateOf(false) }
    var showEditProfileDialog by remember { mutableStateOf(false) }
    var showMyQrDialog by remember { mutableStateOf(false) }
    var showStyleDialog by remember { mutableStateOf(false) }
    var showFabMenu by remember { mutableStateOf(false) }
    var showScanPrerequisitesDialog by remember { mutableStateOf(false) }
    var hasAttemptedPermissionPrompt by remember { mutableStateOf(false) }
    var pendingAvatarCameraFile by remember { mutableStateOf<File?>(null) }
    var pendingAvatarCropInput by remember { mutableStateOf<AvatarCropInput?>(null) }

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

    LaunchedEffect(uiState.feedbackMessage) {
        val msg = uiState.feedbackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onClearFeedback()
    }

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    BackHandler(enabled = isSearchVisible) {
        isSearchVisible = false
        onSearchQueryChange("")
    }

    val avatarMediaLauncher = com.example.media.rememberPeykMediaLauncher(
        onUriSelected = { uri ->
            pendingAvatarCropInput = AvatarCropInput.FromUri(uri)
        },
        onPickerUnavailable = { msg ->
            scope.launch { snackbarHostState.showSnackbar(msg) }
        }
    )

    fun launchAvatarGalleryPicker() {
        avatarMediaLauncher.launchImagePicker()
    }

    val avatarCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingAvatarCameraFile
        if (success && file != null && file.exists() && file.length() > 0L) {
            pendingAvatarCropInput = AvatarCropInput.FromFile(file, deleteSourceAfter = true)
        } else {
            file?.let { runCatching { it.delete() } }
            if (success) {
                scope.launch { snackbarHostState.showSnackbar("دوربین تصویری ذخیره نکرد؛ از گالری استفاده کنید") }
            }
        }
        pendingAvatarCameraFile = null
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            runCatching {
                val file = createAvatarCameraFile()
                pendingAvatarCameraFile = file
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                com.example.media.grantCameraUriPermissions(context, uri, isVideo = false)
                avatarCameraLauncher.launch(uri)
            }.onFailure {
                pendingAvatarCameraFile?.let { f -> runCatching { f.delete() } }
                pendingAvatarCameraFile = null
                scope.launch { snackbarHostState.showSnackbar("خطا در آماده‌سازی دوربین") }
            }
        } else {
            scope.launch { snackbarHostState.showSnackbar("دسترسی دوربین برای عکس پروفایل داده نشد") }
        }
    }

    fun launchAvatarCamera() {
        val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (hasCam) {
            runCatching {
                val file = createAvatarCameraFile()
                pendingAvatarCameraFile = file
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                com.example.media.grantCameraUriPermissions(context, uri, isVideo = false)
                avatarCameraLauncher.launch(uri)
            }.onFailure {
                pendingAvatarCameraFile?.let { f -> runCatching { f.delete() } }
                pendingAvatarCameraFile = null
                scope.launch { snackbarHostState.showSnackbar("دوربین در دسترس نیست؛ از گالری استفاده کنید") }
            }
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val wifiPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        val updated = onRefreshScanReadiness()
        if (!updated.hasAllPermissions) {
            hasAttemptedPermissionPrompt = true
            showScanPrerequisitesDialog = true
        } else if (updated.isReadyToScan) {
            showScanPrerequisitesDialog = false
            onDiscoverPeers()
        } else {
            showScanPrerequisitesDialog = true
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
            showScanPrerequisitesDialog = false
            onDiscoverPeers()
        } else {
            showScanPrerequisitesDialog = true
        }
    }

    fun openSafeSettingsIntent(primaryAction: String, fallbackAction: String? = null) {
        val launched = runCatching {
            context.startActivity(Intent(primaryAction).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            true
        }.getOrDefault(false)
        if (!launched && fallbackAction != null) {
            runCatching {
                context.startActivity(Intent(fallbackAction).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            }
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
            ModalDrawerSheet(
                windowInsets = WindowInsets(0),
                drawerContainerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .width(308.dp)
                    .fillMaxHeight()
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Full-bleed atmospheric Drawer Profile Header
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        palette.topBarContainer,
                                        palette.topBarContainer.copy(alpha = 0.92f),
                                        Color(0xFF102A43)
                                    )
                                )
                            )
                            .drawBehind {
                                drawCircle(
                                    color = palette.accent.copy(alpha = 0.16f),
                                    radius = size.maxDimension * 0.52f,
                                    center = Offset(size.width * 0.15f, size.height * 0.18f)
                                )
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.08f),
                                    radius = size.maxDimension * 0.34f,
                                    center = Offset(size.width * 0.88f, size.height * 0.82f),
                                    style = Stroke(width = 1.5f)
                                )
                            }
                            .statusBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 18.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { showEditProfileDialog = true }
                                        .testTag("drawer_avatar_button")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .border(2.dp, Color.White.copy(alpha = 0.72f), CircleShape)
                                            .padding(2.dp)
                                    ) {
                                        PeerAvatar(
                                            name = uiState.settings.displayName,
                                            colorIndex = 3,
                                            avatarPath = uiState.settings.avatarPath,
                                            useAppIconFallback = true,
                                            isOnline = uiState.wifiState.isWifiP2pEnabled,
                                            size = 68.dp
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(palette.accent)
                                            .border(1.5.dp, Color.White, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.CameraAlt,
                                            contentDescription = "تغییر عکس پروفایل",
                                            tint = palette.onAccent,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.White.copy(alpha = 0.14f),
                                        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.24f))
                                    ) {
                                        IconButton(
                                            onClick = { showMyQrDialog = true },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("drawer_my_qr_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.QrCode2,
                                                contentDescription = "QR کد اکانت من",
                                                tint = Color.White
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.White.copy(alpha = 0.14f),
                                        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.24f))
                                    ) {
                                        IconButton(
                                            onClick = {
                                                val nextDark = when (uiState.settings.darkMode) {
                                                    AppDarkMode.DARK -> AppDarkMode.LIGHT
                                                    else -> AppDarkMode.DARK
                                                }
                                                onSetDarkMode(nextDark)
                                            },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (palette.isDark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                                contentDescription = "تغییر حالت شب و روز",
                                                tint = Color.White
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showEditProfileDialog = true }
                                    .padding(vertical = 4.dp)
                            ) {
                                Text(
                                    text = uiState.settings.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = "ویرایش پروفایل",
                                    tint = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.White.copy(alpha = 0.12f),
                                border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.18f))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (uiState.activeConnection.isSocketConnected || uiState.wifiState.isWifiP2pEnabled) {
                                                    OnlineGreen
                                                } else {
                                                    Color(0xFFFFB74D)
                                                }
                                            )
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (uiState.activeConnection.isSocketConnected) {
                                            "متصل به ${uiState.activeConnection.peerName}"
                                        } else {
                                            "شناسه دستگاه: ${uiState.wifiState.localDeviceName}"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.9f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Scrollable Middle Navigation Menu
                    val drawerItemColors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = palette.accent.copy(alpha = if (palette.isDark) 0.20f else 0.14f),
                        selectedIconColor = palette.accent,
                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurface
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        NavigationDrawerItem(
                            label = { Text("پیام‌های ذخیره شده", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            selected = false,
                            icon = { Icon(Icons.Filled.Bookmark, contentDescription = null) },
                            shape = RoundedCornerShape(14.dp),
                            colors = drawerItemColors,
                            onClick = {
                                scope.launch { drawerState.close() }
                                onOpenChat(PeykDatabase.SAVED_MESSAGES_ID)
                            },
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        NavigationDrawerItem(
                            label = { Text("دستگاه‌های نزدیک", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            selected = uiState.selectedTab == 1,
                            icon = { Icon(Icons.Filled.Radar, contentDescription = null) },
                            shape = RoundedCornerShape(14.dp),
                            colors = drawerItemColors,
                            onClick = {
                                scope.launch { drawerState.close() }
                                onSelectTab(1)
                            },
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        NavigationDrawerItem(
                            label = { Text("تنظیمات", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            selected = false,
                            icon = { Icon(Icons.Filled.SettingsIcon, contentDescription = null) },
                            shape = RoundedCornerShape(14.dp),
                            colors = drawerItemColors,
                            onClick = {
                                scope.launch { drawerState.close() }
                                onOpenSettings()
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .testTag("drawer_settings")
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                        )

                        NavigationDrawerItem(
                            label = {
                                val skinLabel = if (uiState.settings.chatVisualStyle == ChatVisualStyle.TELEGRAM) {
                                    "ظاهر: تلگرام کلاسیک"
                                } else {
                                    "ظاهر: واتساپ"
                                }
                                Text(skinLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            selected = false,
                            icon = { Icon(Icons.Filled.Palette, contentDescription = null) },
                            shape = RoundedCornerShape(14.dp),
                            colors = drawerItemColors,
                            onClick = {
                                scope.launch { drawerState.close() }
                                showStyleDialog = true
                            },
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        NavigationDrawerItem(
                            label = { Text("بازی‌های دو و چندنفره", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            selected = false,
                            icon = { Icon(Icons.Filled.SportsEsports, contentDescription = null) },
                            shape = RoundedCornerShape(14.dp),
                            colors = drawerItemColors,
                            onClick = {
                                scope.launch { drawerState.close() }
                                onOpenGamesHub()
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .testTag("drawer_games_hub")
                        )
                        NavigationDrawerItem(
                            label = { Text("راهنمای گام‌به‌گام", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            selected = false,
                            icon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null) },
                            shape = RoundedCornerShape(14.dp),
                            colors = drawerItemColors,
                            onClick = {
                                scope.launch { drawerState.close() }
                                onOpenUserGuide()
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .testTag("drawer_user_guide")
                        )
                        NavigationDrawerItem(
                            label = { Text(stringResource(R.string.spotlight_restart_menu), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            selected = false,
                            icon = { Icon(Icons.Filled.TipsAndUpdates, contentDescription = null) },
                            shape = RoundedCornerShape(14.dp),
                            colors = drawerItemColors,
                            onClick = {
                                scope.launch { drawerState.close() }
                                onRestartSpotlightTour()
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .testTag("drawer_restart_spotlight_tour")
                        )
                    }

                    // Pinned Footer at Bottom of Drawer (Borderless Developer Credit)
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 18.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                val openedTgApp = runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=azadazerakhsh")).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                    true
                                }.getOrDefault(false)
                                if (!openedTgApp) {
                                    val openedWeb = runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/azadazerakhsh")).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        )
                                        true
                                    }.getOrDefault(false)
                                    if (!openedWeb) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar("ارتباط با توسعه‌دهنده در تلگرام: @azadazerakhsh")
                                        }
                                    }
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("drawer_developer_credit"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AnimatedDrawerRocket3DIcon(
                            accent = palette.accent,
                            isDark = palette.isDark,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "توسعه‌دهنده آزاد آذرخش",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "@azadazerakhsh • تلگرام",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = palette.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    ) {
        Scaffold(
            contentWindowInsets = WindowInsets.statusBars,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = palette.topBarContainer,
                        titleContentColor = palette.topBarContent,
                        navigationIconContentColor = palette.topBarContent,
                        actionIconContentColor = palette.topBarContent
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = { scope.launch { drawerState.open() } },
                            modifier = Modifier
                                .spotlightTarget(spotlightState, "drawer_menu_button")
                                .testTag("drawer_menu_button")
                        ) {
                            Icon(Icons.Filled.Menu, contentDescription = "منو")
                        }
                    },
                    title = {
                        if (isSearchVisible) {
                            TextField(
                                value = uiState.searchQuery,
                                onValueChange = onSearchQueryChange,
                                placeholder = {
                                    Text(
                                        "جستجو در چت‌ها...",
                                        color = palette.topBarContent.copy(alpha = 0.7f)
                                    )
                                },
                                singleLine = true,
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedTextColor = palette.topBarContent,
                                    unfocusedTextColor = palette.topBarContent,
                                    cursorColor = Color.White,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("home_search_input")
                            )
                        } else {
                            Column {
                                Text(
                                    text = "پیک",
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontFamily = YekanBakhDisplayFontFamily,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                )
                                val subtitle = when {
                                    uiState.activeConnection.isSocketConnected -> "متصل • ${uiState.activeConnection.peerName}"
                                    uiState.wifiState.isDiscovering -> "در حال جستجوی دستگاه..."
                                    uiState.wifiState.isConnected -> "متصل به گروه Wi-Fi Direct"
                                    else -> "پیام‌رسان آفلاین Wi-Fi Direct"
                                }
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.topBarContent.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    actions = {
                        val showSectionTourIcon = !isSearchVisible &&
                            uiState.settings.isPreferencesHydrated &&
                            activeSectionId !in uiState.settings.completedSpotlightSections
                        if (showSectionTourIcon) {
                            IconButton(
                                onClick = { scope.launch { spotlightState.startIfReady(force = true) } },
                                modifier = Modifier.testTag("home_spotlight_tour_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.TipsAndUpdates,
                                    contentDescription = stringResource(R.string.spotlight_button_cd)
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                if (isSearchVisible) {
                                    isSearchVisible = false
                                    onSearchQueryChange("")
                                } else {
                                    isSearchVisible = true
                                }
                            },
                            modifier = Modifier
                                .spotlightTarget(spotlightState, "home_search_button")
                                .testTag("home_search_button")
                        ) {
                            Icon(
                                imageVector = if (isSearchVisible) Icons.Filled.Close else Icons.Filled.Search,
                                contentDescription = "جستجو"
                            )
                        }
                    }
                )
            },
            bottomBar = {
                val navItemColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = palette.accent,
                    selectedTextColor = palette.accent,
                    indicatorColor = palette.accent.copy(alpha = if (palette.isDark) 0.22f else 0.15f),
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.navigationBarsPadding()
                ) {
                    NavigationBarItem(
                        selected = uiState.selectedTab == 0,
                        onClick = { onSelectTab(0) },
                        icon = { Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null) },
                        label = { Text("چت‌ها", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        colors = navItemColors,
                        modifier = Modifier
                            .spotlightTarget(spotlightState, "tab_chats")
                            .testTag("tab_chats")
                    )
                    NavigationBarItem(
                        selected = uiState.selectedTab == 1,
                        onClick = { onSelectTab(1) },
                        icon = { Icon(Icons.Outlined.Devices, contentDescription = null) },
                        label = { Text("دستگاه‌های نزدیک", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        colors = navItemColors,
                        modifier = Modifier
                            .spotlightTarget(spotlightState, "tab_nearby")
                            .testTag("tab_nearby")
                    )
                    NavigationBarItem(
                        selected = uiState.selectedTab == 2,
                        onClick = { onSelectTab(2) },
                        icon = { Icon(Icons.Outlined.Phone, contentDescription = null) },
                        label = { Text("تماس‌ها", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        colors = navItemColors,
                        modifier = Modifier.testTag("tab_calls")
                    )
                }
            },
            floatingActionButton = {
                if (uiState.selectedTab == 0) {
                    Box {
                        FloatingActionButton(
                            onClick = { showFabMenu = true },
                            containerColor = palette.fabContainer,
                            contentColor = palette.fabContent,
                            shape = CircleShape,
                            modifier = Modifier
                                .spotlightTarget(spotlightState, "scan_peers_fab")
                                .testTag("scan_peers_fab")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "ایجاد گروه یا کانال"
                            )
                        }

                    DropdownMenu(
                        expanded = showFabMenu,
                        onDismissRequest = { showFabMenu = false },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        DropdownMenuItem(
                            text = { Text("گروه جدید") },
                            leadingIcon = { Icon(Icons.Filled.Groups, contentDescription = null) },
                            onClick = {
                                showFabMenu = false
                                onCreateGroup()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("کانال جدید") },
                            leadingIcon = { Icon(Icons.Filled.Campaign, contentDescription = null) },
                            onClick = {
                                showFabMenu = false
                                onCreateChannel()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("اسکن دستگاه‌های نزدیک") },
                            leadingIcon = { Icon(Icons.Filled.Radar, contentDescription = null) },
                            onClick = {
                                showFabMenu = false
                                onSelectTab(1)
                                triggerPrincipledScan()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("اسکن QR کد") },
                            leadingIcon = { Icon(Icons.Filled.QrCodeScanner, contentDescription = null) },
                            onClick = {
                                showFabMenu = false
                                onOpenQrScanner()
                            },
                            modifier = Modifier.testTag("fab_menu_qr_scanner")
                        )
                    }
                }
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
                                    showScanPrerequisitesDialog = true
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
                                showScanPrerequisitesDialog = true
                            }
                        },
                        onCancelConnect = onCancelConnect,
                        onCreateHostGroup = {
                            val readiness = onRefreshScanReadiness()
                            if (readiness.isReadyToScan) {
                                onCreateHostGroup()
                            } else {
                                showScanPrerequisitesDialog = true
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

    if (showEditProfileDialog) {
        var nameInput by remember(uiState.settings.displayName) {
            mutableStateOf(uiState.settings.displayName)
        }
        AlertDialog(
            onDismissRequest = { showEditProfileDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface,
            title = { Text("ویرایش پروفایل") },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { launchAvatarGalleryPicker() }
                    ) {
                        Box(
                            modifier = Modifier
                                .border(2.dp, palette.accent.copy(alpha = 0.7f), CircleShape)
                                .padding(3.dp)
                        ) {
                            PeerAvatar(
                                name = nameInput.ifBlank { uiState.settings.displayName },
                                colorIndex = 3,
                                avatarPath = uiState.settings.avatarPath,
                                useAppIconFallback = true,
                                size = 88.dp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(palette.accent)
                                .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CameraAlt,
                                contentDescription = "انتخاب تصویر پروفایل",
                                tint = palette.onAccent,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    Text(
                        text = if (uiState.settings.avatarPath.isNullOrBlank()) {
                            "پیش‌فرض: آیکن رسمی پیام‌رسان پیک"
                        } else {
                            "برای تعویض تصویر از گالری یا دوربین استفاده کنید"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { launchAvatarGalleryPicker() },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("pick_profile_gallery")
                        ) {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("گالری", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = { launchAvatarCamera() },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("pick_profile_camera")
                        ) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("دوربین", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (!uiState.settings.avatarPath.isNullOrBlank()) {
                        TextButton(onClick = onRemoveProfileAvatar) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("بازگشت به آیکن رسمی پیک", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("نام نمایشی") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_name_input")
                    )
                    OutlinedButton(
                        onClick = {
                            showEditProfileDialog = false
                            showMyQrDialog = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("profile_dialog_qr_button")
                    ) {
                        Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("نمایش QR کد اکانت من", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateDisplayName(nameInput)
                        showEditProfileDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent
                    ),
                    modifier = Modifier.testTag("save_profile_button")
                ) {
                    Text("ذخیره", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditProfileDialog = false }) {
                    Text("بستن")
                }
            }
        )
    }

    if (showMyQrDialog) {
        val qrModel = remember(uiState.settings.displayName, uiState.settings.avatarPath, uiState.wifiState.localDeviceName) {
            onBuildMyQrCardModel?.invoke() ?: PeykQrCardModel(
                title = uiState.settings.displayName,
                badgeLabel = "اکانت شخصی پیک",
                subtitle = "دستگاه: ${uiState.wifiState.localDeviceName}",
                copyValue = uiState.wifiState.localDeviceName,
                copyLabel = "نام دستگاه Wi-Fi Direct",
                qrPayload = com.example.p2p.PeykQrCodec.encodeAccount(
                    peerId = uiState.wifiState.localDeviceAddress.ifBlank { uiState.wifiState.localDeviceName },
                    displayName = uiState.settings.displayName
                ),
                avatarPath = uiState.settings.avatarPath,
                isAccount = true
            )
        }
        PeykQrCodeDialog(
            model = qrModel,
            onDismiss = { showMyQrDialog = false },
            onOpenScanner = onOpenQrScanner
        )
    }

    pendingAvatarCropInput?.let { cropInput ->
        AvatarCropDialog(
            input = cropInput,
            onDismiss = { pendingAvatarCropInput = null },
            onCroppedFileReady = { croppedFile ->
                pendingAvatarCropInput = null
                onUpdateProfileAvatarFile(croppedFile)
            },
            onError = { msg ->
                pendingAvatarCropInput = null
                scope.launch { snackbarHostState.showSnackbar(msg) }
            }
        )
    }

    if (showStyleDialog) {
        val isTelegramSelected = uiState.settings.chatVisualStyle == ChatVisualStyle.TELEGRAM
        val isWhatsAppSelected = uiState.settings.chatVisualStyle == ChatVisualStyle.WHATSAPP
        AlertDialog(
            onDismissRequest = { showStyleDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface,
            title = {
                Text(
                    text = "انتخاب ظاهر پیام‌رسان",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isTelegramSelected) {
                            palette.accent.copy(alpha = if (palette.isDark) 0.20f else 0.12f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(
                            width = if (isTelegramSelected) 1.5.dp else 1.dp,
                            color = if (isTelegramSelected) palette.accent else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onSetVisualStyle(ChatVisualStyle.TELEGRAM)
                                showStyleDialog = false
                            }
                            .testTag("style_option_telegram")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF517DA2))
                                    .border(1.5.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "تلگرام کلاسیک",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "نوار آبی و حباب‌های سبز-آبی",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isTelegramSelected) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "انتخاب شده",
                                    tint = palette.accent,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isWhatsAppSelected) {
                            palette.accent.copy(alpha = if (palette.isDark) 0.20f else 0.12f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(
                            width = if (isWhatsAppSelected) 1.5.dp else 1.dp,
                            color = if (isWhatsAppSelected) palette.accent else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onSetVisualStyle(ChatVisualStyle.WHATSAPP)
                                showStyleDialog = false
                            }
                            .testTag("style_option_whatsapp")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF008069))
                                    .border(1.5.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "واتساپ",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "نوار سبز یشمی و حباب‌های زمردی",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isWhatsAppSelected) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "انتخاب شده",
                                    tint = palette.accent,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showStyleDialog = false }) {
                    Text("بستن")
                }
            }
        )
    }

    if (showScanPrerequisitesDialog) {
        val activity = context as? Activity
        val showSettingsFallback = hasAttemptedPermissionPrompt &&
            activity != null &&
            !uiState.scanReadiness.hasAllPermissions &&
            requiredWifiPermissions().none { perm ->
                ActivityCompat.shouldShowRequestPermissionRationale(activity, perm)
            }

        ScanPrerequisitesDialog(
            readiness = uiState.scanReadiness,
            showAppSettingsHint = showSettingsFallback,
            onDismiss = { showScanPrerequisitesDialog = false },
            onRequestPermissions = { wifiPermissionLauncher.launch(requiredWifiPermissions()) },
            onOpenAppSettings = {
                runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null)
                        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    )
                }
            },
            onOpenLocationSettings = {
                openSafeSettingsIntent(
                    Settings.ACTION_LOCATION_SOURCE_SETTINGS,
                    Settings.ACTION_SETTINGS
                )
            },
            onOpenVpnSettings = {
                openSafeSettingsIntent(
                    Settings.ACTION_VPN_SETTINGS,
                    Settings.ACTION_WIRELESS_SETTINGS
                )
            },
            onOpenWifiSettings = {
                val wifiAction = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Settings.Panel.ACTION_WIFI
                } else {
                    Settings.ACTION_WIFI_SETTINGS
                }
                openSafeSettingsIntent(wifiAction, Settings.ACTION_WIFI_SETTINGS)
            },
            onRecheck = { onRefreshScanReadiness() },
            onStartScan = {
                val latest = onRefreshScanReadiness()
                if (latest.isReadyToScan) {
                    showScanPrerequisitesDialog = false
                    onDiscoverPeers()
                }
            }
        )
    }
}

@Composable
private fun ChatsTabContent(
    chats: List<PeerChatEntity>,
    selectedFolder: ChatFolderFilter,
    searchQuery: String,
    onSelectFolder: (ChatFolderFilter) -> Unit,
    activePeerId: String?,
    peerReachability: Map<String, PeerReachability>,
    onOpenChat: (String) -> Unit,
    onJumpToNearby: () -> Unit,
    spotlightState: SpotlightTourState
) {
    val palette = LocalChatPalette.current
    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = palette.accent.copy(alpha = if (palette.isDark) 0.22f else 0.16f),
        selectedLabelColor = palette.accent,
        selectedLeadingIconColor = palette.accent,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .spotlightTarget(spotlightState, "home_folder_chips")
                .testTag("home_folder_chips"),
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(ChatFolderFilter.entries, key = { it.name }) { folder ->
                FilterChip(
                    selected = selectedFolder == folder,
                    onClick = { onSelectFolder(folder) },
                    label = { Text(folder.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    colors = chipColors,
                    modifier = Modifier.testTag("folder_chip_${folder.name.lowercase()}")
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 88.dp)
        ) {
            items(chats, key = { it.peerId }) { chat ->
                val isSaved = chat.peerId == PeykDatabase.SAVED_MESSAGES_ID
                val linkKind = peerReachability[chat.peerId]?.kind
                val isOnline = (activePeerId != null && chat.peerId == activePeerId) ||
                    linkKind == PeerLinkKind.DIRECT ||
                    linkKind == PeerLinkKind.RELAY
                ChatListRow(
                    chat = chat,
                    isSavedMessages = isSaved,
                    isOnline = isOnline,
                    onClick = { onOpenChat(chat.peerId) }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 78.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
            }

            if (chats.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 28.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = if (searchQuery.isNotBlank()) Icons.Filled.Search else Icons.Outlined.ChatBubbleOutline,
                                contentDescription = null,
                                tint = LocalChatPalette.current.accent,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = if (searchQuery.isNotBlank()) {
                                    "نتیجه‌ای برای «$searchQuery» پیدا نشد"
                                } else {
                                    "در این پوشه هنوز گفتگویی وجود ندارد"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (searchQuery.isNotBlank()) {
                                    "عبارت دیگری جستجو کنید یا جستجو را ببندید."
                                } else {
                                    "می‌توانید با آیکون مداد شناور، گروه یا کانال جدید بسازید یا به تب دستگاه‌های نزدیک بروید."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else if (chats.size <= 1 && selectedFolder == ChatFolderFilter.ALL && searchQuery.isBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WifiTethering,
                                contentDescription = null,
                                tint = LocalChatPalette.current.accent,
                                modifier = Modifier.size(38.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "آماده گفتگوی آفلاین بدون اینترنت",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "برای گفتگو، ارسال فایل و تماس صوتی و تصویری با گوشی‌های اطراف، از تب «دستگاه‌های نزدیک» اسکن Wi-Fi Direct را شروع کنید.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = onJumpToNearby,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("پیدا کردن دستگاه‌های نزدیک", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatListRow(
    chat: PeerChatEntity,
    isSavedMessages: Boolean,
    isOnline: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalChatPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp)
            .testTag("chat_row_${chat.peerId}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PeerAvatar(
            name = chat.displayName,
            colorIndex = chat.avatarColorIndex,
            avatarPath = chat.avatarPath,
            isSavedMessages = isSavedMessages,
            isOnline = isOnline,
            size = 54.dp
        )
        Spacer(modifier = Modifier.width(13.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (chat.chatType == ChatType.GROUP || chat.chatType == ChatType.CHANNEL) {
                    Icon(
                        imageVector = if (chat.chatType == ChatType.CHANNEL) Icons.Filled.Campaign else Icons.Filled.Groups,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier
                            .padding(end = 5.dp)
                            .size(18.dp)
                    )
                }
                Text(
                    text = chat.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (chat.isMuted) {
                    Icon(
                        imageVector = Icons.Filled.NotificationsOff,
                        contentDescription = "بی‌صدا",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .size(14.dp)
                    )
                }
                if (chat.lastMessageIsOutgoing) {
                    MessageStatusTicks(
                        status = chat.lastMessageStatus,
                        tint = palette.outgoingMeta,
                        modifier = Modifier.padding(end = 4.dp)
                    )
                }
                Text(
                    text = formatTimeShort(chat.lastMessageTimestamp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = chat.lastMessagePreview.ifBlank { "بدون پیام" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (chat.unreadCount > 0) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(palette.accent)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = chat.unreadCount.toString(),
                            color = palette.onAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else if (chat.isPinned) {
                    Icon(
                        imageVector = Icons.Filled.PushPin,
                        contentDescription = "پین شده",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CallsTabContent(
    callLogs: List<CallLogEntity>,
    onCallClick: (CallLogEntity) -> Unit,
    onClearLogs: () -> Unit,
    spotlightState: SpotlightTourState
) {
    if (callLogs.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .padding(16.dp)
                    .spotlightTarget(spotlightState, "calls_tab_area")
            ) {
                Icon(
                    imageVector = Icons.Filled.Call,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.size(56.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "هنوز تماسی ثبت نشده است",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "تماس‌های صوتی و تصویری Wi-Fi Direct اینجا نمایش داده می‌شوند",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .spotlightTarget(spotlightState, "calls_tab_area"),
        contentPadding = PaddingValues(bottom = 88.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onClearLogs,
                    modifier = Modifier
                        .spotlightTarget(spotlightState, "calls_clear_button")
                        .testTag("calls_clear_button")
                ) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("پاک کردن تاریخچه", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        items(callLogs, key = { it.id }) { log ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onCallClick(log) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PeerAvatar(name = log.peerName, colorIndex = log.peerId.hashCode(), size = 48.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = log.peerName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val arrowIcon = when {
                            log.status == CallStatus.MISSED || log.status == CallStatus.REJECTED -> Icons.AutoMirrored.Filled.CallMissed
                            log.isOutgoing -> Icons.AutoMirrored.Filled.CallMade
                            else -> Icons.AutoMirrored.Filled.CallReceived
                        }
                        val arrowColor = if (log.status == CallStatus.COMPLETED) OnlineGreen else CallRejectRed
                        val statusText = when {
                            log.status == CallStatus.REJECTED -> "رد شده"
                            log.status == CallStatus.MISSED -> "بی‌پاسخ"
                            log.isOutgoing -> "خروجی"
                            else -> "ورودی"
                        }
                        Icon(
                            imageVector = arrowIcon,
                            contentDescription = null,
                            tint = arrowColor,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "$statusText • ${formatTimeShort(log.timestamp)} • ${ChatRepository.formatDuration(log.durationSec)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = { onCallClick(log) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (log.isVideo) Icons.Filled.Videocam else Icons.Filled.Call,
                        contentDescription = "تماس مجدد",
                        tint = LocalChatPalette.current.accent
                    )
                }
            }
        }
    }
}
