package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.games.ActiveGameSession
import com.example.games.ChuzanActionPayload
import com.example.games.ChuzanAi
import com.example.games.ChuzanAudioEngine
import com.example.games.ChuzanBoardGraph
import com.example.games.ChuzanCodec
import com.example.games.ChuzanColor
import com.example.games.ChuzanEngine
import com.example.games.ChuzanGameState
import com.example.games.ChuzanMillEvent
import com.example.games.ChuzanMillType
import com.example.games.ChuzanMode
import com.example.games.ChuzanMoveVisual
import com.example.games.ChuzanPhase
import com.example.games.ChuzanPlayerStats
import com.example.games.GameBridgeEvent
import com.example.games.GameSessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private val BoardFrameDark = Color(0xFF351D10)
private val BoardFrameMid = Color(0xFF5D3821)
private val BoardBrassPin = Color(0xFFD9A648)
private val BoardCreamTop = Color(0xFFF0DEC2)
private val BoardCreamBottom = Color(0xFFD8BA8F)
private val BoardLineWhite = Color(0xFFFFFCF7)
private val BoardNodeBorder = Color(0xFF5A3720)
private val RedPieceCore = Color(0xFFD62828)
private val RedPieceDark = Color(0xFF7D1111)
private val RedPieceLight = Color(0xFFFF8888)
private val BluePieceCore = Color(0xFF1E64DC)
private val BluePieceDark = Color(0xFF0E357D)
private val BluePieceLight = Color(0xFF84B8FF)
private val ChuzGold = Color(0xFFF59E0B)
private val DoberFlame = Color(0xFFFFC83D)
private val LegalMoveGreen = Color(0xFF10B981)
private val CaptureTargetRed = Color(0xFFEF4444)

private fun Int.toPersianDigits(): String {
    val persian = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')
    return toString().map { ch ->
        if (ch in '0'..'9') persian[ch - '0'] else ch
    }.joinToString("")
}

private fun String.toPersianDigitsString(): String {
    val persian = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')
    return map { ch ->
        if (ch in '0'..'9') persian[ch - '0'] else ch
    }.joinToString("")
}

/**
 * Crisp Chuzan board emblem used on GamesHubScreen.
 */
@Composable
fun ChuzanBoardEmblem(
    modifier: Modifier = Modifier,
    showSamplePieces: Boolean = true
) {
    Canvas(modifier = modifier) {
        val side = min(size.width, size.height)
        val left = (size.width - side) / 2f
        val top = (size.height - side) / 2f

        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(BoardFrameMid, BoardFrameDark),
                start = Offset(left, top),
                end = Offset(left + side, top + side)
            ),
            topLeft = Offset(left, top),
            size = Size(side, side),
            cornerRadius = CornerRadius(side * 0.12f, side * 0.12f)
        )

        val inset = side * 0.08f
        val innerSide = side - inset * 2f
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(BoardCreamTop, BoardCreamBottom),
                startY = top + inset,
                endY = top + inset + innerSide
            ),
            topLeft = Offset(left + inset, top + inset),
            size = Size(innerSide, innerSide),
            cornerRadius = CornerRadius(side * 0.06f, side * 0.06f)
        )

        fun pt(nodeId: Int): Offset {
            val n = ChuzanBoardGraph.nodes[nodeId]
            return Offset(
                x = left + inset + n.x * innerSide,
                y = top + inset + n.y * innerSide
            )
        }

        val lineWidth = (side * 0.022f).coerceAtLeast(1.8f)
        for ((a, b) in ChuzanBoardGraph.edges) {
            drawLine(
                color = BoardLineWhite,
                start = pt(a),
                end = pt(b),
                strokeWidth = lineWidth,
                cap = StrokeCap.Round
            )
        }

        val nodeR = (side * 0.024f).coerceAtLeast(1.8f)
        for (i in 0 until ChuzanBoardGraph.NODE_COUNT) {
            val c = pt(i)
            drawCircle(color = BoardNodeBorder, radius = nodeR * 1.25f, center = c)
            drawCircle(color = BoardCreamTop, radius = nodeR * 0.75f, center = c)
        }

        if (showSamplePieces) {
            val r = side * 0.062f
            listOf(0, 8, 16, 11).forEach { id ->
                drawWoodenPiece(center = pt(id), radius = r, color = ChuzanColor.RED, isSelected = false)
            }
            listOf(2, 10, 18, 15).forEach { id ->
                drawWoodenPiece(center = pt(id), radius = r, color = ChuzanColor.BLUE, isSelected = false)
            }
        }
    }
}

