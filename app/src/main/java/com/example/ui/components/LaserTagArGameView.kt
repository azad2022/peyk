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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.asImageBitmap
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
import com.example.games.GameBridgeEvent
import com.example.games.GameHapticsHelper
import com.example.games.GameSessionManager
import com.example.games.LaserTagAction
import com.example.games.LaserTagArEngine
import com.example.games.LaserTagCodec
import com.example.games.LaserTagLockLevel
import com.example.games.LaserTagPlayerState
import com.example.games.LaserTagShotEvent
import com.example.games.LaserTagWeapon
import com.example.games.ar.PeykARManager
import com.example.games.ar.PeykARMarkerCodec
import com.example.games.ar.PeykARMarkerGenerator
import com.example.games.ar.PeykARSfx
import com.example.games.ar.PeykARSoundPool
import com.example.games.ar.PeykARTargetBox
import com.example.games.ar.PeykARTrackingMode
import com.example.games.ar.PeykARTrackingOptions
import kotlinx.coroutines.delay
import java.util.UUID

@Composable
fun LaserTagArGameView(
    session: ActiveGameSession,
    sessionManager: GameSessionManager,
    onRequestExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val textMeasurer = rememberTextMeasurer()

    val arManager = remember(session.sessionId) { PeykARManager(context) }
    val arState by arManager.trackingState.collectAsStateWithLifecycle()
    val soundPool = remember(context) { PeykARSoundPool(context) }

    val isSoloPractice = session.isLocalOnly
    var showSafetyDialog by remember(session.sessionId) { mutableStateOf(true) }
    var showMarkerDialog by remember(session.sessionId) { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var cameraEnabled by remember { mutableStateOf(true) }
    var cameraHardwareAvailable by remember { mutableStateOf(arManager.capabilities.hasCamera) }
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    val camPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        arManager.setCameraPermissionGranted(granted)
        if (granted) cameraEnabled = true
    }

    var gameState by remember(session.sessionId) {
        mutableStateOf(
            LaserTagCodec.decodeState(session.stateJson)
                ?: LaserTagArEngine.createInitialState(
                    playerSpecs = session.players.map { it.peerId to it.name },
                    isSoloPractice = isSoloPractice
                )
        )
    }

    var selectedWeapon by remember { mutableStateOf(LaserTagWeapon.PULSE) }
    val visualBeams = remember(session.sessionId) { mutableStateListOf<LaserTagVisualBeam>() }
    val floatingCallouts = remember(session.sessionId) { mutableStateListOf<LaserTagFloatingCallout>() }
    val processedShotEvents = remember(session.sessionId) { LinkedHashSet<String>() }

    var animTimeSec by remember { mutableFloatStateOf(0f) }
    var recoilPulse by remember { mutableFloatStateOf(0f) }
    var hitMarkerPulse by remember { mutableFloatStateOf(0f) }
    var damageFlash by remember { mutableFloatStateOf(0f) }
    var damageAttackerName by remember { mutableStateOf("") }
    var lastFireAtMs by remember { mutableLongStateOf(0L) }
    var lastBroadcastAtMs by remember { mutableLongStateOf(0L) }
    var lastCountdownSec by remember { mutableIntStateOf(-1) }
    var lastRoundNumber by remember(session.sessionId) { mutableIntStateOf(gameState.roundNumber) }
    var reportedEnd by remember(session.sessionId) { mutableStateOf(false) }
    var bestScore by remember { mutableIntStateOf(0) }
    var cameraResumeGen by remember { mutableIntStateOf(0) }
    var pausedOnce by remember { mutableStateOf(false) }

    val fireInteraction = remember { MutableInteractionSource() }
    val isFirePressed by fireInteraction.collectIsPressedAsState()

    val opponentPeerId = remember(session.players, session.myPeerId) {
        session.players.firstOrNull { it.peerId != session.myPeerId }?.peerId
    }

    LaunchedEffect(isMuted) { soundPool.isMuted = isMuted }

    LaunchedEffect(session.gameId) {
        runCatching { bestScore = sessionManager.storageRepository.getStats(session.gameId).bestScore }
    }

    LaunchedEffect(opponentPeerId, hasCameraPermission, cameraEnabled, showSafetyDialog) {
        arManager.setCameraPermissionGranted(hasCameraPermission)
        arManager.startTracking(
            options = PeykARTrackingOptions(
                enableCamera = hasCameraPermission && cameraEnabled && !showSafetyDialog,
                enableBodyTracking = true,
                enablePoseEstimation = true,
                enableMarkerTracking = true,
                enableMotionSensors = true,
                enableDepth = true,
                enablePlanes = false,
                expectedOpponentPeerId = opponentPeerId,
                sessionId = session.sessionId
            ),
            viewProvider = { view }
        )
    }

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

    fun resetRoundTransientState(newRoundNumber: Int) {
        lastRoundNumber = newRoundNumber
        reportedEnd = false
        processedShotEvents.clear()
        visualBeams.clear()
        floatingCallouts.clear()
        lastCountdownSec = -1
        lastFireAtMs = 0L
        damageFlash = 0f
        damageAttackerName = ""
    }

    fun pushShotFeedback(shot: LaserTagShotEvent) {
        if (!processedShotEvents.add(shot.shotId)) return
        if (processedShotEvents.size > 160) {
            val it = processedShotEvents.iterator()
            if (it.hasNext()) {
                it.next()
                it.remove()
            }
        }
        val isMine = shot.shooterPeerId == session.myPeerId
        val hitMe = shot.targetPeerId == session.myPeerId && shot.hit
        if (isMine) {
            recoilPulse = 1f
            visualBeams.add(
                LaserTagVisualBeam(
                    id = shot.shotId,
                    endX = shot.aimX,
                    endY = shot.aimY,
                    weapon = shot.weapon,
                    isHit = shot.hit,
                    isCrit = shot.isCrit,
                    isIncoming = false,
                    remainingMs = shot.weapon.beamDurationMs,
                    totalMs = shot.weapon.beamDurationMs
                )
            )
            if (shot.hit) {
                hitMarkerPulse = 1f
                soundPool.play(if (shot.isCrit) PeykARSfx.HIT_CRIT else PeykARSfx.HIT_BODY)
                GameHapticsHelper.trigger(context, if (shot.isCrit) "medium" else "light")
                floatingCallouts.add(
                    LaserTagFloatingCallout(
                        id = "c_${shot.shotId}",
                        text = buildString {
                            append(if (shot.isCrit) "CORE! -" else "TAG -")
                            append(shot.damage)
                            if (shot.rangeBonusApplied) append(" (+برد)")
                            if (shot.blockedByShield) append(" (جلیقه)")
                        },
                        x = shot.aimX,
                        y = shot.aimY,
                        color = if (shot.isCrit) TagAmber else TagEmerald,
                        remainingMs = 820L,
                        totalMs = 820L
                    )
                )
            } else if (shot.rejectReason.isNotBlank()) {
                floatingCallouts.add(
                    LaserTagFloatingCallout(
                        id = "m_${shot.shotId}",
                        text = shot.rejectReason,
                        x = 0.5f,
                        y = 0.42f,
                        color = Color(0xFFFFD166),
                        remainingMs = 1_100L,
                        totalMs = 1_100L
                    )
                )
            }
        }
        if (hitMe) {
            damageFlash = 1f
            damageAttackerName = shot.shooterName
            visualBeams.add(
                LaserTagVisualBeam(
                    id = "inc_${shot.shotId}",
                    endX = 0.5f,
                    endY = 0.12f,
                    weapon = shot.weapon,
                    isHit = true,
                    isCrit = shot.isCrit,
                    isIncoming = true,
                    remainingMs = 260L,
                    totalMs = 260L
                )
            )
            soundPool.play(if (shot.blockedByShield) PeykARSfx.SHIELD_ACTIVATE else PeykARSfx.DAMAGE_TAKEN)
            GameHapticsHelper.trigger(context, if (shot.blockedByShield) "heavy" else "error")
        }
    }

    fun sendOrApplyAction(action: LaserTagAction) {
        if (session.isHost || isSoloPractice) {
            val next = LaserTagArEngine.applyAction(gameState, session.myPeerId, action)
            if (action.type == "REMATCH" || next.roundNumber != lastRoundNumber) {
                resetRoundTransientState(next.roundNumber)
            }
            gameState = next
            next.lastShotEvent?.let(::pushShotFeedback)
            if (!isSoloPractice) {
                sessionManager.broadcastState(session.myPeerId, LaserTagCodec.encodeState(next), force = true)
                lastBroadcastAtMs = System.currentTimeMillis()
            }
        } else {
            sessionManager.sendAction(LaserTagCodec.encodeAction(action), reliable = true)
        }
    }

    fun triggerFire() {
        if (gameState.phase != "playing") return
        val now = System.currentTimeMillis()
        if (now - lastFireAtMs < selectedWeapon.cooldownMs) return
        val local = gameState.players.firstOrNull { it.peerId == session.myPeerId } ?: return
        if (!local.isAlive || local.energy < selectedWeapon.energyCost) return
        lastFireAtMs = now
        recoilPulse = 0.7f

        val shotId = "lt_${session.myPeerId.take(6)}_${UUID.randomUUID().toString().take(8)}"
        val activeTarget = arState.target
        val trackingAge = if (arState.timestamp > 0L) (now - arState.timestamp).coerceAtLeast(0L) else 9_999L
        val markerVerified = activeTarget?.source == PeykARTrackingMode.MARKER.wireName

        soundPool.play(
            when (selectedWeapon) {
                LaserTagWeapon.PULSE -> PeykARSfx.FIRE_PULSE
                LaserTagWeapon.PLASMA -> PeykARSfx.FIRE_PLASMA
                LaserTagWeapon.RAIL -> PeykARSfx.FIRE_RAIL
            }
        )
        val proof = arManager.buildShotProof(selectedWeapon.name)
        val action = LaserTagAction(
            type = "FIRE",
            shotId = shotId,
            weapon = selectedWeapon,
            aimX = arState.aim.aimScreenX.coerceIn(0.2f, 0.8f),
            aimY = arState.aim.aimScreenY.coerceIn(0.2f, 0.8f),
            targetBox = activeTarget,
            confidence = arState.confidence,
            trackingAgeMs = trackingAge,
            trackingMode = arState.trackingMode.wireName,
            multipleTargetsDetected = arState.multipleTargetsDetected,
            markerVerified = markerVerified,
            markerPeerId = activeTarget?.markerPeerId,
            clientTimestampMs = now,
            distanceM = activeTarget?.estimatedDistanceM ?: arState.centerDepthM,
            depthVerified = activeTarget?.depthVerified == true || arState.depthActive,
            shotProof = proof
        )
        sendOrApplyAction(action)
    }

    // Reconcile players joined before bridge listener mounted
    LaunchedEffect(session.players, session.isHost, isSoloPractice) {
        if (session.isHost && !isSoloPractice) {
            val missing = session.players.filter { sp -> gameState.players.none { it.peerId == sp.peerId } }
            if (missing.isNotEmpty()) {
                val merged = gameState.players.toMutableList()
                missing.forEach { sp ->
                    merged.add(LaserTagPlayerState(peerId = sp.peerId, name = sp.name, seat = merged.size))
                }
                val updated = gameState.copy(
                    phase = if (merged.size >= 2 && gameState.phase == "waiting") "calibration" else gameState.phase,
                    players = merged,
                    statusBanner = "${missing.last().name} متصل شد؛ دوربین را کالیبره و آماده را بزنید!"
                )
                gameState = updated
                sessionManager.broadcastState(session.myPeerId, LaserTagCodec.encodeState(updated), force = true)
            }
        }
    }

    // Listen to Wi-Fi Direct signaling events
    LaunchedEffect(session.sessionId, session.isHost, isSoloPractice) {
        sessionManager.bridgeEvents.collect { event ->
            when (event) {
                is GameBridgeEvent.PlayerJoined -> {
                    if (session.isHost && !isSoloPractice && gameState.players.none { it.peerId == event.player.peerId }) {
                        val nextPlayers = gameState.players + LaserTagPlayerState(
                            peerId = event.player.peerId,
                            name = event.player.name,
                            seat = gameState.players.size
                        )
                        val updated = gameState.copy(
                            phase = if (nextPlayers.size >= 2 && gameState.phase == "waiting") "calibration" else gameState.phase,
                            players = nextPlayers,
                            statusBanner = "${event.player.name} وارد دوئل شد!"
                        )
                        gameState = updated
                        sessionManager.broadcastState(session.myPeerId, LaserTagCodec.encodeState(updated), force = true)
                    }
                }
                is GameBridgeEvent.Action -> {
                    if (session.isHost && event.senderPeerId != session.myPeerId) {
                        val act = LaserTagCodec.decodeAction(event.payloadJson) ?: return@collect
                        val next = LaserTagArEngine.applyAction(gameState, event.senderPeerId, act)
                        if (act.type == "REMATCH" || next.roundNumber != lastRoundNumber) {
                            resetRoundTransientState(next.roundNumber)
                        }
                        gameState = next
                        next.lastShotEvent?.let(::pushShotFeedback)
                        sessionManager.broadcastState(session.myPeerId, LaserTagCodec.encodeState(next), force = true)
                        lastBroadcastAtMs = System.currentTimeMillis()
                    }
                }
                is GameBridgeEvent.State -> {
                    if (!session.isHost) {
                        val remote = LaserTagCodec.decodeState(event.stateJson) ?: return@collect
                        if (remote.roundNumber != lastRoundNumber) {
                            resetRoundTransientState(remote.roundNumber)
                        }
                        gameState = remote
                        remote.recentShots.forEach(::pushShotFeedback)
                    }
                }
                is GameBridgeEvent.PlayerDisconnected -> {
                    if (session.isHost && !isSoloPractice) {
                        soundPool.play(PeykARSfx.CONNECTION_LOST)
                        val next = LaserTagArEngine.onPeerDisconnected(gameState, event.peerId)
                        gameState = next
                        sessionManager.broadcastState(session.myPeerId, LaserTagCodec.encodeState(next), force = true)
                    }
                }
                is GameBridgeEvent.PlayerReconnected -> {
                    if (session.isHost && !isSoloPractice) {
                        soundPool.play(PeykARSfx.CONNECTION_RESTORED)
                        val next = LaserTagArEngine.onPeerReconnected(gameState, event.peerId)
                        gameState = next
                        sessionManager.broadcastState(session.myPeerId, LaserTagCodec.encodeState(next), force = true)
                    }
                }
                is GameBridgeEvent.PlayerLeft -> {
                    if (session.isHost && !isSoloPractice) {
                        soundPool.play(PeykARSfx.CONNECTION_LOST)
                        val next = LaserTagArEngine.onPeerDisconnected(gameState, event.peerId)
                        gameState = next
                        sessionManager.broadcastState(session.myPeerId, LaserTagCodec.encodeState(next), force = true)
                    }
                }
                is GameBridgeEvent.RematchRequested -> {
                    if (session.isHost) sendOrApplyAction(LaserTagAction(type = "REMATCH"))
                }
                else -> Unit
            }
        }
    }

    // Main animation & simulation ticker
    LaunchedEffect(session.sessionId, session.isHost, isSoloPractice) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                if (lastNanos == 0L) {
                    lastNanos = nanos
                    return@withFrameNanos
                }
                val dtMs = ((nanos - lastNanos) / 1_000_000L).coerceIn(1L, 64L)
                lastNanos = nanos
                val dtSec = dtMs / 1000f
                animTimeSec += dtSec
                recoilPulse = (recoilPulse - dtSec * 6.5f).coerceAtLeast(0f)
                hitMarkerPulse = (hitMarkerPulse - dtSec * 4.5f).coerceAtLeast(0f)
                damageFlash = (damageFlash - dtSec * 2.6f).coerceAtLeast(0f)

                for (i in visualBeams.indices.reversed()) {
                    val b = visualBeams[i]
                    val next = b.remainingMs - dtMs
                    if (next <= 0L) visualBeams.removeAt(i) else visualBeams[i] = b.copy(remainingMs = next)
                }
                for (i in floatingCallouts.indices.reversed()) {
                    val c = floatingCallouts[i]
                    val next = c.remainingMs - dtMs
                    if (next <= 0L) floatingCallouts.removeAt(i) else floatingCallouts[i] = c.copy(remainingMs = next)
                }

                if (session.isHost || isSoloPractice) {
                    val prevPhase = gameState.phase
                    val next = LaserTagArEngine.tick(gameState, dtMs)
                    gameState = next
                    if (next.phase == "countdown") {
                        val sec = ((next.countdownMs + 999L) / 1000L).toInt()
                        if (sec != lastCountdownSec && sec > 0) {
                            lastCountdownSec = sec
                            soundPool.play(PeykARSfx.COUNTDOWN_TICK)
                        }
                    } else if (prevPhase == "countdown" && next.phase == "playing") {
                        lastCountdownSec = -1
                        soundPool.play(PeykARSfx.MATCH_START)
                    }
                    if (!isSoloPractice && (next.phase == "playing" || next.phase == "countdown" || next.phase == "reconnecting")) {
                        val now = System.currentTimeMillis()
                        if (now - lastBroadcastAtMs >= 160L) {
                            sessionManager.broadcastState(session.myPeerId, LaserTagCodec.encodeState(next))
                            lastBroadcastAtMs = now
                        }
                    }
                }
            }
        }
    }

    // Hold-to-fire loop
    LaunchedEffect(isFirePressed, selectedWeapon, gameState.phase) {
        while (isFirePressed && gameState.phase == "playing") {
            triggerFire()
            delay(selectedWeapon.cooldownMs.coerceAtLeast(120L))
        }
    }

    // Record end-of-match stats once (guest stats are recorded by GameSessionManager.EndReceived)
    LaunchedEffect(gameState.phase) {
        if (gameState.phase == "ended" && !reportedEnd) {
            reportedEnd = true
            val me = gameState.players.firstOrNull { it.peerId == session.myPeerId }
            val myScore = me?.score ?: 0
            if (myScore > bestScore) bestScore = myScore
            val won = if (isSoloPractice) gameState.practiceEliminations > 0 else gameState.winnerPeerId == session.myPeerId
            soundPool.play(if (won) PeykARSfx.VICTORY else PeykARSfx.DEFEAT)
            if (session.isHost || isSoloPractice) {
                val scoresObj = org.json.JSONObject().apply {
                    gameState.players.forEach { p -> put(p.peerId, p.score) }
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
    val opponentPlayer = gameState.players.firstOrNull { it.peerId != session.myPeerId }
    val showingRealCamera = hasCameraPermission && cameraEnabled && cameraHardwareAvailable && !showSafetyDialog

    LaunchedEffect(showingRealCamera) {
        if (!showingRealCamera) {
            arManager.stopCameraOnly()
        }
    }

    val lockTarget = arState.target ?: if (isSoloPractice && gameState.phase == "playing") {
        PeykARTargetBox(
            id = "practice_dummy",
            left = (gameState.practiceTargetCenterX - 0.14f).coerceIn(0f, 1f),
            top = (gameState.practiceTargetCenterY - 0.28f).coerceIn(0f, 1f),
            right = (gameState.practiceTargetCenterX + 0.14f).coerceIn(0f, 1f),
            bottom = (gameState.practiceTargetCenterY + 0.24f).coerceIn(0f, 1f),
            centerX = gameState.practiceTargetCenterX,
            centerY = gameState.practiceTargetCenterY,
            torsoX = gameState.practiceTargetCenterX,
            torsoY = gameState.practiceTargetCenterY,
            confidence = 0.9f,
            source = PeykARTrackingMode.MARKER.wireName,
            markerPeerId = "practice_dummy"
        )
    } else null
    val lockLevel = LaserTagArEngine.evaluateLockLevel(
        target = lockTarget,
        weapon = selectedWeapon,
        multipleTargetsDetected = if (isSoloPractice && arState.target == null) false else arState.multipleTargetsDetected,
        markerVerified = lockTarget?.source == PeykARTrackingMode.MARKER.wireName
    )

    // Safety & Privacy Briefing Dialog (first entry)
    if (showSafetyDialog) {
        AlertDialog(
            onDismissRequest = {},
            icon = { Icon(Icons.Filled.HealthAndSafety, contentDescription = null, tint = Color(0xFF22E58B)) },
            title = { Text("ایمنی و حریم خصوصی دوئل لیزری AR", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("• پرتوها کاملاً مجازی هستند؛ هیچ لیزر فیزیکی وجود ندارد.", style = MaterialTheme.typography.bodySmall)
                    Text("• هدف فقط محدوده بالاتنه است؛ لطفاً گوشی را مستقیم به سمت چشم یا صورت کسی نگیرید.", style = MaterialTheme.typography.bodySmall)
                    Text("• در فضای باز و بدون مانع بازی کنید تا هنگام حرکت زمین نخورید.", style = MaterialTheme.typography.bodySmall)
                    Text("• پردازش تصویر فقط روی گوشی انجام می‌شود؛ هیچ عکس یا ویدیویی ذخیره یا ارسال نمی‌گردد.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF0E7A53), fontWeight = FontWeight.Bold)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSafetyDialog = false
                        if (!hasCameraPermission && arManager.capabilities.hasCamera) {
                            camPermLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("lasertag_safety_accept")
                ) { Text("متوجه شدم و شروع", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(
                    onClick = onRequestExit,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("بازگشت") }
            }
        )
    }

    // Offline QR Chest Marker Modal (`PEYK_AR:v1:<peerId>`)
    if (showMarkerDialog) {
        var showSpatialTab by remember(session.sessionId) { mutableStateOf(false) }
        val qrBitmap = remember(session.myPeerId, session.sessionId, showSpatialTab) {
            if (showSpatialTab) {
                PeykARMarkerGenerator.generateSpatialAnchorBitmap(session.sessionId, 20f, 512)
            } else {
                PeykARMarkerGenerator.generateMarkerBitmap(session.myPeerId, 512)
            }
        }
        val payloadText = if (showSpatialTab) {
            PeykARMarkerCodec.buildSpatialAnchorPayload(session.sessionId, 20f)
        } else {
            PeykARMarkerCodec.buildPayload(session.myPeerId)
        }
        AlertDialog(
            onDismissRequest = { showMarkerDialog = false },
            icon = { Icon(Icons.Filled.QrCode2, contentDescription = null, tint = Color(0xFF00A8E8)) },
            title = {
                Text(
                    if (showSpatialTab) "نشانگر مشترک فضایی (Arena QR)" else "نشانگر سینه‌ای آفلاین شما",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!isSoloPractice) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = !showSpatialTab,
                                onClick = { showSpatialTab = false },
                                label = { Text("سینه‌ای") },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            )
                            FilterChip(
                                selected = showSpatialTab,
                                onClick = { showSpatialTab = true },
                                label = { Text("فضای مشترک") },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            )
                        }
                    }
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = if (showSpatialTab) "کد QR مرجع فضایی مشترک" else "کد QR نشانگر بازیکن",
                            modifier = Modifier
                                .size(210.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .padding(8.dp)
                        )
                    }
                    Text(
                        text = payloadText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (showSpatialTab) {
                            "هر دو گوشی این کد مشترک را اسکن کنند تا مختصات سه‌بعدی محیط با تبدیل SE(3) هم‌مرجع شود."
                        } else {
                            "در محیط شلوغ یا روی گوشی‌های ضعیف‌تر، این کد را روی لباس/گوشی نشان دهید تا قفل دقیق‌تر روی بالاتنه انجام شود."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showMarkerDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("بستن") }
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF040914))
            .testTag("lasertag_ar_root")
    ) {
        // Layer 1: Live CameraX preview + ImageAnalysis OR honest non-camera dark arena backdrop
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
                                    enableBodyTracking = true,
                                    enablePoseEstimation = true,
                                    enableMarkerTracking = true,
                                    enableMotionSensors = true,
                                    enableDepth = true,
                                    expectedOpponentPeerId = opponentPeerId,
                                    sessionId = session.sessionId
                                ),
                                onCameraError = { cameraHardwareAvailable = false }
                            )
                        }
                    }
                )
            }
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.14f)))
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(listOf(Color(0xFF0A100E), Color(0xFF101916), Color(0xFF070B0A)))
                    )
            )
        }

        // Layer 2: Bio-Lock Smart Scope Overlay (33-joint MediaPipe skeleton, face exclusion halo, depth tag, lead dot)
        LaserTagArOverlayCanvas(
            activeTarget = arState.target,
            allCandidates = arState.candidates,
            skeleton = arState.skeleton,
            aimState = arState.aim,
            isSoloPractice = isSoloPractice,
            practiceTargetX = gameState.practiceTargetCenterX,
            practiceTargetY = gameState.practiceTargetCenterY,
            practiceHpFrac = gameState.practiceTargetHp.toFloat() / gameState.practiceTargetMaxHp.coerceAtLeast(1),
            lockLevel = lockLevel,
            activeWeapon = selectedWeapon,
            shieldActive = localPlayer?.isShieldActive == true,
            damageFlash = damageFlash,
            damageBannerName = damageAttackerName,
            recoilPulse = recoilPulse,
            hitMarkerPulse = hitMarkerPulse,
            animTimeSec = animTimeSec,
            beams = visualBeams,
            callouts = floatingCallouts,
            deviceTier = arState.deviceTier,
            textMeasurer = textMeasurer,
            modifier = Modifier.fillMaxSize()
        )

        // Layer 3: Top HUD Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(shape = RoundedCornerShape(12.dp), color = TagHudCarbon, border = BorderStroke(1.dp, TagSlate.copy(alpha = 0.22f))) {
                    IconButton(
                        onClick = onRequestExit,
                        modifier = Modifier.size(48.dp).testTag("lasertag_exit_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "خروج", tint = TagSlate)
                    }
                }

                // Sports Esports Match Scoreboard Pill
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = TagHudCarbon,
                    border = BorderStroke(1.2.dp, TagEmerald.copy(alpha = 0.58f)),
                    modifier = Modifier.weight(1f, fill = false).padding(horizontal = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("شما", color = TagEmerald, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            Text("${localPlayer?.score ?: 0}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = if (isSoloPractice) "تمرین" else LaserTagArEngine.formatMatchTime(gameState.remainingMatchMs),
                                color = TagAmber,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1
                            )
                            Text(
                                text = lockLevel.labelFa,
                                color = TagSlate.copy(alpha = 0.85f),
                                fontSize = 9.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!isSoloPractice && opponentPlayer != null) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("حریف", color = TagCrimson, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                Text("${opponentPlayer.score}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("حذف", color = TagAmber, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                Text("${gameState.practiceEliminations}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(shape = RoundedCornerShape(12.dp), color = TagHudCarbon, border = BorderStroke(1.dp, TagSlate.copy(alpha = 0.22f))) {
                        IconButton(
                            onClick = {
                                if (!hasCameraPermission) {
                                    camPermLauncher.launch(Manifest.permission.CAMERA)
                                } else {
                                    cameraEnabled = !cameraEnabled
                                }
                            },
                            modifier = Modifier.size(48.dp).testTag("lasertag_camera_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (showingRealCamera) Icons.Filled.CameraAlt else Icons.Filled.GridOn,
                                contentDescription = if (showingRealCamera) "حالت بدون دوربین" else "فعال‌سازی دوربین",
                                tint = if (showingRealCamera) TagEmerald else TagAmber
                            )
                        }
                    }
                    Surface(shape = RoundedCornerShape(12.dp), color = TagHudCarbon, border = BorderStroke(1.dp, TagEmerald.copy(alpha = 0.55f))) {
                        IconButton(
                            onClick = { showMarkerDialog = true },
                            modifier = Modifier.size(48.dp).testTag("lasertag_show_marker_button")
                        ) {
                            Icon(Icons.Filled.QrCode2, contentDescription = "نشانگر QR و فضای مشترک", tint = TagEmerald)
                        }
                    }
                    Surface(shape = RoundedCornerShape(12.dp), color = TagHudCarbon, border = BorderStroke(1.dp, TagSlate.copy(alpha = 0.22f))) {
                        IconButton(
                            onClick = { isMuted = !isMuted },
                            modifier = Modifier.size(48.dp).testTag("lasertag_mute_button")
                        ) {
                            Icon(
                                imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = if (isMuted) "فعال‌سازی صدا" else "قطع صدا",
                                tint = if (isMuted) TagCrimson else TagSlate
                            )
                        }
                    }
                }
            }

            // Live Bio-Lock / MediaPipe Pose / Depth / SE(3) Shared Frame Telemetry Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = TagHudCarbon,
                    border = BorderStroke(1.dp, if (showingRealCamera) TagEmerald.copy(alpha = 0.55f) else TagSlate.copy(alpha = 0.22f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (showingRealCamera) TagEmerald else TagAmber)
                        )
                        val baseLabel = when {
                            !showingRealCamera -> "شبیه‌ساز آفلاین"
                            arState.arCoreActive && arState.poseEngineActive == "mediapipe_pose_landmarker_lite" -> "ARCore + Pose 33"
                            arState.trackingMode == PeykARTrackingMode.MARKER -> "QR قفل سینه‌ای"
                            arState.trackingMode == PeykARTrackingMode.POSE_MEDIAPIPE -> "MediaPipe Pose"
                            arState.trackingMode == PeykARTrackingMode.ARCORE_SPATIAL -> "ARCore Spatial"
                            else -> "ردیابی بالاتنه"
                        }
                        val depthSuffix = if (showingRealCamera && arState.depthActive && arState.centerDepthM != null) {
                            " • ${"%.1f".format(java.util.Locale.US, arState.centerDepthM)}m"
                        } else ""
                        val sharedSuffix = if (arState.sharedFrame.aligned) " • SE(3) ✓" else ""
                        Text(baseLabel + depthSuffix + sharedSuffix, color = TagSlate, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if ((localPlayer?.streak ?: 0) >= 2) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = TagAmber.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, TagAmber)
                    ) {
                        Text(
                            text = "رگبار ${localPlayer?.streak}×",
                            color = TagAmber,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                } else if (!isSoloPractice && session.rttMs >= 0) {
                    Surface(shape = RoundedCornerShape(8.dp), color = TagHudCarbon) {
                        Text(
                            text = "${session.rttMs}ms",
                            color = TagEmerald,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Opponent Armor bar in duel mode
            if (!isSoloPractice && opponentPlayer != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = TagHudCarbon,
                    border = BorderStroke(1.dp, TagCrimson.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("جلیقه حریف • ${opponentPlayer.name}", color = TagSlate, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${opponentPlayer.hp}%", color = TagCrimson, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        LinearProgressIndicator(
                            progress = { opponentPlayer.hp.toFloat() / opponentPlayer.maxHp.coerceAtLeast(1) },
                            color = TagCrimson,
                            trackColor = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
                        )
                    }
                }
            }

            // Low-light / Blur / Multi-person safety warnings
            AnimatedVisibility(visible = showingRealCamera && (arState.isLowLight || arState.isBlurry || arState.multipleTargetsDetected)) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xD9241D07),
                    border = BorderStroke(1.dp, TagAmber.copy(alpha = 0.72f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = TagAmber, modifier = Modifier.size(14.dp))
                        Text(
                            text = when {
                                arState.isLowLight -> "نور محیط کم است؛ نور را افزایش دهید."
                                arState.isBlurry -> "تصویر تار است؛ گوشی را ثابت نگه دارید."
                                else -> "چند نفر دیده شدند؛ هدف را انتخاب یا QR حریف را اسکن کنید."
                            },
                            color = TagAmber,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Multi-person candidate selector pills
            if (arState.multipleTargetsDetected && arState.candidates.size >= 2) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    arState.candidates.take(3).forEachIndexed { idx, cand ->
                        val isSelected = arState.target?.id == cand.id
                        Surface(
                            onClick = { arManager.selectTargetCandidate(cand.id) },
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) TagEmerald.copy(alpha = 0.28f) else TagHudCarbon,
                            border = BorderStroke(1.dp, if (isSelected) TagEmerald else TagSlate.copy(alpha = 0.3f)),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                Text("بازیکن ${idx + 1}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Center Waiting / Calibration / Countdown / Reconnecting Overlays
        when (gameState.phase) {
            "waiting", "calibration" -> {
                val meCalibrated = localPlayer?.isCalibrated == true
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = TagHudCarbon,
                    border = BorderStroke(1.3.dp, TagEmerald.copy(alpha = 0.7f)),
                    modifier = Modifier.align(Alignment.Center).padding(24.dp).widthIn(max = 360.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (gameState.phase == "waiting") {
                            CircularProgressIndicator(color = TagEmerald, modifier = Modifier.size(36.dp))
                        } else {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = if (meCalibrated) TagEmerald else TagAmber, modifier = Modifier.size(40.dp))
                        }
                        Text(
                            text = if (gameState.phase == "waiting") "در انتظار حریف Wi-Fi Direct..." else "کالیبراسیون دوئل لیزری AR",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = gameState.statusBanner,
                            color = TagSlate.copy(alpha = 0.88f),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center
                        )
                        if (gameState.phase == "calibration") {
                            Button(
                                onClick = {
                                    arManager.calibrate()
                                    sendOrApplyAction(LaserTagAction(type = "CALIBRATE"))
                                },
                                enabled = !meCalibrated,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = TagEmerald, contentColor = TagHudCarbon),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("lasertag_ready_button")
                            ) {
                                Text(if (meCalibrated) "آماده شدید؛ منتظر حریف..." else "دوربین آماده است، شروع دوئل!", fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            }
            "countdown" -> {
                val sec = ((gameState.countdownMs + 999L) / 1000L).toInt().coerceAtLeast(1)
                Text(
                    text = "$sec",
                    color = TagEmerald,
                    fontSize = 86.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            "reconnecting" -> {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = TagHudCarbon,
                    border = BorderStroke(1.2.dp, TagCrimson),
                    modifier = Modifier.align(Alignment.Center).padding(24.dp)
                ) {
                    Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(color = TagCrimson, modifier = Modifier.size(32.dp))
                        Text("قطع موقت ارتباط با ${gameState.disconnectedPeerName}", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("زمان انتظار: ${(gameState.reconnectGraceMs / 1000L)} ثانیه", color = TagAmber, fontSize = 12.sp)
                    }
                }
            }
        }

        // Layer 4: Ergonomic Sports Tag Controller (distinct LEFT roles + CENTER tools + RIGHT round trigger orb!)
        if (gameState.phase != "ended") {
            val shieldCdSec = (((localPlayer?.shieldCooldownMs ?: 0L) + 999L) / 1000L).toInt()
            val shieldReady = shieldCdSec == 0
            val wCol = laserWeaponColor(selectedWeapon)
            val readyFire = lockLevel == LaserTagLockLevel.READY || lockLevel == LaserTagLockLevel.LOCKED

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                // LEFT: Vertical Tactical Role Selector + Compact Armor/Battery Readout
                Column(
                    modifier = Modifier.width(126.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    LaserTagWeapon.entries.forEach { weapon ->
                        val selected = selectedWeapon == weapon
                        val wc = laserWeaponColor(weapon)
                        val roleLabel = when (weapon) {
                            LaserTagWeapon.PULSE -> "کاربین دقیق"
                            LaserTagWeapon.PLASMA -> "شاتگان ≤۳.۵m"
                            LaserTagWeapon.RAIL -> "تک‌تیر ≥۴m"
                        }
                        Surface(
                            onClick = {
                                selectedWeapon = weapon
                                soundPool.play(PeykARSfx.WEAPON_SELECT)
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) wc.copy(alpha = 0.28f) else TagHudCarbon,
                            border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) wc else TagSlate.copy(alpha = 0.2f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("lasertag_weapon_${weapon.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(roleLabel, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                                Text("${weapon.damage}", color = wc, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }

                // CENTER: Compact Vertical Armor/Battery + Calibrate & Shield Square Utilities
                Column(
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = TagHudCarbon,
                        border = BorderStroke(1.dp, TagSlate.copy(alpha = 0.2f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("جلیقه", color = TagEmerald, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                Text("${localPlayer?.hp ?: 100}%", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            LinearProgressIndicator(
                                progress = { ((localPlayer?.hp ?: 100).toFloat() / (localPlayer?.maxHp ?: 100).coerceAtLeast(1)).coerceIn(0f, 1f) },
                                color = if ((localPlayer?.hp ?: 100) < 35) TagCrimson else TagEmerald,
                                trackColor = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("باتری", color = wCol, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                Text("${(localPlayer?.energy ?: 100f).toInt()}%", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            LinearProgressIndicator(
                                progress = { ((localPlayer?.energy ?: 100f) / (localPlayer?.maxEnergy ?: 100f).coerceAtLeast(1f)).coerceIn(0f, 1f) },
                                color = wCol,
                                trackColor = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            onClick = { arManager.calibrate() },
                            shape = RoundedCornerShape(10.dp),
                            color = TagHudCarbon,
                            border = BorderStroke(1.dp, TagEmerald.copy(alpha = 0.45f)),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("lasertag_calibrate_button")
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                Icon(Icons.Filled.CameraAlt, contentDescription = "کالیبره دید", tint = TagEmerald, modifier = Modifier.size(16.dp))
                                Text("صفر", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Surface(
                            onClick = { if (shieldReady) sendOrApplyAction(LaserTagAction(type = "EMP_SHIELD")) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (localPlayer?.isShieldActive == true) TagEmerald.copy(alpha = 0.30f) else TagHudCarbon,
                            border = BorderStroke(1.2.dp, if (shieldReady) TagAmber else TagSlate.copy(alpha = 0.2f)),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("lasertag_shield_button")
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                Icon(if (shieldReady) Icons.Filled.Shield else Icons.Filled.Bolt, contentDescription = "جلیقه سپر", tint = if (shieldReady) TagAmber else TagSlate.copy(alpha = 0.45f), modifier = Modifier.size(16.dp))
                                Text(
                                    text = when {
                                        localPlayer?.isShieldActive == true -> "فعال"
                                        shieldReady -> "سپر"
                                        else -> "${shieldCdSec}ث"
                                    },
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                // RIGHT: Oversized Ergonomic Round Thumb Trigger Orb
                Surface(
                    onClick = { triggerFire() },
                    interactionSource = fireInteraction,
                    shape = CircleShape,
                    color = Color.Transparent,
                    border = BorderStroke(if (readyFire) 3.5.dp else 2.dp, if (readyFire) TagCrimson else wCol),
                    shadowElevation = 14.dp,
                    modifier = Modifier.size(98.dp).testTag("lasertag_fire_button")
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(
                            Brush.radialGradient(
                                listOf(
                                    (if (readyFire) TagCrimson else wCol).copy(alpha = if (isFirePressed) 0.92f else 0.50f),
                                    Color(0xE00A0F0E)
                                )
                            )
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Filled.GpsFixed, contentDescription = "تگ لیزری هدف", tint = Color.White, modifier = Modifier.size(30.dp))
                            Text(
                                text = if (readyFire) "تگ!" else "شلیک",
                                color = if (readyFire) TagAmber else Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }

        // Layer 5: End-of-Match Scorecard
        if (gameState.phase == "ended") {
            val acc = if ((localPlayer?.shotsFired ?: 0) > 0) {
                (((localPlayer?.hitsLanded ?: 0) * 100f) / (localPlayer?.shotsFired ?: 1)).toInt()
            } else 0
            Box(modifier = Modifier.fillMaxSize().background(Color(0xC2050A09)), contentAlignment = Alignment.Center) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF0B1311),
                    border = BorderStroke(1.6.dp, TagEmerald.copy(alpha = 0.78f)),
                    modifier = Modifier.padding(24.dp).fillMaxWidth().widthIn(max = 390.dp).testTag("lasertag_gameover_card")
                ) {
                    Column(modifier = Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = TagEmerald.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, TagEmerald.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "گزارش مسابقه تگ لیزری",
                                color = TagEmerald,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                        Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = TagAmber, modifier = Modifier.size(44.dp))
                        Text(
                            text = if (gameState.winnerPeerId == session.myPeerId) "برد قاطع تاکتیکی" else "پایان دوئل لیزری AR",
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(gameState.endReason, color = TagSlate.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            LaserStatPill("امتیاز", "${localPlayer?.score ?: 0}", TagAmber)
                            LaserStatPill("رگبار", "${localPlayer?.bestStreak ?: 0}×", TagCrimson)
                            LaserStatPill("بهترین", "$bestScore", TagEmerald)
                            LaserStatPill("دقت", "$acc%", TagSlate)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = onRequestExit,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, TagSlate.copy(alpha = 0.35f)),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) { Text("خروج", color = Color.White) }
                            Button(
                                onClick = {
                                    if (session.isHost || isSoloPractice) sendOrApplyAction(LaserTagAction(type = "REMATCH"))
                                    else sessionManager.requestRematch()
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = TagEmerald, contentColor = TagHudCarbon),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("lasertag_rematch_button")
                            ) {
                                Icon(Icons.Filled.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("دوئل مجدد", fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LaserStatPill(label: String, value: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.06f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, color = color, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            Text(label, color = Color.White.copy(alpha = 0.72f), fontSize = 10.sp)
        }
    }
}
