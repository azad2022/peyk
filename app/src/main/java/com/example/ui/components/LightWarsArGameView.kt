package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.games.ActiveGameSession
import com.example.games.ArExplosionRing
import com.example.games.ArFloatingPopup
import com.example.games.ArGameMode
import com.example.games.ArLaserBeam
import com.example.games.ArWeaponType
import com.example.games.GameBridgeEvent
import com.example.games.GameHapticsHelper
import com.example.games.GameSessionManager
import com.example.games.LightWarsAction
import com.example.games.LightWarsArCodec
import com.example.games.LightWarsArEngine
import com.example.games.LightWarsArMath
import com.example.games.LightWarsState
import com.example.games.ar.PeykARManager
import com.example.games.ar.PeykARSfx
import com.example.games.ar.PeykARSoundPool
import com.example.games.ar.PeykARTrackingOptions
import kotlinx.coroutines.delay

@Composable
fun LightWarsArGameView(
    session: ActiveGameSession,
    sessionManager: GameSessionManager,
    onRequestExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val textMeasurer = rememberTextMeasurer()
    val soundPool = remember(context) { PeykARSoundPool(context) }
    val arManager = remember(session.sessionId) { PeykARManager(context) }
    val arState by arManager.trackingState.collectAsStateWithLifecycle()
    val tracking = arState.motion

    val arMode = remember(session.isLocalOnly) {
        if (session.isLocalOnly) ArGameMode.SOLO_WAVES else ArGameMode.MULTIPLAYER_ARENA
    }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraEnabled by remember { mutableStateOf(true) }
    var cameraHardwareAvailable by remember { mutableStateOf(arManager.capabilities.hasCamera) }
    var isMuted by remember { mutableStateOf(false) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        arManager.setCameraPermissionGranted(granted)
        if (granted) cameraEnabled = true
    }

    LaunchedEffect(Unit) {
        arManager.setCameraPermissionGranted(hasCameraPermission)
        arManager.startTracking(
            options = PeykARTrackingOptions(
                enableCamera = hasCameraPermission && cameraEnabled,
                enableBodyTracking = false,
                enablePoseEstimation = false,
                enableMarkerTracking = false,
                enableMotionSensors = true,
                enableDepth = false,
                enablePlanes = false,
                sessionId = session.sessionId
            ),
            viewProvider = { view }
        )
        if (!hasCameraPermission && arManager.capabilities.hasCamera) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var cameraResumeGen by remember { mutableIntStateOf(0) }
    var pausedOnce by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, arManager, soundPool) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    pausedOnce = true
                    arManager.stopCameraOnly()
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (pausedOnce) {
                        pausedOnce = false
                        cameraResumeGen++
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            arManager.release()
            soundPool.release()
        }
    }

    var selectedWeapon by remember { mutableStateOf(ArWeaponType.PULSE_LASER) }
    var gameState by remember(session.sessionId) {
        mutableStateOf(
            LightWarsArCodec.decodeState(session.stateJson)
                ?: LightWarsArEngine.createInitialState(
                    mode = arMode,
                    playerSpecs = session.players.map { it.peerId to it.name }
                )
        )
    }

    val activeBeams = remember(session.sessionId) { mutableStateListOf<ArLaserBeam>() }
    val activeExplosions = remember(session.sessionId) { mutableStateListOf<ArExplosionRing>() }
    val activePopups = remember(session.sessionId) { mutableStateListOf<ArFloatingPopup>() }

    var animTimeSec by remember { mutableFloatStateOf(0f) }
    var recoilPulse by remember { mutableFloatStateOf(0f) }
    var hitMarkerPulse by remember { mutableFloatStateOf(0f) }
    var damageFlash by remember { mutableFloatStateOf(0f) }
    var lastFireAtMs by remember { mutableLongStateOf(0L) }
    var lastBroadcastAtMs by remember { mutableLongStateOf(0L) }
    var lastPoseSentAtMs by remember { mutableLongStateOf(0L) }
    var bestScore by remember { mutableStateOf(0) }
    var reportedEnd by remember(session.sessionId) { mutableStateOf(false) }

    val fireInteraction = remember { MutableInteractionSource() }
    val isFirePressed by fireInteraction.collectIsPressedAsState()

    LaunchedEffect(isMuted) {
        soundPool.isMuted = isMuted
    }

    // Load saved best score from Room storage
    LaunchedEffect(session.gameId) {
        runCatching {
            val stats = sessionManager.storageRepository.getStats(session.gameId)
            bestScore = stats.bestScore
        }
    }

    fun applyFeedback(out: LightWarsArEngine.SimulationOutput) {
        activeBeams.addAll(out.spawnedBeams)
        activeExplosions.addAll(out.explosions)
        activePopups.addAll(out.popups)
        if ("shot" in out.events) {
            recoilPulse = 1f
        }
        if ("hit" in out.events) {
            hitMarkerPulse = 1f
            soundPool.play(PeykARSfx.HIT_BODY)
            GameHapticsHelper.trigger(context, "light")
        }
        if ("crit" in out.events) {
            hitMarkerPulse = 1f
            soundPool.play(PeykARSfx.HIT_CRIT)
            GameHapticsHelper.trigger(context, "medium")
        }
        if ("kill" in out.events) {
            hitMarkerPulse = 1f
            soundPool.play(PeykARSfx.PLAYER_ELIMINATED)
            GameHapticsHelper.trigger(context, "success")
        }
        if ("shield" in out.events) {
            soundPool.play(PeykARSfx.SHIELD_ACTIVATE)
            GameHapticsHelper.trigger(context, "heavy")
        }
        if ("vent" in out.events) {
            soundPool.play(PeykARSfx.COUNTDOWN_TICK)
            GameHapticsHelper.trigger(context, "light")
        }
        if ("wave" in out.events) {
            soundPool.play(PeykARSfx.WAVE_CLEAR)
        }
        if (out.incomingDamageToLocal > 0) {
            damageFlash = 1f
            soundPool.play(PeykARSfx.DAMAGE_TAKEN)
            GameHapticsHelper.trigger(context, "error")
        }
    }

    fun restartLocalMatch() {
        activeBeams.clear()
        activeExplosions.clear()
        activePopups.clear()
        reportedEnd = false
        val fresh = LightWarsArEngine.createInitialState(
            mode = arMode,
            playerSpecs = session.players.map { it.peerId to it.name }
        )
        gameState = fresh
        if (session.isHost && !session.isLocalOnly) {
            sessionManager.broadcastState(session.myPeerId, LightWarsArCodec.encodeState(fresh), force = true)
        }
    }

    fun triggerFire() {
        if (gameState.phase != "playing") return
        val now = System.currentTimeMillis()
        if (now - lastFireAtMs < selectedWeapon.cooldownMs) return
        val localPlayer = gameState.players.firstOrNull { it.peerId == session.myPeerId }
        if (localPlayer == null || localPlayer.hp <= 0 || localPlayer.overheated || localPlayer.energy < selectedWeapon.energyCost) return

        lastFireAtMs = now
        val aimAz = tracking.azimuthDeg
        val aimEl = tracking.elevationDeg
        val enemyPlayers = if (arMode == ArGameMode.MULTIPLAYER_ARENA) {
            gameState.players.filter { it.peerId != session.myPeerId && it.hp > 0 && it.respawnMs <= 0L }
        } else emptyList()
        val previewHit = LightWarsArMath.evaluateShot(aimAz, aimEl, selectedWeapon, gameState.targets, enemyPlayers)

        val action = LightWarsAction(
            type = "FIRE",
            weapon = selectedWeapon,
            aimAzimuthDeg = aimAz,
            aimElevationDeg = aimEl,
            claimedTargetId = previewHit.hitTargetId,
            claimedPlayerId = previewHit.hitPlayerId
        )

        soundPool.play(
            when (selectedWeapon) {
                ArWeaponType.PULSE_LASER -> PeykARSfx.FIRE_PULSE
                ArWeaponType.PLASMA_BURST -> PeykARSfx.FIRE_PLASMA
                ArWeaponType.RAIL_BEAM -> PeykARSfx.FIRE_RAIL
            }
        )
        recoilPulse = 1f

        if (session.isHost || session.isLocalOnly) {
            val out = LightWarsArEngine.applyAction(gameState, session.myPeerId, action)
            gameState = out.state
            applyFeedback(out)
            if (!session.isLocalOnly) {
                sessionManager.broadcastState(session.myPeerId, LightWarsArCodec.encodeState(out.state), force = true)
                lastBroadcastAtMs = now
            }
        } else {
            // Instant local beam feel; authoritative hit & score arrives from host state
            activeBeams.add(
                ArLaserBeam(
                    id = "pred_$now",
                    ownerPeerId = session.myPeerId,
                    weapon = selectedWeapon,
                    targetAzimuthDeg = aimAz,
                    targetElevationDeg = aimEl,
                    isHit = previewHit.hitTargetId != null || previewHit.hitPlayerId != null,
                    isCrit = previewHit.isCrit,
                    remainingMs = selectedWeapon.beamDurationMs,
                    totalMs = selectedWeapon.beamDurationMs
                )
            )
            sessionManager.sendAction(LightWarsArCodec.encodeAction(action), reliable = true)
        }
    }

    fun triggerEmpShield() {
        if (gameState.phase != "playing") return
        val localPlayer = gameState.players.firstOrNull { it.peerId == session.myPeerId } ?: return
        if (localPlayer.shieldCooldownMs > 0L) return
        val action = LightWarsAction(
            type = "EMP_SHIELD",
            aimAzimuthDeg = tracking.azimuthDeg,
            aimElevationDeg = tracking.elevationDeg
        )
        if (session.isHost || session.isLocalOnly) {
            val out = LightWarsArEngine.applyAction(gameState, session.myPeerId, action)
            gameState = out.state
            applyFeedback(out)
            if (!session.isLocalOnly) {
                sessionManager.broadcastState(session.myPeerId, LightWarsArCodec.encodeState(out.state), force = true)
            }
        } else {
            sessionManager.sendAction(LightWarsArCodec.encodeAction(action), reliable = true)
        }
    }

    fun triggerVent() {
        if (gameState.phase != "playing") return
        val localPlayer = gameState.players.firstOrNull { it.peerId == session.myPeerId } ?: return
        if (localPlayer.heat <= 5f) return
        val action = LightWarsAction(type = "VENT")
        if (session.isHost || session.isLocalOnly) {
            val out = LightWarsArEngine.applyAction(gameState, session.myPeerId, action)
            gameState = out.state
            applyFeedback(out)
            if (!session.isLocalOnly) {
                sessionManager.broadcastState(session.myPeerId, LightWarsArCodec.encodeState(out.state), force = true)
            }
        } else {
            sessionManager.sendAction(LightWarsArCodec.encodeAction(action), reliable = true)
        }
    }

    // Reconcile any player that joined before bridgeEvents collector started
    LaunchedEffect(session.players, session.isHost, session.isLocalOnly) {
        if (session.isHost && !session.isLocalOnly && arMode == ArGameMode.MULTIPLAYER_ARENA) {
            val missing = session.players.filter { sp -> gameState.players.none { it.peerId == sp.peerId } }
            if (missing.isNotEmpty()) {
                val merged = gameState.players.toMutableList()
                missing.forEach { sp ->
                    val nextSeat = merged.size
                    merged.add(
                        com.example.games.ArPlayerState(
                            peerId = sp.peerId,
                            name = sp.name,
                            seat = nextSeat,
                            beaconAzimuthDeg = LightWarsArMath.normalizeAzimuth(nextSeat * 180f)
                        )
                    )
                }
                val updated = gameState.copy(
                    phase = if (merged.size >= 2 && gameState.phase == "waiting") "playing" else gameState.phase,
                    players = merged,
                    waveBannerText = "${missing.last().name} وارد میدان شد!",
                    waveBannerMs = 2_400L
                )
                gameState = updated
                sessionManager.broadcastState(session.myPeerId, LightWarsArCodec.encodeState(updated), force = true)
            }
        }
    }

    // Listen to P2P game session bridge events (joins, remote actions, host state, rematch)
    LaunchedEffect(session.sessionId, session.isHost, session.isLocalOnly) {
        sessionManager.bridgeEvents.collect { event ->
            when (event) {
                is GameBridgeEvent.PlayerJoined -> {
                    if (session.isHost && !session.isLocalOnly) {
                        val currentPlayers = gameState.players.toMutableList()
                        if (currentPlayers.none { it.peerId == event.player.peerId }) {
                            val nextSeat = currentPlayers.size
                            currentPlayers.add(
                                com.example.games.ArPlayerState(
                                    peerId = event.player.peerId,
                                    name = event.player.name,
                                    seat = nextSeat,
                                    beaconAzimuthDeg = LightWarsArMath.normalizeAzimuth(nextSeat * 180f)
                                )
                            )
                            val updated = gameState.copy(
                                phase = "playing",
                                players = currentPlayers,
                                waveBannerText = "${event.player.name} وارد میدان شد!",
                                waveBannerMs = 2_400L
                            )
                            gameState = updated
                            sessionManager.broadcastState(session.myPeerId, LightWarsArCodec.encodeState(updated), force = true)
                        }
                    }
                }
                is GameBridgeEvent.Action -> {
                    if (session.isHost && event.senderPeerId != session.myPeerId) {
                        val action = LightWarsArCodec.decodeAction(event.payloadJson) ?: return@collect
                        val out = LightWarsArEngine.applyAction(gameState, event.senderPeerId, action)
                        gameState = out.state
                        applyFeedback(out)
                        if (action.type != "POSE") {
                            sessionManager.broadcastState(session.myPeerId, LightWarsArCodec.encodeState(out.state), force = true)
                            lastBroadcastAtMs = System.currentTimeMillis()
                        }
                    }
                }
                is GameBridgeEvent.State -> {
                    if (!session.isHost) {
                        val remote = LightWarsArCodec.decodeState(event.stateJson) ?: return@collect
                        val prevPhase = gameState.phase
                        gameState = remote
                        if (prevPhase == "ended" && remote.phase == "playing") {
                            reportedEnd = false
                            activeBeams.clear()
                            activeExplosions.clear()
                            activePopups.clear()
                            lastFireAtMs = 0L
                        }
                        remote.lastShotEvent?.let { shot ->
                            if (shot.ownerPeerId != session.myPeerId && activeBeams.none { it.id == shot.id }) {
                                activeBeams.add(shot)
                            }
                        }
                    }
                }
                is GameBridgeEvent.RematchRequested -> {
                    if (session.isHost) {
                        restartLocalMatch()
                    }
                }
                is GameBridgeEvent.PlayerLeft -> {
                    if (session.isHost && !session.isLocalOnly) {
                        val remaining = gameState.players.filterNot { it.peerId == event.peerId }
                        val updated = gameState.copy(
                            players = remaining,
                            phase = if (remaining.size < 2 && gameState.phase == "playing") "ended" else gameState.phase,
                            winnerPeerId = if (remaining.size == 1 && gameState.phase == "playing") remaining.first().peerId else gameState.winnerPeerId,
                            winnerName = if (remaining.size == 1 && gameState.phase == "playing") remaining.first().name else gameState.winnerName,
                            endReason = if (remaining.size < 2) "حریف میدان نبرد را ترک کرد." else gameState.endReason
                        )
                        gameState = updated
                        sessionManager.broadcastState(session.myPeerId, LightWarsArCodec.encodeState(updated), force = true)
                    }
                }
                else -> Unit
            }
        }
    }

    // Main 60 FPS frame ticker (animation decay, VFX lifetimes, host simulation, rapid-fire)
    LaunchedEffect(session.sessionId, session.isHost, session.isLocalOnly) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos == 0L) {
                    lastNanos = frameNanos
                    return@withFrameNanos
                }
                val dtMs = ((frameNanos - lastNanos) / 1_000_000L).coerceIn(1L, 64L)
                lastNanos = frameNanos
                val dtSec = dtMs / 1000f
                animTimeSec += dtSec
                recoilPulse = (recoilPulse - dtSec * 6.5f).coerceAtLeast(0f)
                hitMarkerPulse = (hitMarkerPulse - dtSec * 4.5f).coerceAtLeast(0f)
                damageFlash = (damageFlash - dtSec * 2.8f).coerceAtLeast(0f)

                // Decay transient VFX lists
                for (i in activeBeams.indices.reversed()) {
                    val b = activeBeams[i]
                    val next = b.remainingMs - dtMs
                    if (next <= 0L) activeBeams.removeAt(i) else activeBeams[i] = b.copy(remainingMs = next)
                }
                for (i in activeExplosions.indices.reversed()) {
                    val e = activeExplosions[i]
                    val next = e.remainingMs - dtMs
                    if (next <= 0L) activeExplosions.removeAt(i) else activeExplosions[i] = e.copy(remainingMs = next)
                }
                for (i in activePopups.indices.reversed()) {
                    val p = activePopups[i]
                    val next = p.remainingMs - dtMs
                    if (next <= 0L) activePopups.removeAt(i) else activePopups[i] = p.copy(remainingMs = next)
                }

                if (session.isHost || session.isLocalOnly) {
                    if (gameState.phase == "playing") {
                        val out = LightWarsArEngine.tick(gameState, dtMs, session.myPeerId)
                        gameState = out.state
                        if (out.events.isNotEmpty()) {
                            applyFeedback(out)
                        }
                        if (!session.isLocalOnly) {
                            val now = System.currentTimeMillis()
                            if (now - lastBroadcastAtMs >= 130L) {
                                sessionManager.broadcastState(session.myPeerId, LightWarsArCodec.encodeState(out.state))
                                lastBroadcastAtMs = now
                            }
                        }
                    }
                }
            }
        }
    }

    // Hold-to-fire loop for tactile rapid shooting
    LaunchedEffect(isFirePressed, selectedWeapon, gameState.phase) {
        while (isFirePressed && gameState.phase == "playing") {
            triggerFire()
            delay(selectedWeapon.cooldownMs.coerceAtLeast(100L))
        }
    }

    // Send rate-limited orientation pose in multiplayer so host tracks aim direction
    LaunchedEffect(tracking.azimuthDeg, tracking.elevationDeg, session.isLocalOnly, gameState.phase) {
        if (!session.isLocalOnly && !session.isHost && gameState.phase == "playing") {
            val now = System.currentTimeMillis()
            if (now - lastPoseSentAtMs >= 180L) {
                lastPoseSentAtMs = now
                sessionManager.sendAction(
                    LightWarsArCodec.encodeAction(
                        LightWarsAction(
                            type = "POSE",
                            aimAzimuthDeg = tracking.azimuthDeg,
                            aimElevationDeg = tracking.elevationDeg
                        )
                    ),
                    reliable = false
                )
            }
        }
    }

    // Persist end-of-game stats once per match (guest stats are recorded by GameSessionManager.EndReceived)
    LaunchedEffect(gameState.phase) {
        if (gameState.phase == "ended" && !reportedEnd) {
            reportedEnd = true
            val local = gameState.players.firstOrNull { it.peerId == session.myPeerId }
            val myScore = local?.score ?: 0
            if (myScore > bestScore) bestScore = myScore
            if (session.isHost || session.isLocalOnly) {
                val scoresObj = org.json.JSONObject().apply {
                    gameState.players.forEach { p -> put(p.peerId, p.score) }
                    put("wave", gameState.wave)
                }
                sessionManager.finishGame(
                    winnerPeerId = gameState.winnerPeerId,
                    winnerName = gameState.winnerName.ifBlank { session.myName },
                    summaryText = gameState.endReason,
                    scoresJson = scoresObj.toString()
                )
            }
        }
    }

    val localPlayer = gameState.players.firstOrNull { it.peerId == session.myPeerId }
    val enemies = if (arMode == ArGameMode.MULTIPLAYER_ARENA) {
        gameState.players.filter { it.peerId != session.myPeerId && it.hp > 0 && it.respawnMs <= 0L }
    } else emptyList()
    val aimLock = LightWarsArMath.evaluateShot(
        aimAzimuthDeg = tracking.azimuthDeg,
        aimElevationDeg = tracking.elevationDeg,
        weapon = selectedWeapon,
        targets = gameState.targets,
        enemyPlayers = enemies
    )
    val isLocked = aimLock.hitTargetId != null || aimLock.hitPlayerId != null

    val showingRealCamera = hasCameraPermission && cameraEnabled && cameraHardwareAvailable

    LaunchedEffect(showingRealCamera) {
        if (!showingRealCamera) {
            arManager.stopCameraOnly()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF040914))
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    arManager.applyDragDelta(
                        deltaAzDeg = -dragAmount.x * 0.14f,
                        deltaElDeg = dragAmount.y * 0.11f
                    )
                }
            }
            .testTag("lightwars_ar_root")
    ) {
        // Layer 1: Live CameraX feed (powered by PeykARManager + ImageAnalysis) or tactical grid fallback
        if (showingRealCamera) {
            key(cameraResumeGen) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        PreviewView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                            arManager.bindCameraPreview(
                                lifecycleOwner = lifecycleOwner,
                                previewView = this,
                                options = PeykARTrackingOptions(
                                    enableCamera = true,
                                    enableBodyTracking = false,
                                    enableMarkerTracking = false,
                                    enableMotionSensors = true
                                ),
                                onCameraError = { cameraHardwareAvailable = false }
                            )
                        }
                    }
                )
            }
            // Subtle dark contrast scrim for vivid neon readability over daylight cameras
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.22f))
            )
        } else {
            HolographicArGridBackdrop(
                azimuthDeg = tracking.azimuthDeg,
                elevationDeg = tracking.elevationDeg,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Layer 2: 3D-projected AR targets, gyro horizon, curved heat/energy reticle, rotary wing beams
        LightWarsArWorldCanvas(
            state = gameState,
            localPeerId = session.myPeerId,
            aimAzimuthDeg = tracking.azimuthDeg,
            aimElevationDeg = tracking.elevationDeg,
            rollDeg = tracking.rollDeg,
            energyFrac = ((localPlayer?.energy ?: 100f) / (localPlayer?.maxEnergy ?: 100f).coerceAtLeast(1f)).coerceIn(0f, 1f),
            heatFrac = ((localPlayer?.heat ?: 0f) / 100f).coerceIn(0f, 1f),
            overheated = localPlayer?.overheated == true,
            activeWeapon = selectedWeapon,
            isTargetLocked = isLocked,
            lockedIsCrit = aimLock.isCrit,
            recoilPulse = recoilPulse,
            hitMarkerPulse = hitMarkerPulse,
            damageFlash = damageFlash,
            shieldActive = localPlayer?.isShieldActive == true,
            animTimeSec = animTimeSec,
            beams = activeBeams,
            explosions = activeExplosions,
            popups = activePopups,
            textMeasurer = textMeasurer,
            deviceTier = arState.deviceTier,
            modifier = Modifier.fillMaxSize()
        )

        // Layer 3: Compact Top Tactical HUD Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Exit button (48dp touch target)
                Surface(
                    shape = CircleShape,
                    color = ArHudBg,
                    border = BorderStroke(1.dp, ArNeonCyan.copy(alpha = 0.40f))
                ) {
                    IconButton(
                        onClick = onRequestExit,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("lightwars_exit_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                            contentDescription = "خروج از بازی",
                            tint = Color.White
                        )
                    }
                }

                // 360° Mini Radar Compass + Score/Wave pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ArMiniRadarCompass(
                        state = gameState,
                        localPeerId = session.myPeerId,
                        aimAzimuthDeg = tracking.azimuthDeg,
                        modifier = Modifier.size(54.dp)
                    )
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ArHudBg,
                        border = BorderStroke(1.dp, ArNeonCyan.copy(alpha = 0.42f))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (arMode == ArGameMode.SOLO_WAVES) {
                                    "موج ${gameState.wave}"
                                } else {
                                    LightWarsArEngine.formatMatchTime(gameState.remainingMatchMs)
                                },
                                color = ArNeonCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${localPlayer?.score ?: 0}",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }

                // Quick actions: Camera/Grid toggle, Recenter, Mute
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        shape = CircleShape,
                        color = ArHudBg,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                    ) {
                        IconButton(
                            onClick = {
                                if (!hasCameraPermission) {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                } else {
                                    cameraEnabled = !cameraEnabled
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("lightwars_camera_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (showingRealCamera) Icons.Filled.CameraAlt else Icons.Filled.GridOn,
                                contentDescription = if (showingRealCamera) "تغییر به حالت گرید AR" else "فعال‌سازی دوربین AR",
                                tint = if (showingRealCamera) ArNeonGreen else ArNeonCyan
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = ArHudBg,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                    ) {
                        IconButton(
                            onClick = { isMuted = !isMuted },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("lightwars_mute_button")
                        ) {
                            Icon(
                                imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = if (isMuted) "فعال‌سازی صدا" else "قطع صدا",
                                tint = if (isMuted) ArNeonRed else Color.White
                            )
                        }
                    }
                }
            }

            // Fighter-Jet 360° Scrolling Azimuth Heading Tape
            OrbitalAzimuthTape(
                state = gameState,
                aimAzimuthDeg = tracking.azimuthDeg,
                localPeerId = session.myPeerId,
                textMeasurer = textMeasurer,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
            )

            // Status / Threat Warning / Combo strip
            val urgentThreat = remember(gameState.targets, tracking.azimuthDeg) {
                gameState.targets
                    .filter { it.attackProgress > 0.50f || it.kind == com.example.games.ArTargetKind.BOSS_CORE }
                    .maxByOrNull { it.attackProgress }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ArHudBg,
                    border = BorderStroke(1.dp, if (showingRealCamera) LwSolarAmber.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.22f))
                ) {
                    Text(
                        text = buildString {
                            append(if (showingRealCamera) (if (arState.arCoreAvailable) "دوربین ARCore" else "دفاع مداری ۳۶۰°") else "گرید شبیه‌ساز")
                            append(" • ${tracking.azimuthDeg.toInt()}°")
                            if (!session.isLocalOnly && session.rttMs >= 0) append(" • ${session.rttMs}ms")
                        },
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }

                if (urgentThreat != null) {
                    val rel = LightWarsArMath.signedAngleDiff(tracking.azimuthDeg, urgentThreat.azimuthDeg)
                    if (kotlin.math.abs(rel) > 28f) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = ArNeonRed.copy(alpha = 0.28f),
                            border = BorderStroke(1.dp, ArNeonRed)
                        ) {
                            Text(
                                text = if (rel < 0f) "◄ خطر چپ ${(-rel).toInt()}°" else "خطر راست ${rel.toInt()}° ►",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                } else if ((localPlayer?.combo ?: 0) >= 2) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = LwSolarAmber.copy(alpha = 0.24f),
                        border = BorderStroke(1.dp, LwSolarAmber)
                    ) {
                        Text(
                            text = "کمبو ×${localPlayer?.combo}",
                            color = LwSolarAmber,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            // Live environmental warning chip from PeykARFrameAnalyzer (low-light / blur)
            if (showingRealCamera && (arState.isLowLight || arState.isBlurry)) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xCC3B1D0A),
                    border = BorderStroke(1.dp, ArNeonGold.copy(alpha = 0.72f))
                ) {
                    Text(
                        text = if (arState.isLowLight) "نور محیط کم است؛ برای دید بهتر نور را افزایش دهید." else "تصویر تار است؛ گوشی را ثابت‌تر نگه دارید.",
                        color = ArNeonGold,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Multiplayer peer HP strip
            if (arMode == ArGameMode.MULTIPLAYER_ARENA && gameState.players.size >= 2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    gameState.players.filter { it.peerId != session.myPeerId }.take(3).forEach { enemy ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ArHudBg,
                            border = BorderStroke(1.dp, ArNeonRed.copy(alpha = 0.45f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = enemy.name,
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "${enemy.score}",
                                        color = ArNeonGold,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                LinearProgressIndicator(
                                    progress = { (enemy.hp.toFloat() / enemy.maxHp.coerceAtLeast(1)).coerceIn(0f, 1f) },
                                    color = ArNeonRed,
                                    trackColor = Color.White.copy(alpha = 0.16f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                )
                            }
                        }
                    }
                }
            }
        }

        // Center Wave / Target Lock Banner
        androidx.compose.animation.AnimatedVisibility(
            visible = gameState.waveBannerMs > 0L && gameState.waveBannerText.isNotBlank() && gameState.phase == "playing",
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 112.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = ArHudBg,
                border = BorderStroke(1.5.dp, ArNeonGold.copy(alpha = 0.85f))
            ) {
                Text(
                    text = gameState.waveBannerText,
                    color = ArNeonGold,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 7.dp)
                )
            }
        }

        // Waiting for opponent overlay in multiplayer
        if (gameState.phase == "waiting") {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = ArHudBg,
                border = BorderStroke(1.2.dp, ArNeonCyan.copy(alpha = 0.65f)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .widthIn(max = 360.dp)
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(color = ArNeonCyan, modifier = Modifier.size(38.dp))
                    Text(
                        text = "در انتظار پیوستن حریف...",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "دعوت‌نامه بازی نبرد نوری AR از طریق Wi-Fi Direct ارسال شد.",
                        color = Color.White.copy(alpha = 0.78f),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                    if (session.isHost) {
                        Button(
                            onClick = {
                                gameState = gameState.copy(phase = "playing", mode = ArGameMode.SOLO_WAVES)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ArNeonCyan, contentColor = Color(0xFF041421)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("lightwars_start_solo_while_waiting")
                        ) {
                            Text("شروع تمرین تک‌نفره", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Layer 4: Asymmetric Orbital Turret Cockpit Deck (totally distinct from Laser Tag!)
        if (gameState.phase != "ended") {
            val heatVal = localPlayer?.heat ?: 0f
            val isOverheated = localPlayer?.overheated == true
            val shieldCdSec = (((localPlayer?.shieldCooldownMs ?: 0L) + 999L) / 1000L).toInt()
            val shieldReady = shieldCdSec == 0

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                // LEFT DECK: Hull/Energy Telemetry + Turret Ordnance Modes + Support Keys
                Column(
                    modifier = Modifier.weight(1.35f),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ArHudBg,
                        border = BorderStroke(1.dp, LwSolarAmber.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("بدنه سفینه", color = ArNeonGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text("${localPlayer?.hp ?: 0}%", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            LinearProgressIndicator(
                                progress = { ((localPlayer?.hp ?: 0).toFloat() / (localPlayer?.maxHp ?: 100).coerceAtLeast(1)).coerceIn(0f, 1f) },
                                color = if ((localPlayer?.hp ?: 100) < 35) ArNeonRed else ArNeonGreen,
                                trackColor = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    if (isOverheated) "داغ شد! خنک کنید" else "حرارت توپ",
                                    color = if (isOverheated) ArNeonRed else LwSolarAmber,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text("${heatVal.toInt()}%", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            LinearProgressIndicator(
                                progress = { (heatVal / 100f).coerceIn(0f, 1f) },
                                color = if (isOverheated) ArNeonRed else if (heatVal > 70f) Color(0xFFFF6D00) else LwSolarAmber,
                                trackColor = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                            )
                        }
                    }

                    // 3 Turret Modes (angled cockpit chips)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        ArWeaponType.entries.forEach { weapon ->
                            val selected = selectedWeapon == weapon
                            val wColor = weaponAccentColor(weapon)
                            val shortTitle = when (weapon) {
                                ArWeaponType.PULSE_LASER -> "پالس"
                                ArWeaponType.PLASMA_BURST -> "خمپاره"
                                ArWeaponType.RAIL_BEAM -> "توپ ریل"
                            }
                            val subTag = when (weapon) {
                                ArWeaponType.PULSE_LASER -> "سریع"
                                ArWeaponType.PLASMA_BURST -> "AoE"
                                ArWeaponType.RAIL_BEAM -> "ضدسپر"
                            }
                            Surface(
                                onClick = { selectedWeapon = weapon },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) wColor.copy(alpha = 0.28f) else ArHudBg,
                                border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) wColor else Color.White.copy(alpha = 0.18f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("lightwars_weapon_${weapon.name.lowercase()}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 5.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(shortTitle, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                                    Text(subTag, color = wColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // Support Utility Keys: Recenter & EMP Wave Shield
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            onClick = { arManager.calibrate() },
                            shape = RoundedCornerShape(10.dp),
                            color = ArHudBg,
                            border = BorderStroke(1.dp, ArNeonCyan.copy(alpha = 0.42f)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("lightwars_recenter_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.CenterFocusStrong, contentDescription = "صفر کردن افق", tint = ArNeonCyan, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("کالیبره", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                        Surface(
                            onClick = { triggerEmpShield() },
                            shape = RoundedCornerShape(10.dp),
                            color = if (localPlayer?.isShieldActive == true) ArNeonCyan.copy(alpha = 0.30f) else ArHudBg,
                            border = BorderStroke(1.2.dp, if (shieldReady) ArNeonGold else Color.White.copy(alpha = 0.2f)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("lightwars_shield_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    if (shieldReady) Icons.Filled.Shield else Icons.Filled.Bolt,
                                    contentDescription = "سپر موج EMP",
                                    tint = if (shieldReady) ArNeonGold else Color.White.copy(alpha = 0.45f),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (localPlayer?.isShieldActive == true) "فعال" else if (shieldReady) "موج EMP" else "${shieldCdSec}ث",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // RIGHT DECK: Active Vent Button + Wide Rectangular Cockpit Fire Joystick Pad
                Column(
                    modifier = Modifier.weight(0.9f),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Surface(
                        onClick = { triggerVent() },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isOverheated || heatVal > 55f) ArNeonCyan.copy(alpha = 0.26f) else ArHudBg,
                        border = BorderStroke(1.2.dp, if (isOverheated) ArNeonRed else ArNeonCyan.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("lightwars_vent_button")
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "تخلیه حرارت توپ", tint = ArNeonCyan, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (isOverheated) "خنک‌سازی فوری" else "تخلیه حرارت",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    val fireColor = if (isOverheated) ArNeonRed else weaponAccentColor(selectedWeapon)
                    Surface(
                        onClick = { triggerFire() },
                        interactionSource = fireInteraction,
                        shape = RoundedCornerShape(22.dp),
                        color = Color.Transparent,
                        border = BorderStroke(if (isLocked) 3.dp else 2.dp, fireColor),
                        shadowElevation = 14.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(104.dp)
                            .testTag("lightwars_fire_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            fireColor.copy(alpha = if (isFirePressed) 0.85f else 0.42f),
                                            Color(0xE00A101A)
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Icon(
                                    imageVector = Icons.Filled.GpsFixed,
                                    contentDescription = "آتش توپخانه مداری",
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                                Text(
                                    text = when {
                                        isOverheated -> "OVERHEAT"
                                        isLocked -> "شـلـیـک قـفـل!"
                                        else -> "آتـش تـوپ"
                                    },
                                    color = if (isLocked && !isOverheated) ArNeonGold else Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }
        }

        // Layer 5: Game Over / Victory Scorecard
        if (gameState.phase == "ended") {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xC205070B)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = Color(0xFF0A0E16),
                    border = BorderStroke(1.6.dp, LwSolarAmber.copy(alpha = 0.78f)),
                    modifier = Modifier
                        .padding(24.dp)
                        .fillMaxWidth()
                        .widthIn(max = 390.dp)
                        .testTag("lightwars_gameover_card")
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(LwSolarAmber.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = LwSolarAmber, modifier = Modifier.size(34.dp))
                        }
                        Text(
                            text = "پایان نبرد مداری AR",
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = gameState.endReason.ifBlank { "امتیاز نهایی ثبت شد" },
                            color = LwSolarAmber,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center
                        )
                        val accuracy = if (gameState.totalShots > 0) {
                            ((gameState.totalHits * 100f) / gameState.totalShots).toInt()
                        } else 0
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            StatPill("امتیاز", "${localPlayer?.score ?: 0}", LwSolarAmber)
                            StatPill("موج", "${gameState.wave}", ArNeonRed)
                            StatPill("بهترین", "$bestScore", ArNeonGreen)
                            StatPill("دقت", "$accuracy%", ArNeonCyan)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onRequestExit,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, LwSolarAmber.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text("خروج", color = Color.White)
                            }
                            Button(
                                onClick = {
                                    if (session.isLocalOnly || session.isHost) {
                                        restartLocalMatch()
                                    } else {
                                        sessionManager.requestRematch()
                                    }
                                },
                                shape = RoundedCornerShape(18.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = LwSolarAmber, contentColor = Color(0xFF140C02)),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("lightwars_rematch_button")
                            ) {
                                Icon(Icons.Filled.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("سورتی جدید", fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatPill(label: String, value: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.06f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, color = color, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            Text(label, color = Color.White.copy(alpha = 0.72f), fontSize = 10.sp)
        }
    }
}
