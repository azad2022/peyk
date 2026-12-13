package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.example.games.BackgammonEngine
import com.example.games.BackgammonMoveStep
import com.example.games.BackgammonPhase
import com.example.games.BackgammonState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

enum class BackgammonBoardTheme(
    val id: String,
    val titleFa: String,
    val backdropTop: Color,
    val backdropBottom: Color,
    val frameOuter: Color,
    val frameTopBevel: Color,
    val frameInnerWall: Color,
    val frameAccentTrim: Color,
    val bedLight: Color,
    val bedDark: Color,
    val pointDarkFill: Color,
    val pointDarkRim: Color,
    val pointLightFill: Color,
    val pointLightRim: Color,
    val brassHighlight: Color,
    val brassShadow: Color,
    val whiteCheckerTop: Color,
    val whiteCheckerRim: Color,
    val blackCheckerTop: Color,
    val blackCheckerRim: Color,
    val diceBodyLight: Color,
    val diceBodyShade: Color,
    val dicePipColor: Color
) {
    PERSIAN_KHATAM(
        id = "khatam",
        titleFa = "خاتم شیراز",
        backdropTop = Color(0xFF141118),
        backdropBottom = Color(0xFF23191E),
        frameOuter = Color(0xFF3E2213),
        frameTopBevel = Color(0xFF6B3E23),
        frameInnerWall = Color(0xFF28150B),
        frameAccentTrim = Color(0xFFD4AF37),
        bedLight = Color(0xFFDEC08D),
        bedDark = Color(0xFFC29B61),
        pointDarkFill = Color(0xFF1A3A5C),
        pointDarkRim = Color(0xFFDFB85A),
        pointLightFill = Color(0xFF8A272D),
        pointLightRim = Color(0xFFF3DEAE),
        brassHighlight = Color(0xFFF5D47A),
        brassShadow = Color(0xFF8C631E),
        whiteCheckerTop = Color(0xFFFBF3E2),
        whiteCheckerRim = Color(0xFFBDA67E),
        blackCheckerTop = Color(0xFF272226),
        blackCheckerRim = Color(0xFF0E0B0D),
        diceBodyLight = Color(0xFFFFF8EC),
        diceBodyShade = Color(0xFFD6C5A7),
        dicePipColor = Color(0xFF2B1810)
    ),
    CLASSIC_WALNUT(
        id = "walnut",
        titleFa = "گردوی اصیل",
        backdropTop = Color(0xFF101613),
        backdropBottom = Color(0xFF1A221D),
        frameOuter = Color(0xFF3A2010),
        frameTopBevel = Color(0xFF61391E),
        frameInnerWall = Color(0xFF231107),
        frameAccentTrim = Color(0xFFC89B54),
        bedLight = Color(0xFFD6B07B),
        bedDark = Color(0xFFBB8F56),
        pointDarkFill = Color(0xFF472714),
        pointDarkRim = Color(0xFF8B5E34),
        pointLightFill = Color(0xFFF1E0C1),
        pointLightRim = Color(0xFFB39468),
        brassHighlight = Color(0xFFEBC567),
        brassShadow = Color(0xFF7D5718),
        whiteCheckerTop = Color(0xFFF9EFE0),
        whiteCheckerRim = Color(0xFFC0A884),
        blackCheckerTop = Color(0xFF341A15),
        blackCheckerRim = Color(0xFF160907),
        diceBodyLight = Color(0xFFFFF9F0),
        diceBodyShade = Color(0xFFD5C4AA),
        dicePipColor = Color(0xFF1F1612)
    ),
    ROYAL_EBONY(
        id = "ebony",
        titleFa = "آبنوس سلطنتی",
        backdropTop = Color(0xFF090D14),
        backdropBottom = Color(0xFF111926),
        frameOuter = Color(0xFF1F1D24),
        frameTopBevel = Color(0xFF383440),
        frameInnerWall = Color(0xFF121016),
        frameAccentTrim = Color(0xFFE5B94C),
        bedLight = Color(0xFF2D353C),
        bedDark = Color(0xFF21282E),
        pointDarkFill = Color(0xFF144D3D),
        pointDarkRim = Color(0xFF54A88B),
        pointLightFill = Color(0xFFB68F4A),
        pointLightRim = Color(0xFFF5D88E),
        brassHighlight = Color(0xFFF3CF6B),
        brassShadow = Color(0xFF83611B),
        whiteCheckerTop = Color(0xFFF3F6FA),
        whiteCheckerRim = Color(0xFF9EA8B8),
        blackCheckerTop = Color(0xFF181A20),
        blackCheckerRim = Color(0xFF08090C),
        diceBodyLight = Color(0xFFF7F9FC),
        diceBodyShade = Color(0xFFBDC5D1),
        dicePipColor = Color(0xFF111319)
    )
}

/**
 * Invertible 3D pinhole camera projection mapping table normalized coordinates (u, v, h)
 * directly onto Canvas screen coordinates (px, py) and back to (u, v) for exact tap hit-testing.
 */
private class BackgammonCamera3D(
    width: Float,
    height: Float,
    pitchDeg: Float
) {
    val cx = width * 0.5f
    val cy = height * 0.485f
    val pitchRad = pitchDeg * (PI.toFloat() / 180f)
    val sinA = sin(pitchRad)
    val cosA = cos(pitchRad)
    val camDist = 4.6f

    // Fit board cleanly within viewport width & height without clipping side trays or corners
    val focal = camDist
    val scaleX: Float
    val scaleY: Float

    init {
        val nearSpan = camDist - 1.15f * sinA
        val pNear = focal / max(nearSpan, 1.2f)
        val isPortrait = height > width * 1.12f
        val maxScaleX = (width * 0.485f) / (1.08f * pNear)
        val maxScaleY = (height * 0.455f) / (1.06f * max(cosA, 0.55f) * pNear)
        if (isPortrait) {
            scaleX = maxScaleX
            scaleY = min(maxScaleX * 1.22f, maxScaleY)
        } else {
            val sq = min(maxScaleX, maxScaleY)
            scaleX = sq
            scaleY = sq
        }
    }

    fun project(u: Float, v: Float, h: Float = 0f): Offset {
        val wx = u * scaleX
        val wy = v * scaleY
        val wz = h * min(scaleX, scaleY)
        val ry = wy * cosA - wz * sinA
        val rz = (camDist - (wy / max(scaleY, 1f)) * sinA - (wz / max(min(scaleX, scaleY), 1f)) * sinA)
            .coerceAtLeast(1.2f)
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
        // Exact closed-form inverse for v = wy / scaleY where wy = v * scaleY and rz = camDist - v * sinA:
        val denom = scaleY * cosA + ny * sinA
        val v = if (abs(denom) > 1e-4f) (ny * camDist) / denom else 0f
        val rz = (camDist - v * sinA).coerceAtLeast(1.2f)
        val wx = nx * rz
        val u = wx / max(scaleX, 1f)
        return u to v
    }
}

