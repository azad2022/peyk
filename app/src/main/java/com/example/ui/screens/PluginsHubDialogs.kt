package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.plugins.PendingPluginPreview
import com.example.plugins.PluginCapability
import com.example.plugins.PluginPermissionManager
import com.example.plugins.PluginTrustTier
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.WarningContainerDark
import com.example.ui.theme.WarningContainerLight
import com.example.ui.theme.WarningContentDark
import com.example.ui.theme.WarningContentLight
import com.example.ui.viewmodel.PluginUiItem

@Composable
internal fun PendingPluginInstallDialog(
    preview: PendingPluginPreview,
    existingGrantedCapabilities: Set<PluginCapability>?,
    isBusy: Boolean,
    onConfirm: (Set<PluginCapability>) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalChatPalette.current
    val cautionBg = if (palette.isDark) WarningContainerDark else WarningContainerLight
    val cautionFg = if (palette.isDark) WarningContentDark else WarningContentLight
    val manifest = preview.validated.manifest
    val trustEval = preview.trustEvaluation
    val isOfficial = trustEval.tier == PluginTrustTier.OFFICIAL
    val isSigned = trustEval.tier == PluginTrustTier.SIGNED
    val requestedCaps = preview.validated.grantedCapabilities

    // Fresh installs start with only non-sensitive permissions checked; upgrades keep prior grants only
    var selectedCaps by remember(preview.validated.checksumSha256, preview.isUpdate, existingGrantedCapabilities) {
        val initial = when {
            isOfficial -> requestedCaps.toSet()
            preview.isUpdate && existingGrantedCapabilities != null ->
                existingGrantedCapabilities.intersect(requestedCaps.toSet())
            else -> PluginPermissionManager.defaultSuggestedCapabilities(requestedCaps)
        }
        mutableStateOf(initial)
    }
    var acknowledgedKeyChange by remember(preview.validated.checksumSha256, preview.isPublisherKeyChanged) {
        mutableStateOf(!preview.isPublisherKeyChanged)
    }

    val trustBg = when {
        isOfficial -> palette.accent.copy(alpha = 0.14f)
        isSigned -> MaterialTheme.colorScheme.secondaryContainer
        else -> cautionBg
    }
    val trustFg = when {
        isOfficial -> palette.accent
        isSigned -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> cautionFg
    }
    val trustIcon = when {
        isOfficial -> Icons.Filled.Verified
        isSigned -> Icons.Filled.Info
        else -> Icons.Filled.WarningAmber
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = trustIcon,
                contentDescription = null,
                tint = trustFg
            )
        },
        title = {
            Text(
                text = if (preview.isUpdate) "به‌روزرسانی افزونه" else "نصب افزونه جدید",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${manifest.name} (نسخه ${toPersianDigits(manifest.version)})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                LtrMetaLine(label = "شناسه", value = manifest.pluginId)
                Text(
                    text = "نویسنده: ${manifest.author}",
                    style = MaterialTheme.typography.bodySmall
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = trustBg
                ) {
                    Text(
                        text = "سطح اعتماد: ${trustEval.tier.titleFa}" +
                            (trustEval.publisherName?.let { " • $it" } ?: ""),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = trustFg,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                if (preview.isUpdate && preview.existingVersion != null) {
                    Text(
                        text = "نسخه قبلی: ${toPersianDigits(preview.existingVersion)} — اطلاعات ذخیره‌شده قبلی این افزونه حفظ خواهد شد.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.accent
                    )
                }
                if (preview.isPublisherKeyChanged) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "توجه مهم: کلید امضای توسعه‌دهنده نسبت به نسخه نصب‌شده تغییر کرده است. فقط در صورتی که به منبع این بسته اطمینان کامل دارید به‌روزرسانی کنید.",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .toggleable(
                                        value = acknowledgedKeyChange,
                                        role = Role.Checkbox,
                                        onValueChange = { acknowledgedKeyChange = it }
                                    ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = acknowledgedKeyChange,
                                    onCheckedChange = null,
                                    modifier = Modifier.testTag("plugin_ack_key_change_checkbox")
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "تغییر کلید امضا را بررسی کردم و می‌پذیرم",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
                if (trustEval.tier == PluginTrustTier.UNVERIFIED) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cautionBg
                    ) {
                        Text(
                            text = "هشدار امنیتی: این بسته بدون امضای دیجیتال معتبر است. فقط از منابع مورداعتماد نصب کنید. این افزونه بدون اینترنت و در محیط ایزوله اجرا می‌شود.",
                            style = MaterialTheme.typography.bodySmall,
                            color = cautionFg,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                } else if (isSigned) {
                    Text(
                        text = trustEval.reasonFa,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "انتخاب مجوزهای اعطاشده:",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                if (requestedCaps.isEmpty()) {
                    Text("هیچ مجوز خاصی درخواست نشده است.", style = MaterialTheme.typography.bodySmall)
                } else {
                    requestedCaps.forEach { cap ->
                        val checked = cap in selectedCaps
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .toggleable(
                                    value = checked,
                                    role = Role.Checkbox,
                                    onValueChange = { allow ->
                                        selectedCaps = if (allow) selectedCaps + cap else selectedCaps - cap
                                    }
                                )
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Spacer(Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cap.titleFa + if (cap.isSensitive) " (حساس)" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (cap.isSensitive) cautionFg else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = cap.descriptionFa,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                LtrMetaLine(
                    label = "SHA-256",
                    value = preview.validated.checksumSha256.take(24) + "...",
                    monospace = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedCaps) },
                enabled = !isBusy && acknowledgedKeyChange,
                modifier = Modifier.testTag("plugin_confirm_install_button")
            ) {
                Text(if (preview.isUpdate) "به‌روزرسانی" else "تأیید و نصب")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text("انصراف")
            }
        }
    )
}

@Composable
internal fun PluginInfoPermissionsDialog(
    item: PluginUiItem,
    onToggleCapability: (PluginCapability, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val plugin = item.entity
    val declaredCaps = PluginPermissionManager.parseGrantedCsv(plugin.capabilitiesCsv)
    val effectiveCaps = item.effectiveCapabilities ?: declaredCaps
    val trustTier = PluginTrustTier.fromId(plugin.trustTier)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = plugin.name,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = plugin.description.ifBlank { "بدون توضیحات." },
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(2.dp))
                LtrMetaLine(label = "شناسه", value = plugin.pluginId, monospace = true)
                LtrMetaLine(label = "نسخه", value = plugin.version)
                Text(
                    text = "نویسنده: ${plugin.author}\n" +
                        "حداقل API پیک: ${toPersianDigits(plugin.minPeykApiVersion.toString())} • SDK: ${toPersianDigits(plugin.sdkVersion.toString())}\n" +
                        "محیط اجرا: ${plugin.runtime} (کاملاً آفلاین)\n" +
                        "وضعیت اعتماد: ${trustTier.titleFa}\n" +
                        "داده ذخیره‌شده: ${toPersianDigits(item.storageRecordCount.toString())} رکورد (${formatPluginStorageSizeFa(item.storageSizeBytes)})",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "مدیریت و لغو مجوزها:",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                if (declaredCaps.isEmpty()) {
                    Text("هیچ مجوزی درخواست نشده است.", style = MaterialTheme.typography.bodySmall)
                } else {
                    declaredCaps.forEach { cap ->
                        val granted = cap in effectiveCaps
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .toggleable(
                                    value = granted,
                                    role = Role.Checkbox,
                                    onValueChange = { onToggleCapability(cap, it) }
                                )
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = granted,
                                onCheckedChange = null
                            )
                            Spacer(Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cap.titleFa, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                Text(cap.descriptionFa, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "SHA-256:",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = plugin.checksumSha256,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("بستن")
            }
        }
    )
}

@Composable
internal fun LtrMetaLine(
    label: String,
    value: String,
    monospace: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.bodySmall
        )
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
    }
}

@Composable
internal fun UninstallPluginDialog(
    item: PluginUiItem,
    onDismiss: () -> Unit,
    onConfirm: (deletePrivateData: Boolean) -> Unit
) {
    var deleteData by remember(item.entity.pluginId) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "حذف افزونه «${item.entity.name}»",
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (item.storageRecordCount > 0) {
                        "این افزونه دارای ${toPersianDigits(item.storageRecordCount.toString())} رکورد داده اختصاصی (${formatPluginStorageSizeFa(item.storageSizeBytes)}) در دستگاه است."
                    } else {
                        "این افزونه داده ذخیره‌شده‌ای ندارد."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                if (item.storageRecordCount > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .toggleable(
                                value = deleteData,
                                role = Role.Checkbox,
                                onValueChange = { deleteData = it }
                            )
                            .padding(horizontal = 4.dp)
                    ) {
                        Checkbox(
                            checked = deleteData,
                            onCheckedChange = null,
                            modifier = Modifier.testTag("plugin_uninstall_delete_data_checkbox")
                        )
                        Text(
                            text = "حذف کامل داده‌های اختصاصی افزونه (غیرقابل بازگشت)",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(deleteData) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("plugin_confirm_uninstall_button")
            ) {
                Text("حذف")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("انصراف")
            }
        }
    )
}
