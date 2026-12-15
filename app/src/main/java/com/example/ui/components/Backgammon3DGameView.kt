package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.games.ActiveGameSession
import com.example.games.BackgammonActionPayload
import com.example.games.BackgammonAudioEngine
import com.example.games.BackgammonEngine
import com.example.games.BackgammonMoveStep
import com.example.games.BackgammonPhase
import com.example.games.BackgammonState
import com.example.games.GameBridgeEvent
import com.example.games.GameSessionManager
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun Backgammon3DGameView(
    session: ActiveGameSession,
    sessionManager: GameSessionManager,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalChatPalette.current

    val audioEngine = remember { BackgammonAudioEngine(context) }
    DisposableEffect(Unit) {
        onDispose { audioEngine.release() }
    }

    var isMuted by remember { mutableStateOf(false) }
    var boardTheme by remember { mutableStateOf(BackgammonBoardTheme.PERSIAN_KHATAM) }
    var isAngled3D by remember { mutableStateOf(true) }

    var gameState by remember(session.sessionId) {
        mutableStateOf(
            BackgammonEngine.decodeState(session.stateJson) ?: BackgammonEngine.createInitialState()
        )
    }
    var selectedPoint by remember(session.sessionId) { mutableStateOf<Int?>(null) }

    val whitePlayer = session.players.getOrNull(0)
    val blackPlayer = session.players.getOrNull(1)

    val myColor = when {
        session.isLocalOnly && !session.isBotMode -> gameState.currentTurnColor
        session.isHost -> BackgammonEngine.WHITE
        else -> BackgammonEngine.BLACK
    }
    val perspectiveColor = when {
        session.isLocalOnly -> BackgammonEngine.WHITE
        session.isHost -> BackgammonEngine.WHITE
        else -> BackgammonEngine.BLACK
    }

    // 3D Animation drivers
    val diceAnim = remember { Animatable(1f) }
    val moveAnim = remember { Animatable(1f) }
    var lastObservedRollNonce by remember(session.sessionId) { mutableIntStateOf(gameState.turnRollNonce) }
    var lastObservedMoveNonce by remember(session.sessionId) { mutableIntStateOf(gameState.lastMoveNonce) }
    var lastObservedWinner by remember(session.sessionId) { mutableIntStateOf(gameState.winnerColor) }
    var animFrom by remember(session.sessionId) { mutableIntStateOf(-1) }
    var animTo by remember(session.sessionId) { mutableIntStateOf(-1) }
    var animColor by remember(session.sessionId) { mutableIntStateOf(0) }

    val pulseTransition = rememberInfiniteTransition(label = "beaconPulse")
    val highlightPulse by pulseTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseVal"
    )

    LaunchedEffect(isMuted) {
        audioEngine.muted = isMuted
    }

    LaunchedEffect(gameState.turnRollNonce) {
        if (gameState.turnRollNonce > lastObservedRollNonce) {
            lastObservedRollNonce = gameState.turnRollNonce
            val isDoubles = gameState.dice.size == 2 && gameState.dice[0] == gameState.dice[1] && gameState.remainingDice.size == 4
            audioEngine.playDiceRoll(isDoubles = isDoubles)
            diceAnim.snapTo(0f)
            diceAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
            )
        } else {
            lastObservedRollNonce = gameState.turnRollNonce
        }
    }

    LaunchedEffect(gameState.lastMoveNonce) {
        if (gameState.lastMoveNonce > lastObservedMoveNonce) {
            lastObservedMoveNonce = gameState.lastMoveNonce
            if (gameState.lastMoveFrom >= 0 && gameState.lastMoveTo >= 0) {
                animFrom = gameState.lastMoveFrom
                animTo = gameState.lastMoveTo
                animColor = gameState.currentTurnColor
                audioEngine.playCheckerClack(
                    isHit = gameState.lastMoveWasHit,
                    isBearOff = gameState.lastMoveTo == BackgammonEngine.POINT_BEAR_OFF
                )
                moveAnim.snapTo(0f)
                moveAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing)
                )
            }
        } else {
            lastObservedMoveNonce = gameState.lastMoveNonce
        }
    }

    LaunchedEffect(gameState.winnerColor) {
        if (gameState.winnerColor != 0 && lastObservedWinner == 0) {
            lastObservedWinner = gameState.winnerColor
            audioEngine.playVictoryFanfare()
        } else if (gameState.winnerColor == 0) {
            lastObservedWinner = 0
        }
    }

    fun publishState(next: BackgammonState) {
        gameState = next
        selectedPoint = null
        if (session.isHost && !session.isLocalOnly) {
            val nextTurnPeer = if (next.currentTurnColor == BackgammonEngine.WHITE) {
                whitePlayer?.peerId ?: session.hostPeerId
            } else {
                blackPlayer?.peerId.orEmpty()
            }
            sessionManager.broadcastState(
                turnPeerId = nextTurnPeer,
                stateJson = BackgammonEngine.encodeState(next)
            )
            if (next.winnerColor != 0) {
                val winnerPeer = if (next.winnerColor == BackgammonEngine.WHITE) {
                    whitePlayer?.peerId.orEmpty()
                } else {
                    blackPlayer?.peerId.orEmpty()
                }
                val winnerName = if (next.winnerColor == BackgammonEngine.WHITE) {
                    whitePlayer?.name ?: "سفید"
                } else {
                    blackPlayer?.name ?: "مشکی"
                }
                val summary = "🏆 برنده: $winnerName — ${BackgammonEngine.winTypeNameFa(next.winMultiplier)}"
                sessionManager.finishGame(winnerPeer, winnerName, summary)
            }
        }
    }

    fun applyPayloadOnHost(senderColor: Int, payload: BackgammonActionPayload): BackgammonState? {
        return when (payload.type) {
            "NEXT_ROUND" -> {
                sessionManager.clearEndedSummary()
                BackgammonEngine.nextRound(gameState)
            }
            "RESET_MATCH" -> {
                sessionManager.clearEndedSummary()
                BackgammonEngine.resetMatch()
            }
            "ROLL" -> {
                if (gameState.phase == BackgammonPhase.AWAITING_ROLL &&
                    (gameState.isOpeningRoll || gameState.currentTurnColor == senderColor)
                ) {
                    BackgammonEngine.rollDice(gameState)
                } else null
            }
            "STEP" -> {
                if (gameState.currentTurnColor == senderColor && gameState.phase == BackgammonPhase.MOVING) {
                    val step = BackgammonMoveStep(payload.fromPoint, payload.toPoint, payload.die)
                    val updated = BackgammonEngine.applyMoveStep(gameState, step)
                    if (updated != gameState) updated else null
                } else null
            }
            "SEQUENCE" -> {
                if (gameState.currentTurnColor == senderColor && gameState.phase == BackgammonPhase.MOVING) {
                    val updated = BackgammonEngine.applyMoveSequence(gameState, payload.steps)
                    if (updated != gameState) updated else null
                } else null
            }
            "UNDO" -> {
                if (gameState.currentTurnColor == senderColor) {
                    val updated = BackgammonEngine.undoLastStep(gameState)
                    if (updated != gameState) updated else null
                } else null
            }
            "CONFIRM_TURN" -> {
                if (gameState.currentTurnColor == senderColor) {
                    val updated = BackgammonEngine.confirmTurn(gameState)
                    if (updated != gameState) updated else null
                } else null
            }
            else -> null
        }
    }

    // Listen to remote P2P actions & authoritative states
    LaunchedEffect(session.sessionId) {
        sessionManager.bridgeEvents.collect { ev ->
            when (ev) {
                is GameBridgeEvent.State -> {
                    if (!session.isHost) {
                        BackgammonEngine.decodeState(ev.stateJson)?.let {
                            gameState = it
                            selectedPoint = null
                        }
                    }
                }
                is GameBridgeEvent.Action -> {
                    if (session.isHost && !session.isLocalOnly) {
                        val payload = BackgammonEngine.decodeAction(ev.payloadJson) ?: return@collect
                        val senderColor = if (ev.senderPeerId == session.hostPeerId) {
                            BackgammonEngine.WHITE
                        } else {
                            BackgammonEngine.BLACK
                        }
                        applyPayloadOnHost(senderColor, payload)?.let { next ->
                            publishState(next)
                        }
                    }
                }
                is GameBridgeEvent.PlayerJoined -> {
                    if (session.isHost && !session.isLocalOnly) {
                        publishState(gameState)
                    }
                }
                else -> Unit
            }
        }
    }

    // Smart AI Bot Turn Loop (never key on lastMoveNonce so multi-step turns aren't cancelled mid-sequence)
    LaunchedEffect(
        gameState.phase,
        gameState.currentTurnColor,
        gameState.turnRollNonce,
        session.isBotMode,
        session.sessionId
    ) {
        if (!session.isBotMode || gameState.currentTurnColor != BackgammonEngine.BLACK) return@LaunchedEffect
        when (gameState.phase) {
            BackgammonPhase.AWAITING_ROLL -> {
                delay(560L)
                gameState = BackgammonEngine.rollDice(gameState)
            }
            BackgammonPhase.MOVING -> {
                delay(580L)
                val snapshot = gameState
                val seq = withContext(Dispatchers.Default) {
                    BackgammonEngine.chooseBestTurnSequence(snapshot)
                }
                if (seq.isEmpty()) {
                    gameState = BackgammonEngine.confirmTurn(snapshot)
                } else {
                    var cur = snapshot
                    for (step in seq) {
                        cur = BackgammonEngine.applyMoveStep(cur, step)
                        gameState = cur
                        if (cur.phase != BackgammonPhase.MOVING) break
                        delay(420L)
                    }
                }
            }
            BackgammonPhase.CONFIRMING_TURN -> {
                delay(420L)
                audioEngine.playTurnConfirm()
                gameState = BackgammonEngine.confirmTurn(gameState)
            }
            BackgammonPhase.GAME_OVER -> Unit
        }
    }

    val isMyTurn = when {
        session.hostHasLeft -> false
        gameState.phase == BackgammonPhase.GAME_OVER -> false
        session.isBotMode -> gameState.currentTurnColor == BackgammonEngine.WHITE
        session.isLocalOnly -> true
        else -> (session.players.size >= 2) &&
            (gameState.isOpeningRoll || gameState.currentTurnColor == myColor)
    }

    // Auto-select Bar when current player has captured checkers and must re-enter first
    LaunchedEffect(gameState.phase, gameState.currentTurnColor, gameState.whiteBar, gameState.blackBar, isMyTurn) {
        if (isMyTurn &&
            gameState.phase == BackgammonPhase.MOVING &&
            BackgammonEngine.barCount(gameState, gameState.currentTurnColor) > 0
        ) {
            selectedPoint = BackgammonEngine.POINT_BAR
        }
    }

    val legalDestinations: Map<Int, List<BackgammonMoveStep>> = remember(
        gameState,
        selectedPoint,
        isMyTurn
    ) {
        val sel = selectedPoint
        if (!isMyTurn || sel == null || gameState.phase != BackgammonPhase.MOVING) {
            emptyMap()
        } else {
            BackgammonEngine.legalDestinationSequencesFrom(gameState, sel)
        }
    }

    val playableFromPoints: Set<Int> = remember(gameState, isMyTurn) {
        if (!isMyTurn || gameState.phase != BackgammonPhase.MOVING) {
            emptySet()
        } else {
            BackgammonEngine.legalNextSteps(gameState).mapTo(HashSet()) { it.fromPoint }
        }
    }

    fun dispatchAction(payload: BackgammonActionPayload) {
        if (session.isLocalOnly) {
            applyPayloadOnHost(gameState.currentTurnColor, payload)?.let { gameState = it }
        } else if (session.isHost) {
            applyPayloadOnHost(BackgammonEngine.WHITE, payload)?.let { publishState(it) }
        } else {
            sessionManager.sendAction(BackgammonEngine.encodeAction(payload))
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(boardTheme.backdropBottom)
    ) {
        // 1. Compact Luxury Scoreboard & Toolbar Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlayerHudCard(
                name = whitePlayer?.name ?: "سفید",
                isWhite = true,
                score = gameState.whiteScore,
                pipCount = BackgammonEngine.totalPips(gameState, BackgammonEngine.WHITE),
                borneOff = gameState.whiteBorneOff,
                isActive = gameState.phase != BackgammonPhase.GAME_OVER && gameState.currentTurnColor == BackgammonEngine.WHITE,
                modifier = Modifier.weight(1f)
            )

            // Center Compact Tools (Theme, 3D Pitch, Sound)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "راند ${gameState.roundNumber}",
                    style = MaterialTheme.typography.labelSmall,
                    color = boardTheme.frameAccentTrim,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        onClick = {
                            val all = BackgammonBoardTheme.entries
                            boardTheme = all[(boardTheme.ordinal + 1) % all.size]
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("backgammon_theme_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Palette,
                            contentDescription = "تغییر تم تخته",
                            tint = Color.White.copy(alpha = 0.88f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = { isAngled3D = !isAngled3D },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("backgammon_tilt_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ViewInAr,
                            contentDescription = "تغییر زاویه سه‌بعدی",
                            tint = if (isAngled3D) boardTheme.frameAccentTrim else Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = { isMuted = !isMuted },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("backgammon_mute_button")
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "قطع/وصل صدا",
                            tint = if (isMuted) Color(0xFFF87171) else Color.White.copy(alpha = 0.88f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            PlayerHudCard(
                name = blackPlayer?.name ?: "در انتظار حریف...",
                isWhite = false,
                score = gameState.blackScore,
                pipCount = BackgammonEngine.totalPips(gameState, BackgammonEngine.BLACK),
                borneOff = gameState.blackBorneOff,
                isActive = gameState.phase != BackgammonPhase.GAME_OVER && gameState.currentTurnColor == BackgammonEngine.BLACK,
                modifier = Modifier.weight(1f)
            )
        }

        // 2. Status Banner
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = when {
                gameState.winnerColor != 0 -> OnlineGreen.copy(alpha = 0.22f)
                gameState.autoPassedMessage != null -> Color(0xFFF59E0B).copy(alpha = 0.20f)
                else -> Color.White.copy(alpha = 0.08f)
            },
            border = BorderStroke(
                1.dp,
                when {
                    gameState.winnerColor != 0 -> OnlineGreen.copy(alpha = 0.55f)
                    isMyTurn -> boardTheme.frameAccentTrim.copy(alpha = 0.45f)
                    else -> Color.White.copy(alpha = 0.14f)
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (gameState.winnerColor != 0) {
                    Icon(
                        imageVector = Icons.Filled.EmojiEvents,
                        contentDescription = null,
                        tint = Color(0xFFFFD54F),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                val displayStatus = when {
                    session.hostHasLeft -> "میزبان اتاق را ترک کرد"
                    !session.isLocalOnly && session.players.size < 2 -> "در انتظار پیوستن بازیکن دوم به بازی..."
                    gameState.autoPassedMessage != null -> gameState.autoPassedMessage!!
                    else -> gameState.statusText
                }
                Text(
                    text = displayStatus,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("backgammon_status_banner")
                )
            }
        }

        // 3. Interactive 3D Board Canvas
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("backgammon_board")
        ) {
            Backgammon3DBoard(
                state = gameState,
                theme = boardTheme,
                perspectiveColor = perspectiveColor,
                selectedPoint = selectedPoint,
                legalDestinations = legalDestinations,
                playableFromPoints = playableFromPoints,
                interactiveEnabled = isMyTurn,
                pitchDeg = if (isAngled3D) 26f else 6f,
                diceAnimProgress = diceAnim.value,
                moveAnimProgress = moveAnim.value,
                animatingFromPoint = animFrom,
                animatingToPoint = animTo,
                animatingCheckerColor = animColor,
                diceHighlightPulse = highlightPulse,
                onDiceTrayTapped = {
                    if (isMyTurn && gameState.phase == BackgammonPhase.AWAITING_ROLL) {
                        dispatchAction(BackgammonActionPayload(type = "ROLL"))
                    }
                },
                onPointTapped = { logicalPoint ->
                    if (!isMyTurn || gameState.phase != BackgammonPhase.MOVING) return@Backgammon3DBoard

                    val curSelected = selectedPoint
                    val destSeq = if (curSelected != null) legalDestinations[logicalPoint] else null
                    if (destSeq != null && destSeq.isNotEmpty()) {
                        dispatchAction(
                            if (destSeq.size == 1) {
                                val s = destSeq.first()
                                BackgammonActionPayload(
                                    type = "STEP",
                                    fromPoint = s.fromPoint,
                                    toPoint = s.toPoint,
                                    die = s.die
                                )
                            } else {
                                BackgammonActionPayload(
                                    type = "SEQUENCE",
                                    steps = destSeq
                                )
                            }
                        )
                        selectedPoint = null
                    } else if (BackgammonEngine.barCount(gameState, gameState.currentTurnColor) > 0) {
                        // Force selecting Bar when burnt checker exists
                        if (logicalPoint == BackgammonEngine.POINT_BAR) {
                            audioEngine.playSelectChecker()
                            selectedPoint = BackgammonEngine.POINT_BAR
                        }
                    } else {
                        val ownsPoint = logicalPoint in 1..24 &&
                            BackgammonEngine.playerCheckersOn(
                                gameState.points,
                                logicalPoint,
                                gameState.currentTurnColor
                            ) > 0
                        if (ownsPoint) {
                            val seqs = BackgammonEngine.legalDestinationSequencesFrom(gameState, logicalPoint)
                            if (seqs.isNotEmpty()) {
                                audioEngine.playSelectChecker()
                                selectedPoint = if (curSelected == logicalPoint) null else logicalPoint
                            } else {
                                selectedPoint = null
                            }
                        } else {
                            selectedPoint = null
                        }
                    }
                }
            )
        }

        // 4. Bottom Action Dock (Single clear CTA + Undo when moving)
        Surface(
            color = boardTheme.frameOuter.copy(alpha = 0.85f),
            border = BorderStroke(1.dp, boardTheme.frameAccentTrim.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedVisibility(
                    visible = isMyTurn &&
                        (gameState.phase == BackgammonPhase.MOVING || gameState.phase == BackgammonPhase.CONFIRMING_TURN) &&
                        gameState.turnHistory.isNotEmpty(),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    OutlinedButton(
                        onClick = {
                            audioEngine.playSelectChecker()
                            dispatchAction(BackgammonActionPayload(type = "UNDO"))
                        },
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("backgammon_undo_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("برگشت", fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }

                when {
                    gameState.phase == BackgammonPhase.GAME_OVER -> {
                        Button(
                            onClick = { dispatchAction(BackgammonActionPayload(type = "NEXT_ROUND")) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = OnlineGreen,
                                contentColor = Color(0xFF032312)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("backgammon_next_round_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("شروع دست بعدی", fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        }
                    }
                    gameState.phase == BackgammonPhase.CONFIRMING_TURN && isMyTurn -> {
                        Button(
                            onClick = {
                                audioEngine.playTurnConfirm()
                                dispatchAction(BackgammonActionPayload(type = "CONFIRM_TURN"))
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = OnlineGreen,
                                contentColor = Color(0xFF032312)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("backgammon_confirm_button")
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(19.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("تایید حرکت و نوبت حریف", fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        }
                    }
                    gameState.phase == BackgammonPhase.AWAITING_ROLL && isMyTurn -> {
                        Button(
                            onClick = { dispatchAction(BackgammonActionPayload(type = "ROLL")) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = palette.onAccent
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("backgammon_roll_button")
                        ) {
                            Icon(Icons.Filled.Casino, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (gameState.isOpeningRoll) "ریختن تاس آغازین" else "ریختن تاس",
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1
                            )
                        }
                    }
                    else -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White.copy(alpha = 0.08f),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                val helper = when {
                                    !isMyTurn -> "در انتظار بازی ${BackgammonEngine.colorNameFa(gameState.currentTurnColor)}..."
                                    selectedPoint != null -> "خانه مقصد سبز رنگ را لمس کنید"
                                    else -> "یک مهره با حاشیه آبی را لمس کنید (${gameState.remainingDice.joinToString(" ، ")})"
                                }
                                Text(
                                    text = helper,
                                    color = Color.White.copy(alpha = 0.9f),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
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
}

@Composable
private fun PlayerHudCard(
    name: String,
    isWhite: Boolean,
    score: Int,
    pipCount: Int,
    borneOff: Int,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isActive) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.06f),
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 0.75.dp,
            color = if (isActive) Color(0xFFFFD54F) else Color.White.copy(alpha = 0.14f)
        ),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (isWhite) Color(0xFFFBF3E2) else Color(0xFF1E1B1E))
                    .border(
                        1.5.dp,
                        if (isWhite) Color(0xFFB59F78) else Color.White.copy(alpha = 0.45f),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "$score",
                    color = if (isWhite) Color(0xFF2B1C11) else Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "پیپ $pipCount • خروج $borneOff/15",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
