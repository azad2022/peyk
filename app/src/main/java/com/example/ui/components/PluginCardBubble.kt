package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.plugins.PluginCardAction
import com.example.plugins.PluginCardPayload
import com.example.ui.theme.LocalChatPalette
import kotlinx.serialization.json.Json

private val pluginCardJsonCodec = Json { ignoreUnknownKeys = true }

fun decodePluginCard(raw: String?): PluginCardPayload? {
    if (raw.isNullOrBlank()) return null
    if (com.example.plugins.PluginUtf8.exceedsLimit(raw, com.example.plugins.PeykPluginConstants.MAX_CARD_JSON_BYTES)) {
        return null
    }
    return runCatching {
        val decoded = pluginCardJsonCodec.decodeFromString<PluginCardPayload>(raw)
        com.example.plugins.PluginCardValidator.sanitizeAndValidate(decoded)
    }.getOrNull()
}

/**
 * Native interactive card bubble for `MessageType.PLUGIN_CARD`.
 * Users without the plugin installed see a clean summary and an install prompt button.
 */
@Composable
fun PluginCardBubbleContent(
    card: PluginCardPayload,
    isPluginInstalled: Boolean,
    textColor: Color,
    metaColor: Color,
    onActionClick: (PluginCardPayload, PluginCardAction?) -> Unit
) {
    val palette = LocalChatPalette.current
    Column(
        modifier = Modifier
            .widthIn(min = 230.dp, max = 300.dp)
            .padding(vertical = 2.dp)
            .testTag("plugin_card_${card.pluginId}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.accent.copy(alpha = 0.14f)
                ) {
                    Icon(
                        imageVector = if (!card.sessionId.isNullOrBlank()) Icons.Filled.Groups else Icons.Filled.Extension,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier
                            .padding(5.dp)
                            .size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = card.pluginName,
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.accent,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!card.badge.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = palette.accent.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = card.badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
        }

        Text(
            text = card.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = textColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        if (card.description.isNotBlank()) {
            Text(
                text = card.description,
                style = MaterialTheme.typography.bodySmall,
                color = metaColor,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (card.details.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(metaColor.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                card.details.forEach { detail ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = detail.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = metaColor
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = detail.value,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (!isPluginInstalled) {
            Spacer(modifier = Modifier.height(2.dp))
            OutlinedButton(
                onClick = { onActionClick(card, null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("plugin_card_install_prompt"),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.55f))
            ) {
                Icon(
                    imageVector = Icons.Filled.Download,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "افزونه نصب نیست • مشاهده مرکز افزونه‌ها",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else if (card.actions.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                card.actions.forEach { action ->
                    Button(
                        onClick = { onActionClick(card, action) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("plugin_card_action_${action.id}"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                    ) {
                        Text(
                            text = action.label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        } else {
            OutlinedButton(
                onClick = { onActionClick(card, null) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f))
            ) {
                Text(
                    text = if (!card.sessionId.isNullOrBlank()) "ورود به جلسه مشارکتی" else "باز کردن افزونه",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}
