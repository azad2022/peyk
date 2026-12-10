package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import com.example.ui.theme.OnlineGreen
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z
    fun cross(o: Vec3): Vec3 = Vec3(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x
    )
    fun length(): Float = sqrt(x * x + y * y + z * z)
    fun normalized(): Vec3 {
        val len = length().coerceAtLeast(1e-5f)
        return Vec3(x / len, y / len, z / len)
    }
}

private data class ProjectedVec(val screen: Offset, val camZ: Float, val scale: Float)

private data class PlanePose(
    val pos: Vec3,
    val forward: Vec3,
    val right: Vec3,
    val up: Vec3
)

private data class OrigamiFacet(
    val p0: Offset,
    val p1: Offset,
    val p2: Offset,
    val depth: Float,
    val fillColor: Color,
    val edgeColor: Color,
    val drawLeadingEdge: Boolean
)

private data class SquadronSpec(
    val scale: Float,
    val phaseOffset: Float,
    val speedMultiplier: Float,
    val orbitRadiusX: Float,
    val orbitRadiusZ: Float,
    val baseAltitude: Float,
    val altitudeSwing: Float,
    val patternVariant: Int,
    val primaryPaper: Color,
    val shadedPaper: Color,
    val wingTrim: Color,
    val trailColor: Color
)

private fun terrainElevation(x: Float, z: Float): Float {
    val dist = sqrt(x * x + z * z)
    val valley = -1.25f + (dist * dist * 0.036f).coerceAtMost(0.55f)
    val ridge = sin(x * 1.45f) * cos(z * 1.35f) * 0.14f * ((dist - 0.8f).coerceAtLeast(0f) * 0.45f).coerceAtMost(1f)
    return valley + ridge
}

private fun evaluateTrajectory(spec: SquadronSpec, t: Float): Vec3 {
    val angle = (t * spec.speedMultiplier + spec.phaseOffset) * (2f * PI.toFloat())
    return when (spec.patternVariant) {
        0 -> {
            // Sweeping 3D figure-8 courier search trajectory
            val x = spec.orbitRadiusX * sin(angle)
            val z = spec.orbitRadiusZ * sin(angle * 2f) * 0.65f + spec.orbitRadiusZ * 0.35f * cos(angle)
            val y = spec.baseAltitude + spec.altitudeSwing * cos(angle * 2f + 0.4f)
            Vec3(x, y, z)
        }
        1 -> {
            // High elliptic bank orbit
            val x = spec.orbitRadiusX * cos(angle)
            val z = spec.orbitRadiusZ * sin(angle)
            val y = spec.baseAltitude + spec.altitudeSwing * sin(angle * 3f)
            Vec3(x, y, z)
        }
        else -> {
            // Low agile trefoil scout path
            val x = spec.orbitRadiusX * (0.72f * sin(angle) + 0.28f * sin(angle * 2f))
            val z = spec.orbitRadiusZ * (0.72f * cos(angle) - 0.28f * cos(angle * 2f))
            val y = spec.baseAltitude + spec.altitudeSwing * cos(angle * 2f)
            Vec3(x, y, z)
        }
    }
}

private fun evaluatePlanePose(spec: SquadronSpec, t: Float, bankGain: Float): PlanePose {
    val eps = 0.0045f
    val pPrev = evaluateTrajectory(spec, t - eps)
    val pCurr = evaluateTrajectory(spec, t)
    val pNext = evaluateTrajectory(spec, t + eps)

    val forward = (pNext - pPrev).normalized()
    val accel = (pNext - pCurr * 2f + pPrev) * (1f / (eps * eps))
    val lateralAccel = accel - forward * accel.dot(forward)
    val worldUp = Vec3(0f, 1f, 0f)
    val upWithBank = (worldUp + lateralAccel * bankGain).normalized()
    val right = forward.cross(upWithBank).normalized()
    val up = right.cross(forward).normalized()
    return PlanePose(pos = pCurr, forward = forward, right = right, up = up)
}

