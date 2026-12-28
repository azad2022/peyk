package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.MessageEntity
import com.example.data.local.MessageType
import com.example.data.repository.ChatRepository

@Composable
internal fun PendingFileDownloadCard(
    message: MessageEntity,
    isDownloading: Boolean,
    textColor: Color,
    metaColor: Color,
    accentColor: Color,
    onAccentColor: Color,
    onApprove: () -> Unit,
    onDecline: () -> Unit
) {
    val (typeTitle, typeIcon) = when (message.type) {
        MessageType.IMAGE -> "تصویر در انتظار تایید" to Icons.Filled.Image
        MessageType.VIDEO -> "ویدیو در انتظار تایید" to Icons.Filled.Videocam
        MessageType.VOICE -> "پیام صوتی در انتظار تایید" to Icons.Filled.Mic
        else -> "فایل در انتظار تایید" to Icons.Filled.Description
    }
    Column(
        modifier = Modifier
            .widthIn(min = 225.dp)
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                if (isDownloading) {
                    CircularProgressIndicator(
                        color = accentColor,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(22.dp)
                    )
                } else {
                    Icon(
                        imageVector = typeIcon,
                        contentDescription = typeTitle,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = message.fileName ?: typeTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isDownloading) {
                        "در حال دریافت و ذخیره..."
                    } else {
                        "$typeTitle • ${ChatRepository.formatFileSize(message.fileSizeBytes)}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = metaColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (message.content.isNotBlank()) {
            Text(
                text = message.content,
                style = MaterialTheme.typography.bodySmall,
                color = textColor
            )
        }
        if (!isDownloading) {
            Text(
                text = "برای امنیت حافظه، دریافت این فایل نیاز به تایید شما دارد.",
                style = MaterialTheme.typography.labelSmall,
                color = metaColor
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onApprove,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = onAccentColor
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("approve_download_${message.id}")
                ) {
                    Icon(Icons.Filled.DownloadForOffline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "دانلود و ذخیره",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onDecline,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("decline_download_${message.id}")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("لغو", fontSize = 12.sp, maxLines = 1)
                }
            }
        }
    }
}

internal fun fileBadgeStyle(ext: String, defaultAccent: Color): Pair<Color, ImageVector?> = when (ext) {
    "peykgame" -> Color(0xFF0EA5E9) to Icons.Filled.SportsEsports
    "peykbot" -> Color(0xFF8B5CF6) to Icons.Filled.SmartToy
    "apk" -> Color(0xFF3DDC84) to Icons.Filled.Android
    "zip", "rar", "7z", "tar", "gz" -> Color(0xFFF39C12) to Icons.Filled.FolderZip
    "pdf" -> Color(0xFFE74C3C) to Icons.Filled.PictureAsPdf
    "mp3", "m4a", "wav", "ogg", "flac" -> Color(0xFFE67E22) to Icons.Filled.AudioFile
    else -> defaultAccent to null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageActionsBottomSheet(
    message: MessageEntity,
    isOutgoing: Boolean,
    onDismiss: () -> Unit,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onForward: () -> Unit = {},
    onCopy: () -> Unit,
    onPin: () -> Unit,
    onEdit: () -> Unit,
    onShareFile: () -> Unit,
    onDelete: () -> Unit
) {
    val quickEmojis = listOf("❤️", "👍", "😂", "😮", "😢", "🔥", "🙏")
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    quickEmojis.forEach { emoji ->
                        val isMine = message.myReaction == emoji
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(CircleShape)
                                .background(if (isMine) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
                                .clickable {
                                    onReact(emoji)
                                    onDismiss()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = emoji, fontSize = 21.sp)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            ActionSheetRow(icon = Icons.AutoMirrored.Filled.Reply, label = "پاسخ (Reply)") {
                onReply(); onDismiss()
            }
            ActionSheetRow(icon = Icons.AutoMirrored.Filled.Forward, label = "هدایت به چت دیگر (Forward)") {
                onForward(); onDismiss()
            }
            if (message.content.isNotBlank()) {
                ActionSheetRow(icon = Icons.Filled.ContentCopy, label = "کپی متن") {
                    onCopy(); onDismiss()
                }
            }
            ActionSheetRow(
                icon = Icons.Filled.PushPin,
                label = if (message.isPinned) "برداشتن پین" else "پین کردن در چت"
            ) {
                onPin(); onDismiss()
            }
            if (isOutgoing && message.type == MessageType.TEXT) {
                ActionSheetRow(icon = Icons.Filled.Edit, label = "ویرایش پیام") {
                    onEdit(); onDismiss()
                }
            }
            if (!message.filePath.isNullOrBlank()) {
                ActionSheetRow(icon = Icons.Filled.Share, label = "اشتراک‌گذاری / ذخیره فایل") {
                    onShareFile(); onDismiss()
                }
            }
            ActionSheetRow(
                icon = Icons.Filled.Delete,
                label = "حذف پیام",
                tint = MaterialTheme.colorScheme.error
            ) {
                onDelete(); onDismiss()
            }
        }
    }
}

@Composable
internal fun ActionSheetRow(
    icon: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

