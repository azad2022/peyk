package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.ChatType
import com.example.data.local.GroupMemberEntity
import com.example.data.local.MemberRole
import com.example.data.local.MessageEntity
import com.example.data.local.MessageType
import com.example.data.local.PeykDatabase
import com.example.data.local.PeerChatEntity
import com.example.data.repository.ChatRepository
import com.example.p2p.PeykQrCodec
import com.example.p2p.QrShareHint
import androidx.compose.ui.platform.LocalContext
import com.example.ui.components.PeerAvatar
import com.example.ui.components.PeykCenterNoticeHost
import com.example.ui.components.PeykQrCardModel
import com.example.ui.components.PeykQrCodeDialog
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
            Box(
                modifier = Modifier.fillMaxSize().padding(pad),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.material3.CircularProgressIndicator()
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
            // Hero Header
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

            // Action Chips Row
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

            // Description & Invite Link
            if (chat.description.isNotBlank() || chat.inviteLink.isNotBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (chat.description.isNotBlank()) {
                                Column {
                                    Text(
                                        text = "توضیحات",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.accent
                                    )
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
                                        Text(
                                            text = "لینک دعوت آفلاین",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = palette.accent
                                        )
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
                                        Icon(
                                            imageVector = Icons.Filled.QrCode2,
                                            contentDescription = "QR کد دعوت",
                                            tint = palette.accent
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Filled.ContentCopy,
                                        contentDescription = "کپی لینک",
                                        tint = palette.accent
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Tabs: Members (if Room) + Media + Files + Voice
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
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .spotlightTarget(spotlightState, "chat_info_tabs_bar")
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
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                                    .testTag("group_bots_section_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(BotAccentViolet.copy(alpha = 0.14f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.SmartToy,
                                                    contentDescription = null,
                                                    tint = BotAccentViolet,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            Column {
                                                Text(
                                                    text = "ربات‌های گروه",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = if (uiState.attachedBots.isEmpty()) {
                                                        "مدیریت، بازی یا دستیار آفلاین"
                                                    } else {
                                                        "${uiState.attachedBots.size} ربات نصب شده"
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        TextButton(
                                            onClick = onOpenBotsHub,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("open_group_bots_hub_button")
                                        ) {
                                            Text("افزودن ربات", fontWeight = FontWeight.Bold)
                                        }
                                    }

                                    uiState.attachedBots.forEach { botItem ->
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable { selectedBotForManage = botItem }
                                                .testTag("group_bot_row_${botItem.bot.botId}")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = botItem.bot.name,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    val cmdSummary = if (botItem.commands.isNotEmpty()) {
                                                        botItem.commands.take(3).joinToString(" ") { "/${it.name}" }
                                                    } else {
                                                        "اجرای خودکار روی رویدادها"
                                                    }
                                                    Text(
                                                        text = if (!botItem.link.lastError.isNullOrBlank()) {
                                                            "خطا: ${botItem.link.lastError}"
                                                        } else {
                                                            cmdSummary
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (!botItem.link.lastError.isNullOrBlank()) {
                                                            MaterialTheme.colorScheme.error
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                        },
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Switch(
                                                    checked = botItem.link.isEnabled,
                                                    enabled = isAdmin,
                                                    onCheckedChange = { enabled ->
                                                        viewModel.setGroupBotEnabled(botItem.bot.botId, enabled)
                                                    },
                                                    modifier = Modifier.testTag("toggle_group_bot_${botItem.bot.botId}")
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    items(uiState.members, key = { it.memberId }) { member ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = isAdmin && member.memberId != "me") {
                                    selectedMemberForAction = member
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PeerAvatar(
                                name = member.displayName,
                                colorIndex = member.memberId.hashCode(),
                                avatarPath = member.avatarPath,
                                size = 44.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = member.displayName,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (member.isMuted) {
                                    Text(
                                        text = "بی‌صدا شده (محدودیت ارسال)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CallRejectRed
                                    )
                                }
                            }
                            val roleLabel = when (member.role) {
                                MemberRole.OWNER -> "مالک"
                                MemberRole.ADMIN -> "ادمین"
                                MemberRole.MEMBER -> if (isChannel) "مشترک" else "عضو"
                            }
                            Surface(
                                color = if (member.role != MemberRole.MEMBER) palette.accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = roleLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (member.role != MemberRole.MEMBER) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }

                1 -> {
                    if (mediaMessages.isEmpty()) {
                        item { EmptyInfoTabHint("هنوز تصویر یا ویدیویی ارسال نشده است") }
                    } else {
                        items(mediaMessages, key = { it.id }) { msg ->
                            SharedMediaRow(msg) {
                                msg.filePath?.let { path ->
                                    onOpenMediaViewer(path, msg.fileName ?: "رسانه", msg.type == MessageType.VIDEO)
                                }
                            }
                        }
                    }
                }

                2 -> {
                    if (fileMessages.isEmpty()) {
                        item { EmptyInfoTabHint("هنوز فایلی ارسال نشده است") }
                    } else {
                        items(fileMessages, key = { it.id }) { msg ->
                            SharedMediaRow(msg) {
                                val ext = msg.fileName?.substringAfterLast('.', "")?.lowercase().orEmpty()
                                if (ext == com.example.bots.BOT_PACKAGE_EXTENSION && !msg.filePath.isNullOrBlank() && File(msg.filePath).exists()) {
                                    viewModel.installBotPackageFromMessage(msg) { res ->
                                        scope.launch {
                                            res.fold(
                                                onSuccess = { name ->
                                                    val snack = snackbarHostState.showSnackbar(
                                                        message = "ربات «$name» با موفقیت نصب شد!",
                                                        actionLabel = "باز کردن ربات‌ها"
                                                    )
                                                    if (snack == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                                                        onOpenBotsHub()
                                                    }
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
                }

                else -> {
                    if (voiceMessages.isEmpty()) {
                        item { EmptyInfoTabHint("هنوز پیام صوتی ارسال نشده است") }
                    } else {
                        items(voiceMessages, key = { it.id }) { msg ->
                            SharedMediaRow(msg) { openFileWithInstallSupport(msg) }
                        }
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

    PeykCenterNoticeHost(
        hostState = snackbarHostState,
        modifier = Modifier.align(Alignment.Center)
    )

    SpotlightTourOverlay(state = spotlightState)
    }

    if (showQrDialog && chat.chatType != ChatType.SAVED_MESSAGES) {
        val qrModel = remember(chat.peerId, chat.displayName, chat.description, chat.inviteLink, uiState.members.size) {
            onBuildChatQrCardModel?.invoke(chat) ?: run {
                val badge = when (chat.chatType) {
                    ChatType.CHANNEL -> if (chat.isPublic) "کانال عمومی پیک" else "کانال خصوصی پیک"
                    ChatType.GROUP -> if (chat.isPublic) "گروه عمومی پیک" else "گروه خصوصی پیک"
                    else -> "اکانت مخاطب پیک"
                }
                val payload = if (chat.chatType == ChatType.DIRECT) {
                    PeykQrCodec.encodeAccount(peerId = chat.peerId, displayName = chat.displayName)
                } else {
                    PeykQrCodec.encodeRoom(
                        chat = chat,
                        localDisplayName = chat.displayName,
                        hint = QrShareHint(
                            localPeerId = chat.ownerId.ifBlank { "me" },
                            wifiDeviceName = "",
                            wifiMac = "",
                            lanIp = "",
                            publicKeyBase64 = ""
                        )
                    )
                }
                PeykQrCardModel(
                    title = chat.displayName,
                    badgeLabel = badge,
                    subtitle = when (chat.chatType) {
                        ChatType.CHANNEL -> "${uiState.members.size.coerceAtLeast(chat.memberCount)} مشترک"
                        ChatType.GROUP -> "${uiState.members.size.coerceAtLeast(chat.memberCount)} عضو"
                        else -> "شناسه: ${chat.peerId.take(8)}"
                    },
                    copyValue = if (isRoom) chat.inviteLink else chat.peerId,
                    copyLabel = if (isRoom) "لینک دعوت آفلاین" else "شناسه کاربر پیک",
                    qrPayload = payload,
                    avatarPath = chat.avatarPath,
                    avatarColorIndex = chat.avatarColorIndex,
                    chatType = chat.chatType,
                    isAccount = chat.chatType == ChatType.DIRECT
                )
            }
        }
        PeykQrCodeDialog(
            model = qrModel,
            onDismiss = { showQrDialog = false }
        )
    }

    if (showEditDialog) {
        var titleInput by remember(chat.displayName) { mutableStateOf(chat.displayName) }
        var descInput by remember(chat.description) { mutableStateOf(chat.description) }
        var slowInput by remember(chat.slowModeSec) { mutableIntStateOf(chat.slowModeSec) }
        var onlyAdminInput by remember(chat.onlyAdminsCanPost) { mutableStateOf(chat.onlyAdminsCanPost) }
        var signInput by remember(chat.signMessages) { mutableStateOf(chat.signMessages) }
        var publicInput by remember(chat.isPublic) { mutableStateOf(chat.isPublic) }
        var pickedAvatarUri by remember { mutableStateOf<Uri?>(null) }

        val avatarPicker = com.example.media.rememberPeykMediaLauncher(
            onUriSelected = { uri -> pickedAvatarUri = uri },
            onPickerUnavailable = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            }
        )

        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface,
            title = { Text("ویرایش تنظیمات") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .clickable {
                                    avatarPicker.launchImagePicker()
                                }
                        ) {
                            if (pickedAvatarUri != null) {
                                AsyncImage(
                                    model = pickedAvatarUri,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                PeerAvatar(chat.displayName, chat.avatarColorIndex, chat.avatarPath, size = 54.dp)
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        OutlinedTextField(
                            value = titleInput,
                            onValueChange = { titleInput = it },
                            label = { Text("نام") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = descInput,
                        onValueChange = { descInput = it },
                        label = { Text("توضیحات") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("عمومی (Public)")
                        Switch(checked = publicInput, onCheckedChange = { publicInput = it })
                    }
                    if (isChannel) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("امضای پیام‌ها")
                            Switch(checked = signInput, onCheckedChange = { signInput = it })
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("فقط ادمین‌ها پیام دهند")
                            Switch(checked = onlyAdminInput, onCheckedChange = { onlyAdminInput = it })
                        }
                        Text("حالت کند (Slow Mode)", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0 to "خاموش", 10 to "۱۰ث", 30 to "۳۰ث", 60 to "۱د").forEach { (sec, label) ->
                                FilterChip(
                                    selected = slowInput == sec,
                                    onClick = { slowInput = sec },
                                    label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = palette.accent.copy(alpha = if (palette.isDark) 0.22f else 0.16f),
                                        selectedLabelColor = palette.accent,
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent
                    ),
                    onClick = {
                        viewModel.updateRoomSettings(
                            title = titleInput,
                            description = descInput,
                            slowModeSec = slowInput,
                            onlyAdminsCanPost = onlyAdminInput,
                            signMessages = signInput,
                            isPublic = publicInput,
                            newAvatarUri = pickedAvatarUri
                        )
                        showEditDialog = false
                    }
                ) {
                    Text("ذخیره")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) { Text("انصراف") }
            }
        )
    }

    if (showAddMemberDialog) {
        val existingIds = uiState.members.map { it.memberId }.toSet()
        val candidates = uiState.availableDirectPeers.filter { !existingIds.contains(it.peerId) }
        AlertDialog(
            onDismissRequest = { showAddMemberDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface,
            title = { Text("افزودن از دستگاه‌های شناخته‌شده") },
            text = {
                if (candidates.isEmpty()) {
                    Text("همه مخاطبین Wi-Fi Direct قبلاً اضافه شده‌اند یا هنوز دستگاهی متصل نشده است.")
                } else {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        candidates.forEach { peer ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        viewModel.addMember(peer)
                                        showAddMemberDialog = false
                                    }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PeerAvatar(peer.displayName, peer.avatarColorIndex, peer.avatarPath, size = 38.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = peer.displayName,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddMemberDialog = false }) { Text("بستن") }
            }
        )
    }

    selectedMemberForAction?.let { member ->
        AlertDialog(
            onDismissRequest = { selectedMemberForAction = null },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface,
            title = {
                Text(
                    text = member.displayName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            viewModel.toggleMemberAdmin(member)
                            selectedMemberForAction = null
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.AdminPanelSettings, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (member.role == MemberRole.ADMIN) "برکناری از ادمینی" else "ارتقا به ادمین",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            viewModel.toggleMemberMute(member)
                            selectedMemberForAction = null
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = if (member.isMuted) "رفع بی‌صدایی (اجازه ارسال)" else "محدود کردن ارسال (Mute)",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            viewModel.removeMember(member)
                            selectedMemberForAction = null
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CallRejectRed),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = "حذف از ${if (isChannel) "کانال" else "گروه"}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedMemberForAction = null }) { Text("بستن") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface,
            title = { Text("تأیید حذف / خروج") },
            text = { Text("آیا مطمئن هستید می‌خواهید این ${if (isChannel) "کانال" else "گروه"} و تاریخچه آن را پاک کنید؟") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CallRejectRed,
                        contentColor = Color.White
                    ),
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.leaveOrDeleteRoom(onRoomDeleted)
                    }
                ) {
                    Text("تأیید")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("انصراف") }
            }
        )
    }

    selectedBotForManage?.let { managed ->
        val fresh = uiState.attachedBots.firstOrNull { it.bot.botId == managed.bot.botId } ?: managed
        GroupBotManageDialog(
            item = fresh,
            canManage = isAdmin,
            onSavePermissions = { granted ->
                viewModel.updateGroupBotPermissions(fresh.bot.botId, granted)
                selectedBotForManage = null
            },
            onClearStorage = {
                viewModel.clearGroupBotStorage(fresh.bot.botId)
            },
            onRemove = {
                viewModel.removeGroupBot(fresh.bot.botId)
                selectedBotForManage = null
            },
            onDismiss = { selectedBotForManage = null }
        )
    }
}

@Composable
private fun InfoActionPill(
    icon: ImageVector,
    label: String,
    isActive: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val accent = LocalChatPalette.current.accent
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isActive) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = if (isActive) {
            BorderStroke(1.dp, accent.copy(alpha = 0.55f))
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        },
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = label, tint = accent)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EmptyInfoTabHint(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SharedMediaRow(message: MessageEntity, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val file = message.filePath?.let { File(it) }
        if (message.type == MessageType.IMAGE && file != null && file.exists()) {
            AsyncImage(
                model = file,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
        } else {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(LocalChatPalette.current.accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.InsertDriveFile,
                    contentDescription = null,
                    tint = LocalChatPalette.current.accent
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = message.fileName ?: message.content.ifBlank { "رسانه" },
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${ChatRepository.formatFileSize(message.fileSizeBytes)} • ${message.senderName}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
