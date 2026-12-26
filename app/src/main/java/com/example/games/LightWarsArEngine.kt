package com.example.games

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan
import kotlin.random.Random

@Serializable
enum class ArGameMode {
    SOLO_WAVES,
    MULTIPLAYER_ARENA
}

@Serializable
enum class ArWeaponType(
    val labelFa: String,
    val energyCost: Float,
    val damage: Int,
    val cooldownMs: Long,
    val hitRadiusDeg: Float,
    val critRadiusDeg: Float,
    val piercesShield: Boolean,
    val beamDurationMs: Long
) {
    PULSE_LASER(
        labelFa = "پالس لیزر",
        energyCost = 8f,
        damage = 24,
        cooldownMs = 155L,
        hitRadiusDeg = 8.5f,
        critRadiusDeg = 3.4f,
        piercesShield = false,
        beamDurationMs = 135L
    ),
    PLASMA_BURST(
        labelFa = "پلاسما",
        energyCost = 18f,
        damage = 48,
        cooldownMs = 310L,
        hitRadiusDeg = 12.0f,
        critRadiusDeg = 4.2f,
        piercesShield = false,
        beamDurationMs = 210L
    ),
    RAIL_BEAM(
        labelFa = "ریل‌گان",
        energyCost = 34f,
        damage = 96,
        cooldownMs = 640L,
        hitRadiusDeg = 7.2f,
        critRadiusDeg = 3.8f,
        piercesShield = true,
        beamDurationMs = 320L
    )
}

@Serializable
enum class ArTargetKind(
    val baseHp: Int,
    val scoreValue: Int,
    val angularSizeDeg: Float,
    val canAttack: Boolean,
    val attackDamage: Int,
    val chargeDurationMs: Long
) {
    SCOUT_DRONE(
        baseHp = 40,
        scoreValue = 100,
        angularSizeDeg = 7.8f,
        canAttack = true,
        attackDamage = 9,
        chargeDurationMs = 3400L
    ),
    ARMOR_DRONE(
        baseHp = 95,
        scoreValue = 220,
        angularSizeDeg = 9.4f,
        canAttack = true,
        attackDamage = 15,
        chargeDurationMs = 4200L
    ),
    CRYSTAL_NODE(
        baseHp = 35,
        scoreValue = 160,
        angularSizeDeg = 6.8f,
        canAttack = false,
        attackDamage = 0,
        chargeDurationMs = 0L
    ),
    BOSS_CORE(
        baseHp = 340,
        scoreValue = 750,
        angularSizeDeg = 14.5f,
        canAttack = true,
        attackDamage = 20,
        chargeDurationMs = 3100L
    ),
    MEDKIT_ORB(
        baseHp = 20,
        scoreValue = 60,
        angularSizeDeg = 6.5f,
        canAttack = false,
        attackDamage = 0,
        chargeDurationMs = 0L
    ),
    OVERCHARGE_ORB(
        baseHp = 20,
        scoreValue = 80,
        angularSizeDeg = 6.5f,
        canAttack = false,
        attackDamage = 0,
        chargeDurationMs = 0L
    )
}

@Serializable
data class ArTarget(
    val id: String,
    val kind: ArTargetKind,
    val azimuthDeg: Float,
    val elevationDeg: Float,
    val distanceM: Float,
    val hp: Int,
    val maxHp: Int,
    val angularSpeedDegPerSec: Float = 0f,
    val bobPhase: Float = 0f,
    val attackProgress: Float = 0f,
    val hitFlashMs: Long = 0L,
    val hasShield: Boolean = false
)

@Serializable
data class ArPlayerState(
    val peerId: String,
    val name: String,
    val seat: Int = 0,
    val hp: Int = 100,
    val maxHp: Int = 100,
    val energy: Float = 100f,
    val maxEnergy: Float = 100f,
    val score: Int = 0,
    val kills: Int = 0,
    val deaths: Int = 0,
    val combo: Int = 0,
    val comboTimerMs: Long = 0L,
    val shieldActiveMs: Long = 0L,
    val shieldCooldownMs: Long = 0L,
    val aimAzimuthDeg: Float = 0f,
    val aimElevationDeg: Float = 0f,
    val beaconAzimuthDeg: Float = 180f,
    val beaconElevationDeg: Float = 2f,
    val respawnMs: Long = 0L,
    val isEliminated: Boolean = false,
    val heat: Float = 0f,
    val overheated: Boolean = false
) {
    val isShieldActive: Boolean get() = shieldActiveMs > 0L
}

@Serializable
data class ArLaserBeam(
    val id: String,
    val ownerPeerId: String,
    val weapon: ArWeaponType,
    val targetScreenX: Float = 0.5f,
    val targetScreenY: Float = 0.5f,
    val targetAzimuthDeg: Float = 0f,
    val targetElevationDeg: Float = 0f,
    val isHit: Boolean = false,
    val isCrit: Boolean = false,
    val isEnemyBeam: Boolean = false,
    val remainingMs: Long = 160L,
    val totalMs: Long = 160L
)

@Serializable
data class ArFloatingPopup(
    val id: String,
    val text: String,
    val azimuthDeg: Float,
    val elevationDeg: Float,
    val isCrit: Boolean = false,
    val isHeal: Boolean = false,
    val isKill: Boolean = false,
    val remainingMs: Long = 900L,
    val totalMs: Long = 900L
)

