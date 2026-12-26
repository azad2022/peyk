package com.example.games

import com.example.games.ar.PeykARShotProof
import com.example.games.ar.PeykARTargetBox
import com.example.games.ar.PeykARTrackingMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import kotlin.math.abs

@Serializable
enum class LaserTagWeapon(
    val labelFa: String,
    val damage: Int,
    val critMultiplier: Float,
    val energyCost: Float,
    val cooldownMs: Long,
    val beamDurationMs: Long,
    val lockToleranceBonus: Float
) {
    PULSE("پالس لیزر", 16, 1.35f, 10f, 260L, 190L, 0.035f),
    PLASMA("پلاسما", 28, 1.40f, 24f, 520L, 260L, 0.055f),
    RAIL("پرتو ریلی", 42, 1.50f, 38f, 920L, 340L, 0.025f)
}

@Serializable
enum class LaserTagLockLevel(val labelFa: String) {
    NONE("بدون هدف"),
    DETECTED("شناسایی بالاتنه"),
    NEAR("در حال هم‌راستایی"),
    LOCKED("قفل روی هدف"),
    READY("آماده شلیک!")
}

@Serializable
data class LaserTagPlayerState(
    val peerId: String,
    val name: String,
    val seat: Int,
    val hp: Int = 100,
    val maxHp: Int = 100,
    val energy: Float = 100f,
    val maxEnergy: Float = 100f,
    val score: Int = 0,
    val shotsFired: Int = 0,
    val hitsLanded: Int = 0,
    val critsLanded: Int = 0,
    val eliminations: Int = 0,
    val shieldRemainingMs: Long = 0L,
    val shieldCooldownMs: Long = 0L,
    val hitFlashMs: Long = 0L,
    val lastFireAtMs: Long = 0L,
    val isConnected: Boolean = true,
    val isCalibrated: Boolean = false,
    val streak: Int = 0,
    val bestStreak: Int = 0
) {
    val isShieldActive: Boolean get() = shieldRemainingMs > 0L
    val isAlive: Boolean get() = hp > 0
}

@Serializable
data class LaserTagShotEvent(
    val shotId: String,
    val shooterPeerId: String,
    val shooterName: String,
    val targetPeerId: String? = null,
    val targetName: String? = null,
    val weapon: LaserTagWeapon = LaserTagWeapon.PULSE,
    val hit: Boolean = false,
    val isCrit: Boolean = false,
    val damage: Int = 0,
    val blockedByShield: Boolean = false,
    val aimX: Float = 0.5f,
    val aimY: Float = 0.5f,
    val rejectReason: String = "",
    val trackingMode: String = "body_heuristic",
    val confidence: Float = 0f,
    val timestampMs: Long = 0L,
    val distanceM: Float? = null,
    val depthVerified: Boolean = false,
    val rangeBonusApplied: Boolean = false
)

@Serializable
data class LaserTagAction(
    val type: String, // CALIBRATE | START_MATCH | FIRE | EMP_SHIELD | REMATCH
    val shotId: String = "",
    val weapon: LaserTagWeapon = LaserTagWeapon.PULSE,
    val aimX: Float = 0.5f,
    val aimY: Float = 0.5f,
    val targetBox: PeykARTargetBox? = null,
    val confidence: Float = 0f,
    val trackingAgeMs: Long = 0L,
    val trackingMode: String = PeykARTrackingMode.NONE.wireName,
    val multipleTargetsDetected: Boolean = false,
    val markerVerified: Boolean = false,
    val markerPeerId: String? = null,
    val clientTimestampMs: Long = 0L,
    val distanceM: Float? = null,
    val depthVerified: Boolean = false,
    val shotProof: PeykARShotProof? = null
)

@Serializable
data class LaserTagState(
    val phase: String = "waiting", // waiting | calibration | countdown | playing | reconnecting | ended
    val isSoloPractice: Boolean = false,
    val countdownMs: Long = 0L,
    val remainingMatchMs: Long = LaserTagArEngine.MATCH_DURATION_MS,
    val reconnectGraceMs: Long = 0L,
    val disconnectedPeerName: String = "",
    val players: List<LaserTagPlayerState> = emptyList(),
    val lastShotEvent: LaserTagShotEvent? = null,
    val recentShots: List<LaserTagShotEvent> = emptyList(),
    val seenShotIds: List<String> = emptyList(),
    val practiceTargetHp: Int = 100,
    val practiceTargetMaxHp: Int = 100,
    val practiceTargetCenterX: Float = 0.5f,
    val practiceTargetCenterY: Float = 0.48f,
    val practiceTargetDir: Float = 1f,
    val practiceEliminations: Int = 0,
    val statusBanner: String = "",
    val winnerPeerId: String = "",
    val winnerName: String = "",
    val endReason: String = "",
    val roundNumber: Int = 1
)

object LaserTagCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    fun encodeState(state: LaserTagState): String = json.encodeToString(state)
    fun decodeState(raw: String): LaserTagState? = runCatching {
        if (raw.isBlank() || raw == "{}") null else json.decodeFromString<LaserTagState>(raw)
    }.getOrNull()

    fun encodeAction(action: LaserTagAction): String = json.encodeToString(action)
    fun decodeAction(raw: String): LaserTagAction? = runCatching {
        if (raw.isBlank() || raw == "{}") null else json.decodeFromString<LaserTagAction>(raw)
    }.getOrNull()
}

/**
 * Pure-Kotlin host-authoritative simulation engine for Peyk Laser Tag AR (`peyk.builtin.lasertag_ar`).
 *
 * Security & Fairness rules:
 * - Torso-only targeting (never targets head/face/eyes).
 * - Deduplicates every shot by unique `shotId`.
 * - Verifies session membership, cooldown, energy, target freshness, confidence, and multi-person ambiguity.
 * - Produces a single authoritative `LaserTagShotEvent` synced to BOTH shooter and victim devices.
 */
object LaserTagArEngine {
    const val MATCH_DURATION_MS = 120_000L
    const val COUNTDOWN_DURATION_MS = 3_200L
    const val RECONNECT_GRACE_MS = 15_000L
    const val SHIELD_DURATION_MS = 2_600L
    const val SHIELD_COOLDOWN_MS = 8_500L
    const val SHIELD_DAMAGE_FACTOR = 0.35f
    const val ENERGY_REGEN_PER_SEC = 18f
    const val MAX_TRACKING_AGE_MS = 650L
    const val MIN_HEURISTIC_CONFIDENCE = 0.42f
    const val MIN_MARKER_CONFIDENCE = 0.55f
    private const val MAX_SEEN_SHOT_IDS = 120

    fun createInitialState(
        playerSpecs: List<Pair<String, String>>,
        isSoloPractice: Boolean = false
    ): LaserTagState {
        val players = playerSpecs.distinctBy { it.first }.mapIndexed { idx, (peerId, name) ->
            LaserTagPlayerState(
                peerId = peerId,
                name = name.ifBlank { "بازیکن ${idx + 1}" },
                seat = idx,
                isCalibrated = false
            )
        }
        return LaserTagState(
            phase = when {
                isSoloPractice -> "calibration"
                players.size >= 2 -> "calibration"
                else -> "waiting"
            },
            isSoloPractice = isSoloPractice,
            players = players,
            statusBanner = if (isSoloPractice) {
                "حالت تمرین کالیبراسیون • دوربین را تنظیم و آماده را بزنید"
            } else if (players.size >= 2) {
                "هر دو بازیکن دوربین را روی بالاتنه تنظیم و دکمه «آماده‌ام» را بزنید"
            } else {
                "در انتظار پیوستن حریف از Wi-Fi Direct..."
            }
        )
    }

    fun evaluateLockLevel(
        target: PeykARTargetBox?,
        aimX: Float = 0.5f,
        aimY: Float = 0.5f,
        weapon: LaserTagWeapon = LaserTagWeapon.PULSE,
        multipleTargetsDetected: Boolean = false,
        markerVerified: Boolean = false
    ): LaserTagLockLevel {
        if (target == null) return LaserTagLockLevel.NONE
        val minConf = if (target.source == PeykARTrackingMode.MARKER.wireName || markerVerified) {
            MIN_MARKER_CONFIDENCE
        } else {
            MIN_HEURISTIC_CONFIDENCE
        }
        if (target.confidence < minConf * 0.65f) return LaserTagLockLevel.NONE

        val inTorso = target.containsTorsoHit(aimX, aimY, tolerance = weapon.lockToleranceBonus)
        val inCore = target.isPreciseCoreHit(aimX, aimY, radius = 0.085f + weapon.lockToleranceBonus * 0.5f)
        val distToTorso = kotlin.math.hypot((aimX - target.torsoX).toDouble(), (aimY - target.torsoY).toDouble()).toFloat()

        return when {
            inCore && target.confidence >= minConf && (!multipleTargetsDetected || markerVerified) ->
                LaserTagLockLevel.READY
            inTorso && target.confidence >= minConf && (!multipleTargetsDetected || markerVerified) ->
                LaserTagLockLevel.LOCKED
            distToTorso <= 0.24f ->
                LaserTagLockLevel.NEAR
            else ->
                LaserTagLockLevel.DETECTED
        }
    }

