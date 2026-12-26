package com.example.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.games.ActiveGameSession
import com.example.games.GameBridgeEvent
import com.example.games.GameOriginSecurity
import com.example.games.GameSessionManager
import com.example.games.PEYK_GAME_BOOTSTRAP_SCRIPT
import com.example.games.PeykARBridgeDelegate
import com.example.games.ar.PeykARCapabilityNames
import com.example.games.ar.PeykARJsonCodec
import com.example.games.ar.PeykARManager
import com.example.games.emptyStatusResponse
import com.example.games.handleGameWebMessage
import com.example.games.serveIsolatedGameResource
import com.example.ui.theme.LocalChatPalette
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Collections
import java.util.WeakHashMap

private const val TAG = "SandboxedGameWebView"
private val destroyedWebViews: MutableSet<WebView> =
    Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<WebView, Boolean>()))

/**
 * Hardened 2D/3D/WASM WebView runtime for `.peykgame` packages (Game Engine V2).
 *
 * Security & Performance guarantees:
 * - True per-game isolated origin: `https://<gameLabel>.peykgame.local/`
 * - Communicates ONLY via `WebViewCompat.addWebMessageListener` (zero `addJavascriptInterface`).
 * - Hardware-accelerated WebGL2 / WASM / Canvas2D rendering with automatic crash recovery.
 * - Full HTTP `Range` (`206 Partial Content`) streaming for 3D models, audio, video, and WASM.
 */
