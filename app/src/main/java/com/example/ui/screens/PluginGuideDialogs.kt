package com.example.ui.screens

import android.content.Intent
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.plugins.PeykPluginConstants
import com.example.plugins.PluginAiPromptBuilder
import com.example.ui.theme.LocalChatPalette

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PluginAiPromptDialog(
    onPromptCopied: () -> Unit,
    onShareTemplate: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalChatPalette.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    var userIdea by rememberSaveable { mutableStateOf("") }
    var showPreview by remember { mutableStateOf(false) }

    val promptText = remember(userIdea) {
        PluginAiPromptBuilder.buildSpecializedPrompt(userIdea)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(24.dp)
                )
            }
        },
        title = {
            Text(
                text = "پرامپت تخصصی ساخت افزونه",
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "۱. ایده افزونه را بنویسید یا یک نمونه انتخاب کنید.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "۲. پرامپت را کپی کرده و به ChatGPT، Claude یا Gemini بدهید.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "۳. فایل‌های خروجی را در ریشه ZIP قرار دهید، پسوند را به .peykplugin تغییر دهید و وارد پیک کنید.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                OutlinedTextField(
                    value = userIdea,
                    onValueChange = { userIdea = it },
                    label = { Text("ایده افزونه دلخواه شما (اختیاری)") },
                    placeholder = { Text("مثلاً: مدیریت انبار فروشگاه با فاکتور") },
                    singleLine = false,
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("plugins_prompt_idea_input")
                )

                Text(
                    text = "ایده‌های پیشنهادی:",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PluginAiPromptBuilder.quickIdeaPresets.forEach { preset ->
                        FilterChip(
                            selected = userIdea == preset,
                            onClick = { userIdea = preset },
                            label = {
                                Text(
                                    text = preset,
                                    style = MaterialTheme.typography.labelSmall,
                                    softWrap = true,
                                    maxLines = 2
                                )
                            }
                        )
                    }
                }

                TextButton(
                    onClick = { showPreview = !showPreview },
                    modifier = Modifier
                        .align(Alignment.Start)
                        .testTag("plugins_prompt_preview_toggle")
                ) {
                    Text(if (showPreview) "بستن پیش‌نمایش پرامپت" else "مشاهده پیش‌نمایش پرامپت کامل")
                }

                if (showPreview) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = promptText,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.SansSerif,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(promptText))
                        onPromptCopied()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent
                    ),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("plugins_prompt_copy_button")
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "کپی پرامپت تخصصی",
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2
                    )
                }

                val sharePromptAction = {
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "پرامپت ساخت افزونه پیک (.peykplugin)")
                        putExtra(Intent.EXTRA_TEXT, promptText)
                    }
                    runCatching {
                        context.startActivity(
                            Intent.createChooser(sendIntent, "اشتراک‌گذاری پرامپت ساخت افزونه")
                        )
                    }
                    Unit
                }

                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    if (maxWidth < 280.dp) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = sharePromptAction,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("plugins_prompt_share_button")
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("اشتراک‌گذاری", maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = onShareTemplate,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("plugins_prompt_template_button")
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("قالب نمونه", maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = sharePromptAction,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("plugins_prompt_share_button")
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("اشتراک", maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = onShareTemplate,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("plugins_prompt_template_button")
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("قالب نمونه", maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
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
internal fun PluginDeveloperGuideDialog(
    onOpenAiPrompt: () -> Unit,
    onShareTemplate: () -> Unit,
    onDismiss: () -> Unit
) {
    val maxArchiveMb = PeykPluginConstants.MAX_ARCHIVE_BYTES / (1024L * 1024L)
    val maxExtractedMb = PeykPluginConstants.MAX_UNCOMPRESSED_BYTES / (1024L * 1024L)
    val maxStorageMb = PeykPluginConstants.MAX_PLUGIN_STORAGE_BYTES / (1024L * 1024L)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "استاندارد افزونه‌های پیک (.peykplugin)",
                fontWeight = FontWeight.Bold,
                softWrap = true,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "هر افزونه یک فایل ZIP با پسوند .peykplugin شامل manifest.json، index.html، app.js، styles.css و پوشه اختیاری assets است.",
                    style = MaterialTheme.typography.bodySmall
                )
                HorizontalDivider()
                Text(
                    text = "• نسخه اسکیما: schemaVersion = ${PeykPluginConstants.PLUGIN_SCHEMA_VERSION} (سازگار با 1 و 2)\n" +
                        "• نسخه API فعلی: minPeykApiVersion = ${PeykPluginConstants.PEYK_PLUGIN_API_VERSION}\n" +
                        "• محیط اجرا: runtime = \"${PeykPluginConstants.RUNTIME_WEB}\" (کاملاً آفلاین، بدون اسکریپت inline و بدون شبکه)\n" +
                        "• مجوزهای اصلی: storage.private، files.export، files.import، media.pick، tasks.schedule\n" +
                        "• مجوزهای پیشرفته v2: storage.shared، sessions.collaborate، events.subscribe، cards.publish، intents.send/receive، native.* (qr/share/notify/haptic)\n" +
                        "• پل ارتباطی امن: window.PeykPlugin (Promise-based) + peyk-ui-kit.css خودکار",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "• محدودیت بسته: حداکثر $maxArchiveMb مگابایت فشرده / $maxExtractedMb مگابایت استخراج‌شده / ${PeykPluginConstants.MAX_ENTRY_COUNT} فایل\n" +
                        "• فضای ذخیره: حداکثر $maxStorageMb مگابایت (UTF-8) و ${PeykPluginConstants.MAX_PLUGIN_RECORD_COUNT} رکورد • نرخ درخواست: ${PeykPluginConstants.MAX_BRIDGE_CALLS_PER_MINUTE} در دقیقه",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "برای ساخت سریع افزونه با هوش مصنوعی، از پرامپت تخصصی استفاده کنید یا قالب نمونه را خروجی بگیرید.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(
                    onClick = onOpenAiPrompt,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("plugins_guide_open_prompt_button")
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "ساخت افزونه با هوش مصنوعی",
                        textAlign = TextAlign.Center,
                        softWrap = true,
                        maxLines = 2
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onShareTemplate,
                modifier = Modifier.testTag("plugins_share_template_button")
            ) {
                Text(
                    text = "خروجی قالب نمونه",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("بستن")
            }
        }
    )
}
