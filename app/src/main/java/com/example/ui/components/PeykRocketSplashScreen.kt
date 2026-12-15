package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.spotlight.RocketStageScratchBuffer
import com.example.ui.spotlight.RocketVec3
import com.example.ui.spotlight.drawOrigamiPaperRocketMesh
import com.example.ui.theme.YekanBakhDisplayFontFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal const val SPLASH_DURATION_MS = 6000

private val SplashSkyTop = Color(0xFFF4F9FF)
private val SplashSkyMid = Color(0xFFFFFFFF)
private val SplashSkyBottom = Color(0xFFE6F2FC)

private val SplashInkDark = Color(0xFF0F172A)
private val SplashSubtitleSlate = Color(0xFF475569)
private val SplashBrandBlue = Color(0xFF1D9BF0)
private val SplashBrandTeal = Color(0xFF0EA5E9)
private val SplashEmerald = Color(0xFF059669)

private val SmokeCloudLight = Color(0xFFFFFFFF)
private val SmokeCloudCool = Color(0xFFCBD5E1)
private val PaperEdgeSlate = Color(0xFF1E3A5F)
private val PaperLightFace = Color(0xFFFFFFFF)
private val PaperShadeFace = Color(0xFFCBD5E1)
private val PaperEdgeStroke = PaperEdgeSlate.copy(alpha = 0.84f)
private val DividerLineBlue = SplashBrandBlue.copy(alpha = 0.42f)
private val ProgressTrackColor = SplashInkDark.copy(alpha = 0.08f)

private val SplashSkyBrush = Brush.verticalGradient(
    colors = listOf(SplashSkyTop, SplashSkyMid, SplashSkyBottom)
)
private val SplashProgressBrush = Brush.horizontalGradient(
    colors = listOf(SplashBrandBlue, SplashBrandTeal, SplashEmerald)
)
private val SplashRingStrokes = arrayOf(
    Stroke(width = 2.0f),
    Stroke(width = 1.6f),
    Stroke(width = 1.2f)
)

private const val LUT_STEPS = 240
private const val LUT_SIZE = LUT_STEPS + 1

private class SplashStageScratchBuffer {
    val rocketBuffer = RocketStageScratchBuffer()
    val trailPoints = Array(11) { Offset.Zero }
    val smokeCount = 16

    // Pre-allocated mutable vectors reused every frame (zero per-frame heap allocations)
    val scratchWorld = RocketVec3(0f, 0f, 0f)
    val scratchForward = RocketVec3(0f, 0f, 1f)
    val scratchRight = RocketVec3(1f, 0f, 0f)
    val scratchUp = RocketVec3(0f, -1f, 0f)

    private var bakedW = -1f
    private var bakedH = -1f
    var heroHaloBrush: Brush? = null
        private set
    var heroCenter = Offset.Zero
        private set
    var heroHaloRadius = 0f
        private set

    private val worldX = FloatArray(LUT_SIZE)
    private val worldY = FloatArray(LUT_SIZE)
    private val worldZ = FloatArray(LUT_SIZE)
    private val fwdX = FloatArray(LUT_SIZE)
    private val fwdY = FloatArray(LUT_SIZE)
    private val fwdZ = FloatArray(LUT_SIZE)
    private val rollArr = FloatArray(LUT_SIZE)
    private val scaleArr = FloatArray(LUT_SIZE)
    private val tailX = FloatArray(LUT_SIZE)
    private val tailY = FloatArray(LUT_SIZE)

    fun ensureBaked(w: Float, h: Float) {
        if (bakedW == w && bakedH == h) return
        bakedW = w
        bakedH = h
        val minDim = min(w, h)
        val center = Offset(w * 0.50f, h * 0.36f)
        heroCenter = center
        heroHaloRadius = minDim * 0.56f
        heroHaloBrush = Brush.radialGradient(
            colors = listOf(
                SplashBrandTeal.copy(alpha = 0.14f),
                SplashBrandBlue.copy(alpha = 0.06f),
                Color.Transparent
            ),
            center = center,
            radius = heroHaloRadius
        )

        for (i in 0 until LUT_SIZE) {
            val p = i / LUT_STEPS.toFloat()
            val pos = evaluateFlightWorld(w, h, p)
            val (fwd, roll, scale) = evaluateFlightOrientation(w, h, minDim, p)
            worldX[i] = pos.x
            worldY[i] = pos.y
            worldZ[i] = pos.z
            fwdX[i] = fwd.x
            fwdY[i] = fwd.y
            fwdZ[i] = fwd.z
            rollArr[i] = roll
            scaleArr[i] = scale

            val tailWorldX = pos.x - fwd.x * (scale * 0.82f)
            val tailWorldY = pos.y - fwd.y * (scale * 0.82f)
            val tailWorldZ = pos.z - fwd.z * (scale * 0.82f)
            val depth = (960f - tailWorldZ).coerceAtLeast(180f)
            val pScale = 960f / depth
            tailX[i] = center.x + (tailWorldX - center.x) * pScale
            tailY[i] = center.y + (tailWorldY - center.y) * pScale
        }
    }

