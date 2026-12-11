package com.example.games

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

enum class NeonRingKind {
    STANDARD,
    TURBO_GOLD,
    SHIELD_CELL
}

@Serializable
data class NeonPilotStatus(
    val peerId: String,
    val name: String,
    val seat: Int,
    val isBot: Boolean = false,
    val score: Int = 0,
    val rings: Int = 0,
    val combo: Int = 1,
    val maxCombo: Int = 1,
    val hp: Int = 3,
    val maxHp: Int = 3,
    val distanceM: Int = 0,
    val xPos: Float = 0f,
    val yPos: Float = 42f,
    val zPos: Float = 0f,
    val crashedOut: Boolean = false
)

@Serializable
data class NeonCityMatchState(
    val matchSeed: Int = 101,
    val durationSec: Int = 60,
    val elapsedSec: Float = 0f,
    val ended: Boolean = false,
    val pilots: List<NeonPilotStatus> = emptyList(),
    val winnerPeerId: String? = null,
    val winnerName: String? = null,
    val isDraw: Boolean = false,
    val statusBanner: String = "آماده پرواز در شهر نئونی!"
) {
    val remainingSec: Int
        get() = (durationSec - elapsedSec).coerceAtLeast(0f).roundToInt()
}

@Serializable
data class NeonCityActionPayload(
    val type: String, // "SYNC_PILOT" or "RESET"
    val score: Int = 0,
    val rings: Int = 0,
    val combo: Int = 1,
    val maxCombo: Int = 1,
    val hp: Int = 3,
    val distanceM: Int = 0,
    val xPos: Float = 0f,
    val yPos: Float = 42f,
    val zPos: Float = 0f,
    val crashedOut: Boolean = false
)

data class NeonCityBuilding(
    val gx: Int,
    val gz: Int,
    val x: Float,
    val z: Float,
    val halfW: Float,
    val height: Float,
    val accentRole: Int,
    val hasWindows: Boolean,
    val archStyle: Int = 0,
    val warmLitMix: Float = 0.5f,
    val hasBillboard: Boolean = false
)

data class NeonGateSpec(
    val index: Int,
    val x: Float,
    val y: Float,
    val z: Float,
    val radius: Float,
    val kind: NeonRingKind
)

object NeonCity3DEngine {
    const val CELL_SIZE = 46f
    const val RING_SPACING = 155f
    const val CORRIDOR_HALF_CLEARANCE = 52f
    const val STREET_HALF_WIDTH = 22f
    const val SIDEWALK_OUTER = 34f
    const val CRAFT_RADIUS = 5.5f
    const val MIN_ALTITUDE = 14f
    const val MAX_ALTITUDE = 118f

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodeState(state: NeonCityMatchState): String = json.encodeToString(state)
    fun decodeState(raw: String): NeonCityMatchState? = runCatching {
        json.decodeFromString<NeonCityMatchState>(raw)
    }.getOrNull()

    fun encodeAction(action: NeonCityActionPayload): String = json.encodeToString(action)
    fun decodeAction(raw: String): NeonCityActionPayload? = runCatching {
        json.decodeFromString<NeonCityActionPayload>(raw)
    }.getOrNull()

    fun createInitialState(
        sessionPlayers: List<GamePlayerInfo>,
        seed: Int = ((System.currentTimeMillis() and 0xFFFF).toInt().coerceAtLeast(11)),
        endlessSolo: Boolean = false
    ): NeonCityMatchState {
        val sorted = if (endlessSolo) {
            sessionPlayers.take(1)
        } else {
            sessionPlayers.sortedBy { it.seat }.take(4)
        }
        val pilots = sorted.map { p ->
            val startOffset = (p.seat - (sorted.size - 1) * 0.5f) * 14f
            NeonPilotStatus(
                peerId = p.peerId,
                name = p.name,
                seat = p.seat,
                isBot = p.isBot,
                xPos = corridorCenterX(0f, seed) + startOffset,
                yPos = 42f,
                zPos = 0f
            )
        }
        return NeonCityMatchState(
            matchSeed = seed,
            durationSec = if (endlessSolo) 0 else 60,
            elapsedSec = 0f,
            ended = false,
            pilots = pilots,
            statusBanner = "از میان برج‌های نئونی عبور کنید و حلقه‌ها را بگیرید!"
        )
    }

    fun syncJoinedPlayers(
        current: NeonCityMatchState,
        sessionPlayers: List<GamePlayerInfo>
    ): NeonCityMatchState {
        val existingIds = current.pilots.map { it.peerId }.toSet()
        val missing = sessionPlayers.filter { it.peerId !in existingIds }
        if (missing.isEmpty()) return current
        val added = missing.map { p ->
            NeonPilotStatus(
                peerId = p.peerId,
                name = p.name,
                seat = p.seat,
                isBot = p.isBot,
                xPos = corridorCenterX(0f, current.matchSeed),
                yPos = 42f,
                zPos = 0f
            )
        }
        return current.copy(pilots = (current.pilots + added).sortedBy { it.seat })
    }

