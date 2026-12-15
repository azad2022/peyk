package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.example.ui.components.AvatarCropDialog
import com.example.ui.components.AvatarCropInput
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

private val FONT_PRESETS = listOf(
    0.85f to "کوچک",
    1.0f to "استاندارد",
    1.15f to "بزرگ",
    1.30f to "خیلی بزرگ"
)

private val PRIVACY_BULLETS = listOf(
    "نگهداری انحصاری و رمزنگاری‌شده روی دستگاه:" to
        "پیام‌ها، کلیدهای محلی و رسانه‌ها فقط در حافظه خصوصی گوشی ذخیره می‌شوند و پیام‌های شبکه مش با رمزنگاری سرتاسری ارسال می‌گردند.",
    "مصرف دقیق مجوزهای سخت‌افزاری:" to
        "میکروفون و دوربین فقط در زمان ثبت یا تماس، انتخابگر امن بدون دسترسی به کل گالری، مکان در اندروید ۱۲ و قبل فقط برای کشف Wi-Fi Direct، و اشتراک‌گذاری صفحه تنها با تایید سیستمی و اعلان فعال اجرا می‌شوند.",
    "بدون ردیاب و حذف آنی:" to
        "فاقد تبلیغات و ردیابی است و با «پاکسازی کامل داده‌ها» تمام اطلاعات برای همیشه حذف می‌شوند."
)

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
    var pendingAvatarCropInput by remember { mutableStateOf<AvatarCropInput?>(null) }

    val onRefreshStorage = remember(viewModel) { { viewModel.refreshStorageStats() } }
    val onSelectVisualStyle = remember(viewModel) { { style: ChatVisualStyle -> viewModel.setVisualStyle(style) } }
    val onSelectDarkMode = remember(viewModel) { { mode: AppDarkMode -> viewModel.setDarkMode(mode) } }
    val onCommitFontScale = remember(viewModel) { { scale: Float -> viewModel.setFontScale(scale) } }
    val onToggleReadReceipts = remember(viewModel) { { enabled: Boolean -> viewModel.setSendReadReceipts(enabled) } }
    val onToggleTypingIndicator = remember(viewModel) { { enabled: Boolean -> viewModel.setShareTypingIndicator(enabled) } }
    val onToggleMeshRelay = remember(viewModel) { { enabled: Boolean -> viewModel.setAllowMeshRelay(enabled) } }
    val onToggleConfirmPrivate = remember(viewModel) { { enabled: Boolean -> viewModel.setConfirmDownloadPrivate(enabled) } }
    val onToggleConfirmRooms = remember(viewModel) { { enabled: Boolean -> viewModel.setConfirmDownloadRooms(enabled) } }
    val onSelectVideoQuality = remember(viewModel) { { quality: VideoCallQuality -> viewModel.setVideoCallQuality(quality) } }
    val onToggleKeepScreenOn = remember(viewModel) { { enabled: Boolean -> viewModel.setKeepScreenOnInCalls(enabled) } }
    val onToggleSoundEffects = remember(viewModel) { { enabled: Boolean -> viewModel.setSoundEffectsEnabled(enabled) } }
    val onClearCache = remember(viewModel) { { viewModel.clearTempCache() } }
    val onResetTours = remember(viewModel) { { viewModel.restartAllSpotlightTours() } }

    LaunchedEffect(uiState.feedbackMessage) {
        val msg = uiState.feedbackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearFeedback()
    }

    val avatarMediaLauncher = com.example.media.rememberPeykMediaLauncher(
        onUriSelected = { uri ->
            pendingAvatarCropInput = AvatarCropInput.FromUri(uri)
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
            pendingAvatarCropInput = AvatarCropInput.FromFile(file, deleteSourceAfter = true)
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
                            onClick = onRefreshStorage,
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
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp)
                ) {
                    // Profile Summary Card
                    item(key = "profile_card", contentType = "profile") {
                        SettingsSliceBox(position = SlicePosition.SINGLE) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showEditProfileDialog = true }
                                    .padding(vertical = 16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PeerAvatar(
                                    name = settings.displayName,
                                    colorIndex = 3,
                                    avatarPath = settings.avatarPath,
                                    useAppIconFallback = true,
                                    isOnline = uiState.isWifiP2pEnabled,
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
                                        text = if (uiState.isSocketConnected) {
                                            "متصل به ${uiState.connectedPeerName}"
                                        } else {
                                            "شناسه: ${uiState.localWifiDeviceName.ifBlank { uiState.localDeviceId.take(10) }}"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .background(palette.accent.copy(alpha = 0.14f), RoundedCornerShape(50))
                                            .padding(horizontal = 10.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = "شناسه دستگاه: ${uiState.localDeviceId.take(8)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.accent,
                                            fontWeight = FontWeight.SemiBold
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

                    item(key = "spacer_1", contentType = "spacer") {
                        Spacer(modifier = Modifier.height(16.dp))
                    }

                    // 1. Appearance & Font Size
                    item(key = "appearance_header", contentType = "section_header") {
                        SettingsSectionHeaderSlice(
                            title = "ظاهر و اندازه فونت",
                            subtitle = "تغییر پوسته، تم تاریک/روشن و مقیاس نوشته‌های کل برنامه",
                            icon = Icons.Filled.Palette,
                            accentColor = palette.accent
                        )
                    }

                    item(key = "appearance_skin", contentType = "appearance_skin") {
                        SettingsSliceBox(position = SlicePosition.MIDDLE) {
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
                                    onClick = { onSelectVisualStyle(ChatVisualStyle.TELEGRAM) },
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
                                    onClick = { onSelectVisualStyle(ChatVisualStyle.WHATSAPP) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_skin_whatsapp")
                                )
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                        }
                    }

                    item(key = "appearance_theme", contentType = "appearance_theme") {
                        SettingsSliceBox(position = SlicePosition.MIDDLE, showBottomDivider = true) {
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
                                    onClick = { onSelectDarkMode(AppDarkMode.SYSTEM) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_theme_system")
                                )
                                DarkModeChip(
                                    label = "روشن",
                                    icon = Icons.Filled.LightMode,
                                    selected = settings.darkMode == AppDarkMode.LIGHT,
                                    onClick = { onSelectDarkMode(AppDarkMode.LIGHT) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_theme_light")
                                )
                                DarkModeChip(
                                    label = "تیره",
                                    icon = Icons.Filled.DarkMode,
                                    selected = settings.darkMode == AppDarkMode.DARK,
                                    onClick = { onSelectDarkMode(AppDarkMode.DARK) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_theme_dark")
                                )
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                        }
                    }

                    item(key = "appearance_font", contentType = "appearance_font") {
                        SettingsSliceBox(position = SlicePosition.MIDDLE) {
                            var sliderScale by remember(settings.fontScale) {
                                mutableFloatStateOf(settings.fontScale)
                            }
                            val pct = (sliderScale * 100f).roundToInt()

                            Spacer(modifier = Modifier.height(14.dp))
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
                                Box(
                                    modifier = Modifier
                                        .background(palette.accent.copy(alpha = 0.14f), RoundedCornerShape(50))
                                        .padding(horizontal = 10.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = "$pct٪",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.accent
                                    )
                                }
                            }

                            Slider(
                                value = sliderScale,
                                onValueChange = { sliderScale = it },
                                onValueChangeFinished = { onCommitFontScale(sliderScale) },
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
                                FONT_PRESETS.forEach { (presetScale, label) ->
                                    val selected = kotlin.math.abs(sliderScale - presetScale) < 0.03f
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            sliderScale = presetScale
                                            onCommitFontScale(presetScale)
                                        },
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
                        }
                    }

                    item(key = "appearance_preview", contentType = "appearance_preview") {
                        SettingsSliceBox(position = SlicePosition.BOTTOM) {
                            val previewShape = RoundedCornerShape(16.dp)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceContainer, previewShape)
                                    .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), previewShape)
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "پیش‌نمایش زنده در گفتگو",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.CenterStart)
                                            .background(palette.incomingBubble, RoundedCornerShape(14.dp, 14.dp, 14.dp, 4.dp))
                                            .padding(horizontal = 12.dp, vertical = 7.dp)
                                    ) {
                                        Text(
                                            text = "سلام! فایل پروژه را بدون اینترنت بفرستم؟",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = palette.incomingText
                                        )
                                    }
                                }
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.CenterEnd)
                                            .background(palette.outgoingBubble, RoundedCornerShape(14.dp, 14.dp, 4.dp, 14.dp))
                                            .padding(horizontal = 12.dp, vertical = 7.dp)
                                    ) {
                                        Text(
                                            text = "بله حتماً، ارسال کن!",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = palette.outgoingText
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }

                    item(key = "spacer_2", contentType = "spacer") {
                        Spacer(modifier = Modifier.height(16.dp))
                    }

                    // 2. Security & Privacy
                    item(key = "security_header", contentType = "section_header") {
                        SettingsSectionHeaderSlice(
                            title = "امنیت و حریم خصوصی",
                            subtitle = "احراز هویت ارتباط مستقیم و محافظت از دسترسی",
                            icon = Icons.Filled.Security,
                            accentColor = palette.accent
                        )
                    }

                    item(key = "security_conn_pass", contentType = "switch_action_row") {
                        SettingsSliceBox(position = SlicePosition.MIDDLE, showBottomDivider = true) {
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
                        }
                    }

                    item(key = "security_app_lock", contentType = "switch_action_row") {
                        SettingsSliceBox(position = SlicePosition.MIDDLE, showBottomDivider = true) {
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
                        }
                    }

                    item(key = "security_read_receipts", contentType = "toggle_row") {
                        SettingsSliceBox(position = SlicePosition.MIDDLE, showBottomDivider = true) {
                            SettingsToggleRow(
                                icon = Icons.Filled.MarkChatRead,
                                title = "ارسال رسید خوانده شدن پیام‌ها",
                                subtitle = "در صورت خاموش بودن، تیک دوم آبی برای فرستنده ارسال نمی‌شود",
                                checked = settings.sendReadReceipts,
                                onCheckedChange = onToggleReadReceipts,
                                testTag = "settings_read_receipts_switch"
                            )
                        }
                    }

                    item(key = "security_typing", contentType = "toggle_row") {
                        SettingsSliceBox(position = SlicePosition.MIDDLE, showBottomDivider = true) {
                            SettingsToggleRow(
                                icon = Icons.Filled.Keyboard,
                                title = "نمایش وضعیت «در حال نوشتن» و ضبط صدا",
                                subtitle = "مخاطب آنلاین متوجه تایپ یا ضبط ویس شما می‌شود",
                                checked = settings.shareTypingIndicator,
                                onCheckedChange = onToggleTypingIndicator,
                                testTag = "settings_typing_indicator_switch"
                            )
                        }
                    }

                    item(key = "security_mesh", contentType = "toggle_row") {
                        SettingsSliceBox(position = SlicePosition.BOTTOM) {
                            SettingsToggleRow(
                                icon = Icons.Filled.WifiTethering,
                                title = "کمک به ارسال پیام‌ها در شبکه مش",
                                subtitle = "پیام‌های رمزنگاری‌شده دیگران به‌صورت ناشناس از طریق دستگاه شما به مقصد منتقل می‌شوند و محتوای آن‌ها هرگز قابل خواندن نیست",
                                checked = settings.allowMeshRelay,
                                onCheckedChange = onToggleMeshRelay,
                                testTag = "settings_mesh_relay_switch"
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }

                    item(key = "spacer_3", contentType = "spacer") {
                        Spacer(modifier = Modifier.height(16.dp))
                    }

                    // 3. Downloads & Calls
                    item(key = "downloads_header", contentType = "section_header") {
                        SettingsSectionHeaderSlice(
                            title = "دریافت فایل‌ها و تماس‌ها",
                            subtitle = "تایید دستی پیش از ذخیره فایل‌ها و کیفیت تماس تصویری",
                            icon = Icons.Filled.DownloadForOffline,
                            accentColor = palette.accent
                        )
                    }

                    item(key = "downloads_private", contentType = "toggle_row") {
                        SettingsSliceBox(position = SlicePosition.MIDDLE, showBottomDivider = true) {
                            SettingsToggleRow(
                                icon = Icons.Filled.PhoneLocked,
                                title = "تایید دستی فایل‌ها در چت خصوصی",
                                subtitle = "عکس، ویدیو، ویس و فایل‌های چت شخصی تا قبل از زدن دکمه «دانلود» ذخیره نمی‌شوند",
                                checked = settings.confirmDownloadPrivate,
                                onCheckedChange = onToggleConfirmPrivate,
                                testTag = "settings_confirm_dl_private_switch"
                            )
                        }
                    }

                    item(key = "downloads_rooms", contentType = "toggle_row") {
                        SettingsSliceBox(position = SlicePosition.MIDDLE, showBottomDivider = true) {
                            SettingsToggleRow(
                                icon = Icons.Filled.Groups,
                                title = "تایید دستی فایل‌ها در گروه‌ها و کانال‌ها",
                                subtitle = "رسانه‌ها و فایل‌های ارسالی در گروه‌ها و کانال‌ها فقط با تایید شما دانلود می‌شوند",
                                checked = settings.confirmDownloadRooms,
                                onCheckedChange = onToggleConfirmRooms,
                                testTag = "settings_confirm_dl_rooms_switch"
                            )
                        }
                    }

                    item(key = "calls_quality_label", contentType = "sub_header") {
                        SettingsSliceBox(position = SlicePosition.MIDDLE) {
                            Spacer(modifier = Modifier.height(10.dp))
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
                        }
                    }

                    itemsIndexed(
                        items = VideoCallQuality.entries,
                        key = { _, quality -> "calls_quality_${quality.name}" },
                        contentType = { _, _ -> "radio_option" }
                    ) { index, quality ->
                        val isLast = index == VideoCallQuality.entries.lastIndex
                        SettingsSliceBox(position = SlicePosition.MIDDLE, showBottomDivider = isLast) {
                            VideoQualityOptionRow(
                                quality = quality,
                                selected = settings.videoCallQuality == quality,
                                onClick = { onSelectVideoQuality(quality) },
                                modifier = Modifier.testTag("settings_video_quality_${quality.name}")
                            )
                            Spacer(modifier = Modifier.height(if (isLast) 12.dp else 8.dp))
                        }
                    }

                    item(key = "calls_keep_screen_on", contentType = "toggle_row") {
                        SettingsSliceBox(position = SlicePosition.MIDDLE, showBottomDivider = true) {
                            SettingsToggleRow(
                                icon = Icons.Filled.ScreenLockPortrait,
                                title = "روشن ماندن صفحه هنگام تماس",
                                subtitle = "جلوگیری از خاموش شدن صفحه نمایش حین مکالمه صوتی یا تصویری",
                                checked = settings.keepScreenOnInCalls,
                                onCheckedChange = onToggleKeepScreenOn,
                                testTag = "settings_keep_screen_on_switch"
                            )
                        }
                    }

                    item(key = "calls_sound_effects", contentType = "toggle_row") {
                        SettingsSliceBox(position = SlicePosition.BOTTOM) {
                            SettingsToggleRow(
                                icon = Icons.Filled.NotificationsActive,
                                title = "صدای اعلان و افکت‌های صوتی",
                                subtitle = "پخش افکت‌های صوتی بازی‌ها و اعلان‌های تعاملی",
                                checked = settings.soundEffectsEnabled,
                                onCheckedChange = onToggleSoundEffects,
                                testTag = "settings_sound_effects_switch"
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }

                    item(key = "spacer_4", contentType = "spacer") {
                        Spacer(modifier = Modifier.height(16.dp))
                    }

                    // 4. Storage & Clear Data
                    item(key = "storage_header", contentType = "section_header") {
                        val stats = uiState.storageStats
                        SettingsSectionHeaderSlice(
                            title = "مدیریت حافظه و پاکسازی",
                            subtitle = "${stats.chatCount} گفتگو • ${stats.messageCount} پیام • ${stats.callLogCount} تماس ثبت‌شده",
                            icon = Icons.Filled.Storage,
                            accentColor = palette.accent
                        )
                    }

                    item(key = "storage_breakdown", contentType = "storage_breakdown") {
                        SettingsSliceBox(position = SlicePosition.MIDDLE) {
                            StorageBreakdownSummary(
                                stats = uiState.storageStats,
                                isBusy = uiState.isBusyStorageOp,
                                isRefreshing = uiState.isRefreshingStorage,
                                accentColor = palette.accent
                            )
                        }
                    }

                    item(key = "storage_clear_cache", contentType = "action_button") {
                        SettingsSliceBox(position = SlicePosition.MIDDLE) {
                            OutlinedButton(
                                onClick = onClearCache,
                                enabled = !uiState.isBusyStorageOp,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_clear_cache_button")
                            ) {
                                Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    "پاکسازی کش موقت (${ChatRepository.formatFileSize(uiState.storageStats.cacheBytes)})",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }

                    item(key = "storage_clear_media", contentType = "action_button") {
                        SettingsSliceBox(position = SlicePosition.MIDDLE) {
                            OutlinedButton(
                                onClick = { showClearMediaConfirm = true },
                                enabled = !uiState.isBusyStorageOp,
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
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }

                    item(key = "storage_clear_calls", contentType = "action_button") {
                        SettingsSliceBox(position = SlicePosition.MIDDLE) {
                            OutlinedButton(
                                onClick = { showClearCallsConfirm = true },
                                enabled = !uiState.isBusyStorageOp && uiState.storageStats.callLogCount > 0,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_clear_calls_button")
                            ) {
                                Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    "پاکسازی تاریخچه تماس‌ها (${uiState.storageStats.callLogCount})",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }

                    item(key = "storage_clear_all", contentType = "danger_button") {
                        SettingsSliceBox(position = SlicePosition.BOTTOM) {
                            Button(
                                onClick = { showClearAllConfirm = true },
                                enabled = !uiState.isBusyStorageOp,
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
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }

                    item(key = "spacer_5", contentType = "spacer") {
                        Spacer(modifier = Modifier.height(16.dp))
                    }

                    // 5. Privacy Policy
                    item(key = "privacy_header", contentType = "section_header") {
                        SettingsSectionHeaderSlice(
                            title = "سیاست حریم خصوصی پیک",
                            subtitle = "معماری محلی بدون سرور، شفافیت مجوزها و حقوق کاربر",
                            icon = Icons.Filled.PrivacyTip,
                            accentColor = palette.accent
                        )
                    }

                    item(key = "privacy_banner", contentType = "privacy_banner") {
                        SettingsSliceBox(position = SlicePosition.MIDDLE) {
                            val bannerShape = RoundedCornerShape(14.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(OnlineGreen.copy(alpha = if (palette.isDark) 0.13f else 0.08f), bannerShape)
                                    .border(0.8.dp, OnlineGreen.copy(alpha = 0.35f), bannerShape)
                                    .padding(12.dp),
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
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                    }

                    itemsIndexed(
                        items = PRIVACY_BULLETS,
                        key = { index, _ -> "privacy_bullet_$index" },
                        contentType = { _, _ -> "privacy_bullet" }
                    ) { index, (title, description) ->
                        SettingsSliceBox(position = SlicePosition.MIDDLE) {
                            PrivacySummaryBullet(
                                title = title,
                                description = description,
                                accentColor = palette.accent
                            )
                            Spacer(modifier = Modifier.height(if (index == PRIVACY_BULLETS.lastIndex) 12.dp else 7.dp))
                        }
                    }

                    item(key = "privacy_full_button", contentType = "action_button") {
                        SettingsSliceBox(position = SlicePosition.BOTTOM) {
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
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }

                    item(key = "spacer_6", contentType = "spacer") {
                        Spacer(modifier = Modifier.height(16.dp))
                    }

                    // 6. Help & App Info
                    item(key = "help_header", contentType = "section_header") {
                        SettingsSectionHeaderSlice(
                            title = "راهنما و اطلاعات برنامه",
                            subtitle = "تورهای تعاملی و مستندات استفاده",
                            icon = Icons.Filled.Info,
                            accentColor = palette.accent
                        )
                    }

                    item(key = "help_reset_tours", contentType = "action_button") {
                        SettingsSliceBox(position = SlicePosition.MIDDLE) {
                            OutlinedButton(
                                onClick = onResetTours,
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
                        }
                    }

                    item(key = "help_open_guide", contentType = "action_button") {
                        SettingsSliceBox(position = SlicePosition.MIDDLE) {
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
                        }
                    }

                    item(key = "help_footer", contentType = "footer_text") {
                        SettingsSliceBox(position = SlicePosition.BOTTOM) {
                            Text(
                                text = "پیام‌رسان و مرکز بازی آفلاین پیک • نسخه ۱.۰ • ارتباط مستقیم Wi-Fi Direct بدون اینترنت",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(16.dp))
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
        AvatarCropDialog(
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