private data class AnimatedCheckerOverlay(
    val color: Int,
    val u: Float,
    val v: Float,
    val h: Float,
    val shadowRadiusBoost: Float
)

@Composable
fun Backgammon3DBoard(
    state: BackgammonState,
    theme: BackgammonBoardTheme,
    perspectiveColor: Int,
    selectedPoint: Int?,
    legalDestinations: Map<Int, List<BackgammonMoveStep>>,
    interactiveEnabled: Boolean,
    pitchDeg: Float,
    diceAnimProgress: Float, // 0f..1f (1f = settled)
    moveAnimProgress: Float, // 0f..1f (1f = settled)
    animatingFromPoint: Int,
    animatingToPoint: Int,
    animatingCheckerColor: Int,
    diceHighlightPulse: Float,
    onPointTapped: (Int) -> Unit,
    onDiceTrayTapped: () -> Unit,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()

    val isRotatedForBlack = perspectiveColor == BackgammonEngine.BLACK

    // Slot helpers mapping logical 1..24 <-> display slot on screen
    fun displayPointFor(logicalPoint: Int): Int =
        if (isRotatedForBlack) 25 - logicalPoint else logicalPoint

    fun logicalPointFor(displayPoint: Int): Int =
        if (isRotatedForBlack) 25 - displayPoint else displayPoint

    fun pointCenterU(displayPoint: Int): Float {
        // Bottom-right 1..6 (right->left), Bottom-left 7..12 (right->left)
        // Top-left 13..18 (left->right), Top-right 19..24 (left->right)
        val colWidth = 0.775f / 6f
        return when (displayPoint) {
            in 1..6 -> {
                val idxFromLeft = 6 - displayPoint // 6 -> 0 (next to bar), 1 -> 5 (near tray)
                0.098f + (idxFromLeft + 0.5f) * colWidth
            }
            in 7..12 -> {
                val idxFromRight = displayPoint - 7 // 7 -> 0 (next to bar), 12 -> 5 (far left)
                -0.098f - (idxFromRight + 0.5f) * colWidth
            }
            in 13..18 -> {
                val idxFromLeft = displayPoint - 13 // 13 -> 0 (far left), 18 -> 5 (next to bar)
                -0.873f + (idxFromLeft + 0.5f) * colWidth
            }
            else -> {
                val idxFromLeft = displayPoint - 19 // 19 -> 0 (next to bar), 24 -> 5 (far right)
                0.098f + (idxFromLeft + 0.5f) * colWidth
            }
        }
    }

    fun isBottomDisplayPoint(displayPoint: Int): Boolean = displayPoint in 1..12

    fun checkerPositionUVH(logicalPoint: Int, indexInStack: Int, isBottomOverride: Boolean? = null): Triple<Float, Float, Float> {
        if (logicalPoint == BackgammonEngine.POINT_BAR) {
            // Stack White & Black cleanly on the raised center spine
            val signV = if ((isRotatedForBlack && animatingCheckerColor == BackgammonEngine.BLACK) ||
                (!isRotatedForBlack && animatingCheckerColor == BackgammonEngine.WHITE)
            ) 1f else -1f
            val vPos = signV * (0.22f + (indexInStack % 4) * 0.11f)
            val hPos = 0.09f + (indexInStack / 4) * 0.042f
            return Triple(0f, vPos, hPos)
        }
        if (logicalPoint == BackgammonEngine.POINT_BEAR_OFF) {
            val isMyOwnTray = animatingCheckerColor == perspectiveColor
            val trayU = 0.962f
            val trayV = if (isMyOwnTray) 0.45f else -0.45f
            return Triple(trayU, trayV, 0.05f)
        }
        val disp = displayPointFor(logicalPoint)
        val u = pointCenterU(disp)
        val bottom = isBottomOverride ?: isBottomDisplayPoint(disp)
        val slotInTier = indexInStack % 5
        val tier = indexInStack / 5
        val stepV = 0.128f
        val v = if (bottom) {
            0.818f - slotInTier * stepV
        } else {
            -0.818f + slotInTier * stepV
        }
        val h = 0.012f + tier * 0.040f
        return Triple(u, v, h)
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(
                interactiveEnabled,
                perspectiveColor,
                pitchDeg,
                state.phase,
                selectedPoint,
                legalDestinations
            ) {
                if (!interactiveEnabled) return@pointerInput
                detectTapGestures { offset ->
                    val cam = BackgammonCamera3D(
                        width = size.width.toFloat(),
                        height = size.height.toFloat(),
                        pitchDeg = pitchDeg
                    )
                    val (u, v) = cam.unprojectGround(offset)
                    if (abs(u) > 1.12f || abs(v) > 1.10f) return@detectTapGestures

                    // 1. Dice tray tap during AWAITING_ROLL when tapping center open felt
                    if (state.phase == BackgammonPhase.AWAITING_ROLL &&
                        abs(v) < 0.25f &&
                        ((u in 0.12f..0.85f) || (u in -0.85f..-0.12f))
                    ) {
                        onDiceTrayTapped()
                        return@detectTapGestures
                    }

                    // 2. Bear-off tray tap (right channel u >= 0.88)
                    if (u in 0.88f..1.10f && abs(v) <= 1.02f) {
                        onPointTapped(BackgammonEngine.POINT_BEAR_OFF)
                        return@detectTapGestures
                    }

                    // 3. Center Bar tap (|u| <= 0.088)
                    if (abs(u) <= 0.088f && abs(v) <= 0.98f) {
                        onPointTapped(BackgammonEngine.POINT_BAR)
                        return@detectTapGestures
                    }

                    // 4. Board points 1..24
                    if (u in -0.88f..-0.088f || u in 0.088f..0.88f) {
                        val colWidth = 0.775f / 6f
                        val isBottom = v >= 0f
                        val dispPoint = if (u > 0f) {
                            val idx = ((u - 0.098f) / colWidth).toInt().coerceIn(0, 5)
                            if (isBottom) 6 - idx else 19 + idx
                        } else {
                            val idxFromBar = ((-u - 0.098f) / colWidth).toInt().coerceIn(0, 5)
                            if (isBottom) 7 + idxFromBar else 18 - idxFromBar
                        }
                        onPointTapped(logicalPointFor(dispPoint))
                    }
                }
            }
    ) {
        val cam = BackgammonCamera3D(size.width, size.height, pitchDeg)

        // 1. Table background
        drawRect(
            brush = Brush.verticalGradient(listOf(theme.backdropTop, theme.backdropBottom))
        )

        // 2. Soft table cast shadow under cabinet
        drawQuad3D(
            cam = cam,
            p1 = Triple(-1.14f, -1.04f, -0.15f),
            p2 = Triple(1.16f, -1.04f, -0.15f),
            p3 = Triple(1.18f, 1.15f, -0.15f),
            p4 = Triple(-1.16f, 1.15f, -0.15f),
            color = Color.Black.copy(alpha = 0.48f)
        )

        // 3. 3D Wooden Cabinet Extruded Side & Front Walls
        val wallBottom = -0.14f
        val wallTop = 0.075f
        // Front wall (closest to viewer)
        drawQuad3D(
            cam = cam,
            p1 = Triple(-1.08f, 1.06f, wallTop),
            p2 = Triple(1.08f, 1.06f, wallTop),
            p3 = Triple(1.08f, 1.06f, wallBottom),
            p4 = Triple(-1.08f, 1.06f, wallBottom),
            brush = Brush.verticalGradient(
                listOf(theme.frameOuter, Color.Black.copy(alpha = 0.55f))
            )
        )
        // Front brass clasp latch
        drawQuad3D(
            cam = cam,
            p1 = Triple(-0.08f, 1.063f, 0.025f),
            p2 = Triple(0.08f, 1.063f, 0.025f),
            p3 = Triple(0.08f, 1.063f, -0.075f),
            p4 = Triple(-0.08f, 1.063f, -0.075f),
            brush = Brush.verticalGradient(listOf(theme.brassHighlight, theme.brassShadow))
        )

        // Outer Frame Top Bevels (Top, Bottom, Left, Right)
        drawCabinetFrame(cam, theme, wallTop)

        // 4. Recessed Playing Bed (Left & Right Halves)
        val bedBrush = Brush.verticalGradient(listOf(theme.bedDark, theme.bedLight, theme.bedDark))
        drawQuad3D(
            cam = cam,
            p1 = Triple(-0.885f, -0.90f, 0f),
            p2 = Triple(-0.078f, -0.90f, 0f),
            p3 = Triple(-0.078f, 0.90f, 0f),
            p4 = Triple(-0.885f, 0.90f, 0f),
            brush = bedBrush
        )
        drawQuad3D(
            cam = cam,
            p1 = Triple(0.078f, -0.90f, 0f),
            p2 = Triple(0.885f, -0.90f, 0f),
            p3 = Triple(0.885f, 0.90f, 0f),
            p4 = Triple(0.078f, 0.90f, 0f),
            brush = bedBrush
        )

        // Inner shadow along recessed cabinet edges
        drawQuad3D(
            cam = cam,
            p1 = Triple(-0.885f, -0.90f, 0.002f),
            p2 = Triple(-0.078f, -0.90f, 0.002f),
            p3 = Triple(-0.078f, -0.82f, 0.002f),
            p4 = Triple(-0.885f, -0.82f, 0.002f),
            color = Color.Black.copy(alpha = 0.22f)
        )
        drawQuad3D(
            cam = cam,
            p1 = Triple(0.078f, -0.90f, 0.002f),
            p2 = Triple(0.885f, -0.90f, 0.002f),
            p3 = Triple(0.885f, -0.82f, 0.002f),
            p4 = Triple(0.078f, -0.82f, 0.002f),
            color = Color.Black.copy(alpha = 0.22f)
        )

        // Subtle wood grain lines across bed
        for (g in -5..5) {
            val gv = g * 0.15f
            val a1 = cam.project(-0.88f, gv, 0f)
            val a2 = cam.project(-0.085f, gv + 0.02f, 0f)
            drawLine(Color.Black.copy(alpha = 0.045f), a1, a2, strokeWidth = 1.1f)
            val b1 = cam.project(0.085f, gv, 0f)
            val b2 = cam.project(0.88f, gv + 0.02f, 0f)
            drawLine(Color.Black.copy(alpha = 0.045f), b1, b2, strokeWidth = 1.1f)
        }

        // 5. Bear-Off Trays on Right Rail
        drawBearOffTray(
            cam = cam,
            theme = theme,
            topSection = true,
            count = if (isRotatedForBlack) state.whiteBorneOff else state.blackBorneOff,
            isWhiteCheckers = isRotatedForBlack,
            isLegalTarget = false,
            textMeasurer = textMeasurer
        )
        drawBearOffTray(
            cam = cam,
            theme = theme,
            topSection = false,
            count = if (isRotatedForBlack) state.blackBorneOff else state.whiteBorneOff,
            isWhiteCheckers = !isRotatedForBlack,
            isLegalTarget = legalDestinations.containsKey(BackgammonEngine.POINT_BEAR_OFF),
            textMeasurer = textMeasurer
        )

        // 6. 24 Inlaid Points (Triangles) + Target Beacons
        val halfCol = (0.775f / 6f) * 0.455f
        for (dispPoint in 1..24) {
            val logical = logicalPointFor(dispPoint)
            val centerU = pointCenterU(dispPoint)
            val isBottom = isBottomDisplayPoint(dispPoint)
            val baseV = if (isBottom) 0.895f else -0.895f
            val tipV = if (isBottom) 0.165f else -0.165f
            val isDark = dispPoint % 2 == 1
            val fillColor = if (isDark) theme.pointDarkFill else theme.pointLightFill
            val rimColor = if (isDark) theme.pointDarkRim else theme.pointLightRim

            val pLeft = cam.project(centerU - halfCol, baseV, 0.002f)
            val pRight = cam.project(centerU + halfCol, baseV, 0.002f)
            val pTip = cam.project(centerU, tipV, 0.002f)

            val triPath = Path().apply {
                moveTo(pLeft.x, pLeft.y)
                lineTo(pRight.x, pRight.y)
                lineTo(pTip.x, pTip.y)
                close()
            }
            drawPath(
                path = triPath,
                brush = Brush.verticalGradient(
                    colors = if (isBottom) listOf(fillColor.copy(alpha = 0.88f), fillColor)
                    else listOf(fillColor, fillColor.copy(alpha = 0.88f)),
                    startY = min(pLeft.y, pTip.y),
                    endY = max(pLeft.y, pTip.y)
                )
            )
            drawPath(
                path = triPath,
                color = rimColor.copy(alpha = 0.58f),
                style = Stroke(width = 1.4f)
            )

            // Legal move beacon or selected point highlight
            val isSelected = selectedPoint == logical
            val destSteps = legalDestinations[logical]
            if (isSelected) {
                drawPath(
                    path = triPath,
                    color = Color(0xFFFFD54F).copy(alpha = 0.28f)
                )
            } else if (destSteps != null) {
                val isCapture = destSteps.lastOrNull()?.isHit == true
                val beaconColor = if (isCapture) Color(0xFFFF5252) else Color(0xFF10B981)
                drawPath(
                    path = triPath,
                    color = beaconColor.copy(alpha = 0.24f)
                )
                val beaconCenter = cam.project(centerU, if (isBottom) 0.25f else -0.25f, 0.015f)
                val scale = cam.perspectiveScale(if (isBottom) 0.25f else -0.25f)
                val r = 13f * scale * (0.9f + 0.1f * diceHighlightPulse)
                drawCircle(beaconColor.copy(alpha = 0.35f), radius = r * 1.45f, center = beaconCenter)
                drawCircle(beaconColor, radius = r * 0.72f, center = beaconCenter)
                drawCircle(Color.White.copy(alpha = 0.85f), radius = r * 0.28f, center = beaconCenter)
            }
        }

        // 7. Center Raised 3D Bar & Brass Hinges
        drawCenterBar(
            cam = cam,
            theme = theme,
            wallTop = wallTop,
            isSelected = selectedPoint == BackgammonEngine.POINT_BAR
        )

        // 8. Left Quadrant Doubling/Emblem Plaque & Roll Tap Prompt
        if (state.phase == BackgammonPhase.AWAITING_ROLL && interactiveEnabled) {
            val rollPromptPos = cam.project(0.48f, 0f, 0.01f)
            val rollBadgeW = size.width * 0.22f
            drawCircle(
                color = theme.frameAccentTrim.copy(alpha = 0.18f + 0.14f * diceHighlightPulse),
                radius = rollBadgeW * 0.44f,
                center = rollPromptPos
            )
            drawCircle(
                color = theme.frameAccentTrim.copy(alpha = 0.55f),
                radius = rollBadgeW * 0.44f,
                center = rollPromptPos,
                style = Stroke(width = 2.2f)
            )
        }

        // 9. Determine animating checker exclusion so source/target doesn't double-render during flight
        val isFlightActive = moveAnimProgress < 0.999f &&
            animatingFromPoint >= 0 &&
            animatingToPoint >= 0 &&
            animatingCheckerColor != 0

        // Painter's order from back (v = -1, Top) to front (v = +1, Bottom) so front stacks naturally overlap back stacks!
        val topDispOrder = (13..24).toList()
        val bottomDispOrder = (1..12).toList()

        fun drawStackOnPoint(dispPoint: Int) {
            val logical = logicalPointFor(dispPoint)
            val rawVal = BackgammonEngine.pointCount(state.points, logical)
            if (rawVal == 0) return
            val isWhite = rawVal > 0
            var count = abs(rawVal)
            if (isFlightActive && logical == animatingToPoint && count > 0) {
                count--
            }
            if (count <= 0) return

            val u = pointCenterU(dispPoint)
            val isBottom = isBottomDisplayPoint(dispPoint)
            val stepV = 0.128f
            val canSelectThisPoint = selectedPoint == logical
            val isCurrentTurnOwned = (if (isWhite) BackgammonEngine.WHITE else BackgammonEngine.BLACK) == state.currentTurnColor
            val hasDestinations = interactiveEnabled &&
                state.phase == BackgammonPhase.MOVING &&
                isCurrentTurnOwned &&
                legalDestinations.containsKey(logical)

            for (i in 0 until count) {
                val slot = i % 5
                val tier = i / 5
                val v = if (isBottom) 0.818f - slot * stepV else -0.818f + slot * stepV
                val topLift = if (canSelectThisPoint && i == count - 1) 0.055f else 0f
                val h = 0.012f + tier * 0.042f + topLift
                val isTopSelected = canSelectThisPoint && i == count - 1
                draw3DChecker(
                    cam = cam,
                    theme = theme,
                    u = u,
                    v = v,
                    h = h,
                    isWhite = isWhite,
                    isSelected = isTopSelected,
                    isPlayableGlow = !isTopSelected && isCurrentTurnOwned && i == count - 1 && selectedPoint == null && state.phase == BackgammonPhase.MOVING &&
                        BackgammonEngine.legalNextSteps(state).any { it.fromPoint == logical },
                    stackLabel = if (count > 5 && i == count - 1) count.toString() else null,
                    textMeasurer = textMeasurer
                )
            }

            // Last-move destination indicator
            if (hasDestinations && selectedPoint != null) {
                // Target ring already drawn above
            }
        }

        // Draw back row first (points 13..24)
        for (dp in topDispOrder) drawStackOnPoint(dp)

        // Draw Bar checkers (middle v)
        drawBarCheckers(
            cam = cam,
            theme = theme,
            whiteBar = if (isFlightActive && animatingToPoint == BackgammonEngine.POINT_BAR && animatingCheckerColor == BackgammonEngine.WHITE) {
                (state.whiteBar - 1).coerceAtLeast(0)
            } else state.whiteBar,
            blackBar = if (isFlightActive && animatingToPoint == BackgammonEngine.POINT_BAR && animatingCheckerColor == BackgammonEngine.BLACK) {
                (state.blackBar - 1).coerceAtLeast(0)
            } else state.blackBar,
            isRotatedForBlack = isRotatedForBlack,
            selectedPoint = selectedPoint,
            currentTurnColor = state.currentTurnColor,
            textMeasurer = textMeasurer
        )

        // Draw front row (points 1..12)
        for (dp in bottomDispOrder) drawStackOnPoint(dp)

        // 10. Draw in-flight animating 3D checker arc
        if (isFlightActive) {
            val fromCount = when (animatingFromPoint) {
                BackgammonEngine.POINT_BAR -> 0
                else -> BackgammonEngine.playerCheckersOn(state.points, animatingFromPoint, animatingCheckerColor)
            }
            val toCount = when (animatingToPoint) {
                BackgammonEngine.POINT_BAR -> 0
                BackgammonEngine.POINT_BEAR_OFF -> 0
                else -> (BackgammonEngine.playerCheckersOn(state.points, animatingToPoint, animatingCheckerColor) - 1).coerceAtLeast(0)
            }
            val (u0, v0, h0) = if (animatingFromPoint == BackgammonEngine.POINT_BAR) {
                val signV = if ((isRotatedForBlack && animatingCheckerColor == BackgammonEngine.BLACK) ||
                    (!isRotatedForBlack && animatingCheckerColor == BackgammonEngine.WHITE)
                ) 1f else -1f
                Triple(0f, signV * 0.22f, 0.095f)
            } else {
                checkerPositionUVH(animatingFromPoint, fromCount)
            }
            val (u1, v1, h1) = if (animatingToPoint == BackgammonEngine.POINT_BEAR_OFF) {
                val isMyOwnTray = animatingCheckerColor == perspectiveColor
                Triple(0.962f, if (isMyOwnTray) 0.45f else -0.45f, 0.07f)
            } else if (animatingToPoint == BackgammonEngine.POINT_BAR) {
                val signV = if ((isRotatedForBlack && animatingCheckerColor == BackgammonEngine.BLACK) ||
                    (!isRotatedForBlack && animatingCheckerColor == BackgammonEngine.WHITE)
                ) 1f else -1f
                Triple(0f, signV * 0.22f, 0.095f)
            } else {
                checkerPositionUVH(animatingToPoint, toCount)
            }

            // Smooth ease-out cubic
            val t = moveAnimProgress.coerceIn(0f, 1f)
            val ease = 1f - (1f - t) * (1f - t) * (1f - t)
            val arcLift = 4f * 0.24f * t * (1f - t)
            val curU = u0 + (u1 - u0) * ease
            val curV = v0 + (v1 - v0) * ease
            val curH = h0 + (h1 - h0) * ease + arcLift

            draw3DChecker(
                cam = cam,
                theme = theme,
                u = curU,
                v = curV,
                h = curH,
                isWhite = animatingCheckerColor == BackgammonEngine.WHITE,
                isSelected = true,
                isPlayableGlow = false,
                stackLabel = null,
                textMeasurer = textMeasurer
            )
        }

        // 11. Draw True 3D Tumbling Dice (including visible dimmed dice when a turn auto-passes with 0 moves!)
        if (state.dice.size == 2 && (state.phase != BackgammonPhase.AWAITING_ROLL || state.autoPassedMessage != null)) {
            val d1 = state.dice[0]
            val d2 = state.dice[1]
            val rem = state.remainingDice.toMutableList()
            val d1Used = !rem.remove(d1)
            val d2Used = !rem.remove(d2)

            val rightSide = if (state.currentTurnColor == BackgammonEngine.WHITE) !isRotatedForBlack else isRotatedForBlack
            val diceBaseU = if (rightSide) 0.42f else -0.54f
            val dice2BaseU = if (rightSide) 0.62f else -0.34f

            draw3DTumblingDie(
                cam = cam,
                theme = theme,
                value = d1,
                centerU = diceBaseU,
                centerV = -0.02f,
                animProgress = diceAnimProgress,
                seedOffset = (state.turnRollNonce * 17 + 3).toFloat(),
                isUsed = d1Used
            )
            draw3DTumblingDie(
                cam = cam,
                theme = theme,
                value = d2,
                centerU = dice2BaseU,
                centerV = 0.05f,
                animProgress = diceAnimProgress,
                seedOffset = (state.turnRollNonce * 29 + 11).toFloat(),
                isUsed = d2Used
            )
        }
    }
}

