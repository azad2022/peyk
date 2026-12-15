package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.games.ChessEngine
import com.example.games.ChessMove
import com.example.games.ChessState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

enum class ChessBoardTheme(
    val id: String,
    val titleFa: String,
    val backdropTop: Color,
    val backdropBottom: Color,
    val frameOuter: Color,
    val frameBevel: Color,
    val frameTrim: Color,
    val lightSquare: Color,
    val darkSquare: Color,
    val whitePieceLight: Color,
    val whitePieceMid: Color,
    val whitePieceShade: Color,
    val blackPieceLight: Color,
    val blackPieceMid: Color,
    val blackPieceShade: Color,
    val woodTintAlpha: Float
) {
    ROYAL_WALNUT(
        id = "walnut",
        titleFa = "گردوی سلطنتی",
        backdropTop = Color(0xFF0E0B10),
        backdropBottom = Color(0xFF1F1512),
        frameOuter = Color(0xFF3A1E0E),
        frameBevel = Color(0xFF693B1F),
        frameTrim = Color(0xFFDAB45E),
        lightSquare = Color(0xFFF0DCB9),
        darkSquare = Color(0xFF7D4B2B),
        whitePieceLight = Color(0xFFFFFBF2),
        whitePieceMid = Color(0xFFE9D8B8),
        whitePieceShade = Color(0xFFB59A70),
        blackPieceLight = Color(0xFF4B4449),
        blackPieceMid = Color(0xFF252024),
        blackPieceShade = Color(0xFF0E0B0D),
        woodTintAlpha = 0.24f
    ),
    EMERALD_MARBLE(
        id = "emerald",
        titleFa = "مرمر زمردی",
        backdropTop = Color(0xFF07110F),
        backdropBottom = Color(0xFF0F211D),
        frameOuter = Color(0xFF152622),
        frameBevel = Color(0xFF28463F),
        frameTrim = Color(0xFFE5C46C),
        lightSquare = Color(0xFFF2EFE5),
        darkSquare = Color(0xFF1A5B49),
        whitePieceLight = Color(0xFFFFFFFF),
        whitePieceMid = Color(0xFFE3DFD4),
        whitePieceShade = Color(0xFFA8A295),
        blackPieceLight = Color(0xFF3D454F),
        blackPieceMid = Color(0xFF1C2128),
        blackPieceShade = Color(0xFF0A0C10),
        woodTintAlpha = 0.14f
    ),
    CLASSIC_EBONY(
        id = "ebony",
        titleFa = "آبنوس کلاسیک",
        backdropTop = Color(0xFF090C13),
        backdropBottom = Color(0xFF131926),
        frameOuter = Color(0xFF1C1F29),
        frameBevel = Color(0xFF353A4A),
        frameTrim = Color(0xFF93C5FD),
        lightSquare = Color(0xFFE2E7F0),
        darkSquare = Color(0xFF3F4C5E),
        whitePieceLight = Color(0xFFFDFBF7),
        whitePieceMid = Color(0xFFE2E6EE),
        whitePieceShade = Color(0xFF9CA6B8),
        blackPieceLight = Color(0xFF474E5E),
        blackPieceMid = Color(0xFF1D222B),
        blackPieceShade = Color(0xFF0B0D12),
        woodTintAlpha = 0.16f
    )
}

private class ChessCamera3D(
    width: Float,
    height: Float,
    pitchDeg: Float
) {
    val cx = width * 0.5f
    val cy = height * 0.53f
    val pitchRad = pitchDeg * (PI.toFloat() / 180f)
    val sinA = sin(pitchRad)
    val cosA = cos(pitchRad)
    val camDist = 4.6f
    val focal = camDist
    val scaleX: Float
    val scaleY: Float

    init {
        val nearSpan = camDist - 1.18f * sinA
        val pNear = focal / max(nearSpan, 1.2f)
        val maxScaleX = (width * 0.475f) / (1.13f * pNear)
        val maxScaleY = (height * 0.425f) / (1.13f * max(cosA, 0.55f) * pNear)
        val unit = min(maxScaleX, maxScaleY)
        scaleX = unit
        scaleY = if (height > width * 1.15f) min(unit * 1.08f, maxScaleY) else unit
    }

    fun project(u: Float, v: Float, h: Float = 0f): Offset {
        val wx = u * scaleX
        val wy = v * scaleY
        val wz = h * min(scaleX, scaleY)
        val ry = wy * cosA - wz * sinA
        val rz = (camDist - v * sinA - h * sinA).coerceAtLeast(1.2f)
        val p = focal / rz
        return Offset(cx + wx * p, cy + ry * p)
    }

    fun perspectiveScale(v: Float, h: Float = 0f): Float {
        val rz = (camDist - v * sinA - h * sinA).coerceAtLeast(1.2f)
        return focal / rz
    }

    fun unprojectGround(screen: Offset): Pair<Float, Float> {
        val nx = (screen.x - cx) / focal
        val ny = (screen.y - cy) / focal
        val denom = scaleY * cosA + ny * sinA
        val v = if (abs(denom) > 1e-4f) (ny * camDist) / denom else 0f
        val rz = (camDist - v * sinA).coerceAtLeast(1.2f)
        val u = (nx * rz) / max(scaleX, 1f)
        return u to v
    }
}

