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

internal const val ROCKET_IMPACT_FRACTION = 0.48f
internal const val CARD_REVEAL_FRACTION = 0.50f

internal class RocketVec3(var x: Float, var y: Float, var z: Float) {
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

internal class MutableRocketVec3(
    var x: Float = 0f,
    var y: Float = 0f,
    var z: Float = 0f
) {
    fun set(nx: Float, ny: Float, nz: Float): MutableRocketVec3 {
        x = nx
        y = ny
        z = nz
        return this
    }
}

/**
 * Reusable zero-allocation draw buffer holding pre-allocated triangle facets,
 * vertices, shatter shards, contrail points, and a single reusable Path.
 */
class RocketStageScratchBuffer {
    internal val facets = Array(7) { PooledFacet() }
    internal val verts = Array(11) { MutableRocketVec3() }
    internal val trailOffsets = Array(14) { Offset.Zero }
    internal val trailAlphas = FloatArray(14)
    internal val trailWidths = FloatArray(14)
    internal val reusablePath = Path()
    internal val arcStart = MutableRocketVec3()
    internal val arcMid = MutableRocketVec3()
    internal val arcTarget = MutableRocketVec3()
    internal val pPrev = MutableRocketVec3()
    internal val pCurr = MutableRocketVec3()
    internal val pNext = MutableRocketVec3()
    internal val samplePt = MutableRocketVec3()
    internal val forwardVec = MutableRocketVec3()
    internal val accelVec = MutableRocketVec3()
    internal val lateralVec = MutableRocketVec3()
    internal val upHintVec = MutableRocketVec3()
    internal val rightVec = MutableRocketVec3()
    internal val upVec = MutableRocketVec3()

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
internal fun evaluateRocketArcPointInto(
    out: MutableRocketVec3,
    start2D: Offset,
    target2D: Offset,
    viewportWidth: Float,
    viewportHeight: Float,
    flightU: Float
): MutableRocketVec3 {
    val u = flightU.coerceIn(0f, 1f)
    val e = u * u * (2.2f - 1.2f * u)

    val p0x = start2D.x
    val p0y = start2D.y
    val p0z = 180f

    val p2x = target2D.x
    val p2y = target2D.y
    val p2z = 0f

    val midX = (p0x + p2x) * 0.5f
    val midY = (p0y + p2y) * 0.5f
    val dx = p2x - p0x
    val dy = p2y - p0y
    val dist = sqrt(dx * dx + dy * dy).coerceAtLeast(80f)
    val arcLift = -(dist * 0.34f).coerceIn(110f, viewportHeight * 0.28f)
    val sideSwirl = if (midX > viewportWidth * 0.5f) -dist * 0.18f else dist * 0.18f
    val p1x = (midX + sideSwirl).coerceIn(48f, (viewportWidth - 48f).coerceAtLeast(49f))
    val p1y = (midY + arcLift).coerceAtLeast(64f)
    val p1z = 440f

    val inv = 1f - e
    val w0 = inv * inv
    val w1 = 2f * inv * e
    val w2 = e * e
    return out.set(
        p0x * w0 + p1x * w1 + p2x * w2,
        p0y * w0 + p1y * w1 + p2y * w2,
        p0z * w0 + p1z * w1 + p2z * w2
    )
}

internal fun evaluateRocketArcPoint(
    start2D: Offset,
    target2D: Offset,
    viewportWidth: Float,
    viewportHeight: Float,
    flightU: Float
): RocketVec3 {
    val tmp = MutableRocketVec3()
    evaluateRocketArcPointInto(tmp, start2D, target2D, viewportWidth, viewportHeight, flightU)
    return RocketVec3(tmp.x, tmp.y, tmp.z)
}

private val ROCKET_SUN_DIR = RocketVec3(-0.35f, -0.75f, 0.56f).normalized()
private val ROCKET_SLATE_SHADE = Color(0xFF475569)
private val ROCKET_FACET_STROKE = Stroke(width = 1.45f, join = StrokeJoin.Round)
private val ROCKET_KEEL_DARK = Color(0xFF0C4A6E)
private val ROCKET_LOCK_RETICLE_STROKE = Stroke(width = 2.4f)
private val ROCKET_SHARD_EDGE_STROKE = Stroke(width = 1.1f, join = StrokeJoin.Round)
private val ROCKET_GLOW_CYAN = Color(0xFF38BDF8)
private val ROCKET_SHARD_LIGHT = Color(0xFFF8FAFC)
private val ROCKET_SHARD_SLATE = Color(0xFF94A3B8)
private val ROCKET_SHARD_BLUE_DARK = Color(0xFF0284C7)
private val ROCKET_SHARD_BLUE_LIGHT = Color(0xFFE0F2FE)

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
    drawOrigamiPaperRocketMesh(
        centerWorld = buffer.pCurr.set(centerWorld.x, centerWorld.y, centerWorld.z),
        forward = buffer.forwardVec.set(forward.x, forward.y, forward.z),
        right = buffer.rightVec.set(right.x, right.y, right.z),
        up = buffer.upVec.set(up.x, up.y, up.z),
        modelScale = modelScale,
        projectionPivot = projectionPivot,
        accent = accent,
        trimColor = trimColor,
        buffer = buffer,
        paperLight = paperLight,
        paperShade = paperShade,
        paperEdge = paperEdge
    )
}

internal fun DrawScope.drawOrigamiPaperRocketMesh(
    centerWorld: MutableRocketVec3,
    forward: MutableRocketVec3,
    right: MutableRocketVec3,
    up: MutableRocketVec3,
    modelScale: Float,
    projectionPivot: Offset,
    accent: Color,
    trimColor: Color,
    buffer: RocketStageScratchBuffer,
    paperLight: Color = Color(0xFFF8FAFC),
    paperShade: Color = Color(0xFFDBEAFE),
    paperEdge: Color = Color.White
) {
    val perspectiveDist = 960f

    fun worldVertex(slot: Int, lx: Float, ly: Float, lz: Float): MutableRocketVec3 {
        val sx = lx * modelScale
        val sy = ly * modelScale
        val sz = lz * modelScale
        return buffer.verts[slot].set(
            centerWorld.x + right.x * sx + up.x * sy + forward.x * sz,
            centerWorld.y + right.y * sx + up.y * sy + forward.y * sz,
            centerWorld.z + right.z * sx + up.z * sy + forward.z * sz
        )
    }

    val nose = worldVertex(0, 0f, 0.03f, 1.25f)
    val tailValley = worldVertex(1, 0f, -0.02f, -0.82f)
    val keelTail = worldVertex(2, 0f, -0.34f, -0.58f)
    val leftCrease = worldVertex(3, -0.18f, 0.10f, -0.78f)
    val rightCrease = worldVertex(4, 0.18f, 0.10f, -0.78f)
    val leftWingTip = worldVertex(5, -0.84f, 0.22f, -0.95f)
    val rightWingTip = worldVertex(6, 0.84f, 0.22f, -0.95f)
    val leftWingMid = worldVertex(7, -0.46f, 0.14f, -0.14f)
    val rightWingMid = worldVertex(8, 0.46f, 0.14f, -0.14f)
    val leftWinglet = worldVertex(9, -0.90f, 0.38f, -0.98f)
    val rightWinglet = worldVertex(10, 0.90f, 0.38f, -0.98f)

    fun populateFacet(
        slot: Int,
        a: MutableRocketVec3,
        b: MutableRocketVec3,
        c: MutableRocketVec3,
        litColor: Color,
        darkColor: Color,
        edgeColor: Color,
        drawLeading: Boolean
    ) {
        val f = buffer.facets[slot]
        val da = (perspectiveDist - a.z).coerceAtLeast(180f)
        val sa = perspectiveDist / da
        f.p0 = Offset(projectionPivot.x + (a.x - projectionPivot.x) * sa, projectionPivot.y + (a.y - projectionPivot.y) * sa)

        val db = (perspectiveDist - b.z).coerceAtLeast(180f)
        val sb = perspectiveDist / db
        f.p1 = Offset(projectionPivot.x + (b.x - projectionPivot.x) * sb, projectionPivot.y + (b.y - projectionPivot.y) * sb)

        val dc = (perspectiveDist - c.z).coerceAtLeast(180f)
        val sc = perspectiveDist / dc
        f.p2 = Offset(projectionPivot.x + (c.x - projectionPivot.x) * sc, projectionPivot.y + (c.y - projectionPivot.y) * sc)

        val bax = b.x - a.x
        val bay = b.y - a.y
        val baz = b.z - a.z
        val cax = c.x - a.x
        val cay = c.y - a.y
        val caz = c.z - a.z
        val nx = bay * caz - baz * cay
        val ny = baz * cax - bax * caz
        val nz = bax * cay - bay * cax
        val nLen = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        val dotSun = (nx * ROCKET_SUN_DIR.x + ny * ROCKET_SUN_DIR.y + nz * ROCKET_SUN_DIR.z) / nLen
        val sunDot = ((dotSun + 1f) * 0.5f).coerceIn(0f, 1f)
        val grazing = abs(dotSun)
        val light = (0.38f + 0.42f * sunDot + 0.20f * grazing).coerceIn(0f, 1f)

        f.depth = (da + db + dc) / 3f
        f.fill = lerp(darkColor, litColor, light)
        f.edge = edgeColor
        f.drawLeading = drawLeading
    }

    populateFacet(0, nose, tailValley, keelTail, trimColor, ROCKET_KEEL_DARK, trimColor, true)
    populateFacet(1, nose, leftCrease, tailValley, paperShade, ROCKET_SLATE_SHADE, paperEdge.copy(alpha = 0.55f), false)
    populateFacet(2, nose, tailValley, rightCrease, paperShade, ROCKET_SLATE_SHADE, paperEdge.copy(alpha = 0.55f), false)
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
            style = ROCKET_FACET_STROKE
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
    if (progress >= 0.999f) return
    val w = size.width
    val h = size.height
    if (w <= 1f || h <= 1f) return
    val glowCyan = ROCKET_GLOW_CYAN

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
                style = ROCKET_LOCK_RETICLE_STROKE
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.65f * lockProgress),
                radius = 6f * lockProgress,
                center = targetCenter
            )
        }

        // Compute 3D Aerodynamic Contrail along flight path (zero heap allocations per frame)
        val trailSteps = buffer.trailOffsets.size
        val samplePt = buffer.samplePt
        for (i in 0 until trailSteps) {
            val age = i / (trailSteps - 1f)
            val sampleU = (flightU - age * 0.26f).coerceAtLeast(0f)
            evaluateRocketArcPointInto(samplePt, launchOrigin, targetCenter, w, h, sampleU)
            val depth = (960f - samplePt.z).coerceAtLeast(180f)
            val pScale = 960f / depth
            buffer.trailOffsets[i] = Offset(
                targetCenter.x + (samplePt.x - targetCenter.x) * pScale,
                targetCenter.y + (samplePt.y - targetCenter.y) * pScale
            )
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

        // Compute 3D Airplane Frenet-Serret Frame (+Z forward, +Y up, +X right) with zero allocations
        val eps = 0.014f
        val invEpsSq = 1f / (eps * eps)
        val pPrev = evaluateRocketArcPointInto(buffer.pPrev, launchOrigin, targetCenter, w, h, (flightU - eps).coerceAtLeast(0f))
        val pCurr = evaluateRocketArcPointInto(buffer.pCurr, launchOrigin, targetCenter, w, h, flightU)
        val pNext = evaluateRocketArcPointInto(buffer.pNext, launchOrigin, targetCenter, w, h, (flightU + eps).coerceAtMost(1f))

        val fwd = buffer.forwardVec.set(pNext.x - pPrev.x, pNext.y - pPrev.y, pNext.z - pPrev.z)
        val fwdLen = sqrt(fwd.x * fwd.x + fwd.y * fwd.y + fwd.z * fwd.z).coerceAtLeast(1e-5f)
        fwd.set(fwd.x / fwdLen, fwd.y / fwdLen, fwd.z / fwdLen)

        val accel = buffer.accelVec.set(
            (pNext.x - pCurr.x * 2f + pPrev.x) * invEpsSq,
            (pNext.y - pCurr.y * 2f + pPrev.y) * invEpsSq,
            (pNext.z - pCurr.z * 2f + pPrev.z) * invEpsSq
        )
        val accelDotFwd = accel.x * fwd.x + accel.y * fwd.y + accel.z * fwd.z
        val lateral = buffer.lateralVec.set(
            accel.x - fwd.x * accelDotFwd,
            accel.y - fwd.y * accelDotFwd,
            accel.z - fwd.z * accelDotFwd
        )
        val upHint = buffer.upHintVec.set(
            lateral.x * 0.0012f,
            -1f + lateral.y * 0.0012f,
            0.35f + lateral.z * 0.0012f
        )
        val upHintLen = sqrt(upHint.x * upHint.x + upHint.y * upHint.y + upHint.z * upHint.z).coerceAtLeast(1e-5f)
        upHint.set(upHint.x / upHintLen, upHint.y / upHintLen, upHint.z / upHintLen)

        val right = buffer.rightVec.set(
            fwd.y * upHint.z - fwd.z * upHint.y,
            fwd.z * upHint.x - fwd.x * upHint.z,
            fwd.x * upHint.y - fwd.y * upHint.x
        )
        val rightLen = sqrt(right.x * right.x + right.y * right.y + right.z * right.z).coerceAtLeast(1e-5f)
        right.set(right.x / rightLen, right.y / rightLen, right.z / rightLen)

        val up = buffer.upVec.set(
            right.y * fwd.z - right.z * fwd.y,
            right.z * fwd.x - right.x * fwd.z,
            right.x * fwd.y - right.y * fwd.x
        )
        val upLen = sqrt(up.x * up.x + up.y * up.y + up.z * up.z).coerceAtLeast(1e-5f)
        up.set(up.x / upLen, up.y / upLen, up.z / upLen)

        val modelScale = 44f * (1f + 0.12f * sin(flightU * PI.toFloat()))
        drawOrigamiPaperRocketMesh(
            centerWorld = pCurr,
            forward = fwd,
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
                0 -> lerp(ROCKET_SHARD_SLATE, ROCKET_SHARD_LIGHT, shadeMix)
                1 -> lerp(ROCKET_SHARD_BLUE_DARK, glowCyan, shadeMix)
                else -> lerp(accent.copy(alpha = 0.8f), ROCKET_SHARD_BLUE_LIGHT, shadeMix)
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
                style = ROCKET_SHARD_EDGE_STROKE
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