@SuppressLint("SetJavaScriptEnabled", "RequiresFeature")
@Composable
fun SandboxedGameWebView(
    session: ActiveGameSession,
    sessionManager: GameSessionManager,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalChatPalette.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val bridgeScope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val installedGame = session.installedGame
    val webMessageSupported = remember {
        WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
    }

    val isolatedHost = remember(session.gameId) { GameOriginSecurity.buildIsolatedHost(session.gameId) }
    val isolatedOrigin = remember(session.gameId) { GameOriginSecurity.buildIsolatedOrigin(session.gameId) }

    var webViewRef by remember(session.sessionId) { mutableStateOf<WebView?>(null) }
    var isPageLoaded by remember(session.sessionId) { mutableStateOf(false) }
    var isScreenActive by remember(session.sessionId) { mutableStateOf(true) }
    var isDisposed by remember(session.sessionId) { mutableStateOf(false) }
    var reloadGeneration by remember(session.sessionId) { mutableIntStateOf(0) }
    var renderCrashCount by remember(session.sessionId) { mutableIntStateOf(0) }
    var useSoftwareLayer by remember(session.sessionId) { mutableStateOf(false) }
    var hasFatalRendererFailure by remember(session.sessionId) { mutableStateOf(false) }
    var pendingReloadRunnable by remember(session.sessionId) { mutableStateOf<Runnable?>(null) }
    val pendingEvents = remember(session.sessionId) { mutableListOf<JSONObject>() }

    // Shared AR Runtime attached strictly to declared manifest capabilities + user consent
    val declaredCaps = remember(installedGame?.capabilitiesCsv) {
        installedGame?.capabilitiesCsv
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: emptySet()
    }
    val arManager = remember(session.sessionId) { PeykARManager(context) }
    var arCameraRequested by remember(session.sessionId) { mutableStateOf(false) }
    var arUseArCoreSurface by remember(session.sessionId) { mutableStateOf(false) }
    var pendingCamCallback by remember(session.sessionId) { mutableStateOf<((Boolean) -> Unit)?>(null) }
    var arCameraActiveBadge by remember(session.sessionId) { mutableStateOf(false) }
    var arCameraResumeGen by remember(session.sessionId) { mutableIntStateOf(0) }
    var arPausedOnce by remember(session.sessionId) { mutableStateOf(false) }
    var lastArPushMs by remember(session.sessionId) { mutableStateOf(0L) }
    var lastTargetDetectedFlag by remember(session.sessionId) { mutableStateOf(false) }
    var lastPosePushMs by remember(session.sessionId) { mutableStateOf(0L) }
    var lastPlanesPushMs by remember(session.sessionId) { mutableStateOf(0L) }
    var lastDepthPushMs by remember(session.sessionId) { mutableStateOf(0L) }
    var lastSharedFrameHash by remember(session.sessionId) { mutableIntStateOf(0) }

    val arCamPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        arManager.setCameraPermissionGranted(granted)
        pendingCamCallback?.invoke(granted)
        pendingCamCallback = null
        if (!granted) {
            arCameraRequested = false
            arCameraActiveBadge = false
        }
    }

    val arBridgeDelegate = remember(session.sessionId, declaredCaps) {
        object : PeykARBridgeDelegate {
            override fun getCapabilitiesJson(): String =
                PeykARJsonCodec.encodeCapabilities(arManager.capabilities)

            override fun getTrackingStateJson(): String =
                PeykARJsonCodec.encodeState(arManager.trackingState.value)

            override fun getMotionStateJson(): String =
                PeykARJsonCodec.encodeMotion(arManager.trackingState.value.motion)

            override fun getPoseSkeletonJson(): String =
                PeykARJsonCodec.encodeSkeleton(arManager.trackingState.value.skeleton)

            override fun getPlanesJson(): String =
                PeykARJsonCodec.encodePlanes(arManager.planes.value)

            override fun getDepthSummaryJson(): String =
                PeykARJsonCodec.encodeDepth(arManager.depthSummary.value)

            override fun sampleDepthMeters(normX: Float, normY: Float): Float? =
                arManager.sampleDepthAt(normX, normY)

            override fun getPointCloudJson(maxPoints: Int): String =
                PeykARJsonCodec.encodePointCloud(arManager.getPointCloud(maxPoints))

            override fun getSceneMeshJson(): String =
                arManager.getSceneMesh()?.let { PeykARJsonCodec.encodeMesh(it) } ?: "null"

            override fun hitTest(normX: Float, normY: Float, onResult: (String) -> Unit) {
                arManager.hitTest(normX, normY) { hits -> onResult(PeykARJsonCodec.encodeHits(hits)) }
            }

            override fun createAnchor(normX: Float, normY: Float, label: String, onResult: (String?) -> Unit) {
                if (declaredCaps.none { it in setOf(PeykARCapabilityNames.ANCHORS, PeykARCapabilityNames.SPATIAL_TRACKING, PeykARCapabilityNames.AR_CORE) }) {
                    onResult(null)
                    return
                }
                arManager.createAnchorAtScreen(normX, normY, label, session.myPeerId) { info ->
                    onResult(info?.let { PeykARJsonCodec.encodeAnchors(listOf(it)).removePrefix("[").removeSuffix("]") })
                }
            }

            override fun createAnchorAtPose(poseJson: String, label: String, onResult: (String?) -> Unit) {
                if (declaredCaps.none { it in setOf(PeykARCapabilityNames.ANCHORS, PeykARCapabilityNames.SPATIAL_TRACKING, PeykARCapabilityNames.AR_CORE) }) {
                    onResult(null)
                    return
                }
                val pose = PeykARJsonCodec.decodeRigidPose(poseJson)
                if (pose == null) {
                    onResult(null)
                    return
                }
                arManager.createAnchorAtPose(pose, label, session.myPeerId) { info ->
                    onResult(info?.let { PeykARJsonCodec.encodeAnchors(listOf(it)).removePrefix("[").removeSuffix("]") })
                }
            }

            override fun moveAnchor(anchorId: String, poseJson: String, onResult: (Boolean) -> Unit) {
                val pose = PeykARJsonCodec.decodeRigidPose(poseJson)
                if (pose == null) {
                    onResult(false)
                    return
                }
                arManager.moveAnchor(anchorId, pose, onResult)
            }

            override fun removeAnchor(anchorId: String): Boolean = arManager.removeAnchor(anchorId)

            override fun listAnchorsJson(): String = PeykARJsonCodec.encodeAnchors(arManager.anchors.value)

            override fun alignSharedFrame(method: String, markerSizeCm: Float): String =
                PeykARJsonCodec.encodeSharedFrame(arManager.alignSharedFrameManual(session.sessionId, markerSizeCm, method))

            override fun getSharedFrameStateJson(): String =
                PeykARJsonCodec.encodeSharedFrame(arManager.sharedFrame.getState())

            override fun toSharedPoseJson(localPoseJson: String): String? {
                val local = PeykARJsonCodec.decodeRigidPose(localPoseJson) ?: return null
                return arManager.sharedFrame.localToSharedPose(local)?.let { PeykARJsonCodec.encodeRigidPose(it) }
            }

            override fun toLocalPoseJson(sharedPoseJson: String): String? {
                val shared = PeykARJsonCodec.decodeRigidPose(sharedPoseJson) ?: return null
                return arManager.sharedFrame.sharedToLocalPose(shared)?.let { PeykARJsonCodec.encodeRigidPose(it) }
            }

            override fun getAimStateJson(): String =
                PeykARJsonCodec.encodeAim(arManager.trackingState.value.aim)

            override fun buildShotProofJson(weaponId: String): String =
                PeykARJsonCodec.encodeShotProof(arManager.buildShotProof(weaponId))

            override fun requestCameraPermission(onResult: (Boolean) -> Unit) {
                val allowedByManifest = declaredCaps.any { it in PeykARCapabilityNames.CAMERA_REQUIRED }
                if (!allowedByManifest) {
                    onResult(false)
                    return
                }
                val alreadyGranted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
                if (alreadyGranted) {
                    arManager.setCameraPermissionGranted(true)
                    onResult(true)
                } else {
                    pendingCamCallback = onResult
                    arCamPermLauncher.launch(Manifest.permission.CAMERA)
                }
            }

            override fun startTracking(optionsJson: String): Result<String> {
                val opts = PeykARJsonCodec.decodeOptions(optionsJson).copy(sessionId = session.sessionId)
                val wantsCamera = opts.enableCamera || opts.enableBodyTracking || opts.enablePoseEstimation ||
                    opts.enableMarkerTracking || opts.enableSpatialTracking || opts.enableDepth || opts.enablePlanes
                if (wantsCamera && declaredCaps.none { it in PeykARCapabilityNames.CAMERA_REQUIRED }) {
                    return Result.failure(SecurityException("این بازی مجوز دوربین/AR را در manifest.json اعلام نکرده است."))
                }
                if (opts.enableMotionSensors && declaredCaps.isNotEmpty() &&
                    PeykARCapabilityNames.MOTION_SENSORS !in declaredCaps &&
                    declaredCaps.none { it in PeykARCapabilityNames.CAMERA_REQUIRED }
                ) {
                    return Result.failure(SecurityException("این بازی مجوز حسگرهای حرکتی را اعلام نکرده است."))
                }
                val camGranted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
                arManager.setCameraPermissionGranted(camGranted)
                arManager.startTracking(
                    options = opts.copy(enableCamera = wantsCamera && camGranted),
                    viewProvider = { webViewRef }
                )
                if (wantsCamera && camGranted) {
                    val wantsArCore = opts.enableSpatialTracking || opts.enableDepth || opts.enablePlanes || opts.enablePointCloud || opts.enableSceneMesh
                    arUseArCoreSurface = wantsArCore && arManager.capabilities.arCoreAvailable
                    arCameraRequested = true
                    arCameraActiveBadge = true
                }
                return Result.success(PeykARJsonCodec.encodeState(arManager.trackingState.value))
            }

            override fun stopTracking() {
                arCameraRequested = false
                arUseArCoreSurface = false
                arCameraActiveBadge = false
                arManager.stopTracking()
            }

            override fun calibrate() {
                arManager.calibrate()
            }
        }
    }

    DisposableEffect(session.sessionId) {
        onDispose {
            pendingCamCallback = null
            arCameraRequested = false
            arCameraActiveBadge = false
            arManager.release()
        }
    }

    fun currentSessionSnapshot(): ActiveGameSession {
        return sessionManager.activeSession.value?.takeIf { it.sessionId == session.sessionId } ?: session
    }

    fun buildContextJson(s: ActiveGameSession): JSONObject {
        val playersArr = JSONArray()
        s.players.forEach { p ->
            playersArr.put(
                JSONObject().apply {
                    put("peerId", p.peerId)
                    put("name", p.name)
                    put("seat", p.seat)
                    put("isHost", p.isHost)
                    put("isReady", p.isReady)
                    put("isBot", p.isBot)
                    put("isDisconnected", p.isDisconnected)
                }
            )
        }
        return JSONObject().apply {
            put("sessionId", s.sessionId)
            put("gameId", s.gameId)
            put("myPeerId", s.myPeerId)
            put("myName", s.myName)
            put("isHost", s.isHost)
            put("isLocalOnly", s.isLocalOnly)
            put("isBotMode", s.isBotMode)
            put("minPlayers", s.minPlayers)
            put("maxPlayers", s.maxPlayers)
            put("syncMode", s.syncMode)
            put("renderer", s.renderer)
            put("orientation", s.orientation)
            put("rttMs", s.rttMs)
            put("players", playersArr)
        }
    }

    fun dispatchRaw(webView: WebView, rawJson: String) {
        if (isDisposed) return
        val quoted = JSONObject.quote(rawJson)
        val js = "window.__peykDispatch && window.__peykDispatch($quoted);"
        webView.post {
            if (!isDisposed && webViewRef === webView) {
                runCatching { webView.evaluateJavascript(js, null) }
            }
        }
    }

    fun dispatchJsEvent(webView: WebView?, eventObj: JSONObject) {
        if (webView == null || !isPageLoaded || isDisposed) {
            pendingEvents.add(eventObj)
            return
        }
        dispatchRaw(webView, eventObj.toString())
    }

    // Forward throttled AR tracking events (normalized coordinates ONLY — zero raw pixels)
    LaunchedEffect(session.sessionId, isPageLoaded) {
        arManager.trackingState.collect { st ->
            val wv = webViewRef ?: return@collect
            if (!isPageLoaded || isDisposed || (!st.cameraActive && !st.sensorAvailable)) return@collect
            val now = System.currentTimeMillis()
            val stateJson = runCatching { JSONObject(PeykARJsonCodec.encodeState(st)) }.getOrNull() ?: return@collect
            if (st.targetDetected != lastTargetDetectedFlag) {
                lastTargetDetectedFlag = st.targetDetected
                val evType = if (st.targetDetected) "AR_TARGET_DETECTED" else "AR_TARGET_LOST"
                dispatchJsEvent(wv, JSONObject().put("type", evType).put("state", stateJson))
            }
            if (now - lastArPushMs >= 75L) {
                lastArPushMs = now
                dispatchJsEvent(wv, JSONObject().put("type", "AR_TRACKING_UPDATE").put("state", stateJson))
            }
            st.skeleton?.let { sk ->
                if (now - lastPosePushMs >= 90L) {
                    lastPosePushMs = now
                    val skJson = runCatching { JSONObject(PeykARJsonCodec.encodeSkeleton(sk)) }.getOrNull()
                    if (skJson != null) {
                        dispatchJsEvent(wv, JSONObject().put("type", "AR_POSE_UPDATE").put("skeleton", skJson))
                    }
                }
            }
            val sfHash = st.sharedFrame.hashCode()
            if (sfHash != lastSharedFrameHash) {
                lastSharedFrameHash = sfHash
                val sfJson = runCatching { JSONObject(PeykARJsonCodec.encodeSharedFrame(st.sharedFrame)) }.getOrNull()
                if (sfJson != null) {
                    dispatchJsEvent(wv, JSONObject().put("type", "AR_SHARED_FRAME_UPDATE").put("sharedFrame", sfJson))
                }
            }
            if (st.planeCount > 0 && now - lastPlanesPushMs >= 400L) {
                lastPlanesPushMs = now
                val plJson = runCatching { JSONArray(PeykARJsonCodec.encodePlanes(arManager.planes.value)) }.getOrNull()
                if (plJson != null) {
                    dispatchJsEvent(wv, JSONObject().put("type", "AR_PLANES_UPDATE").put("planes", plJson))
                }
            }
            if (st.depthActive && now - lastDepthPushMs >= 220L) {
                lastDepthPushMs = now
                val dpJson = runCatching { JSONObject(PeykARJsonCodec.encodeDepth(arManager.depthSummary.value)) }.getOrNull()
                if (dpJson != null) {
                    dispatchJsEvent(wv, JSONObject().put("type", "AR_DEPTH_UPDATE").put("depth", dpJson))
                }
            }
        }
    }

    LaunchedEffect(session.sessionId) {
        sessionManager.bridgeEvents.collect { ev ->
            val wv = webViewRef
            when (ev) {
                is GameBridgeEvent.PlayerJoined -> dispatchJsEvent(
                    wv,
                    JSONObject().apply {
                        put("type", "PLAYER_JOINED")
                        put("player", JSONObject().apply {
                            put("peerId", ev.player.peerId)
                            put("name", ev.player.name)
                            put("seat", ev.player.seat)
                            put("isHost", ev.player.isHost)
                            put("isReady", ev.player.isReady)
                            put("isBot", ev.player.isBot)
                            put("isDisconnected", ev.player.isDisconnected)
                        })
                    }
                )
                is GameBridgeEvent.Action -> {
                    val payloadVal = runCatching { JSONObject(ev.payloadJson) }.getOrNull() ?: ev.payloadJson
                    dispatchJsEvent(
                        wv,
                        JSONObject().apply {
                            put("type", "ACTION")
                            put("senderPeerId", ev.senderPeerId)
                            put("senderName", ev.senderName)
                            put("seq", ev.seq)
                            put("actionId", ev.actionId)
                            put("reliable", ev.reliable)
                            put("payload", payloadVal)
                        }
                    )
                }
                is GameBridgeEvent.ActionAck -> dispatchJsEvent(
                    wv,
                    JSONObject().apply {
                        put("type", "ACTION_ACK")
                        put("actionId", ev.actionId)
                        put("seq", ev.seq)
                        put("accepted", ev.accepted)
                        put("reason", ev.reason)
                    }
                )
                is GameBridgeEvent.State -> {
                    val stateVal = runCatching { JSONObject(ev.stateJson) }.getOrNull() ?: ev.stateJson
                    dispatchJsEvent(
                        wv,
                        JSONObject().apply {
                            put("type", "STATE")
                            put("version", ev.version)
                            put("turnPeerId", ev.turnPeerId)
                            put("state", stateVal)
                        }
                    )
                }
                is GameBridgeEvent.StatePatch -> {
                    val patchVal = runCatching { JSONObject(ev.patchJson) }.getOrNull() ?: ev.patchJson
                    dispatchJsEvent(
                        wv,
                        JSONObject().apply {
                            put("type", "STATE_PATCH")
                            put("version", ev.version)
                            put("turnPeerId", ev.turnPeerId)
                            put("patch", patchVal)
                        }
                    )
                }
                is GameBridgeEvent.PrivateState -> {
                    val stateVal = runCatching { JSONObject(ev.stateJson) }.getOrNull() ?: ev.stateJson
                    dispatchJsEvent(
                        wv,
                        JSONObject().apply {
                            put("type", "PRIVATE_STATE")
                            put("version", ev.version)
                            put("state", stateVal)
                        }
                    )
                }
                is GameBridgeEvent.PingUpdated -> dispatchJsEvent(
                    wv,
                    JSONObject().apply {
                        put("type", "PING_UPDATE")
                        put("rttMs", ev.rttMs)
                    }
                )
                is GameBridgeEvent.RematchRequested -> dispatchJsEvent(
                    wv,
                    JSONObject().apply {
                        put("type", "REMATCH_REQUESTED")
                        put("requesterPeerId", ev.requesterPeerId)
                        put("requesterName", ev.requesterName)
                    }
                )
                is GameBridgeEvent.PlayerDisconnected -> dispatchJsEvent(
                    wv,
                    JSONObject().apply {
                        put("type", "PLAYER_DISCONNECTED")
                        put("peerId", ev.peerId)
                    }
                )
                is GameBridgeEvent.PlayerReconnected -> dispatchJsEvent(
                    wv,
                    JSONObject().apply {
                        put("type", "PLAYER_RECONNECTED")
                        put("peerId", ev.peerId)
                    }
                )
                is GameBridgeEvent.Ended -> {
                    val scoresVal = runCatching { JSONObject(ev.scoresJson) }.getOrNull() ?: JSONObject()
                    dispatchJsEvent(
                        wv,
                        JSONObject().apply {
                            put("type", "GAME_END")
                            put("winnerPeerId", ev.winnerPeerId)
                            put("winnerName", ev.winnerName)
                            put("summaryText", ev.summaryText)
                            put("scores", scoresVal)
                        }
                    )
                }
                is GameBridgeEvent.PlayerLeft -> dispatchJsEvent(
                    wv,
                    JSONObject().apply {
                        put("type", "PLAYER_LEFT")
                        put("peerId", ev.peerId)
                    }
                )
            }
        }
    }

    DisposableEffect(session.sessionId) {
        isScreenActive = true
        onDispose {
            isScreenActive = false
            pendingReloadRunnable?.let(mainHandler::removeCallbacks)
            pendingReloadRunnable = null
        }
    }

    DisposableEffect(lifecycleOwner, webViewRef) {
        val wv = webViewRef
        if (wv == null) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (!destroyedWebViews.contains(wv)) {
                    when (event) {
                        Lifecycle.Event.ON_PAUSE -> {
                            runCatching { wv.onPause() }
                            if (arCameraRequested) arPausedOnce = true
                            if (arUseArCoreSurface) arManager.pauseArCore() else arManager.stopCameraOnly()
                            arCameraActiveBadge = false
                        }
                        Lifecycle.Event.ON_RESUME -> {
                            runCatching { wv.onResume() }
                            if (arPausedOnce && arCameraRequested) {
                                arPausedOnce = false
                                if (arUseArCoreSurface) arManager.resumeArCore() else arCameraResumeGen += 1
                                arCameraActiveBadge = true
                            }
                        }
                        else -> Unit
                    }
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }
    }

    DisposableEffect(session.sessionId, installedGame?.gameId, installedGame?.installedAt, reloadGeneration) {
        isDisposed = false
        onDispose {
            isDisposed = true
            isPageLoaded = false
            pendingEvents.clear()
            destroyWebViewSafely(webViewRef, rendererAlreadyGone = false)
            webViewRef = null
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (!webMessageSupported) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(48.dp))
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "نسخه WebView اندروید این دستگاه از پل امن WebMessageListener پشتیبانی نمی‌کند.",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "لطفاً Android System WebView را از فروشگاه به‌روزرسانی کنید تا بازی‌های ۲D و ۳D با امنیت کامل اجرا شوند.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else if (hasFatalRendererFailure) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "موتور گرافیکی بازی با خطای موقت متوقف شد",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "برای پایداری برنامه، صفحه بازی متوقف شد. می‌توانید دوباره بازی را بارگذاری کنید.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = {
                        renderCrashCount = 0
                        useSoftwareLayer = true
                        hasFatalRendererFailure = false
                        reloadGeneration += 1
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("sandbox_webview_retry_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("بارگذاری مجدد بازی", fontWeight = FontWeight.Bold)
                }
            }
        } else if (installedGame != null) {
            key(session.sessionId, installedGame.gameId, installedGame.installedAt, reloadGeneration) {
                val extractRoot = remember(installedGame.extractDir) { File(installedGame.extractDir) }
                val entryRelative = remember(installedGame.entryPoint) {
                    installedGame.entryPoint.trimStart('/')
                }

                // Behind WebView: mount real Google ARCore GLSurfaceView (when supported & requested) OR CameraX PreviewView fallback
                if (arCameraRequested) {
                    key(arCameraResumeGen, arUseArCoreSurface) {
                        if (arUseArCoreSurface) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx ->
                                    GLSurfaceView(ctx).apply {
                                        layoutParams = ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                        val bound = arManager.bindArCoreSurfaceView(
                                            surfaceView = this,
                                            options = com.example.games.ar.PeykARTrackingOptions(
                                                enableCamera = true,
                                                enableSpatialTracking = true,
                                                enableDepth = true,
                                                enablePlanes = true,
                                                enablePointCloud = true,
                                                enableSceneMesh = true,
                                                enablePoseEstimation = true,
                                                enableMarkerTracking = true,
                                                sessionId = session.sessionId
                                            ),
                                            onError = {
                                                // Graceful runtime fallback to CameraX if ARCore fails to open
                                                arUseArCoreSurface = false
                                            }
                                        )
                                        if (!bound) arUseArCoreSurface = false
                                    }
                                }
                            )
                        } else {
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
                                        arManager.bindCameraPreview(lifecycleOwner, this) {
                                            arCameraRequested = false
                                            arCameraActiveBadge = false
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("sandbox_game_webview"),
                    update = { wv ->
                        wv.setBackgroundColor(
                            if (arCameraRequested) android.graphics.Color.TRANSPARENT
                            else android.graphics.Color.BLACK
                        )
                    },
                    onRelease = { releasedWebView ->
                        isDisposed = true
                        isPageLoaded = false
                        if (webViewRef === releasedWebView) {
                            webViewRef = null
                        }
                        arManager.stopTracking()
                        destroyWebViewSafely(releasedWebView, rendererAlreadyGone = false)
                    },
                    factory = { ctx ->
                        WebView(ctx).apply {
                            webViewRef = this
                            isDisposed = false
                            isPageLoaded = false
                            isFocusableInTouchMode = true
                            overScrollMode = View.OVER_SCROLL_NEVER
                            isVerticalScrollBarEnabled = false
                            isHorizontalScrollBarEnabled = false
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
                            }
                            // Hardware acceleration by default for smooth 60/120fps WebGL2 & Canvas2D games
                            setLayerType(
                                if (useSoftwareLayer) View.LAYER_TYPE_SOFTWARE else View.LAYER_TYPE_HARDWARE,
                                null
                            )

                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = false
                                databaseEnabled = false
                                allowFileAccess = false
                                allowContentAccess = false
                                @Suppress("DEPRECATION")
                                allowFileAccessFromFileURLs = false
                                @Suppress("DEPRECATION")
                                allowUniversalAccessFromFileURLs = false
                                javaScriptCanOpenWindowsAutomatically = false
                                setSupportMultipleWindows(false)
                                setSupportZoom(false)
                                builtInZoomControls = false
                                displayZoomControls = false
                                mediaPlaybackRequiresUserGesture = false
                                blockNetworkLoads = true
                                loadsImagesAutomatically = true
                                cacheMode = WebSettings.LOAD_NO_CACHE
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    safeBrowsingEnabled = false
                                }
                            }

                            WebViewCompat.addWebMessageListener(
                                this,
                                "PeykGamePort",
                                setOf(isolatedOrigin)
                            ) { _, message, sourceOrigin, isMainFrame, _ ->
                                if (!isMainFrame || sourceOrigin.toString() != isolatedOrigin) return@addWebMessageListener
                                val raw = message.data ?: return@addWebMessageListener
                                handleGameWebMessage(
                                    rawMessage = raw,
                                    context = context,
                                    scope = bridgeScope,
                                    snapshotProvider = ::currentSessionSnapshot,
                                    sessionManager = sessionManager,
                                    replyCallback = { reply ->
                                        val targetWv = webViewRef
                                        if (targetWv != null && !isDisposed) {
                                            dispatchRaw(targetWv, reply)
                                        }
                                    },
                                    arBridge = arBridgeDelegate
                                )
                            }

                            webChromeClient = object : WebChromeClient() {
                                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                    val msg = consoleMessage ?: return true
                                    val level = when (msg.messageLevel()) {
                                        ConsoleMessage.MessageLevel.ERROR -> "ERROR"
                                        ConsoleMessage.MessageLevel.WARNING -> "WARN"
                                        else -> "LOG"
                                    }
                                    sessionManager.appendConsoleLog(
                                        level = level,
                                        source = "Console:${msg.lineNumber()}",
                                        message = msg.message().orEmpty()
                                    )
                                    return true
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val uri = request?.url ?: return true
                                    return !uri.scheme.equals("https", ignoreCase = true) ||
                                        !uri.host.equals(isolatedHost, ignoreCase = true)
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse {
                                    val uri = request?.url ?: return emptyStatusResponse(403, "Forbidden")
                                    if (!uri.scheme.equals("https", ignoreCase = true) ||
                                        !uri.host.equals(isolatedHost, ignoreCase = true)
                                    ) {
                                        return emptyStatusResponse(403, "Forbidden")
                                    }
                                    val rawPath = uri.path?.trimStart('/').orEmpty().ifBlank { entryRelative }
                                    val rangeHeader = request.requestHeaders?.entries
                                        ?.firstOrNull { it.key.equals("Range", ignoreCase = true) }
                                        ?.value
                                    return serveIsolatedGameResource(extractRoot, rawPath, rangeHeader)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    val wv = view ?: return
                                    if (isDisposed || webViewRef !== wv) return
                                    wv.evaluateJavascript(PEYK_GAME_BOOTSTRAP_SCRIPT, null)
                                    val snap = currentSessionSnapshot()
                                    val initEvent = JSONObject().apply {
                                        put("type", "INIT")
                                        put("context", buildContextJson(snap))
                                    }
                                    dispatchRaw(wv, initEvent.toString())
                                    if (snap.stateVersion > 0 && snap.stateJson != "{}") {
                                        val stateObj = runCatching { JSONObject(snap.stateJson) }.getOrNull()
                                        dispatchRaw(
                                            wv,
                                            JSONObject().apply {
                                                put("type", "STATE")
                                                put("version", snap.stateVersion)
                                                put("turnPeerId", snap.turnPeerId)
                                                put("state", stateObj ?: snap.stateJson)
                                            }.toString()
                                        )
                                    }
                                    isPageLoaded = true
                                    val queued = pendingEvents.toList()
                                    pendingEvents.clear()
                                    queued.forEach { evJson ->
                                        dispatchRaw(wv, evJson.toString())
                                    }
                                }

                                override fun onRenderProcessGone(
                                    view: WebView?,
                                    detail: RenderProcessGoneDetail?
                                ): Boolean {
                                    val didCrash = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        detail?.didCrash() ?: true
                                    } else {
                                        true
                                    }
                                    val priorityAtExit = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        detail?.rendererPriorityAtExit() ?: -1
                                    } else {
                                        -1
                                    }
                                    Log.w(
                                        TAG,
                                        "WebView renderer terminated (game=${session.gameId}, didCrash=$didCrash, priority=$priorityAtExit)"
                                    )
                                    sessionManager.appendConsoleLog(
                                        "ERROR",
                                        "Renderer",
                                        "فرایند رندر متوقف شد (didCrash=$didCrash)"
                                    )
                                    isPageLoaded = false
                                    isDisposed = true
                                    pendingEvents.clear()
                                    if (webViewRef === view) {
                                        webViewRef = null
                                    }
                                    destroyWebViewSafely(view, rendererAlreadyGone = true)
                                    useSoftwareLayer = true

                                    val canAutoRecover = isScreenActive &&
                                        lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
                                        renderCrashCount < 2
                                    if (canAutoRecover) {
                                        pendingReloadRunnable?.let(mainHandler::removeCallbacks)
                                        val recoveryTask = Runnable {
                                            pendingReloadRunnable = null
                                            if (isScreenActive) {
                                                renderCrashCount += 1
                                                reloadGeneration += 1
                                            }
                                        }
                                        pendingReloadRunnable = recoveryTask
                                        mainHandler.postDelayed(recoveryTask, 350L)
                                    } else if (isScreenActive) {
                                        hasFatalRendererFailure = true
                                    }
                                    return true
                                }
                            }

                            loadUrl("$isolatedOrigin/$entryRelative")
                        }
                    }
                )
            }
        }

        if (arCameraActiveBadge) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color(0xB806101F),
                border = BorderStroke(1.dp, Color(0xFF22E58B).copy(alpha = 0.72f)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .testTag("sandbox_ar_camera_badge")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CameraAlt,
                        contentDescription = "دوربین AR فعال است",
                        tint = Color(0xFF22E58B),
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "دوربین AR فعال",
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

private fun destroyWebViewSafely(webView: WebView?, rendererAlreadyGone: Boolean) {
    if (webView == null) return
    if (!destroyedWebViews.add(webView)) return
    val teardown = {
        runCatching {
            if (!rendererAlreadyGone) {
                webView.stopLoading()
                webView.onPause()
            }
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                WebViewCompat.removeWebMessageListener(webView, "PeykGamePort")
            }
            webView.webChromeClient = null
            webView.webViewClient = WebViewClient()
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.removeAllViews()
            webView.destroy()
        }
    }
    if (Looper.myLooper() == Looper.getMainLooper()) {
        teardown()
    } else {
        Handler(Looper.getMainLooper()).post { teardown() }
    }
}
