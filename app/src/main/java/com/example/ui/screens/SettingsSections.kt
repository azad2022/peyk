package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderDelete
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MarkChatRead
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneLocked
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.ScreenLockPortrait
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsSuggest
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.StarRate
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.prefs.UserSettings
import com.example.data.prefs.VideoCallQuality
import com.example.data.repository.ChatRepository
import com.example.ui.components.PeerAvatar
import com.example.ui.theme.AppDarkMode
import com.example.ui.theme.ChatVisualStyle
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.TgAccentSky
import com.example.ui.theme.TgBluePrimary
import com.example.ui.theme.WaGreenAccent
import com.example.ui.theme.WaTealPrimary
import com.example.ui.viewmodel.SettingsUiState
import kotlin.math.roundToInt

private val SETTINGS_FONT_PRESETS = listOf(
    0.85f to "کوچک",
    1.0f to "عادی",
    1.15f to "بزرگ",
    1.30f to "خیلی بزرگ"
)

@Composable
internal fun SettingsProfileCard(
    uiState: SettingsUiState,
    onEditProfile: () -> Unit,
    onOpenMyQr: () -> Unit
) {
    val palette = LocalChatPalette.current
    val settings = uiState.settings
    SettingsGroupCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onEditProfile)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PeerAvatar(
                name = settings.displayName,
                colorIndex = 3,
                avatarPath = settings.avatarPath,
                useAppIconFallback = true,
                isOnline = uiState.isWifiP2pEnabled,
                size = 56.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = settings.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (uiState.isSocketConnected) {
                        "متصل به ${uiState.connectedPeerName}"
                    } else {
                        uiState.localWifiDeviceName.ifBlank { uiState.localDeviceId.take(10) }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier
                        .background(palette.accent.copy(alpha = 0.13f), RoundedCornerShape(50))
                        .padding(horizontal = 9.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "شناسه: ${uiState.localDeviceId.take(8)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onOpenMyQr,
                    modifier = Modifier.testTag("settings_my_qr_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.QrCode2,
                        contentDescription = "QR کد اکانت من",
                        tint = palette.accent
                    )
                }
                OutlinedButton(
                    onClick = onEditProfile,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("settings_edit_profile_button")
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("ویرایش", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsAppearanceSection(
    settings: UserSettings,
    onSelectVisualStyle: (ChatVisualStyle) -> Unit,
    onSelectDarkMode: (AppDarkMode) -> Unit,
    onCommitFontScale: (Float) -> Unit
) {
    val palette = LocalChatPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsGroupTitle(
            title = "ظاهر و خوانایی",
            icon = Icons.Filled.Palette,
            accentColor = palette.accent
        )
        SettingsGroupCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Skin Picker
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "سبک گفتگو",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        VisualSkinChoiceCard(
                            title = "تلگرام کلاسیک",
                            subtitle = "آبی آسمان",
                            primarySwatch = TgBluePrimary,
                            accentSwatch = TgAccentSky,
                            selected = settings.chatVisualStyle == ChatVisualStyle.TELEGRAM,
                            onClick = { onSelectVisualStyle(ChatVisualStyle.TELEGRAM) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_skin_telegram")
                        )
                        VisualSkinChoiceCard(
                            title = "واتساپ",
                            subtitle = "سبز یشمی",
                            primarySwatch = WaTealPrimary,
                            accentSwatch = WaGreenAccent,
                            selected = settings.chatVisualStyle == ChatVisualStyle.WHATSAPP,
                            onClick = { onSelectVisualStyle(ChatVisualStyle.WHATSAPP) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_skin_whatsapp")
                        )
                    }
                }

                SettingsRowDivider()

                // Theme Mode Picker
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "حالت نمایش",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DarkModeChip(
                            label = "سیستم",
                            icon = Icons.Filled.SettingsSuggest,
                            selected = settings.darkMode == AppDarkMode.SYSTEM,
                            onClick = { onSelectDarkMode(AppDarkMode.SYSTEM) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_theme_system")
                        )
                        DarkModeChip(
                            label = "روشن",
                            icon = Icons.Filled.LightMode,
                            selected = settings.darkMode == AppDarkMode.LIGHT,
                            onClick = { onSelectDarkMode(AppDarkMode.LIGHT) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_theme_light")
                        )
                        DarkModeChip(
                            label = "تیره",
                            icon = Icons.Filled.DarkMode,
                            selected = settings.darkMode == AppDarkMode.DARK,
                            onClick = { onSelectDarkMode(AppDarkMode.DARK) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_theme_dark")
                        )
                    }
                }

                SettingsRowDivider()

                // Font Scale Slider & Presets (state scoped locally to avoid recomposing sibling sections)
                var sliderScale by remember(settings.fontScale) {
                    mutableFloatStateOf(settings.fontScale)
                }
                val pct = (sliderScale * 100f).roundToInt()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.FormatSize,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "اندازه فونت",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .background(palette.accent.copy(alpha = 0.14f), RoundedCornerShape(50))
                                .padding(horizontal = 10.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "$pct٪",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = palette.accent
                            )
                        }
                    }

                    Slider(
                        value = sliderScale,
                        onValueChange = { sliderScale = it },
                        onValueChangeFinished = { onCommitFontScale(sliderScale) },
                        valueRange = UserPreferencesRepository.MIN_FONT_SCALE..UserPreferencesRepository.MAX_FONT_SCALE,
                        steps = 9,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accent,
                            activeTrackColor = palette.accent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_font_scale_slider")
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SETTINGS_FONT_PRESETS.forEach { (presetScale, label) ->
                            val selected = kotlin.math.abs(sliderScale - presetScale) < 0.03f
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    sliderScale = presetScale
                                    onCommitFontScale(presetScale)
                                },
                                label = { Text(label, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = palette.accent.copy(alpha = 0.18f),
                                    selectedLabelColor = palette.accent
                                ),
                                modifier = Modifier.testTag("settings_font_preset_$label")
                            )
                        }
                    }
                }

                // Compact Chat Preview
                val previewShape = RoundedCornerShape(14.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainer, previewShape)
                        .border(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), previewShape)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .background(palette.incomingBubble, RoundedCornerShape(12.dp, 12.dp, 12.dp, 4.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "سلام! فایل را بدون اینترنت بفرستم؟",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.incomingText
                            )
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .background(palette.outgoingBubble, RoundedCornerShape(12.dp, 12.dp, 4.dp, 12.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "بله حتماً، ارسال کن!",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.outgoingText
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsSecuritySection(
    settings: UserSettings,
    onOpenConnectionPassDialog: () -> Unit,
    onToggleConnectionPassword: (Boolean) -> Unit,
    onOpenAppLockDialog: () -> Unit,
    onToggleAppLock: (Boolean) -> Unit,
    onToggleReadReceipts: (Boolean) -> Unit,
    onToggleTypingIndicator: (Boolean) -> Unit,
    onToggleMeshRelay: (Boolean) -> Unit
) {
    val palette = LocalChatPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsGroupTitle(
            title = "امنیت و حریم خصوصی",
            icon = Icons.Filled.Security,
            accentColor = palette.accent
        )
        SettingsGroupCard {
            SettingsSwitchActionRow(
                icon = Icons.Filled.Lock,
                title = "رمز ارتباط مستقیم (P2P)",
                subtitle = if (settings.requireConnectionPassword) {
                    "درخواست رمز هنگام برقراری ارتباط"
                } else {
                    "اتصال بدون رمز با دستگاه‌های نزدیک"
                },
                statusChip = if (settings.requireConnectionPassword) "فعال" else null,
                checked = settings.requireConnectionPassword,
                onRowClick = onOpenConnectionPassDialog,
                onCheckedChange = onToggleConnectionPassword,
                modifier = Modifier.testTag("settings_connection_password_row")
            )
            SettingsRowDivider()
            SettingsSwitchActionRow(
                icon = Icons.Filled.Pin,
                title = "قفل برنامه (PIN)",
                subtitle = if (settings.appLockEnabled) {
                    "درخواست کد هنگام ورود به پیک"
                } else {
                    "ورود مستقیم بدون رمز"
                },
                statusChip = if (settings.appLockEnabled) "فعال" else null,
                checked = settings.appLockEnabled,
                onRowClick = onOpenAppLockDialog,
                onCheckedChange = onToggleAppLock,
                modifier = Modifier.testTag("settings_app_lock_row")
            )
            SettingsRowDivider()
            SettingsToggleRow(
                icon = Icons.Filled.MarkChatRead,
                title = "رسید خوانده شدن",
                subtitle = "نمایش تیک دوم آبی برای فرستنده",
                checked = settings.sendReadReceipts,
                onCheckedChange = onToggleReadReceipts,
                testTag = "settings_read_receipts_switch"
            )
            SettingsRowDivider()
            SettingsToggleRow(
                icon = Icons.Filled.Keyboard,
                title = "وضعیت تایپ و ضبط صدا",
                subtitle = "نمایش «در حال نوشتن» به مخاطب",
                checked = settings.shareTypingIndicator,
                onCheckedChange = onToggleTypingIndicator,
                testTag = "settings_typing_indicator_switch"
            )
            SettingsRowDivider()
            SettingsToggleRow(
                icon = Icons.Filled.WifiTethering,
                title = "همکاری در شبکه مش",
                subtitle = "ارسال ناشناس و رمزنگاری‌شده پیام سایرین",
                checked = settings.allowMeshRelay,
                onCheckedChange = onToggleMeshRelay,
                testTag = "settings_mesh_relay_switch"
            )
        }
    }
}

@Composable
internal fun SettingsDownloadsSection(
    settings: UserSettings,
    onToggleConfirmPrivate: (Boolean) -> Unit,
    onToggleConfirmRooms: (Boolean) -> Unit
) {
    val palette = LocalChatPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsGroupTitle(
            title = "دریافت فایل‌ها",
            icon = Icons.Filled.DownloadForOffline,
            accentColor = palette.accent
        )
        SettingsGroupCard {
            SettingsToggleRow(
                icon = Icons.Filled.PhoneLocked,
                title = "تایید دانلود در چت خصوصی",
                subtitle = "فایل‌ها فقط با زدن دکمه دانلود ذخیره شوند",
                checked = settings.confirmDownloadPrivate,
                onCheckedChange = onToggleConfirmPrivate,
                testTag = "settings_confirm_dl_private_switch"
            )
            SettingsRowDivider()
            SettingsToggleRow(
                icon = Icons.Filled.Groups,
                title = "تایید دانلود در گروه و کانال",
                subtitle = "رسانه‌های گروه فقط با تایید شما ذخیره شوند",
                checked = settings.confirmDownloadRooms,
                onCheckedChange = onToggleConfirmRooms,
                testTag = "settings_confirm_dl_rooms_switch"
            )
        }
    }
}

@Composable
internal fun SettingsCallsAudioSection(
    settings: UserSettings,
    onSelectVideoQuality: (VideoCallQuality) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onToggleCallRingtone: (Boolean) -> Unit,
    onToggleSoundEffects: (Boolean) -> Unit
) {
    val palette = LocalChatPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsGroupTitle(
            title = "تماس و صدا",
            icon = Icons.Filled.Call,
            accentColor = palette.accent
        )
        SettingsGroupCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Videocam,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "کیفیت تماس تصویری",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                VideoQualitySegmentedSelector(
                    selectedQuality = settings.videoCallQuality,
                    onSelect = onSelectVideoQuality
                )
            }
            SettingsRowDivider()
            SettingsToggleRow(
                icon = Icons.Filled.ScreenLockPortrait,
                title = "روشن ماندن صفحه در تماس",
                subtitle = "جلوگیری از خاموش شدن صفحه حین مکالمه",
                checked = settings.keepScreenOnInCalls,
                onCheckedChange = onToggleKeepScreenOn,
                testTag = "settings_keep_screen_on_switch"
            )
            SettingsRowDivider()
            SettingsToggleRow(
                icon = Icons.Filled.Call,
                title = "صدای زنگ تماس",
                subtitle = "زنگ ورودی، بوق انتظار و اعلان پایان تماس",
                checked = settings.callRingtoneEnabled,
                onCheckedChange = onToggleCallRingtone,
                testTag = "settings_call_ringtone_switch"
            )
            SettingsRowDivider()
            SettingsToggleRow(
                icon = Icons.Filled.NotificationsActive,
                title = "صدای ارتباط و بازی‌ها",
                subtitle = "افکت صوتی اتصال دستگاه‌ها و دعوت بازی",
                checked = settings.soundEffectsEnabled,
                onCheckedChange = onToggleSoundEffects,
                testTag = "settings_sound_effects_switch"
            )
        }
    }
}