    fun sampleTailOffset(p: Float): Offset {
        val f = p.coerceIn(0f, 1f) * LUT_STEPS
        val i0 = f.toInt().coerceIn(0, LUT_STEPS)
        val i1 = (i0 + 1).coerceAtMost(LUT_STEPS)
        val t = f - i0
        return Offset(
            x = tailX[i0] + (tailX[i1] - tailX[i0]) * t,
            y = tailY[i0] + (tailY[i1] - tailY[i0]) * t
        )
    }

    fun samplePoseInPlace(p: Float): Pair<Float, Float> {
        val f = p.coerceIn(0f, 1f) * LUT_STEPS
        val i0 = f.toInt().coerceIn(0, LUT_STEPS)
        val i1 = (i0 + 1).coerceAtMost(LUT_STEPS)
        val t = f - i0

        scratchWorld.x = worldX[i0] + (worldX[i1] - worldX[i0]) * t
        scratchWorld.y = worldY[i0] + (worldY[i1] - worldY[i0]) * t
        scratchWorld.z = worldZ[i0] + (worldZ[i1] - worldZ[i0]) * t

        val fx = fwdX[i0] + (fwdX[i1] - fwdX[i0]) * t
        val fy = fwdY[i0] + (fwdY[i1] - fwdY[i0]) * t
        val fz = fwdZ[i0] + (fwdZ[i1] - fwdZ[i0]) * t
        val len = sqrt(fx * fx + fy * fy + fz * fz).coerceAtLeast(1e-5f)
        val invLen = 1f / len
        val nx = fx * invLen
        val ny = fy * invLen
        val nz = fz * invLen
        scratchForward.x = nx
        scratchForward.y = ny
        scratchForward.z = nz

        val rollAngle = rollArr[i0] + (rollArr[i1] - rollArr[i0]) * t
        val modelScale = scaleArr[i0] + (scaleArr[i1] - scaleArr[i0]) * t

        // Compute orthonormal basis in-place with worldUp = (0, -1, 0):
        // forward x worldUp = (nz, 0, -nx)
        var rx = nz
        var ry = 0f
        var rz = -nx
        val rLenSq = rx * rx + rz * rz
        if (rLenSq < 1e-4f) {
            rx = 1f
            ry = 0f
            rz = 0f
        } else {
            val invR = 1f / sqrt(rLenSq)
            rx *= invR
            rz *= invR
        }
        // rawUp = rawRight x forward
        var ux = ry * nz - rz * ny
        var uy = rz * nx - rx * nz
        var uz = rx * ny - ry * nx
        val uInv = 1f / sqrt(ux * ux + uy * uy + uz * uz).coerceAtLeast(1e-5f)
        ux *= uInv
        uy *= uInv
        uz *= uInv

        val cosR = cos(rollAngle)
        val sinR = sin(rollAngle)
        val bx = rx * cosR + ux * sinR
        val by = ry * cosR + uy * sinR
        val bz = rz * cosR + uz * sinR
        val bInv = 1f / sqrt(bx * bx + by * by + bz * bz).coerceAtLeast(1e-5f)
        scratchRight.x = bx * bInv
        scratchRight.y = by * bInv
        scratchRight.z = bz * bInv

        val fxUp = scratchRight.y * nz - scratchRight.z * ny
        val fyUp = scratchRight.z * nx - scratchRight.x * nz
        val fzUp = scratchRight.x * ny - scratchRight.y * nx
        val fUpInv = 1f / sqrt(fxUp * fxUp + fyUp * fyUp + fzUp * fzUp).coerceAtLeast(1e-5f)
        scratchUp.x = fxUp * fUpInv
        scratchUp.y = fyUp * fUpInv
        scratchUp.z = fzUp * fUpInv

        return rollAngle to modelScale
    }
}

