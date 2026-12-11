package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.platform.LocalDensity
import com.example.games.NeonCity3DEngine
import com.example.games.NeonPilotStatus
import com.example.games.NeonRingKind
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

internal val NEON_SEAT_ACCENT_COLORS = arrayOf(
    Color(0xFF00E5FF), // Seat 0: Electric Cyan
    Color(0xFFFF3D71), // Seat 1: Neon Coral Rose
    Color(0xFF10B981), // Seat 2: Emerald Neon
    Color(0xFFFFCA3A)  // Seat 3: Cyber Gold
)

data class NeonCityThemeSpec(
    val titleFa: String,
    val skyTop: Color,
    val skyMid: Color,
    val skyBottom: Color,
    val sunTop: Color,
    val sunBottom: Color,
    val horizonGlow: Color,
    val gridColor: Color,
    val highwayColor: Color,
    val fogColor: Color,
    val accent1: Color,
    val accent2: Color,
    val accent3: Color,
    val accent4: Color,
    val bldgFront: Color,
    val bldgSide: Color,
    val bldgRoof: Color
)

val NEON_CITY_THEMES = listOf(
    NeonCityThemeSpec(
        titleFa = "طلای سایبری",
        skyTop = Color(0xFF050817),
        skyMid = Color(0xFF0E1B3A),
        skyBottom = Color(0xFF1B1442),
        sunTop = Color(0xFFFFE066),
        sunBottom = Color(0xFFFF2A85),
        horizonGlow = Color(0xFF38BDF8),
        gridColor = Color(0xFF1E4470),
        highwayColor = Color(0xFF00E5FF),
        fogColor = Color(0xFF101938),
        accent1 = Color(0xFFFFCA3A),
        accent2 = Color(0xFF00E5FF),
        accent3 = Color(0xFFFF2A85),
        accent4 = Color(0xFF10B981),
        bldgFront = Color(0xFF17223B),
        bldgSide = Color(0xFF0D1426),
        bldgRoof = Color(0xFF233256)
    ),
    NeonCityThemeSpec(
        titleFa = "شفق رنگین‌کمانی",
        skyTop = Color(0xFF07051A),
        skyMid = Color(0xFF1E1042),
        skyBottom = Color(0xFF0F2942),
        sunTop = Color(0xFF38BDF8),
        sunBottom = Color(0xFFA855F7),
        horizonGlow = Color(0xFFC084FC),
        gridColor = Color(0xFF4C1D95),
        highwayColor = Color(0xFFA855F7),
        fogColor = Color(0xFF16133B),
        accent1 = Color(0xFFEC4899),
        accent2 = Color(0xFF22D3EE),
        accent3 = Color(0xFFFACC15),
        accent4 = Color(0xFF34D399),
        bldgFront = Color(0xFF1D1640),
        bldgSide = Color(0xFF110C29),
        bldgRoof = Color(0xFF2E2260)
    ),
    NeonCityThemeSpec(
        titleFa = "سنت‌ویو نئون",
        skyTop = Color(0xFF0B0414),
        skyMid = Color(0xFF2B0E3B),
        skyBottom = Color(0xFF4A154B),
        sunTop = Color(0xFFFFCA3A),
        sunBottom = Color(0xFFF43F5E),
        horizonGlow = Color(0xFFF43F5E),
        gridColor = Color(0xFF6D28D9),
        highwayColor = Color(0xFFFFCA3A),
        fogColor = Color(0xFF240C33),
        accent1 = Color(0xFFF43F5E),
        accent2 = Color(0xFFFFCA3A),
        accent3 = Color(0xFF38BDF8),
        accent4 = Color(0xFFD946EF),
        bldgFront = Color(0xFF261238),
        bldgSide = Color(0xFF160924),
        bldgRoof = Color(0xFF381952)
    ),
    NeonCityThemeSpec(
        titleFa = "ماتریکس زمردی",
        skyTop = Color(0xFF020B08),
        skyMid = Color(0xFF07231A),
        skyBottom = Color(0xFF0E382B),
        sunTop = Color(0xFFA3E635),
        sunBottom = Color(0xFF059669),
        horizonGlow = Color(0xFF10B981),
        gridColor = Color(0xFF115E59),
        highwayColor = Color(0xFF34D399),
        fogColor = Color(0xFF071F17),
        accent1 = Color(0xFF34D399),
        accent2 = Color(0xFFA3E635),
        accent3 = Color(0xFF22D3EE),
        accent4 = Color(0xFFFACC15),
        bldgFront = Color(0xFF0F2921),
        bldgSide = Color(0xFF071712),
        bldgRoof = Color(0xFF173D31)
    )
)