@Composable
internal fun SettingsBotsSection(
    onOpenBotsHub: () -> Unit
) {
    val palette = LocalChatPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsGroupTitle(
            title = "ربات‌های گروهی",
            icon = Icons.Filled.SmartToy,
            accentColor = palette.accent
        )
        SettingsGroupCard {
            SettingsActionRow(
                icon = Icons.Filled.SmartToy,
                title = "مرکز ربات‌های گروهی",
                subtitle = "نصب، ساخت و مدیریت ربات‌های آفلاین گروه‌ها",
                trailingBadge = "\u200E.peykbot\u200E",
                onClick = onOpenBotsHub,
                modifier = Modifier.testTag("settings_bots_hub_button")
            )
        }
    }
}

@Composable
internal fun SettingsStorageSection(
    uiState: SettingsUiState,
    onClearCache: () -> Unit,
    onConfirmClearMedia: () -> Unit,
    onConfirmClearCalls: () -> Unit,
    onConfirmClearAll: () -> Unit
) {
    val palette = LocalChatPalette.current
    val stats = uiState.storageStats
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsGroupTitle(
            title = "حافظه و پاکسازی",
            icon = Icons.Filled.Storage,
            accentColor = palette.accent,
            trailingSummary = "${stats.chatCount} گفتگو • ${stats.messageCount} پیام"
        )
        SettingsGroupCard {
            StorageBreakdownSummary(
                stats = stats,
                isBusy = uiState.isBusyStorageOp,
                isRefreshing = uiState.isRefreshingStorage,
                accentColor = palette.accent
            )
            SettingsRowDivider()
            SettingsActionRow(
                icon = Icons.Filled.CleaningServices,
                title = "پاکسازی کش موقت",
                trailingBadge = ChatRepository.formatFileSize(stats.cacheBytes),
                enabled = !uiState.isBusyStorageOp,
                onClick = onClearCache,
                modifier = Modifier.testTag("settings_clear_cache_button")
            )
            SettingsRowDivider()
            SettingsActionRow(
                icon = Icons.Filled.FolderDelete,
                title = "پاکسازی فایل‌ها و رسانه‌ها",
                trailingBadge = ChatRepository.formatFileSize(stats.mediaBytes),
                enabled = !uiState.isBusyStorageOp,
                onClick = onConfirmClearMedia,
                modifier = Modifier.testTag("settings_clear_media_button")
            )
            SettingsRowDivider()
            SettingsActionRow(
                icon = Icons.Filled.DeleteSweep,
                title = "پاکسازی تاریخچه تماس‌ها",
                trailingBadge = if (stats.callLogCount > 0) "${stats.callLogCount}" else "خالی",
                enabled = !uiState.isBusyStorageOp && stats.callLogCount > 0,
                onClick = onConfirmClearCalls,
                modifier = Modifier.testTag("settings_clear_calls_button")
            )
            SettingsRowDivider()
            SettingsActionRow(
                icon = Icons.Filled.DeleteForever,
                title = "پاکسازی کامل داده‌ها",
                subtitle = "حذف همیشگی پیام‌ها، فایل‌ها و بازی‌ها",
                iconTint = MaterialTheme.colorScheme.error,
                titleColor = MaterialTheme.colorScheme.error,
                enabled = !uiState.isBusyStorageOp,
                onClick = onConfirmClearAll,
                modifier = Modifier.testTag("settings_clear_all_data_button")
            )
        }
    }
}