/**
 * Unified interactive Chuzan board game view embedded in GamePlayScreen.
 *
 * Supports all 3 modes seamlessly using the user's real Peyk display name:
 * - Wi-Fi Direct multiplayer (Host-Authoritative sync via GameSessionManager)
 * - Single-level strategic AI («هوش مصنوعی»)
 * - Local two-player pass-and-play («بازیکن دوم»)
 */
@Composable
fun ChuzanGameView(
    session: ActiveGameSession,
    sessionManager: GameSessionManager,
    modifier: Modifier = Modifier,
    initialForcedState: ChuzanGameState? = null
) {
    val context = LocalContext.current
    val audioEngine = remember(context) { ChuzanAudioEngine(context) }

    DisposableEffect(audioEngine) {
        onDispose {
            audioEngine.release()
        }
    }

    val chuzanMode = remember(session.sessionId, session.isLocalOnly, session.isBotMode) {
        when {
            session.isBotMode -> ChuzanMode.VS_AI
            session.isLocalOnly -> ChuzanMode.LOCAL_TWO_PLAYER
            else -> ChuzanMode.WIFI_DIRECT
        }
    }

    val redPlayer = session.players.getOrNull(0)
    val bluePlayer = session.players.getOrNull(1)
    val hostPlayerName = (redPlayer?.name ?: session.myName).ifBlank { ChuzanEngine.DEFAULT_PLAYER_ONE_NAME }
    val guestPlayerName = when (chuzanMode) {
        ChuzanMode.VS_AI -> ChuzanEngine.FIXED_AI_NAME
        ChuzanMode.LOCAL_TWO_PLAYER -> ChuzanEngine.FIXED_SECOND_PLAYER_NAME
        ChuzanMode.WIFI_DIRECT -> bluePlayer?.name?.ifBlank { ChuzanEngine.FIXED_SECOND_PLAYER_NAME }
            ?: ChuzanEngine.FIXED_SECOND_PLAYER_NAME
    }

    var matchNonce by remember(session.sessionId) { mutableIntStateOf(0) }
    var gameState by remember(session.sessionId) {
        mutableStateOf(
            initialForcedState ?: ChuzanCodec.decodeState(session.stateJson) ?: ChuzanEngine.newMatch(
                mode = chuzanMode,
                playerOneName = hostPlayerName,
                playerTwoName = guestPlayerName
            )
        )
    }

    val myColor = if (session.isHost) ChuzanColor.RED else ChuzanColor.BLUE
    val isPeerConnectedInWifi = chuzanMode != ChuzanMode.WIFI_DIRECT || session.players.size >= 2

    fun publishState(next: ChuzanGameState) {
        gameState = next
        if (session.isHost && !session.isLocalOnly) {
            val nextTurnPeer = if (next.currentTurn == ChuzanColor.RED) {
                redPlayer?.peerId ?: session.hostPeerId
            } else {
                bluePlayer?.peerId.orEmpty()
            }
            sessionManager.broadcastState(
                turnPeerId = nextTurnPeer,
                stateJson = ChuzanCodec.encodeState(next)
            )
            if (next.phase == ChuzanPhase.GAME_OVER && next.winner != null) {
                val winnerPeer = if (next.winner == ChuzanColor.RED) {
                    redPlayer?.peerId ?: session.hostPeerId
                } else {
                    bluePlayer?.peerId.orEmpty()
                }
                val winnerName = next.statsOf(next.winner).name
                sessionManager.finishGame(
                    winnerPeerId = winnerPeer,
                    winnerName = winnerName,
                    summaryText = "برنده چوزان: $winnerName"
                )
            }
        }
    }

    // Keep player 2 name synced in Wi-Fi Direct once guest joins session
    LaunchedEffect(bluePlayer?.name, chuzanMode) {
        if (chuzanMode == ChuzanMode.WIFI_DIRECT && bluePlayer != null &&
            gameState.blueStats.name != bluePlayer.name
        ) {
            val synced = gameState.copy(blueStats = gameState.blueStats.copy(name = bluePlayer.name))
            if (session.isHost) {
                publishState(synced)
            } else {
                gameState = synced
            }
        }
    }

    // Guarantee Guest catches any state snapshot that arrived before bridgeEvents collector attached
    LaunchedEffect(session.stateVersion, session.stateJson) {
        if (!session.isHost && session.stateJson.isNotBlank() && session.stateJson != "{}") {
            ChuzanCodec.decodeState(session.stateJson)?.let { decoded ->
                if (decoded.turnToken == 1L && decoded.redStats.movesCount == 0 &&
                    decoded.blueStats.movesCount == 0 &&
                    (gameState.redStats.movesCount > 0 || gameState.blueStats.movesCount > 0 || gameState.phase == ChuzanPhase.GAME_OVER)
                ) {
                    matchNonce += 1
                }
                gameState = decoded
            }
        }
    }

    // Listen for Wi-Fi Direct remote state and guest actions
    LaunchedEffect(session.sessionId) {
        sessionManager.bridgeEvents.collect { ev ->
            when (ev) {
                is GameBridgeEvent.State -> {
                    if (!session.isHost) {
                        ChuzanCodec.decodeState(ev.stateJson)?.let { decoded ->
                            if (decoded.turnToken == 1L && decoded.redStats.movesCount == 0 &&
                                decoded.blueStats.movesCount == 0 &&
                                (gameState.redStats.movesCount > 0 || gameState.blueStats.movesCount > 0 || gameState.phase == ChuzanPhase.GAME_OVER)
                            ) {
                                matchNonce += 1
                            }
                            gameState = decoded
                        }
                    }
                }
                is GameBridgeEvent.Action -> {
                    if (session.isHost && !session.isLocalOnly) {
                        val payload = ChuzanCodec.decodeAction(ev.payloadJson) ?: return@collect
                        when (payload.type) {
                            "TAP_NODE" -> {
                                val senderColor = if (ev.senderPeerId == session.hostPeerId) {
                                    ChuzanColor.RED
                                } else {
                                    ChuzanColor.BLUE
                                }
                                if (gameState.phase != ChuzanPhase.GAME_OVER &&
                                    gameState.currentTurn == senderColor
                                ) {
                                    val updated = ChuzanEngine.applyTap(gameState, payload.nodeId)
                                    if (updated != gameState) {
                                        publishState(updated)
                                    }
                                }
                            }
                            "REPLAY" -> {
                                sessionManager.clearEndedSummary()
                                matchNonce += 1
                                val fresh = ChuzanEngine.newMatch(
                                    mode = ChuzanMode.WIFI_DIRECT,
                                    playerOneName = hostPlayerName,
                                    playerTwoName = guestPlayerName
                                )
                                publishState(fresh)
                            }
                        }
                    }
                }
                is GameBridgeEvent.PlayerJoined -> {
                    if (session.isHost && !session.isLocalOnly) {
                        val updated = gameState.copy(
                            blueStats = gameState.blueStats.copy(name = ev.player.name)
                        )
                        publishState(updated)
                    }
                }
                else -> Unit
            }
        }
    }

    var secondsRemaining by remember(matchNonce, gameState.turnToken, isPeerConnectedInWifi) {
        mutableIntStateOf(ChuzanEngine.TURN_DURATION_SECONDS)
    }
    var activeMillBanner by remember { mutableStateOf<ChuzanMillEvent?>(null) }
    var lastCelebratedMillId by remember { mutableLongStateOf(-1L) }

    // Fixed 60-second turn timer (resets per completed turn; non-punitive timeout notice at 0).
    LaunchedEffect(matchNonce, gameState.turnToken, gameState.phase, isPeerConnectedInWifi) {
        if (gameState.phase == ChuzanPhase.GAME_OVER || !isPeerConnectedInWifi) return@LaunchedEffect
        while (secondsRemaining > 0) {
            delay(1000L)
            secondsRemaining -= 1
        }
    }

    // Celebrate new «چوز» or «دوبرچوزان» visually + fixed audio for «دوبرچوزان».
    LaunchedEffect(matchNonce, gameState.lastMillEvent?.id) {
        val ev = gameState.lastMillEvent ?: return@LaunchedEffect
        if (ev.id != lastCelebratedMillId) {
            lastCelebratedMillId = ev.id
            activeMillBanner = ev
            if (ev.type == ChuzanMillType.DOBER_CHUZAN) {
                audioEngine.playDoberChuzan()
            }
            delay(if (ev.type == ChuzanMillType.DOBER_CHUZAN) 2100L else 1400L)
            if (activeMillBanner?.id == ev.id) {
                activeMillBanner = null
            }
        }
    }

    // Fixed move sound + smooth interpolation animation on piece move/placement
    val moveProgress = remember { Animatable(1f) }
    var activeMoveVisual by remember { mutableStateOf<ChuzanMoveVisual?>(null) }
    var lastObservedVisualId by remember { mutableLongStateOf(gameState.lastMoveVisual?.id ?: -1L) }

    LaunchedEffect(matchNonce, gameState.lastMoveVisual?.id) {
        val mv = gameState.lastMoveVisual ?: return@LaunchedEffect
        if (mv.id != lastObservedVisualId) {
            lastObservedVisualId = mv.id
            audioEngine.playMove()
            if (mv.fromNode != null) {
                activeMoveVisual = mv
                moveProgress.snapTo(0f)
                moveProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing)
                )
                activeMoveVisual = null
            }
        }
    }

    // Fixed selection sound when a piece becomes selected
    var lastSelectedNode by remember(session.sessionId) { mutableStateOf(gameState.selectedNode) }
    LaunchedEffect(gameState.selectedNode) {
        if (gameState.selectedNode != null && gameState.selectedNode != lastSelectedNode) {
            audioEngine.playSelect()
        }
        lastSelectedNode = gameState.selectedNode
    }

    // Single-level Strategic AI turn execution (including sequential step-by-step capture).
    LaunchedEffect(matchNonce, gameState.turnToken, gameState.phase, gameState.pendingCaptures) {
        if (!gameState.isAiTurn()) return@LaunchedEffect
        when (gameState.phase) {
            ChuzanPhase.PLACEMENT -> {
                delay(420L)
                val target = withContext(Dispatchers.Default) {
                    ChuzanAi.choosePlacement(gameState)
                }
                if (target != null && gameState.isAiTurn()) {
                    gameState = ChuzanEngine.placePiece(gameState, target)
                }
            }
            ChuzanPhase.MOVEMENT -> {
                delay(460L)
                val move = withContext(Dispatchers.Default) {
                    ChuzanAi.chooseMove(gameState)
                }
                if (move != null && gameState.isAiTurn()) {
                    gameState = ChuzanEngine.selectPiece(gameState, move.first)
                    delay(220L)
                    gameState = ChuzanEngine.movePiece(gameState, move.first, move.second)
                }
            }
            ChuzanPhase.CAPTURE -> {
                delay(520L)
                val target = withContext(Dispatchers.Default) {
                    ChuzanAi.chooseCapture(gameState)
                }
                if (target != null && gameState.isAiTurn()) {
                    gameState = ChuzanEngine.capturePiece(gameState, target)
                }
            }
            ChuzanPhase.GAME_OVER -> Unit
        }
    }

    val isInteractiveTurn = when {
        session.hostHasLeft -> false
        gameState.phase == ChuzanPhase.GAME_OVER -> false
        chuzanMode == ChuzanMode.VS_AI -> gameState.currentTurn == ChuzanColor.RED
        chuzanMode == ChuzanMode.LOCAL_TWO_PLAYER -> true
        else -> isPeerConnectedInWifi && gameState.currentTurn == myColor
    }

    val handleNodeTap: (Int) -> Unit = { nodeId ->
        if (isInteractiveTurn) {
            if (chuzanMode == ChuzanMode.WIFI_DIRECT && !session.isHost) {
                sessionManager.sendAction(
                    ChuzanCodec.encodeAction(ChuzanActionPayload(type = "TAP_NODE", nodeId = nodeId))
                )
            } else {
                val updated = ChuzanEngine.applyTap(gameState, nodeId)
                if (updated != gameState) {
                    publishState(updated)
                }
            }
        }
    }

    val handleReplay: () -> Unit = {
        activeMillBanner = null
        activeMoveVisual = null
        if (chuzanMode == ChuzanMode.WIFI_DIRECT && !session.isHost) {
            sessionManager.sendAction(
                ChuzanCodec.encodeAction(ChuzanActionPayload(type = "REPLAY"))
            )
        } else {
            sessionManager.clearEndedSummary()
            matchNonce += 1
            val fresh = ChuzanEngine.newMatch(
                mode = chuzanMode,
                playerOneName = hostPlayerName,
                playerTwoName = guestPlayerName
            )
            publishState(fresh)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            // Compact Top Timer + Blue Player Card Row
            ChuzanPlayerHudCard(
                stats = gameState.blueStats,
                isActiveTurn = isPeerConnectedInWifi &&
                    gameState.phase != ChuzanPhase.GAME_OVER &&
                    gameState.currentTurn == ChuzanColor.BLUE,
                isAiThinking = gameState.isAiTurn(),
                trailingBadge = {
                    TurnCountdownBadge(
                        secondsRemaining = secondsRemaining,
                        isGameOver = gameState.phase == ChuzanPhase.GAME_OVER
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .testTag("chuzan_blue_stats_card")
            )

            // Concise Turn & Phase Status Strip
            ChuzanStatusStrip(
                gameState = gameState,
                secondsRemaining = secondsRemaining,
                waitingForWifiPeer = !isPeerConnectedInWifi,
                hostHasLeft = session.hostHasLeft,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .testTag("chuzan_status_banner")
            )

            // Centered Strictly Top-Down 2D Square Board (forced LTR internally so Canvas == Hitboxes)
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                val boardSide = if (maxWidth < maxHeight) maxWidth else maxHeight
                val clampedSide = boardSide.coerceAtMost(520.dp)

                val legalDestinations = remember(gameState, isInteractiveTurn) {
                    val sel = gameState.selectedNode
                    if (isInteractiveTurn &&
                        gameState.phase == ChuzanPhase.MOVEMENT &&
                        sel != null
                    ) {
                        ChuzanEngine.legalTargetsForNode(gameState, sel).toSet()
                    } else {
                        emptySet()
                    }
                }
                val captureTargets = remember(gameState, isInteractiveTurn) {
                    if (isInteractiveTurn && gameState.phase == ChuzanPhase.CAPTURE) {
                        val opp = gameState.currentTurn.other()
                        (0 until ChuzanBoardGraph.NODE_COUNT)
                            .filter { gameState.board[it] == opp }
                            .toSet()
                    } else {
                        emptySet()
                    }
                }

                Box(
                    modifier = Modifier.size(clampedSide),
                    contentAlignment = Alignment.Center
                ) {
                    ChuzanInteractiveBoard(
                        gameState = gameState,
                        legalDestinations = legalDestinations,
                        captureTargets = captureTargets,
                        activeMoveVisual = activeMoveVisual,
                        moveProgress = moveProgress.value,
                        activeMillBanner = activeMillBanner,
                        onNodeTap = handleNodeTap,
                        modifier = Modifier
                            .fillMaxSize()
                            .aspectRatio(1f)
                            .testTag("chuzan_board")
                    )

                    // «چوز» visual notification overlay
                    androidx.compose.animation.AnimatedVisibility(
                        visible = activeMillBanner?.type == ChuzanMillType.CHUZ,
                        enter = scaleIn(spring(dampingRatio = 0.65f)) + fadeIn(tween(160)),
                        exit = scaleOut(tween(200)) + fadeOut(tween(200)),
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        ChuzCelebrationBanner(
                            scorer = activeMillBanner?.scorer ?: gameState.currentTurn
                        )
                    }

                    // «دوبرچوزان» dramatic visual celebration overlay
                    androidx.compose.animation.AnimatedVisibility(
                        visible = activeMillBanner?.type == ChuzanMillType.DOBER_CHUZAN,
                        enter = scaleIn(spring(dampingRatio = 0.55f)) + fadeIn(tween(180)),
                        exit = scaleOut(tween(220)) + fadeOut(tween(220)),
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        DoberChuzanCelebrationBanner(
                            scorer = activeMillBanner?.scorer ?: gameState.currentTurn
                        )
                    }
                }
            }

            // Bottom Player Card: Red (Host / Player 1)
            ChuzanPlayerHudCard(
                stats = gameState.redStats,
                isActiveTurn = isPeerConnectedInWifi &&
                    gameState.phase != ChuzanPhase.GAME_OVER &&
                    gameState.currentTurn == ChuzanColor.RED,
                isAiThinking = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .testTag("chuzan_red_stats_card")
            )
        }

        // End-of-Game Summary Overlay with ONLY ONE button («بازی مجدد»)
        if (gameState.phase == ChuzanPhase.GAME_OVER && gameState.winner != null) {
            ChuzanGameOverOverlay(
                state = gameState,
                onReplay = handleReplay
            )
        }
    }
}

