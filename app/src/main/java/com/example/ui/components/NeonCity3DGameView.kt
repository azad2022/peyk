package com.example.ui.components

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.games.ActiveGameSession
import com.example.games.GameBridgeEvent
import com.example.games.GameSessionManager
import com.example.games.NeonCity3DEngine
import com.example.games.NeonCityActionPayload
import com.example.games.NeonCityAudioHaptics
import com.example.games.NeonCityMatchState
import com.example.games.NeonPilotStatus
import com.example.games.NeonRingKind
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
fun NeonCity3DGameView(
    session: ActiveGameSession,
    sessionManager: GameSessionManager,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalChatPalette.current
    val haptics = LocalHapticFeedback.current
    val isSoloFreeFlight = session.isLocalOnly && !session.isBotMode

    var matchState by remember(session.sessionId) {
        mutableStateOf(
            NeonCity3DEngine.decodeState(session.stateJson)
                ?: NeonCity3DEngine.createInitialState(session.players, endlessSolo = isSoloFreeFlight)
        )
    }

    val scratch = remember(session.sessionId) { NeonCityScratchBuffer() }
    val runtime = remember(session.sessionId) { NeonFlightRuntime(matchState.matchSeed) }
    val audioHaptics = remember(session.sessionId) { NeonCityAudioHaptics(context) }

    DisposableEffect(session.sessionId) {
        onDispose { audioHaptics.release() }
    }

    // Throttled HUD snapshots updated at ~8Hz or on discrete events (prevents 60fps UI recomposition!)
    var hudScore by remember(session.sessionId) { mutableIntStateOf(0) }
    var hudRings by remember(session.sessionId) { mutableIntStateOf(0) }
    var hudCombo by remember(session.sessionId) { mutableIntStateOf(1) }
    var hudHp by remember(session.sessionId) { mutableIntStateOf(3) }
    var hudSpeedKmh by remember(session.sessionId) { mutableIntStateOf(439) }
    var hudNitro by remember(session.sessionId) { mutableFloatStateOf(0.6f) }
    var hudFps by remember(session.sessionId) { mutableIntStateOf(60) }

    var isBoostUi by remember(session.sessionId) { mutableStateOf(false) }
    var autoPilotUi by remember(session.sessionId) { mutableStateOf(false) }
    var isThirdPersonUi by remember(session.sessionId) { mutableStateOf(true) }
    var isMutedUi by remember(session.sessionId) { mutableStateOf(false) }
    var themeIndexUi by remember(session.sessionId) { mutableIntStateOf(0) }
    var calloutText by remember(session.sessionId) { mutableStateOf<String?>(null) }

    fun publishMatchState(next: NeonCityMatchState) {
        matchState = next
        if (session.isHost && !session.isLocalOnly) {
            sessionManager.broadcastState(
                turnPeerId = "",
                stateJson = NeonCity3DEngine.encodeState(next)
            )
            if (next.ended) {
                val scoresJson = buildString {
                    append('{')
                    next.pilots.forEachIndexed { i, p ->
                        if (i > 0) append(',')
                        append('"').append(p.peerId).append("\":").append(p.score)
                    }
                    append('}')
                }
                sessionManager.finishGame(
                    winnerPeerId = next.winnerPeerId.orEmpty(),
                    winnerName = next.winnerName ?: "مساوی",
                    summaryText = next.statusBanner,
                    scoresJson = scoresJson
                )
            }
        }
    }

    fun resetFlight(seed: Int) {
        runtime.reset(seed)
        scratch.trailFilled = 0
        isBoostUi = false
        runtime.isBoost = false
        autoPilotUi = false
        runtime.autoPilot = false
        hudScore = 0
        hudRings = 0
        hudCombo = 1
        hudHp = 3
        hudSpeedKmh = 439
        hudNitro = 0.6f
        calloutText = null
    }

    fun buildSyncPayload() = NeonCityActionPayload(
        type = "SYNC_PILOT",
        score = runtime.score,
        rings = runtime.rings,
        combo = runtime.combo,
        maxCombo = runtime.maxCombo,
        hp = runtime.hp,
        distanceM = (runtime.craftZ * 0.25f).roundToInt(),
        xPos = runtime.craftX,
        yPos = runtime.craftY,
        zPos = runtime.craftZ,
        crashedOut = runtime.crashedOut
    )

    // Keep runtime rival roster synced smoothly without reallocating during onDraw
    LaunchedEffect(matchState.ended) {
        if (matchState.ended && !runtime.crashedOut) {
            audioHaptics.playVictoryFanfare()
        }
    }
    LaunchedEffect(matchState) {
        runtime.matchEnded = matchState.ended
        runtime.rivals = matchState.pilots.filter { it.peerId != session.myPeerId }
    }

    LaunchedEffect(session.sessionId) {
        if (session.isHost && !session.isLocalOnly && session.stateVersion == 0) {
            publishMatchState(matchState)
        }
    }

    LaunchedEffect(session.sessionId) {
        sessionManager.bridgeEvents.collect { ev ->
            when (ev) {
                is GameBridgeEvent.State -> {
                    if (!session.isHost) {
                        NeonCity3DEngine.decodeState(ev.stateJson)?.let { incoming ->
                            val seedChanged = incoming.matchSeed != matchState.matchSeed
                            matchState = incoming
                            if (seedChanged) {
                                resetFlight(incoming.matchSeed)
                            }
                        }
                    }
                }
                is GameBridgeEvent.Action -> {
                    if (session.isHost && !session.isLocalOnly) {
                        val payload = NeonCity3DEngine.decodeAction(ev.payloadJson) ?: return@collect
                        when (payload.type) {
                            "SYNC_PILOT" -> {
                                matchState = NeonCity3DEngine.updatePilotProgress(matchState, ev.senderPeerId, payload)
                            }
                            "RESET" -> {
                                sessionManager.clearEndedSummary()
                                val fresh = NeonCity3DEngine.createInitialState(
                                    sessionManager.activeSession.value?.players ?: session.players,
                                    endlessSolo = isSoloFreeFlight
                                )
                                resetFlight(fresh.matchSeed)
                                publishMatchState(fresh)
                            }
                        }
                    }
                }
                is GameBridgeEvent.PlayerJoined -> {
                    if (session.isHost && !session.isLocalOnly) {
                        val synced = NeonCity3DEngine.syncJoinedPlayers(
                            matchState,
                            sessionManager.activeSession.value?.players ?: session.players
                        )
                        publishMatchState(synced)
                    }
                }
                else -> Unit
            }
        }
    }

    // Dedicated Zero-Recomposition 60/120fps Flight, Physics, Collision & Sync Loop
    LaunchedEffect(session.sessionId, matchState.matchSeed) {
        var prevNanos = 0L
        var hudSyncAccum = 0f
        var netSyncAccum = 0f
        var fpsAccum = 0f
        var fpsFrames = 0
        var calloutTimer = 0f

        while (isActive) {
            withFrameNanos { nanos ->
                val dt = if (prevNanos == 0L) 0.016f else ((nanos - prevNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                prevNanos = nanos
                runtime.timeSec += dt
                scratch.stepVfx(dt)

                fpsAccum += dt
                fpsFrames++
                if (fpsAccum >= 0.5f) {
                    runtime.fpsVal = (fpsFrames / fpsAccum).roundToInt().coerceIn(1, 120)
                    fpsAccum = 0f
                    fpsFrames = 0
                }

                if (calloutTimer > 0f) {
                    calloutTimer -= dt
                    if (calloutTimer <= 0f) calloutText = null
                }
                if (runtime.hitFlashAlpha > 0f) {
                    runtime.hitFlashAlpha = (runtime.hitFlashAlpha - dt * 2.4f).coerceAtLeast(0f)
                }
                if (runtime.shakeMag > 0f) {
                    runtime.shakeMag = (runtime.shakeMag - dt * 16f).coerceAtLeast(0f)
                }
                if (runtime.invulnTimer > 0f) {
                    runtime.invulnTimer = (runtime.invulnTimer - dt).coerceAtLeast(0f)
                }
                if (runtime.nearMissCooldown > 0f) {
                    runtime.nearMissCooldown = (runtime.nearMissCooldown - dt).coerceAtLeast(0f)
                }
                if (runtime.streetSkimCooldown > 0f) {
                    runtime.streetSkimCooldown = (runtime.streetSkimCooldown - dt).coerceAtLeast(0f)
                }

                audioHaptics.engineActive = !runtime.matchEnded && !runtime.crashedOut
                audioHaptics.engineSpeedFactor = ((runtime.speed - 90f) / 145f).coerceIn(0.15f, 1.35f)

                if (!runtime.matchEnded && !runtime.crashedOut) {
                    if (runtime.isBoost) {
                        runtime.nitroCharge = (runtime.nitroCharge - dt * 18f).coerceAtLeast(0f)
                        if (runtime.nitroCharge <= 0.5f) {
                            runtime.isBoost = false
                            isBoostUi = false
                        }
                    } else {
                        runtime.nitroCharge = (runtime.nitroCharge + dt * 5.5f).coerceAtMost(100f)
                    }

                    val targetSpeed = if (runtime.isBoost) 248f else 124f
                    runtime.speed += (targetSpeed - runtime.speed) * (dt * 4.5f).coerceAtMost(1f)
                    runtime.camFov += ((if (runtime.isBoost) 450f else 540f) - runtime.camFov) * (dt * 4.5f).coerceAtMost(1f)
                    runtime.craftZ += runtime.speed * dt

                    if (runtime.autoPilot) {
                        val nextIdx = maxOf(1, floor(runtime.craftZ / NeonCity3DEngine.RING_SPACING).toInt() + 1)
                        val gate = NeonCity3DEngine.gateAt(nextIdx, runtime.matchSeed, runtime.timeSec)
                        runtime.velX += (gate.x - runtime.craftX) * 2.5f * dt
                        runtime.velY += (gate.y - runtime.craftY) * 2.5f * dt
                    }

                    val damp = (1f - dt * 5.2f).coerceIn(0.60f, 0.98f)
                    runtime.velX *= damp
                    runtime.velY *= damp
                    runtime.craftX += runtime.velX * dt
                    runtime.craftY = (runtime.craftY + runtime.velY * dt).coerceIn(
                        NeonCity3DEngine.MIN_ALTITUDE,
                        NeonCity3DEngine.MAX_ALTITUDE
                    )

                    val targetRoll = (-runtime.velX * 0.0042f).coerceIn(-0.34f, 0.34f)
                    runtime.camRoll += (targetRoll - runtime.camRoll) * (dt * 6.5f).coerceAtMost(1f)
                    val targetPitch = (runtime.velY * 0.0024f - 0.04f).coerceIn(-0.22f, 0.18f)
                    runtime.camPitch += (targetPitch - runtime.camPitch) * (dt * 6.5f).coerceAtMost(1f)

                    if ((runtime.craftZ % 22f) < runtime.speed * dt) {
                        runtime.score += if (runtime.isBoost) 10 else 5
                    }

                    // Energy Ring Capture + 3D Particle Burst + Shockwave + Synth SFX
                    val upcomingIdx = maxOf(1, floor(runtime.craftZ / NeonCity3DEngine.RING_SPACING).toInt())
                    for (idx in upcomingIdx..(upcomingIdx + 1)) {
                        val gate = NeonCity3DEngine.gateAt(idx, runtime.matchSeed, runtime.timeSec)
                        if (idx !in runtime.collectedRingIndices && abs(gate.z - runtime.craftZ) < 21f) {
                            val distToCenter = hypot(gate.x - runtime.craftX, gate.y - runtime.craftY)
                            if (distToCenter <= gate.radius + 7.5f) {
                                runtime.collectedRingIndices += idx
                                runtime.rings += 1
                                runtime.combo = (runtime.combo + 1).coerceAtMost(5)
                                runtime.maxCombo = maxOf(runtime.maxCombo, runtime.combo)
                                runtime.nitroCharge = (runtime.nitroCharge + 24f).coerceAtMost(100f)
                                val th = NEON_CITY_THEMES[runtime.themeIndex % NEON_CITY_THEMES.size]
                                val isGold = gate.kind == NeonRingKind.TURBO_GOLD
                                val isShield = gate.kind == NeonRingKind.SHIELD_CELL
                                when (gate.kind) {
                                    NeonRingKind.STANDARD -> {
                                        val pts = 100 * runtime.combo
                                        runtime.score += pts
                                        calloutText = "+$pts  کمبو ×${runtime.combo}"
                                        scratch.spawnRingBurst(gate.x, gate.y, gate.z, th.accent1)
                                    }
                                    NeonRingKind.TURBO_GOLD -> {
                                        val pts = 220 * runtime.combo
                                        runtime.score += pts
                                        runtime.nitroCharge = 100f
                                        calloutText = "حلقه طلایی +$pts 🔥"
                                        scratch.spawnRingBurst(gate.x, gate.y, gate.z, Color(0xFFFACC15))
                                    }
                                    NeonRingKind.SHIELD_CELL -> {
                                        runtime.hp = (runtime.hp + 1).coerceAtMost(3)
                                        runtime.score += 120 * runtime.combo
                                        calloutText = "+۱ سپر نجات 🛡️"
                                        scratch.spawnRingBurst(gate.x, gate.y, gate.z, Color(0xFF34D399))
                                    }
                                }
                                calloutTimer = 1.15f
                                hudScore = runtime.score
                                hudRings = runtime.rings
                                hudCombo = runtime.combo
                                hudHp = runtime.hp
                                hudNitro = runtime.nitroCharge / 100f
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                audioHaptics.playRingCollect(runtime.combo, isGold, isShield)
                            }
                        }
                    }
                    if (upcomingIdx > runtime.lastCheckedRingIndex &&
                        runtime.lastCheckedRingIndex > 0 &&
                        runtime.lastCheckedRingIndex !in runtime.collectedRingIndices
                    ) {
                        runtime.combo = 1
                    }
                    runtime.lastCheckedRingIndex = upcomingIdx

                    // Skyscraper Collision, Near-Miss, and Low-Altitude Street Skim
                    val (collided, nearMiss) = NeonCity3DEngine.checkBuildingProximity(
                        craftX = runtime.craftX,
                        craftY = runtime.craftY,
                        craftZ = runtime.craftZ,
                        seed = runtime.matchSeed
                    )
                    if (collided && runtime.invulnTimer <= 0f) {
                        runtime.hp = (runtime.hp - 1).coerceAtLeast(0)
                        runtime.combo = 1
                        runtime.invulnTimer = 1.8f
                        runtime.hitFlashAlpha = 1f
                        runtime.shakeMag = 6.2f
                        scratch.spawnShockwave(runtime.craftX, runtime.craftY, runtime.craftZ + 4f, 52f, Color(0xFFFF2A55))
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        val fatal = runtime.hp <= 0
                        audioHaptics.playCrashImpact(fatal)
                        val safeX = NeonCity3DEngine.corridorCenterX(runtime.craftZ, runtime.matchSeed)
                        runtime.velX = (safeX - runtime.craftX) * 2.2f
                        runtime.craftY = (runtime.craftY + 12f).coerceAtMost(96f)
                        if (fatal) {
                            runtime.crashedOut = true
                            runtime.isBoost = false
                            isBoostUi = false
                            calloutText = "سقوط جنگنده! 💥"
                            val crashPayload = buildSyncPayload()
                            if (session.isHost) {
                                val next = NeonCity3DEngine.updatePilotProgress(matchState, session.myPeerId, crashPayload)
                                if (session.isLocalOnly) {
                                    matchState = next
                                } else {
                                    publishMatchState(next)
                                }
                            } else {
                                sessionManager.sendAction(NeonCity3DEngine.encodeAction(crashPayload))
                            }
                        } else {
                            calloutText = "برخورد به برج! (-۱ سپر)"
                        }
                        calloutTimer = 1.4f
                        hudHp = runtime.hp
                        hudCombo = 1
                    } else if (nearMiss && runtime.nearMissCooldown <= 0f) {
                        runtime.nearMissCooldown = 1.5f
                        val bonus = 40 * runtime.combo
                        runtime.score += bonus
                        runtime.nitroCharge = (runtime.nitroCharge + 10f).coerceAtMost(100f)
                        calloutText = "پرواز نزدیک برج +$bonus ⚡"
                        calloutTimer = 0.95f
                        hudScore = runtime.score
                        audioHaptics.playNearMissOrSkim()
                    } else if (runtime.streetSkimCooldown <= 0f &&
                        NeonCity3DEngine.isLowTrafficSkim(runtime.craftX, runtime.craftY, runtime.craftZ, runtime.matchSeed)
                    ) {
                        runtime.streetSkimCooldown = 2.4f
                        val bonus = 45 * runtime.combo
                        runtime.score += bonus
                        runtime.nitroCharge = (runtime.nitroCharge + 14f).coerceAtMost(100f)
                        calloutText = "پرواز روی ترافیک +$bonus 🚗"
                        calloutTimer = 1.0f
                        hudScore = runtime.score
                        scratch.spawnShockwave(runtime.craftX, 2f, runtime.craftZ + 10f, 30f, Color(0xFF00E5FF))
                        audioHaptics.playNearMissOrSkim()
                    }

                    // Throttled HUD label refresh (~8Hz)
                    hudSyncAccum += dt
                    if (hudSyncAccum >= 0.12f) {
                        hudSyncAccum = 0f
                        hudScore = runtime.score
                        hudRings = runtime.rings
                        hudCombo = runtime.combo
                        hudHp = runtime.hp
                        hudSpeedKmh = (runtime.speed * 3.6f).roundToInt()
                        hudNitro = (runtime.nitroCharge / 100f).coerceIn(0f, 1f)
                        hudFps = runtime.fpsVal
                    }
                }

                // Keep P2P / Bot Race Clock & Progress Sync running even if a pilot crashed out
                if (!runtime.matchEnded) {
                    netSyncAccum += dt
                    if (netSyncAccum >= 0.35f) {
                        val elapsedStep = netSyncAccum
                        netSyncAccum = 0f
                        val payload = buildSyncPayload()
                        if (session.isHost) {
                            var next = NeonCity3DEngine.updatePilotProgress(matchState, session.myPeerId, payload)
                            next = NeonCity3DEngine.tickMatchClockAndBots(next, elapsedStep)
                            if (session.isLocalOnly) {
                                matchState = next
                            } else {
                                publishMatchState(next)
                            }
                        } else if (!runtime.crashedOut) {
                            sessionManager.sendAction(NeonCity3DEngine.encodeAction(payload))
                        }
                    }
                }

                // Trigger ONLY Canvas draw phase without recomposing Compose UI tree!
                runtime.frameTick.longValue = nanos
            }
        }
    }

    fun dispatchReset() {
        sessionManager.clearEndedSummary()
        if (session.isLocalOnly || session.isHost) {
            val latestPlayers = sessionManager.activeSession.value?.players ?: session.players
            val fresh = NeonCity3DEngine.createInitialState(latestPlayers, endlessSolo = isSoloFreeFlight)
            resetFlight(fresh.matchSeed)
            if (session.isLocalOnly) {
                matchState = fresh
            } else {
                publishMatchState(fresh)
            }
        } else {
            sessionManager.sendAction(NeonCity3DEngine.encodeAction(NeonCityActionPayload(type = "RESET")))
        }
    }

    val th = NEON_CITY_THEMES[themeIndexUi % NEON_CITY_THEMES.size]

    // Full-Bleed Immersive 3D Viewport with Floating Glass HUD Overlays
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF050814))
            .testTag("neon_city_root")
    ) {
        NeonCity3DViewport(
            runtime = runtime,
            scratch = scratch,
            onSteerDrag = { dx, dy ->
                if (!runtime.crashedOut && !runtime.matchEnded) {
                    if (runtime.autoPilot) {
                        runtime.autoPilot = false
                        autoPilotUi = false
                    }
                    runtime.velX = (runtime.velX + dx * 2.1f).coerceIn(-148f, 148f)
                    runtime.velY = (runtime.velY - dy * 1.85f).coerceIn(-108f, 108f)
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .testTag("neon_city_3d_canvas")
        )

        // Top Floating Glass Telemetry & Race Leaderboard
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF080E1E).copy(alpha = 0.72f),
                border = BorderStroke(1.dp, th.accent2.copy(alpha = 0.38f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = th.accent1.copy(alpha = 0.20f)
                        ) {
                            Text(
                                text = if (matchState.durationSec > 0) "⏱ ${matchState.remainingSec}ث" else "∞ آزاد",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = th.accent1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                        Text(
                            text = "$hudScore★",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        if (hudCombo > 1) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFFFACC15).copy(alpha = 0.22f)
                            ) {
                                Text(
                                    text = "×$hudCombo",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFFFACC15),
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Text(
                            text = "$hudSpeedKmh km/h",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = th.accent2
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            repeat(3) { i ->
                                Icon(
                                    imageVector = Icons.Filled.Favorite,
                                    contentDescription = "سپر",
                                    tint = if (i < hudHp) Color(0xFFF43F5E) else Color.White.copy(alpha = 0.22f),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        Text(
                            text = "$hudFps FPS",
                            style = MaterialTheme.typography.labelSmall,
                            color = OnlineGreen,
                            fontSize = 10.sp
                        )
                    }
                }
            }

            if (matchState.pilots.size > 1) {
                val ranked = matchState.pilots.sortedByDescending { it.score }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(ranked, key = { it.peerId }) { pilot ->
                        val isMe = pilot.peerId == session.myPeerId
                        val seatColor = NEON_SEAT_ACCENT_COLORS[pilot.seat % 4]
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFF080E1E).copy(alpha = if (isMe) 0.80f else 0.62f),
                            border = BorderStroke(
                                width = if (isMe) 1.3.dp else 1.dp,
                                color = seatColor.copy(alpha = if (isMe) 0.9f else 0.35f)
                            ),
                            modifier = Modifier.widthIn(min = 106.dp, max = 142.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (pilot.crashedOut) Color.Gray else seatColor)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pilot.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${pilot.score}★ • ${pilot.rings} حلقه",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 10.sp,
                                        color = seatColor
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Center Floating Ring / Near-Miss / Collision Callout
        androidx.compose.animation.AnimatedVisibility(
            visible = calloutText != null && !matchState.ended,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 108.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color(0xFF080E1E).copy(alpha = 0.80f),
                border = BorderStroke(1.2.dp, th.accent1.copy(alpha = 0.8f))
            ) {
                Text(
                    text = calloutText.orEmpty(),
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
        }

        // Initial Steering Hint (fades automatically once flying)
        if (!autoPilotUi && hudRings == 0 && !matchState.ended && runtime.craftZ < 240f) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color(0xFF080E1E).copy(alpha = 0.72f),
                border = BorderStroke(1.dp, th.accent2.copy(alpha = 0.4f)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 96.dp)
            ) {
                Text(
                    text = "انگشت خود را روی صفحه بکشید تا در آسمان نئونی پرواز کنید",
                    color = Color.White,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }

        // Match End Leaderboard Podium Overlay
        androidx.compose.animation.AnimatedVisibility(
            visible = matchState.ended,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                border = BorderStroke(1.5.dp, OnlineGreen.copy(alpha = 0.70f)),
                shadowElevation = 14.dp,
                modifier = Modifier
                    .padding(20.dp)
                    .widthIn(max = 360.dp)
                    .testTag("neon_city_game_over_card")
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(OnlineGreen.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.EmojiEvents,
                            contentDescription = null,
                            tint = OnlineGreen,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Text(
                        text = matchState.statusBanner,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center
                    )
                    val finalRanked = matchState.pilots.sortedWith(
                        compareByDescending<NeonPilotStatus> { if (it.crashedOut) 0 else 1 }
                            .thenByDescending { it.score }
                    )
                    finalRanked.forEachIndexed { idx, p ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${idx + 1}. ${p.name}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${p.score}★ • ${p.rings} حلقه",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.accent
                            )
                        }
                    }
                    Button(
                        onClick = ::dispatchReset,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("neon_city_rematch_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("پرواز مجدد", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Bottom Floating Translucent Glass Flight Controls + Nitro Meter & Sound Toggle
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF080E1E).copy(alpha = 0.82f),
            border = BorderStroke(1.dp, th.accent2.copy(alpha = 0.35f)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .widthIn(max = 580.dp)
                .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                LinearProgressIndicator(
                    progress = { hudNitro },
                    color = if (isBoostUi) th.accent1 else th.accent2,
                    trackColor = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            if (!isBoostUi && runtime.nitroCharge < 8f) return@Button
                            isBoostUi = !isBoostUi
                            runtime.isBoost = isBoostUi
                            if (isBoostUi) {
                                audioHaptics.playBoostEngage()
                                scratch.spawnShockwave(runtime.craftX, runtime.craftY, runtime.craftZ + 6f, 44f, th.accent2)
                            }
                        },
                        enabled = !runtime.crashedOut && !matchState.ended,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isBoostUi) th.accent1 else palette.accent,
                            contentColor = if (isBoostUi) Color(0xFF0B0F19) else palette.onAccent
                        ),
                        modifier = Modifier
                            .weight(1.2f)
                            .heightIn(min = 48.dp)
                            .testTag("neon_city_boost_button")
                    ) {
                        Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isBoostUi) "بوست فعال" else "توربو بوست",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            autoPilotUi = !autoPilotUi
                            runtime.autoPilot = autoPilotUi
                        },
                        enabled = !runtime.crashedOut && !matchState.ended,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (autoPilotUi) th.accent2 else Color.White.copy(alpha = 0.25f)),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (autoPilotUi) th.accent2.copy(alpha = 0.22f) else Color.Transparent,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(0.95f)
                            .heightIn(min = 48.dp)
                            .testTag("neon_city_autopilot_button")
                    ) {
                        Icon(Icons.Filled.SmartToy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (autoPilotUi) "خودکار ✓" else "خودکار",
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            isThirdPersonUi = !isThirdPersonUi
                            runtime.isThirdPerson = isThirdPersonUi
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        modifier = Modifier
                            .weight(0.92f)
                            .heightIn(min = 48.dp)
                            .testTag("neon_city_camera_button")
                    ) {
                        Icon(Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isThirdPersonUi) "جنگنده" else "کابین",
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = {
                            themeIndexUi = (themeIndexUi + 1) % NEON_CITY_THEMES.size
                            runtime.themeIndex = themeIndexUi
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("neon_city_theme_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Palette,
                            contentDescription = "تغییر تم شهر نئونی: ${th.titleFa}",
                            tint = th.accent1,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            isMutedUi = !isMutedUi
                            audioHaptics.muted = isMutedUi
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("neon_city_sound_button")
                    ) {
                        Icon(
                            imageVector = if (isMutedUi) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = if (isMutedUi) "روشن کردن صدا" else "بی‌صدا کردن بازی",
                            tint = if (isMutedUi) Color.White.copy(alpha = 0.48f) else th.accent2,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
