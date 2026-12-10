package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.VpnKeyOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.p2p.ScanReadinessState
import com.example.ui.theme.CallRejectRed
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen

@Composable
fun ScanPrerequisitesDialog(
    readiness: ScanReadinessState,
    showAppSettingsHint: Boolean,
    onDismiss: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onOpenVpnSettings: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onRecheck: () -> Unit,
    onStartScan: () -> Unit
) {
    val palette = LocalChatPalette.current
    val pendingColor = Color(0xFFF59E0B)

    val stepStates = remember(
        readiness.hasAllPermissions,
        readiness.isGpsLocationEnabled,
        readiness.isVpnActive,
        readiness.isWifiEnabled
    ) {
        listOf(
            readiness.hasAllPermissions,
            readiness.isGpsLocationEnabled,
            !readiness.isVpnActive,
            readiness.isWifiEnabled
        )
    }
    val readyCount = stepStates.count { it }
    val statusBadgeColor = when {
        readiness.isReadyToScan -> OnlineGreen
        readiness.isVpnActive -> CallRejectRed
        else -> pendingColor
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            shadowElevation = 24.dp,
            border = BorderStroke(
                1.dp,
                statusBadgeColor.copy(alpha = if (readiness.isReadyToScan) 0.45f else 0.24f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .widthIn(max = 420.dp)
                .testTag("scan_prerequisites_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Hero 3D Mascot Pre-Flight Hangar Stage
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(172.dp)
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                ) {
                    PeykMascotHangar3DStage(
                        stepStates = stepStates,
                        hasCriticalError = readiness.isVpnActive,
                        isReadyForTakeoff = readiness.isReadyToScan,
                        accent = palette.accent,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Top Floating Telemetry Pills
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.Black.copy(alpha = 0.36f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.RocketLaunch,
                                    contentDescription = null,
                                    tint = Color(0xFF38BDF8),
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "آشیانه پرواز پیک",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(50),
                            color = statusBadgeColor.copy(alpha = 0.22f),
                            border = BorderStroke(1.dp, statusBadgeColor.copy(alpha = 0.65f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(statusBadgeColor)
                                )
                                Text(
                                    text = if (readiness.isReadyToScan) "آماده پرواز (۴/۴)" else "$readyCount از ۴ آماده",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // Bottom Interactive Turntable Hint
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = 0.28f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.TouchApp,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.72f),
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "برای چرخش سه‌بعدی بکشید",
                                color = Color.White.copy(alpha = 0.78f),
                                fontSize = 10.sp,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Header Summary
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 6.dp)
                ) {
                    Text(
                        text = if (readiness.isReadyToScan) {
                            "پیک آماده پرواز و اسکن اطراف است"
                        } else {
                            "پیش‌نیازهای اسکن دستگاه‌های نزدیک"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = if (readiness.isReadyToScan) {
                            "تمام سیستم‌های ارتباطی تایید شدند؛ برای آغاز کشف دستگاه‌های نزدیک دکمه پرواز را بزنید."
                        } else {
                            "برای پرواز بی‌خطای Wi-Fi Direct، هر ۴ چراغ سکوی پرتاب باید سبز شوند:"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Scrollable Pre-Flight Checklist
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    // 1. GPS Location + Nearby Wi-Fi Runtime Permissions
                    PrerequisiteCheckCard(
                        title = "دسترسی موقعیت مکانی (GPS) و دستگاه‌های نزدیک",
                        subtitle = if (readiness.hasAllPermissions) {
                            "تایید شده و فعال"
                        } else {
                            "سیستم‌عامل اندروید برای شناسایی گوشی‌های اطراف به مجوز دقیق GPS و دستگاه‌های نزدیک نیاز دارد."
                        },
                        icon = Icons.Filled.LocationOn,
                        passed = readiness.hasAllPermissions,
                        isCriticalError = false,
                        accentColor = palette.accent,
                        pendingColor = pendingColor,
                        rowTag = "scan_prereq_perm_row",
                        actionLabel = if (!readiness.hasAllPermissions) {
                            if (showAppSettingsHint) "باز کردن تنظیمات مجوزها" else "اعطای دسترسی"
                        } else null,
                        actionTag = if (showAppSettingsHint) "open_app_settings_button" else "grant_gps_perm_dialog_button",
                        onAction = {
                            if (showAppSettingsHint) onOpenAppSettings() else onRequestPermissions()
                        },
                        secondaryActionLabel = if (!readiness.hasAllPermissions && showAppSettingsHint) "تلاش مجدد پاپ‌آپ" else null,
                        onSecondaryAction = onRequestPermissions
                    )

                    // 2. GPS Service Enabled
                    PrerequisiteCheckCard(
                        title = "روشن بودن سرویس جی‌پی‌اس (GPS)",
                        subtitle = if (readiness.isGpsLocationEnabled) {
                            "سرویس مکان‌یاب روشن است"
                        } else {
                            "سرویس موقعیت مکانی گوشی خاموش است؛ بدون روشن کردن GPS دستگاه‌ها پیدا نمی‌شوند."
                        },
                        icon = Icons.Filled.GpsFixed,
                        passed = readiness.isGpsLocationEnabled,
                        isCriticalError = false,
                        accentColor = palette.accent,
                        pendingColor = pendingColor,
                        rowTag = "scan_prereq_gps_row",
                        actionLabel = if (!readiness.isGpsLocationEnabled) "روشن کردن GPS" else null,
                        actionTag = "enable_gps_settings_button",
                        onAction = onOpenLocationSettings
                    )

                    // 3. VPN Disabled
                    PrerequisiteCheckCard(
                        title = "غیرفعال بودن وی‌پی‌ان (VPN)",
                        subtitle = if (!readiness.isVpnActive) {
                            "خاموش و ایمن برای ارتباط مستقیم"
                        } else {
                            "روشن بودن VPN مسیر شبکه را تغییر داده و باعث اختلال یا قطع اتصال Wi-Fi Direct می‌شود. لطفاً موقتاً آن را خاموش کنید."
                        },
                        icon = Icons.Filled.VpnKeyOff,
                        passed = !readiness.isVpnActive,
                        isCriticalError = readiness.isVpnActive,
                        accentColor = palette.accent,
                        pendingColor = pendingColor,
                        rowTag = "scan_prereq_vpn_row",
                        actionLabel = if (readiness.isVpnActive) "خاموش کردن VPN در تنظیمات" else null,
                        actionTag = "disable_vpn_settings_button",
                        onAction = onOpenVpnSettings
                    )

                    // 4. Wi-Fi Radio Enabled
                    PrerequisiteCheckCard(
                        title = "روشن بودن وای‌فای (Wi-Fi)",
                        subtitle = if (readiness.isWifiEnabled) {
                            "وای‌فای دستگاه فعال است"
                        } else {
                            "برای اسکن و ایجاد پیوند مستقیم بدون اینترنت، Wi-Fi باید روشن باشد."
                        },
                        icon = Icons.Filled.Wifi,
                        passed = readiness.isWifiEnabled,
                        isCriticalError = false,
                        accentColor = palette.accent,
                        pendingColor = pendingColor,
                        rowTag = "scan_prereq_wifi_row",
                        actionLabel = if (!readiness.isWifiEnabled) "روشن کردن Wi-Fi" else null,
                        actionTag = "enable_wifi_settings_button",
                        onAction = onOpenWifiSettings
                    )

                    OutlinedButton(
                        onClick = onRecheck,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("scan_dialog_recheck_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("بررسی مجدد وضعیت", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                )

                // Pinned Bottom Launch Controls
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("scan_dialog_close_button")
                    ) {
                        Text("بستن")
                    }

                    Button(
                        onClick = onStartScan,
                        enabled = readiness.isReadyToScan,
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (readiness.isReadyToScan) OnlineGreen else palette.accent
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                            .testTag("scan_dialog_start_button")
                    ) {
                        Icon(
                            imageVector = if (readiness.isReadyToScan) {
                                Icons.AutoMirrored.Filled.Send
                            } else {
                                Icons.Filled.RocketLaunch
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (readiness.isReadyToScan) "پرواز و شروع اسکن" else "تکمیل پیش‌نیازها ($readyCount/۴)",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PrerequisiteCheckCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    passed: Boolean,
    isCriticalError: Boolean,
    accentColor: Color,
    pendingColor: Color,
    rowTag: String,
    actionLabel: String?,
    actionTag: String,
    onAction: () -> Unit,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null
) {
    val statusColor = when {
        passed -> OnlineGreen
        isCriticalError -> CallRejectRed
        else -> pendingColor
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = statusColor.copy(alpha = if (passed) 0.08f else 0.10f),
        border = BorderStroke(1.dp, statusColor.copy(alpha = if (passed) 0.30f else 0.42f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(rowTag)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(statusColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = if (passed) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber,
                    contentDescription = if (passed) "تایید شده" else "نیازمند اقدام",
                    tint = statusColor,
                    modifier = Modifier.size(20.dp)
                )
            }

            if (!passed && actionLabel != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onAction,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isCriticalError) CallRejectRed else accentColor
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag(actionTag)
                    ) {
                        Text(
                            text = actionLabel,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (secondaryActionLabel != null && onSecondaryAction != null) {
                        OutlinedButton(
                            onClick = onSecondaryAction,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = secondaryActionLabel,
                                fontSize = 12.sp,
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
