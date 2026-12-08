package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VpnKeyOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("scan_prerequisites_dialog"),
        icon = {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(
                        if (readiness.isReadyToScan) OnlineGreen.copy(alpha = 0.16f)
                        else palette.accent.copy(alpha = 0.14f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (readiness.isReadyToScan) Icons.Filled.Radar else Icons.Filled.Security,
                    contentDescription = null,
                    tint = if (readiness.isReadyToScan) OnlineGreen else palette.accent,
                    modifier = Modifier.size(28.dp)
                )
            }
        },
        title = {
            Text(
                text = "پیش‌نیازهای اسکن دستگاه‌های نزدیک",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "برای عملکرد دقیق و بدون خطای Wi-Fi Direct، تا زمانی که موارد زیر تکمیل نشوند امکان اسکن فعال نمی‌شود:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // 1. GPS Location + Nearby Wi-Fi Runtime Permissions
                PrerequisiteCheckCard(
                    title = "دسترسی موقعیت مکانی (GPS) و دستگاه‌های نزدیک",
                    subtitle = if (readiness.hasAllPermissions) {
                        "تایید شده"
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("scan_dialog_recheck_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("بررسی مجدد وضعیت")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onStartScan,
                enabled = readiness.isReadyToScan,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (readiness.isReadyToScan) OnlineGreen else palette.accent
                ),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("scan_dialog_start_button")
            ) {
                Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (readiness.isReadyToScan) "شروع اسکن اطراف" else "ابتدا پیش‌نیازها را تکمیل کنید",
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("scan_dialog_close_button")
            ) {
                Text("بستن")
            }
        }
    )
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
        shape = RoundedCornerShape(14.dp),
        color = statusColor.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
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
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(statusColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(18.dp)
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
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isCriticalError) CallRejectRed else accentColor
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .testTag(actionTag)
                    ) {
                        Text(actionLabel, fontWeight = FontWeight.Bold)
                    }
                    if (secondaryActionLabel != null && onSecondaryAction != null) {
                        OutlinedButton(
                            onClick = onSecondaryAction,
                            modifier = Modifier.height(42.dp)
                        ) {
                            Text(secondaryActionLabel)
                        }
                    }
                }
            }
        }
    }
}
