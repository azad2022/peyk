package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.plugins.PluginTrustTier
import com.example.ui.spotlight.SpotlightTourState
import com.example.ui.spotlight.spotlightTarget
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.WarningContainerDark
import com.example.ui.theme.WarningContainerLight
import com.example.ui.theme.WarningContentDark
import com.example.ui.theme.WarningContentLight
import com.example.ui.viewmodel.PluginUiItem
import com.example.ui.viewmodel.PluginsHubUiState
import java.io.File

internal fun formatPluginStorageSizeFa(bytes: Long): String {
    if (bytes <= 0L) return "۰ کیلوبایت"
    if (bytes < 1024L) return "کمتر از ۱ کیلوبایت"
    val kb = bytes / 1024L
    return if (kb < 1024L) {
        "حدود ${toPersianDigits(kb.toString())} کیلوبایت"
    } else {
        val mbTenths = (bytes * 10L) / (1024L * 1024L)
        val whole = mbTenths / 10L
        val frac = mbTenths % 10L
        "حدود ${toPersianDigits("$whole.$frac")} مگابایت"
    }
}

internal fun toPersianDigits(input: String): String =
    buildString(input.length) {
        for (ch in input) {
            if (ch in '0'..'9') append(('۰'.code + (ch - '0')).toChar())
            else append(ch)
        }
    }

