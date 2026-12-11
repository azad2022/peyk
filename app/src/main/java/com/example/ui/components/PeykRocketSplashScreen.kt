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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Path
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
import com.example.ui.theme.YekanBakhDisplayFontFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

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
private val SmokeCloudTint = Color(0xFFBAE6FD)
private val PaperEdgeSlate = Color(0xFF1E3A5F)

private class SplashStageScratchBuffer {
    val rocketBuffer = RocketStageScratchBuffer()
    val trailPoints = Array(26) { Offset.Zero }
    val smokeCount = 38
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
 * Evaluates a cubic-like sweeping aerial path (S-curve sky arc) during the 5s flight:
 * - u in [0.00..0.38]: dramatic foreground entry swooping across the sky to hero hover center
 * - u in [0.38..0.78]: poised aerial hover with subtle figure-8 drift
 * - u in [0.78..1.00]: accelerated skyward climb toward upper-right horizon
 */
private fun evaluateFlightWorld(w: Float, h: Float, p: Float): RocketVec3 {
    val heroCenter = Offset(w * 0.50f, h * 0.36f)
    return when {
        p < 0.38f -> {
            val u = (p / 0.38f).coerceIn(0f, 1f)
            // Smooth cubic-quintic ease
            val e = u * u * u * (10f + u * (-15f + 6f * u))
            val inv = 1f - e
            // Cubic Bezier for expressive S-loop across bright sky
            val p0 = RocketVec3(-w * 0.14f, h * 0.78f, -320f)
            val p1 = RocketVec3(w * 0.16f, h * 0.24f, 440f)
            val p2 = RocketVec3(w * 0.86f, h * 0.56f, 290f)
            val p3 = RocketVec3(heroCenter.x, heroCenter.y, 115f)
            p0 * (inv * inv * inv) +
                p1 * (3f * inv * inv * e) +
                p2 * (3f * inv * e * e) +
                p3 * (e * e * e)
        }
        p < 0.78f -> {
            val hoverU = ((p - 0.38f) / 0.40f).coerceIn(0f, 1f)
            val bobY = sin(hoverU * (2.0 * PI).toFloat() * 1.5f) * 10f
            val driftX = sin(hoverU * (2.0 * PI).toFloat()) * 14f
            RocketVec3(heroCenter.x + driftX, heroCenter.y + bobY, 115f)
        }
        else -> {
            val exitU = ((p - 0.78f) / 0.22f).coerceIn(0f, 1f)
            val accel = exitU * exitU
            val inv = 1f - accel
            val pStart = RocketVec3(heroCenter.x, heroCenter.y, 115f)
            val pCtrl = RocketVec3(w * 0.76f, h * 0.18f, 340f)
            val pEnd = RocketVec3(w * 1.18f, -h * 0.18f, 620f)
            pStart * (inv * inv) + pCtrl * (2f * inv * accel) + pEnd * (accel * accel)
        }
    }
}

/**
 * Computes rocket 3D forward vector, bank roll angle, and scale at normalized timeline p.
 */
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
        p < 0.78f -> {
            val hoverU = ((p - 0.38f) / 0.40f).coerceIn(0f, 1f)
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
            val exitU = ((p - 0.78f) / 0.22f).coerceIn(0f, 1f)
            val eps = 0.008f
            val prev = evaluateFlightWorld(w, h, (p - eps).coerceAtLeast(0.78f))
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
 * Full-screen 5-second Light-Theme 3D Origami Paper Rocket Splash Screen.
 * The 3D rocket flies across the sunlit sky leaving a rich billowing smoke trail,
 * revealing "پیک" with smaller "پیام‌رسان آفلاین" underneath.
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
            animationSpec = tween(durationMillis = 5000, easing = LinearEasing)
        )
        onFinished()
    }

    val p = timeline.value
    val overallAlpha = if (p > 0.91f) {
        (1f - ((p - 0.91f) / 0.09f)).coerceIn(0f, 1f)
    } else {
        1f
    }

    // "پیک" wordmark reveals cleanly as the rocket settles and smoke parts (0.36 -> 0.50)
    val titleAlpha = when {
        p < 0.36f -> 0f
        p < 0.50f -> ((p - 0.36f) / 0.14f).coerceIn(0f, 1f)
        p < 0.90f -> 1f
        else -> (1f - ((p - 0.90f) / 0.10f)).coerceIn(0f, 1f)
    }
    val titleSlideY = if (p < 0.50f) {
        val enterU = ((p - 0.36f) / 0.14f).coerceIn(0f, 1f)
        (1f - enterU).pow(2) * 32f
    } else {
        0f
    }
    val titleScale = if (p < 0.50f) {
        val enterU = ((p - 0.36f) / 0.14f).coerceIn(0f, 1f)
        0.90f + 0.10f * (1f - (1f - enterU).pow(2))
    } else {
        1f
    }

    // Finer subtitle "پیام‌رسان آفلاین" enters softly right after "پیک" (0.45 -> 0.60)
    val subtitleAlpha = when {
        p < 0.45f -> 0f
        p < 0.60f -> ((p - 0.45f) / 0.15f).coerceIn(0f, 1f)
        p < 0.90f -> 1f
        else -> (1f - ((p - 0.90f) / 0.10f)).coerceIn(0f, 1f)
    }
    val subtitleSlideY = if (p < 0.60f) {
        val subU = ((p - 0.45f) / 0.15f).coerceIn(0f, 1f)
        (1f - subU).pow(2) * 20f
    } else {
        0f
    }

    val barProgress = ((p - 0.06f) / 0.80f).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overallAlpha }
            .background(
                Brush.verticalGradient(
                    colors = listOf(SplashSkyTop, SplashSkyMid, SplashSkyBottom)
                )
            )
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
            val heroCenter = Offset(w * 0.50f, h * 0.36f)

            // 1. Soft Light Sky Ambient Halo & Minimal Atmospheric Orbit Rings
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        SplashBrandTeal.copy(alpha = 0.14f),
                        SplashBrandBlue.copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    center = heroCenter,
                    radius = minDim * 0.56f
                ),
                radius = minDim * 0.56f,
                center = heroCenter
            )

            if (p >= 0.36f) {
                val waveU = ((p - 0.36f) / 0.56f).coerceIn(0f, 1f)
                for (ringIdx in 0 until 3) {
                    val ringP = (waveU + ringIdx * 0.33f) % 1f
                    val ringR = minDim * (0.14f + ringP * 0.32f)
                    val ringFade = (1f - ringP).pow(1.45f) * (if (p > 0.86f) (1f - (p - 0.86f) / 0.14f) else 0.34f)
                    drawCircle(
                        color = (if (ringIdx % 2 == 0) SplashBrandTeal else SplashEmerald)
                            .copy(alpha = ringFade.coerceIn(0f, 1f)),
                        radius = ringR,
                        center = heroCenter,
                        style = Stroke(width = 2.0f - ringP * 1.1f)
                    )
                }
            }

            // 2. Compute Current 3D Rocket Pose & Tail Emitter World Coordinate
            val rocketWorld = evaluateFlightWorld(w, h, p)
            val (forward, rollAngle, modelScale) = evaluateFlightOrientation(w, h, minDim, p)

            val worldUp = RocketVec3(0f, -1f, 0f)
            val rawRight = forward.cross(worldUp).let {
                if (it.dot(it) < 1e-4f) RocketVec3(1f, 0f, 0f) else it.normalized()
            }
            val rawUp = rawRight.cross(forward).normalized()
            val cosR = cos(rollAngle)
            val sinR = sin(rollAngle)
            val right = (rawRight * cosR + rawUp * sinR).normalized()
            val up = right.cross(forward).normalized()

            // 3. Soft Ground / Cloud Shadow under Rocket during showcase & approach
            val rocketProj = projectSplash3D(rocketWorld, heroCenter)
            val shadowAlpha = when {
                p < 0.20f -> (p / 0.20f) * 0.08f
                p < 0.82f -> 0.11f
                else -> (1f - ((p - 0.82f) / 0.18f)).coerceIn(0f, 1f) * 0.11f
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

            // 4. Layered Smoke Contrail Ribbon + Billowing Volumetric Smoke Puffs
            val trailWindow = if (p < 0.44f) 0.26f else 0.18f
            val trailFadeGlobal = when {
                p < 0.42f -> 1f
                p < 0.78f -> (1f - ((p - 0.42f) / 0.18f)).coerceIn(0.24f, 1f)
                else -> 1f
            }

            // Continuous silky ribbon along recent flight arc
            if (p < 0.48f || p >= 0.78f) {
                val count = buffer.trailPoints.size
                val arcSpan = if (p >= 0.78f) 0.16f else 0.22f
                for (i in 0 until count) {
                    val ageFrac = i / (count - 1f)
                    val sampleP = (p - ageFrac * arcSpan).coerceAtLeast(0f)
                    val ptW = evaluateFlightWorld(w, h, sampleP)
                    val (sampleFwd, _, sampleScale) = evaluateFlightOrientation(w, h, minDim, sampleP)
                    val tailWorld = ptW - sampleFwd * (sampleScale * 0.80f)
                    buffer.trailPoints[i] = projectSplash3D(tailWorld, heroCenter)
                }

                // Soft wide outer haze segments + bright mist core segments
                for (i in 0 until count - 1) {
                    val age = i / (count - 1f)
                    val segAlpha = (1f - age).pow(1.6f) * trailFadeGlobal
                    val startPt = buffer.trailPoints[i]
                    val endPt = buffer.trailPoints[i + 1]
                    if ((endPt - startPt).getDistance() < minDim * 0.45f) {
                        drawLine(
                            color = SmokeCloudCool.copy(alpha = segAlpha * 0.48f),
                            start = startPt,
                            end = endPt,
                            strokeWidth = (1f - age) * 18f + 5f,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = SmokeCloudLight.copy(alpha = segAlpha * 0.85f),
                            start = startPt,
                            end = endPt,
                            strokeWidth = (1f - age) * 9.5f + 2f,
                            cap = StrokeCap.Round
                        )
                        if (i < count / 2) {
                            drawLine(
                                color = SplashBrandTeal.copy(alpha = segAlpha * 0.35f),
                                start = startPt,
                                end = endPt,
                                strokeWidth = (1f - age) * 3.5f + 1f,
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }
            }

            // Volumetric Expanding Smoke Puffs emitted deterministically along recent flight history
            val puffCount = buffer.smokeCount
            for (idx in 0 until puffCount) {
                val frac = idx / puffCount.toFloat()
                // Sample across recent curve + gentle extra linger during hover
                val sampleP = (p - frac * trailWindow).coerceAtLeast(0f)
                if (sampleP <= 0.002f) continue

                val sampleWorld = evaluateFlightWorld(w, h, sampleP)
                val (sampleFwd, _, sampleScale) = evaluateFlightOrientation(w, h, minDim, sampleP)
                val tailWorld = sampleWorld - sampleFwd * (sampleScale * 0.84f)
                val basePt = projectSplash3D(tailWorld, heroCenter)

                val age = ((p - sampleP) / trailWindow).coerceIn(0f, 1f)
                // Deterministic pseudo-random swirl per puff slot
                val seedPhase = idx * 2.39996f // golden angle radians
                val swayX = cos(seedPhase + age * 2.6f) * (6f + age * 28f)
                val swayY = sin(seedPhase * 1.3f + age * 2.1f) * (5f + age * 22f) - age * 14f // slight thermal lift
                val puffCenter = Offset(basePt.x + swayX, basePt.y + swayY)

                val puffRadius = (minDim * 0.018f) * (0.55f + age * 2.55f) * (0.85f + 0.3f * ((idx % 3) / 2f))
                val puffAlpha = ((1f - age).pow(1.35f) * (0.52f + 0.16f * (idx % 2))) *
                    (if (p in 0.42f..0.78f) 0.58f else 0.92f)

                if (puffAlpha > 0.015f) {
                    // Outer cool shadow puff for 3D cloud volume on light sky
                    drawCircle(
                        color = SmokeCloudCool.copy(alpha = puffAlpha * 0.46f),
                        radius = puffRadius * 1.12f,
                        center = Offset(puffCenter.x + 2.5f, puffCenter.y + 3.5f)
                    )
                    // Soft sunlit cyan-tinted mist rim
                    drawCircle(
                        color = SmokeCloudTint.copy(alpha = puffAlpha * 0.32f),
                        radius = puffRadius * 1.02f,
                        center = puffCenter
                    )
                    // Crisp bright white cloud core
                    drawCircle(
                        color = SmokeCloudLight.copy(alpha = puffAlpha * 0.88f),
                        radius = puffRadius * 0.78f,
                        center = Offset(puffCenter.x - puffRadius * 0.12f, puffCenter.y - puffRadius * 0.12f)
                    )
                }
            }

            // Active hover wake wisps during Act 2 so the rocket keeps gently breathing vapor
            if (p in 0.38f..0.79f) {
                val hoverU = ((p - 0.38f) / 0.41f).coerceIn(0f, 1f)
                val tailWorld = rocketWorld - forward * (modelScale * 0.86f)
                val tailProj = projectSplash3D(tailWorld, heroCenter)
                for (k in 0 until 8) {
                    val kp = (hoverU * 2.6f + k / 8f) % 1f
                    val spread = ((k % 3) - 1) * (8f + kp * 14f)
                    val dist = 10f + kp * 58f
                    val wx = tailProj.x - forward.x * dist + spread
                    val wy = tailProj.y - forward.y * dist - kp * 8f
                    val wRadius = 6f + kp * 13f
                    val wAlpha = (1f - kp).pow(1.4f) * 0.55f
                    drawCircle(
                        color = SmokeCloudCool.copy(alpha = wAlpha * 0.45f),
                        radius = wRadius * 1.1f,
                        center = Offset(wx + 1.5f, wy + 2f)
                    )
                    drawCircle(
                        color = SmokeCloudLight.copy(alpha = wAlpha * 0.90f),
                        radius = wRadius * 0.8f,
                        center = Offset(wx, wy)
                    )
                }
            }

            // 5. Render High-Contrast 3D Origami Paper Rocket Mesh for Bright Sky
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
                paperLight = Color(0xFFFFFFFF),
                paperShade = Color(0xFFCBD5E1),
                paperEdge = PaperEdgeSlate.copy(alpha = 0.84f)
            )
        }

        // Brand Wordmark ("پیک") + Finer Subtitle ("پیام‌رسان آفلاین")
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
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
                    alpha = titleAlpha
                    translationY = titleSlideY
                    scaleX = titleScale
                    scaleY = titleScale
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.graphicsLayer {
                    alpha = subtitleAlpha
                    translationY = subtitleSlideY
                }
            ) {
                Box(
                    modifier = Modifier
                        .width(22.dp)
                        .height(1.dp)
                        .background(SplashBrandBlue.copy(alpha = 0.42f))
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
                        .background(SplashBrandBlue.copy(alpha = 0.42f))
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
            // Crisp Light-Theme Flight Progress Capsule
            Box(
                modifier = Modifier
                    .width(152.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(SplashInkDark.copy(alpha = 0.08f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = barProgress)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(SplashBrandBlue, SplashBrandTeal, SplashEmerald)
                            )
                        )
                )
            }
        }
    }
}
