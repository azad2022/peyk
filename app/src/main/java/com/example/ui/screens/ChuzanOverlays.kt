package com.example.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.games.ChuzanColor
import com.example.games.ChuzanGameState
import com.example.games.ChuzanMillType
import com.example.games.ChuzanPhase
import com.example.games.ChuzanPlayerStats
import kotlin.math.min

internal fun Int.toPersianDigits(): String {
    val persian = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')
    return toString().map { ch ->
        if (ch in '0'..'9') persian[ch - '0'] else ch
    }.joinToString("")
}

internal fun String.toPersianDigitsString(): String {
    val persian = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')
    return map { ch ->
        if (ch in '0'..'9') persian[ch - '0'] else ch
    }.joinToString("")
}


@Composable
internal fun TurnCountdownBadge(
    secondsRemaining: Int,
    isGameOver: Boolean
) {
    val isTimedOut = !isGameOver && secondsRemaining <= 0
    val isLow = !isGameOver && secondsRemaining in 1..10
    val bgColor = when {
        isTimedOut -> Color(0xFFB91C1C)
        isLow -> Color(0xFFD97706)
        else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
    }
    val fgColor = if (isTimedOut || isLow) Color.White else MaterialTheme.colorScheme.onSurface
    Surface(
        shape = RoundedCornerShape(50),
        color = bgColor,
        border = BorderStroke(
            1.dp,
            if (isTimedOut) Color(0xFFFCA5A5) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.testTag("chuzan_turn_timer")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Timer,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = if (isTimedOut) "پایان زمان" else formatChuzanTime(secondsRemaining),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = fgColor,
                maxLines = 1
            )
        }
    }
}

internal fun formatChuzanTime(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val mins = s / 60
    val secs = s % 60
    return "%02d:%02d".format(mins, secs).toPersianDigitsString()
}

@Composable
internal fun ChuzanPlayerHudCard(
    stats: ChuzanPlayerStats,
    isActiveTurn: Boolean,
    isAiThinking: Boolean,
    modifier: Modifier = Modifier,
    trailingBadge: (@Composable () -> Unit)? = null
) {
    val pieceColor = if (stats.color == ChuzanColor.RED) RedPieceCore else BluePieceCore
    val borderColor by animateColorAsState(
        targetValue = if (isActiveTurn) pieceColor else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f),
        animationSpec = tween(220),
        label = "chuzan_card_border"
    )
    val bgColor by animateColorAsState(
        targetValue = if (isActiveTurn) {
            pieceColor.copy(alpha = 0.14f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f)
        },
        animationSpec = tween(220),
        label = "chuzan_card_bg"
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        border = BorderStroke(if (isActiveTurn) 1.8.dp else 1.dp, borderColor),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Canvas(modifier = Modifier.size(18.dp)) {
                        drawWoodenPiece(
                            center = Offset(size.width / 2f, size.height / 2f),
                            radius = size.minDimension * 0.45f,
                            color = stats.color,
                            isSelected = false
                        )
                    }
                    Text(
                        text = "${stats.name} (${stats.color.persianName})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (stats.inHand > 0) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
                        ) {
                            Text(
                                text = "در دست: ${stats.inHand.toPersianDigits()}",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (isActiveTurn) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = pieceColor
                        ) {
                            Text(
                                text = if (isAiThinking) "فکر ربات" else "نوبت",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    trailingBadge?.invoke()
                }
            }

            // Crisp 2x3 compact stat grid — wide enough that Persian labels NEVER clip or truncate!
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    HudStatChip("باقی‌مانده", stats.remainingPieces, pieceColor, Modifier.weight(1f))
                    HudStatChip("حذف حریف", stats.capturedCount, pieceColor, Modifier.weight(1f))
                    HudStatChip("ازدست‌رفته", stats.lostCount, pieceColor, Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    HudStatChip("حرکت", stats.movesCount, pieceColor, Modifier.weight(1f))
                    HudStatChip("چوز", stats.chuzCount, ChuzGold, Modifier.weight(1f))
                    HudStatChip("دوبرچوزان", stats.doberChuzanCount, DoberFlame, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun HudStatChip(
    label: String,
    value: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.66f),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                text = value.toPersianDigits(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.ExtraBold,
                color = if (value > 0 && (accent == ChuzGold || accent == DoberFlame)) accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun ChuzanStatusStrip(
    gameState: ChuzanGameState,
    secondsRemaining: Int,
    waitingForWifiPeer: Boolean,
    hostHasLeft: Boolean,
    modifier: Modifier = Modifier
) {
    val activeStats = gameState.statsOf(gameState.currentTurn)
    val turnDotColor = if (gameState.currentTurn == ChuzanColor.RED) RedPieceCore else BluePieceCore
    val statusText = when {
        hostHasLeft -> "میزبان بازی را ترک کرد"
        waitingForWifiPeer -> "در انتظار پیوستن حریف از طریق Wi-Fi Direct..."
        gameState.phase == ChuzanPhase.GAME_OVER ->
            "برنده: ${gameState.winner?.let { gameState.statsOf(it).name } ?: ""}"
        gameState.phase == ChuzanPhase.CAPTURE -> {
            if (gameState.pendingCaptures >= 2 || gameState.lastMillEvent?.type == ChuzanMillType.DOBER_CHUZAN) {
                "دوبرچوزان! ${activeStats.name} باید ${gameState.pendingCaptures} مهره حریف را حذف کند"
            } else {
                "چوز! ${activeStats.name} یک مهره حریف را برای حذف انتخاب کند"
            }
        }
        gameState.phase == ChuzanPhase.PLACEMENT ->
            "چیدن مهره • نوبت ${activeStats.name}: یک نقطه خالی انتخاب کنید"
        gameState.isCurrentPlayerFlying() ->
            "حرکت آزاد (۳ مهره) • نوبت ${activeStats.name}: پرش به هر نقطه خالی"
        gameState.selectedNode != null ->
            "انتخاب مقصد • نوبت ${activeStats.name}: یکی از خانه‌های سبزرنگ را بزنید"
        else ->
            "حرکت مهره • نوبت ${activeStats.name}: یک مهره برای نمایش مسیرها انتخاب کنید"
    }

    val isTimeoutAlert = !waitingForWifiPeer && secondsRemaining == 0 && gameState.phase != ChuzanPhase.GAME_OVER
    val stripColor by animateColorAsState(
        targetValue = when {
            isTimeoutAlert -> Color(0xFF7F1D1D).copy(alpha = 0.88f)
            gameState.phase == ChuzanPhase.CAPTURE -> ChuzGold.copy(alpha = 0.18f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.58f)
        },
        animationSpec = tween(200),
        label = "chuzan_strip_bg"
    )
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = stripColor,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isTimeoutAlert -> Color(0xFFFCA5A5).copy(alpha = 0.5f)
                gameState.phase == ChuzanPhase.CAPTURE -> ChuzGold.copy(alpha = 0.55f)
                else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
            }
        ),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (!waitingForWifiPeer && !hostHasLeft && gameState.phase != ChuzanPhase.GAME_OVER) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(turnDotColor)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = if (isTimeoutAlert) {
                    "پایان زمان ۶۰ ثانیه‌ای نوبت • $statusText"
                } else {
                    statusText
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (isTimeoutAlert) Color.White else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}


@Composable
internal fun ChuzCelebrationBanner(scorer: ChuzanColor) {
    val badgeColor = if (scorer == ChuzanColor.RED) RedPieceCore else BluePieceCore
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF1E140E).copy(alpha = 0.94f),
        border = BorderStroke(2.dp, ChuzGold),
        shadowElevation = 12.dp,
        modifier = Modifier.testTag("chuzan_chuz_banner")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(badgeColor)
            )
            Text(
                text = "چوز!",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
                color = ChuzGold
            )
        }
    }
}