    fun applyAction(
        state: LaserTagState,
        senderPeerId: String,
        action: LaserTagAction,
        nowMs: Long = System.currentTimeMillis()
    ): LaserTagState {
        val shooterIdx = state.players.indexOfFirst { it.peerId == senderPeerId }
        if (shooterIdx < 0) return state // Strictly reject non-members

        return when (action.type) {
            "CALIBRATE" -> {
                val updatedPlayers = state.players.toMutableList()
                updatedPlayers[shooterIdx] = updatedPlayers[shooterIdx].copy(isCalibrated = true)
                val readyToStart = if (state.isSoloPractice) {
                    updatedPlayers.firstOrNull()?.isCalibrated == true
                } else {
                    updatedPlayers.size >= 2 && updatedPlayers.all { it.isCalibrated }
                }
                if (readyToStart && (state.phase == "calibration" || state.phase == "waiting")) {
                    state.copy(
                        phase = "countdown",
                        countdownMs = COUNTDOWN_DURATION_MS,
                        players = updatedPlayers,
                        statusBanner = "دوئل در حال شروع..."
                    )
                } else {
                    state.copy(
                        phase = if (updatedPlayers.size >= 2 || state.isSoloPractice) "calibration" else "waiting",
                        players = updatedPlayers,
                        statusBanner = "در انتظار آمادگی حریف..."
                    )
                }
            }

            "START_MATCH" -> {
                if (state.phase == "waiting" || state.phase == "calibration") {
                    state.copy(
                        phase = "countdown",
                        countdownMs = COUNTDOWN_DURATION_MS,
                        statusBanner = "آماده‌باش!"
                    )
                } else state
            }

            "EMP_SHIELD" -> {
                if (state.phase != "playing") return state
                val p = state.players[shooterIdx]
                if (!p.isAlive || p.shieldCooldownMs > 0L) return state
                val updatedPlayers = state.players.toMutableList()
                updatedPlayers[shooterIdx] = p.copy(
                    shieldRemainingMs = SHIELD_DURATION_MS,
                    shieldCooldownMs = SHIELD_COOLDOWN_MS
                )
                state.copy(
                    players = updatedPlayers,
                    statusBanner = "سپر EMP ${p.name} فعال شد!"
                )
            }

            "FIRE" -> handleFire(state, shooterIdx, action, nowMs)

            "REMATCH" -> {
                val reset = state.players.map {
                    it.copy(
                        hp = it.maxHp,
                        energy = it.maxEnergy,
                        score = 0,
                        shotsFired = 0,
                        hitsLanded = 0,
                        critsLanded = 0,
                        eliminations = 0,
                        shieldRemainingMs = 0L,
                        shieldCooldownMs = 0L,
                        hitFlashMs = 0L,
                        lastFireAtMs = 0L,
                        isCalibrated = true,
                        streak = 0,
                        bestStreak = 0
                    )
                }
                state.copy(
                    phase = "countdown",
                    countdownMs = COUNTDOWN_DURATION_MS,
                    remainingMatchMs = MATCH_DURATION_MS,
                    reconnectGraceMs = 0L,
                    disconnectedPeerName = "",
                    players = reset,
                    lastShotEvent = null,
                    recentShots = emptyList(),
                    seenShotIds = emptyList(),
                    practiceTargetHp = state.practiceTargetMaxHp,
                    practiceEliminations = 0,
                    winnerPeerId = "",
                    winnerName = "",
                    endReason = "",
                    statusBanner = "دور جدید دوئل!",
                    roundNumber = state.roundNumber + 1
                )
            }

            else -> state
        }
    }