private fun DrawScope.drawQuad3D(
    cam: BackgammonCamera3D,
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
        moveTo(o1.x, o1.y)
        lineTo(o2.x, o2.y)
        lineTo(o3.x, o3.y)
        lineTo(o4.x, o4.y)
        close()
    }
    if (brush != null) drawPath(path, brush = brush)
    else if (color != null) drawPath(path, color = color)
}

private fun DrawScope.drawCabinetFrame(
    cam: BackgammonCamera3D,
    theme: BackgammonBoardTheme,
    wallTop: Float
) {
    val frameBrush = Brush.linearGradient(listOf(theme.frameTopBevel, theme.frameOuter))
    // Top rail
    drawQuad3D(
        cam,
        Triple(-1.08f, -1.06f, wallTop),
        Triple(1.08f, -1.06f, wallTop),
        Triple(1.08f, -0.90f, wallTop),
        Triple(-1.08f, -0.90f, wallTop),
        brush = frameBrush
    )
    // Bottom rail
    drawQuad3D(
        cam,
        Triple(-1.08f, 0.90f, wallTop),
        Triple(1.08f, 0.90f, wallTop),
        Triple(1.08f, 1.06f, wallTop),
        Triple(-1.08f, 1.06f, wallTop),
        brush = frameBrush
    )
    // Left rail
    drawQuad3D(
        cam,
        Triple(-1.08f, -0.90f, wallTop),
        Triple(-0.885f, -0.90f, wallTop),
        Triple(-0.885f, 0.90f, wallTop),
        Triple(-1.08f, 0.90f, wallTop),
        brush = frameBrush
    )
    // Right outer rail (with space inside for Bear-off tray)
    drawQuad3D(
        cam,
        Triple(0.885f, -0.90f, wallTop),
        Triple(1.08f, -0.90f, wallTop),
        Triple(1.08f, 0.90f, wallTop),
        Triple(0.885f, 0.90f, wallTop),
        brush = frameBrush
    )

    // Inner recessed wood walls visible from perspective camera
    drawQuad3D(
        cam,
        Triple(-0.885f, -0.90f, wallTop),
        Triple(0.885f, -0.90f, wallTop),
        Triple(0.885f, -0.90f, 0f),
        Triple(-0.885f, -0.90f, 0f),
        color = theme.frameInnerWall
    )
    drawQuad3D(
        cam,
        Triple(-0.885f, -0.90f, wallTop),
        Triple(-0.885f, 0.90f, wallTop),
        Triple(-0.885f, 0.90f, 0f),
        Triple(-0.885f, -0.90f, 0f),
        color = theme.frameInnerWall.copy(alpha = 0.92f)
    )
    drawQuad3D(
        cam,
        Triple(0.885f, -0.90f, wallTop),
        Triple(0.885f, 0.90f, wallTop),
        Triple(0.885f, 0.90f, 0f),
        Triple(0.885f, -0.90f, 0f),
        color = theme.frameInnerWall.copy(alpha = 0.85f)
    )

    // Gold Khatam inlay pinstripe around outer frame
    val c1 = cam.project(-1.045f, -1.025f, wallTop + 0.002f)
    val c2 = cam.project(1.045f, -1.025f, wallTop + 0.002f)
    val c3 = cam.project(1.045f, 1.025f, wallTop + 0.002f)
    val c4 = cam.project(-1.045f, 1.025f, wallTop + 0.002f)
    val trimPath = Path().apply {
        moveTo(c1.x, c1.y)
        lineTo(c2.x, c2.y)
        lineTo(c3.x, c3.y)
        lineTo(c4.x, c4.y)
        close()
    }
    drawPath(trimPath, color = theme.frameAccentTrim.copy(alpha = 0.45f), style = Stroke(width = 1.6f))
}