@Serializable
data class ArExplosionRing(
    val id: String,
    val azimuthDeg: Float,
    val elevationDeg: Float,
    val colorKey: String = "cyan", // cyan, magenta, gold, green, red
    val remainingMs: Long = 520L,
    val totalMs: Long = 520L
)

@Serializable
data class LightWarsState(
    val mode: ArGameMode = ArGameMode.SOLO_WAVES,
    val phase: String = "playing", // "waiting", "playing", "paused", "ended"
    val wave: Int = 1,
    val remainingMatchMs: Long = 120_000L,
    val targetScore: Int = 1500,
    val targets: List<ArTarget> = emptyList(),
    val players: List<ArPlayerState> = emptyList(),
    val lastShotEvent: ArLaserBeam? = null,
    val nextSpawnId: Int = 1,
    val totalHits: Int = 0,
    val totalShots: Int = 0,
    val totalCrits: Int = 0,
    val winnerPeerId: String = "",
    val winnerName: String = "",
    val endReason: String = "",
    val waveBannerText: String = "",
    val waveBannerMs: Long = 0L
)

@Serializable
data class LightWarsAction(
    val type: String, // "FIRE", "POSE", "EMP_SHIELD", "READY"
    val weapon: ArWeaponType = ArWeaponType.PULSE_LASER,
    val aimAzimuthDeg: Float = 0f,
    val aimElevationDeg: Float = 0f,
    val claimedTargetId: String? = null,
    val claimedPlayerId: String? = null
)

data class ProjectedArPoint(
    val screenX: Float,
    val screenY: Float,
    val deltaAzimuthDeg: Float,
    val deltaElevationDeg: Float,
    val angularDistanceDeg: Float,
    val isOnScreen: Boolean,
    val offscreenEdgeAngleRad: Float
)

data class ArHitResult(
    val hitTargetId: String? = null,
    val hitPlayerId: String? = null,
    val isCrit: Boolean = false,
    val angularErrorDeg: Float = Float.MAX_VALUE
)

object LightWarsArCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    fun encodeState(state: LightWarsState): String = json.encodeToString(state)

    fun decodeState(raw: String): LightWarsState? = runCatching {
        if (raw.isBlank() || raw == "{}") null else json.decodeFromString<LightWarsState>(raw)
    }.getOrNull()

    fun encodeAction(action: LightWarsAction): String = json.encodeToString(action)

    fun decodeAction(raw: String): LightWarsAction? = runCatching {
        if (raw.isBlank() || raw == "{}") null else json.decodeFromString<LightWarsAction>(raw)
    }.getOrNull()
}

object LightWarsArMath {
    const val DEFAULT_FOV_H_DEG = 56f
    const val DEFAULT_FOV_V_DEG = 72f

    fun normalizeAzimuth(deg: Float): Float {
        var v = deg % 360f
        if (v < 0f) v += 360f
        return v
    }

    /** Shortest signed angle from [fromDeg] to [toDeg] in [-180, 180]. */
    fun signedAngleDiff(fromDeg: Float, toDeg: Float): Float {
        var diff = (toDeg - fromDeg) % 360f
        if (diff > 180f) diff -= 360f
        if (diff < -180f) diff += 360f
        return diff
    }

    fun angularDistance(az1: Float, el1: Float, az2: Float, el2: Float): Float {
        val dAz = signedAngleDiff(az1, az2)
        val dEl = el2 - el1
        return hypot(dAz, dEl)
    }

    /** Smooth exponential lerp over circular azimuth degrees. */
    fun lerpAngleDeg(current: Float, target: Float, alpha: Float): Float {
        val t = alpha.coerceIn(0f, 1f)
        return normalizeAzimuth(current + signedAngleDiff(current, target) * t)
    }

    /**
     * Projects a spherical world point onto normalized screen space [0..1] x [0..1].
     * Uses tangent-space gnomonic projection for authentic camera FOV feel.
     */
    fun project(
        aimAzimuthDeg: Float,
        aimElevationDeg: Float,
        targetAzimuthDeg: Float,
        targetElevationDeg: Float,
        fovHDeg: Float = DEFAULT_FOV_H_DEG,
        fovVDeg: Float = DEFAULT_FOV_V_DEG
    ): ProjectedArPoint {
        val dAz = signedAngleDiff(aimAzimuthDeg, targetAzimuthDeg)
        val dEl = targetElevationDeg - aimElevationDeg
        val angDist = hypot(dAz, dEl)

        val clampedAzRad = (dAz.coerceIn(-82f, 82f) * PI / 180.0).toFloat()
        val clampedElRad = (dEl.coerceIn(-82f, 82f) * PI / 180.0).toFloat()
        val halfFovHRad = ((fovHDeg * 0.5f) * PI / 180.0).toFloat()
        val halfFovVRad = ((fovVDeg * 0.5f) * PI / 180.0).toFloat()

        val inFront = abs(dAz) < 88f
        val normX = if (inFront) {
            0.5f + (tan(clampedAzRad) / (2f * tan(halfFovHRad)))
        } else {
            if (dAz >= 0f) 1.5f else -0.5f
        }
        val normY = if (inFront) {
            0.5f - (tan(clampedElRad) / (2f * tan(halfFovVRad)))
        } else {
            0.5f - (dEl / max(1f, fovVDeg))
        }

        val onScreen = inFront && normX in -0.05f..1.05f && normY in -0.05f..1.05f
        val edgeAngle = atan2(-dEl, dAz)

        return ProjectedArPoint(
            screenX = normX,
            screenY = normY,
            deltaAzimuthDeg = dAz,
            deltaElevationDeg = dEl,
            angularDistanceDeg = angDist,
            isOnScreen = onScreen,
            offscreenEdgeAngleRad = edgeAngle
        )
    }