private fun worldToCamera(
    v: Vec3,
    yawRad: Float,
    pitchRad: Float,
    camDist: Float,
    cx: Float,
    cy: Float,
    fovPx: Float
): ProjectedVec? {
    val cosY = cos(yawRad)
    val sinY = sin(yawRad)
    val x1 = v.x * cosY + v.z * sinY
    val z1 = -v.x * sinY + v.z * cosY

    val cosP = cos(pitchRad)
    val sinP = sin(pitchRad)
    val y2 = v.y * cosP - z1 * sinP
    val z2 = v.y * sinP + z1 * cosP

    val depth = camDist - z2
    if (depth < 0.8f) return null
    val scale = fovPx / depth
    return ProjectedVec(
        screen = Offset(cx + x1 * scale, cy - y2 * scale),
        camZ = depth,
        scale = scale
    )
}

/**
 * Blender-inspired real-time 3D Origami Paper Squadron aerial reconnaissance stage.
 * Renders multi-plane 3D triangular mesh geometry with facet normal lighting, Z-depth sorting,
 * ground drop shadows, 3D aerodynamic contrails, volumetric search beams, and 3D terrain targets.
 */
@Composable
fun AerialPaperFleet3DStage(
    accent: Color,
    isDiscovering: Boolean,
    isConnected: Boolean,
    peersCount: Int,
    onStageTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "paper_fleet_3d")

    val flightProgress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isDiscovering) 6200 else 11800,
                easing = LinearEasing
            )
        ),
        label = "flightProgress"
    )

    val beaconPulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = LinearEasing)
        ),
        label = "beaconPulse"
    )

    val ambientOrbit by infinite.animateFloat(
        initialValue = -10f,
        targetValue = 10f,
        animationSpec = infiniteRepeatable(
            animation = tween(9000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ambientOrbit"
    )

    var dragYawDeg by remember { mutableFloatStateOf(0f) }
    var dragPitchDeg by remember { mutableFloatStateOf(0f) }
    var lastFlareTapTime by remember { mutableLongStateOf(0L) }

    val smoothYaw by animateFloatAsState(
        targetValue = dragYawDeg,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 220f),
        label = "dragYaw"
    )
    val smoothPitch by animateFloatAsState(
        targetValue = dragPitchDeg,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 220f),
        label = "dragPitch"
    )

    val squadron = remember(accent, isConnected) {
        val primaryGlow = if (isConnected) OnlineGreen else Color(0xFF38BDF8)
        listOf(
            // Lead Messenger Origami Plane
            SquadronSpec(
                scale = 0.56f,
                phaseOffset = 0.0f,
                speedMultiplier = 1f,
                orbitRadiusX = 2.05f,
                orbitRadiusZ = 1.72f,
                baseAltitude = 0.42f,
                altitudeSwing = 0.32f,
                patternVariant = 0,
                primaryPaper = Color(0xFFF8FAFC),
                shadedPaper = Color(0xFFCBD5E1),
                wingTrim = primaryGlow,
                trailColor = primaryGlow
            ),
            // High Recon Wingman
            SquadronSpec(
                scale = 0.40f,
                phaseOffset = 0.36f,
                speedMultiplier = 1f,
                orbitRadiusX = 2.38f,
                orbitRadiusZ = 1.92f,
                baseAltitude = 0.76f,
                altitudeSwing = 0.24f,
                patternVariant = 1,
                primaryPaper = Color(0xFFE0F2FE),
                shadedPaper = Color(0xFF7DD3FC),
                wingTrim = accent,
                trailColor = Color(0xFF60A5FA)
            ),
            // Low Target Hunter
            SquadronSpec(
                scale = 0.37f,
                phaseOffset = 0.68f,
                speedMultiplier = 1f,
                orbitRadiusX = 1.72f,
                orbitRadiusZ = 1.56f,
                baseAltitude = 0.08f,
                altitudeSwing = 0.26f,
                patternVariant = 2,
                primaryPaper = Color(0xFFECFDF5),
                shadedPaper = Color(0xFF6EE7B7),
                wingTrim = OnlineGreen,
                trailColor = OnlineGreen
            )
        )
    }

    val terrainTargets = remember {
        listOf(
            Vec3(-1.45f, terrainElevation(-1.45f, 0.85f), 0.85f),
            Vec3(1.52f, terrainElevation(1.52f, -0.68f), -0.68f),
            Vec3(-0.35f, terrainElevation(-0.35f, -1.55f), -1.55f),
            Vec3(0.78f, terrainElevation(0.78f, 1.42f), 1.42f)
        )
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = {
                        dragYawDeg = 0f
                        dragPitchDeg = 0f
                    },
                    onDragCancel = {
                        dragYawDeg = 0f
                        dragPitchDeg = 0f
                    }
                ) { change, dragAmount ->
                    change.consume()
                    dragYawDeg = (dragYawDeg + dragAmount.x * 0.22f).coerceIn(-55f, 55f)
                    dragPitchDeg = (dragPitchDeg - dragAmount.y * 0.16f).coerceIn(-14f, 24f)
                }
            }
            .pointerInput(Unit) {
                detectTapGestures {
                    lastFlareTapTime = System.currentTimeMillis()
                    onStageTap()
                }
            }
    ) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.48f
        val fovPx = min(w, h) * 1.48f
        val camDist = 6.2f
        val yawRad = ((24f + ambientOrbit + smoothYaw) * (PI / 180.0)).toFloat()
        val pitchRad = ((25f + smoothPitch).coerceIn(10f, 52f) * (PI / 180.0)).toFloat()

        val activeGlow = if (isConnected) OnlineGreen else Color(0xFF38BDF8)
        val sunDir = Vec3(-0.42f, 0.84f, -0.34f).normalized()

        // 1. Atmospheric Night-Stratosphere Sky & Horizon Aurora
        drawRect(
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.00f to Color(0xFF040B16),
                    0.38f to Color(0xFF091B2E),
                    0.72f to Color(0xFF0E2B42),
                    1.00f to Color(0xFF071320)
                )
            )
        )

        // Atmospheric celestial glow behind flight squadron
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    activeGlow.copy(alpha = if (isDiscovering) 0.26f else 0.14f),
                    accent.copy(alpha = 0.08f),
                    Color.Transparent
                ),
                center = Offset(cx, cy * 0.82f),
                radius = max(w, h) * 0.52f
            ),
            radius = max(w, h) * 0.52f,
            center = Offset(cx, cy * 0.82f)
        )

        // Subtle drifting high-altitude stars / dust motes
        for (s in 0 until 26) {
            val sx = ((s * 97 + 19) % 100) / 100f * w
            val sy = ((s * 53 + 11) % 58) / 100f * h
            val twinkle = 0.35f + 0.65f * abs(sin((beaconPulse * 2f * PI + s * 0.7).toDouble())).toFloat()
            drawCircle(
                color = Color.White.copy(alpha = 0.24f * twinkle),
                radius = if (s % 4 == 0) 2.2f else 1.2f,
                center = Offset(sx, sy)
            )
        }

        // 2. 3D Topographic Valley Wireframe Terrain Grid
        val gridMin = -3.0f
        val gridMax = 3.0f
        val steps = 10
        val stepSize = (gridMax - gridMin) / steps

        for (i in 0..steps) {
            val coord = gridMin + i * stepSize
            val distFade = 1f - (abs(coord) / 3.3f).coerceIn(0f, 0.72f)
            val lineAlpha = (if (isDiscovering) 0.22f else 0.14f) * distFade

            // Grid along X
            var prevX: ProjectedVec? = null
            for (j in 0..steps) {
                val x = gridMin + j * stepSize
                val pt = Vec3(x, terrainElevation(x, coord), coord)
                val proj = worldToCamera(pt, yawRad, pitchRad, camDist, cx, cy, fovPx)
                if (prevX != null && proj != null) {
                    drawLine(
                        color = activeGlow.copy(alpha = lineAlpha),
                        start = prevX.screen,
                        end = proj.screen,
                        strokeWidth = 1.15f
                    )
                }
                prevX = proj
            }

            // Grid along Z
            var prevZ: ProjectedVec? = null
            for (j in 0..steps) {
                val z = gridMin + j * stepSize
                val pt = Vec3(coord, terrainElevation(coord, z), z)
                val proj = worldToCamera(pt, yawRad, pitchRad, camDist, cx, cy, fovPx)
                if (prevZ != null && proj != null) {
                    drawLine(
                        color = activeGlow.copy(alpha = lineAlpha),
                        start = prevZ.screen,
                        end = proj.screen,
                        strokeWidth = 1.15f
                    )
                }
                prevZ = proj
            }
        }

        // 3. 3D Ground Target Beacons & Expanding Sonar Rings
        val activeTargetCount = if (peersCount > 0) min(terrainTargets.size, peersCount) else terrainTargets.size
        terrainTargets.take(activeTargetCount).forEachIndexed { idx, targetPos ->
            val phase = (beaconPulse + idx * 0.25f) % 1f
            val isPeerTarget = peersCount > 0 || isConnected
            val beaconColor = if (isPeerTarget) OnlineGreen else activeGlow

            // Draw 3D pulsing concentric floor rings
            for (ringIdx in 0..1) {
                val rp = (phase + ringIdx * 0.5f) % 1f
                val radius3d = 0.16f + rp * (if (isDiscovering) 0.65f else 0.45f)
                val rAlpha = (1f - rp).pow(1.4f) * (if (isDiscovering) 0.72f else 0.42f)
                draw3DTerrainRing(
                    center = targetPos,
                    radius = radius3d,
                    color = beaconColor.copy(alpha = rAlpha),
                    strokeWidth = 2.2f * (1f - rp * 0.4f),
                    yawRad = yawRad,
                    pitchRad = pitchRad,
                    camDist = camDist,
                    cx = cx,
                    cy = cy,
                    fovPx = fovPx
                )
            }

            // Vertical Volumetric Target Light Pillar
            val baseProj = worldToCamera(targetPos, yawRad, pitchRad, camDist, cx, cy, fovPx)
            val topProj = worldToCamera(
                targetPos + Vec3(0f, if (isPeerTarget) 0.92f else 0.55f, 0f),
                yawRad,
                pitchRad,
                camDist,
                cx,
                cy,
                fovPx
            )
            if (baseProj != null && topProj != null) {
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(beaconColor.copy(alpha = 0.72f), Color.Transparent),
                        start = baseProj.screen,
                        end = topProj.screen
                    ),
                    start = baseProj.screen,
                    end = topProj.screen,
                    strokeWidth = if (isPeerTarget) 5.5f else 3.2f,
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = beaconColor.copy(alpha = 0.32f),
                    radius = 12f,
                    center = baseProj.screen
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.9f),
                    radius = 3.8f,
                    center = baseProj.screen
                )
            }
        }

        // Compute current poses & trailing contrails for each paper plane
        val bankGain = if (isDiscovering) 0.032f else 0.022f
        val poses = squadron.map { spec ->
            spec to evaluatePlanePose(spec, flightProgress, bankGain)
        }

        // 4. True 3D Ground Drop Shadows & Searchlight Cones onto Terrain
        poses.forEach { (spec, pose) ->
            val groundY = terrainElevation(pose.pos.x, pose.pos.z)
            val altitude = (pose.pos.y - groundY).coerceAtLeast(0.15f)
            val shadowScale = (spec.scale * (1.0f / (1f + altitude * 0.28f))).coerceAtLeast(0.18f)
            val fFlat = Vec3(pose.forward.x, 0f, pose.forward.z).normalized()
            val rFlat = Vec3(fFlat.z, 0f, -fFlat.x).normalized()

            val sNose = Vec3(pose.pos.x, groundY + 0.01f, pose.pos.z) + fFlat * (1.0f * shadowScale)
            val sLeft = Vec3(pose.pos.x, groundY + 0.01f, pose.pos.z) - fFlat * (0.75f * shadowScale) - rFlat * (0.68f * shadowScale)
            val sRight = Vec3(pose.pos.x, groundY + 0.01f, pose.pos.z) - fFlat * (0.75f * shadowScale) + rFlat * (0.68f * shadowScale)

            val pN = worldToCamera(sNose, yawRad, pitchRad, camDist, cx, cy, fovPx)
            val pL = worldToCamera(sLeft, yawRad, pitchRad, camDist, cx, cy, fovPx)
            val pR = worldToCamera(sRight, yawRad, pitchRad, camDist, cx, cy, fovPx)
            if (pN != null && pL != null && pR != null) {
                val shadowPath = Path().apply {
                    moveTo(pN.screen.x, pN.screen.y)
                    lineTo(pL.screen.x, pL.screen.y)
                    lineTo(pR.screen.x, pR.screen.y)
                    close()
                }
                drawPath(
                    path = shadowPath,
                    color = Color.Black.copy(alpha = (0.38f / (1f + altitude * 0.4f)).coerceIn(0.08f, 0.34f))
                )
            }

            // Find closest terrain target to project aerodynamic scan spotlight beam
            val closestTarget = terrainTargets.take(activeTargetCount).minByOrNull { tPos ->
                (tPos - pose.pos).length()
            }
            if (closestTarget != null) {
                val distToTarget = (closestTarget - pose.pos).length()
                val beamStrength = (1f - (distToTarget - 1.0f) / 2.2f).coerceIn(0f, 1f)
                if (beamStrength > 0.05f) {
                    val beamOrigin = worldToCamera(
                        pose.pos + pose.forward * (0.35f * spec.scale) - pose.up * (0.1f * spec.scale),
                        yawRad, pitchRad, camDist, cx, cy, fovPx
                    )
                    val targetProj = worldToCamera(closestTarget, yawRad, pitchRad, camDist, cx, cy, fovPx)
                    if (beamOrigin != null && targetProj != null) {
                        val coneBaseLeft = Offset(targetProj.screen.x - 18f * beamStrength, targetProj.screen.y + 4f)
                        val coneBaseRight = Offset(targetProj.screen.x + 18f * beamStrength, targetProj.screen.y - 4f)
                        val conePath = Path().apply {
                            moveTo(beamOrigin.screen.x, beamOrigin.screen.y)
                            lineTo(coneBaseLeft.x, coneBaseLeft.y)
                            lineTo(coneBaseRight.x, coneBaseRight.y)
                            close()
                        }
                        drawPath(
                            path = conePath,
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    spec.trailColor.copy(alpha = 0.28f * beamStrength * if (isDiscovering) 1.35f else 0.85f),
                                    Color.Transparent
                                ),
                                start = beamOrigin.screen,
                                end = targetProj.screen
                            )
                        )
                    }
                }
            }
        }

        // 5. 3D Aerodynamic Glowing Wingtip / Tail Contrail Ribbons
        poses.forEach { (spec, _) ->
            val trailSegments = 16
            var prevL: ProjectedVec? = null
            var prevR: ProjectedVec? = null
            for (step in 0..trailSegments) {
                val age = step / trailSegments.toFloat()
                val sampleT = (flightProgress - age * 0.14f + 1f) % 1f
                val samplePose = evaluatePlanePose(spec, sampleT, bankGain)
                val leftTipWorld = samplePose.pos - samplePose.forward * (0.78f * spec.scale) - samplePose.right * (0.64f * spec.scale) + samplePose.up * (0.16f * spec.scale)
                val rightTipWorld = samplePose.pos - samplePose.forward * (0.78f * spec.scale) + samplePose.right * (0.64f * spec.scale) + samplePose.up * (0.16f * spec.scale)
                val pL = worldToCamera(leftTipWorld, yawRad, pitchRad, camDist, cx, cy, fovPx)
                val pR = worldToCamera(rightTipWorld, yawRad, pitchRad, camDist, cx, cy, fovPx)
                val alpha = (1f - age).pow(1.75f) * (if (isDiscovering) 0.72f else 0.44f)
                val strokeW = (1f - age) * (3.6f * spec.scale / 0.45f)
                if (prevL != null && pL != null) {
                    drawLine(
                        color = spec.trailColor.copy(alpha = alpha),
                        start = prevL.screen,
                        end = pL.screen,
                        strokeWidth = strokeW.coerceAtLeast(0.8f),
                        cap = StrokeCap.Round
                    )
                }
                if (prevR != null && pR != null) {
                    drawLine(
                        color = spec.trailColor.copy(alpha = alpha),
                        start = prevR.screen,
                        end = pR.screen,
                        strokeWidth = strokeW.coerceAtLeast(0.8f),
                        cap = StrokeCap.Round
                    )
                }
                prevL = pL
                prevR = pR
            }
        }

        // 6. Blender-Style Low-Poly 3D Origami Paper Airplane Triangular Mesh Pipeline (Z-sorted!)
        val allFacets = ArrayList<OrigamiFacet>(poses.size * 8)

        poses.forEach { (spec, pose) ->
            fun toWorld(lx: Float, ly: Float, lz: Float): Vec3 =
                pose.pos +
                    pose.right * (lx * spec.scale) +
                    pose.up * (ly * spec.scale) +
                    pose.forward * (lz * spec.scale)

            // True 3D Origami Paper Airplane Mesh Vertices
            val nose = toWorld(0f, 0.03f, 1.18f)
            val tailValley = toWorld(0f, -0.02f, -0.82f)
            val keelTail = toWorld(0f, -0.32f, -0.58f)
            val leftCrease = toWorld(-0.18f, 0.09f, -0.78f)
            val rightCrease = toWorld(0.18f, 0.09f, -0.78f)
            val leftWingTip = toWorld(-0.82f, 0.22f, -0.94f)
            val rightWingTip = toWorld(0.82f, 0.22f, -0.94f)
            val leftWingMid = toWorld(-0.46f, 0.14f, -0.14f)
            val rightWingMid = toWorld(0.46f, 0.14f, -0.14f)
            val leftWinglet = toWorld(-0.88f, 0.36f, -0.98f)
            val rightWinglet = toWorld(0.88f, 0.36f, -0.98f)

            fun buildFacet(
                a: Vec3,
                b: Vec3,
                c: Vec3,
                litColor: Color,
                darkColor: Color,
                edgeTint: Color,
                drawLeadingEdge: Boolean
            ): OrigamiFacet? {
                val pa = worldToCamera(a, yawRad, pitchRad, camDist, cx, cy, fovPx) ?: return null
                val pb = worldToCamera(b, yawRad, pitchRad, camDist, cx, cy, fovPx) ?: return null
                val pc = worldToCamera(c, yawRad, pitchRad, camDist, cx, cy, fovPx) ?: return null

                val normal = (b - a).cross(c - a).normalized()
                // Two-sided paper illumination + directional sun highlight
                val sunFacing = ((normal.dot(sunDir) + 1f) * 0.5f).coerceIn(0f, 1f)
                val paperGrazing = abs(normal.dot(sunDir))
                val brightness = (0.34f + 0.44f * sunFacing + 0.22f * paperGrazing).coerceIn(0f, 1f)
                val shaded = lerp(darkColor, litColor, brightness)

                val avgCamZ = (pa.camZ + pb.camZ + pc.camZ) / 3f
                return OrigamiFacet(
                    p0 = pa.screen,
                    p1 = pb.screen,
                    p2 = pc.screen,
                    depth = avgCamZ,
                    fillColor = shaded,
                    edgeColor = edgeTint,
                    drawLeadingEdge = drawLeadingEdge
                )
            }

            // 8 Triangular Facets forming the folded 3D origami craft
            listOfNotNull(
                // Underside Central Keel Blade (gives unmistakable paper-plane side profile)
                buildFacet(nose, tailValley, keelTail, spec.wingTrim, Color(0xFF0B2239), spec.wingTrim.copy(alpha = 0.7f), true),
                // Left Inner Wing Fold
                buildFacet(nose, leftCrease, tailValley, spec.shadedPaper, Color(0xFF475569), Color.White.copy(alpha = 0.45f), false),
                // Right Inner Wing Fold
                buildFacet(nose, tailValley, rightCrease, spec.shadedPaper, Color(0xFF475569), Color.White.copy(alpha = 0.45f), false),
                // Left Main Swept Wing
                buildFacet(nose, leftWingTip, leftCrease, spec.primaryPaper, spec.shadedPaper, Color.White.copy(alpha = 0.78f), true),
                // Right Main Swept Wing
                buildFacet(nose, rightCrease, rightWingTip, spec.primaryPaper, spec.shadedPaper, Color.White.copy(alpha = 0.78f), true),
                // Left Wingtip Fin Trim
                buildFacet(leftWingMid, leftWinglet, leftWingTip, spec.wingTrim, spec.shadedPaper, Color.White.copy(alpha = 0.65f), false),
                // Right Wingtip Fin Trim
                buildFacet(rightWingMid, rightWingTip, rightWinglet, spec.wingTrim, spec.shadedPaper, Color.White.copy(alpha = 0.65f), false)
            ).forEach { allFacets.add(it) }
        }

        // Back-to-front Z-sort (largest camZ drawn first)
        allFacets.sortByDescending { it.depth }
        allFacets.forEach { facet ->
            val tri = Path().apply {
                moveTo(facet.p0.x, facet.p0.y)
                lineTo(facet.p1.x, facet.p1.y)
                lineTo(facet.p2.x, facet.p2.y)
                close()
            }
            drawPath(path = tri, color = facet.fillColor)
            drawPath(
                path = tri,
                color = facet.edgeColor.copy(alpha = 0.52f),
                style = Stroke(width = 1.15f, join = StrokeJoin.Round)
            )
            if (facet.drawLeadingEdge) {
                drawLine(
                    color = facet.edgeColor,
                    start = facet.p0,
                    end = facet.p1,
                    strokeWidth = 1.85f,
                    cap = StrokeCap.Round
                )
            }
        }

        // 7. Interactive Supersonic Tap Wave Pulse when user taps the sky
        val elapsedSinceTap = System.currentTimeMillis() - lastFlareTapTime
        if (elapsedSinceTap in 0..900) {
            val leadPose = poses.firstOrNull()?.second
            val leadProj = leadPose?.let { worldToCamera(it.pos, yawRad, pitchRad, camDist, cx, cy, fovPx) }
            if (leadProj != null) {
                val p = (elapsedSinceTap / 900f).coerceIn(0f, 1f)
                drawCircle(
                    color = activeGlow.copy(alpha = (1f - p) * 0.75f),
                    radius = 18f + p * 120f,
                    center = leadProj.screen,
                    style = Stroke(width = 3f * (1f - p * 0.5f))
                )
            }
        }
    }
}

private fun DrawScope.draw3DTerrainRing(
    center: Vec3,
    radius: Float,
    color: Color,
    strokeWidth: Float,
    yawRad: Float,
    pitchRad: Float,
    camDist: Float,
    cx: Float,
    cy: Float,
    fovPx: Float
) {
    val segs = 22
    var prev: ProjectedVec? = null
    for (s in 0..segs) {
        val a = (s.toFloat() / segs) * (2f * PI.toFloat())
        val wx = center.x + radius * cos(a)
        val wz = center.z + radius * sin(a)
        val wy = terrainElevation(wx, wz) + 0.015f
        val proj = worldToCamera(Vec3(wx, wy, wz), yawRad, pitchRad, camDist, cx, cy, fovPx)
        if (prev != null && proj != null) {
            drawLine(
                color = color,
                start = prev.screen,
                end = proj.screen,
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
        }
        prev = proj
    }
}
