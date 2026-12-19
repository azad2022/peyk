package com.example.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.games.ChuzanBoardGraph
import com.example.games.ChuzanColor
import com.example.games.ChuzanGameState
import com.example.games.ChuzanMillEvent
import com.example.games.ChuzanMillType
import com.example.games.ChuzanMoveVisual
import com.example.games.GameSessionManager
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

internal val BoardFrameDark = Color(0xFF351D10)
internal val BoardFrameMid = Color(0xFF5D3821)
internal val BoardBrassPin = Color(0xFFD9A648)
internal val BoardCreamTop = Color(0xFFF0DEC2)
internal val BoardCreamBottom = Color(0xFFD8BA8F)
internal val BoardLineWhite = Color(0xFFFFFCF7)
internal val BoardNodeBorder = Color(0xFF5A3720)
internal val RedPieceCore = Color(0xFFD62828)
internal val RedPieceDark = Color(0xFF7D1111)
internal val RedPieceLight = Color(0xFFFF8888)
internal val BluePieceCore = Color(0xFF1E64DC)
internal val BluePieceDark = Color(0xFF0E357D)
internal val BluePieceLight = Color(0xFF84B8FF)
internal val ChuzGold = Color(0xFFF59E0B)
internal val DoberFlame = Color(0xFFFFC83D)
internal val LegalMoveGreen = Color(0xFF10B981)
internal val CaptureTargetRed = Color(0xFFEF4444)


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

@Composable
internal fun ChuzanInteractiveBoard(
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

internal fun DrawScope.drawWoodenPiece(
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