private fun DrawScope.drawCenterBar(
    cam: BackgammonCamera3D,
    theme: BackgammonBoardTheme,
    wallTop: Float,
    isSelected: Boolean
) {
    // Bar vertical bevel walls
    drawQuad3D(
        cam,
        Triple(-0.078f, -0.90f, wallTop),
        Triple(-0.078f, 0.90f, wallTop),
        Triple(-0.078f, 0.90f, 0f),
        Triple(-0.078f, -0.90f, 0f),
        color = theme.frameInnerWall
    )
    drawQuad3D(
        cam,
        Triple(0.078f, -0.90f, wallTop),
        Triple(0.078f, 0.90f, wallTop),
        Triple(0.078f, 0.90f, 0f),
        Triple(0.078f, -0.90f, 0f),
        color = theme.frameInnerWall
    )

    // Bar top surface
    drawQuad3D(
        cam,
        Triple(-0.078f, -0.93f, wallTop),
        Triple(0.078f, -0.93f, wallTop),
        Triple(0.078f, 0.93f, wallTop),
        Triple(-0.078f, 0.93f, wallTop),
        brush = Brush.horizontalGradient(
            listOf(theme.frameTopBevel, theme.frameOuter, theme.frameTopBevel)
        )
    )
    if (isSelected) {
        drawQuad3D(
            cam,
            Triple(-0.078f, -0.93f, wallTop + 0.002f),
            Triple(0.078f, -0.93f, wallTop + 0.002f),
            Triple(0.078f, 0.93f, wallTop + 0.002f),
            Triple(-0.078f, 0.93f, wallTop + 0.002f),
            color = Color(0xFFFFD54F).copy(alpha = 0.25f)
        )
    }

    // Center fold seam line
    val seamTop = cam.project(0f, -0.95f, wallTop + 0.002f)
    val seamBot = cam.project(0f, 0.95f, wallTop + 0.002f)
    drawLine(Color.Black.copy(alpha = 0.5f), seamTop, seamBot, strokeWidth = 1.6f)

    // Brass hinges
    listOf(-0.56f, 0.56f).forEach { hv ->
        drawQuad3D(
            cam,
            Triple(-0.036f, hv - 0.065f, wallTop + 0.004f),
            Triple(0.036f, hv - 0.065f, wallTop + 0.004f),
            Triple(0.036f, hv + 0.065f, wallTop + 0.004f),
            Triple(-0.036f, hv + 0.065f, wallTop + 0.004f),
            brush = Brush.horizontalGradient(listOf(theme.brassShadow, theme.brassHighlight, theme.brassShadow))
        )
    }
}

