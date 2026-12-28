package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import com.example.ui.spotlight.RocketStageScratchBuffer
import com.example.ui.spotlight.RocketVec3
import com.example.ui.spotlight.drawOrigamiPaperRocketMesh
import com.example.ui.theme.CallRejectRed
import com.example.ui.theme.OnlineGreen
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private val HangarCyan = Color(0xFF0284C7)
private val HangarCyanDark = Color(0xFF38BDF8)
private val HangarAmber = Color(0xFFF59E0B)

/**
 * Interactive 3D Hangar Stage displaying Peyk's official 3D Origami Paper Rocket mascot
 * hovering above a 4-segment pre-flight launchpad synced with scan checks, transparently
 * integrated with the app's native Material 3 theme.
 */
@Composable
fun PeykMascotHangar3DStage(
    stepStates: List<Boolean>,
    hasCriticalError: Boolean,
    isReadyForTakeoff: Boolean,
    accent: Color,
    isDark: Boolean = true,
    modifier: Modifier = Modifier
) {
    val buffer = remember { RocketStageScratchBuffer() }
    var dragYawAccumulator by remember { mutableFloatStateOf(0f) }

    val smoothDragYaw by animateFloatAsState(
        targetValue = dragYawAccumulator,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "mascot_turntable_yaw"
    )

    val pitchTarget = when {
        isReadyForTakeoff -> 0.40f
        hasCriticalError -> -0.09f
        else -> 0.08f
    }
    val smoothPitch by animateFloatAsState(
        targetValue = pitchTarget,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "mascot_pitch"
    )

    val takeoffBoost by animateFloatAsState(
        targetValue = if (isReadyForTakeoff) 1f else 0f,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "mascot_takeoff_boost"
    )

    val targetAuraColor = when {
        isReadyForTakeoff -> OnlineGreen
        hasCriticalError -> CallRejectRed
        else -> accent
    }
    val animatedAura by animateColorAsState(
        targetValue = targetAuraColor,
        animationSpec = tween(durationMillis = 360),
        label = "hangar_aura_color"
    )
    val themeTrimFallback = if (isDark) HangarCyanDark else accent
    val animatedTrim by animateColorAsState(
        targetValue = when {
            isReadyForTakeoff -> OnlineGreen
            hasCriticalError -> CallRejectRed
            else -> themeTrimFallback
        },
        animationSpec = tween(durationMillis = 360),
        label = "mascot_trim_color"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "hangar_3d_loop")
    val orbitPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "hangar_orbit"
    )
    val pulsePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hangar_pulse"
    )

    Box(
        modifier = modifier.pointerInput(Unit) {
            detectHorizontalDragGestures { change, dragAmount ->
                change.consume()
                dragYawAccumulator += dragAmount * 0.0115f
            }
        }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) return@Canvas
            val minDim = min(w, h)

            val mascotPivotX = w * 0.5f
            val hoverAmplitude = if (isReadyForTakeoff) 8.5f else 5.5f
            val hoverDelta = sin(orbitPhase * 2f) * hoverAmplitude
            val mascotBaseY = h * (0.45f - takeoffBoost * 0.045f)
            val mascotY = mascotBaseY + hoverDelta

            // Soft theme-matched volumetric aura behind mascot (no dark box background)
            val auraPeak = if (isDark) 0.22f + 0.07f * pulsePhase else 0.13f + 0.05f * pulsePhase
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        animatedAura.copy(alpha = auraPeak),
                        animatedAura.copy(alpha = auraPeak * 0.28f),
                        Color.Transparent
                    ),
                    center = Offset(mascotPivotX, mascotY),
                    radius = minDim * 0.62f
                ),
                radius = minDim * 0.62f,
                center = Offset(mascotPivotX, mascotY)
            )

            // Subtle ambient calibration horizon fading softly into the dialog surface
            val gridTint = if (isDark) HangarCyanDark else HangarCyan
            val horizonY = h * 0.68f
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        gridTint.copy(alpha = if (isDark) 0.20f else 0.16f),
                        Color.Transparent
                    )
                ),
                start = Offset(w * 0.08f, horizonY),
                end = Offset(w * 0.92f, horizonY),
                strokeWidth = 1.2f
            )
            for (g in -3..3) {
                val topX = mascotPivotX + g * w * 0.065f
                val botX = mascotPivotX + g * w * 0.165f
                drawLine(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            gridTint.copy(alpha = if (isDark) 0.08f else 0.07f),
                            Color.Transparent
                        ),
                        startY = horizonY,
                        endY = h
                    ),
                    start = Offset(topX, horizonY),
                    end = Offset(botX, h),
                    strokeWidth = 1f
                )
            }

            // 4-Segment Pre-Flight Launchpad Ring on Floor
            val padCenterY = h * 0.77f
            val padRx = minDim * 0.44f
            val padRy = minDim * 0.145f

            // Inner calibration ring
            drawOval(
                color = gridTint.copy(alpha = (if (isDark) 0.18f else 0.22f) + 0.08f * pulsePhase),
                topLeft = Offset(mascotPivotX - padRx * 0.66f, padCenterY - padRy * 0.66f),
                size = Size(padRx * 1.32f, padRy * 1.32f),
                style = Stroke(width = 1.4f)
            )

            // Dynamic Ground Shadow beneath Mascot (scales inversely with hover elevation)
            val liftScale = (1f - hoverDelta * 0.018f - takeoffBoost * 0.14f).coerceIn(0.65f, 1.15f)
            val shadowBase = if (isDark) Color.Black else Color(0xFF0F172A)
            val shadowAlpha = if (isDark) 0.42f else 0.20f
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        shadowBase.copy(alpha = shadowAlpha * liftScale),
                        shadowBase.copy(alpha = shadowAlpha * 0.35f * liftScale),
                        Color.Transparent
                    ),
                    center = Offset(mascotPivotX, padCenterY),
                    radius = padRx * 0.56f * liftScale
                ),
                topLeft = Offset(
                    mascotPivotX - padRx * 0.56f * liftScale,
                    padCenterY - padRy * 0.48f * liftScale
                ),
                size = Size(padRx * 1.12f * liftScale, padRy * 0.96f * liftScale)
            )

            // 4 Orbital Segments Synced Live with the 4 Scan Prerequisites
            val count = stepStates.size.coerceAtLeast(4)
            val gapDeg = 14f
            val sweepPerStep = (360f / count) - gapDeg
            val padTopLeft = Offset(mascotPivotX - padRx, padCenterY - padRy)
            val padSize = Size(padRx * 2f, padRy * 2f)

            for (i in 0 until 4) {
                val passed = stepStates.getOrElse(i) { false }
                val isVpnError = (i == 2) && hasCriticalError && !passed
                val segColor = when {
                    passed -> OnlineGreen
                    isVpnError -> CallRejectRed
                    else -> HangarAmber
                }
                val segAlpha = when {
                    passed -> 0.92f
                    isVpnError -> 0.58f + 0.42f * pulsePhase
                    else -> 0.55f + 0.28f * pulsePhase
                }
                val startDeg = -90f + i * (360f / count) + gapDeg * 0.5f

                // Outer glow pass
                drawArc(
                    color = segColor.copy(alpha = segAlpha * if (isDark) 0.28f else 0.22f),
                    startAngle = startDeg,
                    sweepAngle = sweepPerStep,
                    useCenter = false,
                    topLeft = padTopLeft,
                    size = padSize,
                    style = Stroke(width = 11f, cap = StrokeCap.Round)
                )
                // Crisp core segment
                drawArc(
                    color = segColor.copy(alpha = segAlpha),
                    startAngle = startDeg,
                    sweepAngle = sweepPerStep,
                    useCenter = false,
                    topLeft = padTopLeft,
                    size = padSize,
                    style = Stroke(width = if (passed) 5f else 3.8f, cap = StrokeCap.Round)
                )

                // Node lock indicator dot at segment midpoint
                val midRad = ((startDeg + sweepPerStep * 0.5f) * PI / 180.0).toFloat()
                val nodeX = mascotPivotX + cos(midRad) * padRx
                val nodeY = padCenterY + sin(midRad) * padRy
                drawCircle(
                    color = segColor.copy(alpha = segAlpha),
                    radius = if (passed) 4.4f else 3.4f,
                    center = Offset(nodeX, nodeY)
                )
                if (passed) {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.88f),
                        radius = 1.8f,
                        center = Offset(nodeX, nodeY)
                    )
                }
            }

            // Evaluate 3D Orientation Basis for the Origami Paper Rocket Mascot
            val heroYaw = 0.62f + sin(orbitPhase) * 0.24f + smoothDragYaw
            val bankRoll = cos(orbitPhase * 1.4f) * 0.085f
            val pitch = smoothPitch + sin(orbitPhase * 2f) * 0.04f

            val cosP = cos(pitch)
            val sinP = sin(pitch)
            val forward = RocketVec3(
                x = sin(heroYaw) * cosP,
                y = -sinP, // Screen-up is -Y so positive pitch lifts nose skyward
                z = cos(heroYaw) * cosP
            ).normalized()

            val worldUp = RocketVec3(0f, -1f, 0f)
            val rawRight = forward.cross(worldUp).let {
                if (it.dot(it) < 1e-4f) RocketVec3(1f, 0f, 0f) else it.normalized()
            }
            val rawUp = rawRight.cross(forward).normalized()

            val cosR = cos(bankRoll)
            val sinR = sin(bankRoll)
            val right = (rawRight * cosR + rawUp * sinR).normalized()
            val up = right.cross(forward).normalized()

            val modelScale = minDim * 0.25f
            val mascotWorldCenter = RocketVec3(mascotPivotX, mascotY, 70f)
            val projectionPivot = Offset(mascotPivotX, mascotY)

            // Twin Ready-For-Takeoff Propulsion Sparks Behind Tail (Zero allocations)
            if (takeoffBoost > 0.05f) {
                val tailWorld = mascotWorldCenter - forward * (modelScale * 0.86f)
                val perspectiveDist = 960f
                val tDepth = (perspectiveDist - tailWorld.z).coerceAtLeast(180f)
                val tScale = perspectiveDist / tDepth
                val tailScreenX = projectionPivot.x + (tailWorld.x - projectionPivot.x) * tScale
                val tailScreenY = projectionPivot.y + (tailWorld.y - projectionPivot.y) * tScale

                val dirProjX = -forward.x
                val dirProjY = -forward.y
                for (p in 0 until 6) {
                    val phase = ((pulsePhase + p / 6f) % 1f)
                    val spread = ((p % 3) - 1) * 5.5f * phase
                    val dist = (14f + phase * 38f) * takeoffBoost
                    val px = tailScreenX + dirProjX * dist + spread
                    val py = tailScreenY + dirProjY * dist + phase * 6f
                    val alpha = (1f - phase) * 0.85f * takeoffBoost
                    drawCircle(
                        color = (if (p % 2 == 0) OnlineGreen else gridTint).copy(alpha = alpha),
                        radius = (5.5f - phase * 3.5f).coerceAtLeast(1.2f),
                        center = Offset(px, py)
                    )
                }
            }

            // Render Peyk's Official 3D Origami Paper Rocket Mesh with theme-aware contrast
            drawOrigamiPaperRocketMesh(
                centerWorld = mascotWorldCenter,
                forward = forward,
                right = right,
                up = up,
                modelScale = modelScale,
                projectionPivot = projectionPivot,
                accent = accent,
                trimColor = animatedTrim,
                buffer = buffer,
                paperLight = if (isDark) Color(0xFFF8FAFC) else Color(0xFFFFFFFF),
                paperShade = if (isDark) Color(0xFFDBEAFE) else Color(0xFFCBD5E1),
                paperEdge = if (isDark) Color.White else Color(0xFF1E3A5F).copy(alpha = 0.80f)
            )
        }
    }
}

