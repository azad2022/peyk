package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.MessageStatus
import com.example.ui.theme.AvatarPalette
import com.example.ui.theme.CallRejectRed
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.TickReadBlue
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


private val timeShortFormatter = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue(): SimpleDateFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
}

private val dateHeaderFormatter = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyy/MM/dd", Locale.getDefault())
}

private val reusableCalendar = object : ThreadLocal<Calendar>() {
    override fun initialValue(): Calendar = Calendar.getInstance()
}

fun formatTimeShort(timestamp: Long): String {
    val sdf = timeShortFormatter.get() ?: SimpleDateFormat("HH:mm", Locale.getDefault())
    return sdf.format(Date(timestamp))
}

fun formatDateHeader(timestamp: Long): String {
    val cal = reusableCalendar.get() ?: Calendar.getInstance()
    cal.timeInMillis = System.currentTimeMillis()
    val todayDay = cal.get(Calendar.DAY_OF_YEAR)
    val todayYear = cal.get(Calendar.YEAR)
    cal.timeInMillis = timestamp
    val msgDay = cal.get(Calendar.DAY_OF_YEAR)
    val msgYear = cal.get(Calendar.YEAR)

    return when {
        todayYear == msgYear && todayDay == msgDay -> "امروز"
        todayYear == msgYear && todayDay - msgDay == 1 -> "دیروز"
        else -> {
            val sdf = dateHeaderFormatter.get() ?: SimpleDateFormat("yyyy/MM/dd", Locale.getDefault())
            sdf.format(Date(timestamp))
        }
    }
}