private class ChessPieceBitmaps(
    val woodTex: ImageBitmap,
    val whiteMap: Map<Int, ImageBitmap>,
    val blackMap: Map<Int, ImageBitmap>
) {
    fun get(piece: Int): ImageBitmap? {
        val type = ChessEngine.pieceType(piece)
        return if (piece > 0) whiteMap[type] else blackMap[type]
    }
}

@Composable
private fun rememberChessPieceBitmaps(): ChessPieceBitmaps {
    val wood = ImageBitmap.imageResource(R.drawable.img_board_wood_tex)
    val wKing = ImageBitmap.imageResource(R.drawable.img_chess_w_king)
    val wQueen = ImageBitmap.imageResource(R.drawable.img_chess_w_queen)
    val wRook = ImageBitmap.imageResource(R.drawable.img_chess_w_rook)
    val wBishop = ImageBitmap.imageResource(R.drawable.img_chess_w_bishop)
    val wKnight = ImageBitmap.imageResource(R.drawable.img_chess_w_knight)
    val wPawn = ImageBitmap.imageResource(R.drawable.img_chess_w_pawn)

    val bKing = ImageBitmap.imageResource(R.drawable.img_chess_b_king)
    val bQueen = ImageBitmap.imageResource(R.drawable.img_chess_b_queen)
    val bRook = ImageBitmap.imageResource(R.drawable.img_chess_b_rook)
    val bBishop = ImageBitmap.imageResource(R.drawable.img_chess_b_bishop)
    val bKnight = ImageBitmap.imageResource(R.drawable.img_chess_b_knight)
    val bPawn = ImageBitmap.imageResource(R.drawable.img_chess_b_pawn)

    return remember {
        ChessPieceBitmaps(
            woodTex = wood,
            whiteMap = mapOf(
                ChessEngine.KING to wKing,
                ChessEngine.QUEEN to wQueen,
                ChessEngine.ROOK to wRook,
                ChessEngine.BISHOP to wBishop,
                ChessEngine.KNIGHT to wKnight,
                ChessEngine.PAWN to wPawn
            ),
            blackMap = mapOf(
                ChessEngine.KING to bKing,
                ChessEngine.QUEEN to bQueen,
                ChessEngine.ROOK to bRook,
                ChessEngine.BISHOP to bBishop,
                ChessEngine.KNIGHT to bKnight,
                ChessEngine.PAWN to bPawn
            )
        )
    }
}

private fun pieceVisualHeightFraction(pieceType: Int): Float = when (pieceType) {
    ChessEngine.KING -> 0.44f
    ChessEngine.QUEEN -> 0.40f
    ChessEngine.BISHOP -> 0.35f
    ChessEngine.KNIGHT -> 0.34f
    ChessEngine.ROOK -> 0.31f
    else -> 0.27f
}

