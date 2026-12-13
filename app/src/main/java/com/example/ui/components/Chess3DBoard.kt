package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.example.games.ChessEngine
import com.example.games.ChessMove
import com.example.games.ChessState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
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
    val blackPieceShade: Color
) {
    ROYAL_WALNUT(
        id = "walnut",
        titleFa = "گردوی سلطنتی",
        backdropTop = Color(0xFF121016),
        backdropBottom = Color(0xFF211714),
        frameOuter = Color(0xFF3B2010),
        frameBevel = Color(0xFF63391E),
        frameTrim = Color(0xFFD6B05A),
        lightSquare = Color(0xFFEEDAB8),
        darkSquare = Color(0xFF8B5634),
        whitePieceLight = Color(0xFFFFFBF2),
        whitePieceMid = Color(0xFFE9D8B8),
        whitePieceShade = Color(0xFFB59A70),
        blackPieceLight = Color(0xFF4B4449),
        blackPieceMid = Color(0xFF252024),
        blackPieceShade = Color(0xFF0E0B0D)
    ),
    EMERALD_MARBLE(
        id = "emerald",
        titleFa = "مرمر زمردی",
        backdropTop = Color(0xFF091311),
        backdropBottom = Color(0xFF10221E),
        frameOuter = Color(0xFF182A26),
        frameBevel = Color(0xFF2C4B44),
        frameTrim = Color(0xFFE0C068),
        lightSquare = Color(0xFFF0EDE3),
        darkSquare = Color(0xFF1F6351),
        whitePieceLight = Color(0xFFFFFFFF),
        whitePieceMid = Color(0xFFE3DFD4),
        whitePieceShade = Color(0xFFA8A295),
        blackPieceLight = Color(0xFF3D454F),
        blackPieceMid = Color(0xFF1C2128),
        blackPieceShade = Color(0xFF0A0C10)
    ),
    CLASSIC_EBONY(
        id = "ebony",
        titleFa = "آبنوس کلاسیک",
        backdropTop = Color(0xFF0A0D14),
        backdropBottom = Color(0xFF141A28),
        frameOuter = Color(0xFF1F222C),
        frameBevel = Color(0xFF393E4F),
        frameTrim = Color(0xFF93C5FD),
        lightSquare = Color(0xFFDCE2EC),
        darkSquare = Color(0xFF475569),
        whitePieceLight = Color(0xFFFDFBF7),
        whitePieceMid = Color(0xFFE2E6EE),
        whitePieceShade = Color(0xFF9CA6B8),
        blackPieceLight = Color(0xFF474E5E),
        blackPieceMid = Color(0xFF1D222B),
        blackPieceShade = Color(0xFF0B0D12)
    )
}

