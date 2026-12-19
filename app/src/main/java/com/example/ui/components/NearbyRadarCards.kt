package com.example.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.net.wifi.p2p.WifiP2pDevice
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import com.example.ui.viewmodel.HomeUiState
import kotlinx.coroutines.delay

@Composable
internal fun FlightEmptyAirspaceDeck(
    accent: Color,
    onDualScanClick: () -> Unit,
    onHostTowerClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalChatPalette.current
    val recommendedBadgeColor = if (palette.isDark) OnlineGreen else Color(0xFF0E8F4E)
    val hostAccentColor = if (palette.isDark) Color(0xFF8B9CFF) else Color(0xFF5568E8)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Max)
            .testTag("nearby_connection_methods_row"),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AirspaceGuideMethodCard(
            stepLabel = "روش ۱",
            badgeText = "پیشنهادی",
            title = "پویش دوتایی",
            description = "روی هر دو گوشی «پویش هوایی» را بزنید و پس از دیدن یکدیگر، اتصال را تایید کنید.",
            actionLabel = "شروع پویش",
            icon = Icons.Filled.FlightTakeoff,
            accentColor = accent,
            badgeColor = recommendedBadgeColor,
            isRecommended = true,
            isDark = palette.isDark,
            onClick = onDualScanClick,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .testTag("nearby_dual_scan_card")
        )

        AirspaceGuideMethodCard(
            stepLabel = "روش ۲",
            badgeText = "گروهی",
            title = "برج میزبان",
            description = "برای اتصال چند گوشی: یکی «ایجاد میزبان» و بقیه پویش بزنند.",
            actionLabel = "فعال‌سازی میزبان",
            icon = Icons.Filled.Hub,
            accentColor = hostAccentColor,
            badgeColor = hostAccentColor,
            isRecommended = false,
            isDark = palette.isDark,
            onClick = onHostTowerClick,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .testTag("nearby_host_tower_card")
        )
    }
}