internal const val SLOT_BUILDING = 0
internal const val SLOT_RING = 1
internal const val SLOT_RIVAL = 2
internal const val SLOT_CAR = 3
internal const val SLOT_PEDESTRIAN = 4

internal class NeonDrawableSlot {
    var kind = SLOT_BUILDING
    var dist = 0f
    var x = 0f
    var y = 0f
    var z = 0f
    var halfW = 0f
    var height = 0f
    var accentRole = 0
    var hasWindows = false
    var archStyle = 0
    var warmLitMix = 0.5f
    var hasBillboard = false
    var ringHit = false
    var ringKind = NeonRingKind.STANDARD
    var seat = 0
}

internal class NeonBurstSpark {
    var active = false
    var x = 0f; var y = 0f; var z = 0f
    var vx = 0f; var vy = 0f; var vz = 0f
    var life = 0f
    var color = Color.White
}

internal class NeonShockwave {
    var active = false
    var x = 0f; var y = 0f; var z = 0f
    var life = 0f
    var maxRadius = 38f
    var color = Color.White
}

internal class NeonFacet3D {
    var x0 = 0f; var y0 = 0f
    var x1 = 0f; var y1 = 0f
    var x2 = 0f; var y2 = 0f
    var depth = 0f
    var fill = Color.White
    var edge = Color.White
}

class NeonFlightRuntime(initialSeed: Int) {
    val frameTick = mutableLongStateOf(0L)

    var matchSeed = initialSeed
    var craftX = NeonCity3DEngine.corridorCenterX(0f, initialSeed)
    var craftY = 42f
    var craftZ = 0f
    var velX = 0f
    var velY = 0f
    var speed = 122f
    var camPitch = -0.04f
    var camRoll = 0f
    var camFov = 540f

    var isBoost = false
    var autoPilot = false
    var isThirdPerson = true
    var themeIndex = 0
    var matchEnded = false
    var crashedOut = false

    var score = 0
    var rings = 0
    var combo = 1
    var maxCombo = 1
    var hp = 3
    var nitroCharge = 60f
    var invulnTimer = 0f
    var nearMissCooldown = 0f
    var streetSkimCooldown = 0f
    var hitFlashAlpha = 0f
    var shakeMag = 0f
    var timeSec = 0f
    var fpsVal = 60

    val collectedRingIndices = HashSet<Int>(64)
    var lastCheckedRingIndex = 0
    var rivals: List<NeonPilotStatus> = emptyList()

    fun reset(seed: Int) {
        matchSeed = seed
        craftX = NeonCity3DEngine.corridorCenterX(0f, seed)
        craftY = 42f
        craftZ = 0f
        velX = 0f
        velY = 0f
        speed = 122f
        camPitch = -0.04f
        camRoll = 0f
        camFov = 540f
        crashedOut = false
        score = 0
        rings = 0
        combo = 1
        maxCombo = 1
        hp = 3
        nitroCharge = 60f
        invulnTimer = 1.6f
        nearMissCooldown = 0f
        streetSkimCooldown = 0f
        hitFlashAlpha = 0f
        shakeMag = 0f
        collectedRingIndices.clear()
        lastCheckedRingIndex = 0
    }
}

