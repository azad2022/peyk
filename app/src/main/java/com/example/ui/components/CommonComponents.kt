package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Poll
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.ChatType
import com.example.data.local.MessageStatus
import com.example.data.local.PeerChatEntity
import com.example.data.local.PeykDatabase
import com.example.data.repository.ChatRepository
import com.example.p2p.CallSignalingEvent
import com.example.p2p.P2pPacket
import com.example.ui.theme.AvatarPalette
import com.example.ui.theme.CallAcceptGreen
import com.example.ui.theme.CallRejectRed
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.TickReadBlue
import com.example.ui.viewmodel.CallStage
import com.example.ui.viewmodel.CallUiState
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun PeerAvatar(
    name: String,
    colorIndex: Int,
    avatarPath: String? = null,
    isSavedMessages: Boolean = false,
    useAppIconFallback: Boolean = false,
    isOnline: Boolean = false,
    size: Dp = 50.dp,
    modifier: Modifier = Modifier
) {
    val palette = LocalChatPalette.current
    val context = LocalContext.current
    val baseColor = if (isSavedMessages) {
        palette.accent
    } else {
        AvatarPalette[colorIndex.mod(AvatarPalette.size)]
    }
    val avatarGradient = remember(baseColor) {
        Brush.linearGradient(
            listOf(baseColor.copy(alpha = 0.85f), baseColor)
        )
    }
    val avatarMeta = remember(isSavedMessages, avatarPath) {
        if (!isSavedMessages && !avatarPath.isNullOrBlank()) {
            File(avatarPath).takeIf { it.exists() }?.let { it to it.lastModified() }
        } else {
            null
        }
    }
    Box(modifier = modifier.size(size)) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(avatarGradient),
            contentAlignment = Alignment.Center
        ) {
            if (isSavedMessages) {
                Icon(
                    imageVector = Icons.Filled.Bookmark,
                    contentDescription = "پیام‌های ذخیره شده",
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.48f)
                )
            } else if (avatarMeta != null) {
                val (avatarFile, lastMod) = avatarMeta
                val imageModel = remember(avatarFile.absolutePath, lastMod) {
                    ImageRequest.Builder(context)
                        .data(avatarFile)
                        .scale(coil.size.Scale.FILL)
                        .crossfade(true)
                        .build()
                }
                AsyncImage(
                    model = imageModel,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (useAppIconFallback) {
                Image(
                    painter = painterResource(id = R.drawable.peyk_icon_foreground),
                    contentDescription = "آیکن رسمی پیام‌رسان پیک",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.24f
                            scaleY = 1.24f
                        }
                )
            } else {
                val initials = name.trim()
                    .split(" ")
                    .filter { it.isNotBlank() }
                    .take(2)
                    .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                    .joinToString("")
                    .ifEmpty { "P" }
                Text(
                    text = initials,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value * 0.36f).sp
                )
            }
        }
        if (isOnline && !isSavedMessages) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(size * 0.28f)
                    .clip(CircleShape)
                    .background(OnlineGreen)
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
            )
        }
    }
}

@Composable
fun MessageStatusTicks(
    status: MessageStatus,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val icon: ImageVector
    val resolvedTint: Color
    when (status) {
        MessageStatus.SENDING -> {
            icon = Icons.Filled.Schedule
            resolvedTint = tint.copy(alpha = 0.7f)
        }
        MessageStatus.SENT -> {
            icon = Icons.Filled.Check
            resolvedTint = tint
        }
        MessageStatus.DELIVERED -> {
            icon = Icons.Filled.DoneAll
            resolvedTint = tint
        }
        MessageStatus.READ -> {
            icon = Icons.Filled.DoneAll
            resolvedTint = TickReadBlue
        }
        MessageStatus.FAILED -> {
            icon = Icons.Filled.ErrorOutline
            resolvedTint = CallRejectRed
        }
    }
    Icon(
        imageVector = icon,
        contentDescription = status.name,
        tint = resolvedTint,
        modifier = modifier.size(15.dp)
    )
}

