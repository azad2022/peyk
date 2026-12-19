package com.example.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Poll
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.example.data.local.ChatType
import com.example.data.local.PeerChatEntity
import com.example.data.local.PeykDatabase
import com.example.ui.theme.LocalChatPalette

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmojiPickerPanel(
    onEmojiSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val emojis = listOf(
        "😀", "😂", "🥰", "😍", "😘", "😎", "🤩", "🤔",
        "😭", "😡", "👍", "👎", "👏", "🙏", "❤️", "💔",
        "🔥", "✨", "🎉", "💯", "👌", "🤝", "🫶", "🚀",
        "📷", "🎤", "📹", "📁", "☕", "🌙", "⭐", "✅"
    )
    Surface(
        color = LocalChatPalette.current.inputBarContainer,
        tonalElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            emojis.forEach { emoji ->
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { onEmojiSelected(emoji) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = emoji, fontSize = 24.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AttachmentBottomSheet(
    onDismiss: () -> Unit,
    onPickGallery: () -> Unit,
    onPickFile: () -> Unit,
    onPickZip: () -> Unit = onPickFile,
    onPickApk: () -> Unit = onPickFile,
    onOpenCamera: () -> Unit,
    onCaptureVideo: () -> Unit,
    onPickAudio: () -> Unit,
    showPollOption: Boolean = false,
    onCreatePoll: () -> Unit = {}
) {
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
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "ارسال فایل و رسانه",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                maxItemsInEachRow = 4,
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AttachOptionItem(
                    label = "گالری",
                    icon = Icons.Filled.PhotoLibrary,
                    tint = Color(0xFF3498DB),
                    testTag = "attach_gallery_button",
                    onClick = { onDismiss(); onPickGallery() }
                )
                AttachOptionItem(
                    label = "دوربین",
                    icon = Icons.Filled.CameraAlt,
                    tint = Color(0xFFE74C3C),
                    testTag = "attach_camera_button",
                    onClick = { onDismiss(); onOpenCamera() }
                )
                AttachOptionItem(
                    label = "ویدیو",
                    icon = Icons.Filled.Videocam,
                    tint = Color(0xFF16A085),
                    testTag = "attach_video_button",
                    onClick = { onDismiss(); onCaptureVideo() }
                )
                AttachOptionItem(
                    label = "موسیقی",
                    icon = Icons.Filled.MusicNote,
                    tint = Color(0xFFE67E22),
                    testTag = "attach_audio_button",
                    onClick = { onDismiss(); onPickAudio() }
                )
                AttachOptionItem(
                    label = "سند / فایل",
                    icon = Icons.Filled.InsertDriveFile,
                    tint = Color(0xFF9B59B6),
                    testTag = "attach_file_button",
                    onClick = { onDismiss(); onPickFile() }
                )
                AttachOptionItem(
                    label = "فایل ZIP",
                    icon = Icons.Filled.FolderZip,
                    tint = Color(0xFFF39C12),
                    testTag = "attach_zip_button",
                    onClick = { onDismiss(); onPickZip() }
                )
                AttachOptionItem(
                    label = "برنامه (APK)",
                    icon = Icons.Filled.Android,
                    tint = Color(0xFF2ECC71),
                    testTag = "attach_apk_button",
                    onClick = { onDismiss(); onPickApk() }
                )
                if (showPollOption) {
                    AttachOptionItem(
                        label = "نظرسنجی",
                        icon = Icons.Filled.Poll,
                        tint = Color(0xFF2980B9),
                        testTag = "attach_poll_button",
                        onClick = { onDismiss(); onCreatePoll() }
                    )
                }
            }
        }
    }
}

@Composable
fun CreatePollDialog(
    onDismiss: () -> Unit,
    onCreatePoll: (question: String, options: List<String>, allowMultiple: Boolean) -> Unit
) {
    var question by remember { mutableStateOf("") }
    val options = remember { mutableStateListOf("", "") }
    var allowMultiple by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        title = { Text("ایجاد نظرسنجی جدید") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it },
                    label = { Text("پرسش نظرسنجی") },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("poll_question_input")
                )
                options.forEachIndexed { index, value ->
                    OutlinedTextField(
                        value = value,
                        onValueChange = { options[index] = it },
                        label = { Text("گزینه ${index + 1}") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (options.size < 6) {
                    TextButton(onClick = { options.add("") }) {
                        Text("+ افزودن گزینه")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "امکان انتخاب چند گزینه",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = allowMultiple,
                        onCheckedChange = { allowMultiple = it }
                    )
                }
            }
        },
        confirmButton = {
            val validOptions = options.map { it.trim() }.filter { it.isNotEmpty() }
            Button(
                enabled = question.trim().isNotEmpty() && validOptions.size >= 2,
                onClick = {
                    onCreatePoll(question.trim(), validOptions, allowMultiple)
                    onDismiss()
                },
                modifier = Modifier.testTag("create_poll_submit")
            ) {
                Text("ارسال نظرسنجی")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("انصراف")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ForwardTargetSheet(
    chats: List<PeerChatEntity>,
    onDismiss: () -> Unit,
    onSelectChat: (PeerChatEntity) -> Unit
) {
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
            Text(
                text = "هدایت پیام به...",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            val postableChats = remember(chats) {
                chats.filter { target ->
                    val isAdminOrOwner = target.myRole == com.example.data.local.MemberRole.OWNER ||
                        target.myRole == com.example.data.local.MemberRole.ADMIN
                    when (target.chatType) {
                        ChatType.CHANNEL -> isAdminOrOwner
                        ChatType.GROUP -> if (target.onlyAdminsCanPost) isAdminOrOwner else true
                        else -> true
                    }
                }
            }
            if (postableChats.isEmpty()) {
                Text(
                    text = "چت یا گروه قابل ارسالی یافت نشد",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp)
                )
            } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(postableChats, key = { it.peerId }) { target ->
                    val isSaved = target.peerId == PeykDatabase.SAVED_MESSAGES_ID
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onSelectChat(target)
                                onDismiss()
                            }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PeerAvatar(
                            name = target.displayName,
                            colorIndex = target.avatarColorIndex,
                            avatarPath = target.avatarPath,
                            isSavedMessages = isSaved,
                            size = 44.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (target.chatType == ChatType.GROUP) {
                                    Icon(
                                        Icons.Filled.Groups,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                } else if (target.chatType == ChatType.CHANNEL) {
                                    Icon(
                                        Icons.Filled.Campaign,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                }
                                Text(
                                    text = target.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val typeSubtitle = when (target.chatType) {
                                ChatType.SAVED_MESSAGES -> "پیام‌های ذخیره شده"
                                ChatType.GROUP -> "گروه (${target.memberCount} عضو)"
                                ChatType.CHANNEL -> "کانال (${target.memberCount} مشترک)"
                                ChatType.DIRECT -> "گفتگوی خصوصی"
                            }
                            Text(
                                text = typeSubtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }
            }
        }
    }
}

@Composable
internal fun AttachOptionItem(
    label: String,
    icon: ImageVector,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(82.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp)
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(tint),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(25.dp)
            )
        }
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}


