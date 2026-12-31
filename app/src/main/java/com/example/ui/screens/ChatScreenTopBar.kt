package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.MessageEntity
import com.example.ui.components.PeerAvatar
import com.example.ui.spotlight.PeykSpotlightSections
import com.example.ui.spotlight.SpotlightTourState
import com.example.ui.spotlight.spotlightTarget
import com.example.ui.theme.ChatVisualStyle
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import com.example.ui.viewmodel.ChatUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatTopBar(
    uiState: ChatUiState,
    visualStyle: ChatVisualStyle,
    spotlightState: SpotlightTourState,
    isPreferencesHydrated: Boolean,
    completedSpotlightSections: Set<String>,
    showOverflowMenu: Boolean,
    onOverflowMenuChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onToggleSearch: (Boolean) -> Unit,
    onOpenChatInfo: () -> Unit,
    onLaunchCall: (Boolean) -> Unit,
    onOpenGames: () -> Unit,
    onToggleSilentMode: () -> Unit,
    onOpenPluginTools: () -> Unit,
    onToggleVisualStyle: () -> Unit,
    onRestartSpotlight: () -> Unit,
    onOpenClearHistory: () -> Unit
) {
    val palette = LocalChatPalette.current
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = palette.topBarContainer,
            titleContentColor = palette.topBarContent,
            navigationIconContentColor = palette.topBarContent,
            actionIconContentColor = palette.topBarContent
        ),
        navigationIcon = {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("chat_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
            }
        },
        title = {
            if (uiState.isSearchActive) {
                TextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = {
                        Text("جستجو در گفتگو...", color = palette.topBarContent.copy(alpha = 0.7f))
                    },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedTextColor = palette.topBarContent,
                        unfocusedTextColor = palette.topBarContent,
                        cursorColor = Color.White,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = !uiState.isSavedMessages) { onOpenChatInfo() }
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                        .spotlightTarget(spotlightState, "chat_header_info_button")
                        .testTag("chat_header_info_button")
                ) {
                    Box(
                        modifier = Modifier
                            .border(1.2.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                            .padding(1.5.dp)
                    ) {
                        PeerAvatar(
                            name = uiState.chat?.displayName ?: "پیک",
                            colorIndex = uiState.chat?.avatarColorIndex ?: 0,
                            avatarPath = uiState.chat?.avatarPath,
                            isSavedMessages = uiState.isSavedMessages,
                            isOnline = uiState.isPeerOnline && !uiState.isGroupOrChannel,
                            size = 40.dp
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (uiState.isGroup) {
                                Icon(
                                    Icons.Filled.Groups,
                                    contentDescription = null,
                                    tint = palette.topBarContent.copy(alpha = 0.9f),
                                    modifier = Modifier.padding(end = 5.dp).size(16.dp)
                                )
                            } else if (uiState.isChannel) {
                                Icon(
                                    Icons.Filled.Campaign,
                                    contentDescription = null,
                                    tint = palette.topBarContent.copy(alpha = 0.9f),
                                    modifier = Modifier.padding(end = 5.dp).size(16.dp)
                                )
                            }
                            Text(
                                text = uiState.chat?.displayName ?: "گفتگو",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val memberTotal = uiState.members.size.coerceAtLeast(uiState.chat?.memberCount ?: 1)
                        val typingMatchesChat = uiState.connection.typingChatId.isNotBlank() &&
                            uiState.connection.typingChatId == uiState.chat?.peerId
                        val subtitle = when {
                            uiState.isSavedMessages -> "فضای شخصی و ذخیره فایل"
                            uiState.isChannel -> "$memberTotal مشترک • کانال"
                            uiState.isGroup && typingMatchesChat && uiState.connection.isPeerTyping -> "در حال نوشتن..."
                            uiState.isGroup -> "$memberTotal عضو • گروه"
                            typingMatchesChat && uiState.connection.isPeerRecordingVoice && uiState.isDirectOnline -> "در حال ضبط پیام صوتی..."
                            typingMatchesChat && uiState.connection.isPeerTyping && uiState.isDirectOnline -> "در حال نوشتن..."
                            uiState.isDirectOnline -> "آنلاین • اتصال مستقیم"
                            uiState.isMeshRelayOnline -> "آنلاین • از طریق ${uiState.reachability?.viaPeerName ?: "شبکه مش"}"
                            else -> "آماده ارسال خودکار در شبکه مش"
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (uiState.isPeerOnline && !uiState.isSavedMessages && !uiState.isGroupOrChannel) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(OnlineGreen)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (uiState.isPeerOnline && !uiState.isSavedMessages) {
                                    Color(0xFFBDFCC9)
                                } else {
                                    palette.topBarContent.copy(alpha = 0.85f)
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        actions = {
            if (uiState.isSearchActive) {
                IconButton(onClick = { onToggleSearch(false) }) {
                    Icon(Icons.Filled.Close, contentDescription = "بستن جستجو")
                }
            } else {
                if (!uiState.isSavedMessages && !uiState.isGroupOrChannel) {
                    IconButton(
                        onClick = { onLaunchCall(false) },
                        modifier = Modifier
                            .spotlightTarget(spotlightState, "chat_voice_call_button")
                            .testTag("chat_voice_call_button")
                    ) {
                        Icon(Icons.Filled.Call, contentDescription = "تماس صوتی")
                    }
                    IconButton(
                        onClick = { onLaunchCall(true) },
                        modifier = Modifier.testTag("chat_video_call_button")
                    ) {
                        Icon(Icons.Filled.Videocam, contentDescription = "تماس تصویری")
                    }
                }
                if (!uiState.isSavedMessages && !uiState.isChannel) {
                    IconButton(
                        onClick = onOpenGames,
                        modifier = Modifier
                            .spotlightTarget(spotlightState, "chat_games_button")
                            .testTag("chat_games_button")
                    ) {
                        Icon(Icons.Filled.SportsEsports, contentDescription = "بازی دو یا چندنفره")
                    }
                }
                Box {
                    IconButton(
                        onClick = { onOverflowMenuChange(true) },
                        modifier = Modifier
                            .spotlightTarget(spotlightState, "chat_more_menu")
                            .testTag("chat_more_menu")
                    ) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "گزینه‌های بیشتر")
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { onOverflowMenuChange(false) },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        if (!uiState.isSavedMessages) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        when {
                                            uiState.isChannel -> "مدیریت و تنظیمات کانال"
                                            uiState.isGroup -> "تنظیمات و اعضای گروه"
                                            else -> "تنظیمات و فایل‌های مخاطب"
                                        }
                                    )
                                },
                                onClick = {
                                    onOverflowMenuChange(false)
                                    onOpenChatInfo()
                                }
                            )
                        }
                        if (uiState.isGroupOrChannel) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (uiState.isSilentMode) {
                                            "ارسال پیام بی‌صدا: فعال"
                                        } else {
                                            "ارسال پیام بی‌صدا: غیرفعال"
                                        }
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (uiState.isSilentMode) {
                                            Icons.Filled.NotificationsOff
                                        } else {
                                            Icons.Outlined.Notifications
                                        },
                                        contentDescription = null,
                                        tint = if (uiState.isSilentMode) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    onOverflowMenuChange(false)
                                    onToggleSilentMode()
                                },
                                modifier = Modifier.testTag("menu_silent_mode_item")
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("جستجو در پیام‌ها") },
                            onClick = {
                                onOverflowMenuChange(false)
                                onToggleSearch(true)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("ابزارهای افزونه") },
                            onClick = {
                                onOverflowMenuChange(false)
                                onOpenPluginTools()
                            },
                            modifier = Modifier.testTag("menu_plugin_tools_item")
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (visualStyle == ChatVisualStyle.TELEGRAM) {
                                        "تغییر به ظاهر واتساپ"
                                    } else {
                                        "تغییر به ظاهر تلگرام"
                                    }
                                )
                            },
                            onClick = {
                                onOverflowMenuChange(false)
                                onToggleVisualStyle()
                            }
                        )
                        if (isPreferencesHydrated && PeykSpotlightSections.CHAT_ROOM !in completedSpotlightSections) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.spotlight_restart_menu)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.TipsAndUpdates,
                                        contentDescription = null,
                                        tint = palette.accent
                                    )
                                },
                                onClick = {
                                    onOverflowMenuChange(false)
                                    onRestartSpotlight()
                                },
                                modifier = Modifier.testTag("chat_spotlight_tour_menu_item")
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("پاک کردن تاریخچه چت") },
                            onClick = {
                                onOverflowMenuChange(false)
                                onOpenClearHistory()
                            }
                        )
                    }
                }
            }
        }
    )
}

@Composable
internal fun ChatPinnedMessageBanner(
    pinned: MessageEntity?,
    onJumpToPinned: (MessageEntity) -> Unit,
    onUnpin: (MessageEntity) -> Unit
) {
    val palette = LocalChatPalette.current
    AnimatedVisibility(visible = pinned != null) {
        if (pinned != null) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onJumpToPinned(pinned) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(28.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(palette.accent)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "پیام پین شده",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = palette.accent
                        )
                        Text(
                            text = pinned.content.ifBlank { pinned.fileName ?: "رسانه" },
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { onUnpin(pinned) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PushPin,
                            contentDescription = "برداشتن پین",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