    fun updatePilotProgress(
        state: NeonCityMatchState,
        peerId: String,
        payload: NeonCityActionPayload
    ): NeonCityMatchState {
        if (state.ended) return state
        val updated = state.pilots.map { p ->
            if (p.peerId == peerId) {
                p.copy(
                    score = maxOf(p.score, payload.score),
                    rings = maxOf(p.rings, payload.rings),
                    combo = payload.combo,
                    maxCombo = maxOf(p.maxCombo, payload.maxCombo),
                    hp = payload.hp.coerceIn(0, p.maxHp),
                    distanceM = maxOf(p.distanceM, payload.distanceM),
                    xPos = payload.xPos,
                    yPos = payload.yPos,
                    zPos = payload.zPos,
                    crashedOut = payload.crashedOut
                )
            } else {
                p
            }
        }
        return evaluateMatchCompletion(state.copy(pilots = updated))
    }

    fun tickMatchClockAndBots(
        state: NeonCityMatchState,
        dtSec: Float
    ): NeonCityMatchState {
        if (state.ended) return state
        val nextElapsed = if (state.durationSec > 0) {
            (state.elapsedSec + dtSec).coerceAtMost(state.durationSec.toFloat())
        } else {
            state.elapsedSec + dtSec
        }
        val updatedPilots = state.pilots.map { p ->
            if (!p.isBot || p.crashedOut) {
                p
            } else {
                // Deterministic smart AI pilot racing smoothly through the seeded corridor
                val skill = 0.86f + (p.seat % 3) * 0.06f
                val botSpeed = 122f * skill
                val nextZ = p.zPos + botSpeed * dtSec
                val nextDist = (nextZ * 0.25f).roundToInt()
                val prevRingIdx = floor(p.zPos / RING_SPACING).toInt()
                val nextRingIdx = floor(nextZ / RING_SPACING).toInt()
                var nextRings = p.rings
                var nextScore = p.score + (dtSec * 22f * skill).roundToInt()
                var nextCombo = p.combo
                if (nextRingIdx > prevRingIdx && nextRingIdx > 0) {
                    val roll = hash(nextRingIdx.toFloat(), (p.seat * 13 + state.matchSeed).toFloat())
                    if (roll > 0.22f) {
                        nextRings += 1
                        nextCombo = (nextCombo + 1).coerceAtMost(5)
                        nextScore += 100 * nextCombo
                    } else {
                        nextCombo = 1
                    }
                }
                val laneX = corridorCenterX(nextZ, state.matchSeed) + sin(nextZ * 0.012f + p.seat * 1.9f) * 14f
                val laneY = 38f + cos(nextZ * 0.014f + p.seat) * 12f
                p.copy(
                    zPos = nextZ,
                    xPos = laneX,
                    yPos = laneY,
                    distanceM = nextDist,
                    rings = nextRings,
                    combo = nextCombo,
                    maxCombo = maxOf(p.maxCombo, nextCombo),
                    score = nextScore
                )
            }
        }
        return evaluateMatchCompletion(state.copy(elapsedSec = nextElapsed, pilots = updatedPilots))
    }

    fun evaluateMatchCompletion(state: NeonCityMatchState): NeonCityMatchState {
        if (state.ended) return state
        val activeNonBots = state.pilots.filter { !it.isBot && !it.crashedOut }
        val activeAny = state.pilots.filter { !it.crashedOut }
        val timeUp = state.durationSec > 0 && state.elapsedSec >= state.durationSec.toFloat()
        val soloCrashed = state.pilots.size == 1 && state.pilots[0].crashedOut
        val allHumansDown = state.pilots.any { !it.isBot } && activeNonBots.isEmpty()
        val lastSurvivor = state.pilots.size > 1 && activeAny.size <= 1 && state.pilots.any { it.crashedOut }

        if (!timeUp && !soloCrashed && !allHumansDown && !lastSurvivor) {
            return state
        }

        val ranked = state.pilots.sortedWith(
            compareByDescending<NeonPilotStatus> { if (it.crashedOut) 0 else 1 }
                .thenByDescending { it.score }
                .thenByDescending { it.rings }
        )
        val top = ranked.firstOrNull()
        val tied = ranked.size > 1 && ranked[0].score == ranked[1].score && ranked[0].crashedOut == ranked[1].crashedOut
        return state.copy(
            ended = true,
            winnerPeerId = if (tied) null else top?.peerId,
            winnerName = if (tied) null else top?.name,
            isDraw = tied,
            statusBanner = when {
                tied -> "مسابقه با تساوی به پایان رسید!"
                top != null -> "🏆 ${top.name} قهرمان پرواز نئونی شد! (${top.score} امتیاز)"
                else -> "پایان پرواز"
            }
        )
    }