@Composable
fun Chess3DBoard(
    state: ChessState,
    theme: ChessBoardTheme,
    perspectiveColor: Int,
    selectedSquare: Int?,
    legalMovesForSelected: List<ChessMove>,
    interactiveEnabled: Boolean,
    pitchDeg: Float,
    moveAnimProgress: Float,
    pulseVal: Float,
    onSquareTapped: (Int) -> Unit,
    onDirectMove: (Int, Int) -> Unit = { fromSq, toSq ->
        onSquareTapped(fromSq)
        onSquareTapped(toSq)
    },
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val bitmaps = rememberChessPieceBitmaps()
    val isFlippedBlack = perspectiveColor == ChessEngine.BLACK
    val legalTargetMap = remember(legalMovesForSelected) {
        legalMovesForSelected.associateBy { it.toSq }
    }

    // Always expose freshest state inside pointerInput without resetting gesture streams
    val latestState by rememberUpdatedState(state)
    val latestSelectedSquare by rememberUpdatedState(selectedSquare)
    val latestLegalTargetMap by rememberUpdatedState(legalTargetMap)
    val latestOnSquareTapped by rememberUpdatedState(onSquareTapped)
    val latestOnDirectMove by rememberUpdatedState(onDirectMove)

    var draggingFromSq by remember { mutableStateOf<Int?>(null) }
    var dragScreenOffset by remember { mutableStateOf<Offset?>(null) }

    fun displayRowColToSq(dispRow: Int, dispCol: Int, flippedBlack: Boolean = isFlippedBlack): Int {
        val file = if (flippedBlack) 7 - dispCol else dispCol
        val rank = if (flippedBlack) dispRow else 7 - dispRow
        return ChessEngine.squareOf(file, rank)
    }

    fun sqToDisplayRowCol(sq: Int, flippedBlack: Boolean = isFlippedBlack): Pair<Int, Int> {
        val f = ChessEngine.fileOf(sq)
        val r = ChessEngine.rankOf(sq)
        val dispCol = if (flippedBlack) 7 - f else f
        val dispRow = if (flippedBlack) r else 7 - r
        return dispRow to dispCol
    }

    fun squareCenterUV(dispRow: Int, dispCol: Int): Pair<Float, Float> {
        val u = -0.875f + dispCol * 0.25f
        val v = -0.875f + dispRow * 0.25f
        return u to v
    }

    /**
     * Accurately maps screen taps onto squares:
     * 1) Ground-plane legal destination or own piece square always wins so a tall piece in front
     *    never steals taps aimed at a pawn or destination behind it.
     * 2) Otherwise checks 3D piece upper silhouettes front-to-back (so tapping a King's cross or
     *    Knight's head sticking above an empty/other square still picks that piece).
     * 3) Falls back to any valid ground square.
     */
    fun pickSquareAt(
        offset: Offset,
        width: Float,
        height: Float,
        pitch: Float,
        curState: ChessState,
        flippedBlack: Boolean,
        legalMap: Map<Int, ChessMove>,
        preferGroundDestinationsOnly: Boolean
    ): Int? {
        val cam = ChessCamera3D(width, height, pitch)
        val (gu, gv) = cam.unprojectGround(offset)
        val groundSq = if (gu in -1.04f..1.04f && gv in -1.04f..1.04f) {
            val col = ((gu + 1f) / 0.25f).toInt().coerceIn(0, 7)
            val row = ((gv + 1f) / 0.25f).toInt().coerceIn(0, 7)
            displayRowColToSq(row, col, flippedBlack)
        } else {
            null
        }

        if (groundSq != null) {
            if (legalMap.containsKey(groundSq)) return groundSq
            if (!preferGroundDestinationsOnly &&
                ChessEngine.pieceColor(curState.board[groundSq]) == curState.currentTurnColor
            ) {
                return groundSq
            }
        }

        if (!preferGroundDestinationsOnly) {
            // Check 3D piece silhouettes front-to-back for taps on protruding crowns/heads
            for (dispRow in 7 downTo 0) {
                for (dispCol in 0..7) {
                    val sq = displayRowColToSq(dispRow, dispCol, flippedBlack)
                    val piece = curState.board[sq]
                    if (piece == ChessEngine.EMPTY) continue
                    val (u, v) = squareCenterUV(dispRow, dispCol)
                    val basePos = cam.project(u, v + 0.015f, 0f)
                    val sqHalfPx = abs(cam.project(u + 0.125f, v, 0f).x - basePos.x).coerceAtLeast(10f)
                    val drawW = sqHalfPx * 2f * 0.94f
                    val spriteH = drawW * (384f / 280f)
                    val fracH = pieceVisualHeightFraction(ChessEngine.pieceType(piece)) / 0.44f
                    val topBoundY = basePos.y - spriteH * fracH - 4f
                    val botBoundY = basePos.y + sqHalfPx * 0.26f
                    val halfHitW = sqHalfPx * 0.68f

                    if (offset.x in (basePos.x - halfHitW)..(basePos.x + halfHitW) &&
                        offset.y in topBoundY..botBoundY
                    ) {
                        if (legalMap.containsKey(sq) ||
                            ChessEngine.pieceColor(piece) == curState.currentTurnColor
                        ) {
                            return sq
                        }
                    }
                }
            }
        }

        return groundSq
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(interactiveEnabled, perspectiveColor, pitchDeg) {
                if (!interactiveEnabled) {
                    draggingFromSq = null
                    dragScreenOffset = null
                    return@pointerInput
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val curState = latestState
                    val startSq = pickSquareAt(
                        offset = down.position,
                        width = size.width.toFloat(),
                        height = size.height.toFloat(),
                        pitch = pitchDeg,
                        curState = curState,
                        flippedBlack = isFlippedBlack,
                        legalMap = latestLegalTargetMap,
                        preferGroundDestinationsOnly = false
                    )
                    var isDragging = false
                    var sentSelectOnDrag = false
                    var lastPos = down.position
                    val slop = viewConfiguration.touchSlop
                    val canDragStart = startSq != null &&
                        ChessEngine.pieceColor(curState.board[startSq]) == curState.currentTurnColor
                    val dragLegalMap = if (canDragStart) {
                        ChessEngine.legalMovesFrom(curState, startSq).associateBy { it.toSq }
                    } else {
                        emptyMap()
                    }

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        lastPos = change.position
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        if (canDragStart && !isDragging) {
                            val dist = hypot(
                                (change.position.x - down.position.x).toDouble(),
                                (change.position.y - down.position.y).toDouble()
                            ).toFloat()
                            if (dist > slop) {
                                isDragging = true
                                draggingFromSq = startSq
                                dragScreenOffset = change.position
                                if (!sentSelectOnDrag && latestSelectedSquare != startSq) {
                                    sentSelectOnDrag = true
                                    latestOnSquareTapped(startSq)
                                }
                            }
                        }
                        if (isDragging) {
                            dragScreenOffset = change.position
                            if (change.positionChange() != Offset.Zero) {
                                change.consume()
                            }
                        }
                    }

                    if (isDragging && startSq != null) {
                        val dropSq = pickSquareAt(
                            offset = lastPos,
                            width = size.width.toFloat(),
                            height = size.height.toFloat(),
                            pitch = pitchDeg,
                            curState = curState,
                            flippedBlack = isFlippedBlack,
                            legalMap = dragLegalMap,
                            preferGroundDestinationsOnly = true
                        ) ?: pickSquareAt(
                            offset = lastPos,
                            width = size.width.toFloat(),
                            height = size.height.toFloat(),
                            pitch = pitchDeg,
                            curState = curState,
                            flippedBlack = isFlippedBlack,
                            legalMap = dragLegalMap,
                            preferGroundDestinationsOnly = false
                        )
                        draggingFromSq = null
                        dragScreenOffset = null
                        if (dropSq != null && dropSq != startSq && dragLegalMap.containsKey(dropSq)) {
                            latestOnDirectMove(startSq, dropSq)
                        }
                    } else {
                        draggingFromSq = null
                        dragScreenOffset = null
                        val tapSq = pickSquareAt(
                            offset = lastPos,
                            width = size.width.toFloat(),
                            height = size.height.toFloat(),
                            pitch = pitchDeg,
                            curState = latestState,
                            flippedBlack = isFlippedBlack,
                            legalMap = latestLegalTargetMap,
                            preferGroundDestinationsOnly = false
                        ) ?: startSq
                        if (tapSq != null) {
                            latestOnSquareTapped(tapSq)
                        }
                    }
                }
            }
    ) {
        val cam = ChessCamera3D(size.width, size.height, pitchDeg)

        // 1. Studio Radial Spotlight Backdrop
        drawRect(Brush.verticalGradient(listOf(theme.backdropTop, theme.backdropBottom)))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(theme.frameTrim.copy(alpha = 0.10f), Color.Transparent),
                center = Offset(size.width * 0.5f, size.height * 0.48f),
                radius = max(size.width, size.height) * 0.62f
            ),
            radius = max(size.width, size.height) * 0.62f,
            center = Offset(size.width * 0.5f, size.height * 0.48f)
        )

        // 2. Soft Multi-Layer Ambient Occlusion & Drop Shadow Under Cabinet
        drawQuad3D(
            cam,
            Triple(-1.19f, -1.12f, -0.155f),
            Triple(1.22f, -1.12f, -0.155f),
            Triple(1.26f, 1.26f, -0.155f),
            Triple(-1.23f, 1.26f, -0.155f),
            color = Color.Black.copy(alpha = 0.48f)
        )

        // 3. 3D Wooden/Marble Cabinet Walls + Beveled Rim with Real Wood Texture
        val rimH = 0.032f
        val baseBottom = -0.135f
        // Front wall (3D thickness apron)
        drawQuad3D(
            cam,
            Triple(-1.13f, 1.13f, rimH),
            Triple(1.13f, 1.13f, rimH),
            Triple(1.13f, 1.13f, baseBottom),
            Triple(-1.13f, 1.13f, baseBottom),
            brush = Brush.verticalGradient(listOf(theme.frameOuter, Color.Black.copy(alpha = 0.72f)))
        )
        // Left & right side bevel walls subtly visible under perspective
        drawQuad3D(
            cam,
            Triple(-1.13f, -1.13f, rimH),
            Triple(-1.13f, 1.13f, rimH),
            Triple(-1.13f, 1.13f, baseBottom),
            Triple(-1.13f, -1.13f, baseBottom),
            color = theme.frameOuter.copy(alpha = 0.85f)
        )
        drawQuad3D(
            cam,
            Triple(1.13f, -1.13f, rimH),
            Triple(1.13f, 1.13f, rimH),
            Triple(1.13f, 1.13f, baseBottom),
            Triple(1.13f, -1.13f, baseBottom),
            color = theme.frameOuter.copy(alpha = 0.78f)
        )

        // Top cabinet rim plate
        val outerTl = cam.project(-1.13f, -1.13f, rimH)
        val outerTr = cam.project(1.13f, -1.13f, rimH)
        val outerBr = cam.project(1.13f, 1.13f, rimH)
        val outerBl = cam.project(-1.13f, 1.13f, rimH)
        val rimPath = Path().apply {
            moveTo(outerTl.x, outerTl.y); lineTo(outerTr.x, outerTr.y)
            lineTo(outerBr.x, outerBr.y); lineTo(outerBl.x, outerBl.y); close()
        }
        drawPath(rimPath, brush = Brush.linearGradient(listOf(theme.frameBevel, theme.frameOuter)))
        clipPath(rimPath) {
            val minX = min(outerTl.x, outerBl.x).roundToInt()
            val minY = min(outerTl.y, outerTr.y).roundToInt()
            val maxX = max(outerTr.x, outerBr.x).roundToInt()
            val maxY = max(outerBl.y, outerBr.y).roundToInt()
            drawImage(
                image = bitmaps.woodTex,
                dstOffset = IntOffset(minX, minY),
                dstSize = IntSize((maxX - minX).coerceAtLeast(1), (maxY - minY).coerceAtLeast(1)),
                alpha = theme.woodTintAlpha + 0.14f,
                colorFilter = ColorFilter.tint(theme.frameOuter, BlendMode.Overlay)
            )
        }

        // Gold frame trim + inner recessed lip shadow around playing surface
        val f1 = cam.project(-1.08f, -1.08f, rimH + 0.002f)
        val f2 = cam.project(1.08f, -1.08f, rimH + 0.002f)
        val f3 = cam.project(1.08f, 1.08f, rimH + 0.002f)
        val f4 = cam.project(-1.08f, 1.08f, rimH + 0.002f)
        val trimPath = Path().apply {
            moveTo(f1.x, f1.y); lineTo(f2.x, f2.y); lineTo(f3.x, f3.y); lineTo(f4.x, f4.y); close()
        }
        drawPath(trimPath, color = theme.frameTrim.copy(alpha = 0.55f), style = Stroke(width = 1.8f))

        // Inner recessed border around the 8x8 playing squares
        drawQuad3D(
            cam,
            Triple(-1.015f, -1.015f, rimH),
            Triple(1.015f, -1.015f, rimH),
            Triple(1.015f, -1.015f, 0f),
            Triple(-1.015f, -1.015f, 0f),
            color = Color.Black.copy(alpha = 0.45f)
        )

        // Algebraic coordinate markings (A..H, 1..8) along rim
        drawCoordinateLabels(cam, theme, isFlippedBlack, rimH, textMeasurer)

        // 4. 64 Wood/Marble Inlaid Squares + Specular Sheen + Highlights
        val boardTl = cam.project(-1f, -1f, 0f)
        val boardTr = cam.project(1f, -1f, 0f)
        val boardBr = cam.project(1f, 1f, 0f)
        val boardBl = cam.project(-1f, 1f, 0f)
        val boardSurfacePath = Path().apply {
            moveTo(boardTl.x, boardTl.y); lineTo(boardTr.x, boardTr.y)
            lineTo(boardBr.x, boardBr.y); lineTo(boardBl.x, boardBl.y); close()
        }

        val kingInCheckSq = if (state.inCheckColor != 0) ChessEngine.findKingSquare(state.board, state.inCheckColor) else -1
        for (dispRow in 0..7) {
            for (dispCol in 0..7) {
                val sq = displayRowColToSq(dispRow, dispCol)
                val f = ChessEngine.fileOf(sq)
                val r = ChessEngine.rankOf(sq)
                val isLight = ((f + r) and 1) == 1
                val u0 = -1f + dispCol * 0.25f
                val v0 = -1f + dispRow * 0.25f
                val u1 = u0 + 0.25f
                val v1 = v0 + 0.25f

                val sqBase = if (isLight) theme.lightSquare else theme.darkSquare
                drawQuad3D(
                    cam,
                    Triple(u0, v0, 0f),
                    Triple(u1, v0, 0f),
                    Triple(u1, v1, 0f),
                    Triple(u0, v1, 0f),
                    color = sqBase
                )
            }
        }

        // Blend subtle realistic wood/marble varnish grain across the 64 squares once cleanly
        clipPath(boardSurfacePath) {
            val minX = min(boardTl.x, boardBl.x).roundToInt()
            val minY = min(boardTl.y, boardTr.y).roundToInt()
            val maxX = max(boardTr.x, boardBr.x).roundToInt()
            val maxY = max(boardBl.y, boardBr.y).roundToInt()
            drawImage(
                image = bitmaps.woodTex,
                dstOffset = IntOffset(minX, minY),
                dstSize = IntSize((maxX - minX).coerceAtLeast(1), (maxY - minY).coerceAtLeast(1)),
                alpha = theme.woodTintAlpha
            )
            // Studio overhead softbox reflection sheen across the board
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.09f),
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.10f)
                    ),
                    start = Offset(minX.toFloat(), minY.toFloat()),
                    end = Offset(maxX.toFloat(), maxY.toFloat())
                )
            )
        }

        // Draw crisp highlights & target beacons per square
        for (dispRow in 0..7) {
            for (dispCol in 0..7) {
                val sq = displayRowColToSq(dispRow, dispCol)
                val u0 = -1f + dispCol * 0.25f
                val v0 = -1f + dispRow * 0.25f
                val u1 = u0 + 0.25f
                val v1 = v0 + 0.25f

                // Last move tint
                if (sq == state.lastMoveFrom || sq == state.lastMoveTo) {
                    drawQuad3D(
                        cam,
                        Triple(u0, v0, 0.002f),
                        Triple(u1, v0, 0.002f),
                        Triple(u1, v1, 0.002f),
                        Triple(u0, v1, 0.002f),
                        color = Color(0xFFFACC15).copy(alpha = 0.28f)
                    )
                }

                // Selected square highlight
                if (sq == selectedSquare) {
                    drawQuad3D(
                        cam,
                        Triple(u0, v0, 0.003f),
                        Triple(u1, v0, 0.003f),
                        Triple(u1, v1, 0.003f),
                        Triple(u0, v1, 0.003f),
                        color = Color(0xFF38BDF8).copy(alpha = 0.36f)
                    )
                }

                // Check danger halo
                if (sq == kingInCheckSq) {
                    drawQuad3D(
                        cam,
                        Triple(u0, v0, 0.004f),
                        Triple(u1, v0, 0.004f),
                        Triple(u1, v1, 0.004f),
                        Triple(u0, v1, 0.004f),
                        color = Color(0xFFEF4444).copy(alpha = 0.45f + 0.25f * pulseVal)
                    )
                }

                // Legal destination beacon
                val legalMove = legalTargetMap[sq]
                if (legalMove != null) {
                    val (cu, cv) = squareCenterUV(dispRow, dispCol)
                    val cPos = cam.project(cu, cv, 0.01f)
                    val edgePt = cam.project(cu + 0.085f, cv, 0.01f)
                    val rad = abs(edgePt.x - cPos.x).coerceAtLeast(6f)
                    if (legalMove.isCapture) {
                        drawCircle(
                            color = Color(0xFFEF4444).copy(alpha = 0.25f),
                            radius = rad * (1.35f + 0.10f * pulseVal),
                            center = cPos
                        )
                        drawCircle(
                            color = Color(0xFFEF4444).copy(alpha = 0.90f),
                            radius = rad * (1.25f + 0.12f * pulseVal),
                            center = cPos,
                            style = Stroke(width = 3.4f)
                        )
                    } else {
                        drawCircle(
                            color = Color(0xFF10B981).copy(alpha = 0.28f),
                            radius = rad * 0.92f,
                            center = cPos
                        )
                        drawCircle(
                            color = Color(0xFF10B981).copy(alpha = 0.94f),
                            radius = rad * 0.48f,
                            center = cPos
                        )
                    }
                }
            }
        }

        // 5. Render Blender 3D Chess Pieces in strict Back-to-Front Painter's Order (dispRow 0..7)
        val isFlight = moveAnimProgress < 0.999f && state.lastMoveFrom >= 0 && state.lastMoveTo >= 0
        for (dispRow in 0..7) {
            for (dispCol in 0..7) {
                val sq = displayRowColToSq(dispRow, dispCol)
                val piece = state.board[sq]
                if (piece == ChessEngine.EMPTY) continue
                if (isFlight && sq == state.lastMoveTo) continue
                if (draggingFromSq == sq) continue

                val (u, v) = squareCenterUV(dispRow, dispCol)
                val isSelected = sq == selectedSquare
                drawBlenderChessPiece(
                    cam = cam,
                    bitmaps = bitmaps,
                    theme = theme,
                    u = u,
                    v = v,
                    piece = piece,
                    liftH = if (isSelected) 0.075f else 0f,
                    isSelected = isSelected
                )
            }
        }

        // 6. In-flight 3D animated piece
        if (isFlight) {
            val movingPiece = state.board[state.lastMoveTo]
            if (movingPiece != ChessEngine.EMPTY) {
                val (r0, c0) = sqToDisplayRowCol(state.lastMoveFrom)
                val (r1, c1) = sqToDisplayRowCol(state.lastMoveTo)
                val (u0, v0) = squareCenterUV(r0, c0)
                val (u1, v1) = squareCenterUV(r1, c1)
                val t = moveAnimProgress.coerceIn(0f, 1f)
                val ease = 1f - (1f - t) * (1f - t) * (1f - t)
                val arcH = 4f * 0.16f * t * (1f - t)
                drawBlenderChessPiece(
                    cam = cam,
                    bitmaps = bitmaps,
                    theme = theme,
                    u = u0 + (u1 - u0) * ease,
                    v = v0 + (v1 - v0) * ease,
                    piece = movingPiece,
                    liftH = arcH,
                    isSelected = false
                )
            }
        }

        // 7. Dragged piece lifted smoothly under user's finger
        val dragSq = draggingFromSq
        val dragPt = dragScreenOffset
        if (dragSq != null && dragPt != null) {
            val dragPiece = state.board[dragSq]
            if (dragPiece != ChessEngine.EMPTY) {
                val (du, dv) = cam.unprojectGround(dragPt)
                drawBlenderChessPiece(
                    cam = cam,
                    bitmaps = bitmaps,
                    theme = theme,
                    u = du.coerceIn(-1.12f, 1.12f),
                    v = dv.coerceIn(-1.12f, 1.12f),
                    piece = dragPiece,
                    liftH = 0.13f,
                    isSelected = true
                )
            }
        }
    }
}