class NeonCityScratchBuffer {
    internal val slots = Array(460) { NeonDrawableSlot() }
    internal var slotCount = 0
    internal val path = Path()

    private var cachedThemeIdx = -1
    private var cachedW = -1f
    private var cachedH = -1f
    internal var cachedSkyBrush: Brush? = null
    internal var cachedSunBrush: Brush? = null
    internal var cachedAuraBrush: Brush? = null

    internal val starX = FloatArray(75) { i -> NeonCity3DEngine.hash(i.toFloat(), 1.3f) }
    internal val starY = FloatArray(75) { i -> NeonCity3DEngine.hash(i.toFloat(), 7.9f) * 0.48f }
    internal val starS = FloatArray(75) { i -> 1.0f + NeonCity3DEngine.hash(i.toFloat(), 3.1f) * 1.9f }
    internal val starTw = FloatArray(75) { i -> NeonCity3DEngine.hash(i.toFloat(), 9.2f) * (2f * PI.toFloat()) }

    internal val horizonSilhouette = FloatArray(28) { i ->
        14f + NeonCity3DEngine.hash(i.toFloat(), 41.7f) * 44f
    }

    internal val jetFacets = Array(7) { NeonFacet3D() }
    internal val sparks = Array(32) { NeonBurstSpark() }
    internal val shockwaves = Array(8) { NeonShockwave() }
    private var shockCursor = 0

    internal val trailL = Array(14) { Offset.Zero }
    internal val trailR = Array(14) { Offset.Zero }
    internal var trailHead = 0
    internal var trailFilled = 0

    internal var camX = 0f
    internal var camY = 42f
    internal var camZ = 0f
    internal var cosPitch = 1f
    internal var sinPitch = 0f
    internal var cosRoll = 1f
    internal var sinRoll = 0f
    internal var fovPx = 540f
    internal var halfW = 0f
    internal var horizonY = 0f

    internal var outX = 0f
    internal var outY = 0f
    internal var outScale = 1f
    internal var outZ = 1f

    internal fun ensureCachedBrushes(themeIdx: Int, th: NeonCityThemeSpec, w: Float, h: Float) {
        if (cachedThemeIdx == themeIdx && cachedW == w && cachedH == h && cachedSkyBrush != null) return
        cachedThemeIdx = themeIdx
        cachedW = w
        cachedH = h
        cachedSkyBrush = Brush.verticalGradient(
            colors = listOf(th.skyTop, th.skyMid, th.skyBottom, Color(0xFF040711)),
            startY = 0f,
            endY = h
        )
        val sunCenterY = h * 0.44f
        val sunR = minOf(w, h) * 0.16f
        cachedSunBrush = Brush.verticalGradient(
            colors = listOf(th.sunTop, th.sunBottom),
            startY = sunCenterY - sunR,
            endY = sunCenterY + sunR
        )
        cachedAuraBrush = Brush.radialGradient(
            colors = listOf(th.horizonGlow.copy(alpha = 0.38f), th.accent3.copy(alpha = 0.16f), Color.Transparent),
            center = Offset(w * 0.5f, h * 0.50f),
            radius = maxOf(w, h) * 0.48f
        )
    }

    internal fun spawnShockwave(x: Float, y: Float, z: Float, maxRadius: Float, color: Color) {
        val w = shockwaves[shockCursor]
        shockCursor = (shockCursor + 1) % shockwaves.size
        w.active = true
        w.x = x; w.y = y; w.z = z
        w.life = 1f
        w.maxRadius = maxRadius
        w.color = color
    }

    internal fun spawnRingBurst(rx: Float, ry: Float, rz: Float, burstColor: Color) {
        spawnShockwave(rx, ry, rz, 46f, burstColor)
        for (i in sparks.indices) {
            val s = sparks[i]
            val ang = (i / sparks.size.toFloat()) * (2f * PI.toFloat())
            s.active = true
            s.x = rx; s.y = ry; s.z = rz
            s.vx = cos(ang) * (32f + (i % 3) * 16f)
            s.vy = sin(ang) * (32f + (i % 3) * 16f)
            s.vz = -18f - (i % 4) * 12f
            s.life = 1f
            s.color = if (i % 2 == 0) burstColor else Color.White
        }
    }