@Composable
private fun TurnCountdownBadge(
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

private fun formatChuzanTime(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val mins = s / 60
    val secs = s % 60
    return "%02d:%02d".format(mins, secs).toPersianDigitsString()
}

@Composable
private fun ChuzanPlayerHudCard(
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
private fun HudStatChip(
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
private fun ChuzanStatusStrip(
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
private fun ChuzanInteractiveBoard(
    gameState: ChuzanGameState,
    legalDestinations: Set<Int>,
    captureTargets: Set<Int>,
    activeMoveVisual: ChuzanMoveVisual?,
    moveProgress: Float,
    activeMillBanner: ChuzanMillEvent?,
    onNodeTap: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "chuzan_board_pulse")
    val guidePulse by infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "chuzan_guide_pulse"
    )
    val millGlowPulse = remember { Animatable(0.75f) }
    LaunchedEffect(activeMillBanner?.id) {
        if (activeMillBanner != null) {
            while (true) {
                millGlowPulse.animateTo(1f, tween(340))
                millGlowPulse.animateTo(0.55f, tween(340))
            }
        } else {
            millGlowPulse.snapTo(0.75f)
        }
    }
    val millPulse = millGlowPulse.value
    val density = LocalDensity.current

    // CRITICAL: Force LayoutDirection.Ltr inside board coordinates so Canvas LTR coordinates
    // and interactive node hitboxes NEVER mirror or misalign under RTL app locale!
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(modifier = modifier) {
            val boardPx = with(density) { min(maxWidth.toPx(), maxHeight.toPx()) }
            val boardDp = with(density) { boardPx.toDp() }
            val inset = boardPx * 0.055f
            val innerSide = boardPx - inset * 2f
            val snapRadiusPx = (innerSide * 0.085f).coerceAtLeast(with(density) { 20.dp.toPx() })

            fun nodeCenterPx(nodeId: Int): Offset {
                val n = ChuzanBoardGraph.nodes[nodeId]
                return Offset(
                    x = inset + n.x * innerSide,
                    y = inset + n.y * innerSide
                )
            }

            val latestOnNodeTap by rememberUpdatedState(onNodeTap)

            // 1. Strictly Top-Down 2D Square Board, Legal-Move Previews & Pieces Canvas
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .shadow(14.dp, RoundedCornerShape(22.dp))
                    .pointerInput(boardPx) {
                        detectTapGestures { tapOffset ->
                            var bestId = -1
                            var bestDist = Float.MAX_VALUE
                            for (i in 0 until ChuzanBoardGraph.NODE_COUNT) {
                                val c = nodeCenterPx(i)
                                val d = hypot(tapOffset.x - c.x, tapOffset.y - c.y)
                                if (d < bestDist) {
                                    bestDist = d
                                    bestId = i
                                }
                            }
                            if (bestId >= 0 && bestDist <= snapRadiusPx) {
                                latestOnNodeTap(bestId)
                            }
                        }
                    }
            ) {
                val w = size.width
                val h = size.height
                val side = min(w, h)
                val pad = side * 0.055f
                val playSide = side - pad * 2f

                // Rich walnut wooden frame with subtle inner brass bezel & corner pins
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(BoardFrameMid, BoardFrameDark),
                        start = Offset.Zero,
                        end = Offset(side, side)
                    ),
                    topLeft = Offset.Zero,
                    size = Size(side, side),
                    cornerRadius = CornerRadius(side * 0.055f, side * 0.055f)
                )
                drawRoundRect(
                    color = BoardBrassPin.copy(alpha = 0.42f),
                    topLeft = Offset(side * 0.014f, side * 0.014f),
                    size = Size(side * 0.972f, side * 0.972f),
                    cornerRadius = CornerRadius(side * 0.045f, side * 0.045f),
                    style = Stroke(width = 1.8.dp.toPx())
                )
                // Four subtle corner brass rivets
                val pinInset = side * 0.03f
                val pinR = (side * 0.009f).coerceAtLeast(2.2f)
                listOf(
                    Offset(pinInset, pinInset),
                    Offset(side - pinInset, pinInset),
                    Offset(pinInset, side - pinInset),
                    Offset(side - pinInset, side - pinInset)
                ).forEach { pinPos ->
                    drawCircle(color = BoardBrassPin.copy(alpha = 0.72f), radius = pinR, center = pinPos)
                }

                // Cream flat wooden board face with subtle recessed edge
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(BoardCreamTop, BoardCreamBottom),
                        startY = pad,
                        endY = pad + playSide
                    ),
                    topLeft = Offset(pad, pad),
                    size = Size(playSide, playSide),
                    cornerRadius = CornerRadius(side * 0.03f, side * 0.03f)
                )
                drawRoundRect(
                    color = Color(0xFF4A2B18).copy(alpha = 0.35f),
                    topLeft = Offset(pad, pad),
                    size = Size(playSide, playSide),
                    cornerRadius = CornerRadius(side * 0.03f, side * 0.03f),
                    style = Stroke(width = 1.6.dp.toPx())
                )

                fun pt(id: Int): Offset {
                    val n = ChuzanBoardGraph.nodes[id]
                    return Offset(pad + n.x * playSide, pad + n.y * playSide)
                }

                // Symmetrical white lines (squares + midpoint spokes + corner diagonals)
                val lineStroke = 3.2.dp.toPx()
                for ((a, b) in ChuzanBoardGraph.edges) {
                    drawLine(
                        color = Color(0xFF3E2414).copy(alpha = 0.16f),
                        start = pt(a) + Offset(0f, 1.8f),
                        end = pt(b) + Offset(0f, 1.8f),
                        strokeWidth = lineStroke + 1.8f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = BoardLineWhite,
                        start = pt(a),
                        end = pt(b),
                        strokeWidth = lineStroke,
                        cap = StrokeCap.Round
                    )
                }

                // Legal move path lines when moving adjacent (clear visual guide from selected piece)
                val selectedNode = gameState.selectedNode
                if (selectedNode != null &&
                    legalDestinations.isNotEmpty() &&
                    !gameState.isCurrentPlayerFlying()
                ) {
                    val srcPt = pt(selectedNode)
                    val dashPath = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                    for (dest in legalDestinations) {
                        drawLine(
                            color = LegalMoveGreen.copy(alpha = 0.55f * guidePulse),
                            start = srcPt,
                            end = pt(dest),
                            strokeWidth = 4.2.dp.toPx(),
                            cap = StrokeCap.Round,
                            pathEffect = dashPath
                        )
                    }
                }

                // Highlight newly formed mill line(s) ONLY during active celebration
                if (activeMillBanner != null) {
                    val glowColor = if (activeMillBanner.type == ChuzanMillType.DOBER_CHUZAN) {
                        DoberFlame.copy(alpha = 0.92f * millPulse)
                    } else {
                        ChuzGold.copy(alpha = 0.88f * millPulse)
                    }
                    for (line in activeMillBanner.formedLines) {
                        drawLine(
                            color = glowColor,
                            start = pt(line[0]),
                            end = pt(line[2]),
                            strokeWidth = 8.5.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }

                // Subtle last-move footprint & destination aura
                val lastVisual = gameState.lastMoveVisual
                if (lastVisual != null && activeMoveVisual == null) {
                    lastVisual.fromNode?.let { fromIdx ->
                        if (gameState.board[fromIdx] == null) {
                            drawCircle(
                                color = ChuzGold.copy(alpha = 0.36f),
                                radius = 8.dp.toPx(),
                                center = pt(fromIdx),
                                style = Stroke(width = 2.dp.toPx())
                            )
                        }
                    }
                    if (gameState.board[lastVisual.toNode] != null && gameState.selectedNode != lastVisual.toNode) {
                        val lastR = (playSide * 0.056f).coerceIn(14.dp.toPx(), 23.dp.toPx()) * 1.24f
                        drawCircle(
                            color = ChuzGold.copy(alpha = 0.50f),
                            radius = lastR,
                            center = pt(lastVisual.toNode),
                            style = Stroke(width = 2.2.dp.toPx())
                        )
                    }
                }

                // 24 exact carved node sockets
                val nodeRadius = 5.8.dp.toPx()
                for (i in 0 until ChuzanBoardGraph.NODE_COUNT) {
                    val c = pt(i)
                    drawCircle(color = BoardNodeBorder, radius = nodeRadius + 1.6f, center = c)
                    drawCircle(color = BoardCreamTop, radius = nodeRadius * 0.72f, center = c)
                }

                // Legal move destination preview rings on tapped piece!
                if (legalDestinations.isNotEmpty()) {
                    val destOuterR = (playSide * 0.048f).coerceIn(12.dp.toPx(), 19.dp.toPx())
                    for (dest in legalDestinations) {
                        val c = pt(dest)
                        drawCircle(
                            color = LegalMoveGreen.copy(alpha = 0.18f + 0.14f * guidePulse),
                            radius = destOuterR * (0.95f + 0.12f * guidePulse),
                            center = c
                        )
                        drawCircle(
                            color = LegalMoveGreen.copy(alpha = 0.75f + 0.25f * guidePulse),
                            radius = destOuterR,
                            center = c,
                            style = Stroke(width = 2.6.dp.toPx())
                        )
                        drawCircle(
                            color = LegalMoveGreen,
                            radius = destOuterR * 0.34f,
                            center = c
                        )
                    }
                }

                // Pieces
                val pieceRadius = (playSide * 0.056f).coerceIn(14.dp.toPx(), 23.dp.toPx())
                val hideMovingTarget = activeMoveVisual != null && moveProgress < 1f
                for (i in 0 until ChuzanBoardGraph.NODE_COUNT) {
                    if (hideMovingTarget && activeMoveVisual.toNode == i) continue
                    val color = gameState.board[i] ?: continue
                    val isSelected = gameState.selectedNode == i
                    val isCaptureTarget = i in captureTargets
                    if (isCaptureTarget) {
                        drawCircle(
                            color = CaptureTargetRed.copy(alpha = 0.22f * guidePulse),
                            radius = pieceRadius * 1.44f,
                            center = pt(i)
                        )
                        drawCircle(
                            color = CaptureTargetRed.copy(alpha = 0.85f * guidePulse),
                            radius = pieceRadius * 1.28f,
                            center = pt(i),
                            style = Stroke(width = 2.6.dp.toPx())
                        )
                    }
                    drawWoodenPiece(
                        center = pt(i),
                        radius = if (isSelected) pieceRadius * 1.10f else pieceRadius,
                        color = color,
                        isSelected = isSelected
                    )
                }

                // Smooth moving token interpolation overlay with subtle mid-flight lift
                if (activeMoveVisual != null && activeMoveVisual.fromNode != null && moveProgress < 1f) {
                    val p0 = pt(activeMoveVisual.fromNode)
                    val p1 = pt(activeMoveVisual.toNode)
                    val cur = Offset(
                        x = p0.x + (p1.x - p0.x) * moveProgress,
                        y = p0.y + (p1.y - p0.y) * moveProgress
                    )
                    val lift = kotlin.math.sin(moveProgress * kotlin.math.PI.toFloat()) * 0.14f
                    drawWoodenPiece(
                        center = cur,
                        radius = pieceRadius * (1.06f + lift),
                        color = activeMoveVisual.color,
                        isSelected = false
                    )
                }
            }

            // 2. Non-overlapping proportional node hitboxes strictly in LTR physical coordinates
            val hitSize = (boardDp * 0.112f).coerceIn(14.dp, 46.dp)
            val hitHalfPx = with(density) { (hitSize / 2f).toPx() }
            for (nodeId in 0 until ChuzanBoardGraph.NODE_COUNT) {
                val center = nodeCenterPx(nodeId)
                val occupant = gameState.board[nodeId]
                val desc = when {
                    nodeId in legalDestinations -> "خانه $nodeId مقصد مجاز"
                    nodeId in captureTargets -> "خانه $nodeId مهره قابل حذف"
                    occupant == ChuzanColor.RED -> "خانه $nodeId مهره قرمز"
                    occupant == ChuzanColor.BLUE -> "خانه $nodeId مهره آبی"
                    else -> "خانه $nodeId خالی"
                }
                Box(
                    modifier = Modifier
                        .absoluteOffset {
                            IntOffset(
                                x = (center.x - hitHalfPx).roundToInt(),
                                y = (center.y - hitHalfPx).roundToInt()
                            )
                        }
                        .size(hitSize)
                        .clip(CircleShape)
                        .semantics { contentDescription = desc }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = { latestOnNodeTap(nodeId) }
                        )
                        .testTag("chuzan_node_$nodeId")
                )
            }
        }
    }
}