@Composable
fun VoiceWaveformView(
    amplitudes: List<Int>,
    progress: Float,
    activeColor: Color,
    inactiveColor: Color,
    onSeek: ((Float) -> Unit)? = null,
    showPlayheadThumb: Boolean = false,
    isPlaying: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val clampedProgress = progress.coerceIn(0f, 1f)
    val bars = remember(amplitudes) { sculptVoiceBars(amplitudes, targetCount = 30) }

    val seekModifier = if (onSeek != null) {
        Modifier
            .pointerInput(onSeek, isRtl) {
                detectTapGestures { offset ->
                    if (size.width > 0) {
                        val raw = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onSeek(if (isRtl) 1f - raw else raw)
                    }
                }
            }
            .pointerInput(onSeek, isRtl) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    if (size.width > 0) {
                        val raw = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onSeek(if (isRtl) 1f - raw else raw)
                    }
                }
            }
    } else {
        Modifier
    }

    Canvas(modifier = modifier.then(seekModifier)) {
        val count = bars.size.coerceAtLeast(1)
        val totalWidth = size.width
        val maxHeight = size.height
        val sidePad = if (showPlayheadThumb) 5.dp.toPx() else 2.dp.toPx()
        val usableWidth = (totalWidth - sidePad * 2f).coerceAtLeast(1f)
        val slotWidth = usableWidth / count
        val barWidth = (slotWidth * 0.46f).coerceIn(2.2.dp.toPx(), 3.2.dp.toPx())
        val corner = CornerRadius(barWidth / 2f, barWidth / 2f)

        for (index in 0 until count) {
            val amp = bars[index]
            val ratio = (amp.coerceIn(14, 100) / 100f)
            val barH = (maxHeight * ratio).coerceIn(4.dp.toPx(), maxHeight)
            val logicalFraction = (index + 0.5f) / count.toFloat()
            val xCenter = if (isRtl) {
                totalWidth - sidePad - (index + 0.5f) * slotWidth
            } else {
                sidePad + (index + 0.5f) * slotWidth
            }
            val x = xCenter - barWidth / 2f
            val y = (maxHeight - barH) / 2f

            val isPlayed = clampedProgress > 0f && logicalFraction <= clampedProgress
            val color = if (isPlayed) activeColor else inactiveColor
            drawRoundRect(
                color = color,
                topLeft = Offset(x, y),
                size = Size(barWidth, barH),
                cornerRadius = corner
            )
        }

        if (showPlayheadThumb && (isPlaying || clampedProgress > 0f)) {
            val thumbX = if (isRtl) {
                totalWidth - sidePad - clampedProgress * usableWidth
            } else {
                sidePad + clampedProgress * usableWidth
            }
            val centerY = maxHeight / 2f
            drawCircle(
                color = activeColor.copy(alpha = 0.24f),
                radius = 7.dp.toPx(),
                center = Offset(thumbX, centerY)
            )
            drawCircle(
                color = activeColor,
                radius = 4.dp.toPx(),
                center = Offset(thumbX, centerY)
            )
        }
    }
}

