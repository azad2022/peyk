package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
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
import com.example.games.BackgammonEngine
import com.example.games.BackgammonMoveStep
import com.example.games.BackgammonPhase
import com.example.games.BackgammonState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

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
        backdropTop = Color(0xFF120F16),
        backdropBottom = Color(0xFF21161A),
        frameOuter = Color(0xFF3E2213),
        frameTopBevel = Color(0xFF6B3E23),
        frameInnerWall = Color(0xFF241209),
        frameAccentTrim = Color(0xFFD8B342),
        bedLight = Color(0xFFDEC08D),
        bedDark = Color(0xFFC0985D),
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
        diceBodyShade = Color(0xFFD3C1A1),
        dicePipColor = Color(0xFF2B1810)
    ),
    CLASSIC_WALNUT(
        id = "walnut",
        titleFa = "گردوی اصیل",
        backdropTop = Color(0xFF0F1512),
        backdropBottom = Color(0xFF1A221D),
        frameOuter = Color(0xFF3A2010),
        frameTopBevel = Color(0xFF61391E),
        frameInnerWall = Color(0xFF231107),
        frameAccentTrim = Color(0xFFC89B54),
        bedLight = Color(0xFFD6B07B),
        bedDark = Color(0xFFB88B52),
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
        backdropTop = Color(0xFF080C13),
        backdropBottom = Color(0xFF101824),
        frameOuter = Color(0xFF1F1D24),
        frameTopBevel = Color(0xFF383440),
        frameInnerWall = Color(0xFF121016),
        frameAccentTrim = Color(0xFFE5B94C),
        bedLight = Color(0xFF2D353C),
        bedDark = Color(0xFF1E252B),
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
    val cy = height * 0.50f
    val pitchRad = pitchDeg * (PI.toFloat() / 180f)
    val sinA = sin(pitchRad)
    val cosA = cos(pitchRad)
    val camDist = 4.6f
    val focal = camDist
    val scaleX: Float
    val scaleY: Float

    init {
        val nearSpan = camDist - 1.15f * sinA
        val pNear = focal / max(nearSpan, 1.2f)
        val isPortrait = height > width * 1.12f
        val maxScaleX = (width * 0.485f) / (1.08f * pNear)
        val maxScaleY = (height * 0.445f) / (1.06f * max(cosA, 0.55f) * pNear)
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

private class BackgammonAssets3D(
    val whiteChecker: ImageBitmap,
    val blackChecker: ImageBitmap,
    val woodTex: ImageBitmap
)

@Composable
private fun rememberBackgammonAssets3D(): BackgammonAssets3D {
    val wBmp = ImageBitmap.imageResource(R.drawable.img_backgammon_checker_w)
    val bBmp = ImageBitmap.imageResource(R.drawable.img_backgammon_checker_b)
    val wood = ImageBitmap.imageResource(R.drawable.img_board_wood_tex)
    return remember {
        BackgammonAssets3D(wBmp, bBmp, wood)
    }
}

@Composable
fun Backgammon3DBoard(
    state: BackgammonState,
    theme: BackgammonBoardTheme,
    perspectiveColor: Int,
    selectedPoint: Int?,
    legalDestinations: Map<Int, List<BackgammonMoveStep>>,
    playableFromPoints: Set<Int>,
    interactiveEnabled: Boolean,
    pitchDeg: Float,
    diceAnimProgress: Float,
    moveAnimProgress: Float,
    animatingFromPoint: Int,
    animatingToPoint: Int,
    animatingCheckerColor: Int,
    diceHighlightPulse: Float,
    onPointTapped: (Int) -> Unit,
    onDiceTrayTapped: () -> Unit,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val assets = rememberBackgammonAssets3D()
    val isRotatedForBlack = perspectiveColor == BackgammonEngine.BLACK

    // Freshest state references inside pointerInput so taps never become stale or drop
    val latestState by rememberUpdatedState(state)
    val latestLegalDestinations by rememberUpdatedState(legalDestinations)
    val latestOnPointTapped by rememberUpdatedState(onPointTapped)
    val latestOnDiceTrayTapped by rememberUpdatedState(onDiceTrayTapped)

    fun displayPointFor(logicalPoint: Int): Int =
        if (isRotatedForBlack) 25 - logicalPoint else logicalPoint

    fun logicalPointFor(displayPoint: Int): Int =
        if (isRotatedForBlack) 25 - displayPoint else displayPoint

    fun pointCenterU(displayPoint: Int): Float {
        val colWidth = 0.775f / 6f
        return when (displayPoint) {
            in 1..6 -> {
                val idxFromLeft = 6 - displayPoint
                0.098f + (idxFromLeft + 0.5f) * colWidth
            }
            in 7..12 -> {
                val idxFromRight = displayPoint - 7
                -0.098f - (idxFromRight + 0.5f) * colWidth
            }
            in 13..18 -> {
                val idxFromLeft = displayPoint - 13
                -0.873f + (idxFromLeft + 0.5f) * colWidth
            }
            else -> {
                val idxFromLeft = displayPoint - 19
                0.098f + (idxFromLeft + 0.5f) * colWidth
            }
        }
    }

    fun isBottomDisplayPoint(displayPoint: Int): Boolean = displayPoint in 1..12

    fun checkerPositionUVH(
        logicalPoint: Int,
        indexInStack: Int,
        checkerColor: Int
    ): Triple<Float, Float, Float> {
        if (logicalPoint == BackgammonEngine.POINT_BAR) {
            val whiteAtBottom = !isRotatedForBlack
            val signV = if ((checkerColor == BackgammonEngine.WHITE && whiteAtBottom) ||
                (checkerColor == BackgammonEngine.BLACK && !whiteAtBottom)
            ) 1f else -1f
            val vPos = signV * (0.20f + (indexInStack % 4) * 0.11f)
            val hPos = 0.092f + (indexInStack / 4) * 0.042f
            return Triple(0f, vPos, hPos)
        }
        if (logicalPoint == BackgammonEngine.POINT_BEAR_OFF) {
            val isBottomTray = checkerColor == perspectiveColor
            val trayU = 0.962f
            val trayV = if (isBottomTray) 0.45f else -0.45f
            return Triple(trayU, trayV, 0.05f)
        }
        val disp = displayPointFor(logicalPoint)
        val u = pointCenterU(disp)
        val bottom = isBottomDisplayPoint(disp)
        val slotInTier = indexInStack % 5
        val tier = indexInStack / 5
        val stepV = 0.128f
        val v = if (bottom) 0.818f - slotInTier * stepV else -0.818f + slotInTier * stepV
        val h = 0.012f + tier * 0.042f
        return Triple(u, v, h)
    }

    /**
     * Exact 3D screen-space + ground picker so tall checker stacks, raised Bar checkers,
     * Bear-Off tray pockets, and dice taps all land reliably on first touch.
     */
    fun pickBackgammonTapTarget(
        offset: Offset,
        width: Float,
        height: Float,
        pitch: Float,
        curState: BackgammonState,
        legalDests: Map<Int, List<BackgammonMoveStep>>
    ): Int? {
        val cam = BackgammonCamera3D(width, height, pitch)
        val (u, v) = cam.unprojectGround(offset)

        // 1. In AWAITING_ROLL, tapping anywhere on the playing bed or dice rolls immediately
        if (curState.phase == BackgammonPhase.AWAITING_ROLL) {
            if (abs(u) <= 0.90f && abs(v) <= 0.92f) {
                return -999 // sentinel for dice tray roll
            }
            return null
        }

        // 2. Check Bear-off rail on right edge (supports both ground & elevated tray pockets)
        if ((u in 0.875f..1.14f && abs(v) <= 1.04f) ||
            legalDests.containsKey(BackgammonEngine.POINT_BEAR_OFF) && run {
                val isCurrentBottomTray = curState.currentTurnColor == perspectiveColor
                val trayCenter = cam.project(0.975f, if (isCurrentBottomTray) 0.46f else -0.46f, 0.05f)
                val trayRx = abs(cam.project(1.06f, 0.46f, 0.05f).x - trayCenter.x).coerceAtLeast(22f)
                val trayRy = abs(cam.project(0.975f, 0.06f, 0.05f).y - trayCenter.y).coerceAtLeast(48f)
                abs(offset.x - trayCenter.x) <= trayRx * 1.3f && abs(offset.y - trayCenter.y) <= trayRy * 1.15f
            }
        ) {
            return BackgammonEngine.POINT_BEAR_OFF
        }

        // 3. Check 3D Bar checkers (elevated above spine at h=0.09..0.15)
        val whiteAtBottom = !isRotatedForBlack
        val radU = 0.058f
        if (curState.whiteBar > 0 || curState.blackBar > 0) {
            val activeBarCount = BackgammonEngine.barCount(curState, curState.currentTurnColor)
            val checkBarCount = activeBarCount.coerceAtMost(5).coerceAtLeast(1)
            val signV = if ((curState.currentTurnColor == BackgammonEngine.WHITE && whiteAtBottom) ||
                (curState.currentTurnColor == BackgammonEngine.BLACK && !whiteAtBottom)
            ) 1f else -1f
            for (i in checkBarCount - 1 downTo 0) {
                val bv = signV * (0.20f + i * 0.11f)
                val bh = 0.09f
                val c = cam.project(0f, bv, bh + 0.04f)
                val rx = abs(cam.project(radU, bv, bh).x - c.x).coerceAtLeast(14f) * 1.35f
                if (abs(offset.x - c.x) <= rx && abs(offset.y - c.y) <= rx * 0.95f) {
                    return BackgammonEngine.POINT_BAR
                }
            }
        }
        if (abs(u) <= 0.092f && abs(v) <= 0.98f) {
            return BackgammonEngine.POINT_BAR
        }

        // 4. Front-to-back 3D Checker Stack hit-testing (topmost checker on front stacks checked first)
        val orderedPoints = (1..12).toList() + (13..24).toList()
        for (dispPoint in orderedPoints) {
            val logical = logicalPointFor(dispPoint)
            val count = abs(BackgammonEngine.pointCount(curState.points, logical))
            if (count <= 0) continue
            val pu = pointCenterU(dispPoint)
            val isBottom = isBottomDisplayPoint(dispPoint)
            val visibleCount = count.coerceAtMost(15)
            for (i in visibleCount - 1 downTo 0) {
                val slot = i % 5
                val tier = i / 5
                val pv = if (isBottom) 0.818f - slot * 0.128f else -0.818f + slot * 0.128f
                val ph = 0.012f + tier * 0.042f + 0.025f
                val center = cam.project(pu, pv, ph)
                val rx = abs(cam.project(pu + radU, pv, ph).x - center.x).coerceAtLeast(14f) * 1.25f
                if (abs(offset.x - center.x) <= rx && abs(offset.y - center.y) <= rx * 0.92f) {
                    return logical
                }
            }
        }

        // 5. Fallback to ground plane point column unprojection (points 1..24)
        if ((u in -0.885f..-0.078f || u in 0.078f..0.885f) && abs(v) <= 1.04f) {
            val colWidth = 0.775f / 6f
            val isBottom = v >= 0f
            val dispPoint = if (u > 0f) {
                val idx = ((u - 0.098f) / colWidth).toInt().coerceIn(0, 5)
                if (isBottom) 6 - idx else 19 + idx
            } else {
                val idxFromBar = ((-u - 0.098f) / colWidth).toInt().coerceIn(0, 5)
                if (isBottom) 7 + idxFromBar else 18 - idxFromBar
            }
            return logicalPointFor(dispPoint)
        }
        return null
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(interactiveEnabled, perspectiveColor, pitchDeg) {
                if (!interactiveEnabled) return@pointerInput
                detectTapGestures { offset ->
                    val target = pickBackgammonTapTarget(
                        offset = offset,
                        width = size.width.toFloat(),
                        height = size.height.toFloat(),
                        pitch = pitchDeg,
                        curState = latestState,
                        legalDests = latestLegalDestinations
                    ) ?: return@detectTapGestures
                    if (target == -999) {
                        latestOnDiceTrayTapped()
                    } else {
                        latestOnPointTapped(target)
                    }
                }
            }
    ) {
        val cam = BackgammonCamera3D(size.width, size.height, pitchDeg)

        // 1. Studio Spotlight Table Backdrop
        drawRect(
            brush = Brush.verticalGradient(listOf(theme.backdropTop, theme.backdropBottom))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(theme.frameAccentTrim.copy(alpha = 0.09f), Color.Transparent),
                center = Offset(size.width * 0.5f, size.height * 0.48f),
                radius = max(size.width, size.height) * 0.65f
            ),
            radius = max(size.width, size.height) * 0.65f,
            center = Offset(size.width * 0.5f, size.height * 0.48f)
        )

        // 2. Soft table drop shadow under wooden cabinet
        drawQuad3D(
            cam = cam,
            p1 = Triple(-1.15f, -1.05f, -0.155f),
            p2 = Triple(1.18f, -1.05f, -0.155f),
            p3 = Triple(1.22f, 1.18f, -0.155f),
            p4 = Triple(-1.18f, 1.18f, -0.155f),
            color = Color.Black.copy(alpha = 0.52f)
        )

        // 3. 3D Wooden Cabinet Extruded Front & Side Walls + Clasp
        val wallBottom = -0.14f
        val wallTop = 0.075f
        drawQuad3D(
            cam = cam,
            p1 = Triple(-1.08f, 1.06f, wallTop),
            p2 = Triple(1.08f, 1.06f, wallTop),
            p3 = Triple(1.08f, 1.06f, wallBottom),
            p4 = Triple(-1.08f, 1.06f, wallBottom),
            brush = Brush.verticalGradient(
                listOf(theme.frameOuter, Color.Black.copy(alpha = 0.62f))
            )
        )
        // Brass clasp latch
        drawQuad3D(
            cam = cam,
            p1 = Triple(-0.085f, 1.063f, 0.025f),
            p2 = Triple(0.085f, 1.063f, 0.025f),
            p3 = Triple(0.085f, 1.063f, -0.075f),
            p4 = Triple(-0.085f, 1.063f, -0.075f),
            brush = Brush.verticalGradient(listOf(theme.brassHighlight, theme.brassShadow))
        )

        // Outer Textured Frame & Persian Khatam Inlay Pinstripes
        drawCabinetFrame(cam, theme, assets, wallTop)

        // 4. Recessed Playing Bed (Left & Right Halves) with Wood Satin Grain
        val bedBrush = Brush.verticalGradient(listOf(theme.bedDark, theme.bedLight, theme.bedDark))
        drawBedWithWoodTexture(cam, assets, bedBrush, -0.885f, -0.078f, theme)
        drawBedWithWoodTexture(cam, assets, bedBrush, 0.078f, 0.885f, theme)

        // Recessed ambient occlusion shadow along inner cabinet edges
        drawQuad3D(
            cam = cam,
            p1 = Triple(-0.885f, -0.90f, 0.002f),
            p2 = Triple(-0.078f, -0.90f, 0.002f),
            p3 = Triple(-0.078f, -0.80f, 0.002f),
            p4 = Triple(-0.885f, -0.80f, 0.002f),
            brush = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.28f), Color.Transparent))
        )
        drawQuad3D(
            cam = cam,
            p1 = Triple(0.078f, -0.90f, 0.002f),
            p2 = Triple(0.885f, -0.90f, 0.002f),
            p3 = Triple(0.885f, -0.80f, 0.002f),
            p4 = Triple(0.078f, -0.80f, 0.002f),
            brush = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.28f), Color.Transparent))
        )

        // 5. Bear-Off Trays on Right Rail (correctly highlight top tray for Black & bottom tray for White in Local 2P!)
        val bearOffLegal = legalDestinations.containsKey(BackgammonEngine.POINT_BEAR_OFF)
        val topTrayIsWhite = isRotatedForBlack
        val currentTurnInTopTray = (state.currentTurnColor == BackgammonEngine.WHITE) == topTrayIsWhite
        drawBearOffTray(
            cam = cam,
            theme = theme,
            topSection = true,
            count = if (topTrayIsWhite) state.whiteBorneOff else state.blackBorneOff,
            isWhiteCheckers = topTrayIsWhite,
            isLegalTarget = bearOffLegal && currentTurnInTopTray,
            textMeasurer = textMeasurer
        )
        drawBearOffTray(
            cam = cam,
            theme = theme,
            topSection = false,
            count = if (topTrayIsWhite) state.blackBorneOff else state.whiteBorneOff,
            isWhiteCheckers = !topTrayIsWhite,
            isLegalTarget = bearOffLegal && !currentTurnInTopTray,
            textMeasurer = textMeasurer
        )

        // 6. 24 Inlaid Points (Triangles) + Wood/Lacquer Marquetry Sheen + Target Beacons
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
                    colors = if (isBottom) listOf(lerp(fillColor, Color.Black, 0.14f), fillColor)
                    else listOf(fillColor, lerp(fillColor, Color.Black, 0.14f)),
                    startY = min(pLeft.y, pTip.y),
                    endY = max(pLeft.y, pTip.y)
                )
            )
            // Subtle inner marquetry inlay border
            drawPath(
                path = triPath,
                color = rimColor.copy(alpha = 0.65f),
                style = Stroke(width = 1.6f)
            )

            // Legal move beacon or selected point highlight
            val isSelected = selectedPoint == logical
            val destSteps = legalDestinations[logical]
            if (isSelected) {
                drawPath(
                    path = triPath,
                    color = Color(0xFFFFD54F).copy(alpha = 0.30f)
                )
            } else if (destSteps != null) {
                val isCapture = destSteps.lastOrNull()?.isHit == true
                val beaconColor = if (isCapture) Color(0xFFFF5252) else Color(0xFF10B981)
                drawPath(
                    path = triPath,
                    color = beaconColor.copy(alpha = 0.25f)
                )
                val beaconCenter = cam.project(centerU, if (isBottom) 0.23f else -0.23f, 0.015f)
                val scale = cam.perspectiveScale(if (isBottom) 0.23f else -0.23f)
                val r = 13f * scale * (0.9f + 0.1f * diceHighlightPulse)
                drawCircle(beaconColor.copy(alpha = 0.35f), radius = r * 1.45f, center = beaconCenter)
                drawCircle(beaconColor, radius = r * 0.72f, center = beaconCenter)
                drawCircle(Color.White.copy(alpha = 0.88f), radius = r * 0.28f, center = beaconCenter)
            }
        }

        // 7. Center Raised 3D Bar & Brass Hinges
        drawCenterBar(
            cam = cam,
            theme = theme,
            assets = assets,
            wallTop = wallTop,
            isSelected = selectedPoint == BackgammonEngine.POINT_BAR
        )

        // 8. Roll Tap Prompt ring when awaiting dice roll
        if (state.phase == BackgammonPhase.AWAITING_ROLL && interactiveEnabled) {
            val rollPromptPos = cam.project(0.48f, 0f, 0.01f)
            val rollBadgeW = size.width * 0.22f
            drawCircle(
                color = theme.frameAccentTrim.copy(alpha = 0.18f + 0.14f * diceHighlightPulse),
                radius = rollBadgeW * 0.44f,
                center = rollPromptPos
            )
            drawCircle(
                color = theme.frameAccentTrim.copy(alpha = 0.60f),
                radius = rollBadgeW * 0.44f,
                center = rollPromptPos,
                style = Stroke(width = 2.4f)
            )
        }

        // 9. Determine animating checker exclusion so target doesn't double-render mid-flight
        val isFlightActive = moveAnimProgress < 0.999f &&
            animatingFromPoint >= 0 &&
            animatingToPoint >= 0 &&
            animatingCheckerColor != 0

        // Painter's order from back (points 13..24) to front (points 1..12)
        val canHighlightPlayable = interactiveEnabled &&
            selectedPoint == null &&
            state.phase == BackgammonPhase.MOVING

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
            val isPointPlayable = canHighlightPlayable && isCurrentTurnOwned && playableFromPoints.contains(logical)

            for (i in 0 until count) {
                val slot = i % 5
                val tier = i / 5
                val v = if (isBottom) 0.818f - slot * stepV else -0.818f + slot * stepV
                val topLift = if (canSelectThisPoint && i == count - 1) 0.055f else 0f
                val h = 0.012f + tier * 0.042f + topLift
                val isTopSelected = canSelectThisPoint && i == count - 1
                drawBlender3DChecker(
                    cam = cam,
                    assets = assets,
                    u = u,
                    v = v,
                    h = h,
                    isWhite = isWhite,
                    isSelected = isTopSelected,
                    isPlayableGlow = !isTopSelected && isPointPlayable && i == count - 1,
                    stackLabel = if (count > 5 && i == count - 1) count.toString() else null,
                    textMeasurer = textMeasurer
                )
            }
        }

        // Back row first (points 13..24)
        for (dp in 13..24) drawStackOnPoint(dp)

        // Bar checkers
        drawBarCheckers(
            cam = cam,
            assets = assets,
            whiteBar = if (isFlightActive && animatingToPoint == BackgammonEngine.POINT_BAR && animatingCheckerColor == BackgammonEngine.WHITE) {
                (state.whiteBar - 1).coerceAtLeast(0)
            } else state.whiteBar,
            blackBar = if (isFlightActive && animatingToPoint == BackgammonEngine.POINT_BAR && animatingCheckerColor == BackgammonEngine.BLACK) {
                (state.blackBar - 1).coerceAtLeast(0)
            } else state.blackBar,
            isRotatedForBlack = isRotatedForBlack,
            selectedPoint = selectedPoint,
            currentTurnColor = state.currentTurnColor,
            isBarPlayable = canHighlightPlayable && playableFromPoints.contains(BackgammonEngine.POINT_BAR),
            textMeasurer = textMeasurer
        )

        // Front row (points 1..12)
        for (dp in 1..12) drawStackOnPoint(dp)

        // 10. In-flight animating 3D checker arc
        if (isFlightActive) {
            val fromCount = when (animatingFromPoint) {
                BackgammonEngine.POINT_BAR -> 0
                else -> BackgammonEngine.playerCheckersOn(state.points, animatingFromPoint, animatingCheckerColor)
            }
            val toCount = when (animatingToPoint) {
                BackgammonEngine.POINT_BAR, BackgammonEngine.POINT_BEAR_OFF -> 0
                else -> (BackgammonEngine.playerCheckersOn(state.points, animatingToPoint, animatingCheckerColor) - 1).coerceAtLeast(0)
            }
            val (u0, v0, h0) = checkerPositionUVH(animatingFromPoint, fromCount, animatingCheckerColor)
            val (u1, v1, h1) = checkerPositionUVH(animatingToPoint, toCount, animatingCheckerColor)

            val t = moveAnimProgress.coerceIn(0f, 1f)
            val ease = 1f - (1f - t) * (1f - t) * (1f - t)
            val arcLift = 4f * 0.24f * t * (1f - t)

            drawBlender3DChecker(
                cam = cam,
                assets = assets,
                u = u0 + (u1 - u0) * ease,
                v = v0 + (v1 - v0) * ease,
                h = h0 + (h1 - h0) * ease + arcLift,
                isWhite = animatingCheckerColor == BackgammonEngine.WHITE,
                isSelected = true,
                isPlayableGlow = false,
                stackLabel = null,
                textMeasurer = textMeasurer
            )
        }

        // 11. True 3D Beveled Tumbling Dice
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