    fun hash(x: Float, z: Float): Float {
        val n = sin(x * 127.1 + z * 311.7) * 43758.5453123
        return (n - floor(n)).toFloat()
    }

    fun corridorCenterX(z: Float, seed: Int): Float {
        val phase = (seed % 360) * (PI / 180.0)
        return (sin(z * 0.0044 + phase) * 98.0).toFloat()
    }

    fun gateAt(index: Int, seed: Int, timeSec: Float = 0f): NeonGateSpec {
        val z = index * RING_SPACING
        val phase = (seed % 360) * (PI / 180.0)
        val sway = if (index >= 4 && timeSec > 0f) {
            sin(timeSec * 1.45f + index * 1.3f) * 9.5f
        } else 0f
        val cx = corridorCenterX(z, seed) + sin(index * 1.15 + phase).toFloat() * 20f + sway
        val cy = (40f + cos(index * 0.92 + phase).toFloat() * 17f).coerceIn(22f, 82f)
        val kind = when {
            index % 7 == 0 -> NeonRingKind.SHIELD_CELL
            index % 4 == 0 -> NeonRingKind.TURBO_GOLD
            else -> NeonRingKind.STANDARD
        }
        val radius = if (kind == NeonRingKind.TURBO_GOLD) 15.5f else 18f
        return NeonGateSpec(index = index, x = cx, y = cy, z = z, radius = radius, kind = kind)
    }

    fun buildingAt(gx: Int, gz: Int, seed: Int): NeonCityBuilding? {
        if (gz <= 0) return null
        val xCenter = gx * CELL_SIZE
        val zCenter = gz * CELL_SIZE
        val corrX = corridorCenterX(zCenter, seed)
        if (abs(xCenter - corrX) < CORRIDOR_HALF_CLEARANCE) return null

        val hSeed = hash(gx.toFloat(), gz.toFloat() + (seed % 97))
        if (hSeed < 0.22f) return null
        val bh = 32f + hSeed.pow(1.45f) * 168f
        val bw = 13.5f + hash((gx + 9).toFloat(), (gz - 3).toFloat()) * 7.8f
        val role = when {
            hSeed > 0.80f -> 0
            hSeed > 0.60f -> 1
            hSeed > 0.42f -> 2
            else -> 3
        }
        val styleSeed = hash((gx * 3 + 5).toFloat(), (gz * 7 - 2).toFloat())
        val archStyle = (styleSeed * 4f).toInt().coerceIn(0, 3)
        return NeonCityBuilding(
            gx = gx,
            gz = gz,
            x = xCenter,
            z = zCenter,
            halfW = bw,
            height = bh,
            accentRole = role,
            hasWindows = hSeed > 0.28f,
            archStyle = archStyle,
            warmLitMix = hash((gx - 4).toFloat(), (gz + 11).toFloat()),
            hasBillboard = styleSeed > 0.62f && bh > 62f
        )
    }

    fun isLowTrafficSkim(craftX: Float, craftY: Float, craftZ: Float, seed: Int): Boolean {
        if (craftY > 25.5f) return false
        val roadCenter = corridorCenterX(craftZ, seed)
        return abs(craftX - roadCenter) <= STREET_HALF_WIDTH + 4f
    }

    /**
     * Fast O(1) 3D collision & near-miss detector inspecting only the immediate 3x3 cells around the craft.
     * Fixes the HTML prototype's missing building collision physics!
     */
    fun checkBuildingProximity(
        craftX: Float,
        craftY: Float,
        craftZ: Float,
        seed: Int
    ): Pair<Boolean, Boolean> {
        val gxCenter = floor(craftX / CELL_SIZE).toInt()
        val gzCenter = floor(craftZ / CELL_SIZE).toInt()
        var collided = false
        var nearMiss = false

        for (gz in (gzCenter - 1)..(gzCenter + 1)) {
            for (gx in (gxCenter - 1)..(gxCenter + 1)) {
                val b = buildingAt(gx, gz, seed) ?: continue
                if (craftY <= b.height + 2.5f) {
                    val dx = abs(craftX - b.x)
                    val dz = abs(craftZ - b.z)
                    val hitBound = b.halfW + CRAFT_RADIUS
                    if (dx < hitBound && dz < hitBound) {
                        collided = true
                        return true to false
                    }
                    val nearBound = hitBound + 7.5f
                    if (dx < nearBound && dz < nearBound) {
                        nearMiss = true
                    }
                }
            }
        }
        return collided to nearMiss
    }
}
