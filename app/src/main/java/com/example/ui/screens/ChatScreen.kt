package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.local.MessageEntity
import com.example.data.local.MessageType
import com.example.data.repository.ChatRepository
import com.example.media.PeykFileFilters
import com.example.ui.components.ApkPickerBottomSheet
import com.example.ui.components.AttachmentBottomSheet
import com.example.ui.components.CreatePollDialog
import com.example.ui.components.DateSeparatorPill
import com.example.ui.components.EmojiPickerPanel
import com.example.ui.components.ForwardTargetSheet
import com.example.ui.components.MessageActionsBottomSheet
import com.example.ui.components.PeerAvatar
import com.example.ui.components.PeykCenterNoticeHost
import com.example.ui.components.TelegramMessageBubble
import com.example.ui.components.VoiceWaveformView
import com.example.ui.components.formatDateHeader
import com.example.ui.components.rememberApkInstallHandler
import com.example.ui.spotlight.PeykSpotlightSections
import com.example.ui.spotlight.SectionSpotlightAutoLauncher
import com.example.ui.spotlight.SpotlightTourOverlay
import com.example.ui.spotlight.rememberChatSpotlightSteps
import com.example.ui.spotlight.rememberSpotlightTourState
import com.example.ui.spotlight.spotlightOverlayRoot
import com.example.ui.spotlight.spotlightTarget
import com.example.ui.theme.CallRejectRed
import com.example.ui.theme.ChatVisualStyle
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.ReplyAccentBlue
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
    installedPlugins: List<com.example.data.local.InstalledPluginEntity> = emptyList(),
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
        uiState.editingMessage?.let {
            composeText = it.content
        }
    }

    LaunchedEffect(uiState.messages.size) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    var pendingForcedMediaType by remember { mutableStateOf<MessageType?>(null) }
    val chatMediaLauncher = com.example.media.rememberPeykMediaLauncher(
        onUriSelected = { uri ->
            viewModel.sendMediaOrFile(uri, pendingForcedMediaType)
        },
        onPickerUnavailable = { msg ->
            scope.launch { snackbarHostState.showSnackbar(msg) }
        }
    )

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingCameraFile
        if (success && file != null) {
            viewModel.sendCapturedPhoto(file)
        } else if (file != null) {
            runCatching { file.delete() }
        }
        pendingCameraFile = null
    }

    val captureVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo()
    ) { success ->
        val file = pendingVideoFile
        if (success && file != null) {
            viewModel.sendCapturedVideo(file)
        } else if (file != null) {
            runCatching { file.delete() }
        }
        pendingVideoFile = null
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            runCatching {
                if (pendingCaptureIsVideo) {
                    val file = viewModel.createCameraTempFile("mp4")
                    pendingVideoFile = file
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    com.example.media.grantCameraUriPermissions(context, uri, isVideo = true)
                    captureVideoLauncher.launch(uri)
                } else {
                    val file = viewModel.createCameraTempFile("jpg")
                    pendingCameraFile = file
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    com.example.media.grantCameraUriPermissions(context, uri, isVideo = false)
                    takePictureLauncher.launch(uri)
                }
            }.onFailure {
                pendingCameraFile?.let { f -> runCatching { f.delete() } }
                pendingVideoFile?.let { f -> runCatching { f.delete() } }
                pendingCameraFile = null
                pendingVideoFile = null
                scope.launch { snackbarHostState.showSnackbar("دوربین روی این گوشی در دسترس نیست") }
            }
        } else {
            scope.launch { snackbarHostState.showSnackbar("دسترسی دوربین داده نشد") }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startVoiceRecording()
        } else {
            scope.launch { snackbarHostState.showSnackbar("دسترسی میکروفون داده نشد") }
        }
    }

    val callPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> }

    fun launchCameraCapture(isVideo: Boolean) {
        pendingCaptureIsVideo = isVideo
        val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (hasCam) {
            runCatching {
                if (isVideo) {
                    val file = viewModel.createCameraTempFile("mp4")
                    pendingVideoFile = file
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    com.example.media.grantCameraUriPermissions(context, uri, isVideo = true)
                    captureVideoLauncher.launch(uri)
                } else {
                    val file = viewModel.createCameraTempFile("jpg")
                    pendingCameraFile = file
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    com.example.media.grantCameraUriPermissions(context, uri, isVideo = false)
                    takePictureLauncher.launch(uri)
                }
            }.onFailure {
                pendingCameraFile?.let { f -> runCatching { f.delete() } }
                pendingVideoFile?.let { f -> runCatching { f.delete() } }
                pendingCameraFile = null
                pendingVideoFile = null
                scope.launch { snackbarHostState.showSnackbar("دوربین روی این گوشی در دسترس نیست") }
            }
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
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
        val missing = perms.any {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing) {
            callPermissionLauncher.launch(perms)
            return
        }
        val callId = viewModel.initiateCall(isVideo)
        onStartCall(callId, chat.peerId, chat.displayName, isVideo)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .spotlightOverlayRoot(spotlightState)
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
                        onClick = onBack,
                        modifier = Modifier.testTag("chat_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                    }
                },
                title = {
                    if (uiState.isSearchActive) {
                        TextField(
                            value = uiState.searchQuery,
                            onValueChange = viewModel::onSearchQueryChange,
                            placeholder = {
                                Text("جستجو در گفتگو...", color = palette.topBarContent.copy(alpha = 0.7f))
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
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !uiState.isSavedMessages) { onOpenChatInfo() }
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                                .spotlightTarget(spotlightState, "chat_header_info_button")
                                .testTag("chat_header_info_button")
                        ) {
                            Box(
                                modifier = Modifier
                                    .border(1.2.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                                    .padding(1.5.dp)
                            ) {
                                PeerAvatar(
                                    name = uiState.chat?.displayName ?: "پیک",
                                    colorIndex = uiState.chat?.avatarColorIndex ?: 0,
                                    avatarPath = uiState.chat?.avatarPath,
                                    isSavedMessages = uiState.isSavedMessages,
                                    isOnline = uiState.isPeerOnline && !uiState.isGroupOrChannel,
                                    size = 40.dp
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (uiState.isGroup) {
                                        Icon(
                                            Icons.Filled.Groups,
                                            contentDescription = null,
                                            tint = palette.topBarContent.copy(alpha = 0.9f),
                                            modifier = Modifier.padding(end = 5.dp).size(16.dp)
                                        )
                                    } else if (uiState.isChannel) {
                                        Icon(
                                            Icons.Filled.Campaign,
                                            contentDescription = null,
                                            tint = palette.topBarContent.copy(alpha = 0.9f),
                                            modifier = Modifier.padding(end = 5.dp).size(16.dp)
                                        )
                                    }
                                    Text(
                                        text = uiState.chat?.displayName ?: "گفتگو",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                val memberTotal = uiState.members.size.coerceAtLeast(uiState.chat?.memberCount ?: 1)
                                val typingMatchesChat = uiState.connection.typingChatId.isNotBlank() &&
                                    uiState.connection.typingChatId == uiState.chat?.peerId
                                val subtitle = when {
                                    uiState.isSavedMessages -> "فضای شخصی و ذخیره فایل"
                                    uiState.isChannel -> "$memberTotal مشترک • کانال"
                                    uiState.isGroup && typingMatchesChat && uiState.connection.isPeerTyping -> "در حال نوشتن..."
                                    uiState.isGroup -> "$memberTotal عضو • گروه"
                                    typingMatchesChat && uiState.connection.isPeerRecordingVoice && uiState.isDirectOnline -> "در حال ضبط پیام صوتی..."
                                    typingMatchesChat && uiState.connection.isPeerTyping && uiState.isDirectOnline -> "در حال نوشتن..."
                                    uiState.isDirectOnline -> "آنلاین • اتصال مستقیم"
                                    uiState.isMeshRelayOnline -> "آنلاین • از طریق ${uiState.reachability?.viaPeerName ?: "شبکه مش"}"
                                    else -> "آماده ارسال خودکار در شبکه مش"
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (uiState.isPeerOnline && !uiState.isSavedMessages && !uiState.isGroupOrChannel) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(OnlineGreen)
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                    }
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (uiState.isPeerOnline && !uiState.isSavedMessages) {
                                            Color(0xFFBDFCC9)
                                        } else {
                                            palette.topBarContent.copy(alpha = 0.85f)
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                },
                actions = {
                    if (uiState.isSearchActive) {
                        IconButton(onClick = { viewModel.toggleSearch(false) }) {
                            Icon(Icons.Filled.Close, contentDescription = "بستن جستجو")
                        }
                    } else {
                        if (!uiState.isSavedMessages && !uiState.isGroupOrChannel) {
                            IconButton(
                                onClick = { launchCall(isVideo = false) },
                                modifier = Modifier
                                    .spotlightTarget(spotlightState, "chat_voice_call_button")
                                    .testTag("chat_voice_call_button")
                            ) {
                                Icon(Icons.Filled.Call, contentDescription = "تماس صوتی")
                            }
                            IconButton(
                                onClick = { launchCall(isVideo = true) },
                                modifier = Modifier.testTag("chat_video_call_button")
                            ) {
                                Icon(Icons.Filled.Videocam, contentDescription = "تماس تصویری")
                            }
                        }
                        if (!uiState.isSavedMessages && !uiState.isChannel) {
                            IconButton(
                                onClick = onOpenGames,
                                modifier = Modifier
                                    .spotlightTarget(spotlightState, "chat_games_button")
                                    .testTag("chat_games_button")
                            ) {
                                Icon(Icons.Filled.SportsEsports, contentDescription = "بازی دو یا چندنفره")
                            }
                        }
                        Box {
                            IconButton(
                                onClick = { showOverflowMenu = true },
                                modifier = Modifier
                                    .spotlightTarget(spotlightState, "chat_more_menu")
                                    .testTag("chat_more_menu")
                            ) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "گزینه‌های بیشتر")
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false },
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                if (!uiState.isSavedMessages) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                when {
                                                    uiState.isChannel -> "مدیریت و تنظیمات کانال"
                                                    uiState.isGroup -> "تنظیمات و اعضای گروه"
                                                    else -> "تنظیمات و فایل‌های مخاطب"
                                                }
                                            )
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            onOpenChatInfo()
                                        }
                                    )
                                }
                                if (uiState.isGroupOrChannel) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (uiState.isSilentMode) {
                                                    "ارسال پیام بی‌صدا: فعال"
                                                } else {
                                                    "ارسال پیام بی‌صدا: غیرفعال"
                                                }
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (uiState.isSilentMode) {
                                                    Icons.Filled.NotificationsOff
                                                } else {
                                                    Icons.Outlined.Notifications
                                                },
                                                contentDescription = null,
                                                tint = if (uiState.isSilentMode) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            viewModel.toggleSilentMode()
                                        },
                                        modifier = Modifier.testTag("menu_silent_mode_item")
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("جستجو در پیام‌ها") },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.toggleSearch(true)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("ابزارهای افزونه") },
                                    onClick = {
                                        showOverflowMenu = false
                                        showPluginToolsSheet = true
                                    },
                                    modifier = Modifier.testTag("menu_plugin_tools_item")
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (visualStyle == ChatVisualStyle.TELEGRAM) {
                                                "تغییر به ظاهر واتساپ"
                                            } else {
                                                "تغییر به ظاهر تلگرام"
                                            }
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.toggleVisualStyle(visualStyle)
                                    }
                                )
                                if (isPreferencesHydrated && PeykSpotlightSections.CHAT_ROOM !in completedSpotlightSections) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.spotlight_restart_menu)) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Filled.TipsAndUpdates,
                                                contentDescription = null,
                                                tint = palette.accent
                                            )
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            scope.launch { spotlightState.startIfReady(force = true) }
                                        },
                                        modifier = Modifier.testTag("chat_spotlight_tour_menu_item")
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("پاک کردن تاریخچه چت") },
                                    onClick = {
                                        showOverflowMenu = false
                                        showClearHistoryDialog = true
                                    }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            val pinned = uiState.pinnedMessage
            AnimatedVisibility(visible = pinned != null) {
                if (pinned != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 3.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val idx = uiState.messages.indexOfFirst { it.id == pinned.id }
                                if (idx >= 0) {
                                    scope.launch { listState.animateScrollToItem(idx) }
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(palette.accent)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "پیام پین شده",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.accent
                                )
                                Text(
                                    text = pinned.content.ifBlank { pinned.fileName ?: "رسانه" },
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { viewModel.togglePin(pinned) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PushPin,
                                    contentDescription = "برداشتن پین",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_chat_wallpaper),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.wallpaperOverlay)
                )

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
                        if (showDateHeader) {
                            DateSeparatorPill(label = currentDateHeader)
                        }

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
                                if (targetIdx >= 0) {
                                    scope.launch { listState.animateScrollToItem(targetIdx) }
                                }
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
                                                    if (snack == SnackbarResult.ActionPerformed) {
                                                        onOpenGames()
                                                    }
                                                },
                                                onFailure = { err ->
                                                    snackbarHostState.showSnackbar(
                                                        "خطا در نصب بسته بازی: ${err.message}"
                                                    )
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
                                                    if (snack == SnackbarResult.ActionPerformed) {
                                                        onOpenBots()
                                                    }
                                                },
                                                onFailure = { err ->
                                                    snackbarHostState.showSnackbar(
                                                        "خطا در نصب بسته ربات: ${err.message}"
                                                    )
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
                            installedPluginIds = remember(installedPlugins) { installedPlugins.map { it.pluginId }.toSet() },
                            onPluginCardAction = { card, action ->
                                val isInstalled = installedPlugins.any { it.pluginId == card.pluginId }
                                if (!isInstalled) {
                                    onOpenPluginsHub()
                                } else {
                                    val sid = action?.sessionId ?: card.sessionId
                                    onLaunchPlugin(card.pluginId, uiState.chat?.peerId, sid, action?.id)
                                }
                            }
                        )
                    }
                }
            }

            val previewReply = uiState.replyingTo
            val previewEdit = uiState.editingMessage
            AnimatedVisibility(visible = previewReply != null || previewEdit != null) {
                Surface(
                    color = palette.inputBarContainer,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(30.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(ReplyAccentBlue)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (previewEdit != null) "در حال ویرایش پیام" else "پاسخ به ${previewReply?.senderName ?: ""}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = ReplyAccentBlue
                            )
                            Text(
                                text = previewEdit?.content
                                    ?: previewReply?.content?.ifBlank { previewReply.fileName ?: "رسانه" }
                                    ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = {
                                viewModel.setReplyingTo(null)
                                viewModel.setEditingMessage(null)
                                if (previewEdit != null) composeText = ""
                            }
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "لغو")
                        }
                    }
                }
            }

            AnimatedVisibility(visible = uiState.slowModeRemainingSec > 0) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Timer,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "حالت آهسته فعال است • ${uiState.slowModeRemainingSec} ثانیه تا ارسال پیام بعدی",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            AnimatedVisibility(visible = uiState.isGroupOrChannel && uiState.isSilentMode && uiState.canCurrentUserPost) {
                Surface(
                    color = palette.accent.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.toggleSilentMode() }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsOff,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "حالت ارسال بی‌صدا فعال است (بدون اعلان برای اعضا)",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accent,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Text(
                            text = "لغو",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.accent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            val matchingBotCommands = remember(uiState.isGroup, composeText, uiState.activeBotCommands) {
                if (!uiState.isGroup || !composeText.startsWith("/") || uiState.activeBotCommands.isEmpty()) {
                    emptyList()
                } else if (composeText.contains(' ') || composeText.contains('\n')) {
                    emptyList()
                } else {
                    val token = composeText.removePrefix("/").trim().lowercase()
                    if (token.isEmpty()) {
                        uiState.activeBotCommands
                    } else {
                        uiState.activeBotCommands.filter {
                            it.command.lowercase().startsWith(token) ||
                                it.description.lowercase().contains(token)
                        }
                    }
                }
            }
            AnimatedVisibility(visible = matchingBotCommands.isNotEmpty()) {
                Surface(
                    color = palette.inputBarContainer,
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bot_command_suggestions_bar")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        matchingBotCommands.forEach { cmd ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = BotAccentViolet.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, BotAccentViolet.copy(alpha = 0.30f)),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { composeText = "/${cmd.command} " }
                                    .testTag("bot_cmd_chip_${cmd.command}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SmartToy,
                                        contentDescription = null,
                                        tint = BotAccentViolet,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Column {
                                        Text(
                                            text = "/${cmd.command}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = BotAccentViolet,
                                            maxLines = 1
                                        )
                                        if (cmd.description.isNotBlank()) {
                                            Text(
                                                text = cmd.description,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Surface(
                color = palette.inputBarContainer,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (!showEmojiPanel) Modifier.navigationBarsPadding() else Modifier)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(
                        thickness = 0.6.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )
                    if (uiState.isGroupOrChannel && !uiState.canCurrentUserPost) {
                        val isMuted = uiState.chat?.isMuted == true
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.toggleRoomMuted() }
                                .padding(horizontal = 16.dp, vertical = 15.dp)
                                .testTag("room_mute_toggle_bar"),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isMuted) Icons.Filled.Notifications else Icons.Filled.NotificationsOff,
                                contentDescription = null,
                                tint = palette.accent
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    isMuted -> "باصدا کردن اعلان‌ها"
                                    uiState.isChannel -> "بی‌صدا کردن کانال"
                                    else -> "ارسال پیام فقط برای مدیران یا عضو بی‌صدا شده است"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = palette.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else if (uiState.voiceRecorderState.isRecording) {
                        val infinite = rememberInfiniteTransition(label = "recDot")
                        val dotScale by infinite.animateFloat(
                            initialValue = 0.78f,
                            targetValue = 1.24f,
                            animationSpec = infiniteRepeatable(tween(550), RepeatMode.Reverse),
                            label = "dotScale"
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            IconButton(
                                onClick = { viewModel.cancelVoiceRecording() },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("cancel_voice_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = "لغو ضبط صدا",
                                    tint = CallRejectRed
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(
                                    alpha = if (palette.isDark) 0.56f else 0.50f
                                ),
                                border = BorderStroke(1.dp, CallRejectRed.copy(alpha = 0.42f)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .scale(dotScale)
                                            .clip(CircleShape)
                                            .background(CallRejectRed)
                                    )
                                    Text(
                                        text = ChatRepository.formatDuration(uiState.voiceRecorderState.elapsedSeconds),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    VoiceWaveformView(
                                        amplitudes = uiState.voiceRecorderState.liveAmplitudes,
                                        progress = 1f,
                                        activeColor = palette.accent,
                                        inactiveColor = palette.accent.copy(alpha = 0.3f),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(28.dp)
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .shadow(4.dp, CircleShape)
                                    .clip(CircleShape)
                                    .background(palette.accent)
                                    .clickable {
                                        val saved = viewModel.stopAndSendVoiceRecording()
                                        if (!saved) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar("زمان ضبط صدا خیلی کوتاه بود")
                                            }
                                        }
                                    }
                                    .testTag("send_voice_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "ارسال پیام صوتی",
                                    tint = palette.onAccent
                                )
                            }
                        }
                    } else {
                        // Modern Spacious Capsule Message Composer (no inline camera or bell clutter)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(26.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(
                                    alpha = if (palette.isDark) 0.56f else 0.50f
                                ),
                                border = BorderStroke(
                                    0.8.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp),
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    IconButton(
                                        onClick = { showEmojiPanel = !showEmojiPanel },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("emoji_toggle_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.EmojiEmotions,
                                            contentDescription = "ایموجی",
                                            tint = if (showEmojiPanel) {
                                                palette.accent
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .padding(vertical = 12.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        if (composeText.isEmpty()) {
                                            Text(
                                                text = "پیام بنویسید...",
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        BasicTextField(
                                            value = composeText,
                                            onValueChange = {
                                                composeText = it
                                                viewModel.onComposeTextChanged(it)
                                            },
                                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                                color = MaterialTheme.colorScheme.onSurface
                                            ),
                                            cursorBrush = SolidColor(palette.accent),
                                            maxLines = 5,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("chat_message_input")
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            if (uiState.slowModeRemainingSec > 0) {
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("حالت آهسته: ${uiState.slowModeRemainingSec} ثانیه صبر کنید")
                                                }
                                            } else {
                                                showAttachSheet = true
                                            }
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .spotlightTarget(spotlightState, "attach_button")
                                            .testTag("attach_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.AttachFile,
                                            contentDescription = "پیوست فایل، تصویر و دوربین",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.graphicsLayer { rotationZ = 35f }
                                        )
                                    }
                                }
                            }

                            if (composeText.isBlank()) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .shadow(4.dp, CircleShape, ambientColor = palette.accent, spotColor = palette.accent)
                                        .clip(CircleShape)
                                        .background(palette.accent)
                                        .clickable {
                                            if (uiState.slowModeRemainingSec > 0) {
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("حالت آهسته: ${uiState.slowModeRemainingSec} ثانیه صبر کنید")
                                                }
                                            } else {
                                                val hasMic = ContextCompat.checkSelfPermission(
                                                    context,
                                                    Manifest.permission.RECORD_AUDIO
                                                ) == PackageManager.PERMISSION_GRANTED
                                                if (hasMic) {
                                                    viewModel.startVoiceRecording()
                                                } else {
                                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                                }
                                            }
                                        }
                                        .spotlightTarget(spotlightState, "mic_record_button")
                                        .testTag("mic_record_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Mic,
                                        contentDescription = "ضبط پیام صوتی",
                                        tint = palette.onAccent
                                    )
                                }
                            } else {
                                val sendBtnColor = if (uiState.isPeerOnline || uiState.isSavedMessages) palette.accent else OnlineGreen
                                val sendIconTint = if (uiState.isPeerOnline || uiState.isSavedMessages) palette.onAccent else Color(0xFF042914)
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .shadow(4.dp, CircleShape, ambientColor = sendBtnColor, spotColor = sendBtnColor)
                                        .clip(CircleShape)
                                        .background(sendBtnColor)
                                        .clickable {
                                            if (uiState.slowModeRemainingSec > 0) {
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("حالت آهسته: ${uiState.slowModeRemainingSec} ثانیه صبر کنید")
                                                }
                                            } else {
                                                viewModel.sendTextMessage(composeText)
                                                composeText = ""
                                            }
                                        }
                                        .testTag("send_message_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "ارسال پیام",
                                        tint = sendIconTint
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = showEmojiPanel) {
                EmojiPickerPanel(
                    onEmojiSelected = { emoji ->
                        composeText += emoji
                    }
                )
            }
        }
    }

    PeykCenterNoticeHost(
        hostState = snackbarHostState,
        modifier = Modifier.align(Alignment.Center)
    )

    SpotlightTourOverlay(state = spotlightState)
    }

    if (showAttachSheet) {
        AttachmentBottomSheet(
            onDismiss = { showAttachSheet = false },
            onPickGallery = {
                pendingForcedMediaType = null
                chatMediaLauncher.launchImageAndVideoPicker()
            },
            onPickFile = {
                pendingForcedMediaType = MessageType.FILE
                chatMediaLauncher.launchDocumentPicker(PeykFileFilters.ALL_FILES_MIME_TYPES)
            },
            onPickZip = {
                pendingForcedMediaType = MessageType.FILE
                chatMediaLauncher.launchDocumentPicker(PeykFileFilters.ZIP_MIME_TYPES)
            },
            onPickApk = {
                viewModel.loadInstalledApps()
                showApkPickerSheet = true
            },
            onOpenCamera = {
                launchCameraCapture(isVideo = false)
            },
            onCaptureVideo = {
                launchCameraCapture(isVideo = true)
            },
            onPickAudio = {
                pendingForcedMediaType = MessageType.FILE
                chatMediaLauncher.launchDocumentPicker(arrayOf("audio/*"), fallbackMime = "audio/*")
            },
            showPollOption = uiState.isGroupOrChannel || uiState.isSavedMessages,
            onCreatePoll = { showPollDialog = true }
        )
    }

    if (showApkPickerSheet) {
        ApkPickerBottomSheet(
            apps = uiState.installedApps,
            isLoading = uiState.isLoadingInstalledApps,
            onDismiss = { showApkPickerSheet = false },
            onRefreshApps = { viewModel.loadInstalledApps(forceRefresh = true) },
            onPickApkFromStorage = {
                pendingForcedMediaType = MessageType.FILE
                chatMediaLauncher.launchDocumentPicker(PeykFileFilters.APK_MIME_TYPES)
            },
            onSelectInstalledApp = { app ->
                viewModel.sendInstalledApp(app)
            }
        )
    }

    if (showPollDialog) {
        CreatePollDialog(
            onDismiss = { showPollDialog = false },
            onCreatePoll = { question, options, allowMultiple ->
                viewModel.sendPoll(question, options, allowMultiple)
            }
        )
    }

    forwardTargetMessage?.let { msgToForward ->
        ForwardTargetSheet(
            chats = uiState.allChats,
            onDismiss = { forwardTargetMessage = null },
            onSelectChat = { targetChat ->
                viewModel.forwardMessageToChat(msgToForward, targetChat)
                scope.launch {
                    snackbarHostState.showSnackbar("پیام به ${targetChat.displayName} هدایت شد")
                }
            }
        )
    }

    actionTargetMessage?.let { target ->
        MessageActionsBottomSheet(
            message = target,
            isOutgoing = target.senderId == "me",
            onDismiss = { actionTargetMessage = null },
            onReact = { emoji -> viewModel.toggleReaction(target, emoji) },
            onReply = { viewModel.setReplyingTo(target) },
            onForward = { forwardTargetMessage = target },
            onCopy = {
                clipboard.setText(AnnotatedString(target.content))
            },
            onPin = { viewModel.togglePin(target) },
            onEdit = { viewModel.setEditingMessage(target) },
            onShareFile = { viewModel.shareFile(target) },
            onDelete = { viewModel.deleteMessage(target) }
        )
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface,
            title = { Text("پاک کردن تاریخچه چت") },
            text = { Text("تمام پیام‌های این گفتگو از حافظه گوشی پاک خواهد شد. آیا ادامه می‌دهید؟") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearHistory()
                        showClearHistoryDialog = false
                    }
                ) {
                    Text("پاک کردن", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text("انصراف")
                }
            }
        )
    }

    if (showPluginToolsSheet) {
        val isRoom = uiState.isChannel || uiState.chat?.chatType == com.example.data.local.ChatType.GROUP
        val canManage = if (isRoom) {
            uiState.chat?.myRole == com.example.data.local.MemberRole.OWNER ||
                uiState.chat?.myRole == com.example.data.local.MemberRole.ADMIN
        } else true
        com.example.ui.components.ChatPluginToolsSheet(
            isChannel = uiState.isChannel,
            canManageRoomPlugins = canManage,
            installedPlugins = installedPlugins,
            enabledPluginIds = enabledPluginIdsInChat,
            onTogglePluginForChat = onTogglePluginInChat,
            onLaunchPlugin = { pid -> onLaunchPlugin(pid, uiState.chat?.peerId, null, null) },
            onOpenPluginsHub = onOpenPluginsHub,
            onDismiss = { showPluginToolsSheet = false }
        )
    }
}