@Composable
internal fun AirspaceGuideMethodCard(
    stepLabel: String,
    badgeText: String,
    title: String,
    description: String,
    actionLabel: String,
    icon: ImageVector,
    accentColor: Color,
    badgeColor: Color,
    isRecommended: Boolean,
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardContainer = if (isDark) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        MaterialTheme.colorScheme.surface
    }
    val borderColor = if (isRecommended) {
        accentColor.copy(alpha = if (isDark) 0.44f else 0.36f)
    } else {
        accentColor.copy(alpha = if (isDark) 0.28f else 0.22f)
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = cardContainer,
        tonalElevation = if (isDark) 3.dp else 1.dp,
        shadowElevation = if (isDark) 0.dp else 2.dp,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                accentColor.copy(alpha = if (isDark) 0.11f else 0.06f),
                                Color.Transparent,
                                accentColor.copy(alpha = if (isDark) 0.04f else 0.02f)
                            )
                        )
                    )
                    val cornerCenter = Offset(size.width * 0.85f, size.height * 0.14f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = if (isDark) 0.16f else 0.09f),
                                Color.Transparent
                            ),
                            center = cornerCenter,
                            radius = size.minDimension * 0.72f
                        ),
                        radius = size.minDimension * 0.72f,
                        center = cornerCenter
                    )
                    drawCircle(
                        color = accentColor.copy(alpha = if (isDark) 0.08f else 0.06f),
                        radius = size.minDimension * 0.36f,
                        center = cornerCenter,
                        style = Stroke(width = 1.dp.toPx())
                    )
                }
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    accentColor.copy(alpha = if (isDark) 0.28f else 0.18f),
                                    accentColor.copy(alpha = if (isDark) 0.12f else 0.08f)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = badgeColor.copy(alpha = if (isDark) 0.16f else 0.11f),
                    border = BorderStroke(1.dp, badgeColor.copy(alpha = if (isDark) 0.42f else 0.30f))
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(5.dp))

            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp
            )

            Spacer(modifier = Modifier.weight(1f, fill = true))
            Spacer(modifier = Modifier.height(12.dp))

            HorizontalDivider(
                thickness = 0.75.dp,
                color = accentColor.copy(alpha = if (isDark) 0.18f else 0.14f)
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stepLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun P2pDiagnosticsCard(
    uiState: HomeUiState,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val palette = LocalChatPalette.current
    val clipboard = LocalClipboardManager.current
    var expanded by remember { mutableStateOf(false) }
    var copiedFeedback by remember { mutableStateOf(false) }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(2000L)
            copiedFeedback = false
        }
    }

    val wifi = uiState.wifiState
    val readiness = uiState.scanReadiness
    val conn = uiState.activeConnection
    val summaryReport = remember(wifi, readiness, conn) {
        buildString {
            appendLine("=== PEYK Wi-Fi Direct Diagnostics ===")
            appendLine("Device: ${wifi.localDeviceName} (${wifi.localDeviceAddress.ifBlank { "unknown" }})")
            appendLine("SDK=${android.os.Build.VERSION.SDK_INT} | Model=${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
            appendLine("P2P: supported=${wifi.isSupported}, enabled=${wifi.isWifiP2pEnabled}, discovering=${wifi.isDiscovering}")
            appendLine("Readiness: perms=${readiness.hasAllPermissions}, gps=${readiness.isGpsLocationEnabled}, wifi=${readiness.isWifiEnabled}, vpn=${readiness.isVpnActive}")
            appendLine("Group: connected=${wifi.isConnected}, isGO=${wifi.isGroupOwner}, goIp=${wifi.groupOwnerIp ?: "-"}, ssid=${wifi.hostNetworkName.ifBlank { "-" }}, freq=${wifi.hostFrequencyMhz}")
            appendLine("Socket: connected=${conn.isSocketConnected}, peerId=${conn.peerId ?: "-"}, peerIp=${conn.peerIp ?: "-"}, peersCount=${wifi.peers.size}")
            appendLine("Status: ${wifi.statusMessage}")
            appendLine("--- Logs (${wifi.diagnosticLogs.size}) ---")
            wifi.diagnosticLogs.forEach { appendLine(it) }
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = if (palette.isDark) 0.72f else 0.9f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("p2p_diagnostics_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.BugReport,
                    contentDescription = "گزارش زنده عیب‌یابی شبکه",
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "گزارش زنده عیب‌یابی شبکه (${wifi.diagnosticLogs.size})",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "بستن گزارش" else "باز کردن گزارش",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "دستگاه: ${wifi.localDeviceName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "نقش: ${if (wifi.isGroupOwner) "میزبان (GO)" else if (wifi.isConnected) "کلاینت" else "آماده"} • سوکت: ${if (conn.isSocketConnected) "متصل (${conn.peerIp ?: "-"})" else "غیرمتصل"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(summaryReport))
                                copiedFeedback = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("copy_p2p_diagnostics_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (copiedFeedback) "کپی شد ✓" else "کپی گزارش",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (wifi.diagnosticLogs.isEmpty()) {
                        Text(
                            text = "هنوز رویدادی ثبت نشده است؛ دکمه «پویش هوایی» یا «ایجاد میزبان» را بزنید.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.padding(10.dp)
                            ) {
                                wifi.diagnosticLogs.asReversed().forEach { line ->
                                    Text(
                                        text = line,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.5.sp,
                                            lineHeight = 15.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
internal fun PeerDevice3DCard(
    device: WifiP2pDevice,
    accent: Color,
    isConnecting: Boolean = false,
    onAction: () -> Unit,
    onCancelConnect: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isConnected = device.status == WifiP2pDevice.CONNECTED
    val isInvited = device.status == WifiP2pDevice.INVITED
    val showConnectingSpinner = isConnecting && !isConnected && !isInvited
    val highlight = when {
        isConnected -> OnlineGreen
        isInvited -> Color(0xFFF59E0B)
        showConnectingSpinner -> accent
        else -> accent
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 4.dp,
        shadowElevation = 3.dp,
        border = BorderStroke(1.dp, highlight.copy(alpha = if (isConnected || showConnectingSpinner) 0.55f else 0.22f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("peer_card_${device.deviceAddress}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            highlight.copy(alpha = 0.08f),
                            Color.Transparent
                        )
                    )
                )
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PeerAvatar(
                name = device.deviceName.ifBlank { "Device" },
                colorIndex = device.deviceAddress.hashCode(),
                isOnline = isConnected,
                size = 48.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.deviceName.ifBlank { "دستگاه ناشناس" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = null,
                        tint = highlight,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = peerDeviceStatusLabel(
                            status = device.status,
                            isHostDevice = device.isGroupOwner,
                            isConnecting = showConnectingSpinner
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            isConnected -> OnlineGreen
                            showConnectingSpinner -> accent
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            val palette = LocalChatPalette.current
            Button(
                onClick = {
                    if (showConnectingSpinner) {
                        onCancelConnect()
                    } else {
                        onAction()
                    }
                },
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = highlight,
                    contentColor = when {
                        isConnected -> Color(0xFF042914)
                        isInvited -> Color(0xFF1F1600)
                        else -> palette.onAccent
                    }
                ),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                if (showConnectingSpinner) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = palette.onAccent,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = when {
                        isConnected -> "متصل"
                        isInvited -> "لغو دعوت"
                        showConnectingSpinner -> "در حال اتصال..."
                        else -> "اتصال"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

internal fun peerDeviceStatusLabel(
    status: Int,
    isHostDevice: Boolean = false,
    isConnecting: Boolean = false
): String = when {
    status == WifiP2pDevice.CONNECTED -> "متصل"
    status == WifiP2pDevice.INVITED -> "دعوت ارسال شده"
    isConnecting -> "در حال ارسال درخواست اتصال..."
    status == WifiP2pDevice.FAILED -> "ناموفق (تلاش مجدد)"
    status == WifiP2pDevice.AVAILABLE && isHostDevice -> "میزبان گروه (GO) • آماده اتصال"
    status == WifiP2pDevice.AVAILABLE -> "آماده اتصال"
    else -> "غیرفعال"
}

