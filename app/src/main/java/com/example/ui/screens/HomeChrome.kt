package com.example.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.spotlight.SpotlightTourState
import com.example.ui.spotlight.spotlightTarget
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.YekanBakhDisplayFontFamily
import com.example.ui.viewmodel.HomeUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeTopBar(
    uiState: HomeUiState,
    activeSectionId: String,
    isSearchVisible: Boolean,
    spotlightState: SpotlightTourState,
    onOpenDrawer: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onStartTour: () -> Unit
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
                onClick = onOpenDrawer,
                modifier = Modifier
                    .spotlightTarget(spotlightState, "drawer_menu_button")
                    .testTag("drawer_menu_button")
            ) {
                Icon(Icons.Filled.Menu, contentDescription = "منو")
            }
        },
        title = {
            if (isSearchVisible) {
                TextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = {
                        Text(
                            "جستجو در چت‌ها...",
                            color = palette.topBarContent.copy(alpha = 0.7f)
                        )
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_search_input")
                )
            } else {
                Column {
                    Text(
                        text = "پیک",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = YekanBakhDisplayFontFamily,
                            fontWeight = FontWeight.ExtraBold
                        )
                    )
                    val subtitle = when {
                        uiState.activeConnection.isSocketConnected -> "متصل • ${uiState.activeConnection.peerName}"
                        uiState.wifiState.isDiscovering -> "در حال جستجوی دستگاه..."
                        uiState.wifiState.isConnected -> "متصل به گروه Wi-Fi Direct"
                        else -> "پیام‌رسان آفلاین Wi-Fi Direct"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.topBarContent.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        actions = {
            val showSectionTourIcon = !isSearchVisible &&
                uiState.settings.isPreferencesHydrated &&
                activeSectionId !in uiState.settings.completedSpotlightSections
            if (showSectionTourIcon) {
                IconButton(
                    onClick = onStartTour,
                    modifier = Modifier.testTag("home_spotlight_tour_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.TipsAndUpdates,
                        contentDescription = stringResource(R.string.spotlight_button_cd)
                    )
                }
            }
            IconButton(
                onClick = onToggleSearch,
                modifier = Modifier
                    .spotlightTarget(spotlightState, "home_search_button")
                    .testTag("home_search_button")
            ) {
                Icon(
                    imageVector = if (isSearchVisible) Icons.Filled.Close else Icons.Filled.Search,
                    contentDescription = "جستجو"
                )
            }
        }
    )
}

@Composable
internal fun HomeBottomBar(
    selectedTab: Int,
    spotlightState: SpotlightTourState,
    onSelectTab: (Int) -> Unit
) {
    val palette = LocalChatPalette.current
    val navItemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = palette.accent,
        selectedTextColor = palette.accent,
        indicatorColor = palette.accent.copy(alpha = if (palette.isDark) 0.22f else 0.15f),
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    )
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.navigationBarsPadding()
    ) {
        NavigationBarItem(
            selected = selectedTab == 0,
            onClick = { onSelectTab(0) },
            icon = { Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null) },
            label = {
                Text(
                    "چت‌ها",
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 13.sp
                )
            },
            colors = navItemColors,
            modifier = Modifier
                .spotlightTarget(spotlightState, "tab_chats")
                .testTag("tab_chats")
        )
        NavigationBarItem(
            selected = selectedTab == 1,
            onClick = { onSelectTab(1) },
            icon = { Icon(Icons.Outlined.Devices, contentDescription = null) },
            label = {
                Text(
                    "دستگاه‌های نزدیک",
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 13.sp
                )
            },
            colors = navItemColors,
            modifier = Modifier
                .spotlightTarget(spotlightState, "tab_nearby")
                .testTag("tab_nearby")
        )
        NavigationBarItem(
            selected = selectedTab == 2,
            onClick = { onSelectTab(2) },
            icon = { Icon(Icons.Outlined.Phone, contentDescription = null) },
            label = {
                Text(
                    "تماس‌ها",
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 13.sp
                )
            },
            colors = navItemColors,
            modifier = Modifier
                .spotlightTarget(spotlightState, "tab_calls")
                .testTag("tab_calls")
        )
    }
}

@Composable
internal fun HomeFabMenu(
    expanded: Boolean,
    spotlightState: SpotlightTourState,
    onExpandChange: (Boolean) -> Unit,
    onCreateGroup: () -> Unit,
    onCreateChannel: () -> Unit,
    onScanNearby: () -> Unit,
    onOpenQrScanner: () -> Unit
) {
    val palette = LocalChatPalette.current
    Box {
        FloatingActionButton(
            onClick = { onExpandChange(true) },
            containerColor = palette.fabContainer,
            contentColor = palette.fabContent,
            shape = CircleShape,
            modifier = Modifier
                .spotlightTarget(spotlightState, "scan_peers_fab")
                .testTag("scan_peers_fab")
        ) {
            Icon(
                imageVector = Icons.Filled.Edit,
                contentDescription = "ایجاد گروه یا کانال"
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandChange(false) },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            DropdownMenuItem(
                text = { Text("گروه جدید") },
                leadingIcon = { Icon(Icons.Filled.Groups, contentDescription = null) },
                onClick = {
                    onExpandChange(false)
                    onCreateGroup()
                }
            )
            DropdownMenuItem(
                text = { Text("کانال جدید") },
                leadingIcon = { Icon(Icons.Filled.Campaign, contentDescription = null) },
                onClick = {
                    onExpandChange(false)
                    onCreateChannel()
                }
            )
            DropdownMenuItem(
                text = { Text("اسکن دستگاه‌های نزدیک") },
                leadingIcon = { Icon(Icons.Filled.Radar, contentDescription = null) },
                onClick = {
                    onExpandChange(false)
                    onScanNearby()
                }
            )
            DropdownMenuItem(
                text = { Text("اسکن QR کد") },
                leadingIcon = { Icon(Icons.Filled.QrCodeScanner, contentDescription = null) },
                onClick = {
                    onExpandChange(false)
                    onOpenQrScanner()
                },
                modifier = Modifier.testTag("fab_menu_qr_scanner")
            )
        }
    }
}
