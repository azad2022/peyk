package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.MessageEntity
import com.example.data.repository.ChatRepository
import com.example.ui.components.VoiceWaveformView
import com.example.ui.spotlight.SpotlightTourState
import com.example.ui.spotlight.spotlightTarget
import com.example.ui.theme.CallRejectRed
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.ReplyAccentBlue
import com.example.ui.viewmodel.ChatUiState

@Composable
internal fun ChatReplyEditBanner(
    previewReply: MessageEntity?,
    previewEdit: MessageEntity?,
    onCancel: () -> Unit
) {
    val palette = LocalChatPalette.current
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
                IconButton(onClick = onCancel) {
                    Icon(Icons.Filled.Close, contentDescription = "لغو")
                }
            }
        }
    }
}

@Composable
internal fun ChatStatusBanners(
    uiState: ChatUiState,
    onDisableSilentMode: () -> Unit
) {
    val palette = LocalChatPalette.current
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
                .clickable(onClick = onDisableSilentMode)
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
}

@Composable
internal fun ChatBotCommandsBar(
    uiState: ChatUiState,
    composeText: String,
    onSelectCommand: (String) -> Unit
) {
    val palette = LocalChatPalette.current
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
                            .clickable { onSelectCommand("/${cmd.command} ") }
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
}

@Composable
internal fun ChatComposerBar(
    uiState: ChatUiState,
    composeText: String,
    showEmojiPanel: Boolean,
    spotlightState: SpotlightTourState,
    onComposeTextChange: (String) -> Unit,
    onToggleEmoji: () -> Unit,
    onOpenAttach: () -> Unit,
    onToggleRoomMuted: () -> Unit,
    onCancelVoiceRecording: () -> Unit,
    onSendVoiceRecording: () -> Unit,
    onStartVoiceRecording: () -> Unit,
    onSendText: () -> Unit
) {
    val palette = LocalChatPalette.current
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
                        .clickable(onClick = onToggleRoomMuted)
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
                        onClick = onCancelVoiceRecording,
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
                            .clickable(onClick = onSendVoiceRecording)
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
                                onClick = onToggleEmoji,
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
                                    onValueChange = onComposeTextChange,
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
                                onClick = onOpenAttach,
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
                                .clickable(onClick = onStartVoiceRecording)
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
                                .clickable(onClick = onSendText)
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
}
