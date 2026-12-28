package com.example.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyRow
import com.example.data.local.CallLogEntity
import com.example.data.local.CallStatus
import com.example.data.local.ChatType
import com.example.data.local.PeerChatEntity
import com.example.data.local.PeykDatabase
import com.example.data.repository.ChatRepository
import com.example.p2p.mesh.PeerLinkKind
import com.example.p2p.mesh.PeerReachability
import com.example.ui.components.MessageStatusTicks
import com.example.ui.components.PeerAvatar
import com.example.ui.components.formatTimeShort
import com.example.ui.spotlight.SpotlightTourState
import com.example.ui.spotlight.spotlightTarget
import com.example.ui.theme.CallRejectRed
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import com.example.ui.viewmodel.ChatFolderFilter

@Composable
internal fun ChatsTabContent(
    chats: List<PeerChatEntity>,
    selectedFolder: ChatFolderFilter,
    searchQuery: String,
    onSelectFolder: (ChatFolderFilter) -> Unit,
    activePeerId: String?,
    peerReachability: Map<String, PeerReachability>,
    onOpenChat: (String) -> Unit,
    onChatLongClick: (PeerChatEntity) -> Unit = {},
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
                    onClick = { onOpenChat(chat.peerId) },
                    onLongClick = { onChatLongClick(chat) }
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
                                Text("پیدا کردن دستگاه‌های نزدیک", textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChatListRow(
    chat: PeerChatEntity,
    isSavedMessages: Boolean,
    isOnline: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {}
) {
    val palette = LocalChatPalette.current
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
                onLongClickLabel = "حذف گفتگو"
            )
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
internal fun CallsTabContent(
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

