package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderDelete
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MarkChatRead
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneLocked
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenLockPortrait
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsSuggest
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.prefs.VideoCallQuality
import com.example.data.repository.ChatRepository
import com.example.data.repository.PeykStorageStats
import com.example.ui.components.PeerAvatar
import com.example.ui.components.PeykCenterNoticeHost
import com.example.ui.theme.AppDarkMode
import com.example.ui.theme.ChatVisualStyle
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.TgAccentSky
import com.example.ui.theme.TgBluePrimary
import com.example.ui.theme.WaGreenAccent
import com.example.ui.theme.WaTealPrimary
import com.example.ui.theme.YekanBakhDisplayFontFamily
import com.example.ui.viewmodel.SettingsUiState
import com.example.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenUserGuide: () -> Unit
) {
    val palette = LocalChatPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var showEditProfileDialog by remember { mutableStateOf(false) }
    var showConnectionPassDialog by remember { mutableStateOf(false) }
    var showAppLockDialog by remember { mutableStateOf(false) }
    var showClearMediaConfirm by remember { mutableStateOf(false) }
    var showClearCallsConfirm by remember { mutableStateOf(false) }
    var showClearAllConfirm by remember { mutableStateOf(false) }
    var showPrivacyPolicyDialog by remember { mutableStateOf(false) }
    var pendingAvatarCameraFile by remember { mutableStateOf<File?>(null) }
    var pendingAvatarCropInput by remember { mutableStateOf<com.example.ui.components.AvatarCropInput?>(null) }

    LaunchedEffect(uiState.feedbackMessage) {
        val msg = uiState.feedbackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearFeedback()
    }

    val avatarMediaLauncher = com.example.media.rememberPeykMediaLauncher(
        onUriSelected = { uri ->
            pendingAvatarCropInput = com.example.ui.components.AvatarCropInput.FromUri(uri)
        },
        onPickerUnavailable = { msg ->
            scope.launch { snackbarHostState.showSnackbar(msg) }
        }
    )

    val avatarCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingAvatarCameraFile
        if (success && file != null && file.exists() && file.length() > 0L) {
            pendingAvatarCropInput = com.example.ui.components.AvatarCropInput.FromFile(file, deleteSourceAfter = true)
        } else {
            file?.let { runCatching { it.delete() } }
        }
        pendingAvatarCameraFile = null
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            runCatching {
                val file = viewModel.createAvatarCameraTempFile()
                pendingAvatarCameraFile = file
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                com.example.media.grantCameraUriPermissions(context, uri, isVideo = false)
                avatarCameraLauncher.launch(uri)
            }.onFailure {
                pendingAvatarCameraFile?.let { f -> runCatching { f.delete() } }
                pendingAvatarCameraFile = null
                viewModel.showFeedback("دوربین در دسترس نیست؛ از گالری استفاده کنید")
            }
        } else {
            viewModel.showFeedback("دسترسی دوربین داده نشد")
        }
    }

    fun launchAvatarCamera() {
        val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (hasCam) {
            runCatching {
                val file = viewModel.createAvatarCameraTempFile()
                pendingAvatarCameraFile = file
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                com.example.media.grantCameraUriPermissions(context, uri, isVideo = false)
                avatarCameraLauncher.launch(uri)
            }.onFailure {
                pendingAvatarCameraFile?.let { f -> runCatching { f.delete() } }
                pendingAvatarCameraFile = null
                viewModel.showFeedback("دوربین در دسترس نیست؛ از گالری استفاده کنید")
            }
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val settings = uiState.settings

    Box(modifier = Modifier.fillMaxSize()) {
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
                            onClick = onBack,
                            modifier = Modifier.testTag("settings_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = "تنظیمات",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = YekanBakhDisplayFontFamily,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            )
                            Text(
                                text = "ظاهر، فونت، امنیت P2P، فایل‌ها و حافظه",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.topBarContent.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { viewModel.refreshStorageStats() },
                            modifier = Modifier.testTag("settings_refresh_storage")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "به‌روزرسانی وضعیت حافظه"
                            )
                        }
                    }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(innerPadding)
                    .navigationBarsPadding(),
                contentAlignment = Alignment.TopCenter
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 640.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Profile Summary Card
                    item {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showEditProfileDialog = true }
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PeerAvatar(
                                    name = settings.displayName,
                                    colorIndex = 3,
                                    avatarPath = settings.avatarPath,
                                    useAppIconFallback = true,
                                    isOnline = uiState.wifiState.isWifiP2pEnabled,
                                    size = 62.dp
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = settings.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = if (uiState.connection.isSocketConnected) {
                                            "متصل به ${uiState.connection.peerName}"
                                        } else {
                                            "شناسه: ${uiState.localWifiDeviceName.ifBlank { uiState.localDeviceId.take(10) }}"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = palette.accent.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            text = "شناسه دستگاه: ${uiState.localDeviceId.take(8)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.accent,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = { showEditProfileDialog = true },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_edit_profile_button")
                                ) {
                                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("ویرایش", maxLines = 1)
                                }
                            }
                        }
                    }

                    // 1. Appearance & Font Size
                    item {
                        SettingsSectionCard(
                            title = "ظاهر و اندازه فونت",
                            subtitle = "تغییر پوسته، تم تاریک/روشن و مقیاس نوشته‌های کل برنامه",
                            icon = Icons.Filled.Palette,
                            accentColor = palette.accent
                        ) {
                            Text(
                                text = "سبک طراحی محیط",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                VisualSkinChoiceCard(
                                    title = "تلگرام کلاسیک",
                                    subtitle = "آبی آسمان و کلاسیک",
                                    primarySwatch = TgBluePrimary,
                                    accentSwatch = TgAccentSky,
                                    selected = settings.chatVisualStyle == ChatVisualStyle.TELEGRAM,
                                    onClick = { viewModel.setVisualStyle(ChatVisualStyle.TELEGRAM) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_skin_telegram")
                                )
                                VisualSkinChoiceCard(
                                    title = "واتساپ",
                                    subtitle = "سبز یشمی و گرم",
                                    primarySwatch = WaTealPrimary,
                                    accentSwatch = WaGreenAccent,
                                    selected = settings.chatVisualStyle == ChatVisualStyle.WHATSAPP,
                                    onClick = { viewModel.setVisualStyle(ChatVisualStyle.WHATSAPP) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_skin_whatsapp")
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "حالت روشنایی",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                DarkModeChip(
                                    label = "سیستم",
                                    icon = Icons.Filled.SettingsSuggest,
                                    selected = settings.darkMode == AppDarkMode.SYSTEM,
                                    onClick = { viewModel.setDarkMode(AppDarkMode.SYSTEM) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_theme_system")
                                )
                                DarkModeChip(
                                    label = "روشن",
                                    icon = Icons.Filled.LightMode,
                                    selected = settings.darkMode == AppDarkMode.LIGHT,
                                    onClick = { viewModel.setDarkMode(AppDarkMode.LIGHT) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_theme_light")
                                )
                                DarkModeChip(
                                    label = "تیره",
                                    icon = Icons.Filled.DarkMode,
                                    selected = settings.darkMode == AppDarkMode.DARK,
                                    onClick = { viewModel.setDarkMode(AppDarkMode.DARK) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_theme_dark")
                                )
                            }

                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 14.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )

                            val pct = (settings.fontScale * 100f).roundToInt()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.FormatSize,
                                        contentDescription = null,
                                        tint = palette.accent,
                                        modifier = Modifier.size(19.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "اندازه فونت نرم‌افزار",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = palette.accent.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = "$pct٪",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.accent,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            Slider(
                                value = settings.fontScale,
                                onValueChange = { viewModel.setFontScale(it) },
                                valueRange = UserPreferencesRepository.MIN_FONT_SCALE..UserPreferencesRepository.MAX_FONT_SCALE,
                                steps = 9,
                                colors = SliderDefaults.colors(
                                    thumbColor = palette.accent,
                                    activeTrackColor = palette.accent
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_font_scale_slider")
                            )

                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val presets = listOf(
                                    0.85f to "کوچک",
                                    1.0f to "استاندارد",
                                    1.15f to "بزرگ",
                                    1.30f to "خیلی بزرگ"
                                )
                                presets.forEach { (presetScale, label) ->
                                    val selected = kotlin.math.abs(settings.fontScale - presetScale) < 0.03f
                                    FilterChip(
                                        selected = selected,
                                        onClick = { viewModel.setFontScale(presetScale) },
                                        label = { Text(label, maxLines = 1) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = palette.accent.copy(alpha = 0.18f),
                                            selectedLabelColor = palette.accent
                                        ),
                                        modifier = Modifier.testTag("settings_font_preset_$label")
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            // Live Chat Preview
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "پیش‌نمایش زنده در گفتگو",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        Surface(
                                            color = palette.incomingBubble,
                                            shape = RoundedCornerShape(14.dp, 14.dp, 14.dp, 4.dp),
                                            modifier = Modifier.align(Alignment.CenterStart)
                                        ) {
                                            Text(
                                                text = "سلام! فایل پروژه را بدون اینترنت بفرستم؟",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = palette.incomingText,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                            )
                                        }
                                    }
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        Surface(
                                            color = palette.outgoingBubble,
                                            shape = RoundedCornerShape(14.dp, 14.dp, 4.dp, 14.dp),
                                            modifier = Modifier.align(Alignment.CenterEnd)
                                        ) {
                                            Text(
                                                text = "بله حتماً، ارسال کن!",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = palette.outgoingText,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2. Security & Privacy
                    item {
                        SettingsSectionCard(
                            title = "امنیت و حریم خصوصی",
                            subtitle = "احراز هویت ارتباط مستقیم و محافظت از دسترسی",
                            icon = Icons.Filled.Security,
                            accentColor = palette.accent
                        ) {
                            SettingsSwitchActionRow(
                                icon = Icons.Filled.Lock,
                                title = "رمز عبور ارتباط با شما (P2P)",
                                subtitle = if (settings.requireConnectionPassword) {
                                    "فعال • گوشی‌های دیگر برای پیام یا تماس باید رمز را وارد کنند"
                                } else {
                                    "غیرفعال • دستگاه‌های نزدیک مستقیم متصل می‌شوند"
                                },
                                statusChip = if (settings.requireConnectionPassword) "محافظت‌شده" else null,
                                checked = settings.requireConnectionPassword,
                                onRowClick = { showConnectionPassDialog = true },
                                onCheckedChange = { enable ->
                                    if (enable) {
                                        if (settings.connectionPassword.length >= 3) {
                                            viewModel.setConnectionPasswordConfig(true, settings.connectionPassword)
                                        } else {
                                            showConnectionPassDialog = true
                                        }
                                    } else {
                                        viewModel.setConnectionPasswordConfig(false, settings.connectionPassword)
                                    }
                                },
                                modifier = Modifier.testTag("settings_connection_password_row")
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                            SettingsSwitchActionRow(
                                icon = Icons.Filled.Pin,
                                title = "قفل ورود به برنامه (PIN)",
                                subtitle = if (settings.appLockEnabled) {
                                    "فعال • هنگام باز کردن پیک کد PIN درخواست می‌شود"
                                } else {
                                    "غیرفعال • ورود مستقیم به پیام‌ها"
                                },
                                statusChip = if (settings.appLockEnabled) "قفل فعال" else null,
                                checked = settings.appLockEnabled,
                                onRowClick = { showAppLockDialog = true },
                                onCheckedChange = { enable ->
                                    if (enable) {
                                        if (settings.appLockPin.length >= 4) {
                                            viewModel.setAppLockConfig(true, settings.appLockPin)
                                        } else {
                                            showAppLockDialog = true
                                        }
                                    } else {
                                        viewModel.setAppLockConfig(false, settings.appLockPin)
                                    }
                                },
                                modifier = Modifier.testTag("settings_app_lock_row")
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                            SettingsToggleRow(
                                icon = Icons.Filled.MarkChatRead,
                                title = "ارسال رسید خوانده شدن پیام‌ها",
                                subtitle = "در صورت خاموش بودن، تیک دوم آبی برای فرستنده ارسال نمی‌شود",
                                checked = settings.sendReadReceipts,
                                onCheckedChange = viewModel::setSendReadReceipts,
                                testTag = "settings_read_receipts_switch"
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                            SettingsToggleRow(
                                icon = Icons.Filled.Keyboard,
                                title = "نمایش وضعیت «در حال نوشتن» و ضبط صدا",
                                subtitle = "مخاطب آنلاین متوجه تایپ یا ضبط ویس شما می‌شود",
                                checked = settings.shareTypingIndicator,
                                onCheckedChange = viewModel::setShareTypingIndicator,
                                testTag = "settings_typing_indicator_switch"
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                            SettingsToggleRow(
                                icon = Icons.Filled.WifiTethering,
                                title = "کمک به ارسال پیام‌ها در شبکه مش",
                                subtitle = "پیام‌های رمزنگاری‌شده دیگران به‌صورت ناشناس از طریق دستگاه شما به مقصد منتقل می‌شوند و محتوای آن‌ها هرگز قابل خواندن نیست",
                                checked = settings.allowMeshRelay,
                                onCheckedChange = viewModel::setAllowMeshRelay,
                                testTag = "settings_mesh_relay_switch"
                            )
                        }
                    }

                    // 3. Downloads & Calls
                    item {
                        SettingsSectionCard(
                            title = "دریافت فایل‌ها و تماس‌ها",
                            subtitle = "تایید دستی پیش از ذخیره فایل‌ها و کیفیت تماس تصویری",
                            icon = Icons.Filled.DownloadForOffline,
                            accentColor = palette.accent
                        ) {
                            SettingsToggleRow(
                                icon = Icons.Filled.PhoneLocked,
                                title = "تایید دستی فایل‌ها در چت خصوصی",
                                subtitle = "عکس، ویدیو، ویس و فایل‌های چت شخصی تا قبل از زدن دکمه «دانلود» ذخیره نمی‌شوند",
                                checked = settings.confirmDownloadPrivate,
                                onCheckedChange = viewModel::setConfirmDownloadPrivate,
                                testTag = "settings_confirm_dl_private_switch"
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                            SettingsToggleRow(
                                icon = Icons.Filled.Groups,
                                title = "تایید دستی فایل‌ها در گروه‌ها و کانال‌ها",
                                subtitle = "رسانه‌ها و فایل‌های ارسالی در گروه‌ها و کانال‌ها فقط با تایید شما دانلود می‌شوند",
                                checked = settings.confirmDownloadRooms,
                                onCheckedChange = viewModel::setConfirmDownloadRooms,
                                testTag = "settings_confirm_dl_rooms_switch"
                            )

                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 10.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            )

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Videocam,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "کیفیت ویدیوی تماس تصویری",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                VideoCallQuality.entries.forEach { quality ->
                                    val selected = settings.videoCallQuality == quality
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (selected) {
                                            palette.accent.copy(alpha = if (palette.isDark) 0.20f else 0.12f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainer
                                        },
                                        border = BorderStroke(
                                            width = if (selected) 1.5.dp else 0.8.dp,
                                            color = if (selected) palette.accent else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable { viewModel.setVideoCallQuality(quality) }
                                            .testTag("settings_video_quality_${quality.name}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(18.dp)
                                                    .clip(CircleShape)
                                                    .border(
                                                        width = 2.dp,
                                                        color = if (selected) palette.accent else MaterialTheme.colorScheme.outline,
                                                        shape = CircleShape
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (selected) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(10.dp)
                                                            .clip(CircleShape)
                                                            .background(palette.accent)
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = quality.label,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (selected) palette.accent else MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = quality.description,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 10.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            )

                            SettingsToggleRow(
                                icon = Icons.Filled.ScreenLockPortrait,
                                title = "روشن ماندن صفحه هنگام تماس",
                                subtitle = "جلوگیری از خاموش شدن صفحه نمایش حین مکالمه صوتی یا تصویری",
                                checked = settings.keepScreenOnInCalls,
                                onCheckedChange = viewModel::setKeepScreenOnInCalls,
                                testTag = "settings_keep_screen_on_switch"
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                            SettingsToggleRow(
                                icon = Icons.Filled.NotificationsActive,
                                title = "صدای اعلان و افکت‌های صوتی",
                                subtitle = "پخش افکت‌های صوتی بازی‌ها و اعلان‌های تعاملی",
                                checked = settings.soundEffectsEnabled,
                                onCheckedChange = viewModel::setSoundEffectsEnabled,
                                testTag = "settings_sound_effects_switch"
                            )
                        }
                    }

                    // 4. Storage & Clear Data
                    item {
                        StorageManagementCard(
                            stats = uiState.storageStats,
                            isBusy = uiState.isBusyStorageOp,
                            isRefreshing = uiState.isRefreshingStorage,
                            accentColor = palette.accent,
                            onClearCache = { viewModel.clearTempCache() },
                            onClearMedia = { showClearMediaConfirm = true },
                            onClearCalls = { showClearCallsConfirm = true },
                            onClearAllData = { showClearAllConfirm = true }
                        )
                    }

                    // 5. Privacy Policy (Siasat Harim Khosusi)
                    item {
                        SettingsSectionCard(
                            title = "سیاست حریم خصوصی پیک",
                            subtitle = "معماری محلی بدون سرور، شفافیت مجوزها و حقوق کاربر",
                            icon = Icons.Filled.PrivacyTip,
                            accentColor = palette.accent
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = OnlineGreen.copy(alpha = if (palette.isDark) 0.13f else 0.08f),
                                border = BorderStroke(0.8.dp, OnlineGreen.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.VerifiedUser,
                                        contentDescription = null,
                                        tint = if (palette.isDark) OnlineGreen else Color(0xFF0F8A47),
                                        modifier = Modifier.size(19.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "پیک ۱۰۰٪ آفلاین بر پایه Wi-Fi Direct و شبکه مش رمزنگاری‌شده است. هیچ پیام، تماس، فایل، شماره تلفن یا موقعیت جغرافیایی به هیچ سرور ابری یا شخص ثالثی ارسال نمی‌شود.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        lineHeight = 19.sp
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                PrivacySummaryBullet(
                                    title = "نگهداری انحصاری و رمزنگاری‌شده روی دستگاه:",
                                    description = "پیام‌ها، کلیدهای محلی و رسانه‌ها فقط در حافظه خصوصی گوشی ذخیره می‌شوند و پیام‌های شبکه مش با رمزنگاری سرتاسری ارسال می‌گردند.",
                                    accentColor = palette.accent
                                )
                                PrivacySummaryBullet(
                                    title = "مصرف دقیق مجوزهای سخت‌افزاری:",
                                    description = "میکروفون و دوربین فقط در زمان ثبت یا تماس، انتخابگر امن بدون دسترسی به کل گالری، مکان در اندروید ۱۲ و قبل فقط برای کشف Wi-Fi Direct، و اشتراک‌گذاری صفحه تنها با تایید سیستمی و اعلان فعال اجرا می‌شوند.",
                                    accentColor = palette.accent
                                )
                                PrivacySummaryBullet(
                                    title = "بدون ردیاب و حذف آنی:",
                                    description = "فاقد تبلیغات و ردیابی است و با «پاکسازی کامل داده‌ها» تمام اطلاعات برای همیشه حذف می‌شوند.",
                                    accentColor = palette.accent
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Button(
                                onClick = { showPrivacyPolicyDialog = true },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accent.copy(alpha = if (palette.isDark) 0.22f else 0.14f),
                                    contentColor = palette.accent
                                ),
                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_privacy_policy_button")
                            ) {
                                Icon(Icons.Filled.PrivacyTip, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "مطالعه متن کامل سیاست حریم خصوصی (۸ بند)",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // 6. Help & App Info
                    item {
                        SettingsSectionCard(
                            title = "راهنما و اطلاعات برنامه",
                            subtitle = "تورهای تعاملی و مستندات استفاده",
                            icon = Icons.Filled.Info,
                            accentColor = palette.accent
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.restartAllSpotlightTours() },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_reset_tours_button")
                            ) {
                                Icon(Icons.Filled.TipsAndUpdates, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("بازنشانی و اجرای مجدد تورهای راهنما", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = onOpenUserGuide,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_open_guide_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("مشاهده راهنمای گام‌به‌گام پیک", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "پیام‌رسان و مرکز بازی آفلاین پیک • نسخه ۱.۰ • ارتباط مستقیم Wi-Fi Direct بدون اینترنت",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        PeykCenterNoticeHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.Center)
        )
    }

    if (showEditProfileDialog) {
        SettingsEditProfileDialog(
            currentName = settings.displayName,
            avatarPath = settings.avatarPath,
            onDismiss = { showEditProfileDialog = false },
            onPickGallery = { avatarMediaLauncher.launchImagePicker() },
            onPickCamera = { launchAvatarCamera() },
            onRemoveAvatar = { viewModel.removeProfileAvatar() },
            onSaveName = { viewModel.setDisplayName(it) }
        )
    }

    pendingAvatarCropInput?.let { cropInput ->
        com.example.ui.components.AvatarCropDialog(
            input = cropInput,
            onDismiss = { pendingAvatarCropInput = null },
            onCroppedFileReady = { croppedFile ->
                pendingAvatarCropInput = null
                viewModel.updateProfileAvatarFromFile(croppedFile)
            },
            onError = { msg ->
                pendingAvatarCropInput = null
                viewModel.showFeedback(msg)
            }
        )
    }

    if (showConnectionPassDialog) {
        ConnectionPasswordDialog(
            initialPassword = settings.connectionPassword,
            isCurrentlyEnabled = settings.requireConnectionPassword,
            onDismiss = { showConnectionPassDialog = false },
            onSave = { enabled, pass ->
                viewModel.setConnectionPasswordConfig(enabled, pass)
                showConnectionPassDialog = false
            }
        )
    }

    if (showAppLockDialog) {
        AppLockPinDialog(
            initialPin = settings.appLockPin,
            isCurrentlyEnabled = settings.appLockEnabled,
            onDismiss = { showAppLockDialog = false },
            onSave = { enabled, pin ->
                viewModel.setAppLockConfig(enabled, pin)
                showAppLockDialog = false
            }
        )
    }

    if (showClearMediaConfirm) {
        AlertDialog(
            onDismissRequest = { showClearMediaConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("پاکسازی فایل‌ها و رسانه‌های چت") },
            text = {
                Text("تمام عکس‌ها، ویدیوها، فایل‌ها و ویس‌های دانلودشده در گفتگوها حذف می‌شوند اما متن پیام‌ها و تصویر پروفایل شما باقی می‌ماند.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearChatMediaFiles()
                        showClearMediaConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("پاکسازی رسانه")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearMediaConfirm = false }) { Text("انصراف") }
            }
        )
    }

    if (showClearCallsConfirm) {
        AlertDialog(
            onDismissRequest = { showClearCallsConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("پاکسازی تاریخچه تماس‌ها") },
            text = { Text("تمام سوابق تماس‌های صوتی و تصویری ثبت‌شده حذف خواهند شد.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearCallLogs()
                        showClearCallsConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("پاک کردن")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearCallsConfirm = false }) { Text("انصراف") }
            }
        )
    }

    if (showClearAllConfirm) {
        ClearDataConfirmDialog(
            onDismiss = { showClearAllConfirm = false },
            onConfirm = { resetPrefs ->
                viewModel.clearAllAppData(resetPrefs)
                showClearAllConfirm = false
            }
        )
    }

    if (showPrivacyPolicyDialog) {
        PrivacyPolicyDialog(
            onDismiss = { showPrivacyPolicyDialog = false }
        )
    }
}

@Composable
private fun PrivacySummaryBullet(
    title: String,
    description: String,
    accentColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(accentColor)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp
            )
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.58f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accentColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun VisualSkinChoiceCard(
    title: String,
    subtitle: String,
    primarySwatch: Color,
    accentSwatch: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalChatPalette.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) {
            palette.accent.copy(alpha = if (palette.isDark) 0.18f else 0.10f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = BorderStroke(
            width = if (selected) 1.6.dp else 0.8.dp,
            color = if (selected) palette.accent else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(primarySwatch)
                )
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(accentSwatch)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (selected) palette.accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DarkModeChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalChatPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) palette.accent else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (selected) palette.onAccent else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            width = if (selected) 0.dp else 0.8.dp,
            color = if (selected) Color.Transparent else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    val palette = LocalChatPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(21.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onAccent,
                checkedTrackColor = palette.accent
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SettingsSwitchActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    statusChip: String?,
    checked: Boolean,
    onRowClick: () -> Unit,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalChatPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onRowClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (checked) OnlineGreen else palette.accent,
            modifier = Modifier.size(21.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!statusChip.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = OnlineGreen.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = statusChip,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (palette.isDark) OnlineGreen else Color(0xFF0F8A47),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onAccent,
                checkedTrackColor = palette.accent
            )
        )
    }
}

@Composable
private fun StorageManagementCard(
    stats: PeykStorageStats,
    isBusy: Boolean,
    isRefreshing: Boolean,
    accentColor: Color,
    onClearCache: () -> Unit,
    onClearMedia: () -> Unit,
    onClearCalls: () -> Unit,
    onClearAllData: () -> Unit
) {
    val total = stats.totalBytes.coerceAtLeast(1L)
    val mediaColor = Color(0xFF0EA5E9)
    val gamesColor = Color(0xFF8B5CF6)
    val cacheColor = Color(0xFFF59E0B)
    val dbColor = Color(0xFF10B981)

    SettingsSectionCard(
        title = "مدیریت حافظه و پاکسازی",
        subtitle = "${stats.chatCount} گفتگو • ${stats.messageCount} پیام • ${stats.callLogCount} تماس ثبت‌شده",
        icon = Icons.Filled.Storage,
        accentColor = accentColor
    ) {
        if (isBusy || isRefreshing) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = accentColor
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "حجم کل استفاده‌شده توسط پیک",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = ChatRepository.formatFileSize(stats.totalBytes),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = accentColor
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Segmented Storage Breakdown Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            val parts = listOf(
                stats.mediaBytes to mediaColor,
                stats.gamesBytes to gamesColor,
                stats.cacheBytes to cacheColor,
                stats.databaseBytes to dbColor
            )
            parts.forEach { (bytes, color) ->
                val frac = bytes.toFloat() / total.toFloat()
                if (frac > 0.01f) {
                    Box(
                        modifier = Modifier
                            .weight(frac)
                            .height(12.dp)
                            .background(color)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StorageLegendRow("فایل‌ها و رسانه‌های چت", ChatRepository.formatFileSize(stats.mediaBytes), mediaColor)
            StorageLegendRow("بازی‌های نصب‌شده (.peykgame)", ChatRepository.formatFileSize(stats.gamesBytes), gamesColor)
            StorageLegendRow("حافظه کش موقت", ChatRepository.formatFileSize(stats.cacheBytes), cacheColor)
            StorageLegendRow("پایگاه داده پیام‌ها و تماس‌ها", ChatRepository.formatFileSize(stats.databaseBytes), dbColor)
        }

        Spacer(modifier = Modifier.height(14.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onClearCache,
                enabled = !isBusy,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("settings_clear_cache_button")
            ) {
                Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("پاکسازی کش موقت (${ChatRepository.formatFileSize(stats.cacheBytes)})", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            OutlinedButton(
                onClick = onClearMedia,
                enabled = !isBusy,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("settings_clear_media_button")
            ) {
                Icon(Icons.Filled.FolderDelete, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("پاکسازی فایل‌ها و رسانه‌های چت", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            OutlinedButton(
                onClick = onClearCalls,
                enabled = !isBusy && stats.callLogCount > 0,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("settings_clear_calls_button")
            ) {
                Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("پاکسازی تاریخچه تماس‌ها (${stats.callLogCount})", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            Button(
                onClick = onClearAllData,
                enabled = !isBusy,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("settings_clear_all_data_button")
            ) {
                Icon(Icons.Filled.DeleteForever, contentDescription = null, modifier = Modifier.size(19.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("پاکسازی کامل داده‌ها (Clear Data)", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun StorageLegendRow(label: String, sizeLabel: String, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = sizeLabel,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}