private fun projectSplash3D(
    world: RocketVec3,
    pivot: Offset,
    perspectiveDist: Float = 960f
): Offset {
    val depth = (perspectiveDist - world.z).coerceAtLeast(180f)
    val scale = perspectiveDist / depth
    return Offset(
        x = pivot.x + (world.x - pivot.x) * scale,
        y = pivot.y + (world.y - pivot.y) * scale
    )
}

/**
 * Evaluates the 6-second aerial S-curve trajectory:
 * - p in [0.00..0.38]: dramatic foreground entry swooping across the sky to hero hover center
 * - p in [0.38..0.80]: poised aerial hover with subtle figure-8 drift
 * - p in [0.80..1.00]: accelerated skyward climb toward upper-right horizon
 */
private fun evaluateFlightWorld(w: Float, h: Float, p: Float): RocketVec3 {
    val heroCenterX = w * 0.50f
    val heroCenterY = h * 0.36f
    return when {
        p < 0.38f -> {
            val u = (p / 0.38f).coerceIn(0f, 1f)
            val e = u * u * u * (10f + u * (-15f + 6f * u))
            val inv = 1f - e
            val p0 = RocketVec3(-w * 0.14f, h * 0.78f, -320f)
            val p1 = RocketVec3(w * 0.16f, h * 0.24f, 440f)
            val p2 = RocketVec3(w * 0.86f, h * 0.56f, 290f)
            val p3 = RocketVec3(heroCenterX, heroCenterY, 115f)
            p0 * (inv * inv * inv) +
                p1 * (3f * inv * inv * e) +
                p2 * (3f * inv * e * e) +
                p3 * (e * e * e)
        }
        p < 0.80f -> {
            val hoverU = ((p - 0.38f) / 0.42f).coerceIn(0f, 1f)
            val bobY = sin(hoverU * (2.0 * PI).toFloat() * 1.5f) * 10f
            val driftX = sin(hoverU * (2.0 * PI).toFloat()) * 14f
            RocketVec3(heroCenterX + driftX, heroCenterY + bobY, 115f)
        }
        else -> {
            val exitU = ((p - 0.80f) / 0.20f).coerceIn(0f, 1f)
            val accel = exitU * exitU
            val inv = 1f - accel
            val pStart = RocketVec3(heroCenterX, heroCenterY, 115f)
            val pCtrl = RocketVec3(w * 0.76f, h * 0.18f, 340f)
            val pEnd = RocketVec3(w * 1.18f, -h * 0.18f, 620f)
            pStart * (inv * inv) + pCtrl * (2f * inv * accel) + pEnd * (accel * accel)
        }
    }
}

