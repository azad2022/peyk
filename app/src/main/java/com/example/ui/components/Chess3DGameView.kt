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
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.games.ActiveGameSession
import com.example.games.ChessActionPayload
import com.example.games.ChessAudioEngine
import com.example.games.ChessEngine
import com.example.games.ChessGameResult
import com.example.games.ChessMove
import com.example.games.ChessState
import com.example.games.GameBridgeEvent
import com.example.games.GameSessionManager
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.LocalSoundEffectsEnabled
import com.example.ui.theme.OnlineGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun Chess3DGameView(
    session: ActiveGameSession,
    sessionManager: GameSessionManager,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalChatPalette.current
    val globalSoundEffectsEnabled = LocalSoundEffectsEnabled.current

    val audioEngine = remember { ChessAudioEngine(context) }
    DisposableEffect(Unit) {
        onDispose { audioEngine.release() }
    }

    var isMuted by remember { mutableStateOf(false) }
    var boardTheme by remember { mutableStateOf(ChessBoardTheme.ROYAL_WALNUT) }
    var isAngled3D by remember { mutableStateOf(true) }
    var manualFlipBlack by remember(session.sessionId) { mutableStateOf(false) }

    var gameState by remember(session.sessionId) {
        mutableStateOf(
            ChessEngine.decodeState(session.stateJson) ?: ChessEngine.createInitialState()
        )
    }
    var undoStack by remember(session.sessionId) { mutableStateOf<List<ChessState>>(emptyList()) }
    var selectedSquare by remember(session.sessionId) { mutableStateOf<Int?>(null) }
    var pendingPromotion by remember(session.sessionId) { mutableStateOf<Pair<Int, Int>?>(null) }

    val whitePlayer = session.players.getOrNull(0)
    val blackPlayer = session.players.getOrNull(1)

    val myColor = when {
        session.isLocalOnly && !session.isBotMode -> gameState.currentTurnColor
        session.isHost -> ChessEngine.WHITE
        else -> ChessEngine.BLACK
    }

    val perspectiveColor = when {
        session.isLocalOnly && !session.isBotMode -> {
            if (manualFlipBlack) ChessEngine.BLACK else ChessEngine.WHITE
        }
        session.isBotMode -> {
            if (manualFlipBlack) ChessEngine.BLACK else ChessEngine.WHITE
        }
        session.isHost -> ChessEngine.WHITE
        else -> ChessEngine.BLACK
    }

    val moveAnim = remember { Animatable(1f) }
    var lastObservedMoveNonce by remember(session.sessionId) { mutableIntStateOf(gameState.lastMoveNonce) }
    var lastObservedResult by remember(session.sessionId) { mutableStateOf(gameState.result) }

    val pulseTransition = rememberInfiniteTransition(label = "chessPulse")
    val pulseVal by pulseTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "chessPulseVal"
    )

    LaunchedEffect(isMuted, globalSoundEffectsEnabled) {
        audioEngine.muted = isMuted || !globalSoundEffectsEnabled
    }

    LaunchedEffect(gameState.lastMoveNonce) {
        if (gameState.lastMoveNonce > lastObservedMoveNonce) {
            lastObservedMoveNonce = gameState.lastMoveNonce
            if (gameState.lastMoveFrom >= 0 && gameState.lastMoveTo >= 0) {
                audioEngine.playMove(
                    isCapture = gameState.lastMoveWasCapture,
                    isCastle = gameState.lastMoveWasCastle,
                    isCheck = gameState.inCheckColor != 0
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

    LaunchedEffect(gameState.result) {
        if (gameState.result != ChessGameResult.ONGOING && lastObservedResult == ChessGameResult.ONGOING) {
            val isCheckmate = gameState.result == ChessGameResult.WHITE_WIN_CHECKMATE ||
                gameState.result == ChessGameResult.BLACK_WIN_CHECKMATE
            audioEngine.playGameOver(isCheckmate = isCheckmate)
        }
        lastObservedResult = gameState.result
    }

    fun publishState(next: ChessState) {
        gameState = next
        selectedSquare = null
        pendingPromotion = null
        if (session.isHost && !session.isLocalOnly) {
            val nextTurnPeer = if (next.currentTurnColor == ChessEngine.WHITE) {
                whitePlayer?.peerId ?: session.hostPeerId
            } else {
                blackPlayer?.peerId.orEmpty()
            }
            sessionManager.broadcastState(
                turnPeerId = nextTurnPeer,
                stateJson = ChessEngine.encodeState(next)
            )
            if (next.result != ChessGameResult.ONGOING) {
                val winnerPeer = when (next.result) {
                    ChessGameResult.WHITE_WIN_CHECKMATE -> whitePlayer?.peerId.orEmpty()
                    ChessGameResult.BLACK_WIN_CHECKMATE -> blackPlayer?.peerId.orEmpty()
                    else -> ""
                }
                val winnerName = when (next.result) {
                    ChessGameResult.WHITE_WIN_CHECKMATE -> whitePlayer?.name ?: "سفید"
                    ChessGameResult.BLACK_WIN_CHECKMATE -> blackPlayer?.name ?: "مشکی"
                    else -> "تساوی"
                }
                val summary = if (winnerPeer.isNotBlank()) {
                    "🏆 برنده شطرنج: $winnerName"
                } else {
                    "🤝 ${next.statusText}"
                }
                sessionManager.finishGame(winnerPeer, winnerName, summary)
            }
        }
    }

    fun applyPayloadOnHost(senderColor: Int, payload: ChessActionPayload): ChessState? {
        return when (payload.type) {
            "NEXT_ROUND" -> {
                sessionManager.clearEndedSummary()
                undoStack = emptyList()
                ChessEngine.nextRound(gameState)
            }
            "RESET_MATCH" -> {
                sessionManager.clearEndedSummary()
                undoStack = emptyList()
                ChessEngine.resetMatch()
            }
            "MOVE" -> {
                if (gameState.result == ChessGameResult.ONGOING && gameState.currentTurnColor == senderColor) {
                    val updated = ChessEngine.applyMove(
                        state = gameState,
                        fromSq = payload.fromSq,
                        toSq = payload.toSq,
                        promotionType = payload.promotionType
                    )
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
                        ChessEngine.decodeState(ev.stateJson)?.let {
                            gameState = it
                            selectedSquare = null
                            pendingPromotion = null
                        }
                    }
                }
                is GameBridgeEvent.Action -> {
                    if (session.isHost && !session.isLocalOnly) {
                        val payload = ChessEngine.decodeAction(ev.payloadJson) ?: return@collect
                        val senderColor = if (ev.senderPeerId == session.hostPeerId) {
                            ChessEngine.WHITE
                        } else {
                            ChessEngine.BLACK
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

    // Tactical Alpha-Beta AI Bot Loop
    LaunchedEffect(
        gameState.currentTurnColor,
        gameState.result,
        gameState.lastMoveNonce,
        session.isBotMode,
        session.sessionId
    ) {
        if (!session.isBotMode ||
            gameState.currentTurnColor != ChessEngine.BLACK ||
            gameState.result != ChessGameResult.ONGOING
        ) {
            return@LaunchedEffect
        }
        delay(420L)
        val bestMove = withContext(Dispatchers.Default) {
            ChessEngine.chooseBestMove(gameState, depth = 3)
        }
        if (bestMove != null &&
            gameState.currentTurnColor == ChessEngine.BLACK &&
            gameState.result == ChessGameResult.ONGOING
        ) {
            val prevSnapshot = gameState
            val next = ChessEngine.applyMove(
                state = prevSnapshot,
                fromSq = bestMove.fromSq,
                toSq = bestMove.toSq,
                promotionType = bestMove.promotionType
            )
            if (next != prevSnapshot) {
                undoStack = (undoStack + prevSnapshot).takeLast(40)
                gameState = next
                selectedSquare = null
                pendingPromotion = null
            }
        }
    }

    val isMyTurn = when {
        session.hostHasLeft -> false
        gameState.result != ChessGameResult.ONGOING -> false
        session.isBotMode -> gameState.currentTurnColor == ChessEngine.WHITE
        session.isLocalOnly -> true
        else -> (session.players.size >= 2) && (gameState.currentTurnColor == myColor)
    }

    val legalMovesForSelected: List<ChessMove> = remember(gameState, selectedSquare, isMyTurn) {
        val sel = selectedSquare
        if (!isMyTurn || sel == null || gameState.result != ChessGameResult.ONGOING) {
            emptyList()
        } else {
            ChessEngine.legalMovesFrom(gameState, sel)
        }
    }

    fun dispatchMove(fromSq: Int, toSq: Int, promotionType: Int = 0) {
        val payload = ChessActionPayload(
            type = "MOVE",
            fromSq = fromSq,
            toSq = toSq,
            promotionType = promotionType
        )
        if (session.isLocalOnly) {
            val prev = gameState
            applyPayloadOnHost(gameState.currentTurnColor, payload)?.let { next ->
                undoStack = (undoStack + prev).takeLast(40)
                gameState = next
                selectedSquare = null
                pendingPromotion = null
            }
        } else if (session.isHost) {
            applyPayloadOnHost(ChessEngine.WHITE, payload)?.let { publishState(it) }
        } else {
            sessionManager.sendAction(ChessEngine.encodeAction(payload))
            selectedSquare = null
            pendingPromotion = null
        }
    }

    fun dispatchResetOrNextRound(type: String) {
        val payload = ChessActionPayload(type = type)
        if (session.isLocalOnly) {
            applyPayloadOnHost(gameState.currentTurnColor, payload)?.let {
                gameState = it
                selectedSquare = null
                pendingPromotion = null
            }
        } else if (session.isHost) {
            applyPayloadOnHost(ChessEngine.WHITE, payload)?.let { publishState(it) }
        } else {
            sessionManager.sendAction(ChessEngine.encodeAction(payload))
        }
    }

    val whiteMaterial = remember(gameState.capturedByWhite) {
        gameState.capturedByWhite.sumOf { ChessEngine.pieceValue(it) }
    }
    val blackMaterial = remember(gameState.capturedByBlack) {
        gameState.capturedByBlack.sumOf { ChessEngine.pieceValue(it) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(boardTheme.backdropBottom)
    ) {
        // 1. Player Scoreboard & 3D Board Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ChessPlayerHudCard(
                name = whitePlayer?.name ?: "سفید",
                isWhite = true,
                score = gameState.whiteScore,
                capturedPieceTypes = gameState.capturedByWhite,
                materialLead = (whiteMaterial - blackMaterial).coerceAtLeast(0),
                isActive = gameState.result == ChessGameResult.ONGOING && gameState.currentTurnColor == ChessEngine.WHITE,
                isInCheck = gameState.inCheckColor == ChessEngine.WHITE,
                modifier = Modifier.weight(1f)
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "دست ${gameState.roundNumber}",
                    style = MaterialTheme.typography.labelSmall,
                    color = boardTheme.frameTrim,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                    IconButton(
                        onClick = {
                            val all = ChessBoardTheme.entries
                            boardTheme = all[(boardTheme.ordinal + 1) % all.size]
                        },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("chess_theme_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Palette,
                            contentDescription = "تغییر تم تخته شطرنج",
                            tint = Color.White.copy(alpha = 0.90f),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    IconButton(
                        onClick = { isAngled3D = !isAngled3D },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("chess_tilt_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ViewInAr,
                            contentDescription = "تغییر زاویه سه‌بعدی",
                            tint = if (isAngled3D) boardTheme.frameTrim else Color.White.copy(alpha = 0.70f),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    if (session.isLocalOnly) {
                        IconButton(
                            onClick = { manualFlipBlack = !manualFlipBlack },
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("chess_flip_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SwapVert,
                                contentDescription = "چرخش دید صفحه",
                                tint = if (manualFlipBlack) boardTheme.frameTrim else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = { isMuted = !isMuted },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("chess_mute_button")
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "قطع/وصل صدا",
                            tint = if (isMuted) Color(0xFFF87171) else Color.White.copy(alpha = 0.90f),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            ChessPlayerHudCard(
                name = blackPlayer?.name ?: if (session.isBotMode) "ربات هوشمند پیک" else "در انتظار حریف...",
                isWhite = false,
                score = gameState.blackScore,
                capturedPieceTypes = gameState.capturedByBlack,
                materialLead = (blackMaterial - whiteMaterial).coerceAtLeast(0),
                isActive = gameState.result == ChessGameResult.ONGOING && gameState.currentTurnColor == ChessEngine.BLACK,
                isInCheck = gameState.inCheckColor == ChessEngine.BLACK,
                modifier = Modifier.weight(1f)
            )
        }

        // 2. Status Banner
        val isWinState = gameState.result == ChessGameResult.WHITE_WIN_CHECKMATE ||
            gameState.result == ChessGameResult.BLACK_WIN_CHECKMATE
        val isDrawState = gameState.result != ChessGameResult.ONGOING && !isWinState
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = when {
                isWinState -> OnlineGreen.copy(alpha = 0.22f)
                isDrawState -> Color(0xFFF59E0B).copy(alpha = 0.22f)
                gameState.inCheckColor != 0 -> Color(0xFFEF4444).copy(alpha = 0.24f)
                else -> Color.White.copy(alpha = 0.08f)
            },
            border = BorderStroke(
                1.dp,
                when {
                    isWinState -> OnlineGreen.copy(alpha = 0.55f)
                    gameState.inCheckColor != 0 -> Color(0xFFEF4444).copy(alpha = 0.65f)
                    isMyTurn -> boardTheme.frameTrim.copy(alpha = 0.45f)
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
                if (isWinState) {
                    Icon(
                        imageVector = Icons.Filled.EmojiEvents,
                        contentDescription = null,
                        tint = Color(0xFFFFD54F),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                val lastSan = gameState.moveHistorySan.lastOrNull()
                val displayStatus = when {
                    session.hostHasLeft -> "میزبان اتاق را ترک کرد"
                    !session.isLocalOnly && session.players.size < 2 -> "در انتظار پیوستن بازیکن دوم به بازی..."
                    lastSan != null && gameState.result == ChessGameResult.ONGOING -> "${gameState.statusText} • آخرین حرکت: $lastSan"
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
                    modifier = Modifier.testTag("chess_status_banner")
                )
            }
        }

        // 3. Interactive 3D Chessboard + Promotion Dialog Overlay
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("chess_board")
        ) {
            Chess3DBoard(
                state = gameState,
                theme = boardTheme,
                perspectiveColor = perspectiveColor,
                selectedSquare = selectedSquare,
                legalMovesForSelected = legalMovesForSelected,
                interactiveEnabled = isMyTurn && pendingPromotion == null,
                pitchDeg = if (isAngled3D) 24f else 6f,
                moveAnimProgress = moveAnim.value,
                pulseVal = pulseVal,
                onSquareTapped = { tappedSq ->
                    if (!isMyTurn || gameState.result != ChessGameResult.ONGOING || pendingPromotion != null) {
                        return@Chess3DBoard
                    }
                    val curSel = selectedSquare
                    if (curSel != null) {
                        val targets = ChessEngine.legalMovesFrom(gameState, curSel)
                            .filter { it.toSq == tappedSq }
                        if (targets.isNotEmpty()) {
                            if (targets.any { it.promotionType != 0 }) {
                                pendingPromotion = curSel to tappedSq
                            } else {
                                dispatchMove(curSel, tappedSq, promotionType = 0)
                            }
                            return@Chess3DBoard
                        }
                    }
                    val piece = gameState.board[tappedSq]
                    if (ChessEngine.pieceColor(piece) == gameState.currentTurnColor) {
                        if (curSel == tappedSq) {
                            selectedSquare = null
                        } else {
                            audioEngine.playSelect()
                            selectedSquare = tappedSq
                        }
                    } else {
                        selectedSquare = null
                    }
                },
                onDirectMove = { fromSq, toSq ->
                    if (!isMyTurn || gameState.result != ChessGameResult.ONGOING || pendingPromotion != null) {
                        return@Chess3DBoard
                    }
                    val targets = ChessEngine.legalMovesFrom(gameState, fromSq)
                        .filter { it.toSq == toSq }
                    if (targets.isNotEmpty()) {
                        if (targets.any { it.promotionType != 0 }) {
                            pendingPromotion = fromSq to toSq
                        } else {
                            dispatchMove(fromSq, toSq, promotionType = 0)
                        }
                    }
                }
            )

            // Pawn Promotion Modal Overlay
            val promoPair = pendingPromotion
            if (promoPair != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.56f))
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = boardTheme.frameOuter,
                        border = BorderStroke(1.5.dp, boardTheme.frameTrim.copy(alpha = 0.7f)),
                        shadowElevation = 14.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 360.dp)
                            .testTag("chess_promotion_dialog")
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "ترفیع پیاده",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                            Text(
                                text = "مهره جدید خود را انتخاب کنید:",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val promoIsWhite = gameState.currentTurnColor == ChessEngine.WHITE
                                val choices = listOf(
                                    Triple(
                                        ChessEngine.QUEEN,
                                        if (promoIsWhite) R.drawable.img_chess_w_queen else R.drawable.img_chess_b_queen,
                                        "وزیر"
                                    ),
                                    Triple(
                                        ChessEngine.ROOK,
                                        if (promoIsWhite) R.drawable.img_chess_w_rook else R.drawable.img_chess_b_rook,
                                        "رخ"
                                    ),
                                    Triple(
                                        ChessEngine.BISHOP,
                                        if (promoIsWhite) R.drawable.img_chess_w_bishop else R.drawable.img_chess_b_bishop,
                                        "فیل"
                                    ),
                                    Triple(
                                        ChessEngine.KNIGHT,
                                        if (promoIsWhite) R.drawable.img_chess_w_knight else R.drawable.img_chess_b_knight,
                                        "اسب"
                                    )
                                )
                                choices.forEach { (pType, imgRes, labelFa) ->
                                    Surface(
                                        onClick = {
                                            pendingPromotion = null
                                            dispatchMove(promoPair.first, promoPair.second, pType)
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        color = Color.White.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, boardTheme.frameTrim.copy(alpha = 0.48f)),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 76.dp)
                                            .testTag("chess_promo_$pType")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Image(
                                                painter = painterResource(id = imgRes),
                                                contentDescription = labelFa,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier.size(40.dp)
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = labelFa,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                            TextButton(
                                onClick = {
                                    pendingPromotion = null
                                    selectedSquare = null
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("انصراف", color = Color.White.copy(alpha = 0.8f))
                            }
                        }
                    }
                }
            }
        }

        // 4. Bottom Action Dock
        Surface(
            color = boardTheme.frameOuter.copy(alpha = 0.90f),
            border = BorderStroke(1.dp, boardTheme.frameTrim.copy(alpha = 0.25f)),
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
                val canUndoLocal = session.isLocalOnly &&
                    undoStack.isNotEmpty() &&
                    (!session.isBotMode || gameState.currentTurnColor == ChessEngine.WHITE || gameState.result != ChessGameResult.ONGOING)
                AnimatedVisibility(
                    visible = canUndoLocal,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    OutlinedButton(
                        onClick = {
                            if (undoStack.isEmpty()) return@OutlinedButton
                            audioEngine.playSelect()
                            if (session.isBotMode) {
                                val targetIdx = undoStack.indexOfLast { it.currentTurnColor == ChessEngine.WHITE }
                                if (targetIdx >= 0) {
                                    gameState = undoStack[targetIdx]
                                    undoStack = undoStack.take(targetIdx)
                                }
                            } else {
                                gameState = undoStack.last()
                                undoStack = undoStack.dropLast(1)
                            }
                            selectedSquare = null
                            pendingPromotion = null
                        },
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("chess_undo_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "بازگشت حرکت",
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                when {
                    gameState.result != ChessGameResult.ONGOING -> {
                        Button(
                            onClick = { dispatchResetOrNextRound("NEXT_ROUND") },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = OnlineGreen,
                                contentColor = Color(0xFF032312)
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("chess_next_round_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "شروع دست بعدی",
                                fontWeight = FontWeight.ExtraBold,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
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
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                val helperText = when {
                                    session.isBotMode && gameState.currentTurnColor == ChessEngine.BLACK ->
                                        "ربات در حال تحلیل بهترین حرکت..."
                                    !isMyTurn ->
                                        "در انتظار حرکت مهره ${ChessEngine.colorNameFa(gameState.currentTurnColor)}..."
                                    selectedSquare != null ->
                                        "خانه مقصد مجاز (${legalMovesForSelected.size} گزینه) را لمس کنید"
                                    else ->
                                        "یک مهره ${ChessEngine.colorNameFa(gameState.currentTurnColor)} را برای حرکت لمس کنید"
                                }
                                Text(
                                    text = helperText,
                                    color = Color.White.copy(alpha = 0.90f),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (session.isHost && gameState.moveHistorySan.isNotEmpty()) {
                            IconButton(
                                onClick = { dispatchResetOrNextRound("RESET_MATCH") },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("chess_reset_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "شروع مجدد بازی",
                                    tint = Color.White.copy(alpha = 0.85f)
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
private fun ChessPlayerHudCard(
    name: String,
    isWhite: Boolean,
    score: Int,
    capturedPieceTypes: List<Int>,
    materialLead: Int,
    isActive: Boolean,
    isInCheck: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = when {
            isInCheck -> Color(0xFFEF4444).copy(alpha = 0.22f)
            isActive -> Color.White.copy(alpha = 0.15f)
            else -> Color.White.copy(alpha = 0.06f)
        },
        border = BorderStroke(
            width = if (isActive || isInCheck) 1.5.dp else 0.75.dp,
            color = when {
                isInCheck -> Color(0xFFEF4444)
                isActive -> Color(0xFFFFD54F)
                else -> Color.White.copy(alpha = 0.14f)
            }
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
                    .size(24.dp)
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
                val capturedGlyphs = capturedPieceTypes
                    .sortedByDescending { ChessEngine.pieceValue(it) }
                    .take(5)
                    .joinToString("") { capturedSymbol(it, capturedIsBlack = isWhite) }
                val subText = buildString {
                    if (capturedGlyphs.isNotEmpty()) append(capturedGlyphs)
                    else append(if (isWhite) "مهره سفید" else "مهره مشکی")
                    if (materialLead > 0) append(" +$materialLead")
                }
                Text(
                    text = subText,
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun capturedSymbol(type: Int, capturedIsBlack: Boolean): String = when (type) {
    ChessEngine.PAWN -> if (capturedIsBlack) "♟" else "♙"
    ChessEngine.KNIGHT -> if (capturedIsBlack) "♞" else "♘"
    ChessEngine.BISHOP -> if (capturedIsBlack) "♝" else "♗"
    ChessEngine.ROOK -> if (capturedIsBlack) "♜" else "♖"
    ChessEngine.QUEEN -> if (capturedIsBlack) "♛" else "♕"
    else -> ""
}
