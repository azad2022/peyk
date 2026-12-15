package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.prefs.VideoCallQuality
import com.example.data.repository.ChatRepository
import com.example.data.repository.PeykStorageStats
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen

internal enum class SlicePosition {
    SINGLE,
    TOP,
    MIDDLE,
    BOTTOM
}

@Composable
internal fun SettingsSliceBox(
    position: SlicePosition,
    showBottomDivider: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.58f)
    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .drawWithCache {
                val radiusPx = 22.dp.toPx()
                val strokePx = 1.dp.toPx()
                val halfStroke = strokePx / 2f
                val dividerPx = 0.8.dp.toPx()
                val dividerInsetPx = 16.dp.toPx()
                val w = size.width
                val h = size.height
                val r = radiusPx.coerceAtMost(minOf(w, h) / 2f)

                val fillPath = when (position) {
                    SlicePosition.SINGLE -> Path().apply {
                        addRoundRect(
                            androidx.compose.ui.geometry.RoundRect(
                                left = 0f,
                                top = 0f,
                                right = w,
                                bottom = h,
                                radiusX = r,
                                radiusY = r
                            )
                        )
                    }
                    SlicePosition.TOP -> Path().apply {
                        moveTo(0f, r)
                        arcTo(Rect(0f, 0f, 2f * r, 2f * r), 180f, 90f, false)
                        lineTo(w - r, 0f)
                        arcTo(Rect(w - 2f * r, 0f, w, 2f * r), 270f, 90f, false)
                        lineTo(w, h)
                        lineTo(0f, h)
                        close()
                    }
                    SlicePosition.MIDDLE -> null
                    SlicePosition.BOTTOM -> Path().apply {
                        moveTo(0f, 0f)
                        lineTo(w, 0f)
                        lineTo(w, h - r)
                        arcTo(Rect(w - 2f * r, h - 2f * r, w, h), 0f, 90f, false)
                        lineTo(r, h)
                        arcTo(Rect(0f, h - 2f * r, 2f * r, h), 90f, 90f, false)
                        close()
                    }
                }

                val strokePath = when (position) {
                    SlicePosition.SINGLE -> Path().apply {
                        addRoundRect(
                            androidx.compose.ui.geometry.RoundRect(
                                left = halfStroke,
                                top = halfStroke,
                                right = w - halfStroke,
                                bottom = h - halfStroke,
                                radiusX = (r - halfStroke).coerceAtLeast(0f),
                                radiusY = (r - halfStroke).coerceAtLeast(0f)
                            )
                        )
                    }
                    SlicePosition.TOP -> Path().apply {
                        val sr = (r - halfStroke).coerceAtLeast(0f)
                        moveTo(halfStroke, h)
                        lineTo(halfStroke, r)
                        arcTo(Rect(halfStroke, halfStroke, halfStroke + 2f * sr, halfStroke + 2f * sr), 180f, 90f, false)
                        lineTo(w - r, halfStroke)
                        arcTo(Rect(w - halfStroke - 2f * sr, halfStroke, w - halfStroke, halfStroke + 2f * sr), 270f, 90f, false)
                        lineTo(w - halfStroke, h)
                    }
                    SlicePosition.MIDDLE -> null
                    SlicePosition.BOTTOM -> Path().apply {
                        val sr = (r - halfStroke).coerceAtLeast(0f)
                        moveTo(w - halfStroke, 0f)
                        lineTo(w - halfStroke, h - r)
                        arcTo(Rect(w - halfStroke - 2f * sr, h - halfStroke - 2f * sr, w - halfStroke, h - halfStroke), 0f, 90f, false)
                        lineTo(r, h - halfStroke)
                        arcTo(Rect(halfStroke, h - halfStroke - 2f * sr, halfStroke + 2f * sr, h - halfStroke), 90f, 90f, false)
                        lineTo(halfStroke, 0f)
                    }
                }

                val borderStroke = Stroke(width = strokePx)
                onDrawBehind {
                    if (fillPath != null) {
                        drawPath(fillPath, color = containerColor)
                    } else {
                        drawRect(color = containerColor)
                    }

                    if (strokePath != null) {
                        drawPath(strokePath, color = borderColor, style = borderStroke)
                    } else {
                        drawLine(
                            color = borderColor,
                            start = Offset(halfStroke, 0f),
                            end = Offset(halfStroke, h),
                            strokeWidth = strokePx
                        )
                        drawLine(
                            color = borderColor,
                            start = Offset(w - halfStroke, 0f),
                            end = Offset(w - halfStroke, h),
                            strokeWidth = strokePx
                        )
                    }

                    if (showBottomDivider) {
                        val y = h - dividerPx / 2f
                        drawLine(
                            color = dividerColor,
                            start = Offset(dividerInsetPx, y),
                            end = Offset(w - dividerInsetPx, y),
                            strokeWidth = dividerPx
                        )
                    }
                }
            }
            .padding(horizontal = 16.dp),
        content = content
    )
}

