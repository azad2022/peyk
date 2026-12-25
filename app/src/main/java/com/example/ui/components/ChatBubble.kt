package com.example.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.FileDownloadState
import com.example.data.local.MessageEntity
import com.example.data.local.MessageType
import com.example.data.local.PollData
import com.example.data.repository.ChatRepository
import com.example.media.VoicePlaybackState
import com.example.p2p.PeykInviteLinkParser
import com.example.ui.theme.AvatarPalette
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.ReplyAccentBlue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun DateSeparatorPill(label: String) {
    val palette = LocalChatPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = palette.datePillContainer,
            contentColor = palette.datePillContent,
            shape = RoundedCornerShape(50),
            border = BorderStroke(0.6.dp, Color.White.copy(alpha = if (palette.isDark) 0.10f else 0.22f))
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun TelegramMessageBubble(
    message: MessageEntity,
    isOutgoing: Boolean,
    isGroup: Boolean = false,
    isChannel: Boolean = false,
    transferProgress: Float?,
    playbackState: VoicePlaybackState,
    decodePoll: (String?) -> PollData? = { null },
    getVideoThumbnail: (String) -> File?,
    onSwipeReply: (MessageEntity) -> Unit,
    onReplyQuoteClick: (String) -> Unit,
    onOpenImage: (MessageEntity) -> Unit,
    onOpenVideo: (MessageEntity) -> Unit,
    onOpenFile: (MessageEntity) -> Unit,
    onToggleVoicePlay: (MessageEntity) -> Unit,
    onSeekVoice: (MessageEntity, Float) -> Unit,
    onCycleVoiceSpeed: () -> Unit = {},
    onVotePoll: (MessageEntity, Int) -> Unit = { _, _ -> },
    onToggleReaction: (MessageEntity, String) -> Unit,
    onShowActions: (MessageEntity) -> Unit,
    onApproveDownload: (MessageEntity) -> Unit = {},
    onDeclineDownload: (MessageEntity) -> Unit = {},
    onInviteLinkClick: (String) -> Unit = {},
    installedPluginIds: Set<String> = emptySet(),
    onPluginCardAction: (com.example.plugins.PluginCardPayload, com.example.plugins.PluginCardAction?) -> Unit = { _, _ -> }
) {
    val palette = LocalChatPalette.current
    val haptics = LocalHapticFeedback.current

    if (message.type == MessageType.CALL_EVENT) {
        val raw = message.content.trim()
        val cleanText = raw
            .removePrefix("👥 ")
            .removePrefix("📢 ")
            .removePrefix("👥")
            .removePrefix("📢")
            .trim()
        val eventIcon = when {
            raw.contains("کانال") || raw.contains("مشترک") || raw.contains("📢") -> Icons.Filled.Campaign
            raw.contains("گروه") || raw.contains("عضو") || raw.contains("ساخته شد") ||
                raw.contains("اضافه") || raw.contains("حذف") || raw.contains("ادمین") || raw.contains("👥") -> Icons.Filled.Groups
            raw.contains("تصویری") -> Icons.Filled.Videocam
            raw.contains("تماس") || raw.contains("پاسخ") || raw.contains("صوتی") || raw.contains("رد شد") -> Icons.Filled.Call
            else -> Icons.Filled.Info
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = palette.datePillContainer,
                contentColor = palette.datePillContent,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(0.6.dp, Color.White.copy(alpha = if (palette.isDark) 0.12f else 0.24f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = eventIcon,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = "$cleanText • ${formatTimeShort(message.timestamp)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        return
    }

    var dragOffsetX by remember(message.id) { mutableFloatStateOf(0f) }
    var triggeredHaptic by remember(message.id) { mutableFloatStateOf(0f) }
    val animatedOffsetX by animateFloatAsState(targetValue = dragOffsetX, label = "swipeReply")

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 2.dp)
            .pointerInput(message.id) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (abs(dragOffsetX) > 95f) {
                            onSwipeReply(message)
                        }
                        dragOffsetX = 0f
                        triggeredHaptic = 0f
                    },
                    onDragCancel = {
                        dragOffsetX = 0f
                        triggeredHaptic = 0f
                    },
                    onHorizontalDrag = { _, dragAmount ->
                        val next = (dragOffsetX + dragAmount).coerceIn(-140f, 140f)
                        dragOffsetX = next
                        if (abs(next) > 95f && triggeredHaptic == 0f) {
                            triggeredHaptic = 1f
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    }
                )
            }
    ) {
        if (abs(animatedOffsetX) > 16f) {
            Box(
                modifier = Modifier
                    .align(if (isOutgoing) AbsoluteAlignment.CenterRight else AbsoluteAlignment.CenterLeft)
                    .padding(horizontal = 8.dp)
                    .alpha((abs(animatedOffsetX) / 95f).coerceIn(0f, 1f))
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(palette.datePillContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Reply,
                    contentDescription = "پاسخ",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        val bubbleShape = if (isOutgoing) {
            RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 4.dp)
        } else {
            RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 4.dp, bottomEnd = 16.dp)
        }

        val bubbleColor = if (isOutgoing) palette.outgoingBubble else palette.incomingBubble
        val textColor = if (isOutgoing) palette.outgoingText else palette.incomingText
        val metaColor = if (isOutgoing) palette.outgoingMeta else palette.incomingMeta
        val isPendingApproval = !isOutgoing && message.downloadState == FileDownloadState.PENDING_APPROVAL
        val isDownloading = !isOutgoing && message.downloadState == FileDownloadState.DOWNLOADING
        val isAwaitingMediaFetch = message.type in setOf(
            MessageType.IMAGE,
            MessageType.VIDEO,
            MessageType.VOICE,
            MessageType.FILE
        ) && (isPendingApproval || isDownloading)

        Column(
            modifier = Modifier
                .align(if (isOutgoing) AbsoluteAlignment.CenterRight else AbsoluteAlignment.CenterLeft)
                .offset { IntOffset(animatedOffsetX.roundToInt(), 0) }
                .widthIn(min = 84.dp, max = 305.dp)
                .testTag("message_bubble_${message.id}")
        ) {
            Surface(
                color = bubbleColor,
                shape = bubbleShape,
                shadowElevation = if (palette.isDark) 1.dp else 1.5.dp,
                modifier = Modifier
                    .clip(bubbleShape)
                    .combinedClickable(
                        onClick = {
                            if (isAwaitingMediaFetch) {
                                if (isPendingApproval) onApproveDownload(message) else onShowActions(message)
                            } else {
                                when (message.type) {
                                    MessageType.IMAGE -> onOpenImage(message)
                                    MessageType.VIDEO -> onOpenVideo(message)
                                    MessageType.FILE -> onOpenFile(message)
                                    MessageType.VOICE -> onToggleVoicePlay(message)
                                    else -> onShowActions(message)
                                }
                            }
                        },
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onShowActions(message)
                        }
                    )
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                    if (isGroup && !isOutgoing) {
                        val isBotSender = message.senderId.startsWith(com.example.bots.BOT_SENDER_PREFIX)
                        val senderColor = if (isBotSender) {
                            Color(0xFF8B5CF6)
                        } else {
                            AvatarPalette[abs(message.senderId.hashCode()).mod(AvatarPalette.size)]
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(bottom = 3.dp)
                        ) {
                            Text(
                                text = message.senderName,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = senderColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (isBotSender) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color(0xFF8B5CF6).copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = "ربات",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF8B5CF6),
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (!message.forwardedFromName.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(bottom = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Forward,
                                contentDescription = null,
                                tint = ReplyAccentBlue,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "هدایت شده از ${message.forwardedFromName}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = ReplyAccentBlue,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (!message.replyToSnippet.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 5.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(ReplyAccentBlue.copy(alpha = 0.12f))
                                .clickable {
                                    message.replyToMessageId?.let(onReplyQuoteClick)
                                }
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(ReplyAccentBlue)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = message.replyToSenderName ?: "پیام",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = ReplyAccentBlue,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = message.replyToSnippet,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = textColor.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (isAwaitingMediaFetch) {
                        PendingFileDownloadCard(
                            message = message,
                            isDownloading = isDownloading || transferProgress != null,
                            textColor = textColor,
                            metaColor = metaColor,
                            accentColor = palette.accent,
                            onAccentColor = palette.onAccent,
                            onApprove = { onApproveDownload(message) },
                            onDecline = { onDeclineDownload(message) }
                        )
                    } else when (message.type) {
                        MessageType.TEXT -> {
                            val inviteLinks = remember(message.content) {
                                PeykInviteLinkParser.findInviteLinks(message.content)
                            }
                            if (inviteLinks.isEmpty()) {
                                Text(
                                    text = message.content,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = textColor
                                )
                            } else {
                                val linkColor = if (isOutgoing && palette.isDark) Color(0xFF93C5FD) else palette.accent
                                val annotated = remember(message.content, inviteLinks, linkColor) {
                                    buildAnnotatedString {
                                        append(message.content)
                                        inviteLinks.forEach { link ->
                                            addLink(
                                                clickable = LinkAnnotation.Clickable(
                                                    tag = "peyk_invite",
                                                    styles = TextLinkStyles(
                                                        style = SpanStyle(
                                                            color = linkColor,
                                                            textDecoration = TextDecoration.Underline,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                    ),
                                                    linkInteractionListener = {
                                                        onInviteLinkClick(link.normalizedLink)
                                                    }
                                                ),
                                                start = link.start,
                                                end = link.endExclusive
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = annotated,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = textColor
                                )
                                inviteLinks.distinctBy { it.normalizedLink.lowercase() }.forEach { link ->
                                    Spacer(modifier = Modifier.height(8.dp))
                                    val isChannelLink = link.normalizedLink.contains("ch_", ignoreCase = true) ||
                                        link.normalizedLink.contains("ct=CHANNEL", ignoreCase = true)
                                    Surface(
                                        onClick = { onInviteLinkClick(link.normalizedLink) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = linkColor.copy(alpha = if (palette.isDark) 0.18f else 0.12f),
                                        border = BorderStroke(1.dp, linkColor.copy(alpha = 0.42f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("invite_link_join_button")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isChannelLink) Icons.Filled.Campaign else Icons.Filled.Groups,
                                                contentDescription = null,
                                                tint = linkColor,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (isChannelLink) "ورود به کانال" else "ورود به گروه یا کانال",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = linkColor,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = if (link.normalizedLink.startsWith("peyk://", ignoreCase = true)) {
                                                        "لینک دعوت مستقیم پیک"
                                                    } else {
                                                        link.normalizedLink
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = metaColor,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        MessageType.IMAGE -> {
                            val file = message.filePath?.let { File(it) }
                            if (file != null && file.exists()) {
                                AsyncImage(
                                    model = file,
                                    contentDescription = message.fileName ?: "تصویر",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(210.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                            } else {
                                Text(
                                    text = "📷 ${message.fileName ?: "تصویر"}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = textColor
                                )
                            }
                            if (message.content.isNotBlank()) {
                                Spacer(modifier = Modifier.height(5.dp))
                                Text(
                                    text = message.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = textColor
                                )
                            }
                        }

                        MessageType.VIDEO -> {
                            val videoPath = message.filePath
                            val thumbFile by produceState<File?>(initialValue = null, videoPath) {
                                value = if (!videoPath.isNullOrBlank()) {
                                    withContext(Dispatchers.IO) { getVideoThumbnail(videoPath) }
                                } else null
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(195.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF1A222A)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (thumbFile != null && thumbFile!!.exists()) {
                                    AsyncImage(
                                        model = thumbFile,
                                        contentDescription = message.fileName ?: "ویدیو",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.58f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = "پخش ویدیو",
                                        tint = Color.White,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                                Surface(
                                    color = Color.Black.copy(alpha = 0.6f),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(8.dp)
                                ) {
                                    val durLabel = if (message.durationSec > 0) {
                                        "${ChatRepository.formatDuration(message.durationSec)} • "
                                    } else ""
                                    Text(
                                        text = "$durLabel${ChatRepository.formatFileSize(message.fileSizeBytes)}",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        MessageType.VOICE -> {
                            val isActiveMessage = playbackState.playingMessageId == message.id
                            val isPlayingThis = isActiveMessage && playbackState.isPlaying
                            val progress = if (isActiveMessage) playbackState.progress else 0f
                            val amps = remember(message.waveformCsv) {
                                if (message.waveformCsv.isBlank()) emptyList()
                                else message.waveformCsv.split(",").mapNotNull { it.toIntOrNull() }
                            }
                            val haloScale = if (isPlayingThis) {
                                val pulseTransition = rememberInfiniteTransition(label = "voicePlayPulse")
                                val anim by pulseTransition.animateFloat(
                                    initialValue = 1.0f,
                                    targetValue = 1.18f,
                                    animationSpec = infiniteRepeatable(tween(720), RepeatMode.Reverse),
                                    label = "voiceHalo"
                                )
                                anim
                            } else {
                                1.0f
                            }
                            val speedLabel = when {
                                playbackState.speedMultiplier >= 1.9f -> "2x"
                                playbackState.speedMultiplier >= 1.4f -> "1.5x"
                                else -> "1x"
                            }
                            val trackContainerColor = if (isOutgoing) {
                                palette.accent.copy(alpha = if (palette.isDark) 0.14f else 0.11f)
                            } else {
                                metaColor.copy(alpha = if (palette.isDark) 0.12f else 0.08f)
                            }
                            val trackBorderColor = if (isPlayingThis) {
                                palette.accent.copy(alpha = 0.55f)
                            } else {
                                palette.accent.copy(alpha = if (palette.isDark) 0.22f else 0.18f)
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .widthIn(min = 244.dp, max = 286.dp)
                                    .padding(vertical = 2.dp)
                                    .testTag("voice_bubble_${message.id}")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(52.dp)
                                ) {
                                    if (isPlayingThis) {
                                        Box(
                                            modifier = Modifier
                                                .size(46.dp)
                                                .graphicsLayer {
                                                    scaleX = haloScale
                                                    scaleY = haloScale
                                                }
                                                .clip(CircleShape)
                                                .background(palette.accent.copy(alpha = 0.24f))
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .shadow(if (isPlayingThis) 6.dp else 2.dp, CircleShape)
                                            .clip(CircleShape)
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(
                                                        palette.accent,
                                                        palette.accent.copy(alpha = 0.82f)
                                                    )
                                                )
                                            )
                                            .clickable { onToggleVoicePlay(message) }
                                            .testTag("voice_play_button_${message.id}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isPlayingThis) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                            contentDescription = if (isPlayingThis) "توقف" else "پخش پیام صوتی",
                                            tint = palette.onAccent,
                                            modifier = Modifier.size(25.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Surface(
                                        color = trackContainerColor,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(0.8.dp, trackBorderColor),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        VoiceWaveformView(
                                            amplitudes = amps,
                                            progress = progress,
                                            activeColor = palette.accent,
                                            inactiveColor = metaColor.copy(alpha = 0.42f),
                                            onSeek = { frac -> onSeekVoice(message, frac) },
                                            showPlayheadThumb = isActiveMessage,
                                            isPlaying = isPlayingThis,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(34.dp)
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                                .testTag("voice_waveform_${message.id}")
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            if (isPlayingThis) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(7.dp)
                                                        .clip(CircleShape)
                                                        .background(palette.accent)
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Filled.GraphicEq,
                                                    contentDescription = null,
                                                    tint = palette.accent,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                            val durationLabel = if (isActiveMessage && (isPlayingThis || progress > 0f)) {
                                                "${ChatRepository.formatDuration(playbackState.currentSeconds)} / ${ChatRepository.formatDuration(message.durationSec)}"
                                            } else {
                                                "${ChatRepository.formatDuration(message.durationSec)} • پیام صوتی"
                                            }
                                            Text(
                                                text = durationLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                                color = if (isPlayingThis) textColor else metaColor,
                                                maxLines = 1
                                            )
                                        }

                                        if (isActiveMessage || playbackState.speedMultiplier != 1f) {
                                            Surface(
                                                color = palette.accent.copy(alpha = 0.18f),
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(0.7.dp, palette.accent.copy(alpha = 0.45f)),
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .clickable(onClick = onCycleVoiceSpeed)
                                                    .testTag("voice_speed_button_${message.id}")
                                            ) {
                                                Text(
                                                    text = speedLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = palette.accent,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        MessageType.FILE -> {
                            val ext = message.fileName?.substringAfterLast('.', "")?.lowercase().orEmpty()
                            val (badgeColor, badgeIcon) = fileBadgeStyle(ext, palette.accent)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.widthIn(min = 210.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                        .background(badgeColor),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (badgeIcon != null) {
                                        Icon(
                                            imageVector = badgeIcon,
                                            contentDescription = ext.uppercase(),
                                            tint = Color.White,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    } else {
                                        Text(
                                            text = ext.uppercase().take(4).ifBlank { "FILE" },
                                            color = palette.onAccent,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = message.fileName ?: "فایل",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = textColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${ChatRepository.formatFileSize(message.fileSizeBytes)} • ${ext.uppercase().ifBlank { "FILE" }}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = metaColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Filled.Description,
                                    contentDescription = null,
                                    tint = metaColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        MessageType.POLL -> {
                            val poll = remember(message.pollJson) { decodePoll(message.pollJson) }
                            if (poll != null) {
                                val totalVotes = poll.options.sumOf { it.votes }
                                Column(
                                    modifier = Modifier
                                        .widthIn(min = 230.dp)
                                        .padding(vertical = 2.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = poll.question,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = textColor
                                    )
                                    Text(
                                        text = if (poll.allowMultiple) "نظرسنجی چندگزینه‌ای" else "نظرسنجی تک‌گزینه‌ای",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = metaColor
                                    )
                                    poll.options.forEachIndexed { idx, opt ->
                                        val isSelected = poll.mySelectedIndices.contains(idx)
                                        val pct = if (totalVotes > 0) (opt.votes * 100f / totalVotes).roundToInt() else 0
                                        val ratio = if (totalVotes > 0) (opt.votes.toFloat() / totalVotes.toFloat()).coerceIn(0f, 1f) else 0f
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    if (isSelected) palette.accent.copy(alpha = 0.14f)
                                                    else metaColor.copy(alpha = 0.08f)
                                                )
                                                .clickable { onVotePoll(message, idx) }
                                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = if (isSelected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                                                    contentDescription = null,
                                                    tint = if (isSelected) palette.accent else metaColor,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = opt.text,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                    color = textColor,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (totalVotes > 0) {
                                                    Text(
                                                        text = "$pct%",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isSelected) palette.accent else metaColor
                                                    )
                                                }
                                            }
                                            if (totalVotes > 0) {
                                                Spacer(modifier = Modifier.height(4.dp))
                                                LinearProgressIndicator(
                                                    progress = { ratio },
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(4.dp)
                                                        .clip(RoundedCornerShape(2.dp)),
                                                    color = if (isSelected) palette.accent else metaColor.copy(alpha = 0.65f),
                                                    trackColor = metaColor.copy(alpha = 0.18f)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = if (totalVotes == 0) "هنوز رایی ثبت نشده" else "$totalVotes رای",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = metaColor
                                    )
                                }
                            } else {
                                Text(text = "📊 ${message.content}", color = textColor)
                            }
                        }

                        MessageType.PLUGIN_CARD -> {
                            val card = remember(message.pluginCardJson) { decodePluginCard(message.pluginCardJson) }
                            if (card != null) {
                                PluginCardBubbleContent(
                                    card = card,
                                    isPluginInstalled = card.pluginId in installedPluginIds,
                                    textColor = textColor,
                                    metaColor = metaColor,
                                    onActionClick = onPluginCardAction
                                )
                            } else {
                                Text(
                                    text = "🧩 ${message.content.ifBlank { "کارت افزونه" }}",
                                    color = textColor,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }

                        MessageType.CALL_EVENT -> Unit
                    }

                    if (transferProgress != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { transferProgress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = palette.accent
                        )
                    }

                    Spacer(modifier = Modifier.height(3.dp))
                    Row(
                        modifier = Modifier.align(Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isChannel && !message.authorSignature.isNullOrBlank()) {
                            Text(
                                text = message.authorSignature,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = metaColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                        if (isChannel) {
                            Icon(
                                imageVector = Icons.Filled.Visibility,
                                contentDescription = "بازدید",
                                tint = metaColor,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = message.viewCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = metaColor,
                                maxLines = 1
                            )
                        }
                        if (message.isSilent) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsOff,
                                contentDescription = "ارسال بی‌صدا",
                                tint = metaColor,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                        if (message.isPinned) {
                            Icon(
                                imageVector = Icons.Filled.PushPin,
                                contentDescription = "پین شده",
                                tint = metaColor,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                        if (message.isEdited) {
                            Text(
                                text = "ویرایش شده",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = metaColor,
                                maxLines = 1
                            )
                        }
                        Text(
                            text = formatTimeShort(message.timestamp),
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = metaColor,
                            maxLines = 1
                        )
                        if (isOutgoing) {
                            MessageStatusTicks(status = message.status, tint = metaColor)
                        }
                    }
                }
            }

            val reactions = remember(message.reactionsCsv) {
                ChatRepository.parseReactions(message.reactionsCsv)
            }
            if (reactions.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.padding(top = 3.dp, start = 4.dp, end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    reactions.forEach { (emoji, count) ->
                        val selected = message.myReaction == emoji
                        Surface(
                            color = if (selected) palette.accent.copy(alpha = 0.22f) else palette.incomingBubble.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .border(
                                    width = if (selected) 1.dp else 0.5.dp,
                                    color = if (selected) palette.accent else Color.Gray.copy(alpha = 0.25f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onToggleReaction(message, emoji) }
                        ) {
                            Text(
                                text = if (count > 1) "$emoji $count" else emoji,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}


