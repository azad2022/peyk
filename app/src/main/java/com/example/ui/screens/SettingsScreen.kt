package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.prefs.VideoCallQuality
import com.example.rating.CafeBazaarRatingHelper
import com.example.ui.components.AvatarCropInput
import com.example.ui.components.PeykCenterNoticeHost
import com.example.ui.components.PeykQrCardModel
import com.example.ui.components.rememberProfileAvatarPicker
import com.example.ui.theme.AppDarkMode
import com.example.ui.theme.ChatVisualStyle
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.YekanBakhDisplayFontFamily
import com.example.ui.viewmodel.SettingsUiState
import com.example.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenUserGuide: () -> Unit,
    onOpenBotsHub: () -> Unit = {},
    onOpenQrScanner: (() -> Unit)? = null,
    onBuildMyQrCardModel: (() -> PeykQrCardModel)? = null
) {
    val palette = LocalChatPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var dialogState by remember { mutableStateOf<SettingsDialogState>(SettingsDialogState.None) }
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
    val onToggleCallRingtone = remember(viewModel) { { enabled: Boolean -> viewModel.setCallRingtoneEnabled(enabled) } }
    val onToggleSoundEffects = remember(viewModel) { { enabled: Boolean -> viewModel.setSoundEffectsEnabled(enabled) } }
    val onClearCache = remember(viewModel) { { viewModel.clearTempCache() } }
    val onResetTours = remember(viewModel) { { viewModel.restartAllSpotlightTours() } }

    LaunchedEffect(uiState.feedbackMessage) {
        val msg = uiState.feedbackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearFeedback()
    }

    val avatarPicker = rememberProfileAvatarPicker(
        createCameraTempFile = viewModel::createAvatarCameraTempFile,
        onCropInputReady = { pendingAvatarCropInput = it },
        onFeedback = { viewModel.showFeedback(it) },
        cameraPermissionDeniedMessage = "دسترسی دوربین داده نشد",
        cameraPrepareErrorMessage = "دوربین در دسترس نیست؛ از گالری استفاده کنید"
    )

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
                        Text(
                            text = "تنظیمات",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = YekanBakhDisplayFontFamily,
                                fontWeight = FontWeight.ExtraBold
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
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
                        .widthIn(max = 640.dp)
                        .testTag("settings_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    item(key = "profile_card") {
                        SettingsProfileCard(
                            uiState = uiState,
                            onEditProfile = { dialogState = SettingsDialogState.EditProfile },
                            onOpenMyQr = { dialogState = SettingsDialogState.MyQr }
                        )
                    }

                    item(key = "appearance_section") {
                        SettingsAppearanceSection(
                            settings = settings,
                            onSelectVisualStyle = onSelectVisualStyle,
                            onSelectDarkMode = onSelectDarkMode,
                            onCommitFontScale = onCommitFontScale
                        )
                    }

                    item(key = "security_section") {
                        SettingsSecuritySection(
                            settings = settings,
                            onOpenConnectionPassDialog = { dialogState = SettingsDialogState.ConnectionPassword },
                            onToggleConnectionPassword = { enable ->
                                if (enable) {
                                    if (settings.connectionPassword.length >= 3) {
                                        viewModel.setConnectionPasswordConfig(true, settings.connectionPassword)
                                    } else {
                                        dialogState = SettingsDialogState.ConnectionPassword
                                    }
                                } else {
                                    viewModel.setConnectionPasswordConfig(false, settings.connectionPassword)
                                }
                            },
                            onOpenAppLockDialog = { dialogState = SettingsDialogState.AppLockPin },
                            onToggleAppLock = { enable ->
                                if (enable) {
                                    if (settings.appLockPin.length >= 4) {
                                        viewModel.setAppLockConfig(true, settings.appLockPin)
                                    } else {
                                        dialogState = SettingsDialogState.AppLockPin
                                    }
                                } else {
                                    viewModel.setAppLockConfig(false, settings.appLockPin)
                                }
                            },
                            onToggleReadReceipts = onToggleReadReceipts,
                            onToggleTypingIndicator = onToggleTypingIndicator,
                            onToggleMeshRelay = onToggleMeshRelay
                        )
                    }

                    item(key = "downloads_section") {
                        SettingsDownloadsSection(
                            settings = settings,
                            onToggleConfirmPrivate = onToggleConfirmPrivate,
                            onToggleConfirmRooms = onToggleConfirmRooms
                        )
                    }

                    item(key = "calls_audio_section") {
                        SettingsCallsAudioSection(
                            settings = settings,
                            onSelectVideoQuality = onSelectVideoQuality,
                            onToggleKeepScreenOn = onToggleKeepScreenOn,
                            onToggleCallRingtone = onToggleCallRingtone,
                            onToggleSoundEffects = onToggleSoundEffects
                        )
                    }

                    item(key = "bots_section") {
                        SettingsBotsSection(
                            onOpenBotsHub = onOpenBotsHub
                        )
                    }

                    item(key = "storage_section") {
                        SettingsStorageSection(
                            uiState = uiState,
                            onClearCache = onClearCache,
                            onConfirmClearMedia = { dialogState = SettingsDialogState.ClearMediaConfirm },
                            onConfirmClearCalls = { dialogState = SettingsDialogState.ClearCallsConfirm },
                            onConfirmClearAll = { dialogState = SettingsDialogState.ClearAllConfirm }
                        )
                    }

                    item(key = "info_section") {
                        SettingsInfoSection(
                            onOpenPrivacyPolicy = { dialogState = SettingsDialogState.PrivacyPolicy },
                            onResetTours = onResetTours,
                            onOpenUserGuide = onOpenUserGuide,
                            onRateOnCafeBazaar = {
                                val result = CafeBazaarRatingHelper.openCafeBazaarRatingPage(context)
                                if (result != CafeBazaarRatingHelper.RatingOpenResult.FAILED) {
                                    viewModel.markAppRated()
                                    scope.launch {
                                        snackbarHostState.showSnackbar(context.getString(R.string.rate_bazaar_thanks))
                                    }
                                } else {
                                    scope.launch {
                                        snackbarHostState.showSnackbar(context.getString(R.string.rate_bazaar_open_failed))
                                    }
                                }
                            }
                        )
                    }

                    item(key = "footer") {
                        Text(
                            text = "پیام‌رسان و مرکز بازی آفلاین پیک • نسخه ۱.۰",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp, bottom = 12.dp)
                        )
                    }
                }
            }
        }

        PeykCenterNoticeHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.Center)
        )
    }

    SettingsDialogHost(
        dialogState = dialogState,
        pendingAvatarCropInput = pendingAvatarCropInput,
        uiState = uiState,
        viewModel = viewModel,
        onSetDialogState = { dialogState = it },
        onPickGallery = avatarPicker.launchGallery,
        onPickCamera = avatarPicker.launchCamera,
        onClearPendingAvatarCrop = { pendingAvatarCropInput = null },
        onOpenQrScanner = onOpenQrScanner,
        onBuildMyQrCardModel = onBuildMyQrCardModel
    )
}