private fun evaluateFlightOrientation(
    w: Float,
    h: Float,
    minDim: Float,
    p: Float
): Triple<RocketVec3, Float, Float> {
    val heroYaw = 0.54f
    val heroPitch = 0.24f
    val heroFwd = RocketVec3(
        x = sin(heroYaw) * cos(heroPitch),
        y = -sin(heroPitch),
        z = cos(heroYaw) * cos(heroPitch)
    ).normalized()

    return when {
        p < 0.38f -> {
            val u = (p / 0.38f).coerceIn(0f, 1f)
            val eps = 0.008f
            val prev = evaluateFlightWorld(w, h, (p - eps).coerceAtLeast(0f))
            val next = evaluateFlightWorld(w, h, (p + eps).coerceAtMost(0.38f))
            val tangent = (next - prev).normalized()
            val settle = ((u - 0.70f) / 0.30f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
            val fwd = (tangent * (1f - settle) + heroFwd * settle).normalized()
            val roll = (2.0 * PI).toFloat() * (1f - (1f - u).pow(2)) * (1f - settle) - 0.18f * sin(u * PI.toFloat())
            val scale = minDim * (0.18f + 0.07f * u)
            Triple(fwd, roll, scale)
        }
        p < 0.80f -> {
            val hoverU = ((p - 0.38f) / 0.42f).coerceIn(0f, 1f)
            val yaw = heroYaw + sin(hoverU * PI.toFloat() * 1.5f) * 0.15f
            val pitch = heroPitch + cos(hoverU * (2.0 * PI).toFloat() * 1.5f) * 0.045f
            val fwd = RocketVec3(
                x = sin(yaw) * cos(pitch),
                y = -sin(pitch),
                z = cos(yaw) * cos(pitch)
            ).normalized()
            val roll = sin(hoverU * (2.0 * PI).toFloat()) * 0.09f
            Triple(fwd, roll, minDim * 0.25f)
        }
        else -> {
            val exitU = ((p - 0.80f) / 0.20f).coerceIn(0f, 1f)
            val eps = 0.008f
            val prev = evaluateFlightWorld(w, h, (p - eps).coerceAtLeast(0.80f))
            val next = evaluateFlightWorld(w, h, (p + eps).coerceAtMost(1f))
            val tangent = (next - prev).normalized()
            val blend = (exitU / 0.28f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
            val fwd = (heroFwd * (1f - blend) + tangent * blend).normalized()
            val roll = exitU * 0.48f
            val scale = minDim * (0.25f + 0.05f * exitU)
            Triple(fwd, roll, scale)
        }
    }
}

/**
 * Full-screen 6-second Light-Theme 3D Origami Paper Rocket Splash Screen.
 * All frame-by-frame timeline reads are strictly deferred to Draw / GraphicsLayer phases
 * with a pre-baked trajectory LUT, zero per-frame heap allocations, and dt-clamped Choreographer
 * timing so cold-start warmup never causes skips or stutter.
 */
@Composable
fun PeykRocketSplashScreen(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val buffer = remember { SplashStageScratchBuffer() }
    val timeline = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        // Wait for cold-start surface setup, typeface loading & initial shader warmup frames
        // before advancing the 6-second flight clock.
        repeat(4) { withFrameNanos { } }
        var lastNanos = 0L
        var elapsedMs = 0f
        while (elapsedMs < SPLASH_DURATION_MS) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    // Cap single-frame delta at 36ms so any background OS/GC hitch never
                    // teleports the 3D rocket across the sky.
                    val dtMs = ((frameNanos - lastNanos) / 1_000_000f).coerceIn(0f, 36f)
                    elapsedMs += dtMs
                    timeline.floatValue = (elapsedMs / SPLASH_DURATION_MS).coerceIn(0f, 1f)
                }
                lastNanos = frameNanos
            }
        }
        timeline.floatValue = 1f
        onFinished()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SplashSkyBrush)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onFinished
            )
            .testTag("peyk_splash_screen")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) return@Canvas
            val minDim = min(w, h)
            val p = timeline.floatValue

            buffer.ensureBaked(w, h)
            val heroCenter = buffer.heroCenter

            // 1. Cached Soft Light Sky Ambient Halo & Minimal Atmospheric Orbit Rings
            buffer.heroHaloBrush?.let { halo ->
                drawCircle(
                    brush = halo,
                    radius = buffer.heroHaloRadius,
                    center = heroCenter
                )
            }

            if (p >= 0.34f) {
                val waveU = ((p - 0.34f) / 0.58f).coerceIn(0f, 1f)
                for (ringIdx in 0 until 3) {
                    val ringP = (waveU + ringIdx * 0.33f) % 1f
                    val ringR = minDim * (0.14f + ringP * 0.32f)
                    val ringFade = (1f - ringP).pow(1.45f) *
                        (if (p > 0.85f) (1f - (p - 0.85f) / 0.13f).coerceIn(0f, 1f) * 0.34f else 0.34f)
                    if (ringFade > 0.006f) {
                        drawCircle(
                            color = (if (ringIdx % 2 == 0) SplashBrandTeal else SplashEmerald)
                                .copy(alpha = ringFade),
                            radius = ringR,
                            center = heroCenter,
                            style = SplashRingStrokes[ringIdx]
                        )
                    }
                }
            }

            // 2. Sample Pre-baked 3D Rocket Pose In-Place (zero heap allocations)
            val (_, modelScale) = buffer.samplePoseInPlace(p)
            val rocketWorld = buffer.scratchWorld
            val forward = buffer.scratchForward
            val right = buffer.scratchRight
            val up = buffer.scratchUp

            // 3. Soft Ground / Cloud Shadow under Rocket
            val rocketProj = projectSplash3D(rocketWorld, heroCenter)
            val shadowAlpha = when {
                p < 0.20f -> (p / 0.20f) * 0.08f
                p < 0.84f -> 0.11f
                else -> (1f - ((p - 0.84f) / 0.14f)).coerceIn(0f, 1f) * 0.11f
            }
            if (shadowAlpha > 0.005f) {
                val shadowW = modelScale * 1.05f
                val shadowH = modelScale * 0.26f
                drawOval(
                    color = PaperEdgeSlate.copy(alpha = shadowAlpha),
                    topLeft = Offset(rocketProj.x - shadowW * 0.5f, rocketProj.y + modelScale * 0.72f),
                    size = Size(shadowW, shadowH)
                )
            }

            // 4. Layered Smoke Contrail Ribbon + Low-Overdraw Volumetric Puffs
            val exitTrailFade = if (p > 0.88f) (1f - ((p - 0.88f) / 0.11f)).coerceIn(0f, 1f) else 1f
            val trailWindow = if (p < 0.44f) 0.24f else 0.18f
            val trailFadeGlobal = when {
                p < 0.42f -> 1f
                p < 0.80f -> (1f - ((p - 0.42f) / 0.18f)).coerceIn(0.24f, 1f)
                else -> exitTrailFade
            }

            if ((p < 0.48f || p >= 0.80f) && trailFadeGlobal > 0.01f) {
                val count = buffer.trailPoints.size
                val arcSpan = if (p >= 0.80f) 0.16f else 0.22f
                val maxSegDist = minDim * 0.45f
                for (i in 0 until count) {
                    val ageFrac = i / (count - 1f)
                    val sampleP = (p - ageFrac * arcSpan).coerceAtLeast(0f)
                    buffer.trailPoints[i] = buffer.sampleTailOffset(sampleP)
                }

                for (i in 0 until count - 1) {
                    val age = i / (count - 1f)
                    val segAlpha = (1f - age).pow(1.6f) * trailFadeGlobal
                    val startPt = buffer.trailPoints[i]
                    val endPt = buffer.trailPoints[i + 1]
                    if (hypot((endPt.x - startPt.x).toDouble(), (endPt.y - startPt.y).toDouble()) < maxSegDist) {
                        drawLine(
                            color = SmokeCloudCool.copy(alpha = segAlpha * 0.44f),
                            start = startPt,
                            end = endPt,
                            strokeWidth = (1f - age) * 16f + 4.5f,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = SmokeCloudLight.copy(alpha = segAlpha * 0.86f),
                            start = startPt,
                            end = endPt,
                            strokeWidth = (1f - age) * 8.5f + 2f,
                            cap = StrokeCap.Round
                        )
                    }
                }
            }

            if (exitTrailFade > 0.01f) {
                val puffCount = buffer.smokeCount
                val hoverDim = if (p in 0.42f..0.80f) 0.56f else 0.90f
                for (idx in 0 until puffCount) {
                    val frac = idx / puffCount.toFloat()
                    val sampleP = (p - frac * trailWindow).coerceAtLeast(0f)
                    if (sampleP <= 0.002f) continue

                    val basePt = buffer.sampleTailOffset(sampleP)
                    val age = ((p - sampleP) / trailWindow).coerceIn(0f, 1f)
                    val seedPhase = idx * 2.39996f
                    val swayX = cos(seedPhase + age * 2.6f) * (6f + age * 26f)
                    val swayY = sin(seedPhase * 1.3f + age * 2.1f) * (5f + age * 20f) - age * 14f
                    val px = basePt.x + swayX
                    val py = basePt.y + swayY

                    val puffRadius = (minDim * 0.022f) * (0.62f + age * 2.45f) * (0.85f + 0.3f * ((idx % 3) / 2f))
                    val puffAlpha = ((1f - age).pow(1.35f) * (0.52f + 0.16f * (idx % 2))) * hoverDim * exitTrailFade

                    if (puffAlpha > 0.015f) {
                        drawCircle(
                            color = SmokeCloudCool.copy(alpha = puffAlpha * 0.42f),
                            radius = puffRadius * 1.10f,
                            center = Offset(px + 2.2f, py + 3.2f)
                        )
                        drawCircle(
                            color = SmokeCloudLight.copy(alpha = puffAlpha * 0.88f),
                            radius = puffRadius * 0.84f,
                            center = Offset(px - puffRadius * 0.10f, py - puffRadius * 0.10f)
                        )
                    }
                }
            }

            if (p in 0.38f..0.81f) {
                val hoverU = ((p - 0.38f) / 0.43f).coerceIn(0f, 1f)
                val tailProj = buffer.sampleTailOffset(p)
                for (k in 0 until 5) {
                    val kp = (hoverU * 2.6f + k / 5f) % 1f
                    val spread = ((k % 3) - 1) * (8f + kp * 14f)
                    val dist = 10f + kp * 54f
                    val wx = tailProj.x - forward.x * dist + spread
                    val wy = tailProj.y - forward.y * dist - kp * 8f
                    val wRadius = 6f + kp * 12f
                    val wAlpha = (1f - kp).pow(1.4f) * 0.50f
                    drawCircle(
                        color = SmokeCloudCool.copy(alpha = wAlpha * 0.40f),
                        radius = wRadius * 1.08f,
                        center = Offset(wx + 1.5f, wy + 2f)
                    )
                    drawCircle(
                        color = SmokeCloudLight.copy(alpha = wAlpha * 0.88f),
                        radius = wRadius * 0.78f,
                        center = Offset(wx, wy)
                    )
                }
            }

            // 5. Render High-Contrast 3D Origami Paper Rocket Mesh for Bright Sky
            if (p < 0.99f) {
                drawOrigamiPaperRocketMesh(
                    centerWorld = rocketWorld,
                    forward = forward,
                    right = right,
                    up = up,
                    modelScale = modelScale,
                    projectionPivot = heroCenter,
                    accent = SplashBrandBlue,
                    trimColor = if (p >= 0.40f) SplashEmerald else SplashBrandTeal,
                    buffer = buffer.rocketBuffer,
                    paperLight = PaperLightFace,
                    paperShade = PaperShadeFace,
                    paperEdge = PaperEdgeStroke
                )
            }
        }

        // Brand Wordmark ("پیک") + Subtitle ("پیام‌رسان آفلاین") — GPU hardware-cached layer
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 32.dp, vertical = 58.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "پیک",
                fontFamily = YekanBakhDisplayFontFamily,
                fontWeight = FontWeight.Black,
                fontSize = 54.sp,
                color = SplashInkDark,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                    val p = timeline.floatValue
                    alpha = when {
                        p < 0.34f -> 0f
                        p < 0.48f -> ((p - 0.34f) / 0.14f).coerceIn(0f, 1f)
                        p < 0.88f -> 1f
                        else -> (1f - ((p - 0.88f) / 0.10f)).coerceIn(0f, 1f)
                    }
                    val enterU = ((p - 0.34f) / 0.14f).coerceIn(0f, 1f)
                    val easeOut = 1f - (1f - enterU).pow(2)
                    translationY = if (p < 0.48f) (1f - easeOut) * 28f else 0f
                    val scaleVal = if (p < 0.48f) 0.90f + 0.10f * easeOut else 1f
                    scaleX = scaleVal
                    scaleY = scaleVal
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.graphicsLayer {
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    val p = timeline.floatValue
                    alpha = when {
                        p < 0.43f -> 0f
                        p < 0.57f -> ((p - 0.43f) / 0.14f).coerceIn(0f, 1f)
                        p < 0.88f -> 1f
                        else -> (1f - ((p - 0.88f) / 0.10f)).coerceIn(0f, 1f)
                    }
                    val subU = ((p - 0.43f) / 0.14f).coerceIn(0f, 1f)
                    translationY = if (p < 0.57f) (1f - subU).pow(2) * 18f else 0f
                }
            ) {
                Box(
                    modifier = Modifier
                        .width(22.dp)
                        .height(1.dp)
                        .background(DividerLineBlue)
                )
                Text(
                    text = "پیام‌رسان آفلاین",
                    fontFamily = YekanBakhDisplayFontFamily,
                    fontSize = 14.sp,
                    letterSpacing = 0.2.sp,
                    color = SplashSubtitleSlate,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
                Box(
                    modifier = Modifier
                        .width(22.dp)
                        .height(1.dp)
                        .background(DividerLineBlue)
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
            // Crisp Light-Theme Flight Progress Capsule rendered purely in Draw phase (no extra clip layer)
            Canvas(
                modifier = Modifier
                    .width(152.dp)
                    .height(4.dp)
            ) {
                val p = timeline.floatValue
                val fadeOut = if (p > 0.88f) (1f - ((p - 0.88f) / 0.10f)).coerceIn(0f, 1f) else 1f
                if (fadeOut <= 0.01f) return@Canvas
                val barProgress = ((p - 0.05f) / 0.83f).coerceIn(0f, 1f)
                val radius = CornerRadius(size.height * 0.5f, size.height * 0.5f)
                drawRoundRect(
                    color = ProgressTrackColor,
                    cornerRadius = radius,
                    alpha = fadeOut
                )
                if (barProgress > 0f) {
                    val fillW = size.width * barProgress
                    val startX = if (layoutDirection == LayoutDirection.Rtl) size.width - fillW else 0f
                    drawRoundRect(
                        brush = SplashProgressBrush,
                        topLeft = Offset(startX, 0f),
                        size = Size(fillW, size.height),
                        cornerRadius = radius,
                        alpha = fadeOut
                    )
                }
            }
        }
    }
}
