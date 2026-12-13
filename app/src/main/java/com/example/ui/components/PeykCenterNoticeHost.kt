package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen

private enum class CenterNoticeTone {
    SUCCESS,
    WARNING,
    ERROR,
    INFO
}

@Composable
fun PeykCenterNoticeHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier
) {
    SnackbarHost(
        hostState = hostState,
        modifier = modifier
            .imePadding()
            .padding(horizontal = 24.dp, vertical = 16.dp)
    ) { data ->
        CenterNoticeCard(data = data)
    }
}

@Composable
private fun CenterNoticeCard(data: SnackbarData) {
    val palette = LocalChatPalette.current
    val message = data.visuals.message
    val actionLabel = data.visuals.actionLabel
    val tone = classifyNoticeTone(message)

    val toneColor: Color
    val toneIcon: ImageVector
    val toneTitle: String
    when (tone) {
        CenterNoticeTone.ERROR -> {
            toneColor = MaterialTheme.colorScheme.error
            toneIcon = Icons.Filled.ErrorOutline
            toneTitle = "خطا"
        }
        CenterNoticeTone.WARNING -> {
            toneColor = if (palette.isDark) Color(0xFFFBBF24) else Color(0xFFB45309)
            toneIcon = Icons.Filled.WarningAmber
            toneTitle = "توجه"
        }
        CenterNoticeTone.SUCCESS -> {
            toneColor = if (palette.isDark) OnlineGreen else Color(0xFF0F8A47)
            toneIcon = Icons.Filled.CheckCircle
            toneTitle = "انجام شد"
        }
        CenterNoticeTone.INFO -> {
            toneColor = palette.accent
            toneIcon = Icons.Filled.Info
            toneTitle = "اطلاع‌رسانی"
        }
    }

    val containerColor = if (palette.isDark) {
        MaterialTheme.colorScheme.surfaceContainerHighest
    } else {
        MaterialTheme.colorScheme.surface
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 14.dp,
        border = BorderStroke(1.2.dp, toneColor.copy(alpha = if (palette.isDark) 0.55f else 0.42f)),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(min = 240.dp, max = 380.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag("center_notice_banner")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(toneColor.copy(alpha = if (palette.isDark) 0.22f else 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = toneIcon,
                        contentDescription = toneTitle,
                        tint = toneColor,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = toneTitle,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = toneColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    onClick = { data.dismiss() },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("center_notice_dismiss_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "بستن پیام",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            if (!actionLabel.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 6.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = { data.performAction() },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("center_notice_action_button")
                    ) {
                        Text(
                            text = actionLabel,
                            color = palette.accent,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

private fun classifyNoticeTone(message: String): CenterNoticeTone {
    val normalized = message.trim()
    return when {
        normalized.contains("خطا") ||
            normalized.contains("ناموفق") ||
            normalized.contains("یافت نشد") ||
            normalized.contains("پیدا نشد") ||
            normalized.contains("نشد") ||
            normalized.contains("نامعتبر") ||
            normalized.contains("غیرمجاز") -> CenterNoticeTone.ERROR

        normalized.contains("هشدار") ||
            normalized.contains("صبر کنید") ||
            normalized.contains("آهسته") ||
            normalized.contains("متصل نیست") ||
            normalized.contains("کوتاه بود") ||
            normalized.contains("دسترس نیست") ||
            normalized.contains("داده نشد") ||
            normalized.contains("نصب نیست") ||
            normalized.contains("ابتدا ") -> CenterNoticeTone.WARNING

        normalized.contains("نصب شد") ||
            normalized.contains("کپی شد") ||
            normalized.contains("ارسال شد") ||
            normalized.contains("هدایت شد") ||
            normalized.contains("ذخیره") ||
            normalized.contains("فعال شد") ||
            normalized.contains("غیرفعال شد") ||
            normalized.contains("اعمال شد") ||
            normalized.contains("پاکسازی شد") ||
            normalized.contains("پاک شد") ||
            normalized.contains("بازنشانی") ||
            normalized.contains("آماده اجراست") ||
            normalized.contains("حذف شد") -> CenterNoticeTone.SUCCESS

        else -> CenterNoticeTone.INFO
    }
}