private fun DrawScope.drawWoodenPiece(
    center: Offset,
    radius: Float,
    color: ChuzanColor,
    isSelected: Boolean
) {
    val core = if (color == ChuzanColor.RED) RedPieceCore else BluePieceCore
    val dark = if (color == ChuzanColor.RED) RedPieceDark else BluePieceDark
    val light = if (color == ChuzanColor.RED) RedPieceLight else BluePieceLight

    if (isSelected) {
        drawCircle(
            color = Color(0xFFFACC15),
            radius = radius * 1.24f,
            center = center,
            style = Stroke(width = (radius * 0.22f).coerceAtLeast(3f))
        )
        drawCircle(
            color = Color(0xFFFACC15).copy(alpha = 0.22f),
            radius = radius * 1.40f,
            center = center
        )
    }

    drawCircle(
        color = Color.Black.copy(alpha = 0.36f),
        radius = radius * 1.04f,
        center = center + Offset(0f, radius * 0.16f)
    )

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(core, dark),
            center = center - Offset(radius * 0.22f, radius * 0.22f),
            radius = radius * 1.15f
        ),
        radius = radius,
        center = center
    )

    drawCircle(
        color = lerp(core, light, 0.48f).copy(alpha = 0.58f),
        radius = radius * 0.72f,
        center = center,
        style = Stroke(width = (radius * 0.09f).coerceAtLeast(1.3f))
    )

    drawCircle(
        color = dark.copy(alpha = 0.38f),
        radius = radius * 0.40f,
        center = center,
        style = Stroke(width = (radius * 0.07f).coerceAtLeast(1.1f))
    )

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(light.copy(alpha = 0.58f), Color.Transparent),
            center = center - Offset(radius * 0.28f, radius * 0.28f),
            radius = radius * 0.58f
        ),
        radius = radius * 0.65f,
        center = center - Offset(radius * 0.14f, radius * 0.14f)
    )
}

@Composable
private fun ChuzCelebrationBanner(scorer: ChuzanColor) {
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
private fun DoberChuzanCelebrationBanner(scorer: ChuzanColor) {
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
private fun ChuzanGameOverOverlay(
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
private fun SummaryStatRow(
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
