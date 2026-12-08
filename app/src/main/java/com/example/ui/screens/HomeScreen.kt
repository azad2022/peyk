package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.wifi.p2p.WifiP2pDevice
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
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
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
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
import com.example.ui.components.MessageStatusTicks
import com.example.ui.components.NearbyPeersRadarSection
import com.example.ui.components.PeerAvatar
import com.example.ui.components.ScanPrerequisitesDialog
import com.example.ui.components.formatTimeShort
import com.example.ui.theme.AppDarkMode
import com.example.ui.theme.CallRejectRed
import com.example.ui.theme.ChatVisualStyle
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import com.example.ui.viewmodel.ChatFolderFilter
import com.example.ui.viewmodel.HomeUiState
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
    onOpenGamesHub: () -> Unit = {}
) {
    val palette = LocalChatPalette.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var isSearchVisible by remember { mutableStateOf(false) }
    var showEditProfileDialog by remember { mutableStateOf(false) }
    var showStyleDialog by remember { mutableStateOf(false) }
    var showFabMenu by remember { mutableStateOf(false) }
    var showScanPrerequisitesDialog by remember { mutableStateOf(false) }
    var hasAttemptedPermissionPrompt by remember { mutableStateOf(false) }
    var pendingAvatarCameraFile by remember { mutableStateOf<File?>(null) }

    val avatarGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let(onUpdateProfileAvatar)
    }

    val avatarCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingAvatarCameraFile
        if (success && file != null) {
            onUpdateProfileAvatarFile(file)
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
                avatarCameraLauncher.launch(uri)
            }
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
                avatarCameraLauncher.launch(uri)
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

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier
                    .width(300.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Telegram-style Drawer Profile Header
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(palette.topBarContainer, palette.topBarContainer.copy(alpha = 0.85f))
                            )
                        )
                        .padding(horizontal = 20.dp, vertical = 24.dp)
                ) {
                    Column {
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
                                PeerAvatar(
                                    name = uiState.settings.displayName,
                                    colorIndex = 3,
                                    avatarPath = uiState.settings.avatarPath,
                                    isOnline = uiState.wifiState.isWifiP2pEnabled,
                                    size = 66.dp
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(palette.accent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CameraAlt,
                                        contentDescription = "تغییر عکس پروفایل",
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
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
                                    imageVector = Icons.Filled.DarkMode,
                                    contentDescription = "تغییر حالت شب و روز",
                                    tint = Color.White
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showEditProfileDialog = true }
                                .padding(vertical = 4.dp)
                        ) {
                            Text(
                                text = uiState.settings.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "ویرایش نام",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = if (uiState.activeConnection.isSocketConnected) {
                                "متصل به ${uiState.activeConnection.peerName}"
                            } else {
                                "دستگاه: ${uiState.wifiState.localDeviceName}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.8f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                NavigationDrawerItem(
                    label = { Text("گروه جدید") },
                    selected = false,
                    icon = { Icon(Icons.Filled.Groups, contentDescription = null) },
                    onClick = {
                        scope.launch { drawerState.close() }
                        onCreateGroup()
                    },
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .testTag("drawer_new_group")
                )
                NavigationDrawerItem(
                    label = { Text("کانال جدید") },
                    selected = false,
                    icon = { Icon(Icons.Filled.Campaign, contentDescription = null) },
                    onClick = {
                        scope.launch { drawerState.close() }
                        onCreateChannel()
                    },
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .testTag("drawer_new_channel")
                )
                NavigationDrawerItem(
                    label = { Text("پیام‌های ذخیره شده") },
                    selected = false,
                    icon = { Icon(Icons.Filled.Bookmark, contentDescription = null) },
                    onClick = {
                        scope.launch { drawerState.close() }
                        onOpenChat(PeykDatabase.SAVED_MESSAGES_ID)
                    },
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                NavigationDrawerItem(
                    label = { Text("دستگاه‌های نزدیک (Wi-Fi Direct)") },
                    selected = uiState.selectedTab == 1,
                    icon = { Icon(Icons.Filled.Radar, contentDescription = null) },
                    onClick = {
                        scope.launch { drawerState.close() }
                        onSelectTab(1)
                    },
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                NavigationDrawerItem(
                    label = {
                        val skinLabel = if (uiState.settings.chatVisualStyle == ChatVisualStyle.TELEGRAM) {
                            "ظاهر: تلگرام کلاسیک"
                        } else {
                            "ظاهر: واتساپ"
                        }
                        Text(skinLabel)
                    },
                    selected = false,
                    icon = { Icon(Icons.Filled.Palette, contentDescription = null) },
                    onClick = { showStyleDialog = true },
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                NavigationDrawerItem(
                    label = { Text("بازی‌های دو و چندنفره") },
                    selected = false,
                    icon = { Icon(Icons.Filled.SportsEsports, contentDescription = null) },
                    onClick = {
                        scope.launch { drawerState.close() }
                        onOpenGamesHub()
                    },
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .testTag("drawer_games_hub")
                )
                NavigationDrawerItem(
                    label = { Text("راهنمای گام‌به‌گام نرم‌افزار") },
                    selected = false,
                    icon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null) },
                    onClick = {
                        scope.launch { drawerState.close() }
                        onOpenUserGuide()
                    },
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .testTag("drawer_user_guide")
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp, horizontal = 16.dp))

                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Text(
                        text = "وضعیت شبکه آفلاین",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = uiState.wifiState.statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (uiState.wifiState.isConnected) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onDisconnectWifiDirect,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("قطع اتصال وای‌فای دایرکت")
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
                            modifier = Modifier.testTag("drawer_menu_button")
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
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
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
                        IconButton(
                            onClick = {
                                if (isSearchVisible) {
                                    isSearchVisible = false
                                    onSearchQueryChange("")
                                } else {
                                    isSearchVisible = true
                                }
                            },
                            modifier = Modifier.testTag("home_search_button")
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
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.navigationBarsPadding()
                ) {
                    NavigationBarItem(
                        selected = uiState.selectedTab == 0,
                        onClick = { onSelectTab(0) },
                        icon = { Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null) },
                        label = { Text("چت‌ها") },
                        modifier = Modifier.testTag("tab_chats")
                    )
                    NavigationBarItem(
                        selected = uiState.selectedTab == 1,
                        onClick = { onSelectTab(1) },
                        icon = { Icon(Icons.Outlined.Devices, contentDescription = null) },
                        label = { Text("دستگاه‌های نزدیک") },
                        modifier = Modifier.testTag("tab_nearby")
                    )
                    NavigationBarItem(
                        selected = uiState.selectedTab == 2,
                        onClick = { onSelectTab(2) },
                        icon = { Icon(Icons.Outlined.Phone, contentDescription = null) },
                        label = { Text("تماس‌ها") },
                        modifier = Modifier.testTag("tab_calls")
                    )
                }
            },
            floatingActionButton = {
                Box {
                    FloatingActionButton(
                        onClick = {
                            if (uiState.selectedTab == 0) {
                                showFabMenu = true
                            } else {
                                triggerPrincipledScan()
                            }
                        },
                        containerColor = palette.fabContainer,
                        contentColor = palette.fabContent,
                        shape = CircleShape,
                        modifier = Modifier.testTag("scan_peers_fab")
                    ) {
                        Icon(
                            imageVector = if (uiState.selectedTab == 0) Icons.Filled.Edit else Icons.Filled.Radar,
                            contentDescription = if (uiState.selectedTab == 0) "ایجاد گروه یا کانال" else "اسکن دستگاه‌های نزدیک"
                        )
                    }

                    DropdownMenu(
                        expanded = showFabMenu,
                        onDismissRequest = { showFabMenu = false }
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
                        onSelectFolder = onSelectFolder,
                        activePeerId = if (uiState.activeConnection.isSocketConnected) uiState.activeConnection.peerId else null,
                        onOpenChat = onOpenChat,
                        onJumpToNearby = { onSelectTab(1) }
                    )

                    1 -> NearbyPeersRadarSection(
                        uiState = uiState,
                        hasPermissions = hasWifiPermissions(),
                        onRequestPermissions = {
                            val readiness = onRefreshScanReadiness()
                            if (readiness.isReadyToScan) {
                                onDiscoverPeers()
                            } else {
                                showScanPrerequisitesDialog = true
                            }
                        },
                        onDiscoverPeers = { triggerPrincipledScan() },
                        onConnectPeer = onConnectPeer,
                        onCreateHostGroup = {
                            val readiness = onRefreshScanReadiness()
                            if (readiness.isReadyToScan) {
                                onCreateHostGroup()
                            } else {
                                showScanPrerequisitesDialog = true
                            }
                        },
                        onDisconnect = onDisconnectWifiDirect,
                        onOpenActiveChat = { peerId -> onOpenChat(peerId) }
                    )

                    else -> CallsTabContent(
                        callLogs = uiState.callLogs,
                        onCallClick = onStartCallFromLog,
                        onClearLogs = onClearCallLogs
                    )
                }
            }
        }
    }

    if (showEditProfileDialog) {
        var nameInput by remember(uiState.settings.displayName) {
            mutableStateOf(uiState.settings.displayName)
        }
        AlertDialog(
            onDismissRequest = { showEditProfileDialog = false },
            title = { Text("ویرایش پروفایل") },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    PeerAvatar(
                        name = nameInput.ifBlank { uiState.settings.displayName },
                        colorIndex = 3,
                        avatarPath = uiState.settings.avatarPath,
                        size = 82.dp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                avatarGalleryLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pick_profile_gallery")
                        ) {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("گالری", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { launchAvatarCamera() },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pick_profile_camera")
                        ) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("دوربین", fontSize = 12.sp)
                        }
                    }
                    if (!uiState.settings.avatarPath.isNullOrBlank()) {
                        TextButton(onClick = onRemoveProfileAvatar) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = null,
                                tint = CallRejectRed,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("حذف تصویر پروفایل", color = CallRejectRed)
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
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateDisplayName(nameInput)
                        showEditProfileDialog = false
                    },
                    modifier = Modifier.testTag("save_profile_button")
                ) {
                    Text("ذخیره")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditProfileDialog = false }) {
                    Text("بستن")
                }
            }
        )
    }

    if (showStyleDialog) {
        AlertDialog(
            onDismissRequest = { showStyleDialog = false },
            title = { Text("انتخاب ظاهر پیام‌رسان") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        tonalElevation = if (uiState.settings.chatVisualStyle == ChatVisualStyle.TELEGRAM) 4.dp else 0.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onSetVisualStyle(ChatVisualStyle.TELEGRAM)
                                showStyleDialog = false
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF517DA2))
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text("تلگرام کلاسیک", fontWeight = FontWeight.Bold)
                                Text("نوار آبی و حباب‌های سبز-آبی", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        tonalElevation = if (uiState.settings.chatVisualStyle == ChatVisualStyle.WHATSAPP) 4.dp else 0.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onSetVisualStyle(ChatVisualStyle.WHATSAPP)
                                showStyleDialog = false
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF075E54))
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text("واتساپ", fontWeight = FontWeight.Bold)
                                Text("نوار سبز یشمی و حباب‌های زمردی", style = MaterialTheme.typography.bodySmall)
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
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_FINE_LOCATION)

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
    onSelectFolder: (ChatFolderFilter) -> Unit,
    activePeerId: String?,
    onOpenChat: (String) -> Unit,
    onJumpToNearby: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(ChatFolderFilter.entries, key = { it.name }) { folder ->
                FilterChip(
                    selected = selectedFolder == folder,
                    onClick = { onSelectFolder(folder) },
                    label = { Text(folder.label) },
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
                val isOnline = activePeerId != null && chat.peerId == activePeerId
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

            if (chats.size <= 1 && selectedFolder == ChatFolderFilter.ALL) {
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
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "برای گفتگو، ارسال فایل و تماس صوتی و تصویری با گوشی‌های اطراف، از تب «دستگاه‌های نزدیک» اسکن Wi-Fi Direct را شروع کنید.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = onJumpToNearby) {
                            Text("پیدا کردن دستگاه‌های نزدیک")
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
                            color = Color.White,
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
    onClearLogs: () -> Unit
) {
    if (callLogs.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "تماس‌های صوتی و تصویری Wi-Fi Direct اینجا نمایش داده می‌شوند",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 88.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onClearLogs) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("پاک کردن تاریخچه")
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
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val arrowIcon = when {
                            log.status == CallStatus.MISSED || log.status == CallStatus.REJECTED -> Icons.AutoMirrored.Filled.CallMissed
                            log.isOutgoing -> Icons.AutoMirrored.Filled.CallMade
                            else -> Icons.AutoMirrored.Filled.CallReceived
                        }
                        val arrowColor = if (log.status == CallStatus.COMPLETED) OnlineGreen else CallRejectRed
                        Icon(
                            imageVector = arrowIcon,
                            contentDescription = null,
                            tint = arrowColor,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "${formatTimeShort(log.timestamp)} • ${ChatRepository.formatDuration(log.durationSec)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