    fun evaluateShot(
        aimAzimuthDeg: Float,
        aimElevationDeg: Float,
        weapon: ArWeaponType,
        targets: List<ArTarget>,
        enemyPlayers: List<ArPlayerState> = emptyList()
    ): ArHitResult {
        var bestTarget: ArTarget? = null
        var bestTargetDist = Float.MAX_VALUE
        var bestTargetCrit = false

        for (t in targets) {
            val dist = angularDistance(aimAzimuthDeg, aimElevationDeg, t.azimuthDeg, t.elevationDeg)
            val hitRadius = max(weapon.hitRadiusDeg, t.kind.angularSizeDeg) + 2.2f
            if (dist <= hitRadius && dist < bestTargetDist) {
                bestTarget = t
                bestTargetDist = dist
                bestTargetCrit = dist <= max(weapon.critRadiusDeg, t.kind.angularSizeDeg * 0.40f)
            }
        }

        var bestPlayer: ArPlayerState? = null
        var bestPlayerDist = Float.MAX_VALUE
        var bestPlayerCrit = false
        for (p in enemyPlayers) {
            if (p.hp <= 0 || p.respawnMs > 0L) continue
            val dist = angularDistance(aimAzimuthDeg, aimElevationDeg, p.beaconAzimuthDeg, p.beaconElevationDeg)
            val hitRadius = weapon.hitRadiusDeg + 6.5f
            if (dist <= hitRadius && dist < bestPlayerDist) {
                bestPlayer = p
                bestPlayerDist = dist
                bestPlayerCrit = dist <= weapon.critRadiusDeg + 1.8f
            }
        }

        return when {
            bestPlayer != null && (bestTarget == null || bestPlayerDist <= bestTargetDist) -> {
                ArHitResult(
                    hitPlayerId = bestPlayer.peerId,
                    isCrit = bestPlayerCrit,
                    angularErrorDeg = bestPlayerDist
                )
            }
            bestTarget != null -> {
                ArHitResult(
                    hitTargetId = bestTarget.id,
                    isCrit = bestTargetCrit,
                    angularErrorDeg = bestTargetDist
                )
            }
            else -> ArHitResult()
        }
    }
}

/**
 * Host-authoritative simulation engine for Light Wars AR.
 * Zero Android dependencies — runs cleanly on Android and pure JVM unit tests.
 */
object LightWarsArEngine {
    const val ENERGY_REGEN_PER_SEC = 26f
    const val EMP_SHIELD_DURATION_MS = 3_500L
    const val EMP_SHIELD_COOLDOWN_MS = 10_000L
    const val EMP_SHOCKWAVE_DAMAGE = 35
    const val COMBO_WINDOW_MS = 3_600L
    const val MULTIPLAYER_MATCH_MS = 120_000L
    const val MULTIPLAYER_TARGET_SCORE = 1_500
    const val MULTIPLAYER_RESPAWN_MS = 3_000L

    data class SimulationOutput(
        val state: LightWarsState,
        val spawnedBeams: List<ArLaserBeam> = emptyList(),
        val popups: List<ArFloatingPopup> = emptyList(),
        val explosions: List<ArExplosionRing> = emptyList(),
        val events: List<String> = emptyList(), // "shot", "hit", "crit", "kill", "damage", "shield", "wave", "heal", "end"
        val incomingDamageToLocal: Int = 0
    )

    fun createInitialState(
        mode: ArGameMode,
        playerSpecs: List<Pair<String, String>>,
        random: Random = Random.Default
    ): LightWarsState {
        val players = playerSpecs.mapIndexed { idx, (peerId, name) ->
            val beaconAz = when {
                playerSpecs.size <= 1 -> 180f
                else -> LightWarsArMath.normalizeAzimuth(idx * (360f / playerSpecs.size))
            }
            ArPlayerState(
                peerId = peerId,
                name = name.ifBlank { "بازیکن ${idx + 1}" },
                seat = idx,
                beaconAzimuthDeg = beaconAz,
                beaconElevationDeg = if (idx % 2 == 0) 2f else -2f
            )
        }
        val base = LightWarsState(
            mode = mode,
            phase = if (mode == ArGameMode.MULTIPLAYER_ARENA && players.size < 2) "waiting" else "playing",
            wave = 1,
            remainingMatchMs = MULTIPLAYER_MATCH_MS,
            targetScore = MULTIPLAYER_TARGET_SCORE,
            players = players,
            waveBannerText = if (mode == ArGameMode.SOLO_WAVES) "موج ۱ • آغاز نبرد!" else "دوئل نوری آغاز شد!",
            waveBannerMs = 2_400L
        )
        return spawnWaveTargets(base, wave = 1, random = random)
    }

