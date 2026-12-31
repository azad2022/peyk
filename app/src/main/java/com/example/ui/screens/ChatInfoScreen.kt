package com.example.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.bots.BOT_PACKAGE_EXTENSION
import com.example.data.local.ChatType
import com.example.data.local.GroupMemberEntity
import com.example.data.local.MemberRole
import com.example.data.local.MessageType
import com.example.data.local.PeerChatEntity
import com.example.data.local.PeykDatabase
import com.example.ui.components.PeerAvatar
import com.example.ui.components.PeykCenterNoticeHost
import com.example.ui.components.PeykQrCardModel
import com.example.ui.components.rememberApkInstallHandler
import com.example.ui.spotlight.PeykSpotlightSections
import com.example.ui.spotlight.SectionSpotlightAutoLauncher
import com.example.ui.spotlight.SpotlightTourOverlay
import com.example.ui.spotlight.rememberChatInfoSpotlightSteps
import com.example.ui.spotlight.rememberSpotlightTourState
import com.example.ui.spotlight.spotlightOverlayRoot
import com.example.ui.spotlight.spotlightTarget
import com.example.ui.theme.CallRejectRed
import com.example.ui.theme.LocalChatPalette
import com.example.ui.viewmodel.AttachedGroupBotUiItem
import com.example.ui.viewmodel.ChatInfoUiState
import com.example.ui.viewmodel.ChatInfoViewModel
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatInfoScreen(
    uiState: ChatInfoUiState,
    viewModel: ChatInfoViewModel,
    onBack: () -> Unit,
    onOpenMediaViewer: (filePath: String, title: String, isVideo: Boolean) -> Unit,
    onRoomDeleted: () -> Unit,
    onOpenBotsHub: () -> Unit = {},
    completedSpotlightSections: Set<String> = emptySet(),
    isPreferencesHydrated: Boolean = false,
    onCompleteSpotlightSection: (String) -> Unit = {},
    onBuildChatQrCardModel: ((PeerChatEntity) -> PeykQrCardModel)? = null
) {
    val palette = LocalChatPalette.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val openFileWithInstallSupport = rememberApkInstallHandler(
        context = context,
        scope = scope,
        snackbarHostState = snackbarHostState,
        onOpenMessage = { msg, ctx -> viewModel.openFileResult(msg, ctx) },
        onShareMessage = { msg -> viewModel.shareFile(msg) }
    )

    val spotlightSteps = rememberChatInfoSpotlightSteps()
    val spotlightState = rememberSpotlightTourState(
        steps = spotlightSteps,
        onPersistCompleted = { onCompleteSpotlightSection(PeykSpotlightSections.CHAT_INFO) }
    )
    SectionSpotlightAutoLauncher(
        sectionId = PeykSpotlightSections.CHAT_INFO,
        spotlightState = spotlightState,
        completedSections = completedSpotlightSections,
        isPreferencesHydrated = isPreferencesHydrated
    )

    LaunchedEffect(uiState.feedbackMessage) {
        val msg = uiState.feedbackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearFeedback()
    }

    val chat = uiState.chat
    if (chat == null) {
        Scaffold(
            contentWindowInsets = WindowInsets.statusBars,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = palette.topBarContainer,
                        titleContentColor = palette.topBarContent,
                        navigationIconContentColor = palette.topBarContent
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                        }
                    },
                    title = { Text("در حال بارگذاری...") }
                )
            }
        ) { pad ->
            Box(modifier = Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        return
    }

    val isRoom = chat.chatType == ChatType.GROUP || chat.chatType == ChatType.CHANNEL
    val isChannel = chat.chatType == ChatType.CHANNEL
    val isAdmin = chat.myRole == MemberRole.OWNER || chat.myRole == MemberRole.ADMIN

    var selectedTab by remember { mutableIntStateOf(0) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showAddMemberDialog by remember { mutableStateOf(false) }
    var selectedMemberForAction by remember { mutableStateOf<GroupMemberEntity?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showQrDialog by remember { mutableStateOf(false) }
    var selectedBotForManage by remember { mutableStateOf<AttachedGroupBotUiItem?>(null) }

    val mediaMessages = remember(uiState.messages) {
        uiState.messages.filter { it.type == MessageType.IMAGE || it.type == MessageType.VIDEO }
    }
    val fileMessages = remember(uiState.messages) {
        uiState.messages.filter { it.type == MessageType.FILE }
    }
    val voiceMessages = remember(uiState.messages) {
        uiState.messages.filter { it.type == MessageType.VOICE }
    }

    Box(modifier = Modifier.fillMaxSize().spotlightOverlayRoot(spotlightState)) {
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
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                        }
                    },
                    title = {
                        Text(
                            text = when (chat.chatType) {
                                ChatType.CHANNEL -> "اطلاعات کانال"
                                ChatType.GROUP -> "اطلاعات گروه"
                                ChatType.SAVED_MESSAGES -> "پیام‌های ذخیره شده"
                                ChatType.DIRECT -> "پروفایل مخاطب"
                            },
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    actions = {
                        if (isPreferencesHydrated && PeykSpotlightSections.CHAT_INFO !in completedSpotlightSections) {
                            IconButton(
                                onClick = { scope.launch { spotlightState.startIfReady(force = true) } },
                                modifier = Modifier.testTag("chat_info_spotlight_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.TipsAndUpdates,
                                    contentDescription = stringResource(R.string.spotlight_button_cd)
                                )
                            }
                        }
                        if (chat.chatType != ChatType.SAVED_MESSAGES) {
                            IconButton(
                                onClick = { showQrDialog = true },
                                modifier = Modifier
                                    .spotlightTarget(spotlightState, "chat_info_qr_button")
                                    .testTag("chat_info_qr_button")
                            ) {
                                Icon(Icons.Filled.QrCode2, contentDescription = "نمایش QR کد")
                            }
                        }
                        if (isRoom && isAdmin) {
                            IconButton(
                                onClick = { showEditDialog = true },
                                modifier = Modifier
                                    .spotlightTarget(spotlightState, "edit_room_button")
                                    .testTag("edit_room_button")
                            ) {
                                Icon(Icons.Filled.Edit, contentDescription = "ویرایش تنظیمات")
                            }
                        }
                    }
                )
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = 28.dp)
            ) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(palette.topBarContainer, palette.topBarContainer.copy(alpha = 0.85f))
                                )
                            )
                            .padding(20.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PeerAvatar(
                                name = chat.displayName,
                                colorIndex = chat.avatarColorIndex,
                                avatarPath = chat.avatarPath,
                                isSavedMessages = chat.peerId == PeykDatabase.SAVED_MESSAGES_ID,
                                size = 74.dp
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (isRoom) {
                                        Icon(
                                            imageVector = if (isChannel) Icons.Filled.Campaign else Icons.Filled.Groups,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Text(
                                        text = chat.displayName,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                val sub = when (chat.chatType) {
                                    ChatType.CHANNEL -> "${uiState.members.size.coerceAtLeast(chat.memberCount)} مشترک • ${if (chat.isPublic) "کانال عمومی" else "کانال خصوصی"}"
                                    ChatType.GROUP -> "${uiState.members.size.coerceAtLeast(chat.memberCount)} عضو • ${if (chat.slowModeSec > 0) "حالت کند ${chat.slowModeSec}ث" else "گروه"}"
                                    ChatType.SAVED_MESSAGES -> "فضای ابری آفلاین شما"
                                    ChatType.DIRECT -> "مخاطب Wi-Fi Direct"
                                }
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.86f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .spotlightTarget(spotlightState, "chat_info_actions_row"),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        InfoActionPill(
                            icon = if (chat.isMuted) Icons.Filled.NotificationsOff else Icons.Filled.Notifications,
                            label = if (chat.isMuted) "اعلان بی‌صدا" else "اعلان باصدا",
                            isActive = chat.isMuted,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                viewModel.toggleMuted()
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (!chat.isMuted) "اعلان‌های این گفتگو بی‌صدا شد" else "اعلان‌های این گفتگو فعال شد"
                                    )
                                }
                            }
                        )
                        InfoActionPill(
                            icon = Icons.Filled.PushPin,
                            label = if (chat.isPinned) "برداشتن پین" else "پین چت",
                            isActive = chat.isPinned,
                            modifier = Modifier.weight(1f),
                            onClick = viewModel::togglePinnedChat
                        )
                        if (isRoom) {
                            InfoActionPill(
                                icon = Icons.Filled.Sync,
                                label = "همگام‌سازی",
                                isActive = false,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    viewModel.syncRoomToConnectedPeers()
                                    scope.launch {
                                        snackbarHostState.showSnackbar("اطلاعات به دستگاه‌های متصل Wi-Fi Direct ارسال شد")
                                    }
                                }
                            )
                        }
                    }
                }

                if (chat.description.isNotBlank() || chat.inviteLink.isNotBlank()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            tonalElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (chat.description.isNotBlank()) {
                                    Column {
                                        Text(text = "توضیحات", style = MaterialTheme.typography.labelMedium, color = palette.accent)
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(text = chat.description, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                                if (chat.inviteLink.isNotBlank()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                clipboard.setText(AnnotatedString(chat.inviteLink))
                                                scope.launch { snackbarHostState.showSnackbar("لینک دعوت کپی شد") }
                                            }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(text = "لینک دعوت آفلاین", style = MaterialTheme.typography.labelMedium, color = palette.accent)
                                            Text(
                                                text = chat.inviteLink,
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            onClick = { showQrDialog = true },
                                            modifier = Modifier.testTag("chat_info_invite_qr_button")
                                        ) {
                                            Icon(Icons.Filled.QrCode2, contentDescription = "QR کد دعوت", tint = palette.accent)
                                        }
                                        Icon(Icons.Filled.ContentCopy, contentDescription = "کپی لینک", tint = palette.accent)
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    val tabs = buildList {
                        if (isRoom) add("اعضا (${uiState.members.size})")
                        add("رسانه (${mediaMessages.size})")
                        add("فایل‌ها (${fileMessages.size})")
                        add("صوت (${voiceMessages.size})")
                    }
                    val safeTab = selectedTab.coerceIn(0, tabs.lastIndex)
                    TabRow(
                        selectedTabIndex = safeTab,
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = palette.accent,
                        modifier = Modifier.padding(top = 8.dp).spotlightTarget(spotlightState, "chat_info_tabs_bar")
                    ) {
                        tabs.forEachIndexed { idx, label ->
                            Tab(
                                selected = safeTab == idx,
                                onClick = { selectedTab = idx },
                                text = {
                                    Text(
                                        label,
                                        maxLines = 2,
                                        textAlign = TextAlign.Center,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            )
                        }
                    }
                }

                val effectiveTab = if (isRoom) selectedTab else selectedTab + 1
                when (effectiveTab) {
                    0 -> {
                        if (isAdmin) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { showAddMemberDialog = true }
                                        .padding(horizontal = 18.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.PersonAdd, contentDescription = null, tint = palette.accent)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = if (isChannel) "افزودن مشترک جدید" else "افزودن عضو جدید",
                                        color = palette.accent,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                HorizontalDivider(thickness = 0.5.dp)
                            }
                        }
                        if (!isChannel) {
                            item {
                                ChatInfoGroupBotsCard(
                                    attachedBots = uiState.attachedBots,
                                    isAdmin = isAdmin,
                                    onOpenBotsHub = onOpenBotsHub,
                                    onSelectBot = { selectedBotForManage = it },
                                    onToggleBotEnabled = viewModel::setGroupBotEnabled
                                )
                            }
                        }
                        items(uiState.members, key = { it.memberId }) { member ->
                            ChatInfoMemberRow(
                                member = member,
                                isChannel = isChannel,
                                isAdmin = isAdmin,
                                onClick = { selectedMemberForAction = member }
                            )
                        }
                    }
                    1 -> {
                        if (mediaMessages.isEmpty()) item { EmptyInfoTabHint("هنوز تصویر یا ویدیویی ارسال نشده است") }
                        else items(mediaMessages, key = { it.id }) { msg ->
                            SharedMediaRow(msg) {
                                msg.filePath?.let { path ->
                                    onOpenMediaViewer(path, msg.fileName ?: "رسانه", msg.type == MessageType.VIDEO)
                                }
                            }
                        }
                    }
                    2 -> {
                        if (fileMessages.isEmpty()) item { EmptyInfoTabHint("هنوز فایلی ارسال نشده است") }
                        else items(fileMessages, key = { it.id }) { msg ->
                            SharedMediaRow(msg) {
                                val ext = msg.fileName?.substringAfterLast('.', "")?.lowercase().orEmpty()
                                if (ext == BOT_PACKAGE_EXTENSION && !msg.filePath.isNullOrBlank() && File(msg.filePath).exists()) {
                                    viewModel.installBotPackageFromMessage(msg) { res ->
                                        scope.launch {
                                            res.fold(
                                                onSuccess = { name ->
                                                    val snack = snackbarHostState.showSnackbar(
                                                        message = "ربات «$name» با موفقیت نصب شد!",
                                                        actionLabel = "باز کردن ربات‌ها"
                                                    )
                                                    if (snack == SnackbarResult.ActionPerformed) onOpenBotsHub()
                                                },
                                                onFailure = { err ->
                                                    snackbarHostState.showSnackbar("خطا در نصب بسته ربات: ${err.message}")
                                                }
                                            )
                                        }
                                    }
                                } else {
                                    openFileWithInstallSupport(msg)
                                }
                            }
                        }
                    }
                    else -> {
                        if (voiceMessages.isEmpty()) item { EmptyInfoTabHint("هنوز پیام صوتی ارسال نشده است") }
                        else items(voiceMessages, key = { it.id }) { msg ->
                            SharedMediaRow(msg) { openFileWithInstallSupport(msg) }
                        }
                    }
                }

                if (isRoom) {
                    item {
                        Spacer(modifier = Modifier.height(16.dp))
                        OutlinedButton(
                            onClick = { showDeleteConfirm = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CallRejectRed),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (chat.myRole == MemberRole.OWNER) "حذف ${if (isChannel) "کانال" else "گروه"}" else "خروج",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        PeykCenterNoticeHost(hostState = snackbarHostState, modifier = Modifier.align(Alignment.Center))
        SpotlightTourOverlay(state = spotlightState)
    }

    ChatInfoDialogsHost(
        chat = chat,
        uiState = uiState,
        viewModel = viewModel,
        isRoom = isRoom,
        isChannel = isChannel,
        isAdmin = isAdmin,
        showQrDialog = showQrDialog,
        showEditDialog = showEditDialog,
        showAddMemberDialog = showAddMemberDialog,
        selectedMemberForAction = selectedMemberForAction,
        showDeleteConfirm = showDeleteConfirm,
        selectedBotForManage = selectedBotForManage,
        onBuildChatQrCardModel = onBuildChatQrCardModel,
        onShowNotice = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
        onDismissQr = { showQrDialog = false },
        onDismissEdit = { showEditDialog = false },
        onDismissAddMember = { showAddMemberDialog = false },
        onDismissMemberAction = { selectedMemberForAction = null },
        onDismissDeleteConfirm = { showDeleteConfirm = false },
        onDismissBotManage = { selectedBotForManage = null },
        onRoomDeleted = onRoomDeleted
    )
}
