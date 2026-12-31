package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.spotlight.SpotlightTourState
import com.example.ui.spotlight.spotlightTarget
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import com.example.ui.viewmodel.GameLaunchMode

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
