package com.example.ui.components

import android.net.wifi.p2p.WifiP2pDevice
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.p2p.WifiDirectCompatibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.spotlight.SpotlightTourState
import com.example.ui.spotlight.spotlightTarget
import com.example.ui.theme.CallRejectRed
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import com.example.ui.viewmodel.HomeUiState
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NearbyPeersRadarSection(
    uiState: HomeUiState,
    hasPermissions: Boolean,
    onRequestPermissions: () -> Unit,
    onDiscoverPeers: () -> Unit,
    onConnectPeer: (WifiP2pDevice) -> Unit,
    onCreateHostGroup: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenActiveChat: (String) -> Unit,
    onCancelConnect: () -> Unit = {},
    spotlightState: SpotlightTourState? = null
) {
    val palette = LocalChatPalette.current
    val infinite = rememberInfiniteTransition(label = "nearby_hud")
    val pulseAlpha by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(950, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )
    val planeSway by infinite.animateFloat(
        initialValue = -6f,
        targetValue = 6f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "planeSway"
    )
    val radarSpin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = LinearEasing)
        ),
        label = "radarSpin"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("nearby_peers_list"),
        contentPadding = PaddingValues(top = 0.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Borderless, Cardless 3D Paper Squadron Airspace Integrated Directly into App Theme
        item {
            val isSocketConnected = uiState.activeConnection.isSocketConnected && uiState.activeConnection.peerId != null
            val isWifiConnected = uiState.wifiState.isConnected
            val isWifiPendingSocket = isWifiConnected && !uiState.wifiState.isGroupOwner && !isSocketConnected
            val isConnected = isSocketConnected || isWifiConnected
            val isDiscovering = uiState.wifiState.isDiscovering
            val activeGlow = when {
                !hasPermissions -> Color(0xFFF59E0B)
                uiState.scanReadiness.isVpnActive -> CallRejectRed
                !uiState.scanReadiness.isGpsLocationEnabled -> Color(0xFFF59E0B)
                isConnected -> OnlineGreen
                else -> palette.accent
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                palette.topBarContainer.copy(alpha = if (palette.isDark) 0.14f else 0.055f),
                                Color.Transparent
                            )
                        )
                    )
                    .testTag("nearby_3d_radar_card")
            ) {
                // Interactive 3D Origami Paper Rockets Airspace (Transparent Backdrop!)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(236.dp)
                        .then(if (spotlightState != null) Modifier.spotlightTarget(spotlightState, "nearby_3d_stage") else Modifier)
                ) {
                    AerialPaperFleet3DStage(
                        accent = palette.accent,
                        isDark = palette.isDark,
                        isDiscovering = isDiscovering,
                        isConnected = isConnected,
                        peersCount = uiState.wifiState.peers.size,
                        onStageTap = {
                            if (hasPermissions) onDiscoverPeers() else onRequestPermissions()
                        }
                    )

                    // Floating Native M3 Telemetry Pills
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                            border = BorderStroke(1.dp, activeGlow.copy(alpha = 0.38f)),
                            tonalElevation = 2.dp
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                !hasPermissions -> Color(0xFFF59E0B)
                                                uiState.scanReadiness.isVpnActive -> CallRejectRed
                                                !uiState.scanReadiness.isGpsLocationEnabled -> Color(0xFFF59E0B)
                                                isSocketConnected -> OnlineGreen
                                                isWifiPendingSocket -> OnlineGreen.copy(alpha = pulseAlpha)
                                                isWifiConnected -> OnlineGreen
                                                isDiscovering -> palette.accent.copy(alpha = pulseAlpha)
                                                uiState.wifiState.isWifiP2pEnabled -> OnlineGreen
                                                else -> Color(0xFFF59E0B)
                                            }
                                        )
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        !hasPermissions -> "نیازمند دسترسی"
                                        uiState.scanReadiness.isVpnActive -> "تداخل VPN"
                                        !uiState.scanReadiness.isGpsLocationEnabled -> "GPS خاموش"
                                        isSocketConnected -> "اسکادران متصل"
                                        isWifiPendingSocket -> "لینک وای‌فای • اتصال سوکت..."
                                        isWifiConnected && uiState.wifiState.isGroupOwner -> "برج میزبان فعال"
                                        isDiscovering -> "در حال گشت‌زنی و اسکن..."
                                        uiState.wifiState.isWifiP2pEnabled -> "آماده پرواز و جستجو"
                                        else -> "وای‌فای خاموش"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            tonalElevation = 2.dp,
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            Text(
                                text = uiState.wifiState.localDeviceName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Seamless Native Status & Controls Dock Directly on App Surface
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = uiState.wifiState.statusMessage,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (uiState.wifiState.isGroupOwner &&
                        (uiState.wifiState.hostFrequencyMhz > 0 || uiState.wifiState.hostNetworkName.isNotBlank())
                    ) {
                        Spacer(modifier = Modifier.height(6.dp))
                        val bandLabel = WifiDirectCompatibility.describeFrequencyBand(uiState.wifiState.hostFrequencyMhz)
                            .ifBlank { "2.4 GHz" }
                        val hostSummary = listOfNotNull(
                            "باند $bandLabel",
                            uiState.wifiState.hostNetworkName.takeIf { it.isNotBlank() }
                        ).joinToString(" • ")
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = OnlineGreen.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, OnlineGreen.copy(alpha = 0.35f)),
                            modifier = Modifier.testTag("nearby_host_band_chip")
                        ) {
                            Text(
                                text = hostSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = OnlineGreen,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (uiState.scanReadiness.isVpnActive || !uiState.scanReadiness.isGpsLocationEnabled) {
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (uiState.scanReadiness.isVpnActive) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = CallRejectRed.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, CallRejectRed.copy(alpha = 0.45f)),
                                    modifier = Modifier.testTag("nearby_vpn_warning_chip")
                                ) {
                                    Text(
                                        text = "VPN روشن است (باید خاموش شود)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            if (!uiState.scanReadiness.isGpsLocationEnabled) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color(0xFFF59E0B).copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.45f)),
                                    modifier = Modifier.testTag("nearby_gps_warning_chip")
                                ) {
                                    Text(
                                        text = "GPS خاموش است",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (palette.isDark) Color(0xFFFBBF24) else Color(0xFFB45309),
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (!hasPermissions) {
                        Button(
                            onClick = onRequestPermissions,
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = palette.onAccent
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .then(if (spotlightState != null) Modifier.spotlightTarget(spotlightState, "grant_wifi_permission_button") else Modifier)
                                .testTag("grant_wifi_permission_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Security,
                                contentDescription = null,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "اعطای دسترسی جستجوی Wi-Fi Direct",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onDiscoverPeers,
                                shape = RoundedCornerShape(16.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accent,
                                    contentColor = palette.onAccent
                                ),
                                modifier = Modifier
                                    .weight(1.1f)
                                    .heightIn(min = 48.dp)
                                    .then(if (spotlightState != null) Modifier.spotlightTarget(spotlightState, "discover_peers_button") else Modifier)
                                    .testTag("discover_peers_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .graphicsLayer {
                                            rotationZ = if (isDiscovering) radarSpin else planeSway - 18f
                                        }
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isDiscovering) "در حال جستجو..." else "پویش هوایی",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            val showDisconnectButton = uiState.wifiState.isConnected ||
                                (uiState.activeConnection.isSocketConnected && uiState.activeConnection.peerId != null)
                            OutlinedButton(
                                onClick = if (showDisconnectButton) onDisconnect else onCreateHostGroup,
                                shape = RoundedCornerShape(16.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (showDisconnectButton) CallRejectRed.copy(alpha = 0.55f)
                                    else palette.accent.copy(alpha = 0.45f)
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = if (showDisconnectButton) CallRejectRed else palette.accent
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .then(if (spotlightState != null) Modifier.spotlightTarget(spotlightState, "host_or_disconnect_button") else Modifier)
                                    .testTag("host_or_disconnect_button")
                            ) {
                                Icon(
                                    imageVector = if (showDisconnectButton) {
                                        Icons.Filled.LinkOff
                                    } else {
                                        Icons.Filled.Hub
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (showDisconnectButton) "قطع اتصال" else "ایجاد میزبان",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.38f)
                    )
                }
            }
        }

        // 2. Active Peer Socket Banner (if currently connected)
        if (uiState.activeConnection.isSocketConnected && uiState.activeConnection.peerId != null) {
            item {
                val peerId = uiState.activeConnection.peerId
                AnimatedVisibility(
                    visible = true,
                    enter = fadeIn() + slideInVertically { it / 2 }
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = OnlineGreen.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, OnlineGreen.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenActiveChat(peerId) }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PeerAvatar(
                                name = uiState.activeConnection.peerName,
                                colorIndex = 1,
                                isOnline = true,
                                size = 48.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = uiState.activeConnection.peerName,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val ipSuffix = uiState.activeConnection.peerIp?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                                Text(
                                    text = "متصل و آماده گفتگو$ipSuffix",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OnlineGreen,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = { onOpenActiveChat(peerId) },
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = OnlineGreen,
                                    contentColor = Color(0xFF042914)
                                ),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(
                                    text = "باز کردن چت",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Roster Header + Live Connecting Banner
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "دستگاه‌های شناسایی شده (${uiState.wifiState.peers.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (uiState.wifiState.isDiscovering) {
                        Text(
                            text = "دریافت سیگنال...",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.accent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (!uiState.wifiState.connectingPeerAddress.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = palette.accent.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.38f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("connecting_peer_banner")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = palette.accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "در حال ارسال درخواست و برقراری اتصال با ${uiState.wifiState.connectingPeerName ?: "دستگاه مقابل"}...",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            TextButton(
                                onClick = onCancelConnect,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("cancel_connect_banner_button")
                            ) {
                                Text(
                                    text = "لغو",
                                    color = CallRejectRed,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Empty Guide Cards OR Found Device List
        if (uiState.wifiState.peers.isEmpty()) {
            item {
                FlightEmptyAirspaceDeck(
                    accent = palette.accent,
                    onDualScanClick = {
                        if (hasPermissions) onDiscoverPeers() else onRequestPermissions()
                    },
                    onHostTowerClick = {
                        if (hasPermissions) onCreateHostGroup() else onRequestPermissions()
                    },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        } else {
            val activeSocketPeerId = uiState.activeConnection.peerId
            val connectingAddr = uiState.wifiState.connectingPeerAddress
            items(uiState.wifiState.peers, key = { it.deviceAddress }) { device ->
                val isPeerConnecting = connectingAddr != null && connectingAddr == device.deviceAddress
                PeerDevice3DCard(
                    device = device,
                    accent = palette.accent,
                    isConnecting = isPeerConnecting,
                    onAction = {
                        when (device.status) {
                            WifiP2pDevice.CONNECTED -> {
                                if (uiState.activeConnection.isSocketConnected && !activeSocketPeerId.isNullOrBlank()) {
                                    onOpenActiveChat(activeSocketPeerId)
                                } else {
                                    onConnectPeer(device)
                                }
                            }
                            else -> onConnectPeer(device)
                        }
                    },
                    onCancelConnect = onCancelConnect,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }

        // 5. Collapsible Live P2P Diagnostics Card
        item {
            P2pDiagnosticsCard(
                uiState = uiState,
                accent = palette.accent,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }
}

@Composable
private fun FlightEmptyAirspaceDeck(
    accent: Color,
    onDualScanClick: () -> Unit,
    onHostTowerClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalChatPalette.current
    val recommendedBadgeColor = if (palette.isDark) OnlineGreen else Color(0xFF0E8F4E)
    val hostAccentColor = if (palette.isDark) Color(0xFF8B9CFF) else Color(0xFF5568E8)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Max)
            .testTag("nearby_connection_methods_row"),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AirspaceGuideMethodCard(
            stepLabel = "روش ۱",
            badgeText = "پیشنهادی",
            title = "پویش دوتایی",
            description = "روی هر دو گوشی «پویش هوایی» را بزنید و پس از دیدن یکدیگر، اتصال را تایید کنید.",
            actionLabel = "شروع پویش",
            icon = Icons.Filled.FlightTakeoff,
            accentColor = accent,
            badgeColor = recommendedBadgeColor,
            isRecommended = true,
            isDark = palette.isDark,
            onClick = onDualScanClick,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .testTag("nearby_dual_scan_card")
        )

        AirspaceGuideMethodCard(
            stepLabel = "روش ۲",
            badgeText = "گروهی",
            title = "برج میزبان",
            description = "برای اتصال چند گوشی: یکی «ایجاد میزبان» و بقیه پویش بزنند.",
            actionLabel = "فعال‌سازی میزبان",
            icon = Icons.Filled.Hub,
            accentColor = hostAccentColor,
            badgeColor = hostAccentColor,
            isRecommended = false,
            isDark = palette.isDark,
            onClick = onHostTowerClick,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .testTag("nearby_host_tower_card")
        )
    }
}

@Composable
private fun AirspaceGuideMethodCard(
    stepLabel: String,
    badgeText: String,
    title: String,
    description: String,
    actionLabel: String,
    icon: ImageVector,
    accentColor: Color,
    badgeColor: Color,
    isRecommended: Boolean,
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardContainer = if (isDark) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        MaterialTheme.colorScheme.surface
    }
    val borderColor = if (isRecommended) {
        accentColor.copy(alpha = if (isDark) 0.44f else 0.36f)
    } else {
        accentColor.copy(alpha = if (isDark) 0.28f else 0.22f)
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = cardContainer,
        tonalElevation = if (isDark) 3.dp else 1.dp,
        shadowElevation = if (isDark) 0.dp else 2.dp,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                accentColor.copy(alpha = if (isDark) 0.11f else 0.06f),
                                Color.Transparent,
                                accentColor.copy(alpha = if (isDark) 0.04f else 0.02f)
                            )
                        )
                    )
                    val cornerCenter = Offset(size.width * 0.85f, size.height * 0.14f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = if (isDark) 0.16f else 0.09f),
                                Color.Transparent
                            ),
                            center = cornerCenter,
                            radius = size.minDimension * 0.72f
                        ),
                        radius = size.minDimension * 0.72f,
                        center = cornerCenter
                    )
                    drawCircle(
                        color = accentColor.copy(alpha = if (isDark) 0.08f else 0.06f),
                        radius = size.minDimension * 0.36f,
                        center = cornerCenter,
                        style = Stroke(width = 1.dp.toPx())
                    )
                }
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    accentColor.copy(alpha = if (isDark) 0.28f else 0.18f),
                                    accentColor.copy(alpha = if (isDark) 0.12f else 0.08f)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = badgeColor.copy(alpha = if (isDark) 0.16f else 0.11f),
                    border = BorderStroke(1.dp, badgeColor.copy(alpha = if (isDark) 0.42f else 0.30f))
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(5.dp))

            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp
            )

            Spacer(modifier = Modifier.weight(1f, fill = true))
            Spacer(modifier = Modifier.height(12.dp))

            HorizontalDivider(
                thickness = 0.75.dp,
                color = accentColor.copy(alpha = if (isDark) 0.18f else 0.14f)
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stepLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun P2pDiagnosticsCard(
    uiState: HomeUiState,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val palette = LocalChatPalette.current
    val clipboard = LocalClipboardManager.current
    var expanded by remember { mutableStateOf(false) }
    var copiedFeedback by remember { mutableStateOf(false) }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(2000L)
            copiedFeedback = false
        }
    }

    val wifi = uiState.wifiState
    val readiness = uiState.scanReadiness
    val conn = uiState.activeConnection
    val summaryReport = remember(wifi, readiness, conn) {
        buildString {
            appendLine("=== PEYK Wi-Fi Direct Diagnostics ===")
            appendLine("Device: ${wifi.localDeviceName} (${wifi.localDeviceAddress.ifBlank { "unknown" }})")
            appendLine("SDK=${android.os.Build.VERSION.SDK_INT} | Model=${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
            appendLine("P2P: supported=${wifi.isSupported}, enabled=${wifi.isWifiP2pEnabled}, discovering=${wifi.isDiscovering}")
            appendLine("Readiness: perms=${readiness.hasAllPermissions}, gps=${readiness.isGpsLocationEnabled}, wifi=${readiness.isWifiEnabled}, vpn=${readiness.isVpnActive}")
            appendLine("Group: connected=${wifi.isConnected}, isGO=${wifi.isGroupOwner}, goIp=${wifi.groupOwnerIp ?: "-"}, ssid=${wifi.hostNetworkName.ifBlank { "-" }}, freq=${wifi.hostFrequencyMhz}")
            appendLine("Socket: connected=${conn.isSocketConnected}, peerId=${conn.peerId ?: "-"}, peerIp=${conn.peerIp ?: "-"}, peersCount=${wifi.peers.size}")
            appendLine("Status: ${wifi.statusMessage}")
            appendLine("--- Logs (${wifi.diagnosticLogs.size}) ---")
            wifi.diagnosticLogs.forEach { appendLine(it) }
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = if (palette.isDark) 0.72f else 0.9f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("p2p_diagnostics_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.BugReport,
                    contentDescription = "گزارش زنده عیب‌یابی شبکه",
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "گزارش زنده عیب‌یابی شبکه (${wifi.diagnosticLogs.size})",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "بستن گزارش" else "باز کردن گزارش",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "دستگاه: ${wifi.localDeviceName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "نقش: ${if (wifi.isGroupOwner) "میزبان (GO)" else if (wifi.isConnected) "کلاینت" else "آماده"} • سوکت: ${if (conn.isSocketConnected) "متصل (${conn.peerIp ?: "-"})" else "غیرمتصل"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(summaryReport))
                                copiedFeedback = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("copy_p2p_diagnostics_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (copiedFeedback) "کپی شد ✓" else "کپی گزارش",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (wifi.diagnosticLogs.isEmpty()) {
                        Text(
                            text = "هنوز رویدادی ثبت نشده است؛ دکمه «پویش هوایی» یا «ایجاد میزبان» را بزنید.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.padding(10.dp)
                            ) {
                                wifi.diagnosticLogs.asReversed().forEach { line ->
                                    Text(
                                        text = line,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.5.sp,
                                            lineHeight = 15.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PeerDevice3DCard(
    device: WifiP2pDevice,
    accent: Color,
    isConnecting: Boolean = false,
    onAction: () -> Unit,
    onCancelConnect: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isConnected = device.status == WifiP2pDevice.CONNECTED
    val isInvited = device.status == WifiP2pDevice.INVITED
    val showConnectingSpinner = isConnecting && !isConnected && !isInvited
    val highlight = when {
        isConnected -> OnlineGreen
        isInvited -> Color(0xFFF59E0B)
        showConnectingSpinner -> accent
        else -> accent
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 4.dp,
        shadowElevation = 3.dp,
        border = BorderStroke(1.dp, highlight.copy(alpha = if (isConnected || showConnectingSpinner) 0.55f else 0.22f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("peer_card_${device.deviceAddress}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            highlight.copy(alpha = 0.08f),
                            Color.Transparent
                        )
                    )
                )
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PeerAvatar(
                name = device.deviceName.ifBlank { "Device" },
                colorIndex = device.deviceAddress.hashCode(),
                isOnline = isConnected,
                size = 48.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.deviceName.ifBlank { "دستگاه ناشناس" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = null,
                        tint = highlight,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = peerDeviceStatusLabel(
                            status = device.status,
                            isHostDevice = device.isGroupOwner,
                            isConnecting = showConnectingSpinner
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            isConnected -> OnlineGreen
                            showConnectingSpinner -> accent
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            val palette = LocalChatPalette.current
            Button(
                onClick = {
                    if (showConnectingSpinner) {
                        onCancelConnect()
                    } else {
                        onAction()
                    }
                },
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = highlight,
                    contentColor = when {
                        isConnected -> Color(0xFF042914)
                        isInvited -> Color(0xFF1F1600)
                        else -> palette.onAccent
                    }
                ),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                if (showConnectingSpinner) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = palette.onAccent,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = when {
                        isConnected -> "متصل"
                        isInvited -> "لغو دعوت"
                        showConnectingSpinner -> "در حال اتصال..."
                        else -> "اتصال"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun peerDeviceStatusLabel(
    status: Int,
    isHostDevice: Boolean = false,
    isConnecting: Boolean = false
): String = when {
    status == WifiP2pDevice.CONNECTED -> "متصل"
    status == WifiP2pDevice.INVITED -> "دعوت ارسال شده"
    isConnecting -> "در حال ارسال درخواست اتصال..."
    status == WifiP2pDevice.FAILED -> "ناموفق (تلاش مجدد)"
    status == WifiP2pDevice.AVAILABLE && isHostDevice -> "میزبان گروه (GO) • آماده اتصال"
    status == WifiP2pDevice.AVAILABLE -> "آماده اتصال"
    else -> "غیرفعال"
}