    private fun handleFire(
        state: LaserTagState,
        shooterIdx: Int,
        action: LaserTagAction,
        nowMs: Long
    ): LaserTagState {
        if (state.phase != "playing") return state
        val shooter = state.players[shooterIdx]
        if (!shooter.isAlive) return state

        val shotId = action.shotId.ifBlank { "shot_${nowMs}_${UUID.randomUUID().toString().take(6)}" }
        if (shotId in state.seenShotIds) return state // Duplicate packet guard

        val weapon = action.weapon
        if (shooter.lastFireAtMs > 0L && (nowMs - shooter.lastFireAtMs) < (weapon.cooldownMs - 30L)) {
            return state // Cooldown guard
        }
        if (shooter.energy < weapon.energyCost) {
            return state // Energy guard
        }

        val aimX = action.aimX.coerceIn(0f, 1f)
        val aimY = action.aimY.coerceIn(0f, 1f)
        val targetBox = action.targetBox
        val fresh = action.trackingAgeMs in 0L..MAX_TRACKING_AGE_MS
        val isMarker = action.markerVerified || targetBox?.source == PeykARTrackingMode.MARKER.wireName
        val minConfidence = if (isMarker) MIN_MARKER_CONFIDENCE else MIN_HEURISTIC_CONFIDENCE

        val proofAgeBad = action.shotProof != null && action.shotProof.trackingAgeMs > MAX_TRACKING_AGE_MS
        val proofTargetMismatch = action.shotProof != null &&
            !action.shotProof.markerPeerId.isNullOrBlank() &&
            !action.markerPeerId.isNullOrBlank() &&
            action.shotProof.markerPeerId != action.markerPeerId

        val rejectReason = when {
            state.isSoloPractice -> ""
            targetBox == null -> "هدفی در کادر دیده نشد"
            !fresh || proofAgeBad -> "داده ردیابی قدیمی است"
            proofTargetMismatch -> "گواهی هدف (ShotProof) با نشانگر همخوان نیست"
            action.multipleTargetsDetected && !action.markerVerified -> "چند نفر در کادر؛ حریف را انتخاب یا نشانگر اسکن کنید"
            action.confidence < minConfidence -> "اطمینان قفل پایین است"
            !targetBox.containsTorsoHit(aimX, aimY, weapon.lockToleranceBonus) -> "نشانه خارج از ناحیه بالاتنه است"
            else -> ""
        }

        var isHit = false
        var isCrit = false
        var damage = 0
        var blockedByShield = false
        var victimPeerId: String? = null
        var victimName: String? = null

        val updatedPlayers = state.players.toMutableList()
        var nextPracticeHp = state.practiceTargetHp
        var nextPracticeElims = state.practiceEliminations
        var nextPhase = state.phase
        var winnerId = state.winnerPeerId
        var winnerName = state.winnerName
        var endReason = state.endReason

        var rangeBonusApplied = false
        val effDistM = action.distanceM ?: targetBox?.estimatedDistanceM
        val isDepthVerified = action.depthVerified || targetBox?.depthVerified == true

        if (state.isSoloPractice) {
            // Practice virtual torso silhouette moves across viewport
            val dx = abs(aimX - state.practiceTargetCenterX)
            val dy = abs(aimY - state.practiceTargetCenterY)
            val hitVirtual = dx <= (0.14f + weapon.lockToleranceBonus) && dy <= (0.20f + weapon.lockToleranceBonus)
            if (hitVirtual) {
                isHit = true
                isCrit = dx <= 0.055f && dy <= 0.075f
                damage = if (isCrit) (weapon.damage * weapon.critMultiplier).toInt() else weapon.damage
                victimPeerId = "practice_dummy"
                victimName = "هدف تمرینی"
                nextPracticeHp -= damage
                if (nextPracticeHp <= 0) {
                    nextPracticeElims++
                    nextPracticeHp = state.practiceTargetMaxHp
                }
            }
            val nextStreak = if (isHit) shooter.streak + 1 else 0
            updatedPlayers[shooterIdx] = shooter.copy(
                energy = (shooter.energy - weapon.energyCost).coerceAtLeast(0f),
                shotsFired = shooter.shotsFired + 1,
                hitsLanded = shooter.hitsLanded + if (isHit) 1 else 0,
                critsLanded = shooter.critsLanded + if (isCrit) 1 else 0,
                score = shooter.score + (if (isCrit) damage * 2 else damage),
                eliminations = nextPracticeElims,
                streak = nextStreak,
                bestStreak = maxOf(shooter.bestStreak, nextStreak),
                lastFireAtMs = nowMs
            )
        } else {
            // Multiplayer duel: resolve victim strictly by marker peerId or remaining connected opponent
            val candidateVictimIdx = when {
                !action.markerPeerId.isNullOrBlank() ->
                    updatedPlayers.indexOfFirst { it.peerId == action.markerPeerId && it.peerId != shooter.peerId && it.isAlive }
                else ->
                    updatedPlayers.indexOfFirst { it.peerId != shooter.peerId && it.isAlive }
            }

            if (rejectReason.isEmpty() && candidateVictimIdx >= 0 && targetBox != null) {
                val victim = updatedPlayers[candidateVictimIdx]
                isHit = true
                isCrit = targetBox.isPreciseCoreHit(aimX, aimY, radius = 0.075f)
                var baseDmg = if (isCrit) (weapon.damage * weapon.critMultiplier).toInt() else weapon.damage
                // Optimal depth-range tactical bonus when depth is genuinely verified
                if (isDepthVerified && effDistM != null) {
                    if (weapon == LaserTagWeapon.PLASMA && effDistM <= 3.5f) {
                        baseDmg = (baseDmg * 1.22f).toInt()
                        rangeBonusApplied = true
                    } else if (weapon == LaserTagWeapon.RAIL && isCrit && effDistM >= 4.0f) {
                        baseDmg = (baseDmg * 1.20f).toInt()
                        rangeBonusApplied = true
                    }
                }
                blockedByShield = victim.isShieldActive
                damage = if (blockedByShield) (baseDmg * SHIELD_DAMAGE_FACTOR).toInt().coerceAtLeast(2) else baseDmg
                victimPeerId = victim.peerId
                victimName = victim.name
                val nextHp = (victim.hp - damage).coerceAtLeast(0)
                val eliminated = nextHp <= 0
                val nextStreak = shooter.streak + 1
                updatedPlayers[candidateVictimIdx] = victim.copy(
                    hp = nextHp,
                    hitFlashMs = 360L
                )
                updatedPlayers[shooterIdx] = shooter.copy(
                    energy = (shooter.energy - weapon.energyCost).coerceAtLeast(0f),
                    shotsFired = shooter.shotsFired + 1,
                    hitsLanded = shooter.hitsLanded + 1,
                    critsLanded = shooter.critsLanded + if (isCrit) 1 else 0,
                    score = shooter.score + (if (isCrit) damage * 2 else damage) + (if (eliminated) 100 else 0),
                    eliminations = shooter.eliminations + if (eliminated) 1 else 0,
                    streak = nextStreak,
                    bestStreak = maxOf(shooter.bestStreak, nextStreak),
                    lastFireAtMs = nowMs
                )
                val alivePlayers = updatedPlayers.filter { it.isAlive }
                if (eliminated && alivePlayers.size <= 1) {
                    val soleWinner = alivePlayers.firstOrNull() ?: shooter
                    nextPhase = "ended"
                    winnerId = soleWinner.peerId
                    winnerName = soleWinner.name
                    endReason = "${soleWinner.name} در دوئل تاکتیکی AR پیروز شد!"
                }
            } else {
                updatedPlayers[shooterIdx] = shooter.copy(
                    energy = (shooter.energy - weapon.energyCost).coerceAtLeast(0f),
                    shotsFired = shooter.shotsFired + 1,
                    streak = 0,
                    lastFireAtMs = nowMs
                )
            }
        }

        val shotEvent = LaserTagShotEvent(
            shotId = shotId,
            shooterPeerId = shooter.peerId,
            shooterName = shooter.name,
            targetPeerId = victimPeerId,
            targetName = victimName,
            weapon = weapon,
            hit = isHit,
            isCrit = isCrit,
            damage = damage,
            blockedByShield = blockedByShield,
            aimX = aimX,
            aimY = aimY,
            rejectReason = if (isHit) "" else rejectReason,
            trackingMode = action.trackingMode,
            confidence = action.confidence,
            timestampMs = nowMs,
            distanceM = effDistM,
            depthVerified = isDepthVerified,
            rangeBonusApplied = rangeBonusApplied
        )

        val nextSeen = (state.seenShotIds + shotId).takeLast(MAX_SEEN_SHOT_IDS)
        val nextRecent = (state.recentShots + shotEvent).takeLast(8)

        return state.copy(
            phase = nextPhase,
            players = updatedPlayers,
            lastShotEvent = shotEvent,
            recentShots = nextRecent,
            seenShotIds = nextSeen,
            practiceTargetHp = nextPracticeHp,
            practiceEliminations = nextPracticeElims,
            winnerPeerId = winnerId,
            winnerName = winnerName,
            endReason = endReason
        )
    }

