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
                enableMarkerTracking = true,
                enableMotionSensors = true,
                expectedOpponentPeerId = opponentPeerId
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
                            append(if (shot.isCrit) "CRIT! -" else "HIT -")
                            append(shot.damage)
                            if (shot.blockedByShield) append(" (سپر)")
                        },
                        x = shot.aimX,
                        y = shot.aimY,
                        color = if (shot.isCrit) Color(0xFFFFD166) else Color(0xFF22E58B),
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
        val action = LaserTagAction(
            type = "FIRE",
            shotId = shotId,
            weapon = selectedWeapon,
            aimX = 0.5f,
            aimY = 0.5f,
            targetBox = activeTarget,
            confidence = arState.confidence,
            trackingAgeMs = trackingAge,
            trackingMode = arState.trackingMode.wireName,
            multipleTargetsDetected = arState.multipleTargetsDetected,
            markerVerified = markerVerified,
            markerPeerId = activeTarget?.markerPeerId,
            clientTimestampMs = now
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
        val qrBitmap = remember(session.myPeerId) { PeykARMarkerGenerator.generateMarkerBitmap(session.myPeerId, 512) }
        AlertDialog(
            onDismissRequest = { showMarkerDialog = false },
            icon = { Icon(Icons.Filled.QrCode2, contentDescription = null, tint = Color(0xFF00A8E8)) },
            title = { Text("نشانگر سینه‌ای آفلاین شما", fontWeight = FontWeight.Bold) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "کد QR نشانگر بازیکن",
                            modifier = Modifier
                                .size(210.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .padding(8.dp)
                        )
                    }
                    Text(
                        text = PeykARMarkerCodec.buildPayload(session.myPeerId),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "در محیط شلوغ یا روی گوشی‌های ضعیف‌تر، این کد را روی لباس/گوشی نشان دهید تا قفل دقیق‌تر روی بالاتنه انجام شود.",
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
                                    enableMarkerTracking = true,
                                    enableMotionSensors = true,
                                    expectedOpponentPeerId = opponentPeerId
                                ),
                                onCameraError = { cameraHardwareAvailable = false }
                            )
                        }
                    }
                )
            }
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.16f)))
        } else {
            HolographicArGridBackdrop(
                azimuthDeg = arState.motion.azimuthDeg,
                elevationDeg = arState.motion.elevationDeg,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Layer 2: Laser Tag AR torso brackets, beams, hit popups, reticle & damage vignette
        LaserTagArOverlayCanvas(
            activeTarget = arState.target,
            allCandidates = arState.candidates,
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
                Surface(shape = CircleShape, color = ArHudBg, border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))) {
                    IconButton(
                        onClick = onRequestExit,
                        modifier = Modifier.size(48.dp).testTag("lasertag_exit_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "خروج", tint = Color.White)
                    }
                }

                // Match timer + mode pill
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ArHudBg,
                    border = BorderStroke(1.dp, Color(0xFFFF2E93).copy(alpha = 0.65f)),
                    modifier = Modifier.weight(1f, fill = false).padding(horizontal = 6.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (isSoloPractice) "تمرین • حذف ${gameState.practiceEliminations}" else LaserTagArEngine.formatMatchTime(gameState.remainingMatchMs),
                            color = Color(0xFFFFD166),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = lockLevel.labelFa,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(shape = CircleShape, color = ArHudBg, border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))) {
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
                                contentDescription = if (showingRealCamera) "تغییر به حالت بدون دوربین" else "فعال‌سازی دوربین AR",
                                tint = if (showingRealCamera) Color(0xFF22E58B) else Color(0xFF00E5FF)
                            )
                        }
                    }
                    Surface(shape = CircleShape, color = ArHudBg, border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.55f))) {
                        IconButton(
                            onClick = { showMarkerDialog = true },
                            modifier = Modifier.size(48.dp).testTag("lasertag_show_marker_button")
                        ) {
                            Icon(Icons.Filled.QrCode2, contentDescription = "نمایش نشانگر QR من", tint = Color(0xFF00E5FF))
                        }
                    }
                    Surface(shape = CircleShape, color = ArHudBg, border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))) {
                        IconButton(
                            onClick = { isMuted = !isMuted },
                            modifier = Modifier.size(48.dp).testTag("lasertag_mute_button")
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

            // Honest tracking status & active camera privacy indicator
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = ArHudBg,
                    border = BorderStroke(1.dp, if (showingRealCamera) Color(0xFF22E58B).copy(alpha = 0.65f) else Color.White.copy(alpha = 0.22f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CameraAlt,
                            contentDescription = null,
                            tint = if (showingRealCamera) Color(0xFF22E58B) else Color(0xFFFFD166),
                            modifier = Modifier.size(12.dp)
                        )
                        val label = when {
                            !showingRealCamera -> "حالت بدون دوربین (شبیه‌ساز)"
                            arState.trackingMode == PeykARTrackingMode.MARKER -> "دوربین فعال • نشانگر QR"
                            arState.trackingMode == PeykARTrackingMode.ARCORE_SPATIAL -> "ARCore فعال"
                            else -> "دوربین فعال • بالاتنه (Heuristic)"
                        }
                        Text(label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (!isSoloPractice && session.rttMs >= 0) {
                    Surface(shape = RoundedCornerShape(50), color = ArHudBg) {
                        Text(
                            text = "${session.rttMs}ms",
                            color = Color(0xFF00E5FF),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Opponent HP bar in duel mode
            if (!isSoloPractice && opponentPlayer != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ArHudBg,
                    border = BorderStroke(1.dp, ArNeonRed.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(opponentPlayer.name, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("HP ${opponentPlayer.hp}/${opponentPlayer.maxHp}", color = ArNeonRed, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        LinearProgressIndicator(
                            progress = { opponentPlayer.hp.toFloat() / opponentPlayer.maxHp.coerceAtLeast(1) },
                            color = ArNeonRed,
                            trackColor = Color.White.copy(alpha = 0.16f),
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                        )
                    }
                }
            }

            // Low-light / Blur / Multi-person warnings
            AnimatedVisibility(visible = showingRealCamera && (arState.isLowLight || arState.isBlurry || arState.multipleTargetsDetected)) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xCC3B1D0A),
                    border = BorderStroke(1.dp, Color(0xFFFFD166).copy(alpha = 0.72f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = Color(0xFFFFD166), modifier = Modifier.size(14.dp))
                        Text(
                            text = when {
                                arState.isLowLight -> "نور محیط کم است؛ تصویر تحلیل‌پذیری پایینی دارد."
                                arState.isBlurry -> "تصویر تار است؛ گوشی را ثابت نگه دارید."
                                else -> "چند نفر دیده شدند؛ هدف را انتخاب یا کد QR حریف را اسکن کنید."
                            },
                            color = Color(0xFFFFD166),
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
                            shape = RoundedCornerShape(50),
                            color = if (isSelected) Color(0xFF00E5FF).copy(alpha = 0.35f) else ArHudBg,
                            border = BorderStroke(1.dp, if (isSelected) Color(0xFF00E5FF) else Color.White.copy(alpha = 0.3f)),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                Text("هدف ${idx + 1}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xE0071224),
                    border = BorderStroke(1.3.dp, Color(0xFF00E5FF).copy(alpha = 0.65f)),
                    modifier = Modifier.align(Alignment.Center).padding(24.dp).widthIn(max = 360.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (gameState.phase == "waiting") {
                            CircularProgressIndicator(color = Color(0xFF00E5FF), modifier = Modifier.size(36.dp))
                        } else {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = if (meCalibrated) Color(0xFF22E58B) else Color(0xFF00E5FF), modifier = Modifier.size(40.dp))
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
                            color = Color.White.copy(alpha = 0.84f),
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
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22E58B), contentColor = Color(0xFF041421)),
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
                    color = Color(0xFFFFD166),
                    fontSize = 86.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            "reconnecting" -> {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xE02A1215),
                    border = BorderStroke(1.2.dp, ArNeonRed),
                    modifier = Modifier.align(Alignment.Center).padding(24.dp)
                ) {
                    Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(color = ArNeonRed, modifier = Modifier.size(32.dp))
                        Text("قطع موقت ارتباط با ${gameState.disconnectedPeerName}", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("زمان انتظار: ${(gameState.reconnectGraceMs / 1000L)} ثانیه", color = Color(0xFFFFD166), fontSize = 12.sp)
                    }
                }
            }
        }

        // Layer 4: Bottom Combat Console
        if (gameState.phase != "ended") {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Weapons Row
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LaserTagWeapon.entries.forEach { weapon ->
                        val selected = selectedWeapon == weapon
                        val wCol = laserWeaponColor(weapon)
                        Surface(
                            onClick = {
                                selectedWeapon = weapon
                                soundPool.play(PeykARSfx.WEAPON_SELECT)
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) wCol.copy(alpha = 0.25f) else ArHudBg,
                            border = BorderStroke(if (selected) 1.6.dp else 1.dp, if (selected) wCol else Color.White.copy(alpha = 0.22f)),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("lasertag_weapon_${weapon.name.lowercase()}")
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(weapon.labelFa, color = Color.White, fontSize = 11.sp, fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold, maxLines = 1)
                                Text("${weapon.damage} DMG", color = wCol, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Local HP & Energy
                Surface(shape = RoundedCornerShape(14.dp), color = ArHudBg, border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("سلامت", color = Color(0xFF22E58B), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text("${localPlayer?.hp ?: 100}/${localPlayer?.maxHp ?: 100}", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                            LinearProgressIndicator(
                                progress = { ((localPlayer?.hp ?: 100).toFloat() / (localPlayer?.maxHp ?: 100).coerceAtLeast(1)).coerceIn(0f, 1f) },
                                color = if ((localPlayer?.hp ?: 100) < 35) ArNeonRed else Color(0xFF22E58B),
                                trackColor = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp))
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("انرژی", color = laserWeaponColor(selectedWeapon), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text("${(localPlayer?.energy ?: 100f).toInt()}%", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                            LinearProgressIndicator(
                                progress = { ((localPlayer?.energy ?: 100f) / (localPlayer?.maxEnergy ?: 100f).coerceAtLeast(1f)).coerceIn(0f, 1f) },
                                color = laserWeaponColor(selectedWeapon),
                                trackColor = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp))
                            )
                        }
                    }
                }

                // Trigger Bar: Marker | FIRE | Shield
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = { arManager.calibrate() },
                        shape = RoundedCornerShape(16.dp),
                        color = ArHudBg,
                        border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.45f)),
                        modifier = Modifier.size(width = 86.dp, height = 56.dp).testTag("lasertag_calibrate_button")
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = "کالیبره دوربین", tint = Color(0xFF00E5FF), modifier = Modifier.size(20.dp))
                            Text("کالیبره", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    val wCol = laserWeaponColor(selectedWeapon)
                    val readyFire = lockLevel == LaserTagLockLevel.READY || lockLevel == LaserTagLockLevel.LOCKED
                    Surface(
                        onClick = { triggerFire() },
                        interactionSource = fireInteraction,
                        shape = CircleShape,
                        color = Color.Transparent,
                        border = BorderStroke(if (readyFire) 3.dp else 2.dp, wCol),
                        shadowElevation = 12.dp,
                        modifier = Modifier.size(84.dp).testTag("lasertag_fire_button")
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize().background(
                                Brush.radialGradient(listOf(wCol.copy(alpha = if (isFirePressed) 0.9f else 0.5f), Color(0xD9061326)))
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Filled.GpsFixed, contentDescription = "شلیک لیزر مجازی", tint = Color.White, modifier = Modifier.size(28.dp))
                                Text(if (readyFire) "قفل!" else "شلیک", color = if (readyFire) Color(0xFFFFD166) else Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }

                    val shieldCdSec = (((localPlayer?.shieldCooldownMs ?: 0L) + 999L) / 1000L).toInt()
                    val shieldReady = shieldCdSec == 0
                    Surface(
                        onClick = { if (shieldReady) sendOrApplyAction(LaserTagAction(type = "EMP_SHIELD")) },
                        shape = RoundedCornerShape(16.dp),
                        color = if (localPlayer?.isShieldActive == true) Color(0xFF00E5FF).copy(alpha = 0.35f) else ArHudBg,
                        border = BorderStroke(1.2.dp, if (shieldReady) Color(0xFFFFD166) else Color.White.copy(alpha = 0.22f)),
                        modifier = Modifier.size(width = 86.dp, height = 56.dp).testTag("lasertag_shield_button")
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Icon(if (shieldReady) Icons.Filled.Shield else Icons.Filled.Bolt, contentDescription = "سپر EMP", tint = if (shieldReady) Color(0xFFFFD166) else Color.White.copy(alpha = 0.45f), modifier = Modifier.size(20.dp))
                            Text(
                                text = when {
                                    localPlayer?.isShieldActive == true -> "فعال!"
                                    shieldReady -> "سپر EMP"
                                    else -> "${shieldCdSec}ث"
                                },
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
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
            Box(modifier = Modifier.fillMaxSize().background(Color(0xB8040812)), contentAlignment = Alignment.Center) {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = Color(0xFF0A1629),
                    border = BorderStroke(1.5.dp, Color(0xFFFF2E93).copy(alpha = 0.72f)),
                    modifier = Modifier.padding(24.dp).fillMaxWidth().widthIn(max = 380.dp).testTag("lasertag_gameover_card")
                ) {
                    Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = Color(0xFFFFD166), modifier = Modifier.size(48.dp))
                        Text("پایان دوئل لیزری AR", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                        Text(gameState.endReason, color = Color(0xFF00E5FF), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            LaserStatPill("امتیاز", "${localPlayer?.score ?: 0}", Color(0xFFFFD166))
                            LaserStatPill("بهترین", "$bestScore", Color(0xFF22E58B))
                            LaserStatPill("دقت", "$acc%", Color(0xFF00E5FF))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = onRequestExit, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("خروج", color = Color.White) }
                            Button(
                                onClick = {
                                    if (session.isHost || isSoloPractice) sendOrApplyAction(LaserTagAction(type = "REMATCH"))
                                    else sessionManager.requestRematch()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF2E93), contentColor = Color.White),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("lasertag_rematch_button")
                            ) {
                                Icon(Icons.Filled.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("دوئل مجدد", fontWeight = FontWeight.Bold)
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