private fun DrawScope.drawBearOffTray(
    cam: BackgammonCamera3D,
    theme: BackgammonBoardTheme,
    topSection: Boolean,
    count: Int,
    isWhiteCheckers: Boolean,
    isLegalTarget: Boolean,
    textMeasurer: TextMeasurer
) {
    val vStart = if (topSection) -0.86f else 0.06f
    val vEnd = if (topSection) -0.06f else 0.86f
    val pocketFloor = 0.025f

    // Recessed wooden slot pocket
    drawQuad3D(
        cam,
        Triple(0.905f, vStart, pocketFloor),
        Triple(1.045f, vStart, pocketFloor),
        Triple(1.045f, vEnd, pocketFloor),
        Triple(0.905f, vEnd, pocketFloor),
        color = Color.Black.copy(alpha = 0.42f)
    )
    if (isLegalTarget) {
        drawQuad3D(
            cam,
            Triple(0.905f, vStart, pocketFloor + 0.004f),
            Triple(1.045f, vStart, pocketFloor + 0.004f),
            Triple(1.045f, vEnd, pocketFloor + 0.004f),
            Triple(0.905f, vEnd, pocketFloor + 0.004f),
            color = Color(0xFF10B981).copy(alpha = 0.42f)
        )
    }

    // Edge-on stacked 3D checkers inside tray
    val clamped = count.coerceIn(0, 15)
    val slotPitch = (vEnd - vStart - 0.10f) / 15f
    val cTop = if (isWhiteCheckers) theme.whiteCheckerTop else theme.blackCheckerTop
    val cRim = if (isWhiteCheckers) theme.whiteCheckerRim else theme.blackCheckerRim
    for (i in 0 until clamped) {
        val cv = if (topSection) vStart + 0.05f + i * slotPitch else vEnd - 0.05f - i * slotPitch
        drawQuad3D(
            cam,
            Triple(0.92f, cv - slotPitch * 0.34f, 0.072f),
            Triple(1.03f, cv - slotPitch * 0.34f, 0.072f),
            Triple(1.03f, cv + slotPitch * 0.34f, 0.072f),
            Triple(0.92f, cv + slotPitch * 0.34f, 0.072f),
            brush = Brush.horizontalGradient(listOf(cRim, cTop, cRim))
        )
    }

    if (clamped > 0 || isLegalTarget) {
        val labelPos = cam.project(0.975f, (vStart + vEnd) * 0.5f, 0.088f)
        val badgeText = if (isLegalTarget && clamped == 0) "خروج" else "$clamped"
        val layout = textMeasurer.measure(
            text = badgeText,
            style = TextStyle(
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold
            )
        )
        drawRoundRect(
            color = if (isLegalTarget) Color(0xFF059669) else Color.Black.copy(alpha = 0.72f),
            topLeft = Offset(labelPos.x - layout.size.width * 0.5f - 6f, labelPos.y - layout.size.height * 0.5f - 2f),
            size = Size(layout.size.width + 12f, layout.size.height + 4f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f)
        )
        drawText(
            textLayoutResult = layout,
            topLeft = Offset(labelPos.x - layout.size.width * 0.5f, labelPos.y - layout.size.height * 0.5f)
        )
    }
}