private fun DrawScope.drawBedWithWoodTexture(
    cam: BackgammonCamera3D,
    assets: BackgammonAssets3D,
    bedBrush: Brush,
    uStart: Float,
    uEnd: Float,
    theme: BackgammonBoardTheme
) {
    val tl = cam.project(uStart, -0.90f, 0f)
    val tr = cam.project(uEnd, -0.90f, 0f)
    val br = cam.project(uEnd, 0.90f, 0f)
    val bl = cam.project(uStart, 0.90f, 0f)
    val path = Path().apply {
        moveTo(tl.x, tl.y); lineTo(tr.x, tr.y); lineTo(br.x, br.y); lineTo(bl.x, bl.y); close()
    }
    drawPath(path, brush = bedBrush)
    clipPath(path) {
        val minX = min(tl.x, bl.x).roundToInt()
        val minY = min(tl.y, tr.y).roundToInt()
        val maxX = max(tr.x, br.x).roundToInt()
        val maxY = max(bl.y, br.y).roundToInt()
        drawImage(
            image = assets.woodTex,
            dstOffset = IntOffset(minX, minY),
            dstSize = IntSize((maxX - minX).coerceAtLeast(1), (maxY - minY).coerceAtLeast(1)),
            alpha = if (theme == BackgammonBoardTheme.ROYAL_EBONY) 0.18f else 0.28f
        )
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
    assets: BackgammonAssets3D,
    wallTop: Float
) {
    val frameBrush = Brush.linearGradient(listOf(theme.frameTopBevel, theme.frameOuter))
    // Outer top/bottom/left/right rail paths with wood grain tint
    val rails = listOf(
        listOf(Triple(-1.08f, -1.06f, wallTop), Triple(1.08f, -1.06f, wallTop), Triple(1.08f, -0.90f, wallTop), Triple(-1.08f, -0.90f, wallTop)),
        listOf(Triple(-1.08f, 0.90f, wallTop), Triple(1.08f, 0.90f, wallTop), Triple(1.08f, 1.06f, wallTop), Triple(-1.08f, 1.06f, wallTop)),
        listOf(Triple(-1.08f, -0.90f, wallTop), Triple(-0.885f, -0.90f, wallTop), Triple(-0.885f, 0.90f, wallTop), Triple(-1.08f, 0.90f, wallTop)),
        listOf(Triple(0.885f, -0.90f, wallTop), Triple(1.08f, -0.90f, wallTop), Triple(1.08f, 0.90f, wallTop), Triple(0.885f, 0.90f, wallTop))
    )
    for (r in rails) {
        val o0 = cam.project(r[0].first, r[0].second, r[0].third)
        val o1 = cam.project(r[1].first, r[1].second, r[1].third)
        val o2 = cam.project(r[2].first, r[2].second, r[2].third)
        val o3 = cam.project(r[3].first, r[3].second, r[3].third)
        val rp = Path().apply {
            moveTo(o0.x, o0.y); lineTo(o1.x, o1.y); lineTo(o2.x, o2.y); lineTo(o3.x, o3.y); close()
        }
        drawPath(rp, brush = frameBrush)
        clipPath(rp) {
            val minX = min(o0.x, o3.x).roundToInt()
            val minY = min(o0.y, o1.y).roundToInt()
            val maxX = max(o1.x, o2.x).roundToInt()
            val maxY = max(o3.y, o2.y).roundToInt()
            drawImage(
                image = assets.woodTex,
                dstOffset = IntOffset(minX, minY),
                dstSize = IntSize((maxX - minX).coerceAtLeast(1), (maxY - minY).coerceAtLeast(1)),
                alpha = 0.28f,
                colorFilter = ColorFilter.tint(theme.frameOuter, BlendMode.Overlay)
            )
        }
    }

    // Inner recessed wood walls visible from 3D perspective camera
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

    // Gold Khatam inlay pinstripe + corner diamonds
    val c1 = cam.project(-1.045f, -1.025f, wallTop + 0.002f)
    val c2 = cam.project(1.045f, -1.025f, wallTop + 0.002f)
    val c3 = cam.project(1.045f, 1.025f, wallTop + 0.002f)
    val c4 = cam.project(-1.045f, 1.025f, wallTop + 0.002f)
    val trimPath = Path().apply {
        moveTo(c1.x, c1.y); lineTo(c2.x, c2.y); lineTo(c3.x, c3.y); lineTo(c4.x, c4.y); close()
    }
    drawPath(trimPath, color = theme.frameAccentTrim.copy(alpha = 0.52f), style = Stroke(width = 1.8f))

    // Decorative Persian Khatam diamond inlay along horizontal top/bottom rails
    for (k in -8..8) {
        if (k == 0) continue
        val ku = k * 0.115f
        for (kv in listOf(-0.98f, 0.98f)) {
            val topD = cam.project(ku, kv - 0.025f, wallTop + 0.002f)
            val rD = cam.project(ku + 0.025f, kv, wallTop + 0.002f)
            val botD = cam.project(ku, kv + 0.025f, wallTop + 0.002f)
            val lD = cam.project(ku - 0.025f, kv, wallTop + 0.002f)
            val dPath = Path().apply {
                moveTo(topD.x, topD.y); lineTo(rD.x, rD.y); lineTo(botD.x, botD.y); lineTo(lD.x, lD.y); close()
            }
            drawPath(dPath, color = theme.frameAccentTrim.copy(alpha = 0.34f))
        }
    }
}

private fun DrawScope.drawCenterBar(
    cam: BackgammonCamera3D,
    theme: BackgammonBoardTheme,
    assets: BackgammonAssets3D,
    wallTop: Float,
    isSelected: Boolean
) {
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

    val tl = cam.project(-0.078f, -0.93f, wallTop)
    val tr = cam.project(0.078f, -0.93f, wallTop)
    val br = cam.project(0.078f, 0.93f, wallTop)
    val bl = cam.project(-0.078f, 0.93f, wallTop)
    val barPath = Path().apply {
        moveTo(tl.x, tl.y); lineTo(tr.x, tr.y); lineTo(br.x, br.y); lineTo(bl.x, bl.y); close()
    }
    drawPath(
        barPath,
        brush = Brush.horizontalGradient(listOf(theme.frameTopBevel, theme.frameOuter, theme.frameTopBevel))
    )
    clipPath(barPath) {
        val minX = min(tl.x, bl.x).roundToInt()
        val minY = min(tl.y, tr.y).roundToInt()
        val maxX = max(tr.x, br.x).roundToInt()
        val maxY = max(bl.y, br.y).roundToInt()
        drawImage(
            image = assets.woodTex,
            dstOffset = IntOffset(minX, minY),
            dstSize = IntSize((maxX - minX).coerceAtLeast(1), (maxY - minY).coerceAtLeast(1)),
            alpha = 0.25f
        )
    }

    if (isSelected) {
        drawQuad3D(
            cam,
            Triple(-0.078f, -0.93f, wallTop + 0.002f),
            Triple(0.078f, -0.93f, wallTop + 0.002f),
            Triple(0.078f, 0.93f, wallTop + 0.002f),
            Triple(-0.078f, 0.93f, wallTop + 0.002f),
            color = Color(0xFFFFD54F).copy(alpha = 0.28f)
        )
    }

    val seamTop = cam.project(0f, -0.95f, wallTop + 0.002f)
    val seamBot = cam.project(0f, 0.95f, wallTop + 0.002f)
    drawLine(Color.Black.copy(alpha = 0.55f), seamTop, seamBot, strokeWidth = 1.6f)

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

    drawQuad3D(
        cam,
        Triple(0.905f, vStart, pocketFloor),
        Triple(1.045f, vStart, pocketFloor),
        Triple(1.045f, vEnd, pocketFloor),
        Triple(0.905f, vEnd, pocketFloor),
        color = Color.Black.copy(alpha = 0.45f)
    )
    if (isLegalTarget) {
        drawQuad3D(
            cam,
            Triple(0.905f, vStart, pocketFloor + 0.004f),
            Triple(1.045f, vStart, pocketFloor + 0.004f),
            Triple(1.045f, vEnd, pocketFloor + 0.004f),
            Triple(0.905f, vEnd, pocketFloor + 0.004f),
            color = Color(0xFF10B981).copy(alpha = 0.48f)
        )
    }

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
            color = if (isLegalTarget) Color(0xFF059669) else Color.Black.copy(alpha = 0.74f),
            topLeft = Offset(labelPos.x - layout.size.width * 0.5f - 6f, labelPos.y - layout.size.height * 0.5f - 2f),
            size = Size(layout.size.width + 12f, layout.size.height + 4f),
            cornerRadius = CornerRadius(10f, 10f)
        )
        drawText(
            textLayoutResult = layout,
            topLeft = Offset(labelPos.x - layout.size.width * 0.5f, labelPos.y - layout.size.height * 0.5f)
        )
    }
}