private fun DrawScope.drawQuad3D(
    cam: ChessCamera3D,
    p1: Triple<Float, Float, Float>,
    p2: Triple<Float, Float, Float>,
    p3: Triple<Float, Float, Float>,
    p4: Triple<Float, Float, Float>,
    color: Color? = null,
    brush: Brush? = null
) {
    val o1 = cam.project(p1.first, p1.second, p1.third)
    val o2 = cam.project(p2.first, p2.second, p2.third)
    val o3 = cam.project(p3.first, p3.second, p3.third)
    val o4 = cam.project(p4.first, p4.second, p4.third)
    val path = Path().apply {
        moveTo(o1.x, o1.y); lineTo(o2.x, o2.y); lineTo(o3.x, o3.y); lineTo(o4.x, o4.y); close()
    }
    if (brush != null) drawPath(path, brush = brush)
    else if (color != null) drawPath(path, color = color)
}

private fun DrawScope.drawCoordinateLabels(
    cam: ChessCamera3D,
    theme: ChessBoardTheme,
    isFlippedBlack: Boolean,
    rimH: Float,
    textMeasurer: TextMeasurer
) {
    val labelStyle = TextStyle(
        color = theme.frameTrim.copy(alpha = 0.85f),
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold
    )
    for (i in 0..7) {
        val fileChar = ('A' + (if (isFlippedBlack) 7 - i else i)).toString()
        val u = -0.875f + i * 0.25f
        val fPos = cam.project(u, 1.055f, rimH + 0.002f)
        val fLayout = textMeasurer.measure(fileChar, labelStyle)
        drawText(fLayout, topLeft = Offset(fPos.x - fLayout.size.width * 0.5f, fPos.y - fLayout.size.height * 0.5f))

        val rankChar = ((if (isFlippedBlack) i + 1 else 8 - i)).toString()
        val v = -0.875f + i * 0.25f
        val rPos = cam.project(-1.055f, v, rimH + 0.002f)
        val rLayout = textMeasurer.measure(rankChar, labelStyle)
        drawText(rLayout, topLeft = Offset(rPos.x - rLayout.size.width * 0.5f, rPos.y - rLayout.size.height * 0.5f))
    }
}