    internal fun stepVfx(dt: Float) {
        for (s in sparks) {
            if (!s.active) continue
            s.x += s.vx * dt
            s.y += s.vy * dt
            s.z += s.vz * dt
            s.life -= dt * 1.65f
            if (s.life <= 0f) s.active = false
        }
        for (w in shockwaves) {
            if (!w.active) continue
            w.life -= dt * 1.9f
            if (w.life <= 0f) w.active = false
        }
    }

    internal fun prepareCamera(
        x: Float, y: Float, z: Float,
        pitch: Float, roll: Float, fov: Float,
        viewW: Float, viewH: Float
    ) {
        camX = x; camY = y; camZ = z
        cosPitch = cos(pitch); sinPitch = sin(pitch)
        cosRoll = cos(roll); sinRoll = sin(roll)
        val scaleBase = (minOf(viewW, viewH) / 600f).coerceIn(0.68f, 1.55f)
        fovPx = fov * scaleBase
        halfW = viewW * 0.5f
        horizonY = viewH * 0.50f
        slotCount = 0
    }

    internal fun project(wx: Float, wy: Float, wz: Float): Boolean {
        val dx = wx - camX
        val dy = wy - camY
        val dz = wz - camZ
        if (dz <= 4f) return false

        val ry = dy * cosPitch - dz * sinPitch
        val rz = dy * sinPitch + dz * cosPitch
        if (rz <= 4f) return false

        val rx = dx * cosRoll - ry * sinRoll
        val fy = dx * sinRoll + ry * cosRoll
        val s = fovPx / rz

        outX = halfW + rx * s
        outY = horizonY - fy * s
        outScale = s
        outZ = rz
        return true
    }

    internal fun pushBuilding(
        x: Float, z: Float, halfW: Float, height: Float,
        dist: Float, role: Int, hasWindows: Boolean,
        archStyle: Int, warmLitMix: Float, hasBillboard: Boolean
    ) {
        if (slotCount >= slots.size) return
        val s = slots[slotCount++]
        s.kind = SLOT_BUILDING
        s.x = x; s.y = 0f; s.z = z
        s.halfW = halfW; s.height = height
        s.dist = dist; s.accentRole = role; s.hasWindows = hasWindows
        s.archStyle = archStyle; s.warmLitMix = warmLitMix; s.hasBillboard = hasBillboard
    }

    internal fun pushRing(
        x: Float, y: Float, z: Float, radius: Float,
        dist: Float, hit: Boolean, ringKind: NeonRingKind
    ) {
        if (slotCount >= slots.size) return
        val s = slots[slotCount++]
        s.kind = SLOT_RING
        s.x = x; s.y = y; s.z = z
        s.halfW = radius; s.dist = dist
        s.ringHit = hit; s.ringKind = ringKind
    }

    internal fun pushRival(x: Float, y: Float, z: Float, dist: Float, seat: Int) {
        if (slotCount >= slots.size) return
        val s = slots[slotCount++]
        s.kind = SLOT_RIVAL
        s.x = x; s.y = y; s.z = z
        s.dist = dist; s.seat = seat
    }

    internal fun pushCar(x: Float, z: Float, dist: Float, colorIdx: Int, oncoming: Boolean) {
        if (slotCount >= slots.size) return
        val s = slots[slotCount++]
        s.kind = SLOT_CAR
        s.x = x; s.y = 0f; s.z = z
        s.dist = dist; s.seat = colorIdx; s.accentRole = if (oncoming) 1 else 0
    }