private fun DrawScope.drawBarCheckers(
    cam: BackgammonCamera3D,
    theme: BackgammonBoardTheme,
    whiteBar: Int,
    blackBar: Int,
    isRotatedForBlack: Boolean,
    selectedPoint: Int?,
    currentTurnColor: Int,
    textMeasurer: TextMeasurer
) {
    val whiteAtBottom = !isRotatedForBlack
    if (whiteBar > 0) {
        val signV = if (whiteAtBottom) 1f else -1f
        for (i in 0 until whiteBar.coerceAtMost(5)) {
            val v = signV * (0.20f + i * 0.11f)
            val isTop = i == whiteBar.coerceAtMost(5) - 1
            draw3DChecker(
                cam = cam,
                theme = theme,
                u = 0f,
                v = v,
                h = 0.09f + (if (selectedPoint == BackgammonEngine.POINT_BAR && currentTurnColor == BackgammonEngine.WHITE && isTop) 0.05f else 0f),
                isWhite = true,
                isSelected = selectedPoint == BackgammonEngine.POINT_BAR && currentTurnColor == BackgammonEngine.WHITE && isTop,
                isPlayableGlow = currentTurnColor == BackgammonEngine.WHITE && isTop && selectedPoint == null,
                stackLabel = if (whiteBar > 5 && isTop) whiteBar.toString() else null,
                textMeasurer = textMeasurer
            )
        }
    }
    if (blackBar > 0) {
        val signV = if (whiteAtBottom) -1f else 1f
        for (i in 0 until blackBar.coerceAtMost(5)) {
            val v = signV * (0.20f + i * 0.11f)
            val isTop = i == blackBar.coerceAtMost(5) - 1
            draw3DChecker(
                cam = cam,
                theme = theme,
                u = 0f,
                v = v,
                h = 0.09f + (if (selectedPoint == BackgammonEngine.POINT_BAR && currentTurnColor == BackgammonEngine.BLACK && isTop) 0.05f else 0f),
                isWhite = false,
                isSelected = selectedPoint == BackgammonEngine.POINT_BAR && currentTurnColor == BackgammonEngine.BLACK && isTop,
                isPlayableGlow = currentTurnColor == BackgammonEngine.BLACK && isTop && selectedPoint == null,
                stackLabel = if (blackBar > 5 && isTop) blackBar.toString() else null,
                textMeasurer = textMeasurer
            )
        }
    }
}

