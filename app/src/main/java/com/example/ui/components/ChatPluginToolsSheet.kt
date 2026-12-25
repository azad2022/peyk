package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.InstalledPluginEntity
import com.example.plugins.PluginTrustTier
import com.example.ui.theme.LocalChatPalette

/**
 * In-chat bottom sheet listing installed plugins scoped to the active direct chat, group, or channel.
 * Channel/restricted-group enablement is strictly restricted to owners/admins.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatPluginToolsSheet(
    isChannel: Boolean,
    canManageRoomPlugins: Boolean,
    installedPlugins: List<InstalledPluginEntity>,
    enabledPluginIds: Set<String>,
    onTogglePluginForChat: (pluginId: String, enabled: Boolean) -> Unit,
    onLaunchPlugin: (pluginId: String) -> Unit,
    onOpenPluginsHub: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalChatPalette.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ابزارهای افزونه",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isChannel) {
                            "فقط مدیر کانال می‌تواند افزونه‌ها را فعال یا کارت ارسال کند."
                        } else {
                            "افزونه‌های فعال فقط به محدوده همین گفتگو دسترسی دارند."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenPluginsHub()
                    },
                    modifier = Modifier.testTag("chat_plugins_open_hub_button")
                ) {
                    Text("مرکز افزونه‌ها", maxLines = 1)
                }
            }

            if (installedPlugins.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "هنوز افزونه‌ای نصب نشده است. از مرکز افزونه‌ها می‌توانید بسته .peykplugin نصب کنید.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(installedPlugins, key = { it.pluginId }) { plugin ->
                        val isEnabledInChat = plugin.pluginId in enabledPluginIds
                        val tier = PluginTrustTier.fromId(plugin.trustTier)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Extension,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = plugin.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (tier == PluginTrustTier.OFFICIAL || tier == PluginTrustTier.SIGNED) {
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Icon(
                                                imageVector = Icons.Filled.Verified,
                                                contentDescription = tier.titleFa,
                                                tint = palette.accent,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (!plugin.isEnabled) "غیرفعال در مرکز افزونه‌ها" else tier.titleFa,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (canManageRoomPlugins) {
                                    Switch(
                                        checked = isEnabledInChat,
                                        enabled = plugin.isEnabled,
                                        onCheckedChange = { checked ->
                                            onTogglePluginForChat(plugin.pluginId, checked)
                                        },
                                        modifier = Modifier.testTag("chat_plugin_switch_${plugin.pluginId}")
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Button(
                                    onClick = {
                                        onDismiss()
                                        onLaunchPlugin(plugin.pluginId)
                                    },
                                    enabled = plugin.isEnabled && (isEnabledInChat || !isChannel),
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                    modifier = Modifier.testTag("chat_plugin_launch_${plugin.pluginId}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = "اجرا",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}