private fun DrawScope.drawBarCheckers(
    cam: BackgammonCamera3D,
    assets: BackgammonAssets3D,
    whiteBar: Int,
    blackBar: Int,
    isRotatedForBlack: Boolean,
    selectedPoint: Int?,
    currentTurnColor: Int,
    isBarPlayable: Boolean,
    textMeasurer: TextMeasurer
) {
    val whiteAtBottom = !isRotatedForBlack
    if (whiteBar > 0) {
        val signV = if (whiteAtBottom) 1f else -1f
        val visible = whiteBar.coerceAtMost(5)
        for (i in 0 until visible) {
            val v = signV * (0.20f + i * 0.11f)
            val isTop = i == visible - 1
            val isSel = selectedPoint == BackgammonEngine.POINT_BAR && currentTurnColor == BackgammonEngine.WHITE && isTop
            drawBlender3DChecker(
                cam = cam,
                assets = assets,
                u = 0f,
                v = v,
                h = 0.09f + (if (isSel) 0.05f else 0f),
                isWhite = true,
                isSelected = isSel,
                isPlayableGlow = !isSel && isBarPlayable && currentTurnColor == BackgammonEngine.WHITE && isTop,
                stackLabel = if (whiteBar > 5 && isTop) whiteBar.toString() else null,
                textMeasurer = textMeasurer
            )
        }
    }
    if (blackBar > 0) {
        val signV = if (whiteAtBottom) -1f else 1f
        val visible = blackBar.coerceAtMost(5)
        for (i in 0 until visible) {
            val v = signV * (0.20f + i * 0.11f)
            val isTop = i == visible - 1
            val isSel = selectedPoint == BackgammonEngine.POINT_BAR && currentTurnColor == BackgammonEngine.BLACK && isTop
            drawBlender3DChecker(
                cam = cam,
                assets = assets,
                u = 0f,
                v = v,
                h = 0.09f + (if (isSel) 0.05f else 0f),
                isWhite = false,
                isSelected = isSel,
                isPlayableGlow = !isSel && isBarPlayable && currentTurnColor == BackgammonEngine.BLACK && isTop,
                stackLabel = if (blackBar > 5 && isTop) blackBar.toString() else null,
                textMeasurer = textMeasurer
            )
        }
    }
}