    fun onPeerDisconnected(state: LaserTagState, peerId: String): LaserTagState {
        val updated = state.players.map {
            if (it.peerId == peerId) it.copy(isConnected = false) else it
        }
        val leavingPlayer = updated.firstOrNull { it.peerId == peerId }
        val leftName = leavingPlayer?.name.orEmpty()
        return if (state.phase == "playing" && !state.isSoloPractice && leavingPlayer?.isAlive == true) {
            state.copy(
                phase = "reconnecting",
                reconnectGraceMs = RECONNECT_GRACE_MS,
                disconnectedPeerName = leftName,
                players = updated,
                statusBanner = "ارتباط با $leftName قطع شد؛ در انتظار اتصال مجدد..."
            )
        } else {
            state.copy(players = updated)
        }
    }

    fun onPeerReconnected(state: LaserTagState, peerId: String): LaserTagState {
        val updated = state.players.map {
            if (it.peerId == peerId) it.copy(isConnected = true) else it
        }
        val allBack = updated.all { it.isConnected }
        return if (state.phase == "reconnecting" && allBack) {
            state.copy(
                phase = "playing",
                reconnectGraceMs = 0L,
                disconnectedPeerName = "",
                players = updated,
                statusBanner = "اتصال برقرار شد؛ ادامه دوئل!"
            )
        } else {
            state.copy(players = updated)
        }
    }

