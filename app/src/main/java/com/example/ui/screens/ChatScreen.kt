package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.local.InstalledPluginEntity
import com.example.data.local.MessageEntity
import com.example.data.local.MessageType
import com.example.media.grantCameraUriPermissions
import com.example.media.rememberPeykMediaLauncher
import com.example.ui.components.DateSeparatorPill
import com.example.ui.components.EmojiPickerPanel
import com.example.ui.components.PeykCenterNoticeHost
import com.example.ui.components.TelegramMessageBubble
import com.example.ui.components.formatDateHeader
import com.example.ui.components.rememberApkInstallHandler
import com.example.ui.spotlight.PeykSpotlightSections
import com.example.ui.spotlight.SectionSpotlightAutoLauncher
import com.example.ui.spotlight.SpotlightTourOverlay
import com.example.ui.spotlight.rememberChatSpotlightSteps
import com.example.ui.spotlight.rememberSpotlightTourState
import com.example.ui.spotlight.spotlightOverlayRoot
import com.example.ui.theme.ChatVisualStyle
import com.example.ui.theme.LocalChatPalette
import com.example.ui.viewmodel.ChatUiState
import com.example.ui.viewmodel.ChatViewModel
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    uiState: ChatUiState,
    visualStyle: ChatVisualStyle,
    viewModel: ChatViewModel,
    onBack: () -> Unit,
    onOpenChatInfo: () -> Unit,
    onStartCall: (callId: String, peerId: String, peerName: String, isVideo: Boolean) -> Unit,
    onOpenMediaViewer: (filePath: String, title: String, isVideo: Boolean) -> Unit,
    onOpenGames: () -> Unit = {},
    onOpenBots: () -> Unit = {},
    onOpenPluginsHub: () -> Unit = {},
    onLaunchPlugin: (pluginId: String, chatId: String?, sessionId: String?, cardActionId: String?) -> Unit = { _, _, _, _ -> },
    installedPlugins: List<InstalledPluginEntity> = emptyList(),
    enabledPluginIdsInChat: Set<String> = emptySet(),
    onTogglePluginInChat: (pluginId: String, enabled: Boolean) -> Unit = { _, _ -> },
    onOpenChat: (String) -> Unit = {},
    completedSpotlightSections: Set<String> = emptySet(),
    isPreferencesHydrated: Boolean = false,
    onCompleteSpotlightSection: (String) -> Unit = {}
) {
    val palette = LocalChatPalette.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val openFileWithInstallSupport = rememberApkInstallHandler(
        context = context,
        scope = scope,
        snackbarHostState = snackbarHostState,
        onOpenMessage = { msg, ctx -> viewModel.openFileResult(msg, ctx) },
        onShareMessage = { msg -> viewModel.shareFile(msg) }
    )

    val spotlightSteps = rememberChatSpotlightSteps()
    val spotlightState = rememberSpotlightTourState(
        steps = spotlightSteps,
        onPersistCompleted = { onCompleteSpotlightSection(PeykSpotlightSections.CHAT_ROOM) }
    )
    SectionSpotlightAutoLauncher(
        sectionId = PeykSpotlightSections.CHAT_ROOM,
        spotlightState = spotlightState,
        completedSections = completedSpotlightSections,
        isPreferencesHydrated = isPreferencesHydrated
    )

    var composeText by remember { mutableStateOf("") }
    var showEmojiPanel by remember { mutableStateOf(false) }
    var showAttachSheet by remember { mutableStateOf(false) }
    var showApkPickerSheet by remember { mutableStateOf(false) }
    var showPollDialog by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showPluginToolsSheet by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var actionTargetMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var forwardTargetMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var pendingVideoFile by remember { mutableStateOf<File?>(null) }
    var pendingCaptureIsVideo by remember { mutableStateOf(false) }

    BackHandler(enabled = showEmojiPanel || uiState.isSearchActive) {
        if (uiState.isSearchActive) {
            viewModel.toggleSearch(false)
        } else {
            showEmojiPanel = false
        }
    }

    LaunchedEffect(uiState.feedbackMessage) {
        val msg = uiState.feedbackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearFeedback()
    }

    LaunchedEffect(uiState.editingMessage?.id) {
        uiState.editingMessage?.let { composeText = it.content }
    }

    LaunchedEffect(uiState.messages.size) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    var pendingForcedMediaType by remember { mutableStateOf<MessageType?>(null) }
    val chatMediaLauncher = rememberPeykMediaLauncher(
        onUriSelected = { uri -> viewModel.sendMediaOrFile(uri, pendingForcedMediaType) },
        onPickerUnavailable = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
    )

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingCameraFile
        if (success && file != null) viewModel.sendCapturedPhoto(file)
        else if (file != null) runCatching { file.delete() }
        pendingCameraFile = null
    }

    val captureVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo()
    ) { success ->
        val file = pendingVideoFile
        if (success && file != null) viewModel.sendCapturedVideo(file)
        else if (file != null) runCatching { file.delete() }
        pendingVideoFile = null
    }

    fun startCameraIntent(isVideo: Boolean) {
        runCatching {
            val file = viewModel.createCameraTempFile(if (isVideo) "mp4" else "jpg")
            if (isVideo) pendingVideoFile = file else pendingCameraFile = file
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            grantCameraUriPermissions(context, uri, isVideo = isVideo)
            if (isVideo) captureVideoLauncher.launch(uri) else takePictureLauncher.launch(uri)
        }.onFailure {
            pendingCameraFile?.let { f -> runCatching { f.delete() } }
            pendingVideoFile?.let { f -> runCatching { f.delete() } }
            pendingCameraFile = null
            pendingVideoFile = null
            scope.launch { snackbarHostState.showSnackbar("دوربین روی این گوشی در دسترس نیست") }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCameraIntent(pendingCaptureIsVideo)
        else scope.launch { snackbarHostState.showSnackbar("دسترسی دوربین داده نشد") }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.startVoiceRecording()
        else scope.launch { snackbarHostState.showSnackbar("دسترسی میکروفون داده نشد") }
    }

    val callPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> }

    fun launchCameraCapture(isVideo: Boolean) {
        pendingCaptureIsVideo = isVideo
        val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (hasCam) startCameraIntent(isVideo)
        else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    fun launchCall(isVideo: Boolean) {
        val chat = uiState.chat ?: return
        if (!uiState.isDirectOnline) {
            scope.launch {
                val notice = if (uiState.isMeshRelayOnline) {
                    "تماس صوتی و تصویری فقط در اتصال مستقیم (بدون واسطه) انجام می‌شود."
                } else {
                    "مخاطب به Wi-Fi Direct متصل نیست. ابتدا از تب دستگاه‌های نزدیک متصل شوید."
                }
                snackbarHostState.showSnackbar(notice)
            }
            return
        }
        val perms = if (isVideo) {
            arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        } else {
            arrayOf(Manifest.permission.RECORD_AUDIO)
        }
        if (perms.any { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }) {
            callPermissionLauncher.launch(perms)
            return
        }
        val callId = viewModel.initiateCall(isVideo)
        onStartCall(callId, chat.peerId, chat.displayName, isVideo)
    }

    val installedPluginIds = remember(installedPlugins) { installedPlugins.map { it.pluginId }.toSet() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .spotlightOverlayRoot(spotlightState)
    ) {
        Scaffold(
            contentWindowInsets = WindowInsets.statusBars,
            topBar = {
                ChatTopBar(
                    uiState = uiState,
                    visualStyle = visualStyle,
                    spotlightState = spotlightState,
                    isPreferencesHydrated = isPreferencesHydrated,
                    completedSpotlightSections = completedSpotlightSections,
                    showOverflowMenu = showOverflowMenu,
                    onOverflowMenuChange = { showOverflowMenu = it },
                    onBack = onBack,
                    onSearchQueryChange = viewModel::onSearchQueryChange,
                    onToggleSearch = viewModel::toggleSearch,
                    onOpenChatInfo = onOpenChatInfo,
                    onLaunchCall = ::launchCall,
                    onOpenGames = onOpenGames,
                    onToggleSilentMode = viewModel::toggleSilentMode,
                    onOpenPluginTools = { showPluginToolsSheet = true },
                    onToggleVisualStyle = { viewModel.toggleVisualStyle(visualStyle) },
                    onRestartSpotlight = { scope.launch { spotlightState.startIfReady(force = true) } },
                    onOpenClearHistory = { showClearHistoryDialog = true }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding()
            ) {
                ChatPinnedMessageBanner(
                    pinned = uiState.pinnedMessage,
                    onJumpToPinned = { pinned ->
                        val idx = uiState.messages.indexOfFirst { it.id == pinned.id }
                        if (idx >= 0) scope.launch { listState.animateScrollToItem(idx) }
                    },
                    onUnpin = { viewModel.togglePin(it) }
                )

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Image(
                        painter = painterResource(id = R.drawable.img_chat_wallpaper),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(modifier = Modifier.fillMaxSize().background(palette.wallpaperOverlay))

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 10.dp)
                    ) {
                        if (uiState.isSearchActive && uiState.searchQuery.isNotBlank() && uiState.messages.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Surface(
                                        color = palette.datePillContainer,
                                        contentColor = palette.datePillContent,
                                        shape = RoundedCornerShape(16.dp)
                                    ) {
                                        Text(
                                            text = "پیامی با عبارت «${uiState.searchQuery}» یافت نشد",
                                            style = MaterialTheme.typography.bodySmall,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                        )
                                    }
                                }
                            }
                        }

                        itemsIndexed(uiState.messages, key = { _, item -> item.id }) { index, msg ->
                            val currentDateHeader = remember(msg.timestamp) { formatDateHeader(msg.timestamp) }
                            val prevTimestamp = if (index > 0) uiState.messages[index - 1].timestamp else -1L
                            val showDateHeader = index == 0 ||
                                remember(prevTimestamp) { if (prevTimestamp >= 0L) formatDateHeader(prevTimestamp) else "" } != currentDateHeader
                            if (showDateHeader) DateSeparatorPill(label = currentDateHeader)

                            TelegramMessageBubble(
                                message = msg,
                                isOutgoing = msg.senderId == "me",
                                isGroup = uiState.isGroup,
                                isChannel = uiState.isChannel,
                                transferProgress = uiState.fileProgress[msg.id],
                                playbackState = uiState.voicePlaybackState,
                                decodePoll = viewModel::decodePoll,
                                getVideoThumbnail = viewModel::getVideoThumbnail,
                                onSwipeReply = { viewModel.setReplyingTo(it) },
                                onReplyQuoteClick = { targetId ->
                                    val targetIdx = uiState.messages.indexOfFirst { it.id == targetId }
                                    if (targetIdx >= 0) scope.launch { listState.animateScrollToItem(targetIdx) }
                                },
                                onOpenImage = {
                                    val path = it.filePath
                                    if (!path.isNullOrBlank() && File(path).exists()) {
                                        onOpenMediaViewer(path, it.fileName ?: "تصویر", false)
                                    } else {
                                        viewModel.showFeedback("فایل این تصویر از حافظه پاک شده است.")
                                    }
                                },
                                onOpenVideo = {
                                    val path = it.filePath
                                    if (!path.isNullOrBlank() && File(path).exists()) {
                                        onOpenMediaViewer(path, it.fileName ?: "ویدیو", true)
                                    } else {
                                        viewModel.showFeedback("فایل این ویدیو از حافظه پاک شده است.")
                                    }
                                },
                                onOpenFile = { targetMsg ->
                                    val filePath = targetMsg.filePath
                                    if (filePath.isNullOrBlank() || !File(filePath).exists()) {
                                        viewModel.showFeedback("فایل در حافظه گوشی یافت نشد.")
                                        return@TelegramMessageBubble
                                    }
                                    val ext = targetMsg.fileName?.substringAfterLast('.', "")?.lowercase().orEmpty()
                                    if (ext == com.example.games.GAME_PACKAGE_EXTENSION) {
                                        viewModel.installGamePackageFromMessage(targetMsg) { res ->
                                            scope.launch {
                                                res.fold(
                                                    onSuccess = { title ->
                                                        val snack = snackbarHostState.showSnackbar(
                                                            message = "بازی «$title» در مرکز بازی نصب شد!",
                                                            actionLabel = "باز کردن بازی",
                                                            duration = SnackbarDuration.Short
                                                        )
                                                        if (snack == SnackbarResult.ActionPerformed) onOpenGames()
                                                    },
                                                    onFailure = { err ->
                                                        snackbarHostState.showSnackbar("خطا در نصب بسته بازی: ${err.message}")
                                                    }
                                                )
                                            }
                                        }
                                    } else if (ext == com.example.bots.BOT_PACKAGE_EXTENSION) {
                                        viewModel.installBotPackageFromMessage(targetMsg) { res ->
                                            scope.launch {
                                                res.fold(
                                                    onSuccess = { name ->
                                                        val snack = snackbarHostState.showSnackbar(
                                                            message = "ربات «$name» با موفقیت نصب شد!",
                                                            actionLabel = "باز کردن ربات‌ها",
                                                            duration = SnackbarDuration.Short
                                                        )
                                                        if (snack == SnackbarResult.ActionPerformed) onOpenBots()
                                                    },
                                                    onFailure = { err ->
                                                        snackbarHostState.showSnackbar("خطا در نصب بسته ربات: ${err.message}")
                                                    }
                                                )
                                            }
                                        }
                                    } else {
                                        openFileWithInstallSupport(targetMsg)
                                    }
                                },
                                onToggleVoicePlay = { viewModel.toggleVoicePlayback(it) },
                                onSeekVoice = { m, frac -> viewModel.seekVoicePlayback(m, frac) },
                                onCycleVoiceSpeed = { viewModel.cycleVoicePlaybackSpeed() },
                                onVotePoll = { m, idx -> viewModel.votePoll(m, idx) },
                                onToggleReaction = { m, emoji -> viewModel.toggleReaction(m, emoji) },
                                onShowActions = { actionTargetMessage = it },
                                onApproveDownload = { viewModel.approveAndDownloadFile(it) },
                                onDeclineDownload = { viewModel.declinePendingFile(it) },
                                onInviteLinkClick = { rawLink ->
                                    viewModel.openInviteLink(
                                        rawLink = rawLink,
                                        senderPeerId = msg.senderId,
                                        onOpenRoom = onOpenChat
                                    )
                                },
                                installedPluginIds = installedPluginIds,
                                onPluginCardAction = { card, action ->
                                    if (!installedPluginIds.contains(card.pluginId)) onOpenPluginsHub()
                                    else onLaunchPlugin(card.pluginId, uiState.chat?.peerId, action?.sessionId ?: card.sessionId, action?.id)
                                }
                            )
                        }
                    }
                }

                ChatReplyEditBanner(
                    previewReply = uiState.replyingTo,
                    previewEdit = uiState.editingMessage,
                    onCancel = {
                        val wasEditing = uiState.editingMessage != null
                        viewModel.setReplyingTo(null)
                        viewModel.setEditingMessage(null)
                        if (wasEditing) composeText = ""
                    }
                )

                ChatStatusBanners(
                    uiState = uiState,
                    onDisableSilentMode = { viewModel.toggleSilentMode() }
                )

                ChatBotCommandsBar(
                    uiState = uiState,
                    composeText = composeText,
                    onSelectCommand = { composeText = it }
                )

                ChatComposerBar(
                    uiState = uiState,
                    composeText = composeText,
                    showEmojiPanel = showEmojiPanel,
                    spotlightState = spotlightState,
                    onComposeTextChange = {
                        composeText = it
                        viewModel.onComposeTextChanged(it)
                    },
                    onToggleEmoji = { showEmojiPanel = !showEmojiPanel },
                    onOpenAttach = {
                        if (uiState.slowModeRemainingSec > 0) {
                            scope.launch { snackbarHostState.showSnackbar("حالت آهسته: ${uiState.slowModeRemainingSec} ثانیه صبر کنید") }
                        } else {
                            showAttachSheet = true
                        }
                    },
                    onToggleRoomMuted = { viewModel.toggleRoomMuted() },
                    onCancelVoiceRecording = { viewModel.cancelVoiceRecording() },
                    onSendVoiceRecording = {
                        if (!viewModel.stopAndSendVoiceRecording()) {
                            scope.launch { snackbarHostState.showSnackbar("زمان ضبط صدا خیلی کوتاه بود") }
                        }
                    },
                    onStartVoiceRecording = {
                        if (uiState.slowModeRemainingSec > 0) {
                            scope.launch { snackbarHostState.showSnackbar("حالت آهسته: ${uiState.slowModeRemainingSec} ثانیه صبر کنید") }
                        } else {
                            val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                                PackageManager.PERMISSION_GRANTED
                            if (hasMic) viewModel.startVoiceRecording()
                            else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    onSendText = {
                        if (uiState.slowModeRemainingSec > 0) {
                            scope.launch { snackbarHostState.showSnackbar("حالت آهسته: ${uiState.slowModeRemainingSec} ثانیه صبر کنید") }
                        } else {
                            viewModel.sendTextMessage(composeText)
                            composeText = ""
                        }
                    }
                )

                AnimatedVisibility(visible = showEmojiPanel) {
                    EmojiPickerPanel(onEmojiSelected = { emoji -> composeText += emoji })
                }
            }
        }

        PeykCenterNoticeHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.Center)
        )

        SpotlightTourOverlay(state = spotlightState)
    }

    ChatOverlaySheetsAndDialogs(
        uiState = uiState,
        viewModel = viewModel,
        clipboard = clipboard,
        chatMediaLauncher = chatMediaLauncher,
        installedPlugins = installedPlugins,
        enabledPluginIdsInChat = enabledPluginIdsInChat,
        showAttachSheet = showAttachSheet,
        showApkPickerSheet = showApkPickerSheet,
        showPollDialog = showPollDialog,
        showClearHistoryDialog = showClearHistoryDialog,
        showPluginToolsSheet = showPluginToolsSheet,
        forwardTargetMessage = forwardTargetMessage,
        actionTargetMessage = actionTargetMessage,
        onSetPendingForcedMediaType = { pendingForcedMediaType = it },
        onDismissAttachSheet = { showAttachSheet = false },
        onShowApkPickerSheet = { showApkPickerSheet = true },
        onDismissApkPickerSheet = { showApkPickerSheet = false },
        onShowPollDialog = { showPollDialog = true },
        onDismissPollDialog = { showPollDialog = false },
        onDismissClearHistory = { showClearHistoryDialog = false },
        onDismissPluginTools = { showPluginToolsSheet = false },
        onSetForwardTarget = { forwardTargetMessage = it },
        onSetActionTarget = { actionTargetMessage = it },
        onLaunchCameraCapture = ::launchCameraCapture,
        onForwardedFeedback = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
        onTogglePluginInChat = onTogglePluginInChat,
        onLaunchPlugin = onLaunchPlugin,
        onOpenPluginsHub = onOpenPluginsHub
    )
}