/**
 * Renders a pre-rendered Blender Cycles 3D mother-of-pearl or obsidian-gold dished checker
 * with soft ambient contact shadow, selection/playable glow halo, and stack count label.
 */
private fun DrawScope.drawBlender3DChecker(
    cam: BackgammonCamera3D,
    assets: BackgammonAssets3D,
    u: Float,
    v: Float,
    h: Float,
    isWhite: Boolean,
    isSelected: Boolean,
    isPlayableGlow: Boolean,
    stackLabel: String?,
    textMeasurer: TextMeasurer
) {
    val radU = 0.058f
    val radV = radU * (cam.scaleX / cam.scaleY.coerceAtLeast(1f))
    val baseCenter = cam.project(u, v, h)
    val topCenter = cam.project(u, v, h + 0.036f)
    val edgeRight = cam.project(u + radU, v, h + 0.02f)
    val edgeTop = cam.project(u, v - radV, h + 0.02f)
    val rx = abs(edgeRight.x - baseCenter.x).coerceAtLeast(9f)
    val ry = abs(baseCenter.y - edgeTop.y).coerceAtLeast(5.5f)

    // 1. Soft studio drop shadow
    val shadowCenter = cam.project(u + 0.018f + h * 0.14f, v + 0.018f + h * 0.14f, max(0.002f, h - 0.01f))
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.Black.copy(alpha = (0.44f - h * 0.45f).coerceIn(0.12f, 0.44f)),
                Color.Transparent
            ),
            center = shadowCenter,
            radius = rx * 1.25f
        ),
        topLeft = Offset(shadowCenter.x - rx * 1.18f, shadowCenter.y - ry * 1.18f),
        size = Size(rx * 2.36f, ry * 2.36f)
    )

    // 2. Blender-rendered 3D dished checker sprite scaled cleanly to 3D perspective width
    val bmp = if (isWhite) assets.whiteChecker else assets.blackChecker
    val drawSize = (rx * 2.10f).roundToInt().coerceAtLeast(16)
    val dstLeft = (baseCenter.x - drawSize * 0.5f).roundToInt()
    val dstTop = (baseCenter.y - drawSize * 0.54f).roundToInt()
    drawImage(
        image = bmp,
        dstOffset = IntOffset(dstLeft, dstTop),
        dstSize = IntSize(drawSize, drawSize)
    )

    // 3. Selection / Playable highlight ring aligned to the upper rim
    if (isSelected) {
        drawOval(
            color = Color(0xFFFFD54F),
            topLeft = Offset(topCenter.x - rx * 1.12f, topCenter.y - ry * 1.02f),
            size = Size(rx * 2.24f, ry * 2.04f),
            style = Stroke(width = 3.2f)
        )
    } else if (isPlayableGlow) {
        drawOval(
            color = Color(0xFF38BDF8).copy(alpha = 0.85f),
            topLeft = Offset(topCenter.x - rx * 1.07f, topCenter.y - ry * 0.96f),
            size = Size(rx * 2.14f, ry * 1.92f),
            style = Stroke(width = 2.0f)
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
 * Renders a luxury 3D beveled tumbling cube die with backface-culled shaded faces,
 * specular highlight rims, and 3D-mapped recessed pips showing [value] (1..6) on the top face.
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

    val decay = (1f - t) * (1f - t)
    val rx = decay * (2f * PI.toFloat() * 1.5f + sin(seedOffset) * 1.1f)
    val ry = decay * (2f * PI.toFloat() * 2.0f + cos(seedOffset) * 1.2f)
    val finalYaw = ((seedOffset * 13f) % 0.45f) - 0.22f
    val rz = finalYaw + decay * (2f * PI.toFloat() * 1.2f)

    val halfSize = 0.058f
    val halfSizeV = halfSize * (cam.scaleX / cam.scaleY.coerceAtLeast(1f))
    val baseH = halfSize + bounceHeight + 0.008f

    // Cast shadow on board
    val shadowO = cam.project(centerU + 0.02f + bounceHeight * 0.2f, centerV + 0.02f + bounceHeight * 0.2f, 0.004f)
    val sc = cam.perspectiveScale(centerV)
    val shadowRad = halfSize * cam.scaleX * sc * (1.35f + bounceHeight)
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(Color.Black.copy(alpha = (0.42f - bounceHeight * 0.5f).coerceIn(0.10f, 0.42f)), Color.Transparent),
            center = shadowO,
            radius = shadowRad
        ),
        topLeft = Offset(shadowO.x - shadowRad, shadowO.y - shadowRad * 0.72f),
        size = Size(shadowRad * 2f, shadowRad * 1.44f)
    )

    data class Vec3(val x: Float, val y: Float, val z: Float)

    fun rotate(v: Vec3): Vec3 {
        val y1 = v.y * cos(rx) - v.z * sin(rx)
        val z1 = v.y * sin(rx) + v.z * cos(rx)
        val x2 = v.x * cos(ry) + z1 * sin(ry)
        val z2 = -v.x * sin(ry) + z1 * cos(ry)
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

    val viewVec = Vec3(0f, cam.sinA, cam.cosA)
    val lightVec = Vec3(-0.38f, -0.35f, 0.85f)

    val visibleFaces = faces.mapNotNull { face ->
        val nRot = rotate(face.normal)
        val facing = nRot.x * viewVec.x + nRot.y * viewVec.y + nRot.z * viewVec.z
        if (facing <= 0.01f) return@mapNotNull null
        val depth = nRot.z - nRot.y * 0.4f
        Triple(face, nRot, depth)
    }.sortedBy { it.third }

    val dieAlpha = if (isUsed) 0.44f else 1f

    for ((face, nRot, _) in visibleFaces) {
        val c0 = projectDiePoint(Vec3(face.normal.x - face.uAxis.x - face.vAxis.x, face.normal.y - face.uAxis.y - face.vAxis.y, face.normal.z - face.uAxis.z - face.vAxis.z))
        val c1 = projectDiePoint(Vec3(face.normal.x + face.uAxis.x - face.vAxis.x, face.normal.y + face.uAxis.y - face.vAxis.y, face.normal.z + face.uAxis.z - face.vAxis.z))
        val c2 = projectDiePoint(Vec3(face.normal.x + face.uAxis.x + face.vAxis.x, face.normal.y + face.uAxis.y + face.vAxis.y, face.normal.z + face.uAxis.z + face.vAxis.z))
        val c3 = projectDiePoint(Vec3(face.normal.x - face.uAxis.x + face.vAxis.x, face.normal.y - face.uAxis.y + face.vAxis.y, face.normal.z - face.uAxis.z + face.vAxis.z))

        val lit = (nRot.x * lightVec.x + nRot.y * lightVec.y + nRot.z * lightVec.z).coerceIn(-0.4f, 1f)
        val shadeT = ((lit + 0.4f) / 1.4f).coerceIn(0f, 1f)
        val faceLight = lerp(theme.diceBodyShade, theme.diceBodyLight, (shadeT * 1.05f).coerceIn(0f, 1f)).copy(alpha = dieAlpha)
        val faceDark = lerp(theme.diceBodyShade, theme.diceBodyLight, (shadeT * 0.84f).coerceIn(0f, 1f)).copy(alpha = dieAlpha)

        val fPath = Path().apply {
            moveTo(c0.x, c0.y); lineTo(c1.x, c1.y); lineTo(c2.x, c2.y); lineTo(c3.x, c3.y); close()
        }
        drawPath(
            path = fPath,
            brush = Brush.linearGradient(
                colors = listOf(faceLight, faceDark),
                start = c0,
                end = c2
            )
        )
        // Rounded bevel edge highlight + dark seam
        drawPath(fPath, color = Color.White.copy(alpha = 0.36f * dieAlpha), style = Stroke(width = 2.0f))
        drawPath(fPath, color = Color(0xFF4A3B2A).copy(alpha = 0.40f * dieAlpha), style = Stroke(width = 1.1f))

        // Inner circular face dish sheen + recessed 3D pips
        val faceCenter = projectDiePoint(face.normal)
        val pipOffsets = when (face.pips) {
            1 -> listOf(0f to 0f)
            2 -> listOf(-0.48f to -0.48f, 0.48f to 0.48f)
            3 -> listOf(-0.50f to -0.50f, 0f to 0f, 0.50f to 0.50f)
            4 -> listOf(-0.48f to -0.48f, 0.48f to -0.48f, -0.48f to 0.48f, 0.48f to 0.48f)
            5 -> listOf(-0.50f to -0.50f, 0.50f to -0.50f, 0f to 0f, -0.50f to 0.50f, 0.50f to 0.50f)
            else -> listOf(-0.48f to -0.54f, 0.48f to -0.54f, -0.48f to 0f, 0.48f to 0f, -0.48f to 0.54f, 0.48f to 0.54f)
        }
        val pipColor = if (face.pips == 1) Color(0xFFB91C1C).copy(alpha = dieAlpha) else theme.dicePipColor.copy(alpha = dieAlpha)
        val pipRadius = (halfSize * cam.scaleX * sc * (if (face.pips == 1) 0.19f else 0.145f)).coerceAtLeast(2.4f)
        for ((pu, pv) in pipOffsets) {
            val pipLocal = Vec3(
                face.normal.x * 1.01f + face.uAxis.x * pu + face.vAxis.x * pv,
                face.normal.y * 1.01f + face.uAxis.y * pu + face.vAxis.y * pv,
                face.normal.z * 1.01f + face.uAxis.z * pu + face.vAxis.z * pv
            )
            val pipCenter = projectDiePoint(pipLocal)
            // Subtle light bevel around recessed pip pit
            drawCircle(
                color = Color.White.copy(alpha = 0.45f * dieAlpha),
                radius = pipRadius * 1.15f,
                center = Offset(pipCenter.x + 0.6f, pipCenter.y + 0.8f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Black.copy(alpha = 0.35f * dieAlpha), pipColor),
                    center = Offset(pipCenter.x - pipRadius * 0.2f, pipCenter.y - pipRadius * 0.25f),
                    radius = pipRadius * 1.2f
                ),
                radius = pipRadius,
                center = pipCenter
            )
        }
    }
}