private class ChessCamera3D(
    width: Float,
    height: Float,
    pitchDeg: Float
) {
    val cx = width * 0.5f
    val cy = height * 0.51f
    val pitchRad = pitchDeg * (PI.toFloat() / 180f)
    val sinA = sin(pitchRad)
    val cosA = cos(pitchRad)
    val camDist = 4.5f
    val focal = camDist
    val scaleX: Float
    val scaleY: Float

    init {
        val nearSpan = camDist - 1.18f * sinA
        val pNear = focal / max(nearSpan, 1.2f)
        val maxScaleX = (width * 0.48f) / (1.13f * pNear)
        val maxScaleY = (height * 0.435f) / (1.13f * max(cosA, 0.55f) * pNear)
        val unit = min(maxScaleX, maxScaleY)
        scaleX = unit
        scaleY = if (height > width * 1.15f) min(unit * 1.10f, maxScaleY) else unit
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
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val isFlippedBlack = perspectiveColor == ChessEngine.BLACK
    val legalTargetMap = legalMovesForSelected.associateBy { it.toSq }

    fun displayRowColToSq(dispRow: Int, dispCol: Int): Int {
        // dispRow 0 = top of screen, dispRow 7 = bottom of screen
        val file = if (isFlippedBlack) 7 - dispCol else dispCol
        val rank = if (isFlippedBlack) dispRow else 7 - dispRow
        return ChessEngine.squareOf(file, rank)
    }

    fun sqToDisplayRowCol(sq: Int): Pair<Int, Int> {
        val f = ChessEngine.fileOf(sq)
        val r = ChessEngine.rankOf(sq)
        val dispCol = if (isFlippedBlack) 7 - f else f
        val dispRow = if (isFlippedBlack) r else 7 - r
        return dispRow to dispCol
    }

    fun squareCenterUV(dispRow: Int, dispCol: Int): Pair<Float, Float> {
        val u = -0.875f + dispCol * 0.25f
        val v = -0.875f + dispRow * 0.25f
        return u to v
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(interactiveEnabled, perspectiveColor, pitchDeg) {
                if (!interactiveEnabled) return@pointerInput
                detectTapGestures { offset ->
                    val cam = ChessCamera3D(size.width.toFloat(), size.height.toFloat(), pitchDeg)
                    val (u, v) = cam.unprojectGround(offset)
                    if (u in -1.03f..1.03f && v in -1.03f..1.03f) {
                        val col = ((u + 1f) / 0.25f).toInt().coerceIn(0, 7)
                        val row = ((v + 1f) / 0.25f).toInt().coerceIn(0, 7)
                        onSquareTapped(displayRowColToSq(row, col))
                    }
                }
            }
    ) {
        val cam = ChessCamera3D(size.width, size.height, pitchDeg)

        // 1. Backdrop
        drawRect(Brush.verticalGradient(listOf(theme.backdropTop, theme.backdropBottom)))

        // 2. Soft table drop shadow
        drawQuad3D(
            cam,
            Triple(-1.17f, -1.10f, -0.15f),
            Triple(1.19f, -1.10f, -0.15f),
            Triple(1.22f, 1.22f, -0.15f),
            Triple(-1.20f, 1.22f, -0.15f),
            color = Color.Black.copy(alpha = 0.50f)
        )

        // 3. 3D Wooden Cabinet Walls + Beveled Rim
        val rimH = 0.028f
        val baseBottom = -0.13f
        // Front wall
        drawQuad3D(
            cam,
            Triple(-1.13f, 1.13f, rimH),
            Triple(1.13f, 1.13f, rimH),
            Triple(1.13f, 1.13f, baseBottom),
            Triple(-1.13f, 1.13f, baseBottom),
            brush = Brush.verticalGradient(listOf(theme.frameOuter, Color.Black.copy(alpha = 0.65f)))
        )
        // Top rim plate
        drawQuad3D(
            cam,
            Triple(-1.13f, -1.13f, rimH),
            Triple(1.13f, -1.13f, rimH),
            Triple(1.13f, 1.13f, rimH),
            Triple(-1.13f, 1.13f, rimH),
            brush = Brush.linearGradient(listOf(theme.frameBevel, theme.frameOuter))
        )
        // Gold frame trim
        val f1 = cam.project(-1.08f, -1.08f, rimH + 0.002f)
        val f2 = cam.project(1.08f, -1.08f, rimH + 0.002f)
        val f3 = cam.project(1.08f, 1.08f, rimH + 0.002f)
        val f4 = cam.project(-1.08f, 1.08f, rimH + 0.002f)
        val trimPath = Path().apply {
            moveTo(f1.x, f1.y); lineTo(f2.x, f2.y); lineTo(f3.x, f3.y); lineTo(f4.x, f4.y); close()
        }
        drawPath(trimPath, color = theme.frameTrim.copy(alpha = 0.42f), style = Stroke(width = 1.6f))

        // Algebraic coordinate markings (a..h, 1..8) along rim
        drawCoordinateLabels(cam, theme, isFlippedBlack, rimH, textMeasurer)

        // 4. 64 Squares + Last Move / Check / Selected Highlights
        val kingInCheckSq = if (state.inCheckColor != 0) ChessEngine.findKingSquare(state.board, state.inCheckColor) else -1
        for (dispRow in 0..7) {
            for (dispCol in 0..7) {
                val sq = displayRowColToSq(dispRow, dispCol)
                val f = ChessEngine.fileOf(sq)
                val r = ChessEngine.rankOf(sq)
                val isLight = ((f + r) and 1) == 1 // h1/a8 are light squares
                val u0 = -1f + dispCol * 0.25f
                val v0 = -1f + dispRow * 0.25f
                val u1 = u0 + 0.25f
                val v1 = v0 + 0.25f

                drawQuad3D(
                    cam,
                    Triple(u0, v0, 0f),
                    Triple(u1, v0, 0f),
                    Triple(u1, v1, 0f),
                    Triple(u0, v1, 0f),
                    color = if (isLight) theme.lightSquare else theme.darkSquare
                )

                // Last move tint
                if (sq == state.lastMoveFrom || sq == state.lastMoveTo) {
                    drawQuad3D(
                        cam,
                        Triple(u0, v0, 0.002f),
                        Triple(u1, v0, 0.002f),
                        Triple(u1, v1, 0.002f),
                        Triple(u0, v1, 0.002f),
                        color = Color(0xFFFACC15).copy(alpha = 0.26f)
                    )
                }

                // Selected highlight
                if (sq == selectedSquare) {
                    drawQuad3D(
                        cam,
                        Triple(u0, v0, 0.003f),
                        Triple(u1, v0, 0.003f),
                        Triple(u1, v1, 0.003f),
                        Triple(u0, v1, 0.003f),
                        color = Color(0xFF38BDF8).copy(alpha = 0.34f)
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
                        color = Color(0xFFEF4444).copy(alpha = 0.42f + 0.22f * pulseVal)
                    )
                }

                // Legal destination beacon
                val legalMove = legalTargetMap[sq]
                if (legalMove != null) {
                    val (cu, cv) = squareCenterUV(dispRow, dispCol)
                    val cPos = cam.project(cu, cv, 0.01f)
                    val edgePt = cam.project(cu + 0.08f, cv, 0.01f)
                    val rad = abs(edgePt.x - cPos.x).coerceAtLeast(6f)
                    if (legalMove.isCapture) {
                        drawCircle(
                            color = Color(0xFFEF4444).copy(alpha = 0.85f),
                            radius = rad * (1.25f + 0.12f * pulseVal),
                            center = cPos,
                            style = Stroke(width = 3.2f)
                        )
                    } else {
                        drawCircle(
                            color = Color(0xFF10B981).copy(alpha = 0.30f),
                            radius = rad * 0.9f,
                            center = cPos
                        )
                        drawCircle(
                            color = Color(0xFF10B981).copy(alpha = 0.92f),
                            radius = rad * 0.48f,
                            center = cPos
                        )
                    }
                }
            }
        }

        // 5. Render 3D Sculpted Pieces in strict Back-to-Front Painter's Order (dispRow 0..7)
        val isFlight = moveAnimProgress < 0.999f && state.lastMoveFrom >= 0 && state.lastMoveTo >= 0
        for (dispRow in 0..7) {
            for (dispCol in 0..7) {
                val sq = displayRowColToSq(dispRow, dispCol)
                val piece = state.board[sq]
                if (piece == ChessEngine.EMPTY) continue
                if (isFlight && sq == state.lastMoveTo) continue

                val (u, v) = squareCenterUV(dispRow, dispCol)
                val isSelected = sq == selectedSquare
                draw3DChessPiece(
                    cam = cam,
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
                draw3DChessPiece(
                    cam = cam,
                    theme = theme,
                    u = u0 + (u1 - u0) * ease,
                    v = v0 + (v1 - v0) * ease,
                    piece = movingPiece,
                    liftH = arcH,
                    isSelected = false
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
        color = theme.frameTrim.copy(alpha = 0.78f),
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
 * Draws a sculpted 3D Staunton chess piece using true 3D lathe ring projection,
 * studio cylindrical lighting, cast shadow, and signature top crowns/steed heads.
 */
private fun DrawScope.draw3DChessPiece(
    cam: ChessCamera3D,
    theme: ChessBoardTheme,
    u: Float,
    v: Float,
    piece: Int,
    liftH: Float,
    isSelected: Boolean
) {
    val isWhite = piece > 0
    val type = ChessEngine.pieceType(piece)
    val cLight = if (isWhite) theme.whitePieceLight else theme.blackPieceLight
    val cMid = if (isWhite) theme.whitePieceMid else theme.blackPieceMid
    val cShade = if (isWhite) theme.whitePieceShade else theme.blackPieceShade
    val outlineCol = if (isWhite) Color(0xFF5A4632).copy(alpha = 0.55f) else Color.White.copy(alpha = 0.24f)

    // Cast shadow ellipse on the board
    val shadowC = cam.project(u + 0.025f + liftH * 0.20f, v + 0.02f + liftH * 0.20f, 0.004f)
    val shadowEdgeX = cam.project(u + 0.095f, v, 0.004f)
    val shadowEdgeY = cam.project(u, v - 0.075f, 0.004f)
    val srx = abs(shadowEdgeX.x - shadowC.x).coerceAtLeast(8f)
    val sry = abs(shadowC.y - shadowEdgeY.y).coerceAtLeast(5f)
    drawOval(
        color = Color.Black.copy(alpha = (0.36f - liftH * 0.8f).coerceIn(0.12f, 0.36f)),
        topLeft = Offset(shadowC.x - srx, shadowC.y - sry),
        size = Size(srx * 2f, sry * 2f)
    )

    if (isSelected) {
        val haloC = cam.project(u, v, 0.008f)
        drawOval(
            color = Color(0xFFFFD54F).copy(alpha = 0.55f),
            topLeft = Offset(haloC.x - srx * 1.12f, haloC.y - sry * 1.12f),
            size = Size(srx * 2.24f, sry * 2.24f),
            style = Stroke(width = 3f)
        )
    }

    // Turned 3D lathe profile (height h, radius rU)
    val profile: List<Pair<Float, Float>> = when (type) {
        ChessEngine.PAWN -> listOf(
            0.00f to 0.082f, 0.032f to 0.078f, 0.055f to 0.056f, 0.145f to 0.036f,
            0.165f to 0.056f, 0.185f to 0.042f
        )
        ChessEngine.ROOK -> listOf(
            0.00f to 0.088f, 0.035f to 0.084f, 0.065f to 0.064f, 0.21f to 0.052f,
            0.235f to 0.072f, 0.295f to 0.074f
        )
        ChessEngine.KNIGHT -> listOf(
            0.00f to 0.088f, 0.035f to 0.084f, 0.07f to 0.062f, 0.11f to 0.068f
        )
        ChessEngine.BISHOP -> listOf(
            0.00f to 0.086f, 0.035f to 0.082f, 0.065f to 0.060f, 0.19f to 0.038f,
            0.215f to 0.062f, 0.235f to 0.044f, 0.30f to 0.054f, 0.355f to 0.022f
        )
        ChessEngine.QUEEN -> listOf(
            0.00f to 0.092f, 0.038f to 0.088f, 0.072f to 0.064f, 0.24f to 0.042f,
            0.265f to 0.072f, 0.29f to 0.052f, 0.37f to 0.076f
        )
        else -> listOf( // KING
            0.00f to 0.095f, 0.040f to 0.090f, 0.076f to 0.066f, 0.26f to 0.046f,
            0.29f to 0.076f, 0.315f to 0.056f, 0.40f to 0.074f
        )
    }

    val radAspect = cam.scaleX / cam.scaleY.coerceAtLeast(1f)
    val baseO = cam.project(u, v, liftH)
    val baseEdge = cam.project(u + 0.09f, v, liftH)
    val halfWidthPx = abs(baseEdge.x - baseO.x).coerceAtLeast(8f)

    val latheBrush = Brush.horizontalGradient(
        colors = listOf(cShade, cLight, cMid, cShade),
        startX = baseO.x - halfWidthPx,
        endX = baseO.x + halfWidthPx
    )

    // Draw base disc ellipse
    val r0U = profile.first().second
    val bC = cam.project(u, v, liftH)
    val bRx = abs(cam.project(u + r0U, v, liftH).x - bC.x).coerceAtLeast(4f)
    val bRy = abs(bC.y - cam.project(u, v - r0U * radAspect, liftH).y).coerceAtLeast(3f)
    drawOval(brush = latheBrush, topLeft = Offset(bC.x - bRx, bC.y - bRy), size = Size(bRx * 2f, bRy * 2f))

    // Draw turned body segments bottom-to-top
    for (i in 0 until profile.size - 1) {
        val (hA, rA) = profile[i]
        val (hB, rB) = profile[i + 1]
        val lA = cam.project(u - rA, v, liftH + hA)
        val rPtA = cam.project(u + rA, v, liftH + hA)
        val rPtB = cam.project(u + rB, v, liftH + hB)
        val lB = cam.project(u - rB, v, liftH + hB)
        val seg = Path().apply {
            moveTo(lA.x, lA.y); lineTo(rPtA.x, rPtA.y); lineTo(rPtB.x, rPtB.y); lineTo(lB.x, lB.y); close()
        }
        drawPath(seg, brush = latheBrush)
        drawLine(outlineCol, lA, lB, strokeWidth = 1.1f)
        drawLine(outlineCol, rPtA, rPtB, strokeWidth = 1.1f)
    }

    // Top ring cap
    val (topH, topR) = profile.last()
    val tC = cam.project(u, v, liftH + topH)
    val tRx = abs(cam.project(u + topR, v, liftH + topH).x - tC.x).coerceAtLeast(2f)
    val tRy = abs(tC.y - cam.project(u, v - topR * radAspect, liftH + topH).y).coerceAtLeast(1.5f)
    drawOval(
        brush = Brush.radialGradient(listOf(cLight, cMid), center = tC, radius = tRx * 1.4f),
        topLeft = Offset(tC.x - tRx, tC.y - tRy),
        size = Size(tRx * 2f, tRy * 2f)
    )

    // Signature sculpted 3D piece crowns & finials
    when (type) {
        ChessEngine.PAWN -> {
            val headC = cam.project(u, v, liftH + 0.235f)
            val headR = abs(cam.project(u + 0.056f, v, liftH + 0.235f).x - headC.x).coerceAtLeast(5f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(cLight, cMid, cShade),
                    center = Offset(headC.x - headR * 0.3f, headC.y - headR * 0.3f),
                    radius = headR * 1.3f
                ),
                radius = headR,
                center = headC
            )
            drawCircle(outlineCol, radius = headR, center = headC, style = Stroke(width = 1.1f))
        }

        ChessEngine.ROOK -> {
            // 3 crenelated castle battlements on crown
            listOf(-0.052f, 0f, 0.052f).forEach { bu ->
                drawQuad3D(
                    cam,
                    Triple(u + bu - 0.020f, v, liftH + 0.345f),
                    Triple(u + bu + 0.020f, v, liftH + 0.345f),
                    Triple(u + bu + 0.020f, v, liftH + 0.295f),
                    Triple(u + bu - 0.020f, v, liftH + 0.295f),
                    brush = latheBrush
                )
            }
        }

        ChessEngine.KNIGHT -> {
            // Sculpted arched steed neck, mane, ears & muzzle
            val dir = if (isWhite) -1f else 1f
            val neckPts = listOf(
                u - 0.052f * dir to 0.105f,
                u - 0.068f * dir to 0.23f,
                u - 0.042f * dir to 0.35f,
                u - 0.010f * dir to 0.39f, // ear tip
                u + 0.015f * dir to 0.34f,
                u + 0.088f * dir to 0.265f, // snout tip
                u + 0.072f * dir to 0.220f, // jaw
                u + 0.015f * dir to 0.235f,
                u + 0.048f * dir to 0.105f
            ).map { (pu, ph) -> cam.project(pu, v, liftH + ph) }
            val steedPath = Path().apply {
                moveTo(neckPts.first().x, neckPts.first().y)
                neckPts.drop(1).forEach { lineTo(it.x, it.y) }
                close()
            }
            drawPath(steedPath, brush = latheBrush)
            drawPath(steedPath, color = outlineCol, style = Stroke(width = 1.3f))
            // Eye highlight
            val eye = cam.project(u + 0.024f * dir, v, liftH + 0.305f)
            drawCircle(
                color = if (isWhite) Color(0xFF4A3728) else theme.frameTrim,
                radius = 2.2f,
                center = eye
            )
        }

        ChessEngine.BISHOP -> {
            // Mitre head + diagonal cleft + top orb
            val slashA = cam.project(u - 0.025f, v, liftH + 0.265f)
            val slashB = cam.project(u + 0.022f, v, liftH + 0.325f)
            drawLine(outlineCol, slashA, slashB, strokeWidth = 2.1f, cap = StrokeCap.Round)
            val orb = cam.project(u, v, liftH + 0.382f)
            val orbR = abs(cam.project(u + 0.022f, v, liftH + 0.382f).x - orb.x).coerceAtLeast(3f)
            drawCircle(cLight, radius = orbR, center = orb)
            drawCircle(outlineCol, radius = orbR, center = orb, style = Stroke(width = 1f))
        }

        ChessEngine.QUEEN -> {
            // 5-point royal coronet spikes + jewel spheres + center dome
            val crownSpikes = listOf(-0.068f, -0.034f, 0f, 0.034f, 0.068f)
            crownSpikes.forEachIndexed { idx, su ->
                val tipH = if (idx == 2) 0.445f else 0.422f
                val sBaseL = cam.project(u + su - 0.015f, v, liftH + 0.365f)
                val sBaseR = cam.project(u + su + 0.015f, v, liftH + 0.365f)
                val sTip = cam.project(u + su, v, liftH + tipH)
                val tri = Path().apply {
                    moveTo(sBaseL.x, sBaseL.y); lineTo(sBaseR.x, sBaseR.y); lineTo(sTip.x, sTip.y); close()
                }
                drawPath(tri, brush = latheBrush)
                drawCircle(theme.frameTrim, radius = 2.5f, center = sTip)
            }
        }

        ChessEngine.KING -> {
            // Crown dome + 3D Royal Cross Finial
            val dome = cam.project(u, v, liftH + 0.42f)
            val dRx = abs(cam.project(u + 0.052f, v, liftH + 0.42f).x - dome.x).coerceAtLeast(5f)
            drawOval(
                brush = Brush.radialGradient(listOf(cLight, cMid), center = dome, radius = dRx * 1.2f),
                topLeft = Offset(dome.x - dRx, dome.y - dRx * 0.65f),
                size = Size(dRx * 2f, dRx * 1.3f)
            )
            val cBot = cam.project(u, v, liftH + 0.43f)
            val cTop = cam.project(u, v, liftH + 0.515f)
            val cArmL = cam.project(u - 0.034f, v, liftH + 0.482f)
            val cArmR = cam.project(u + 0.034f, v, liftH + 0.482f)
            val crossCol = if (isWhite) Color(0xFF9E7B2F) else theme.frameTrim
            drawLine(crossCol, cBot, cTop, strokeWidth = 3.2f, cap = StrokeCap.Round)
            drawLine(crossCol, cArmL, cArmR, strokeWidth = 3.0f, cap = StrokeCap.Round)
        }
    }
}
