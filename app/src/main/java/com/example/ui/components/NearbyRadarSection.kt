package com.example.ui.components

import android.net.wifi.p2p.WifiP2pDevice
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import com.example.ui.viewmodel.HomeUiState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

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
    onOpenActiveChat: (String) -> Unit
) {
    val palette = LocalChatPalette.current
    val infinite = rememberInfiniteTransition(label = "nearby3d")

    val sweepAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (uiState.wifiState.isDiscovering) 2400 else 6500,
                easing = LinearEasing
            )
        ),
        label = "sweepAngle"
    )
    val ripplePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = LinearEasing)
        ),
        label = "ripplePhase"
    )
    val floatOffset by infinite.animateFloat(
        initialValue = -6f,
        targetValue = 6f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "floatY"
    )
    val tiltOscillation by infinite.animateFloat(
        initialValue = -5f,
        targetValue = 5f,
        animationSpec = infiniteRepeatable(
            animation = tween(3600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "tilt3d"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("nearby_peers_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            val stageBgBrush = if (palette.isDark) {
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF101B27),
                        Color(0xFF162536),
                        Color(0xFF0E1722)
                    )
                )
            } else {
                Brush.verticalGradient(
                    listOf(
                        palette.topBarContainer,
                        palette.topBarContainer.copy(alpha = 0.92f),
                        Color(0xFF1A344D)
                    )
                )
            }

            Surface(
                shape = RoundedCornerShape(26.dp),
                border = BorderStroke(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(
                            palette.accent.copy(alpha = 0.55f),
                            Color.White.copy(alpha = 0.14f),
                            palette.accent.copy(alpha = 0.25f)
                        )
                    )
                ),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("nearby_3d_radar_card")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(stageBgBrush)
                        .padding(horizontal = 16.dp, vertical = 18.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        // Top Live Status Pill & Device Badge
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.White.copy(alpha = 0.10f),
                                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.16f))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    val dotColor = when {
                                        uiState.activeConnection.isSocketConnected -> OnlineGreen
                                        uiState.wifiState.isDiscovering -> palette.accent
                                        uiState.wifiState.isWifiP2pEnabled -> OnlineGreen.copy(alpha = 0.9f)
                                        else -> Color(0xFFFFB74D)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = when {
                                            uiState.activeConnection.isSocketConnected -> "متصل"
                                            uiState.wifiState.isDiscovering -> "جستجوی فعال"
                                            uiState.wifiState.isWifiP2pEnabled -> "آماده اسکن"
                                            else -> "وای‌فای خاموش"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(50),
                                color = palette.accent.copy(alpha = 0.18f),
                                border = BorderStroke(0.8.dp, palette.accent.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = uiState.wifiState.localDeviceName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.94f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // 3D Perspective Orbital Radar Canvas
                        Radar3DStage(
                            accent = palette.accent,
                            isDiscovering = uiState.wifiState.isDiscovering,
                            isConnected = uiState.activeConnection.isSocketConnected || uiState.wifiState.isConnected,
                            peersCount = uiState.wifiState.peers.size,
                            sweepAngle = sweepAngle,
                            ripplePhase = ripplePhase,
                            floatOffset = floatOffset,
                            tiltOscillation = tiltOscillation,
                            onCoreClick = {
                                if (hasPermissions) onDiscoverPeers() else onRequestPermissions()
                            }
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = uiState.wifiState.statusMessage,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (uiState.wifiState.isDiscovering) {
                                "رادار سه‌بعدی در حال ارسال پالس شناسایی دستگاه‌های اطراف است..."
                            } else {
                                "یک گوشی میزبان بسازد و گوشی دیگر اسکن کند تا ارتباط مستقیم برقرار شود"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.76f),
                            textAlign = TextAlign.Center
                        )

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
                                        color = Color(0xFFEF4444).copy(alpha = 0.24f),
                                        border = BorderStroke(0.8.dp, Color(0xFFEF4444).copy(alpha = 0.65f)),
                                        modifier = Modifier.testTag("nearby_vpn_warning_chip")
                                    ) {
                                        Text(
                                            text = "VPN روشن است (باید خاموش شود)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                if (!uiState.scanReadiness.isGpsLocationEnabled) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = Color(0xFFF59E0B).copy(alpha = 0.22f),
                                        border = BorderStroke(0.8.dp, Color(0xFFF59E0B).copy(alpha = 0.6f)),
                                        modifier = Modifier.testTag("nearby_gps_warning_chip")
                                    ) {
                                        Text(
                                            text = "GPS خاموش است",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        if (!hasPermissions) {
                            Button(
                                onClick = onRequestPermissions,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accent,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .shadow(8.dp, RoundedCornerShape(16.dp), ambientColor = palette.accent)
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
                                    fontWeight = FontWeight.Bold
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
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.accent,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("discover_peers_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Radar,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .graphicsLayer {
                                                rotationZ = if (uiState.wifiState.isDiscovering) sweepAngle else 0f
                                            }
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (uiState.wifiState.isDiscovering) "در حال اسکن..." else "اسکن اطراف",
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }

                                OutlinedButton(
                                    onClick = if (uiState.wifiState.isConnected) onDisconnect else onCreateHostGroup,
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = Color.White,
                                        containerColor = Color.White.copy(alpha = 0.08f)
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("host_or_disconnect_button")
                                ) {
                                    Icon(
                                        imageVector = if (uiState.wifiState.isConnected) {
                                            Icons.Filled.LinkOff
                                        } else {
                                            Icons.Filled.Hub
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (uiState.wifiState.isConnected) "قطع اتصال" else "ایجاد گروه میزبان",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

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
                        modifier = Modifier.fillMaxWidth()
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
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "متصل و آماده گفتگو (${uiState.activeConnection.peerIp ?: ""})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OnlineGreen
                                )
                            }
                            Button(
                                onClick = { onOpenActiveChat(peerId) },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = OnlineGreen)
                            ) {
                                Text("باز کردن چت", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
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
                        text = "در حال دریافت سیگنال...",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent
                    )
                }
            }
        }

        if (uiState.wifiState.peers.isEmpty()) {
            item {
                EmptyRadar3DState(
                    accent = palette.accent,
                    tiltOscillation = tiltOscillation,
                    floatOffset = floatOffset
                )
            }
        } else {
            items(uiState.wifiState.peers, key = { it.deviceAddress }) { device ->
                PeerDevice3DCard(
                    device = device,
                    accent = palette.accent,
                    onConnect = { onConnectPeer(device) }
                )
            }
        }
    }
}

@Composable
private fun Radar3DStage(
    accent: Color,
    isDiscovering: Boolean,
    isConnected: Boolean,
    peersCount: Int,
    sweepAngle: Float,
    ripplePhase: Float,
    floatOffset: Float,
    tiltOscillation: Float,
    onCoreClick: () -> Unit
) {
    val activeGlow = if (isConnected) OnlineGreen else accent
    val density = LocalDensity.current

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(210.dp),
        contentAlignment = Alignment.Center
    ) {
        // 3D Tilted Orbital Disc Layer
        Canvas(
            modifier = Modifier
                .size(220.dp)
                .graphicsLayer {
                    rotationX = 56f
                    rotationY = tiltOscillation
                    cameraDistance = 14f * density.density
                }
        ) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxRadius = size.minDimension / 2f

            // Ambient radial floor glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        activeGlow.copy(alpha = if (isDiscovering) 0.36f else 0.20f),
                        activeGlow.copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxRadius
                ),
                radius = maxRadius,
                center = center
            )

            // Concentric 3D orbital rings
            val ringFractions = listOf(0.36f, 0.62f, 0.88f)
            ringFractions.forEachIndexed { index, frac ->
                val radius = maxRadius * frac
                drawCircle(
                    color = activeGlow.copy(alpha = 0.28f - index * 0.05f),
                    radius = radius,
                    center = center,
                    style = Stroke(
                        width = if (index == 2) 2.2f else 1.5f,
                        pathEffect = if (index == 1) {
                            PathEffect.dashPathEffect(floatArrayOf(12f, 10f), sweepAngle * 0.4f)
                        } else null
                    )
                )
            }

            // Dual expanding sonar shockwaves
            for (waveIdx in 0..1) {
                val p = (ripplePhase + waveIdx * 0.5f) % 1f
                val waveRadius = maxRadius * (0.24f + 0.72f * p)
                val waveAlpha = (1f - p) * if (isDiscovering) 0.65f else 0.30f
                drawCircle(
                    color = activeGlow.copy(alpha = waveAlpha),
                    radius = waveRadius,
                    center = center,
                    style = Stroke(width = 3.2f * (1f - p * 0.5f))
                )
            }

            // Rotating holographic radar sweep beam
            rotate(degrees = sweepAngle, pivot = center) {
                val arcSize = Size(maxRadius * 1.78f, maxRadius * 1.78f)
                val topLeft = Offset(center.x - arcSize.width / 2f, center.y - arcSize.height / 2f)
                drawArc(
                    brush = Brush.sweepGradient(
                        0.0f to Color.Transparent,
                        0.72f to Color.Transparent,
                        0.92f to activeGlow.copy(alpha = if (isDiscovering) 0.45f else 0.18f),
                        1.0f to activeGlow.copy(alpha = if (isDiscovering) 0.78f else 0.34f),
                        center = center
                    ),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = true,
                    topLeft = topLeft,
                    size = arcSize
                )

                // Leading scan ray line
                val beamEnd = Offset(center.x + maxRadius * 0.89f, center.y)
                drawLine(
                    brush = Brush.linearGradient(
                        listOf(activeGlow, Color.White.copy(alpha = 0.9f)),
                        start = center,
                        end = beamEnd
                    ),
                    start = center,
                    end = beamEnd,
                    strokeWidth = if (isDiscovering) 3.5f else 2f,
                    cap = StrokeCap.Round
                )
            }

            // Orbiting 3D signal satellites
            val satelliteCount = maxOf(3, peersCount.coerceAtMost(6))
            for (i in 0 until satelliteCount) {
                val baseDeg = sweepAngle * 0.65f + (360f / satelliteCount) * i
                val rad = baseDeg * (PI / 180.0)
                val orbitR = maxRadius * if (i % 2 == 0) 0.64f else 0.84f
                val sx = center.x + (orbitR * cos(rad)).toFloat()
                val sy = center.y + (orbitR * sin(rad)).toFloat()
                drawCircle(
                    color = activeGlow.copy(alpha = 0.35f),
                    radius = 12f,
                    center = Offset(sx, sy)
                )
                drawCircle(
                    color = Color.White,
                    radius = 5f,
                    center = Offset(sx, sy)
                )
            }
        }

        // Secondary tilted gyroscopic halo ring for true 3D depth
        Canvas(
            modifier = Modifier
                .size(146.dp)
                .graphicsLayer {
                    rotationX = -48f
                    rotationY = tiltOscillation * 1.4f
                    rotationZ = -sweepAngle * 0.45f
                    cameraDistance = 12f * density.density
                }
        ) {
            drawCircle(
                color = Color.White.copy(alpha = if (isDiscovering) 0.36f else 0.18f),
                radius = size.minDimension / 2f,
                style = Stroke(
                    width = 2f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 14f), 0f)
                )
            )
        }

        // Levitating 3D Spherical Beacon Core
        Box(
            modifier = Modifier
                .offset { IntOffset(0, floatOffset.roundToInt()) }
                .size(76.dp)
                .shadow(
                    elevation = 16.dp,
                    shape = CircleShape,
                    ambientColor = activeGlow,
                    spotColor = activeGlow
                )
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.95f),
                            activeGlow,
                            activeGlow.copy(alpha = 0.72f),
                            Color(0xFF0E2238)
                        ),
                        center = Offset(24f, 20f),
                        radius = 110f
                    )
                )
                .border(1.5.dp, Color.White.copy(alpha = 0.48f), CircleShape)
                .clickable(onClick = onCoreClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.WifiTethering,
                contentDescription = "رادار سه‌بعدی وای‌فای دایرکت",
                tint = Color.White,
                modifier = Modifier.size(34.dp)
            )
        }
    }
}

