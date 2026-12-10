package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.spotlight.RocketStageScratchBuffer
import com.example.ui.spotlight.RocketVec3
import com.example.ui.spotlight.drawOrigamiPaperRocketMesh
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.YekanBakhDisplayFontFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

private val SplashNightTop = Color(0xFF040A15)
private val SplashNightMid = Color(0xFF060E1C)
private val SplashNightBottom = Color(0xFF0D1E36)
private val SplashCyan = Color(0xFF38BDF8)
private val SplashBrandBlue = Color(0xFF2AABEE)

private class SplashStarSeed(
    val nx: Float,
    val ny: Float,
    val depthFactor: Float,
    val radiusPx: Float,
    val tintCyan: Boolean
)

private class SplashStageScratchBuffer {
    val rocketBuffer = RocketStageScratchBuffer()
    val trailPoints = Array(20) { Offset.Zero }
    val stars = Array(28) { i ->
        SplashStarSeed(
            nx = ((i * 67 + 19) % 97) / 97f,
            ny = ((i * 43 + 11) % 93) / 93f,
            depthFactor = 0.4f + (i % 5) * 0.22f,
            radiusPx = 1.1f + (i % 3) * 0.9f,
            tintCyan = i % 3 == 0
        )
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

private fun evaluateEntryCurve(w: Float, h: Float, u: Float): RocketVec3 {
    val t = u.coerceIn(0f, 1f)
    val e = 1f - (1f - t).pow(3)
    val p0 = RocketVec3(-w * 0.16f, h * 0.80f, -340f)
    val p1 = RocketVec3(w * 0.88f, h * 0.58f, 460f)
    val p2 = RocketVec3(w * 0.50f, h * 0.39f, 115f)
    val inv = 1f - e
    return p0 * (inv * inv) + p1 * (2f * inv * e) + p2 * (e * e)
}

/**
 * Full-screen cinematic 3D Origami Paper Rocket Splash Screen featuring Peyk's mascot
 * with zero system app launcher icon clutter.
 */
@Composable
fun PeykRocketSplashScreen(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val buffer = remember { SplashStageScratchBuffer() }
    val timeline = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        timeline.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 2400, easing = LinearEasing)
        )
        onFinished()
    }

    val p = timeline.value
    val overallAlpha = if (p > 0.87f) {
        (1f - ((p - 0.87f) / 0.13f)).coerceIn(0f, 1f)
    } else {
        1f
    }

    val textRevealAlpha = when {
        p < 0.35f -> 0f
        p < 0.52f -> ((p - 0.35f) / 0.17f).coerceIn(0f, 1f)
        p < 0.82f -> 1f
        else -> (1f - ((p - 0.82f) / 0.13f)).coerceIn(0f, 1f)
    }
    val textSlideY = if (p < 0.52f) {
        val enterU = ((p - 0.35f) / 0.17f).coerceIn(0f, 1f)
        (1f - enterU) * 34f
    } else {
        0f
    }

    val barProgress = ((p - 0.10f) / 0.72f).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overallAlpha }
            .background(
                Brush.verticalGradient(
                    colors = listOf(SplashNightTop, SplashNightMid, SplashNightBottom)
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onFinished
            )
            .testTag("peyk_splash_screen")
    ) {
        // 3D Origami Paper Rocket + Starfield + Contrail Canvas Stage
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) return@Canvas
            val minDim = min(w, h)
            val heroCenter = Offset(w * 0.50f, h * 0.39f)

            // 1. Parallax Starfield scrolling gently with rocket velocity
            val starDrift = p * 0.18f
            for (star in buffer.stars) {
                val sx = ((star.nx - starDrift * star.depthFactor + 1f) % 1f) * w
                val sy = ((star.ny + starDrift * 0.45f * star.depthFactor) % 1f) * h
                val twinkle = 0.35f + 0.55f * sin(p * 12f + star.nx * 10f).let { (it + 1f) * 0.5f }
                drawCircle(
                    color = (if (star.tintCyan) SplashCyan else Color.White)
                        .copy(alpha = twinkle * 0.65f),
                    radius = star.radiusPx,
                    center = Offset(sx, sy)
                )
            }

            // 2. Central Ambient P2P Signal Beacon Halo & Expanding Orbital Arcs
            val beaconIntensity = when {
                p < 0.32f -> p / 0.32f * 0.35f
                p < 0.82f -> 0.72f + 0.28f * sin((p - 0.32f) * 10f)
                else -> (1f - (p - 0.82f) / 0.18f).coerceAtLeast(0f) * 0.8f
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        SplashCyan.copy(alpha = 0.24f * beaconIntensity),
                        SplashBrandBlue.copy(alpha = 0.10f * beaconIntensity),
                        Color.Transparent
                    ),
                    center = heroCenter,
                    radius = minDim * 0.56f
                ),
                radius = minDim * 0.56f,
                center = heroCenter
            )

            // Wireless P2P Signal Ripples unlocked after Rocket passes center (~p = 0.36)
            if (p >= 0.36f) {
                val waveElapsed = ((p - 0.36f) / 0.50f).coerceIn(0f, 1f)
                for (ringIdx in 0 until 3) {
                    val ringP = ((waveElapsed + ringIdx * 0.28f) % 1f)
                    val ringR = minDim * (0.14f + ringP * 0.34f)
                    val ringAlpha = (1f - ringP).pow(1.4f) * (if (p > 0.82f) (1f - (p - 0.82f) / 0.18f) else 0.55f)
                    drawCircle(
                        color = (if (ringIdx % 2 == 0) SplashCyan else OnlineGreen).copy(alpha = ringAlpha.coerceIn(0f, 1f)),
                        radius = ringR,
                        center = heroCenter,
                        style = Stroke(width = 2.4f - ringP * 1.4f)
                    )
                }
            }

            // 3. Determine 3D Rocket Pose across the 3 Cinematic Acts
            val rocketWorld: RocketVec3
            val forward: RocketVec3
            val rollAngle: Float
            val modelScale: Float

            if (p < 0.42f) {
                // ACT 1: High-Speed 3D Entry Swoop & Barrel Roll
                val u = (p / 0.42f).coerceIn(0f, 1f)
                val eps = 0.014f
                val pPrev = evaluateEntryCurve(w, h, (u - eps).coerceAtLeast(0f))
                rocketWorld = evaluateEntryCurve(w, h, u)
                val pNext = evaluateEntryCurve(w, h, (u + eps).coerceAtMost(1f))
                val tangentFwd = (pNext - pPrev).normalized()

                val heroYaw = 0.56f
                val heroPitch = 0.28f
                val heroFwd = RocketVec3(
                    x = sin(heroYaw) * cos(heroPitch),
                    y = -sin(heroPitch),
                    z = cos(heroYaw) * cos(heroPitch)
                ).normalized()

                val settleBlend = ((u - 0.68f) / 0.32f).coerceIn(0f, 1f).let {
                    it * it * (3f - 2f * it)
                }
                forward = (tangentFwd * (1f - settleBlend) + heroFwd * settleBlend).normalized()
                rollAngle = (2.0 * PI).toFloat() * (1f - (1f - u).pow(2)) * (1f - settleBlend)
                modelScale = minDim * (0.19f + 0.06f * u)

                // Draw luminous 3D entry contrail ribbon
                val count = buffer.trailPoints.size
                for (i in 0 until count) {
                    val sampleU = (u - (i / (count - 1f)) * 0.30f).coerceAtLeast(0f)
                    val ptWorld = evaluateEntryCurve(w, h, sampleU)
                    buffer.trailPoints[i] = projectSplash3D(ptWorld, heroCenter)
                }
                for (i in 0 until count - 1) {
                    val age = i / (count - 1f)
                    val segColor = if (i % 3 == 0) OnlineGreen else SplashCyan
                    drawLine(
                        color = segColor.copy(alpha = (1f - age).pow(1.5f) * 0.78f),
                        start = buffer.trailPoints[i],
                        end = buffer.trailPoints[i + 1],
                        strokeWidth = (1f - age) * 7.5f + 1.2f,
                        cap = StrokeCap.Round
                    )
                }
            } else if (p < 0.82f) {
                // ACT 2: Heroic Hover Showcase above Peyk Brand Mark
                val hoverU = ((p - 0.42f) / 0.40f).coerceIn(0f, 1f)
                val hoverBob = sin(hoverU * (2.0 * PI).toFloat()) * 8f
                rocketWorld = RocketVec3(heroCenter.x, heroCenter.y + hoverBob, 115f)
                val heroYaw = 0.56f + sin(hoverU * PI.toFloat()) * 0.16f
                val heroPitch = 0.28f + cos(hoverU * (2.0 * PI).toFloat()) * 0.045f
                forward = RocketVec3(
                    x = sin(heroYaw) * cos(heroPitch),
                    y = -sin(heroPitch),
                    z = cos(heroYaw) * cos(heroPitch)
                ).normalized()
                rollAngle = sin(hoverU * (2.0 * PI).toFloat()) * 0.08f
                modelScale = minDim * 0.25f

                // Idle thruster embers behind keel
                val tailWorld = rocketWorld - forward * (modelScale * 0.85f)
                val tailProj = projectSplash3D(tailWorld, heroCenter)
                for (k in 0 until 7) {
                    val kp = ((hoverU * 2.4f + k / 7f) % 1f)
                    val spread = ((k % 3) - 1) * 6f * kp
                    val dist = 12f + kp * 42f
                    val ex = tailProj.x - forward.x * dist + spread
                    val ey = tailProj.y - forward.y * dist + kp * 8f
                    drawCircle(
                        color = (if (k % 2 == 0) SplashCyan else OnlineGreen).copy(alpha = (1f - kp) * 0.82f),
                        radius = (5.2f - kp * 3.4f).coerceAtLeast(1.2f),
                        center = Offset(ex, ey)
                    )
                }
            } else {
                // ACT 3: Supersonic Launch Toward Skyward Horizon
                val exitU = ((p - 0.82f) / 0.18f).coerceIn(0f, 1f)
                val accel = exitU * exitU
                val pStart = RocketVec3(heroCenter.x, heroCenter.y, 115f)
                val pEnd = RocketVec3(w * 1.18f, -h * 0.18f, 620f)
                rocketWorld = pStart * (1f - accel) + pEnd * accel

                val exitYaw = 0.56f - 0.16f * exitU
                val exitPitch = 0.28f + 0.64f * exitU
                forward = RocketVec3(
                    x = sin(exitYaw) * cos(exitPitch),
                    y = -sin(exitPitch),
                    z = cos(exitYaw) * cos(exitPitch)
                ).normalized()
                rollAngle = exitU * 0.45f
                modelScale = minDim * (0.25f + 0.06f * exitU)

                val trailEnd = projectSplash3D(pStart, heroCenter)
                val noseTail = projectSplash3D(rocketWorld - forward * (modelScale * 0.80f), heroCenter)
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, OnlineGreen.copy(alpha = 0.5f), SplashCyan)
                    ),
                    start = trailEnd,
                    end = noseTail,
                    strokeWidth = 9f * (1f - exitU * 0.4f),
                    cap = StrokeCap.Round
                )
            }

            // Build Orthonormal Camera Basis + Render Shared 3D Origami Rocket Mesh
            val worldUp = RocketVec3(0f, -1f, 0f)
            val rawRight = forward.cross(worldUp).let {
                if (it.dot(it) < 1e-4f) RocketVec3(1f, 0f, 0f) else it.normalized()
            }
            val rawUp = rawRight.cross(forward).normalized()
            val cosR = cos(rollAngle)
            val sinR = sin(rollAngle)
            val right = (rawRight * cosR + rawUp * sinR).normalized()
            val up = right.cross(forward).normalized()

            drawOrigamiPaperRocketMesh(
                centerWorld = rocketWorld,
                forward = forward,
                right = right,
                up = up,
                modelScale = modelScale,
                projectionPivot = heroCenter,
                accent = SplashBrandBlue,
                trimColor = if (p >= 0.40f) OnlineGreen else SplashCyan,
                buffer = buffer.rocketBuffer
            )
        }

        // Brand Wordmark & Offline Network Readiness Indicator (ZERO launcher icon!)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 32.dp, vertical = 56.dp)
                .graphicsLayer {
                    alpha = textRevealAlpha
                    translationY = textSlideY
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "پیک",
                fontFamily = YekanBakhDisplayFontFamily,
                fontWeight = FontWeight.Black,
                fontSize = 50.sp,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "پیام‌رسان و شبکه مستقیم Wi-Fi Direct",
                style = MaterialTheme.typography.bodyMedium,
                color = SplashCyan.copy(alpha = 0.90f),
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(22.dp))
            // Illuminated Flight Progress Capsule
            Box(
                modifier = Modifier
                    .width(148.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.14f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = barProgress)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(SplashBrandBlue, SplashCyan, OnlineGreen)
                            )
                        )
                )
            }
        }
    }
}