    fun spawnWaveTargets(
        state: LightWarsState,
        wave: Int,
        random: Random = Random.Default
    ): LightWarsState {
        var nextId = state.nextSpawnId
        val spawned = mutableListOf<ArTarget>()
        val isBossWave = state.mode == ArGameMode.SOLO_WAVES && wave % 3 == 0
        val count = when {
            state.mode == ArGameMode.MULTIPLAYER_ARENA -> 5
            isBossWave -> 4
            else -> (3 + wave).coerceAtMost(9)
        }

        // Put the first target near forward cone so players see action immediately
        val anchorAz = state.players.firstOrNull()?.aimAzimuthDeg ?: 0f

        for (i in 0 until count) {
            val az = if (i == 0) {
                LightWarsArMath.normalizeAzimuth(anchorAz + (random.nextFloat() * 24f - 12f))
            } else if (i == 1) {
                LightWarsArMath.normalizeAzimuth(anchorAz + (if (random.nextBoolean()) 28f else -28f))
            } else {
                LightWarsArMath.normalizeAzimuth(anchorAz + random.nextFloat() * 320f - 160f)
            }
            val el = (random.nextFloat() * 32f - 14f).coerceIn(-22f, 24f)
            val dist = 5.5f + random.nextFloat() * 8.5f
            val kind = when {
                isBossWave && i == 0 -> ArTargetKind.BOSS_CORE
                i == count - 1 && wave >= 2 && random.nextFloat() < 0.45f -> ArTargetKind.MEDKIT_ORB
                random.nextFloat() < 0.22f -> ArTargetKind.CRYSTAL_NODE
                wave >= 2 && random.nextFloat() < (0.20f + wave * 0.04f).coerceAtMost(0.45f) -> ArTargetKind.ARMOR_DRONE
                else -> ArTargetKind.SCOUT_DRONE
            }
            val hpScale = if (state.mode == ArGameMode.SOLO_WAVES) 1f + (wave - 1) * 0.14f else 1f
            val maxHp = (kind.baseHp * hpScale).toInt().coerceAtLeast(15)
            val speed = when (kind) {
                ArTargetKind.SCOUT_DRONE -> (random.nextFloat() * 14f + 7f) * (if (random.nextBoolean()) 1f else -1f)
                ArTargetKind.ARMOR_DRONE -> (random.nextFloat() * 8f + 4f) * (if (random.nextBoolean()) 1f else -1f)
                ArTargetKind.BOSS_CORE -> 9f
                ArTargetKind.CRYSTAL_NODE -> 4f
                else -> 6f
            }
            spawned += ArTarget(
                id = "t_${nextId++}",
                kind = kind,
                azimuthDeg = az,
                elevationDeg = el,
                distanceM = dist,
                hp = maxHp,
                maxHp = maxHp,
                angularSpeedDegPerSec = speed,
                bobPhase = random.nextFloat() * (2f * PI.toFloat()),
                hasShield = kind == ArTargetKind.ARMOR_DRONE && wave >= 3
            )
        }

        if (state.mode == ArGameMode.SOLO_WAVES && wave >= 2 && random.nextFloat() < 0.4f) {
            spawned += ArTarget(
                id = "t_${nextId++}",
                kind = ArTargetKind.OVERCHARGE_ORB,
                azimuthDeg = LightWarsArMath.normalizeAzimuth(anchorAz + random.nextFloat() * 120f - 60f),
                elevationDeg = random.nextFloat() * 20f - 6f,
                distanceM = 7.5f,
                hp = ArTargetKind.OVERCHARGE_ORB.baseHp,
                maxHp = ArTargetKind.OVERCHARGE_ORB.baseHp,
                angularSpeedDegPerSec = 10f,
                bobPhase = random.nextFloat() * 6f
            )
        }

        return state.copy(
            wave = wave,
            targets = state.targets + spawned,
            nextSpawnId = nextId,
            waveBannerText = if (isBossWave) "موج $wave • باس هسته نوری!" else "موج $wave",
            waveBannerMs = if (state.mode == ArGameMode.SOLO_WAVES) 2_200L else 0L
        )
    }

    fun applyAction(
        state: LightWarsState,
        senderPeerId: String,
        action: LightWarsAction,
        random: Random = Random.Default
    ): SimulationOutput {
        if (state.phase == "ended" || state.phase == "paused") {
            return SimulationOutput(state)
        }
        val playerIdx = state.players.indexOfFirst { it.peerId == senderPeerId }
        if (playerIdx < 0) return SimulationOutput(state)
        val shooter = state.players[playerIdx]
        if (shooter.hp <= 0 || shooter.respawnMs > 0L) return SimulationOutput(state)

        return when (action.type.uppercase()) {
            "POSE" -> {
                val updatedPlayers = state.players.toMutableList()
                updatedPlayers[playerIdx] = shooter.copy(
                    aimAzimuthDeg = LightWarsArMath.normalizeAzimuth(action.aimAzimuthDeg),
                    aimElevationDeg = action.aimElevationDeg.coerceIn(-48f, 48f)
                )
                SimulationOutput(state.copy(players = updatedPlayers))
            }

            "EMP_SHIELD" -> handleEmpShield(state, playerIdx, random)

            "VENT" -> {
                val updatedPlayers = state.players.toMutableList()
                val cooled = (shooter.heat - 48f).coerceAtLeast(0f)
                updatedPlayers[playerIdx] = shooter.copy(
                    heat = cooled,
                    overheated = cooled > 25f && shooter.overheated,
                    energy = min(shooter.maxEnergy, shooter.energy + 12f)
                )
                SimulationOutput(
                    state = state.copy(players = updatedPlayers),
                    events = listOf("vent")
                )
            }

            "FIRE" -> handleFire(state, playerIdx, action, random)

            else -> SimulationOutput(state)
        }
    }