@Composable
internal fun PluginsHubTabsRow(
    uiState: PluginsHubUiState,
    selectedHubTab: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalChatPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 680.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val tabs = listOf(
            "افزونه‌ها (${toPersianDigits(uiState.plugins.size.toString())})",
            "جلسات (${toPersianDigits(uiState.activeSessions.size.toString())})",
            "خطاها (${toPersianDigits(uiState.errorLogs.size.toString())})"
        )
        tabs.forEachIndexed { idx, label ->
            val active = selectedHubTab == idx
            Surface(
                onClick = { onSelectTab(idx) },
                shape = RoundedCornerShape(12.dp),
                color = if (active) palette.accent else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("plugins_hub_tab_$idx")
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) palette.onAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
internal fun PluginsSessionsTabList(
    uiState: PluginsHubUiState,
    onLaunchPluginSession: (pluginId: String, chatId: String, sessionId: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalChatPalette.current
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (uiState.activeSessions.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "در حال حاضر هیچ جلسه مشارکتی فعالی وجود ندارد.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }
        } else {
            items(uiState.activeSessions, key = { it.sessionId }) { session ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = session.title.ifBlank { session.pluginId },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "میزبان: ${session.hostName} • نسخه وضعیت ${toPersianDigits(session.stateVersion.toString())}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val isPluginInstalled = uiState.plugins.any { it.entity.pluginId == session.pluginId }
                        Button(
                            onClick = { onLaunchPluginSession(session.pluginId, session.chatId, session.sessionId) },
                            enabled = isPluginInstalled,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(if (isPluginInstalled) "ورود" else "نصب نیست", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PluginsErrorLogsTabList(
    uiState: PluginsHubUiState,
    onClearErrorLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (uiState.errorLogs.isNotEmpty()) {
            item {
                OutlinedButton(
                    onClick = onClearErrorLogs,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("پاک‌سازی همه خطاها")
                }
            }
        }
        if (uiState.errorLogs.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "هیچ خطایی ثبت نشده است.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }
        } else {
            items(uiState.errorLogs, key = { it.id }) { log ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "${log.pluginId} • ${log.stage} (${log.code})",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(text = log.message, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
internal fun PluginInstallActionCard(
    isBusy: Boolean,
    spotlightState: SpotlightTourState,
    onPickPackage: () -> Unit,
    onOpenDevGuide: () -> Unit,
    onOpenAiPrompt: () -> Unit
) {
    val palette = LocalChatPalette.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.accent.copy(alpha = if (palette.isDark) 0.14f else 0.08f),
        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Extension,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(28.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "نصب بسته افزونه (.peykplugin)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "افزونه‌ها در فضای ایزوله، آفلاین و بدون نیاز به اینترنت اجرا می‌شوند.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val stackButtons = maxWidth < 290.dp
                if (stackButtons) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onPickPackage,
                            enabled = !isBusy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = palette.onAccent
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .spotlightTarget(spotlightState, "plugins_install_button")
                                .testTag("plugins_install_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(text = "نصب افزونه", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onOpenDevGuide,
                            enabled = !isBusy,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("plugins_template_guide_button")
                        ) {
                            Text(text = "راهنما و قالب", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onPickPackage,
                            enabled = !isBusy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = palette.onAccent
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .spotlightTarget(spotlightState, "plugins_install_button")
                                .testTag("plugins_install_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(text = "نصب افزونه", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onOpenDevGuide,
                            enabled = !isBusy,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("plugins_template_guide_button")
                        ) {
                            Text(text = "راهنما و قالب", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            OutlinedButton(
                onClick = onOpenAiPrompt,
                enabled = !isBusy,
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .spotlightTarget(spotlightState, "plugins_ai_prompt_button")
                    .testTag("plugins_ai_prompt_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "ساخت افزونه با هوش مصنوعی",
                    color = palette.accent,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    softWrap = true,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InstalledPluginCard(
    item: PluginUiItem,
    isBusy: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onLaunch: () -> Unit,
    onInfo: () -> Unit,
    onShare: () -> Unit,
    onUninstall: () -> Unit
) {
    val palette = LocalChatPalette.current
    val plugin = item.entity
    val iconFile = remember(plugin.iconPath) {
        plugin.iconPath?.let { File(it) }?.takeIf { it.exists() && it.isFile }
    }
    val cautionBg = if (palette.isDark) WarningContainerDark else WarningContainerLight
    val cautionFg = if (palette.isDark) WarningContentDark else WarningContentLight

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("plugin_card_${plugin.pluginId}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (iconFile != null) {
                    AsyncImage(
                        model = iconFile,
                        contentDescription = plugin.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Extension,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = plugin.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (plugin.isOfficial) {
                            Icon(
                                imageVector = Icons.Filled.Verified,
                                contentDescription = "افزونه رسمی پیک",
                                tint = palette.accent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Text(
                        text = "نسخه ${toPersianDigits(plugin.version)} • ${plugin.author}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        modifier = Modifier.padding(top = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val trustTier = PluginTrustTier.fromId(plugin.trustTier)
                        val badgeBg = when (trustTier) {
                            PluginTrustTier.OFFICIAL -> palette.accent.copy(alpha = 0.14f)
                            PluginTrustTier.SIGNED -> MaterialTheme.colorScheme.secondaryContainer
                            PluginTrustTier.UNVERIFIED -> cautionBg
                        }
                        val badgeFg = when (trustTier) {
                            PluginTrustTier.OFFICIAL -> palette.accent
                            PluginTrustTier.SIGNED -> MaterialTheme.colorScheme.onSecondaryContainer
                            PluginTrustTier.UNVERIFIED -> cautionFg
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = badgeBg
                        ) {
                            Text(
                                text = trustTier.titleFa,
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        if (item.activeRoomCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = palette.accent.copy(alpha = 0.10f)
                            ) {
                                Text(
                                    text = "${toPersianDigits(item.activeRoomCount.toString())} گفتگو",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.accent,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (item.storageRecordCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                            ) {
                                Text(
                                    text = "${toPersianDigits(item.storageRecordCount.toString())} رکورد",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
                Switch(
                    checked = plugin.isEnabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.testTag("plugin_enable_switch_${plugin.pluginId}")
                )
            }

            if (plugin.description.isNotBlank()) {
                Text(
                    text = plugin.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Button(
                    onClick = onLaunch,
                    enabled = !isBusy && plugin.isEnabled,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("plugin_launch_${plugin.pluginId}")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("اجرا", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(
                    onClick = onInfo,
                    enabled = !isBusy,
                    modifier = Modifier.testTag("plugin_info_${plugin.pluginId}")
                ) {
                    Icon(Icons.Filled.Info, contentDescription = "اطلاعات و مجوزها")
                }
                IconButton(
                    onClick = onShare,
                    enabled = !isBusy,
                    modifier = Modifier.testTag("plugin_share_${plugin.pluginId}")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = "اشتراک‌گذاری و خروجی بسته")
                }
                IconButton(
                    onClick = onUninstall,
                    enabled = !isBusy,
                    modifier = Modifier.testTag("plugin_uninstall_${plugin.pluginId}")
                ) {
                    Icon(
                        Icons.Filled.DeleteOutline,
                        contentDescription = "حذف افزونه",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