/**
 * Draws a pre-rendered Blender Cycles 3D Staunton chess piece anchored squarely at (u, v, liftH)
 * with realistic soft contact drop shadow and optional gold selection ring.
 */
private fun DrawScope.drawBlenderChessPiece(
    cam: ChessCamera3D,
    bitmaps: ChessPieceBitmaps,
    theme: ChessBoardTheme,
    u: Float,
    v: Float,
    piece: Int,
    liftH: Float,
    isSelected: Boolean
) {
    // 1. Soft studio contact + offset drop shadow on the board plane
    val shadowC = cam.project(u + 0.022f + liftH * 0.22f, v + 0.022f + liftH * 0.22f, 0.003f)
    val shadowEdgeX = cam.project(u + 0.095f, v, 0.003f)
    val shadowEdgeY = cam.project(u, v - 0.072f, 0.003f)
    val srx = abs(shadowEdgeX.x - shadowC.x).coerceAtLeast(8f)
    val sry = abs(shadowC.y - shadowEdgeY.y).coerceAtLeast(5f)
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.Black.copy(alpha = (0.48f - liftH * 0.9f).coerceIn(0.14f, 0.48f)),
                Color.Black.copy(alpha = 0.14f),
                Color.Transparent
            ),
            center = shadowC,
            radius = srx * 1.25f
        ),
        topLeft = Offset(shadowC.x - srx * 1.22f, shadowC.y - sry * 1.22f),
        size = Size(srx * 2.44f, sry * 2.44f)
    )

    if (isSelected) {
        val haloC = cam.project(u, v, 0.006f)
        drawOval(
            color = Color(0xFFFFD54F).copy(alpha = 0.26f),
            topLeft = Offset(haloC.x - srx * 1.18f, haloC.y - sry * 1.18f),
            size = Size(srx * 2.36f, sry * 2.36f)
        )
        drawOval(
            color = Color(0xFFFFD54F).copy(alpha = 0.90f),
            topLeft = Offset(haloC.x - srx * 1.18f, haloC.y - sry * 1.18f),
            size = Size(srx * 2.36f, sry * 2.36f),
            style = Stroke(width = 3.2f)
        )
    }

    val bmp = bitmaps.get(piece) ?: return
    val basePos = cam.project(u, v + 0.016f, liftH)
    val sqHalfPx = abs(cam.project(u + 0.125f, v, liftH).x - basePos.x).coerceAtLeast(10f)
    val drawW = (sqHalfPx * 2f * 0.94f).roundToInt().coerceAtLeast(16)
    val drawH = (drawW * (bmp.height.toFloat() / bmp.width.toFloat())).roundToInt().coerceAtLeast(20)
    // Align bottom pedestal slightly below projected center so circular base sits cleanly inside the square
    val dstLeft = (basePos.x - drawW * 0.5f).roundToInt()
    val dstTop = (basePos.y - drawH + sry * 0.78f).roundToInt()

    drawImage(
        image = bmp,
        dstOffset = IntOffset(dstLeft, dstTop),
        dstSize = IntSize(drawW, drawH)
    )
}