    private fun handleEmpShield(
        state: LightWarsState,
        playerIdx: Int,
        random: Random
    ): SimulationOutput {
        val shooter = state.players[playerIdx]
        if (shooter.shieldCooldownMs > 0L) return SimulationOutput(state)

        val updatedPlayers = state.players.toMutableList()
        updatedPlayers[playerIdx] = shooter.copy(
            shieldActiveMs = EMP_SHIELD_DURATION_MS,
            shieldCooldownMs = EMP_SHIELD_COOLDOWN_MS,
            energy = min(shooter.maxEnergy, shooter.energy + 25f)
        )

        val explosions = mutableListOf<ArExplosionRing>()
        val popups = mutableListOf<ArFloatingPopup>()
        var extraScore = 0
        val updatedTargets = state.targets.mapNotNull { t ->
            // EMP resets enemy charge progress & shatters enemy shields / deals light pulse
            val nextHp = t.hp - EMP_SHOCKWAVE_DAMAGE
            if (nextHp <= 0) {
                extraScore += t.kind.scoreValue / 2
                explosions += ArExplosionRing(
                    id = "exp_${t.id}_${random.nextInt(999)}",
                    azimuthDeg = t.azimuthDeg,
                    elevationDeg = t.elevationDeg,
                    colorKey = "cyan"
                )
                null
            } else {
                t.copy(
                    hp = nextHp,
                    attackProgress = 0f,
                    hasShield = false,
                    hitFlashMs = 220L
                )
            }
        }
        if (extraScore > 0) {
            updatedPlayers[playerIdx] = updatedPlayers[playerIdx].copy(score = updatedPlayers[playerIdx].score + extraScore)
            popups += ArFloatingPopup(
                id = "pop_emp_${random.nextInt(9999)}",
                text = "EMP +$extraScore",
                azimuthDeg = shooter.aimAzimuthDeg,
                elevationDeg = shooter.aimElevationDeg + 6f,
                isCrit = true
            )
        }
        val nextState = state.copy(
            players = updatedPlayers,
            targets = updatedTargets
        )
        return SimulationOutput(
            state = nextState,
            popups = popups,
            explosions = explosions,
            events = listOf("shield")
        )
    }