private fun DrawScope.draw3DChecker(
    cam: BackgammonCamera3D,
    theme: BackgammonBoardTheme,
    u: Float,
    v: Float,
    h: Float,
    isWhite: Boolean,
    isSelected: Boolean,
    isPlayableGlow: Boolean,
    stackLabel: String?,
    textMeasurer: TextMeasurer
) {
    val radU = 0.054f
    val radV = radU * (cam.scaleX / cam.scaleY.coerceAtLeast(1f))
    val thickness = 0.040f
    val topCenter = cam.project(u, v, h + thickness)
    val botCenter = cam.project(u, v, h)
    val edgeRight = cam.project(u + radU, v, h + thickness)
    val edgeTop = cam.project(u, v - radV, h + thickness)
    val rx = abs(edgeRight.x - topCenter.x).coerceAtLeast(8f)
    val ry = abs(topCenter.y - edgeTop.y).coerceAtLeast(5f)

    // 1. Soft drop shadow projected slightly toward lower-right
    val shadowCenter = cam.project(u + 0.018f + h * 0.14f, v + 0.018f + h * 0.14f, 0.002f)
    drawOval(
        color = Color.Black.copy(alpha = (0.34f - h * 0.45f).coerceIn(0.10f, 0.34f)),
        topLeft = Offset(shadowCenter.x - rx * 1.06f, shadowCenter.y - ry * 1.06f),
        size = Size(rx * 2.12f, ry * 2.12f)
    )

    val topCol = if (isWhite) theme.whiteCheckerTop else theme.blackCheckerTop
    val rimCol = if (isWhite) theme.whiteCheckerRim else theme.blackCheckerRim

    // 2. Cylindrical extruded 3D side wall (slices from bottom to top for clean rounded cylinder silhouette)
    val sideHeight = (botCenter.y - topCenter.y).coerceAtLeast(2f)
    val sideBrush = Brush.horizontalGradient(
        colors = listOf(
            rimCol.copy(alpha = 0.85f),
            topCol.copy(alpha = if (isWhite) 0.86f else 0.45f),
            rimCol,
            Color.Black.copy(alpha = if (isWhite) 0.25f else 0.72f)
        ),
        startX = botCenter.x - rx,
        endX = botCenter.x + rx
    )
    drawOval(
        brush = sideBrush,
        topLeft = Offset(botCenter.x - rx, botCenter.y - ry),
        size = Size(rx * 2f, ry * 2f)
    )
    drawRect(
        brush = sideBrush,
        topLeft = Offset(topCenter.x - rx, topCenter.y),
        size = Size(rx * 2f, sideHeight)
    )

    // 3. Top face with lathe concentric ring & studio specular highlight
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(topCol, rimCol),
            center = Offset(topCenter.x - rx * 0.28f, topCenter.y - ry * 0.28f),
            radius = rx * 1.3f
        ),
        topLeft = Offset(topCenter.x - rx, topCenter.y - ry),
        size = Size(rx * 2f, ry * 2f)
    )
    // Lathe groove inner circle
    drawOval(
        color = if (isWhite) rimCol.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.16f),
        topLeft = Offset(topCenter.x - rx * 0.68f, topCenter.y - ry * 0.68f),
        size = Size(rx * 1.36f, ry * 1.36f),
        style = Stroke(width = 1.3f)
    )
    drawOval(
        color = if (isWhite) Color.White.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.22f),
        topLeft = Offset(topCenter.x - rx, topCenter.y - ry),
        size = Size(rx * 2f, ry * 2f),
        style = Stroke(width = 1.2f)
    )

    if (isSelected) {
        drawOval(
            color = Color(0xFFFFD54F),
            topLeft = Offset(topCenter.x - rx * 1.14f, topCenter.y - ry * 1.14f),
            size = Size(rx * 2.28f, ry * 2.28f),
            style = Stroke(width = 3.0f)
        )
    } else if (isPlayableGlow) {
        drawOval(
            color = Color(0xFF38BDF8).copy(alpha = 0.70f),
            topLeft = Offset(topCenter.x - rx * 1.07f, topCenter.y - ry * 1.07f),
            size = Size(rx * 2.14f, ry * 2.14f),
            style = Stroke(width = 1.8f)
        )
    }

    if (stackLabel != null) {
        val layout = textMeasurer.measure(
            text = stackLabel,
            style = TextStyle(
                color = if (isWhite) Color(0xFF2B1C11) else Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold
            )
        )
        drawText(
            textLayoutResult = layout,
            topLeft = Offset(topCenter.x - layout.size.width * 0.5f, topCenter.y - layout.size.height * 0.5f)
        )
    }
}

/**
 * Renders a genuine 3D tumbling cube die with backface-culled faces, directional wood/ivory shading,
 * and 3D-transformed pips that always land upright showing [value] (1..6) on the top face!
 */