@Composable
internal fun DoberChuzanCelebrationBanner(scorer: ChuzanColor) {
    val badgeColor = if (scorer == ChuzanColor.RED) RedPieceCore else BluePieceCore
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color(0xFF281207).copy(alpha = 0.96f),
        border = BorderStroke(2.5.dp, DoberFlame),
        shadowElevation = 18.dp,
        modifier = Modifier.testTag("chuzan_dober_banner")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 26.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = DoberFlame,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = "دوبرچوزان!",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                    color = DoberFlame
                )
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = DoberFlame,
                    modifier = Modifier.size(24.dp)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(badgeColor)
                )
                Text(
                    text = "دو چوز هم‌زمان • ۲ حذف پیاپی",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
internal fun ChuzanGameOverOverlay(
    state: ChuzanGameState,
    onReplay: () -> Unit
) {
    val winnerColor = state.winner ?: ChuzanColor.RED
    val loserColor = winnerColor.other()
    val winnerStats = state.statsOf(winnerColor)
    val loserStats = state.statsOf(loserColor)
    val winnerAccent = if (winnerColor == ChuzanColor.RED) RedPieceCore else BluePieceCore

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.68f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .padding(18.dp)
            .testTag("chuzan_gameover_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.8.dp, winnerAccent.copy(alpha = 0.65f)),
            shadowElevation = 20.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = winnerAccent.copy(alpha = 0.16f),
                        modifier = Modifier.size(50.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.EmojiEvents,
                                contentDescription = null,
                                tint = winnerAccent,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    Text(
                        text = "پایان مسابقه",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "برنده: ${winnerStats.name} (${winnerStats.color.persianName})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = winnerAccent
                        )
                        Text(
                            text = "بازنده: ${loserStats.name} (${loserStats.color.persianName})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        state.winReason?.let { reason ->
                            Text(
                                text = reason.descriptionFa,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "آمار بازی",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1.2f)
                                )
                                Text(
                                    text = state.redStats.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = RedPieceCore,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = state.blueStats.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = BluePieceCore,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            SummaryStatRow("مهره‌های باقیمانده", state.redStats.remainingPieces.toPersianDigits(), state.blueStats.remainingPieces.toPersianDigits())
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                            SummaryStatRow("حذف‌شده حریف", state.redStats.capturedCount.toPersianDigits(), state.blueStats.capturedCount.toPersianDigits())
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                            SummaryStatRow("ازدست‌رفته", state.redStats.lostCount.toPersianDigits(), state.blueStats.lostCount.toPersianDigits())
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                            SummaryStatRow("تعداد حرکات", state.redStats.movesCount.toPersianDigits(), state.blueStats.movesCount.toPersianDigits())
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                            SummaryStatRow("تعداد چوز", state.redStats.chuzCount.toPersianDigits(), state.blueStats.chuzCount.toPersianDigits())
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                            SummaryStatRow("تعداد دوبرچوزان", state.redStats.doberChuzanCount.toPersianDigits(), state.blueStats.doberChuzanCount.toPersianDigits())
                        }
                    }
                }

                // Strictly ONLY ONE button on End Screen: «بازی مجدد»
                Button(
                    onClick = onReplay,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = winnerAccent,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("chuzan_replay_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "بازی مجدد",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
internal fun SummaryStatRow(
    label: String,
    redValue: String,
    blueValue: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.25f)
        )
        Text(
            text = redValue,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = blueValue,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
    }
}