    private fun handleFire(
        state: LightWarsState,
        playerIdx: Int,
        action: LightWarsAction,
        random: Random
    ): SimulationOutput {
        val shooter = state.players[playerIdx]
        val weapon = action.weapon
        if (shooter.overheated || shooter.energy < weapon.energyCost) {
            return SimulationOutput(state)
        }

        val aimAz = LightWarsArMath.normalizeAzimuth(action.aimAzimuthDeg)
        val aimEl = action.aimElevationDeg.coerceIn(-48f, 48f)

        val enemyPlayers = if (state.mode == ArGameMode.MULTIPLAYER_ARENA) {
            state.players.filter { it.peerId != shooter.peerId && it.hp > 0 && it.respawnMs <= 0L }
        } else {
            emptyList()
        }

        val hit = LightWarsArMath.evaluateShot(
            aimAzimuthDeg = aimAz,
            aimElevationDeg = aimEl,
            weapon = weapon,
            targets = state.targets,
            enemyPlayers = enemyPlayers
        )

        // If client claimed a specific entity id inside generous latency tolerance, verify it
        val resolvedTargetId = hit.hitTargetId ?: action.claimedTargetId?.takeIf { claimedId ->
            val t = state.targets.firstOrNull { it.id == claimedId } ?: return@takeIf false
            LightWarsArMath.angularDistance(aimAz, aimEl, t.azimuthDeg, t.elevationDeg) <=
                max(weapon.hitRadiusDeg, t.kind.angularSizeDeg) + 7.5f
        }
        val resolvedPlayerId = if (resolvedTargetId == null) {
            hit.hitPlayerId ?: action.claimedPlayerId?.takeIf { claimedPeer ->
                val ep = enemyPlayers.firstOrNull { it.peerId == claimedPeer } ?: return@takeIf false
                LightWarsArMath.angularDistance(aimAz, aimEl, ep.beaconAzimuthDeg, ep.beaconElevationDeg) <=
                    weapon.hitRadiusDeg + 11f
            }
        } else null

        val updatedPlayers = state.players.toMutableList()
        val heatGain = when (weapon) {
            ArWeaponType.PULSE_LASER -> 6.5f
            ArWeaponType.PLASMA_BURST -> 15f
            ArWeaponType.RAIL_BEAM -> 26f
        }
        val nextHeat = (shooter.heat + heatGain).coerceIn(0f, 100f)
        val nowOverheated = nextHeat >= 99.5f
        var nextShooter = shooter.copy(
            energy = (shooter.energy - weapon.energyCost).coerceAtLeast(0f),
            heat = nextHeat,
            overheated = nowOverheated,
            aimAzimuthDeg = aimAz,
            aimElevationDeg = aimEl
        )
        var updatedTargets = state.targets
        val events = mutableListOf("shot")
        val popups = mutableListOf<ArFloatingPopup>()
        val explosions = mutableListOf<ArExplosionRing>()
        var totalHits = state.totalHits
        var totalCrits = state.totalCrits

        val isHit = resolvedTargetId != null || resolvedPlayerId != null
        val isCrit = isHit && hit.isCrit

        if (resolvedTargetId != null) {
            val targetIdx = updatedTargets.indexOfFirst { it.id == resolvedTargetId }
            if (targetIdx >= 0) {
                val target = updatedTargets[targetIdx]
                totalHits++
                if (isCrit) totalCrits++
                val shieldMult = if (target.hasShield && !weapon.piercesShield) 0.5f else 1f
                val critMult = if (isCrit) 1.75f else 1f
                val dmg = (weapon.damage * critMult * shieldMult).toInt().coerceAtLeast(1)
                val newHp = target.hp - dmg
                val mutableTargets = updatedTargets.toMutableList()

                if (newHp <= 0) {
                    mutableTargets.removeAt(targetIdx)
                    val nextCombo = (nextShooter.combo + 1).coerceAtMost(12)
                    val comboMult = 1f + (nextCombo - 1) * 0.15f
                    val points = (target.kind.scoreValue * comboMult * (if (isCrit) 1.3f else 1f)).toInt()
                    var nextHp = nextShooter.hp
                    var nextEnergy = nextShooter.energy
                    when (target.kind) {
                        ArTargetKind.MEDKIT_ORB -> {
                            nextHp = (nextHp + 28).coerceAtMost(nextShooter.maxHp)
                            events += "heal"
                            popups += ArFloatingPopup(
                                id = "p_${random.nextInt(99999)}",
                                text = "+۲۸ سلامت",
                                azimuthDeg = target.azimuthDeg,
                                elevationDeg = target.elevationDeg,
                                isHeal = true
                            )
                        }
                        ArTargetKind.OVERCHARGE_ORB -> {
                            nextEnergy = nextShooter.maxEnergy
                            nextShooter = nextShooter.copy(shieldCooldownMs = 0L)
                            popups += ArFloatingPopup(
                                id = "p_${random.nextInt(99999)}",
                                text = "انرژی کامل!",
                                azimuthDeg = target.azimuthDeg,
                                elevationDeg = target.elevationDeg,
                                isCrit = true
                            )
                        }
                        else -> {
                            popups += ArFloatingPopup(
                                id = "p_${random.nextInt(99999)}",
                                text = if (isCrit) "CRIT +$points" else "+$points",
                                azimuthDeg = target.azimuthDeg,
                                elevationDeg = target.elevationDeg,
                                isCrit = isCrit,
                                isKill = true
                            )
                        }
                    }
                    nextShooter = nextShooter.copy(
                        hp = nextHp,
                        energy = nextEnergy,
                        score = nextShooter.score + points,
                        kills = nextShooter.kills + 1,
                        combo = nextCombo,
                        comboTimerMs = COMBO_WINDOW_MS
                    )
                    explosions += ArExplosionRing(
                        id = "e_${target.id}",
                        azimuthDeg = target.azimuthDeg,
                        elevationDeg = target.elevationDeg,
                        colorKey = when (target.kind) {
                            ArTargetKind.BOSS_CORE -> "gold"
                            ArTargetKind.CRYSTAL_NODE -> "magenta"
                            ArTargetKind.MEDKIT_ORB -> "green"
                            else -> "cyan"
                        }
                    )
                    events += "kill"
                } else {
                    mutableTargets[targetIdx] = target.copy(
                        hp = newHp,
                        hitFlashMs = 150L,
                        hasShield = if (weapon.piercesShield) false else target.hasShield
                    )
                    popups += ArFloatingPopup(
                        id = "p_${random.nextInt(99999)}",
                        text = if (isCrit) "CRIT -$dmg" else "-$dmg",
                        azimuthDeg = target.azimuthDeg,
                        elevationDeg = target.elevationDeg,
                        isCrit = isCrit
                    )
                    events += if (isCrit) "crit" else "hit"
                }
                // PLASMA_BURST AoE splash damages nearby clustered drones within 14 degrees
                if (weapon == ArWeaponType.PLASMA_BURST) {
                    val splashDmg = (dmg * 0.45f).toInt().coerceAtLeast(8)
                    val survivors = mutableListOf<ArTarget>()
                    for (other in mutableTargets) {
                        if (other.id != resolvedTargetId &&
                            LightWarsArMath.angularDistance(other.azimuthDeg, other.elevationDeg, target.azimuthDeg, target.elevationDeg) <= 14.5f
                        ) {
                            val rem = other.hp - splashDmg
                            if (rem <= 0) {
                                nextShooter = nextShooter.copy(
                                    score = nextShooter.score + other.kind.scoreValue,
                                    kills = nextShooter.kills + 1
                                )
                                explosions += ArExplosionRing(
                                    id = "spl_${other.id}",
                                    azimuthDeg = other.azimuthDeg,
                                    elevationDeg = other.elevationDeg,
                                    colorKey = "amber"
                                )
                                popups += ArFloatingPopup(
                                    id = "sp_${random.nextInt(99999)}",
                                    text = "SPLASH +${other.kind.scoreValue}",
                                    azimuthDeg = other.azimuthDeg,
                                    elevationDeg = other.elevationDeg,
                                    isKill = true
                                )
                            } else {
                                survivors += other.copy(hp = rem, hitFlashMs = 130L)
                            }
                        } else {
                            survivors += other
                        }
                    }
                    updatedTargets = survivors
                } else {
                    updatedTargets = mutableTargets
                }
            }
        } else if (resolvedPlayerId != null) {
            val victimIdx = updatedPlayers.indexOfFirst { it.peerId == resolvedPlayerId }
            if (victimIdx >= 0) {
                val victim = updatedPlayers[victimIdx]
                totalHits++
                if (isCrit) totalCrits++
                val shieldMult = if (victim.isShieldActive && !weapon.piercesShield) 0.25f else 1f
                val critMult = if (isCrit) 1.5f else 1f
                val dmg = (weapon.damage * critMult * shieldMult).toInt().coerceAtLeast(1)
                val newHp = (victim.hp - dmg).coerceAtLeast(0)
                if (newHp <= 0) {
                    updatedPlayers[victimIdx] = victim.copy(
                        hp = 0,
                        deaths = victim.deaths + 1,
                        combo = 0,
                        respawnMs = MULTIPLAYER_RESPAWN_MS
                    )
                    nextShooter = nextShooter.copy(
                        score = nextShooter.score + 300,
                        kills = nextShooter.kills + 1,
                        combo = (nextShooter.combo + 1).coerceAtMost(12),
                        comboTimerMs = COMBO_WINDOW_MS
                    )
                    explosions += ArExplosionRing(
                        id = "ep_${random.nextInt(99999)}",
                        azimuthDeg = victim.beaconAzimuthDeg,
                        elevationDeg = victim.beaconElevationDeg,
                        colorKey = "red"
                    )
                    popups += ArFloatingPopup(
                        id = "pp_${random.nextInt(99999)}",
                        text = "حذف شد! +300",
                        azimuthDeg = victim.beaconAzimuthDeg,
                        elevationDeg = victim.beaconElevationDeg,
                        isCrit = true,
                        isKill = true
                    )
                    events += "kill"
                } else {
                    updatedPlayers[victimIdx] = victim.copy(hp = newHp)
                    popups += ArFloatingPopup(
                        id = "pp_${random.nextInt(99999)}",
                        text = if (isCrit) "CRIT -$dmg" else "-$dmg",
                        azimuthDeg = victim.beaconAzimuthDeg,
                        elevationDeg = victim.beaconElevationDeg,
                        isCrit = isCrit
                    )
                    events += if (isCrit) "crit" else "hit"
                }
            }
        }

        updatedPlayers[playerIdx] = nextShooter

        val beam = ArLaserBeam(
            id = "b_${random.nextInt(999_999)}",
            ownerPeerId = shooter.peerId,
            weapon = weapon,
            targetAzimuthDeg = aimAz,
            targetElevationDeg = aimEl,
            isHit = isHit,
            isCrit = isCrit,
            remainingMs = weapon.beamDurationMs,
            totalMs = weapon.beamDurationMs
        )

        var nextState = state.copy(
            targets = updatedTargets,
            players = updatedPlayers,
            lastShotEvent = beam,
            totalHits = totalHits,
            totalShots = state.totalShots + 1,
            totalCrits = totalCrits
        )

        // Check multiplayer score victory
        if (nextState.mode == ArGameMode.MULTIPLAYER_ARENA && nextShooter.score >= nextState.targetScore) {
            nextState = nextState.copy(
                phase = "ended",
                winnerPeerId = nextShooter.peerId,
                winnerName = nextShooter.name,
                endReason = "برنده: ${nextShooter.name} (${nextShooter.score} امتیاز)"
            )
            events += "end"
        }

        // Check wave clear or respawn in multiplayer
        if (nextState.phase == "playing") {
            if (nextState.mode == ArGameMode.SOLO_WAVES && nextState.targets.none { it.kind.canAttack || it.kind == ArTargetKind.CRYSTAL_NODE }) {
                nextState = spawnWaveTargets(nextState.copy(targets = emptyList()), nextState.wave + 1, random)
                events += "wave"
            } else if (nextState.mode == ArGameMode.MULTIPLAYER_ARENA && nextState.targets.size < 3) {
                nextState = spawnWaveTargets(nextState, nextState.wave, random)
            }
        }

        return SimulationOutput(
            state = nextState,
            spawnedBeams = listOf(beam),
            popups = popups,
            explosions = explosions,
            events = events
        )
    }