    fun tick(state: LaserTagState, dtMs: Long): LaserTagState {
        val clampedDt = dtMs.coerceIn(1L, 120L)
        val dtSec = clampedDt / 1000f
        return when (state.phase) {
            "countdown" -> {
                val next = (state.countdownMs - clampedDt).coerceAtLeast(0L)
                if (next <= 0L) {
                    state.copy(
                        phase = "playing",
                        countdownMs = 0L,
                        statusBanner = "شلیک آزاد! هدف: بالاتنه حریف"
                    )
                } else {
                    state.copy(countdownMs = next)
                }
            }

            "reconnecting" -> {
                val nextGrace = (state.reconnectGraceMs - clampedDt).coerceAtLeast(0L)
                if (nextGrace <= 0L) {
                    val survivor = state.players.firstOrNull { it.isConnected }
                    state.copy(
                        phase = "ended",
                        reconnectGraceMs = 0L,
                        winnerPeerId = survivor?.peerId.orEmpty(),
                        winnerName = survivor?.name.orEmpty(),
                        endReason = "زمان اتصال مجدد حریف به پایان رسید."
                    )
                } else {
                    state.copy(reconnectGraceMs = nextGrace)
                }
            }

            "playing" -> {
                val nextMatch = (state.remainingMatchMs - clampedDt).coerceAtLeast(0L)
                val nextPlayers = state.players.map { p ->
                    p.copy(
                        energy = (p.energy + ENERGY_REGEN_PER_SEC * dtSec).coerceAtMost(p.maxEnergy),
                        shieldRemainingMs = (p.shieldRemainingMs - clampedDt).coerceAtLeast(0L),
                        shieldCooldownMs = (p.shieldCooldownMs - clampedDt).coerceAtLeast(0L),
                        hitFlashMs = (p.hitFlashMs - clampedDt).coerceAtLeast(0L)
                    )
                }
                var px = state.practiceTargetCenterX
                var pDir = state.practiceTargetDir
                if (state.isSoloPractice) {
                    px += pDir * 0.16f * dtSec
                    if (px > 0.78f) {
                        px = 0.78f
                        pDir = -1f
                    } else if (px < 0.22f) {
                        px = 0.22f
                        pDir = 1f
                    }
                }
                if (nextMatch <= 0L) {
                    val leader = nextPlayers.maxWithOrNull(compareBy({ it.hp }, { it.score }))
                    state.copy(
                        phase = "ended",
                        remainingMatchMs = 0L,
                        players = nextPlayers,
                        practiceTargetCenterX = px,
                        practiceTargetDir = pDir,
                        winnerPeerId = leader?.peerId.orEmpty(),
                        winnerName = leader?.name.orEmpty(),
                        endReason = if (state.isSoloPractice) "پایان تمرین کالیبراسیون!" else "زمان دوئل به پایان رسید؛ برنده: ${leader?.name.orEmpty()}"
                    )
                } else {
                    state.copy(
                        remainingMatchMs = nextMatch,
                        players = nextPlayers,
                        practiceTargetCenterX = px,
                        practiceTargetDir = pDir
                    )
                }
            }

            else -> state
        }
    }

    fun formatMatchTime(remainingMs: Long): String {
        val totalSec = ((remainingMs + 999L) / 1000L).coerceAtLeast(0L)
        val m = totalSec / 60L
        val s = totalSec % 60L
        return "%d:%02d".format(m, s)
    }
}