    internal fun pushPedestrian(x: Float, z: Float, dist: Float, coatIdx: Int, phaseSeed: Int) {
        if (slotCount >= slots.size) return
        val s = slots[slotCount++]
        s.kind = SLOT_PEDESTRIAN
        s.x = x; s.y = 0f; s.z = z
        s.dist = dist; s.seat = coatIdx; s.accentRole = phaseSeed
    }
}

internal const val MAX_DRAW_DIST = 780f

@Composable
fun NeonCity3DViewport(
    runtime: NeonFlightRuntime,
    scratch: NeonCityScratchBuffer,
    onSteerDrag: (dx: Float, dy: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density.coerceAtLeast(1f)
    Canvas(
        modifier = modifier.pointerInput(density) {
            detectDragGestures { change, dragAmount ->
                change.consume()
                onSteerDrag(dragAmount.x / density, dragAmount.y / density)
            }
        }
    ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = runtime.frameTick.longValue

        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas

        val themeIdx = runtime.themeIndex % NEON_CITY_THEMES.size
        val th = NEON_CITY_THEMES[themeIdx]
        scratch.ensureCachedBrushes(themeIdx, th, w, h)

        val shakeX = if (runtime.shakeMag > 0.05f) sin(runtime.timeSec * 65f) * runtime.shakeMag else 0f
        val shakeY = if (runtime.shakeMag > 0.05f) cos(runtime.timeSec * 58f) * runtime.shakeMag * 0.7f else 0f

        val camOffsetZ = if (runtime.isThirdPerson) -27f else 0f
        val camOffsetY = if (runtime.isThirdPerson) 5.8f else 0f

        scratch.prepareCamera(
            x = runtime.craftX + shakeX,
            y = runtime.craftY + camOffsetY + shakeY,
            z = runtime.craftZ + camOffsetZ,
            pitch = runtime.camPitch,
            roll = runtime.camRoll,
            fov = runtime.camFov,
            viewW = w,
            viewH = h
        )

        // 1. Sky + Horizon Aura + Retro Synthwave Sun
        scratch.cachedSkyBrush?.let { drawRect(brush = it, size = size) }
        scratch.cachedAuraBrush?.let {
            drawCircle(brush = it, radius = maxOf(w, h) * 0.48f, center = Offset(w * 0.5f, h * 0.50f))
        }
        drawCyberHorizonSun(scratch, th, w, h, runtime.craftX, runtime.camPitch)

        // 2. Twinkling Stars
        for (i in scratch.starX.indices) {
            val tw = (0.38f + 0.58f * abs(sin(runtime.timeSec * 2.1f + scratch.starTw[i]))).coerceIn(0f, 1f)
            val starColor = when (i % 4) {
                0 -> th.accent2
                1 -> th.accent1
                else -> Color(0xFFE2E8F0)
            }
            drawCircle(
                color = starColor.copy(alpha = tw * 0.75f),
                radius = scratch.starS[i],
                center = Offset(scratch.starX[i] * w, scratch.starY[i] * h)
            )
        }

        // 3. Distant Parallax Skyline Silhouette
        val horizY = h * 0.50f - sin(runtime.camPitch) * scratch.fovPx * 0.15f
        val silStep = w / scratch.horizonSilhouette.size.toFloat()
        val parallaxShift = ((-runtime.craftX * 0.18f) % silStep)
        for (i in scratch.horizonSilhouette.indices) {
            val sx = i * silStep + parallaxShift
            val sh = scratch.horizonSilhouette[i] * (h / 820f).coerceIn(0.6f, 1.4f)
            drawRect(
                color = th.bldgSide.copy(alpha = 0.65f),
                topLeft = Offset(sx, horizY - sh),
                size = Size(silStep + 1f, sh + 6f)
            )
            drawLine(
                color = th.horizonGlow.copy(alpha = 0.25f),
                start = Offset(sx, horizY - sh),
                end = Offset(sx + silStep, horizY - sh),
                strokeWidth = 1.2f
            )
        }

        // 4. Living 4-Lane Asphalt Boulevard + Sidewalks + Crosswalks + Streetlamps
        drawLivingBoulevardAndSidewalks(scratch, th, runtime.matchSeed, runtime.timeSec)

        // 4b. Jet Ground Shadow & Altitude Laser Guide on Boulevard
        if (runtime.isThirdPerson && !runtime.crashedOut) {
            drawCraftGroundShadowAndLaser(scratch, runtime.craftX, runtime.craftY, runtime.craftZ, th.accent2)
        }

        // 5. Collect Visible Skyscrapers + Moving 3D Cars + Walking Pedestrians + Rings + Rivals
        val cell = NeonCity3DEngine.CELL_SIZE
        val baseGX = floor(scratch.camX / cell).toInt()
        val baseGZ = floor(scratch.camZ / cell).toInt()

        for (gz in (baseGZ + 16) downTo (baseGZ + 1)) {
            for (gx in (baseGX - 6)..(baseGX + 6)) {
                val b = NeonCity3DEngine.buildingAt(gx, gz, runtime.matchSeed) ?: continue
                val dist = hypot(b.x - scratch.camX, b.z - scratch.camZ)
                if (dist <= MAX_DRAW_DIST) {
                    scratch.pushBuilding(
                        b.x, b.z, b.halfW, b.height, dist, b.accentRole, b.hasWindows,
                        b.archStyle, b.warmLitMix, b.hasBillboard
                    )
                }
            }
        }

        // Moving 3D Cars along both traffic directions on the boulevard
        for (cIdx in 0 until 16) {
            val oncoming = (cIdx % 2 == 0)
            val laneMag = if ((cIdx / 2) % 2 == 0) 6.5f else 14.5f
            val laneOffset = if (oncoming) -laneMag else laneMag
            val carSpeed = if (oncoming) -34f else 28f
            val trafficLoop = 560f
            val relZ = ((cIdx * 35f + runtime.timeSec * carSpeed - scratch.camZ) % trafficLoop + trafficLoop) % trafficLoop
            val carZ = scratch.camZ + relZ + 12f
            val carX = NeonCity3DEngine.corridorCenterX(carZ, runtime.matchSeed) + laneOffset
            val dist = hypot(carX - scratch.camX, carZ - scratch.camZ)
            if (dist < MAX_DRAW_DIST * 0.88f) {
                scratch.pushCar(carX, carZ, dist, cIdx, oncoming)
            }
        }

        // Walking 3D Pedestrians along Left & Right Sidewalks
        for (pIdx in 0 until 20) {
            val side = if (pIdx % 2 == 0) -1f else 1f
            val walkSpeed = if (pIdx % 3 == 0) -3.4f else 3.1f
            val pedLoop = 380f
            val relZ = ((pIdx * 19f + runtime.timeSec * walkSpeed - scratch.camZ) % pedLoop + pedLoop) % pedLoop
            val pedZ = scratch.camZ + relZ + 10f
            val sidewalkOffset = side * (25.5f + (pIdx % 4) * 1.9f)
            val pedX = NeonCity3DEngine.corridorCenterX(pedZ, runtime.matchSeed) + sidewalkOffset
            val dist = hypot(pedX - scratch.camX, pedZ - scratch.camZ)
            if (dist < 410f) {
                scratch.pushPedestrian(pedX, pedZ, dist, pIdx, pIdx)
            }
        }

        val firstRingIdx = maxOf(1, floor(scratch.camZ / NeonCity3DEngine.RING_SPACING).toInt())
        for (idx in firstRingIdx..(firstRingIdx + 6)) {
            val ring = NeonCity3DEngine.gateAt(idx, runtime.matchSeed, runtime.timeSec)
            val dz = ring.z - scratch.camZ
            if (dz > 8f && dz < MAX_DRAW_DIST) {
                val dist = hypot(ring.x - scratch.camX, dz)
                scratch.pushRing(ring.x, ring.y, ring.z, ring.radius, dist, idx in runtime.collectedRingIndices, ring.kind)
            }
        }

        for (rival in runtime.rivals) {
            if (rival.crashedOut) continue
            val dz = rival.zPos - scratch.camZ
            if (dz > 12f && dz < MAX_DRAW_DIST) {
                scratch.pushRival(rival.xPos, rival.yPos, rival.zPos, hypot(rival.xPos - scratch.camX, dz), rival.seat)
            }
        }

        // Insertion sort far -> near (zero heap allocations)
        for (i in 1 until scratch.slotCount) {
            val key = scratch.slots[i]
            var j = i - 1
            while (j >= 0 && scratch.slots[j].dist < key.dist) {
                scratch.slots[j + 1] = scratch.slots[j]
                j--
            }
            scratch.slots[j + 1] = key
        }

        // 6. Render Sorted 3D Scene
        for (i in 0 until scratch.slotCount) {
            val slot = scratch.slots[i]
            when (slot.kind) {
                SLOT_BUILDING -> drawRealisticArchitecturalBuilding(scratch, slot, th, runtime.timeSec)
                SLOT_CAR -> drawMoving3DCar(scratch, slot)
                SLOT_PEDESTRIAN -> drawWalking3DPedestrian(scratch, slot, runtime.timeSec)
                SLOT_RING -> draw3DEnergyRing(scratch, slot, th, runtime.timeSec)
                SLOT_RIVAL -> drawOrigamiCyberJet3D(
                    scratch = scratch,
                    wx = slot.x, wy = slot.y, wz = slot.z,
                    rollRad = sin(runtime.timeSec * 2f + slot.seat) * 0.22f,
                    pitchRad = 0.05f,
                    scale = 5.2f,
                    accent = NEON_SEAT_ACCENT_COLORS[slot.seat % 4],
                    trim = Color.White,
                    isBoosting = false,
                    invulnerable = false,
                    recordTrail = false,
                    timeSec = runtime.timeSec
                )
            }
        }

        // 7. Player True 3D Origami Cyber-Jet + Wingtip Contrails
        if (runtime.isThirdPerson && !runtime.crashedOut) {
            val invulnBlink = runtime.invulnTimer > 0f && ((runtime.timeSec * 14f).toInt() % 2 == 0)
            if (!invulnBlink) {
                drawOrigamiCyberJet3D(
                    scratch = scratch,
                    wx = runtime.craftX,
                    wy = runtime.craftY,
                    wz = runtime.craftZ,
                    rollRad = runtime.camRoll * 1.45f,
                    pitchRad = runtime.camPitch * 0.9f,
                    scale = 5.8f,
                    accent = th.accent2,
                    trim = th.accent1,
                    isBoosting = runtime.isBoost,
                    invulnerable = runtime.invulnTimer > 0f,
                    recordTrail = true,
                    timeSec = runtime.timeSec
                )
            }
        }

        // 8. 3D Expanding Shockwave Rings + Speed Motes + Burst Sparkles
        for (sw in scratch.shockwaves) {
            if (!sw.active) continue
            if (scratch.project(sw.x, sw.y, sw.z)) {
                val progress = 1f - sw.life
                val r = (progress * sw.maxRadius * scratch.outScale).coerceIn(4f, w * 0.95f)
                drawCircle(
                    color = sw.color.copy(alpha = sw.life.coerceIn(0f, 1f) * 0.85f),
                    radius = r,
                    center = Offset(scratch.outX, scratch.outY),
                    style = Stroke(width = (sw.life * 6.5f).coerceAtLeast(1.5f))
                )
            }
        }
        for (m in 0 until 16) {
            val zSpan = 260f
            val relZ = zSpan - ((runtime.craftZ * 1.45f + m * 37f) % zSpan) + 18f
            val wz = scratch.camZ + relZ
            val wx = NeonCity3DEngine.corridorCenterX(wz, runtime.matchSeed) + sin(m * 2.3f + 0.7f) * 34f
            val wy = 18f + ((m * 19f) % 72f)
            if (scratch.project(wx, wy, wz)) {
                val moteAlpha = ((1f - relZ / zSpan) * 0.65f).coerceIn(0.10f, 0.70f)
                val moteCol = if (m % 2 == 0) th.accent2 else th.accent3
                val r = (scratch.outScale * 1.2f).coerceIn(1.2f, 3.6f)
                drawCircle(color = moteCol.copy(alpha = moteAlpha), radius = r, center = Offset(scratch.outX, scratch.outY))
            }
        }
        for (s in scratch.sparks) {
            if (!s.active) continue
            if (scratch.project(s.x, s.y, s.z)) {
                val r = (s.life * 4.5f * (scratch.outScale / 3f).coerceIn(0.6f, 2.2f)).coerceAtLeast(1.5f)
                drawCircle(color = s.color.copy(alpha = s.life.coerceIn(0f, 1f)), radius = r, center = Offset(scratch.outX, scratch.outY))
            }
        }

        // 9. Warp Boost Speed Lines + Cockpit Crosshair
        if (runtime.isBoost) {
            for (k in 0 until 24) {
                val ang = (k / 24f) * (2f * PI.toFloat()) + runtime.timeSec * 0.75f
                val r1 = 105f + ((runtime.timeSec * 760f + k * 82f) % 230f)
                val r2 = r1 + 72f
                val lineColor = if (k % 2 == 0) th.accent2 else th.accent1
                drawLine(
                    color = lineColor.copy(alpha = 0.42f),
                    start = Offset(w * 0.5f + cos(ang) * r1, h * 0.5f + sin(ang) * r1),
                    end = Offset(w * 0.5f + cos(ang) * r2, h * 0.5f + sin(ang) * r2),
                    strokeWidth = 2.3f,
                    cap = StrokeCap.Round
                )
            }
        }

        if (!runtime.isThirdPerson && !runtime.matchEnded) {
            val rcx = w * 0.5f; val rcy = h * 0.50f
            drawCircle(th.accent2.copy(alpha = 0.45f), radius = 14f, center = Offset(rcx, rcy), style = Stroke(width = 1.6f))
            drawLine(th.accent1.copy(alpha = 0.7f), Offset(rcx - 20f, rcy), Offset(rcx - 8f, rcy), strokeWidth = 1.8f)
            drawLine(th.accent1.copy(alpha = 0.7f), Offset(rcx + 8f, rcy), Offset(rcx + 20f, rcy), strokeWidth = 1.8f)
        }

        // 10. Impact Vignette
        if (runtime.hitFlashAlpha > 0.01f) {
            drawRect(color = Color(0xFFFF2A55).copy(alpha = runtime.hitFlashAlpha * 0.42f), size = size)
        }
    }
}

private fun DrawScope.drawCyberHorizonSun(
    scratch: NeonCityScratchBuffer,
    th: NeonCityThemeSpec,
    w: Float,
    h: Float,
    craftX: Float,
    camPitch: Float
) {
    val sunBrush = scratch.cachedSunBrush ?: return
    val cx = w * 0.5f - (craftX * 0.06f).coerceIn(-45f, 45f)
    val cy = h * 0.44f - sin(camPitch) * 140f
    val radius = minOf(w, h) * 0.16f
    drawCircle(brush = sunBrush, radius = radius, center = Offset(cx, cy), alpha = 0.85f)

    for (band in 0..4) {
        val frac = 0.15f + band * 0.17f
        val y = cy + radius * frac
        val sliceH = (2.2f + band * 1.4f) * (minOf(w, h) / 720f).coerceIn(0.7f, 1.4f)
        drawRect(
            color = th.skyBottom.copy(alpha = 0.88f),
            topLeft = Offset(cx - radius, y),
            size = Size(radius * 2f, sliceH)
        )
    }
}