@Composable
internal fun SettingsInfoSection(
    onOpenPrivacyPolicy: () -> Unit,
    onResetTours: () -> Unit,
    onOpenUserGuide: () -> Unit,
    onRateOnCafeBazaar: () -> Unit
) {
    val palette = LocalChatPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsGroupTitle(
            title = "راهنما و اطلاعات",
            icon = Icons.Filled.Info,
            accentColor = palette.accent
        )
        SettingsGroupCard {
            SettingsActionRow(
                icon = Icons.Filled.PrivacyTip,
                title = "سیاست حریم خصوصی",
                subtitle = "۱۰۰٪ آفلاین، رمزنگاری‌شده و بدون سرور",
                trailingBadge = "۸ بند",
                onClick = onOpenPrivacyPolicy,
                modifier = Modifier.testTag("settings_privacy_policy_button")
            )
            SettingsRowDivider()
            SettingsActionRow(
                icon = Icons.Filled.TipsAndUpdates,
                title = "اجرای مجدد تورهای راهنما",
                subtitle = "نمایش دوباره معرفی بخش‌های برنامه",
                onClick = onResetTours,
                modifier = Modifier.testTag("settings_reset_tours_button")
            )
            SettingsRowDivider()
            SettingsActionRow(
                icon = Icons.AutoMirrored.Filled.MenuBook,
                title = "راهنمای گام‌به‌گام پیک",
                subtitle = "آموزش اتصال Wi-Fi Direct، تماس و بازی‌ها",
                onClick = onOpenUserGuide,
                modifier = Modifier.testTag("settings_open_guide_button")
            )
            SettingsRowDivider()
            SettingsActionRow(
                icon = Icons.Filled.StarRate,
                title = stringResource(R.string.rate_bazaar_settings_title),
                subtitle = stringResource(R.string.rate_bazaar_settings_subtitle),
                leadingBadge = {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF0EA960).copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_cafe_bazaar),
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                },
                onClick = onRateOnCafeBazaar,
                modifier = Modifier.testTag("settings_rate_bazaar_button")
            )
        }
    }
}
