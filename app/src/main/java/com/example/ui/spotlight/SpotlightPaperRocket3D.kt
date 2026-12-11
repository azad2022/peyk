package com.example.ui.spotlight

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal const val ROCKET_IMPACT_FRACTION = 0.54f
internal const val CARD_REVEAL_FRACTION = 0.56f

internal class RocketVec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: RocketVec3) = RocketVec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: RocketVec3) = RocketVec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = RocketVec3(x * s, y * s, z * s)
    fun dot(o: RocketVec3): Float = x * o.x + y * o.y + z * o.z
    fun cross(o: RocketVec3): RocketVec3 = RocketVec3(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x
    )
    fun normalized(): RocketVec3 {
        val len = sqrt(x * x + y * y + z * z).coerceAtLeast(1e-5f)
        return RocketVec3(x / len, y / len, z / len)
    }
}

class PooledFacet {
    var p0 = Offset.Zero
    var p1 = Offset.Zero
    var p2 = Offset.Zero
    var depth = 0f
    var fill = Color.White
    var edge = Color.White
    var drawLeading = false
}

internal data class ShatterShardSeed(
    val dirX: Float,
    val dirY: Float,
    val dirZ: Float,
    val speedPx: Float,
    val sizePx: Float,
    val spinX: Float,
    val spinY: Float,
    val spinZ: Float,
    val initAngle: Float,
    val colorRole: Int
)

/**
 * Reusable zero-allocation draw buffer holding pre-allocated triangle facets,
 * shatter shards, contrail points, and a single reusable Path.
 */
class RocketStageScratchBuffer {
    internal val facets = Array(7) { PooledFacet() }
    internal val trailOffsets = Array(14) { Offset.Zero }
    internal val trailAlphas = FloatArray(14)
    internal val trailWidths = FloatArray(14)
    internal val reusablePath = Path()

    internal val shards: Array<ShatterShardSeed> = Array(20) { i ->
        val angle = (i * 137.508f) * (PI / 180.0)
        val tier = (i % 4) / 3f
        val radFactor = 0.55f + 0.45f * ((i * 29) % 11) / 10f
        ShatterShardSeed(
            dirX = cos(angle).toFloat() * radFactor,
            dirY = sin(angle).toFloat() * radFactor - 0.25f,
            dirZ = (((i * 7) % 13) - 6) / 6f * 0.65f,
            speedPx = 115f + tier * 145f,
            sizePx = 14f + (i % 3) * 6f,
            spinX = (if (i % 2 == 0) 1f else -1f) * (4.5f + (i % 5) * 1.4f),
            spinY = (if (i % 3 == 0) -1f else 1f) * (5.2f + (i % 4) * 1.6f),
            spinZ = (if (i % 2 == 0) 1f else -1f) * (6.0f + (i % 6)),
            initAngle = i * 0.48f,
            colorRole = i % 3
        )
    }

    internal val sparks: Array<ShatterShardSeed> = Array(14) { i ->
        val angle = (i * (360f / 14f) + 12f) * (PI / 180.0)
        ShatterShardSeed(
            dirX = cos(angle).toFloat(),
            dirY = sin(angle).toFloat(),
            dirZ = 0f,
            speedPx = 90f + (i % 4) * 42f,
            sizePx = 3.2f + (i % 3) * 1.6f,
            spinX = 0f,
            spinY = 0f,
            spinZ = 0f,
            initAngle = 0f,
            colorRole = i % 2
        )
    }
}

/**
 * Evaluates the 3D quadratic Bezier flight curve from launch point (or previous target)
 * soaring out toward the viewer in +Z and diving onto the new target center.
 */
internal fun evaluateRocketArcPoint(
    start2D: Offset,
    target2D: Offset,
    viewportWidth: Float,
    viewportHeight: Float,
    flightU: Float
): RocketVec3 {
    val u = flightU.coerceIn(0f, 1f)
    // Eased progress: brisk launch & accelerating dive onto target
    val e = u * u * (2.2f - 1.2f * u)

    val p0 = RocketVec3(start2D.x, start2D.y, 180f)
    val p2 = RocketVec3(target2D.x, target2D.y, 0f)

    val midX = (start2D.x + target2D.x) * 0.5f
    val midY = (start2D.y + target2D.y) * 0.5f
    val dx = target2D.x - start2D.x
    val dy = target2D.y - start2D.y
    val dist = sqrt(dx * dx + dy * dy).coerceAtLeast(80f)
    // Arc upward toward screen center and pop outward in +Z toward the camera
    val arcLift = -(dist * 0.34f).coerceIn(110f, viewportHeight * 0.28f)
    val sideSwirl = if (midX > viewportWidth * 0.5f) -dist * 0.18f else dist * 0.18f
    val p1 = RocketVec3(
        x = (midX + sideSwirl).coerceIn(48f, (viewportWidth - 48f).coerceAtLeast(49f)),
        y = (midY + arcLift).coerceAtLeast(64f),
        z = 440f
    )

    val inv = 1f - e
    return p0 * (inv * inv) + p1 * (2f * inv * e) + p2 * (e * e)
}