@Composable
internal fun SettingsSectionHeaderSlice(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color
) {
    SettingsSliceBox(position = SlicePosition.TOP) {
        Spacer(modifier = Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(21.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
internal fun VisualSkinChoiceCard(
    title: String,
    subtitle: String,
    primarySwatch: Color,
    accentSwatch: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalChatPalette.current
    val shape = RoundedCornerShape(16.dp)
    val bgColor = if (selected) {
        palette.accent.copy(alpha = if (palette.isDark) 0.18f else 0.10f)
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val borderWidth = if (selected) 1.6.dp else 0.8.dp
    val borderColor = if (selected) palette.accent else MaterialTheme.colorScheme.outlineVariant

    Column(
        modifier = modifier
            .clip(shape)
            .background(bgColor, shape)
            .border(borderWidth, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(primarySwatch)
            )
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(accentSwatch)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = if (selected) palette.accent else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun DarkModeChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalChatPalette.current
    val shape = RoundedCornerShape(14.dp)
    val bgColor = if (selected) palette.accent else MaterialTheme.colorScheme.surfaceContainer
    val fgColor = if (selected) palette.onAccent else MaterialTheme.colorScheme.onSurface

    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(bgColor, shape)
            .then(
                if (selected) Modifier
                else Modifier.border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = fgColor, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            color = fgColor,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun VideoQualityOptionRow(
    quality: VideoCallQuality,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalChatPalette.current
    val shape = RoundedCornerShape(14.dp)
    val bgColor = if (selected) {
        palette.accent.copy(alpha = if (palette.isDark) 0.20f else 0.12f)
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val borderColor = if (selected) palette.accent else MaterialTheme.colorScheme.outlineVariant

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(bgColor, shape)
            .border(if (selected) 1.5.dp else 0.8.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .border(
                    width = 2.dp,
                    color = if (selected) palette.accent else MaterialTheme.colorScheme.outline,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(palette.accent, CircleShape)
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = quality.label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) palette.accent else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = quality.description,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    val palette = LocalChatPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(21.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onAccent,
                checkedTrackColor = palette.accent
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
internal fun SettingsSwitchActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    statusChip: String?,
    checked: Boolean,
    onRowClick: () -> Unit,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalChatPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onRowClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (checked) OnlineGreen else palette.accent,
            modifier = Modifier.size(21.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!statusChip.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .background(OnlineGreen.copy(alpha = 0.16f), RoundedCornerShape(50))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = statusChip,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (palette.isDark) OnlineGreen else Color(0xFF0F8A47),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onAccent,
                checkedTrackColor = palette.accent
            )
        )
    }
}

@Composable
internal fun StorageBreakdownSummary(
    stats: PeykStorageStats,
    isBusy: Boolean,
    isRefreshing: Boolean,
    accentColor: Color
) {
    val total = stats.totalBytes.coerceAtLeast(1L)
    val mediaColor = Color(0xFF0EA5E9)
    val gamesColor = Color(0xFF8B5CF6)
    val cacheColor = Color(0xFFF59E0B)
    val dbColor = Color(0xFF10B981)

    if (isBusy || isRefreshing) {
        LinearProgressIndicator(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp)),
            color = accentColor
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "حجم کل استفاده‌شده توسط پیک",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = ChatRepository.formatFileSize(stats.totalBytes),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.ExtraBold,
            color = accentColor
        )
    }

    Spacer(modifier = Modifier.height(10.dp))

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(12.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        val mediaFrac = stats.mediaBytes.toFloat() / total.toFloat()
        val gamesFrac = stats.gamesBytes.toFloat() / total.toFloat()
        val cacheFrac = stats.cacheBytes.toFloat() / total.toFloat()
        val dbFrac = stats.databaseBytes.toFloat() / total.toFloat()
        if (mediaFrac > 0.01f) Box(modifier = Modifier.weight(mediaFrac).height(12.dp).background(mediaColor))
        if (gamesFrac > 0.01f) Box(modifier = Modifier.weight(gamesFrac).height(12.dp).background(gamesColor))
        if (cacheFrac > 0.01f) Box(modifier = Modifier.weight(cacheFrac).height(12.dp).background(cacheColor))
        if (dbFrac > 0.01f) Box(modifier = Modifier.weight(dbFrac).height(12.dp).background(dbColor))
    }

    Spacer(modifier = Modifier.height(12.dp))

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        StorageLegendRow("فایل‌ها و رسانه‌های چت", ChatRepository.formatFileSize(stats.mediaBytes), mediaColor)
        StorageLegendRow("بازی‌های نصب‌شده (.peykgame)", ChatRepository.formatFileSize(stats.gamesBytes), gamesColor)
        StorageLegendRow("حافظه کش موقت", ChatRepository.formatFileSize(stats.cacheBytes), cacheColor)
        StorageLegendRow("پایگاه داده پیام‌ها و تماس‌ها", ChatRepository.formatFileSize(stats.databaseBytes), dbColor)
    }
    Spacer(modifier = Modifier.height(12.dp))
}

@Composable
private fun StorageLegendRow(label: String, sizeLabel: String, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(color, CircleShape)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = sizeLabel,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
internal fun PrivacySummaryBullet(
    title: String,
    description: String,
    accentColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(6.dp)
                .background(accentColor, CircleShape)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp
            )
        }
    }
}