    /**
     * Fixed-timestep host simulation tick.
     */
    fun tick(
        state: LightWarsState,
        deltaMs: Long,
        localPeerId: String,
        random: Random = Random.Default
    ): SimulationOutput {
        if (state.phase != "playing") return SimulationOutput(state)
        val dtSec = (deltaMs.coerceIn(1L, 120L)) / 1000f
        val events = mutableListOf<String>()
        val beams = mutableListOf<ArLaserBeam>()
        var incomingDamage = 0

        val updatedPlayers = state.players.map { p ->
            val nextShield = (p.shieldActiveMs - deltaMs).coerceAtLeast(0L)
            val nextCd = (p.shieldCooldownMs - deltaMs).coerceAtLeast(0L)
            val nextComboTimer = (p.comboTimerMs - deltaMs).coerceAtLeast(0L)
            val nextCombo = if (nextComboTimer == 0L) 0 else p.combo
            val nextEnergy = (p.energy + ENERGY_REGEN_PER_SEC * dtSec).coerceAtMost(p.maxEnergy)
            val coolRate = if (p.overheated) 24f else 18f
            val nextHeat = (p.heat - coolRate * dtSec).coerceAtLeast(0f)
            val nextOverheated = if (p.overheated && nextHeat <= 25f) false else p.overheated
            val nextRespawn = (p.respawnMs - deltaMs).coerceAtLeast(0L)
            val respawnedHp = if (p.respawnMs > 0L && nextRespawn == 0L) p.maxHp else p.hp
            p.copy(
                hp = respawnedHp,
                energy = nextEnergy,
                heat = nextHeat,
                overheated = nextOverheated,
                combo = nextCombo,
                comboTimerMs = nextComboTimer,
                shieldActiveMs = nextShield,
                shieldCooldownMs = nextCd,
                respawnMs = nextRespawn
            )
        }.toMutableList()

        val updatedTargets = state.targets.map { t ->
            val nextAz = LightWarsArMath.normalizeAzimuth(t.azimuthDeg + t.angularSpeedDegPerSec * dtSec)
            val nextPhase = t.bobPhase + dtSec * 2.2f
            val nextEl = (t.elevationDeg + sin(nextPhase) * 3.5f * dtSec).coerceIn(-28f, 28f)
            val nextFlash = (t.hitFlashMs - deltaMs).coerceAtLeast(0L)
            var nextCharge = t.attackProgress
            if (t.kind.canAttack && state.mode == ArGameMode.SOLO_WAVES) {
                nextCharge += deltaMs.toFloat() / max(1000L, t.kind.chargeDurationMs).toFloat()
                if (nextCharge >= 1f) {
                    nextCharge = 0f
                    val idx = updatedPlayers.indexOfFirst { it.peerId == localPeerId }
                    if (idx >= 0) {
                        val targetPlayer = updatedPlayers[idx]
                        val rawDmg = t.kind.attackDamage
                        val finalDmg = if (targetPlayer.isShieldActive) (rawDmg * 0.2f).toInt().coerceAtLeast(1) else rawDmg
                        val nextHp = (targetPlayer.hp - finalDmg).coerceAtLeast(0)
                        updatedPlayers[idx] = targetPlayer.copy(hp = nextHp)
                        incomingDamage += finalDmg
                        beams += ArLaserBeam(
                            id = "eb_${t.id}_${random.nextInt(999)}",
                            ownerPeerId = t.id,
                            weapon = ArWeaponType.PULSE_LASER,
                            targetAzimuthDeg = t.azimuthDeg,
                            targetElevationDeg = t.elevationDeg,
                            isEnemyBeam = true,
                            remainingMs = 260L,
                            totalMs = 260L
                        )
                        events += "damage"
                    }
                }
            }
            t.copy(
                azimuthDeg = nextAz,
                elevationDeg = nextEl,
                bobPhase = nextPhase,
                hitFlashMs = nextFlash,
                attackProgress = nextCharge
            )
        }

        var nextPhase = state.phase
        var winnerId = state.winnerPeerId
        var winnerName = state.winnerName
        var endReason = state.endReason
        val nextMatchMs = if (state.mode == ArGameMode.MULTIPLAYER_ARENA) {
            (state.remainingMatchMs - deltaMs).coerceAtLeast(0L)
        } else {
            state.remainingMatchMs
        }
        val nextWaveBannerMs = (state.waveBannerMs - deltaMs).coerceAtLeast(0L)

        if (state.mode == ArGameMode.SOLO_WAVES) {
            val local = updatedPlayers.firstOrNull { it.peerId == localPeerId }
            if (local != null && local.hp <= 0) {
                nextPhase = "ended"
                winnerId = ""
                winnerName = ""
                endReason = "موج ${state.wave} • امتیاز نهایی: ${local.score}"
                events += "end"
            }
        } else if (state.mode == ArGameMode.MULTIPLAYER_ARENA && nextMatchMs == 0L) {
            val top = updatedPlayers.maxByOrNull { it.score }
            nextPhase = "ended"
            winnerId = top?.peerId.orEmpty()
            winnerName = top?.name.orEmpty()
            endReason = if (top != null) "پایان زمان • برنده: ${top.name} (${top.score})" else "پایان مسابقه"
            events += "end"
        }

        var nextState = state.copy(
            phase = nextPhase,
            remainingMatchMs = nextMatchMs,
            targets = updatedTargets,
            players = updatedPlayers,
            waveBannerMs = nextWaveBannerMs,
            winnerPeerId = winnerId,
            winnerName = winnerName,
            endReason = endReason
        )

        if (nextState.phase == "playing" && nextState.mode == ArGameMode.SOLO_WAVES &&
            nextState.targets.none { it.kind.canAttack || it.kind == ArTargetKind.CRYSTAL_NODE }
        ) {
            nextState = spawnWaveTargets(nextState.copy(targets = emptyList()), nextState.wave + 1, random)
            events += "wave"
        }

        return SimulationOutput(
            state = nextState,
            spawnedBeams = beams,
            events = events,
            incomingDamageToLocal = incomingDamage
        )
    }

    fun formatMatchTime(remainingMs: Long): String {
        val totalSec = (remainingMs / 1000L).coerceAtLeast(0L)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return "%02d:%02d".format(mins, secs)
    }
}