private fun project3D(
    world: RocketVec3,
    targetCenter: Offset,
    perspectiveDist: Float = 960f
): Pair<Offset, Float> {
    val depth = (perspectiveDist - world.z).coerceAtLeast(180f)
    val scale = perspectiveDist / depth
    val sx = targetCenter.x + (world.x - targetCenter.x) * scale
    val sy = targetCenter.y + (world.y - targetCenter.y) * scale
    return Offset(sx, sy) to depth
}

internal fun DrawScope.drawOrigamiPaperRocketMesh(
    centerWorld: RocketVec3,
    forward: RocketVec3,
    right: RocketVec3,
    up: RocketVec3,
    modelScale: Float,
    projectionPivot: Offset,
    accent: Color,
    trimColor: Color,
    buffer: RocketStageScratchBuffer,
    paperLight: Color = Color(0xFFF8FAFC),
    paperShade: Color = Color(0xFFDBEAFE),
    paperEdge: Color = Color.White
) {
    val sunDir = RocketVec3(-0.35f, -0.75f, 0.56f).normalized()

    fun worldVertex(lx: Float, ly: Float, lz: Float): RocketVec3 =
        centerWorld + right * (lx * modelScale) + up * (ly * modelScale) + forward * (lz * modelScale)

    val nose = worldVertex(0f, 0.03f, 1.25f)
    val tailValley = worldVertex(0f, -0.02f, -0.82f)
    val keelTail = worldVertex(0f, -0.34f, -0.58f)
    val leftCrease = worldVertex(-0.18f, 0.10f, -0.78f)
    val rightCrease = worldVertex(0.18f, 0.10f, -0.78f)
    val leftWingTip = worldVertex(-0.84f, 0.22f, -0.95f)
    val rightWingTip = worldVertex(0.84f, 0.22f, -0.95f)
    val leftWingMid = worldVertex(-0.46f, 0.14f, -0.14f)
    val rightWingMid = worldVertex(0.46f, 0.14f, -0.14f)
    val leftWinglet = worldVertex(-0.90f, 0.38f, -0.98f)
    val rightWinglet = worldVertex(0.90f, 0.38f, -0.98f)

    fun populateFacet(
        slot: Int,
        a: RocketVec3,
        b: RocketVec3,
        c: RocketVec3,
        litColor: Color,
        darkColor: Color,
        edgeColor: Color,
        drawLeading: Boolean
    ) {
        val f = buffer.facets[slot]
        val pa = project3D(a, projectionPivot)
        val pb = project3D(b, projectionPivot)
        val pc = project3D(c, projectionPivot)
        val normal = (b - a).cross(c - a).normalized()
        val sunDot = ((normal.dot(sunDir) + 1f) * 0.5f).coerceIn(0f, 1f)
        val grazing = abs(normal.dot(sunDir))
        val light = (0.38f + 0.42f * sunDot + 0.20f * grazing).coerceIn(0f, 1f)

        f.p0 = pa.first
        f.p1 = pb.first
        f.p2 = pc.first
        f.depth = (pa.second + pb.second + pc.second) / 3f
        f.fill = lerp(darkColor, litColor, light)
        f.edge = edgeColor
        f.drawLeading = drawLeading
    }

    val slateShade = Color(0xFF475569)

    populateFacet(0, nose, tailValley, keelTail, trimColor, Color(0xFF0C4A6E), trimColor, true)
    populateFacet(1, nose, leftCrease, tailValley, paperShade, slateShade, paperEdge.copy(alpha = 0.55f), false)
    populateFacet(2, nose, tailValley, rightCrease, paperShade, slateShade, paperEdge.copy(alpha = 0.55f), false)
    populateFacet(3, nose, leftWingTip, leftCrease, paperLight, paperShade, paperEdge, true)
    populateFacet(4, nose, rightCrease, rightWingTip, paperLight, paperShade, paperEdge, true)
    populateFacet(5, leftWingMid, leftWinglet, leftWingTip, accent, paperShade, trimColor, false)
    populateFacet(6, rightWingMid, rightWingTip, rightWinglet, accent, paperShade, trimColor, false)

    for (i in 1 until buffer.facets.size) {
        val key = buffer.facets[i]
        var j = i - 1
        while (j >= 0 && buffer.facets[j].depth < key.depth) {
            buffer.facets[j + 1] = buffer.facets[j]
            j--
        }
        buffer.facets[j + 1] = key
    }

    val tri = buffer.reusablePath
    for (facet in buffer.facets) {
        tri.reset()
        tri.moveTo(facet.p0.x, facet.p0.y)
        tri.lineTo(facet.p1.x, facet.p1.y)
        tri.lineTo(facet.p2.x, facet.p2.y)
        tri.close()
        drawPath(path = tri, color = facet.fill)
        drawPath(
            path = tri,
            color = facet.edge.copy(alpha = 0.70f),
            style = Stroke(width = 1.45f, join = StrokeJoin.Round)
        )
        if (facet.drawLeading) {
            drawLine(
                color = facet.edge,
                start = facet.p0,
                end = facet.p1,
                strokeWidth = 2.0f,
                cap = StrokeCap.Round
            )
        }
    }
}

