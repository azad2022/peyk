package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Settings as SettingsIcon
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.StarRate
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.PeykDatabase
import com.example.ui.components.AnimatedDrawerRocket3DIcon
import com.example.ui.components.PeerAvatar
import com.example.ui.theme.AppDarkMode
import com.example.ui.theme.ChatVisualStyle
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import com.example.ui.viewmodel.HomeUiState

@Composable
internal fun HomeDrawerContent(
    uiState: HomeUiState,
    onCloseDrawer: () -> Unit,
    onEditProfile: () -> Unit,
    onOpenMyQr: () -> Unit,
    onToggleDarkMode: (AppDarkMode) -> Unit,
    onOpenChat: (String) -> Unit,
    onSelectTab: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenStyleDialog: () -> Unit,
    onOpenGamesHub: () -> Unit,
    onOpenUserGuide: () -> Unit,
    onRestartSpotlightTour: () -> Unit,
    onRateOnCafeBazaar: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val palette = LocalChatPalette.current
    val context = LocalContext.current

    ModalDrawerSheet(
        windowInsets = WindowInsets(0),
        drawerContainerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .width(308.dp)
            .fillMaxHeight()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Full-bleed atmospheric Drawer Profile Header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                palette.topBarContainer,
                                palette.topBarContainer.copy(alpha = 0.92f),
                                Color(0xFF102A43)
                            )
                        )
                    )
                    .drawBehind {
                        drawCircle(
                            color = palette.accent.copy(alpha = 0.16f),
                            radius = size.maxDimension * 0.52f,
                            center = Offset(size.width * 0.15f, size.height * 0.18f)
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.08f),
                            radius = size.maxDimension * 0.34f,
                            center = Offset(size.width * 0.88f, size.height * 0.82f),
                            style = Stroke(width = 1.5f)
                        )
                    }
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onEditProfile)
                                .testTag("drawer_avatar_button")
                        ) {
                            Box(
                                modifier = Modifier
                                    .border(2.dp, Color.White.copy(alpha = 0.72f), CircleShape)
                                    .padding(2.dp)
                            ) {
                                PeerAvatar(
                                    name = uiState.settings.displayName,
                                    colorIndex = 3,
                                    avatarPath = uiState.settings.avatarPath,
                                    useAppIconFallback = true,
                                    isOnline = uiState.wifiState.isWifiP2pEnabled,
                                    size = 68.dp
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(palette.accent)
                                    .border(1.5.dp, Color.White, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CameraAlt,
                                    contentDescription = "تغییر عکس پروفایل",
                                    tint = palette.onAccent,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.14f),
                                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.24f))
                            ) {
                                IconButton(
                                    onClick = onOpenMyQr,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("drawer_my_qr_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.QrCode2,
                                        contentDescription = "QR کد اکانت من",
                                        tint = Color.White
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.14f),
                                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.24f))
                            ) {
                                IconButton(
                                    onClick = {
                                        val nextDark = when (uiState.settings.darkMode) {
                                            AppDarkMode.DARK -> AppDarkMode.LIGHT
                                            else -> AppDarkMode.DARK
                                        }
                                        onToggleDarkMode(nextDark)
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = if (palette.isDark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                        contentDescription = "تغییر حالت شب و روز",
                                        tint = Color.White
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onEditProfile)
                            .padding(vertical = 4.dp)
                    ) {
                        Text(
                            text = uiState.settings.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "ویرایش پروفایل",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.White.copy(alpha = 0.12f),
                        border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.18f))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (uiState.activeConnection.isSocketConnected || uiState.wifiState.isWifiP2pEnabled) {
                                            OnlineGreen
                                        } else {
                                            Color(0xFFFFB74D)
                                        }
                                    )
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (uiState.activeConnection.isSocketConnected) {
                                    "متصل به ${uiState.activeConnection.peerName}"
                                } else {
                                    "شناسه دستگاه: ${uiState.wifiState.localDeviceName}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.9f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Scrollable Middle Navigation Menu
            val drawerItemColors = NavigationDrawerItemDefaults.colors(
                selectedContainerColor = palette.accent.copy(alpha = if (palette.isDark) 0.20f else 0.14f),
                selectedIconColor = palette.accent,
                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unselectedTextColor = MaterialTheme.colorScheme.onSurface
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                NavigationDrawerItem(
                    label = { Text("پیام‌های ذخیره شده", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    selected = false,
                    icon = { Icon(Icons.Filled.Bookmark, contentDescription = null) },
                    shape = RoundedCornerShape(14.dp),
                    colors = drawerItemColors,
                    onClick = {
                        onCloseDrawer()
                        onOpenChat(PeykDatabase.SAVED_MESSAGES_ID)
                    },
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                NavigationDrawerItem(
                    label = { Text("دستگاه‌های نزدیک", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    selected = uiState.selectedTab == 1,
                    icon = { Icon(Icons.Filled.Radar, contentDescription = null) },
                    shape = RoundedCornerShape(14.dp),
                    colors = drawerItemColors,
                    onClick = {
                        onCloseDrawer()
                        onSelectTab(1)
                    },
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                NavigationDrawerItem(
                    label = { Text("تنظیمات", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    selected = false,
                    icon = { Icon(Icons.Filled.SettingsIcon, contentDescription = null) },
                    shape = RoundedCornerShape(14.dp),
                    colors = drawerItemColors,
                    onClick = {
                        onCloseDrawer()
                        onOpenSettings()
                    },
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .testTag("drawer_settings")
                )

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                )

                NavigationDrawerItem(
                    label = {
                        val skinLabel = if (uiState.settings.chatVisualStyle == ChatVisualStyle.TELEGRAM) {
                            "ظاهر: تلگرام کلاسیک"
                        } else {
                            "ظاهر: واتساپ"
                        }
                        Text(skinLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    selected = false,
                    icon = { Icon(Icons.Filled.Palette, contentDescription = null) },
                    shape = RoundedCornerShape(14.dp),
                    colors = drawerItemColors,
                    onClick = {
                        onCloseDrawer()
                        onOpenStyleDialog()
                    },
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                NavigationDrawerItem(
                    label = { Text("بازی‌های دو و چندنفره", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    selected = false,
                    icon = { Icon(Icons.Filled.SportsEsports, contentDescription = null) },
                    shape = RoundedCornerShape(14.dp),
                    colors = drawerItemColors,
                    onClick = {
                        onCloseDrawer()
                        onOpenGamesHub()
                    },
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .testTag("drawer_games_hub")
                )
                NavigationDrawerItem(
                    label = { Text("راهنمای گام‌به‌گام", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    selected = false,
                    icon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null) },
                    shape = RoundedCornerShape(14.dp),
                    colors = drawerItemColors,
                    onClick = {
                        onCloseDrawer()
                        onOpenUserGuide()
                    },
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .testTag("drawer_user_guide")
                )
                NavigationDrawerItem(
                    label = { Text(stringResource(R.string.spotlight_restart_menu), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    selected = false,
                    icon = { Icon(Icons.Filled.TipsAndUpdates, contentDescription = null) },
                    shape = RoundedCornerShape(14.dp),
                    colors = drawerItemColors,
                    onClick = {
                        onCloseDrawer()
                        onRestartSpotlightTour()
                    },
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .testTag("drawer_restart_spotlight_tour")
                )
                NavigationDrawerItem(
                    label = { Text(stringResource(R.string.rate_bazaar_drawer_label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    selected = false,
                    icon = { Icon(Icons.Filled.StarRate, contentDescription = null) },
                    shape = RoundedCornerShape(14.dp),
                    colors = drawerItemColors,
                    onClick = {
                        onCloseDrawer()
                        onRateOnCafeBazaar()
                    },
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .testTag("drawer_rate_bazaar")
                )
            }

            // Pinned Footer at Bottom of Drawer (Borderless Developer Credit)
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 18.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        val openedTgApp = runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=azadazerakhsh")).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                            true
                        }.getOrDefault(false)
                        if (!openedTgApp) {
                            val openedWeb = runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/azadazerakhsh")).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                                true
                            }.getOrDefault(false)
                            if (!openedWeb) {
                                onShowMessage("ارتباط با توسعه‌دهنده در تلگرام: @azadazerakhsh")
                            }
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("drawer_developer_credit"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedDrawerRocket3DIcon(
                    accent = palette.accent,
                    isDark = palette.isDark,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "توسعه‌دهنده آزاد آذرخش",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "@azadazerakhsh • تلگرام",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = palette.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
