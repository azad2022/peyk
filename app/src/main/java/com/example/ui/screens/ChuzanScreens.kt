package com.example.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.Timer
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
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
import com.example.games.GameBridgeEvent
import com.example.games.GameSessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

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