internal fun DrawScope.drawSpotlightPaperRocketSequence(
    progress: Float,
    launchOrigin: Offset,
    targetCenter: Offset,
    accent: Color,
    buffer: RocketStageScratchBuffer
) {
    val w = size.width
    val h = size.height
    val glowCyan = Color(0xFF38BDF8)

    if (progress < ROCKET_IMPACT_FRACTION) {
        val flightU = (progress / ROCKET_IMPACT_FRACTION).coerceIn(0f, 1f)

        // Pre-strike target lock reticle on destination
        val lockProgress = ((flightU - 0.25f) / 0.75f).coerceIn(0f, 1f)
        if (lockProgress > 0f) {
            val lockR = 44f * (1.5f - 0.65f * lockProgress)
            drawCircle(
                color = glowCyan.copy(alpha = 0.45f * lockProgress),
                radius = lockR,
                center = targetCenter,
                style = Stroke(width = 2.4f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.65f * lockProgress),
                radius = 6f * lockProgress,
                center = targetCenter
            )
        }

        // Compute 3D Aerodynamic Contrail along flight path (zero allocations via pre-sized arrays)
        val trailSteps = buffer.trailOffsets.size
        for (i in 0 until trailSteps) {
            val age = i / (trailSteps - 1f)
            val sampleU = (flightU - age * 0.26f).coerceAtLeast(0f)
            val pt3 = evaluateRocketArcPoint(launchOrigin, targetCenter, w, h, sampleU)
            val (proj, _) = project3D(pt3, targetCenter)
            buffer.trailOffsets[i] = proj
            buffer.trailAlphas[i] = (1f - age).pow(1.6f) * 0.78f
            buffer.trailWidths[i] = (1f - age) * 7.5f + 1.2f
        }
        for (i in 0 until trailSteps - 1) {
            if (buffer.trailOffsets[i] != buffer.trailOffsets[i + 1]) {
                drawLine(
                    color = accent.copy(alpha = buffer.trailAlphas[i]),
                    start = buffer.trailOffsets[i],
                    end = buffer.trailOffsets[i + 1],
                    strokeWidth = buffer.trailWidths[i],
                    cap = StrokeCap.Round
                )
            }
        }

        // Compute 3D Airplane Frenet-Serret Frame (+Z forward, +Y up, +X right)
        val eps = 0.014f
        val pPrev = evaluateRocketArcPoint(launchOrigin, targetCenter, w, h, (flightU - eps).coerceAtLeast(0f))
        val pCurr = evaluateRocketArcPoint(launchOrigin, targetCenter, w, h, flightU)
        val pNext = evaluateRocketArcPoint(launchOrigin, targetCenter, w, h, (flightU + eps).coerceAtMost(1f))

        val forward = (pNext - pPrev).normalized()
        val accel = (pNext - pCurr * 2f + pPrev) * (1f / (eps * eps))
        val lateral = accel - forward * accel.dot(forward)
        // Screen-space upward is -Y; bank smoothly into turns
        val upHint = (RocketVec3(0f, -1f, 0.35f) + lateral * 0.0012f).normalized()
        val right = forward.cross(upHint).normalized()
        val up = right.cross(forward).normalized()

        val modelScale = 44f * (1f + 0.12f * sin(flightU * PI.toFloat()))
        drawOrigamiPaperRocketMesh(
            centerWorld = pCurr,
            forward = forward,
            right = right,
            up = up,
            modelScale = modelScale,
            projectionPivot = targetCenter,
            accent = accent,
            trimColor = glowCyan,
            buffer = buffer
        )
    } else {
        // Phase 2: Kinetic Impact Flash + Expanding Shockwaves + 3D Tumbling Origami Shards Shatter!
        val shatterS = ((progress - ROCKET_IMPACT_FRACTION) / (1f - ROCKET_IMPACT_FRACTION)).coerceIn(0f, 1f)
        val fadeOut = (1f - shatterS).pow(1.25f)

        // Bright initial impact core flash (0.0 -> 0.35 of shatter)
        if (shatterS < 0.38f) {
            val flashP = 1f - (shatterS / 0.38f)
            drawCircle(
                color = Color.White.copy(alpha = 0.90f * flashP),
                radius = 12f + (1f - flashP) * 44f,
                center = targetCenter
            )
            drawCircle(
                color = glowCyan.copy(alpha = 0.65f * flashP),
                radius = 24f + (1f - flashP) * 68f,
                center = targetCenter
            )
        }

        // Dual concentric energy shockwaves
        val wave1R = 16f + shatterS * 155f
        drawCircle(
            color = glowCyan.copy(alpha = fadeOut * 0.85f),
            radius = wave1R,
            center = targetCenter,
            style = Stroke(width = (5.5f * (1f - shatterS * 0.7f)).coerceAtLeast(1f))
        )
        val wave2S = ((shatterS - 0.10f) / 0.90f).coerceIn(0f, 1f)
        if (wave2S > 0f) {
            drawCircle(
                color = accent.copy(alpha = (1f - wave2S) * 0.7f),
                radius = 12f + wave2S * 110f,
                center = targetCenter,
                style = Stroke(width = (3.5f * (1f - wave2S * 0.6f)).coerceAtLeast(1f))
            )
        }

        // 20 Pre-allocated 3D Shattered Origami Paper Triangles tumbling outward with gravity
        val gravity = 155f
        val path = buffer.reusablePath
        for (shard in buffer.shards) {
            val distGain = shatterS * (1.15f - 0.28f * shatterS)
            val px = targetCenter.x + shard.dirX * shard.speedPx * distGain
            val py = targetCenter.y + shard.dirY * shard.speedPx * distGain + gravity * shatterS * shatterS
            val pz = shard.dirZ * 260f * distGain

            val pScale = 920f / (920f - pz).coerceAtLeast(220f)
            val rX = shard.initAngle + shard.spinX * shatterS
            val rY = shard.initAngle * 0.7f + shard.spinY * shatterS
            val rZ = shard.initAngle * 1.3f + shard.spinZ * shatterS

            // Transform 3 local triangle vertices in 3D space (zero allocations!)
            val sSize = shard.sizePx * pScale * (1f - 0.25f * shatterS)
            val cosY = cos(rY)
            val sinY = sin(rY)
            val cosX = cos(rX)
            val sinX = sin(rX)
            val cosZ = cos(rZ)
            val sinZ = sin(rZ)

            fun xformX(lx: Float, ly: Float): Float {
                val x1 = lx * cosZ - ly * sinZ
                val y1 = lx * sinZ + ly * cosZ
                val y2 = y1 * cosX
                val z2 = y1 * sinX
                val x3 = x1 * cosY + z2 * sinY
                return px + x3 * sSize
            }

            fun xformY(lx: Float, ly: Float): Float {
                val x1 = lx * cosZ - ly * sinZ
                val y1 = lx * sinZ + ly * cosZ
                val y2 = y1 * cosX
                return py + y2 * sSize
            }

            val v0x = xformX(0f, -0.95f)
            val v0y = xformY(0f, -0.95f)
            val v1x = xformX(-0.72f, 0.65f)
            val v1y = xformY(-0.72f, 0.65f)
            val v2x = xformX(0.68f, 0.45f)
            val v2y = xformY(0.68f, 0.45f)

            val shadeMix = (0.35f + 0.65f * abs(cosX * cosY)).coerceIn(0f, 1f)
            val baseColor = when (shard.colorRole) {
                0 -> lerp(Color(0xFF94A3B8), Color(0xFFF8FAFC), shadeMix)
                1 -> lerp(Color(0xFF0284C7), glowCyan, shadeMix)
                else -> lerp(accent.copy(alpha = 0.8f), Color(0xFFE0F2FE), shadeMix)
            }.copy(alpha = fadeOut)

            path.reset()
            path.moveTo(v0x, v0y)
            path.lineTo(v1x, v1y)
            path.lineTo(v2x, v2y)
            path.close()
            drawPath(path = path, color = baseColor)
            drawPath(
                path = path,
                color = Color.White.copy(alpha = fadeOut * 0.65f),
                style = Stroke(width = 1.1f, join = StrokeJoin.Round)
            )
        }

        // 14 Bright Embers scattering off target
        for (spark in buffer.sparks) {
            val ex = targetCenter.x + spark.dirX * spark.speedPx * shatterS
            val ey = targetCenter.y + spark.dirY * spark.speedPx * shatterS + 40f * shatterS * shatterS
            val color = if (spark.colorRole == 0) glowCyan else Color.White
            drawCircle(
                color = color.copy(alpha = fadeOut),
                radius = spark.sizePx * (1f - shatterS * 0.5f),
                center = Offset(ex, ey)
            )
        }
    }
}
