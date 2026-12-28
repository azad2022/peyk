package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.games.ActiveGameSession
import com.example.games.GameBridgeEvent
import com.example.games.GameSessionManager
import com.example.games.TicTacToeActionPayload
import com.example.games.TicTacToeEngine
import com.example.games.TicTacToeState
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.LocalPeykSoundEngine
import com.example.ui.theme.LocalSoundEffectsEnabled
import kotlinx.coroutines.delay

@Composable
fun TicTacToeGameView(
    session: ActiveGameSession,
    sessionManager: GameSessionManager,
    modifier: Modifier = Modifier
) {
    val palette = LocalChatPalette.current
    val haptics = LocalHapticFeedback.current
    val soundEngine = LocalPeykSoundEngine.current
    val globalSoundEffectsEnabled = LocalSoundEffectsEnabled.current

    var boardState by remember(session.sessionId) {
        mutableStateOf(
            TicTacToeEngine.decodeState(session.stateJson) ?: TicTacToeEngine.initialState()
        )
    }
    var lastObservedFilledCount by remember(session.sessionId) {
        mutableStateOf(boardState.board.count { it.isNotEmpty() })
    }
    var lastObservedWinner by remember(session.sessionId) {
        mutableStateOf(boardState.winnerSymbol)
    }

    LaunchedEffect(boardState.board, boardState.winnerSymbol, globalSoundEffectsEnabled) {
        val filled = boardState.board.count { it.isNotEmpty() }
        val wonNow = boardState.winnerSymbol.isNotEmpty() && lastObservedWinner.isEmpty()
        if (wonNow) {
            if (globalSoundEffectsEnabled) {
                soundEngine?.playGameWin()
            }
        } else if (filled > lastObservedFilledCount) {
            if (globalSoundEffectsEnabled) {
                soundEngine?.playGameMove()
            }
        }
        lastObservedFilledCount = filled
        lastObservedWinner = boardState.winnerSymbol
    }

    val xPlayer = session.players.getOrNull(0)
    val oPlayer = session.players.getOrNull(1)
    val mySymbol = when {
        session.isLocalOnly && !session.isBotMode -> boardState.currentTurnSymbol
        session.isHost -> "X"
        else -> "O"
    }

    fun publishState(next: TicTacToeState) {
        boardState = next
        if (session.isHost && !session.isLocalOnly) {
            val nextTurnPeer = if (next.currentTurnSymbol == "X") {
                xPlayer?.peerId ?: session.hostPeerId
            } else {
                oPlayer?.peerId.orEmpty()
            }
            sessionManager.broadcastState(
                turnPeerId = nextTurnPeer,
                stateJson = TicTacToeEngine.encodeState(next)
            )
            if (next.winnerSymbol.isNotEmpty()) {
                val winnerPeer = when (next.winnerSymbol) {
                    "X" -> xPlayer?.peerId.orEmpty()
                    "O" -> oPlayer?.peerId.orEmpty()
                    else -> ""
                }
                val winnerName = when (next.winnerSymbol) {
                    "X" -> xPlayer?.name ?: "بازیکن X"
                    "O" -> oPlayer?.name ?: "بازیکن O"
                    else -> "مساوی"
                }
                val summary = if (next.winnerSymbol == "DRAW") {
                    "بازی مساوی شد!"
                } else {
                    "برنده: $winnerName"
                }
                sessionManager.finishGame(winnerPeer, winnerName, summary)
            }
        }
    }

    // Listen to remote state & host action processing
    LaunchedEffect(session.sessionId) {
        sessionManager.bridgeEvents.collect { ev ->
            when (ev) {
                is GameBridgeEvent.State -> {
                    if (!session.isHost) {
                        TicTacToeEngine.decodeState(ev.stateJson)?.let {
                            boardState = it
                        }
                    }
                }
                is GameBridgeEvent.Action -> {
                    if (session.isHost && !session.isLocalOnly) {
                        val payload = TicTacToeEngine.decodeAction(ev.payloadJson) ?: return@collect
                        val senderSymbol = if (ev.senderPeerId == session.hostPeerId) "X" else "O"
                        when (payload.type) {
                            "MOVE" -> {
                                val updated = TicTacToeEngine.applyMove(boardState, payload.index, expectedSymbol = senderSymbol)
                                if (updated != boardState) {
                                    publishState(updated)
                                }
                            }
                            "RESET" -> {
                                sessionManager.clearEndedSummary()
                                publishState(TicTacToeEngine.nextRound(boardState))
                            }
                            "GRID_SIZE" -> {
                                if (ev.senderPeerId == session.hostPeerId) {
                                    sessionManager.clearEndedSummary()
                                    publishState(TicTacToeEngine.changeGridSize(boardState, payload.gridSize))
                                }
                            }
                        }
                    }
                }
                is GameBridgeEvent.PlayerJoined -> {
                    if (session.isHost && !session.isLocalOnly) {
                        publishState(boardState)
                    }
                }
                else -> Unit
            }
        }
    }

    // Smart Bot move loop when playing against AI
    LaunchedEffect(boardState, session.isBotMode, session.sessionId) {
        if (session.isBotMode && boardState.winnerSymbol.isEmpty() && boardState.currentTurnSymbol == "O") {
            delay(360L)
            val botIndex = TicTacToeEngine.chooseBotMove(boardState, botSymbol = "O")
            if (botIndex >= 0) {
                boardState = TicTacToeEngine.applyMove(boardState, botIndex, expectedSymbol = "O")
            }
        }
    }

    val isMyTurn = when {
        session.hostHasLeft -> false
        boardState.winnerSymbol.isNotEmpty() -> false
        session.isBotMode -> boardState.currentTurnSymbol == "X"
        session.isLocalOnly -> true
        else -> mySymbol == boardState.currentTurnSymbol && (session.players.size >= 2)
    }

    val xColor = Color(0xFF0284C7)
    val oColor = Color(0xFFE11D48)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Scoreboard Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 2.dp,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 500.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ScoreBadge(
                    label = xPlayer?.name ?: "بازیکن X",
                    symbol = "X",
                    score = boardState.xScore,
                    active = boardState.winnerSymbol.isEmpty() && boardState.currentTurnSymbol == "X",
                    color = xColor,
                    modifier = Modifier.weight(1f)
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    Text(
                        text = "مساوی",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    Text(
                        text = boardState.draws.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Text(
                        text = "راند ${boardState.roundNumber}",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent,
                        maxLines = 1
                    )
                }
                ScoreBadge(
                    label = oPlayer?.name ?: "در انتظار حریف...",
                    symbol = "O",
                    score = boardState.oScore,
                    active = boardState.winnerSymbol.isEmpty() && boardState.currentTurnSymbol == "O",
                    color = oColor,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Turn / Result Banner
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = when (boardState.winnerSymbol) {
                "X" -> xColor.copy(alpha = 0.14f)
                "O" -> oColor.copy(alpha = 0.14f)
                "DRAW" -> MaterialTheme.colorScheme.secondaryContainer
                else -> palette.accent.copy(alpha = 0.12f)
            },
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 500.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (boardState.winnerSymbol.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Filled.EmojiEvents,
                        contentDescription = null,
                        tint = when (boardState.winnerSymbol) {
                            "X" -> xColor
                            "O" -> oColor
                            else -> MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                val bannerText = when {
                    session.hostHasLeft -> "میزبان اتاق بازی را ترک کرد"
                    boardState.winnerSymbol == "DRAW" -> "بازی مساوی شد!"
                    boardState.winnerSymbol == "X" -> "برنده: ${xPlayer?.name ?: "بازیکن X"} (X)"
                    boardState.winnerSymbol == "O" -> "برنده: ${oPlayer?.name ?: "بازیکن O"} (O)"
                    !session.isLocalOnly && session.players.size < 2 -> "در انتظار پیوستن بازیکن دوم به بازی..."
                    session.isBotMode && boardState.currentTurnSymbol == "O" -> "نوبت ربات هوشمند (O)..."
                    session.isLocalOnly && !session.isBotMode -> "نوبت ${if (boardState.currentTurnSymbol == "X") "بازیکن ۱ (X)" else "بازیکن ۲ (O)"}"
                    isMyTurn -> "نوبت شماست (${mySymbol})"
                    else -> "نوبت حریف (${boardState.currentTurnSymbol})"
                }
                Text(
                    text = bannerText,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("ttt_status_banner")
                )
            }
        }

        // Grid Size Switcher (Host or Local)
        if (session.isHost || session.isLocalOnly) {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val chipColors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = palette.accent.copy(alpha = if (palette.isDark) 0.22f else 0.16f),
                    selectedLabelColor = palette.accent,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilterChip(
                    selected = boardState.gridSize == 3,
                    onClick = {
                        if (boardState.gridSize != 3) {
                            sessionManager.clearEndedSummary()
                            publishState(TicTacToeEngine.changeGridSize(boardState, 3))
                        }
                    },
                    label = { Text("جدول ۳×۳", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    colors = chipColors,
                    modifier = Modifier.testTag("ttt_grid_3x3")
                )
                FilterChip(
                    selected = boardState.gridSize == 4,
                    onClick = {
                        if (boardState.gridSize != 4) {
                            sessionManager.clearEndedSummary()
                            publishState(TicTacToeEngine.changeGridSize(boardState, 4))
                        }
                    },
                    label = { Text("جدول ۴×۴ حرفه‌ای", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    colors = chipColors,
                    modifier = Modifier.testTag("ttt_grid_4x4")
                )
            }
        }

        // Board
        val grid = boardState.gridSize
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 360.dp)
                .aspectRatio(1f)
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                .padding(10.dp)
                .testTag("ttt_board"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (r in 0 until grid) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (c in 0 until grid) {
                        val idx = r * grid + c
                        val value = boardState.board.getOrElse(idx) { "" }
                        val isWinCell = idx in boardState.winningLine
                        TicTacToeCell(
                            value = value,
                            isWinCell = isWinCell,
                            enabled = isMyTurn && value.isEmpty(),
                            xColor = xColor,
                            oColor = oColor,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (session.isLocalOnly) {
                                    val expected = if (session.isBotMode) "X" else boardState.currentTurnSymbol
                                    boardState = TicTacToeEngine.applyMove(boardState, idx, expected)
                                } else if (session.isHost) {
                                    publishState(TicTacToeEngine.applyMove(boardState, idx, "X"))
                                } else {
                                    sessionManager.sendAction(
                                        TicTacToeEngine.encodeAction(
                                            TicTacToeActionPayload(type = "MOVE", index = idx)
                                        )
                                    )
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .testTag("ttt_cell_$idx")
                        )
                    }
                }
            }
        }

        // Next Round / Reset Button
        Button(
            onClick = {
                if (session.isLocalOnly) {
                    boardState = TicTacToeEngine.nextRound(boardState)
                } else if (session.isHost) {
                    sessionManager.clearEndedSummary()
                    publishState(TicTacToeEngine.nextRound(boardState))
                } else {
                    sessionManager.sendAction(
                        TicTacToeEngine.encodeAction(TicTacToeActionPayload(type = "RESET"))
                    )
                }
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.accent,
                contentColor = palette.onAccent
            ),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 360.dp)
                .heightIn(min = 48.dp)
                .testTag("ttt_next_round_button")
        ) {
            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (boardState.winnerSymbol.isNotEmpty()) "راند بعدی" else "شروع مجدد صفحه",
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ScoreBadge(
    label: String,
    symbol: String,
    score: Int,
    active: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (active) color.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = modifier
            .border(
                width = if (active) 1.5.dp else 0.5.dp,
                color = if (active) color else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(14.dp)
            )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "$symbol • $score",
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                color = color,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun TicTacToeCell(
    value: String,
    isWinCell: Boolean,
    enabled: Boolean,
    xColor: Color,
    oColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = when {
            isWinCell && value == "X" -> xColor.copy(alpha = 0.24f)
            isWinCell && value == "O" -> oColor.copy(alpha = 0.24f)
            else -> MaterialTheme.colorScheme.surface
        },
        animationSpec = tween(250),
        label = "cellBg"
    )
    val strokeProgress by animateFloatAsState(
        targetValue = if (value.isNotEmpty()) 1f else 0f,
        animationSpec = tween(220),
        label = "symbolAnim"
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(
                width = if (isWinCell) 2.dp else 1.dp,
                color = when {
                    isWinCell && value == "X" -> xColor
                    isWinCell && value == "O" -> oColor
                    else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                },
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(targetState = value, label = "cellSymbol") { sym ->
            if (sym.isNotEmpty()) {
                Canvas(modifier = Modifier.fillMaxSize().padding(18.dp)) {
                    val strokeWidth = size.minDimension * 0.14f
                    if (sym == "X") {
                        val p = strokeProgress
                        drawLine(
                            color = xColor,
                            start = Offset(0f, 0f),
                            end = Offset(size.width * p, size.height * p),
                            strokeWidth = strokeWidth,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = xColor,
                            start = Offset(size.width, 0f),
                            end = Offset(size.width * (1f - p), size.height * p),
                            strokeWidth = strokeWidth,
                            cap = StrokeCap.Round
                        )
                    } else if (sym == "O") {
                        drawArc(
                            color = oColor,
                            startAngle = -90f,
                            sweepAngle = 360f * strokeProgress,
                            useCenter = false,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                        )
                    }
                }
            }
        }
    }
}