private fun DrawScope.draw3DTumblingDie(
    cam: BackgammonCamera3D,
    theme: BackgammonBoardTheme,
    value: Int,
    centerU: Float,
    centerV: Float,
    animProgress: Float,
    seedOffset: Float,
    isUsed: Boolean
) {
    val t = animProgress.coerceIn(0f, 1f)
    // Multi-bounce vertical arc during roll
    val bounceHeight = when {
        t >= 0.995f -> 0f
        t < 0.55f -> {
            val u = t / 0.55f
            0.34f * 4f * u * (1f - u)
        }
        t < 0.85f -> {
            val u = (t - 0.55f) / 0.30f
            0.12f * 4f * u * (1f - u)
        }
        else -> {
            val u = (t - 0.85f) / 0.15f
            0.04f * 4f * u * (1f - u)
        }
    }

    // Angles converge cleanly to 0 mod 2pi so the top face (+Z local) shows [value]
    val decay = (1f - t) * (1f - t)
    val rx = decay * (2f * PI.toFloat() * 1.5f + sin(seedOffset) * 1.1f)
    val ry = decay * (2f * PI.toFloat() * 2.0f + cos(seedOffset) * 1.2f)
    val finalYaw = ((seedOffset * 13f) % 0.45f) - 0.22f
    val rz = finalYaw + decay * (2f * PI.toFloat() * 1.2f)

    val halfSize = 0.056f
    val halfSizeV = halfSize * (cam.scaleX / cam.scaleY.coerceAtLeast(1f))
    val baseH = halfSize + bounceHeight + 0.008f

    // Cast shadow on board
    val shadowO = cam.project(centerU + 0.02f + bounceHeight * 0.2f, centerV + 0.02f + bounceHeight * 0.2f, 0.004f)
    val sc = cam.perspectiveScale(centerV)
    val shadowRad = halfSize * cam.scaleX * sc * (1.25f + bounceHeight)
    drawOval(
        color = Color.Black.copy(alpha = (0.38f - bounceHeight * 0.5f).coerceIn(0.10f, 0.38f)),
        topLeft = Offset(shadowO.x - shadowRad, shadowO.y - shadowRad * 0.72f),
        size = Size(shadowRad * 2f, shadowRad * 1.44f)
    )

    data class Vec3(val x: Float, val y: Float, val z: Float)

    fun rotate(v: Vec3): Vec3 {
        // Rotate X
        val y1 = v.y * cos(rx) - v.z * sin(rx)
        val z1 = v.y * sin(rx) + v.z * cos(rx)
        // Rotate Y
        val x2 = v.x * cos(ry) + z1 * sin(ry)
        val z2 = -v.x * sin(ry) + z1 * cos(ry)
        // Rotate Z
        val x3 = x2 * cos(rz) - y1 * sin(rz)
        val y3 = x2 * sin(rz) + y1 * cos(rz)
        return Vec3(x3, y3, z2)
    }

    fun projectDiePoint(local: Vec3): Offset {
        val r = rotate(local)
        return cam.project(
            centerU + r.x * halfSize,
            centerV + r.y * halfSizeV,
            baseH + r.z * halfSize
        )
    }

    // Face definitions: (normal, uAxis, vAxis, pipCount) -> Top(+Z) always carries [value]!
    val opposite = 7 - value
    val sideA = if (value == 1 || value == 6) 2 else 1
    val sideB = 7 - sideA
    val sideC = if (value == 3 || value == 4) 5 else 3
    val sideD = 7 - sideC

    data class DieFace(val normal: Vec3, val uAxis: Vec3, val vAxis: Vec3, val pips: Int)
    val faces = listOf(
        DieFace(Vec3(0f, 0f, 1f), Vec3(1f, 0f, 0f), Vec3(0f, 1f, 0f), value),
        DieFace(Vec3(0f, 0f, -1f), Vec3(1f, 0f, 0f), Vec3(0f, -1f, 0f), opposite),
        DieFace(Vec3(0f, 1f, 0f), Vec3(1f, 0f, 0f), Vec3(0f, 0f, -1f), sideA),
        DieFace(Vec3(0f, -1f, 0f), Vec3(1f, 0f, 0f), Vec3(0f, 0f, 1f), sideB),
        DieFace(Vec3(1f, 0f, 0f), Vec3(0f, 1f, 0f), Vec3(0f, 0f, 1f), sideC),
        DieFace(Vec3(-1f, 0f, 0f), Vec3(0f, -1f, 0f), Vec3(0f, 0f, 1f), sideD)
    )

    // Camera view direction in board coordinates (~ (0, sinA, cosA) -> viewer is at +v/bottom, +h/above)
    val viewVec = Vec3(0f, cam.sinA, cam.cosA)
    val lightVec = Vec3(-0.38f, -0.35f, 0.85f)

    val visibleFaces = faces.mapNotNull { face ->
        val nRot = rotate(face.normal)
        val facing = nRot.x * viewVec.x + nRot.y * viewVec.y + nRot.z * viewVec.z
        if (facing <= 0.01f) return@mapNotNull null
        val cRot = rotate(face.normal)
        val depth = cRot.z - cRot.y * 0.4f
        Triple(face, nRot, depth)
    }.sortedBy { it.third }

    val dieAlpha = if (isUsed) 0.42f else 1f

    for ((face, nRot, _) in visibleFaces) {
        val c0 = projectDiePoint(Vec3(face.normal.x - face.uAxis.x - face.vAxis.x, face.normal.y - face.uAxis.y - face.vAxis.y, face.normal.z - face.uAxis.z - face.vAxis.z))
        val c1 = projectDiePoint(Vec3(face.normal.x + face.uAxis.x - face.vAxis.x, face.normal.y + face.uAxis.y - face.vAxis.y, face.normal.z + face.uAxis.z - face.vAxis.z))
        val c2 = projectDiePoint(Vec3(face.normal.x + face.uAxis.x + face.vAxis.x, face.normal.y + face.uAxis.y + face.vAxis.y, face.normal.z + face.uAxis.z + face.vAxis.z))
        val c3 = projectDiePoint(Vec3(face.normal.x - face.uAxis.x + face.vAxis.x, face.normal.y - face.uAxis.y + face.vAxis.y, face.normal.z - face.uAxis.z + face.vAxis.z))

        val lit = (nRot.x * lightVec.x + nRot.y * lightVec.y + nRot.z * lightVec.z).coerceIn(-0.4f, 1f)
        val shadeT = ((lit + 0.4f) / 1.4f).coerceIn(0f, 1f)
        val faceColor = androidx.compose.ui.graphics.lerp(theme.diceBodyShade, theme.diceBodyLight, shadeT).copy(alpha = dieAlpha)

        val fPath = Path().apply {
            moveTo(c0.x, c0.y)
            lineTo(c1.x, c1.y)
            lineTo(c2.x, c2.y)
            lineTo(c3.x, c3.y)
            close()
        }
        drawPath(fPath, color = faceColor)
        drawPath(fPath, color = Color(0xFF4A3B2A).copy(alpha = 0.42f * dieAlpha), style = Stroke(width = 1.4f))

        // Draw authentic 3D-mapped pips on this face
        val pipOffsets = when (face.pips) {
            1 -> listOf(0f to 0f)
            2 -> listOf(-0.48f to -0.48f, 0.48f to 0.48f)
            3 -> listOf(-0.50f to -0.50f, 0f to 0f, 0.50f to 0.50f)
            4 -> listOf(-0.48f to -0.48f, 0.48f to -0.48f, -0.48f to 0.48f, 0.48f to 0.48f)
            5 -> listOf(-0.50f to -0.50f, 0.50f to -0.50f, 0f to 0f, -0.50f to 0.50f, 0.50f to 0.50f)
            else -> listOf(-0.48f to -0.54f, 0.48f to -0.54f, -0.48f to 0f, 0.48f to 0f, -0.48f to 0.54f, 0.48f to 0.54f)
        }
        val pipColor = if (face.pips == 1) Color(0xFFB91C1C).copy(alpha = dieAlpha) else theme.dicePipColor.copy(alpha = dieAlpha)
        val pipRadius = halfSize * cam.scaleX * sc * (if (face.pips == 1) 0.19f else 0.145f)
        for ((pu, pv) in pipOffsets) {
            val pipLocal = Vec3(
                face.normal.x * 1.01f + face.uAxis.x * pu + face.vAxis.x * pv,
                face.normal.y * 1.01f + face.uAxis.y * pu + face.vAxis.y * pv,
                face.normal.z * 1.01f + face.uAxis.z * pu + face.vAxis.z * pv
            )
            val pipCenter = projectDiePoint(pipLocal)
            drawCircle(pipColor, radius = pipRadius.coerceAtLeast(2.2f), center = pipCenter)
        }
    }
}