@Composable
private fun EmptyRadar3DState(
    accent: Color,
    tiltOscillation: Float,
    floatOffset: Float
) {
    val palette = LocalChatPalette.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (palette.isDark) 0.45f else 0.65f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.18f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .graphicsLayer {
                        rotationY = tiltOscillation * 2.2f
                        rotationX = 12f
                        translationY = floatOffset * 0.6f
                        cameraDistance = 12f
                    }
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(accent.copy(alpha = 0.24f), accent.copy(alpha = 0.08f))
                        )
                    )
                    .border(1.dp, accent.copy(alpha = 0.32f), RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Smartphone,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(34.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "هنوز دستگاهی در اطراف پیدا نشده است",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "اطمینان حاصل کنید برنامه روی هر دو گوشی باز، Wi-Fi روشن و در یکی از گوشی‌ها «ایجاد گروه میزبان» فعال است.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun PeerDevice3DCard(
    device: WifiP2pDevice,
    accent: Color,
    onConnect: () -> Unit
) {
    val isConnected = device.status == WifiP2pDevice.CONNECTED
    val highlight = if (isConnected) OnlineGreen else accent
    Surface(
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 4.dp,
        shadowElevation = 3.dp,
        border = BorderStroke(1.dp, highlight.copy(alpha = if (isConnected) 0.55f else 0.22f)),
        modifier = Modifier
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
                        text = peerDeviceStatusLabel(device.status),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isConnected) OnlineGreen else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Button(
                onClick = onConnect,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = highlight),
                modifier = Modifier.height(48.dp)
            ) {
                Text(
                    text = if (isConnected) "متصل" else "اتصال",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }
    }
}

private fun peerDeviceStatusLabel(status: Int): String = when (status) {
    WifiP2pDevice.CONNECTED -> "متصل"
    WifiP2pDevice.INVITED -> "دعوت ارسال شده"
    WifiP2pDevice.FAILED -> "ناموفق"
    WifiP2pDevice.AVAILABLE -> "آماده اتصال"
    else -> "غیرفعال"
}
