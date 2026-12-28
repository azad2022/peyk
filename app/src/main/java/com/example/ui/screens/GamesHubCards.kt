package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.InstalledGameEntity
import com.example.ui.spotlight.SpotlightTourState
import com.example.ui.spotlight.spotlightTarget
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import com.example.ui.viewmodel.GameLaunchMode
import java.io.File

internal val ArcadeCardDarkTop = Color(0xFF0B1526)
internal val ArcadeCardDarkBottom = Color(0xFF13243E)
internal val ArcadeCyan = Color(0xFF38BDF8)
internal val AiStudioViolet = Color(0xFFA855F7)

@Composable
internal fun FeaturedPeykRacingCard(
    accent: Color,
    installedGame: InstalledGameEntity?,
    onLaunchSolo: () -> Unit,
    onLaunchMultiplayer: () -> Unit,
    onShare: (() -> Unit)? = null
) {
    val raceAmber = Color(0xFFF59E0B)
    val raceCyan = Color(0xFF06B6D4)

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        border = BorderStroke(1.2.dp, raceAmber.copy(alpha = 0.55f)),
        shadowElevation = 10.dp,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("featured_peyk_racing_card")
    ) {
        Box(
            modifier = Modifier
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF0A1220), Color(0xFF172236), Color(0xFF2B1C0E))
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF0F172A)),
                        contentAlignment = Alignment.Center
                    ) {
                        val iconFile = installedGame?.iconPath?.let { File(it) }?.takeIf { it.exists() }
                        if (iconFile != null) {
                            AsyncImage(
                                model = iconFile,
                                contentDescription = "پیک ریسینگ",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.DirectionsCar,
                                contentDescription = "پیک ریسینگ",
                                tint = raceAmber,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "پیک ریسینگ",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = raceCyan.copy(alpha = 0.20f),
                                border = BorderStroke(1.dp, raceCyan.copy(alpha = 0.55f)),
                                modifier = Modifier.align(Alignment.CenterVertically)
                            ) {
                                Text(
                                    text = "سه‌بعدی • WebGL2",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = raceCyan,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "۸ خودرو و ۸ پیشرانه واقعی، ۴ پیست سه‌بعدی، گاراژ تعاملی و مسابقه آفلاین یا چندنفره تا ۴ نفر با Wi-Fi Direct",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.84f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (installedGame != null && onShare != null) {
                        IconButton(
                            onClick = onShare,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("share_peyk_racing_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = "اشتراک‌گذاری پیک ریسینگ",
                                tint = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                }

                Button(
                    onClick = onLaunchSolo,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = raceAmber,
                        contentColor = Color(0xFF0B1019)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("play_peyk_racing_solo_button")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "شروع تک‌نفره آفلاین / گاراژ",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onLaunchMultiplayer,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("play_peyk_racing_multiplayer_button")
                ) {
                    Icon(Icons.Filled.WifiTethering, contentDescription = null, tint = raceCyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "چندنفره هم‌زمان با Wi-Fi Direct (تا ۴ نفر)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
internal fun FeaturedChuzanCard(
    accent: Color,
    onLaunchChuzan: (GameLaunchMode) -> Unit,
    spotlightState: SpotlightTourState? = null
) {
    val chuzAmber = Color(0xFFF59E0B)
    val onAccent = LocalChatPalette.current.onAccent

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        border = BorderStroke(1.2.dp, chuzAmber.copy(alpha = 0.50f)),
        shadowElevation = 10.dp,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .then(
                if (spotlightState != null) {
                    Modifier.spotlightTarget(spotlightState, "builtin_chuzan_card")
                } else Modifier
            )
            .testTag("builtin_chuzan_card")
    ) {
        Box(
            modifier = Modifier
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF2D190E), Color(0xFF472816), Color(0xFF1D2434))
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ChuzanBoardEmblem(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(14.dp)),
                        showSamplePieces = true
                    )

                    Column(modifier = Modifier.weight(1f)) {
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "چوزان",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = chuzAmber.copy(alpha = 0.20f),
                                border = BorderStroke(1.dp, chuzAmber.copy(alpha = 0.55f)),
                                modifier = Modifier.align(Alignment.CenterVertically)
                            ) {
                                Text(
                                    text = "محلی کردی • ۲۴ خانه",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = chuzAmber,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "بازی سنتی کردی با ۱۲ مهره قرمز و آبی؛ ساخت چوز و دوبرچوزان با دوستان در Wi-Fi Direct، ربات یا روی یک گوشی",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.82f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Button(
                    onClick = { onLaunchChuzan(GameLaunchMode.MULTIPLAYER_P2P) },
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = onAccent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("play_chuzan_multiplayer_button")
                ) {
                    Icon(Icons.Filled.WifiTethering, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "بازی دونفره با Wi-Fi Direct",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ArcadeSecondaryModeButton(
                        icon = Icons.Filled.SmartToy,
                        label = "با ربات هوشمند",
                        iconTint = chuzAmber,
                        onClick = { onLaunchChuzan(GameLaunchMode.VS_BOT) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("play_chuzan_bot_button")
                    )
                    ArcadeSecondaryModeButton(
                        icon = Icons.Filled.Group,
                        label = "دونفره روی گوشی",
                        iconTint = OnlineGreen,
                        onClick = { onLaunchChuzan(GameLaunchMode.LOCAL_TWO_PLAYER) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("play_chuzan_local_button")
                    )
                }
            }
        }
    }
}

@Composable
internal fun MiniChessBoardEmblem() {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF1E3A34), Color(0xFF0E1D1A))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
            val cell = size.width / 4f
            for (r in 0..3) {
                for (c in 0..3) {
                    val isLight = ((r + c) and 1) == 0
                    drawRect(
                        color = if (isLight) Color(0xFFF0EDE3) else Color(0xFF1F6351),
                        topLeft = Offset(c * cell, r * cell),
                        size = Size(cell, cell)
                    )
                }
            }
            // Sculpted white crown + black crown silhouette discs
            drawCircle(
                color = Color(0xFF1C2128),
                radius = cell * 0.42f,
                center = Offset(cell * 1.5f, cell * 1.5f)
            )
            drawCircle(
                color = Color(0xFFE0C068),
                radius = cell * 0.42f,
                center = Offset(cell * 2.5f, cell * 2.5f)
            )
            drawCircle(
                color = Color(0xFFFFFBF2),
                radius = cell * 0.30f,
                center = Offset(cell * 2.5f, cell * 2.5f)
            )
        }
    }
}

@Composable
internal fun FeaturedChessCard(
    accent: Color,
    onLaunchChess: (GameLaunchMode) -> Unit,
    spotlightState: SpotlightTourState? = null
) {
    val royalGold = Color(0xFFE0C068)
    val onAccent = LocalChatPalette.current.onAccent

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        border = BorderStroke(1.2.dp, royalGold.copy(alpha = 0.48f)),
        shadowElevation = 10.dp,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .then(
                if (spotlightState != null) {
                    Modifier.spotlightTarget(spotlightState, "builtin_chess_card")
                } else {
                    Modifier
                }
            )
            .testTag("builtin_chess_card")
    ) {
        Box(
            modifier = Modifier
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF102420), Color(0xFF18362F), Color(0xFF1B1926))
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    MiniChessBoardEmblem()

                    Column(modifier = Modifier.weight(1f)) {
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "شطرنج سه‌بعدی",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = royalGold.copy(alpha = 0.20f),
                                border = BorderStroke(1.dp, royalGold.copy(alpha = 0.55f)),
                                modifier = Modifier.align(Alignment.CenterVertically)
                            ) {
                                Text(
                                    text = "فیده • ۳D",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = royalGold,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "مهره‌های سه‌بعدی با قلعه، آن‌پاسان، ترفیع و کیش‌ومات رسمی با ربات یا دوست",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.80f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Button(
                    onClick = { onLaunchChess(GameLaunchMode.MULTIPLAYER_P2P) },
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = onAccent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("play_chess_multiplayer_button")
                ) {
                    Icon(Icons.Filled.WifiTethering, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "بازی دونفره با Wi-Fi Direct",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ArcadeSecondaryModeButton(
                        icon = Icons.Filled.SmartToy,
                        label = "با ربات هوشمند",
                        iconTint = royalGold,
                        onClick = { onLaunchChess(GameLaunchMode.VS_BOT) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("play_chess_bot_button")
                    )
                    ArcadeSecondaryModeButton(
                        icon = Icons.Filled.Group,
                        label = "دونفره روی گوشی",
                        iconTint = OnlineGreen,
                        onClick = { onLaunchChess(GameLaunchMode.LOCAL_TWO_PLAYER) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("play_chess_local_button")
                    )
                }
            }
        }
    }
}

@Composable
internal fun FeaturedTicTacToeCard(
    accent: Color,
    onLaunchTicTacToe: (GameLaunchMode) -> Unit,
    spotlightState: SpotlightTourState? = null
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, ArcadeCyan.copy(alpha = 0.24f)),
        shadowElevation = 8.dp,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .then(
                if (spotlightState != null) {
                    Modifier.spotlightTarget(spotlightState, "builtin_tictactoe_card")
                } else {
                    Modifier
                }
            )
            .testTag("builtin_tictactoe_card")
    ) {
        Box(
            modifier = Modifier
                .background(
                    Brush.linearGradient(
                        colors = listOf(ArcadeCardDarkTop, ArcadeCardDarkBottom)
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    MiniTicTacToeBoardEmblem(accent = accent)

                    Column(modifier = Modifier.weight(1f)) {
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "دوز حرفه‌ای",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = OnlineGreen.copy(alpha = 0.22f),
                                border = BorderStroke(1.dp, OnlineGreen.copy(alpha = 0.50f)),
                                modifier = Modifier.align(Alignment.CenterVertically)
                            ) {
                                Text(
                                    text = "۳×۳ • ۴×۴",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OnlineGreen,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "رقابت مستقیم با دوستان یا تمرین آفلاین با هوش مصنوعی",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.76f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Primary Mode CTA
                val onAccent = LocalChatPalette.current.onAccent
                Button(
                    onClick = { onLaunchTicTacToe(GameLaunchMode.MULTIPLAYER_P2P) },
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = onAccent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("play_ttt_multiplayer_button")
                ) {
                    Icon(Icons.Filled.WifiTethering, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "بازی دونفره با Wi-Fi Direct",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Secondary Quick Mode Tiles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ArcadeSecondaryModeButton(
                        icon = Icons.Filled.SmartToy,
                        label = "با ربات هوشمند",
                        iconTint = ArcadeCyan,
                        onClick = { onLaunchTicTacToe(GameLaunchMode.VS_BOT) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("play_ttt_bot_button")
                    )
                    ArcadeSecondaryModeButton(
                        icon = Icons.Filled.Group,
                        label = "دونفره روی گوشی",
                        iconTint = OnlineGreen,
                        onClick = { onLaunchTicTacToe(GameLaunchMode.LOCAL_TWO_PLAYER) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("play_ttt_local_button")
                    )
                }
            }
        }
    }
}

@Composable
internal fun ArcadeSecondaryModeButton(
    icon: ImageVector,
    label: String,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun MiniTicTacToeBoardEmblem(accent: Color) {
    Box(
        modifier = Modifier
            .size(54.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.08f)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(34.dp)) {
            val w = size.width
            val h = size.height
            val gridColor = Color.White.copy(alpha = 0.28f)
            // 2x2 grid lines
            drawLine(gridColor, Offset(w / 3f, 0f), Offset(w / 3f, h), strokeWidth = 2f, cap = StrokeCap.Round)
            drawLine(gridColor, Offset(2f * w / 3f, 0f), Offset(2f * w / 3f, h), strokeWidth = 2f, cap = StrokeCap.Round)
            drawLine(gridColor, Offset(0f, h / 3f), Offset(w, h / 3f), strokeWidth = 2f, cap = StrokeCap.Round)
            drawLine(gridColor, Offset(0f, 2f * h / 3f), Offset(w, 2f * h / 3f), strokeWidth = 2f, cap = StrokeCap.Round)

            // X mark at top-left cell
            val pad = w * 0.08f
            val cell = w / 3f
            drawLine(
                color = ArcadeCyan,
                start = Offset(pad, pad),
                end = Offset(cell - pad, cell - pad),
                strokeWidth = 2.6f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = ArcadeCyan,
                start = Offset(cell - pad, pad),
                end = Offset(pad, cell - pad),
                strokeWidth = 2.6f,
                cap = StrokeCap.Round
            )

            // X mark at center cell
            drawLine(
                color = accent,
                start = Offset(cell + pad, cell + pad),
                end = Offset(2f * cell - pad, 2f * cell - pad),
                strokeWidth = 2.6f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = accent,
                start = Offset(2f * cell - pad, cell + pad),
                end = Offset(cell + pad, 2f * cell - pad),
                strokeWidth = 2.6f,
                cap = StrokeCap.Round
            )

            // O mark at top-right cell
            drawCircle(
                color = OnlineGreen,
                radius = cell * 0.28f,
                center = Offset(2.5f * cell, 0.5f * cell),
                style = Stroke(width = 2.6f)
            )
        }
    }
}

@Composable
internal fun QuickGameStudioBar(
    accent: Color,
    onImportFile: () -> Unit,
    onInstallSample: () -> Unit,
    onOpenAiStudio: () -> Unit,
    spotlightState: SpotlightTourState? = null
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 2.dp,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .then(
                if (spotlightState != null) {
                    Modifier.spotlightTarget(spotlightState, "games_studio_bar")
                } else {
                    Modifier
                }
            )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Extension,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "افزودن یا ساخت بازی جدید",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = accent.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = ".peykgame",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StudioQuickActionTile(
                    icon = Icons.Filled.AddCircleOutline,
                    label = "وارد کردن فایل",
                    tint = accent,
                    onClick = onImportFile,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("import_peykgame_button")
                )
                StudioQuickActionTile(
                    icon = Icons.Filled.SportsEsports,
                    label = "بازی نمونه",
                    tint = OnlineGreen,
                    onClick = onInstallSample,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("install_sample_game_button")
                )
                StudioQuickActionTile(
                    icon = Icons.Filled.AutoAwesome,
                    label = "ساخت با AI",
                    tint = AiStudioViolet,
                    onClick = onOpenAiStudio,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("open_ai_game_studio_button")
                )
            }
        }
    }
}

@Composable
internal fun StudioQuickActionTile(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = tint.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.28f)),
        modifier = modifier
            .heightIn(min = 66.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
internal fun AiGameCreatorSheetContent(
    accent: Color,
    onAccent: Color,
    onCopyPrompt: () -> Unit,
    onShareSampleTemplate: () -> Unit,
    onImportPackage: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(AiStudioViolet.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = AiStudioViolet,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "استودیو ساخت بازی با هوش مصنوعی",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "با ChatGPT، Claude یا Gemini بازی آفلاین بسازید",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "۱. پرامپت استاندارد را کپی کرده و نام بازی دلخواه (مثلاً مارپله، اسم‌فامیل یا سنگ‌کاغذقیچی) را به هوش مصنوعی بدهید.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "۲. فایل خروجی ZIP را با پسوند .peykgame یا .zip ذخیره کنید.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "۳. فایل را در پیک وارد کنید تا هنگام دعوت، به‌صورت خودکار برای دوستان هم ارسال شود.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        Button(
            onClick = onCopyPrompt,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = onAccent
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .testTag("games_copy_ai_prompt_button")
        ) {
            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("کپی پرامپت استاندارد ساخت بازی", fontWeight = FontWeight.Bold)
        }

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val stackButtons = maxWidth < 290.dp
            if (stackButtons) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onShareSampleTemplate,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("share_sample_template_button")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("خروجی نمونه", fontSize = 12.sp, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onImportPackage,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.AddCircleOutline, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("وارد کردن فایل", fontSize = 12.sp, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onShareSampleTemplate,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("share_sample_template_button")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("خروجی نمونه", fontSize = 12.sp, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onImportPackage,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.AddCircleOutline, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("وارد کردن فایل", fontSize = 12.sp, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
internal fun InstalledGameCard(
    game: InstalledGameEntity,
    accentColor: Color,
    onPlayMultiplayer: () -> Unit,
    onPlayLocal: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 2.dp,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f)),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("installed_game_card_${game.gameId}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(accentColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    val iconFile = game.iconPath?.let { File(it) }?.takeIf { it.exists() }
                    if (iconFile != null) {
                        AsyncImage(
                            model = iconFile,
                            contentDescription = game.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.SportsEsports,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = game.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val modeLabel = if (game.syncMode == "realtime_state") "هم‌زمان" else "نوبتی"
                    Text(
                        text = "${game.minPlayers} تا ${game.maxPlayers} نفره • $modeLabel • نسخه ${game.version}",
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onShare,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Filled.Share, contentDescription = "اشتراک‌گذاری بسته بازی")
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "حذف بازی",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (game.description.isNotBlank()) {
                Text(
                    text = game.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val onAccent = LocalChatPalette.current.onAccent
                Button(
                    onClick = onPlayMultiplayer,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = onAccent
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("play_custom_multiplayer_${game.gameId}")
                ) {
                    Icon(Icons.Filled.WifiTethering, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (game.maxPlayers > 2) "چندنفره (تا ${game.maxPlayers} نفر)" else "بازی دونفره",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onPlayLocal,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("play_custom_local_${game.gameId}")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (game.minPlayers <= 1) "اجرای تک‌نفره" else "اجرای آزمایشی",
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