/**
 * Compact 3D animated origami rocket badge for the side drawer developer credit.
 */
@Composable
fun AnimatedDrawerRocket3DIcon(
    accent: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    animate: Boolean = true
) {
    val buffer = remember { RocketStageScratchBuffer() }
    val orbitAngleValue: Float
    val glowPulseValue: Float
    if (animate) {
        val transition = rememberInfiniteTransition(label = "drawer_rocket_3d")
        val orbitAngleState = transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "drawer_rocket_orbit"
        )
        val glowPulseState = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "drawer_rocket_glow"
        )
        orbitAngleValue = orbitAngleState.value
        glowPulseValue = glowPulseState.value
    } else {
        orbitAngleValue = 0f
        glowPulseValue = 0.35f
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas
        val minDim = min(w, h)
        val orbitAngle = orbitAngleValue
        val glowPulse = glowPulseValue

        val hoverY = sin(orbitAngle * 2f) * (minDim * 0.065f)
        val centerPt = Offset(w * 0.50f, h * 0.50f + hoverY)

        // Subtle glowing thruster ring & halo
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accent.copy(alpha = (if (isDark) 0.30f else 0.20f) + 0.08f * glowPulse),
                    Color.Transparent
                ),
                center = centerPt,
                radius = minDim * 0.50f
            ),
            radius = minDim * 0.50f,
            center = centerPt
        )

        val yaw = 0.45f + sin(orbitAngle) * 0.55f
        val pitch = 0.34f + cos(orbitAngle * 2f) * 0.09f
        val roll = sin(orbitAngle * 1.5f) * 0.22f

        val cosP = cos(pitch)
        val sinP = sin(pitch)
        val forward = RocketVec3(
            x = sin(yaw) * cosP,
            y = -sinP,
            z = cos(yaw) * cosP
        ).normalized()

        val worldUp = RocketVec3(0f, -1f, 0f)
        val rawRight = forward.cross(worldUp).let {
            if (it.dot(it) < 1e-4f) RocketVec3(1f, 0f, 0f) else it.normalized()
        }
        val rawUp = rawRight.cross(forward).normalized()
        val cosR = cos(roll)
        val sinR = sin(roll)
        val right = (rawRight * cosR + rawUp * sinR).normalized()
        val up = right.cross(forward).normalized()

        val modelScale = minDim * 0.32f
        val rocketWorld = RocketVec3(centerPt.x, centerPt.y, 40f)

        // Mini glowing thruster sparks trailing the rocket
        val tailWorld = rocketWorld - forward * (modelScale * 0.85f)
        val perspective = 960f
        val tScale = perspective / (perspective - tailWorld.z).coerceAtLeast(180f)
        val tailX = centerPt.x + (tailWorld.x - centerPt.x) * tScale
        val tailY = centerPt.y + (tailWorld.y - centerPt.y) * tScale
        for (i in 0 until 4) {
            val phase = (glowPulse + i * 0.25f) % 1f
            val dist = minDim * (0.08f + phase * 0.22f)
            val spread = ((i % 2) * 2 - 1) * 2.2f * phase
            drawCircle(
                color = (if (i % 2 == 0) OnlineGreen else accent).copy(alpha = (1f - phase) * 0.82f),
                radius = (2.6f - phase * 1.5f).coerceAtLeast(0.8f),
                center = Offset(tailX - forward.x * dist + spread, tailY - forward.y * dist + phase * 2f)
            )
        }

        drawOrigamiPaperRocketMesh(
            centerWorld = rocketWorld,
            forward = forward,
            right = right,
            up = up,
            modelScale = modelScale,
            projectionPivot = centerPt,
            accent = accent,
            trimColor = if (isDark) HangarCyanDark else OnlineGreen,
            buffer = buffer,
            paperLight = if (isDark) Color(0xFFF8FAFC) else Color(0xFFFFFFFF),
            paperShade = if (isDark) Color(0xFFDBEAFE) else Color(0xFFCBD5E1),
            paperEdge = if (isDark) Color.White else Color(0xFF1E3A5F).copy(alpha = 0.85f)
        )
    }
}