private fun sculptVoiceBars(raw: List<Int>, targetCount: Int): List<Int> {
    val defaultContour = listOf(
        26, 44, 62, 38, 76, 88, 54, 42, 70, 92,
        64, 48, 82, 58, 36, 68, 94, 72, 46, 80,
        60, 34, 66, 86, 52, 40, 74, 56, 38, 28
    )
    if (raw.isEmpty()) return defaultContour.take(targetCount)

    // Resample cleanly into targetCount bars
    val resampled = (0 until targetCount).map { i ->
        val srcIdx = ((i.toFloat() / (targetCount - 1).coerceAtLeast(1)) * (raw.size - 1))
            .toInt()
            .coerceIn(0, raw.lastIndex)
        raw[srcIdx].coerceIn(10, 100)
    }

    val minVal = resampled.minOrNull() ?: 0
    val maxVal = resampled.maxOrNull() ?: 0
    // Prevent ugly flat brick walls when recordings are clipped at constant max/min amplitude
    if (maxVal - minVal < 12) {
        val avgScale = ((minVal + maxVal) / 200f).coerceIn(0.65f, 1.0f)
        return (0 until targetCount).map { idx ->
            val contour = defaultContour[idx % defaultContour.size]
            (contour * avgScale).toInt().coerceIn(20, 96)
        }
    }

    // Stretch dynamic contrast slightly so speech peaks and quiet gaps read clearly
    val span = (maxVal - minVal).coerceAtLeast(1)
    return resampled.map { v ->
        val normalized = (v - minVal).toFloat() / span.toFloat()
        (18f + normalized * 78f).toInt().coerceIn(18, 96)
    }
}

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
private fun AttachOptionItem(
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

@Composable
fun IncomingCallBanner(
    event: CallSignalingEvent.IncomingInvite?,
    onAccept: (CallSignalingEvent.IncomingInvite) -> Unit,
    onReject: (CallSignalingEvent.IncomingInvite) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = event != null,
        enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.90f, animationSpec = tween(220)),
        exit = fadeOut(tween(170)) + scaleOut(targetScale = 0.92f, animationSpec = tween(170)),
        modifier = modifier.fillMaxSize()
    ) {
        if (event != null) {
            val infinite = rememberInfiniteTransition(label = "ringPulse")
            val pulseScale by infinite.animateFloat(
                initialValue = 1.0f,
                targetValue = 1.24f,
                animationSpec = infiniteRepeatable(tween(850), RepeatMode.Reverse),
                label = "ringScale"
            )
            val badgeAccent = if (event.isVideo) Color(0xFF38BDF8) else CallAcceptGreen

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .pointerInput(event.callId) {
                        detectTapGestures { /* Consume background taps while call modal is shown */ }
                    }
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = Color(0xFF131D29),
                    contentColor = Color.White,
                    shape = RoundedCornerShape(28.dp),
                    shadowElevation = 20.dp,
                    border = BorderStroke(1.5.dp, badgeAccent.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 356.dp)
                        .testTag("incoming_call_dialog")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            color = badgeAccent.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, badgeAccent.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (event.isVideo) Icons.Filled.Videocam else Icons.Filled.Call,
                                    contentDescription = null,
                                    tint = badgeAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (event.isVideo) "تماس تصویری ورودی" else "تماس صوتی ورودی",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = badgeAccent,
                                    maxLines = 1
                                )
                            }
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(vertical = 6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(98.dp)
                                    .graphicsLayer {
                                        scaleX = pulseScale
                                        scaleY = pulseScale
                                    }
                                    .clip(CircleShape)
                                    .background(badgeAccent.copy(alpha = 0.16f))
                            )
                            PeerAvatar(
                                name = event.peerName,
                                colorIndex = event.peerId.hashCode(),
                                isOnline = true,
                                size = 82.dp
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = event.peerName,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "در حال زنگ خوردن از طریق Wi-Fi Direct",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFB8C7D4),
                                textAlign = TextAlign.Center
                            )
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Button(
                                onClick = { onReject(event) },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CallRejectRed,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 52.dp)
                                    .testTag("incoming_call_reject")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CallEnd,
                                    contentDescription = "رد تماس",
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("رد تماس", fontWeight = FontWeight.Bold, maxLines = 1)
                            }

                            Button(
                                onClick = { onAccept(event) },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CallAcceptGreen,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 52.dp)
                                    .testTag("incoming_call_accept")
                            ) {
                                Icon(
                                    imageVector = if (event.isVideo) Icons.Filled.Videocam else Icons.Filled.Call,
                                    contentDescription = "پاسخ به تماس",
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("پاسخ", fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun IncomingGameBanner(
    invite: P2pPacket.GameInvite?,
    onAccept: (P2pPacket.GameInvite) -> Unit,
    onReject: (P2pPacket.GameInvite) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = invite != null,
        enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.90f, animationSpec = tween(220)),
        exit = fadeOut(tween(170)) + scaleOut(targetScale = 0.92f, animationSpec = tween(170)),
        modifier = modifier.fillMaxSize()
    ) {
        if (invite != null) {
            val infinite = rememberInfiniteTransition(label = "gameInvitePulse")
            val haloScale by infinite.animateFloat(
                initialValue = 1.0f,
                targetValue = 1.18f,
                animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
                label = "gameHaloScale"
            )
            val accent = Color(0xFF38BDF8)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .pointerInput(invite.sessionId) {
                        detectTapGestures { /* Consume background taps while invite modal is shown */ }
                    }
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = Color(0xFF132032),
                    contentColor = Color.White,
                    shape = RoundedCornerShape(28.dp),
                    shadowElevation = 20.dp,
                    border = BorderStroke(1.5.dp, accent.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 356.dp)
                        .testTag("incoming_game_dialog")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            color = accent.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SportsEsports,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "دعوت به بازی آنلاین محلی",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = accent,
                                    maxLines = 1
                                )
                            }
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(92.dp)
                                    .graphicsLayer {
                                        scaleX = haloScale
                                        scaleY = haloScale
                                    }
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.16f))
                            )
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            listOf(Color(0xFF0284C7), Color(0xFF0EA5E9))
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SportsEsports,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = invite.gameTitle,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "دعوت از طرف ${invite.hostName} • اتصال مستقیم Wi-Fi Direct",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFB8C7D4),
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Button(
                                onClick = { onReject(invite) },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CallRejectRed,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 52.dp)
                                    .testTag("incoming_game_reject")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "رد دعوت بازی",
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("رد دعوت", fontWeight = FontWeight.Bold, maxLines = 1)
                            }

                            Button(
                                onClick = { onAccept(invite) },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CallAcceptGreen,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 52.dp)
                                    .testTag("incoming_game_accept")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "شروع بازی",
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("شروع بازی", fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ActiveCallMiniBar(
    callState: CallUiState?,
    onRestore: () -> Unit,
    onToggleMute: () -> Unit,
    onEndCall: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = callState != null && callState.stage != CallStage.ENDED,
        enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.94f, animationSpec = tween(180)),
        exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.94f, animationSpec = tween(160)),
        modifier = modifier
    ) {
        if (callState != null && callState.stage != CallStage.ENDED) {
            val accent = if (callState.stage == CallStage.CONNECTED) {
                Color(0xFF10B981)
            } else {
                Color(0xFF0EA5E9)
            }
            Surface(
                color = Color(0xFF0F2924),
                contentColor = Color.White,
                shape = RoundedCornerShape(18.dp),
                shadowElevation = 10.dp,
                border = BorderStroke(1.2.dp, accent.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onRestore)
                    .testTag("active_call_mini_bar")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (callState.isVideo) Icons.Filled.Videocam else Icons.Filled.Call,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = callState.peerName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val subtitle = when (callState.stage) {
                            CallStage.CONNECTED -> {
                                val kind = if (callState.isVideo) "تماس تصویری" else "تماس صوتی"
                                "$kind • ${ChatRepository.formatDuration(callState.elapsedSeconds)} • لمس برای بازگشت"
                            }
                            else -> "در حال برقراری تماس • لمس برای بازگشت"
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFA7F3D0),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onToggleMute,
                        modifier = Modifier.testTag("mini_call_mute_button")
                    ) {
                        Icon(
                            imageVector = if (callState.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                            contentDescription = if (callState.isMuted) "فعال کردن میکروفون" else "بی‌صدا کردن میکروفون",
                            tint = if (callState.isMuted) Color(0xFFFBBF24) else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onEndCall,
                        modifier = Modifier.testTag("mini_call_end_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(CallRejectRed),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CallEnd,
                                contentDescription = "قطع تماس",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

fun formatTimeShort(timestamp: Long): String {
    val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
    return sdf.format(Date(timestamp))
}

fun formatDateHeader(timestamp: Long): String {
    val cal = Calendar.getInstance()
    val todayDay = cal.get(Calendar.DAY_OF_YEAR)
    val todayYear = cal.get(Calendar.YEAR)
    cal.timeInMillis = timestamp
    val msgDay = cal.get(Calendar.DAY_OF_YEAR)
    val msgYear = cal.get(Calendar.YEAR)

    return when {
        todayYear == msgYear && todayDay == msgDay -> "امروز"
        todayYear == msgYear && todayDay - msgDay == 1 -> "دیروز"
        else -> SimpleDateFormat("yyyy/MM/dd", Locale.getDefault()).format(Date(timestamp))
    }
}
