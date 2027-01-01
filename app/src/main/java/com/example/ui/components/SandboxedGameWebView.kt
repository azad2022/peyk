package com.example.ui.components

import android.annotation.SuppressLint
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
    var safeWebGlMode by remember(session.sessionId) { mutableStateOf(false) }
    var hasFatalRendererFailure by remember(session.sessionId) { mutableStateOf(false) }
    var pendingReloadRunnable by remember(session.sessionId) { mutableStateOf<Runnable?>(null) }
    val pendingEvents = remember(session.sessionId) { mutableListOf<JSONObject>() }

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
            put("safeWebGl", safeWebGlMode)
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
                        Lifecycle.Event.ON_PAUSE -> runCatching {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                // Keep bound without waiving visibility to avoid LMKD SIGKILL (code -1)
                                // on transient pauses, overlays, or orientation transitions.
                                wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, false)
                            }
                            wv.onPause()
                        }
                        Lifecycle.Event.ON_RESUME -> runCatching {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                            }
                            wv.onResume()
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
            pendingReloadRunnable?.let(mainHandler::removeCallbacks)
            pendingReloadRunnable = null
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
                        val isWebGlGame = session.renderer.equals("webgl2", ignoreCase = true) ||
                            session.renderer.equals("webgl", ignoreCase = true)
                        useSoftwareLayer = !isWebGlGame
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

                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("sandbox_game_webview"),
                    update = { _ -> },
                    onRelease = { releasedWebView ->
                        isDisposed = true
                        isPageLoaded = false
                        if (webViewRef === releasedWebView) {
                            webViewRef = null
                        }
                        destroyWebViewSafely(releasedWebView, rendererAlreadyGone = false)
                    },
                    factory = { ctx ->
                        WebView(ctx).apply {
                            webViewRef = this
                            isDisposed = false
                            isPageLoaded = false
                            setBackgroundColor(android.graphics.Color.BLACK)
                            isFocusableInTouchMode = true
                            overScrollMode = View.OVER_SCROLL_NEVER
                            isVerticalScrollBarEnabled = false
                            isHorizontalScrollBarEnabled = false
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                            }
                            val isWebGlGame = session.renderer.equals("webgl2", ignoreCase = true) ||
                                session.renderer.equals("webgl", ignoreCase = true)
                            // Leave LAYER_TYPE_NONE for hardware-accelerated WebView compositing (avoid forcing
                            // LAYER_TYPE_HARDWARE, which double-allocates an HWUI FBO over WebGL2 and can trigger
                            // Chromium renderer crashes). Fall back to software only for 2D after a renderer exit.
                            setLayerType(
                                if (useSoftwareLayer && !isWebGlGame) View.LAYER_TYPE_SOFTWARE else View.LAYER_TYPE_NONE,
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
                                    }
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
                                    return serveIsolatedGameResource(
                                        extractRoot = extractRoot,
                                        relativePath = rawPath,
                                        rangeHeader = rangeHeader,
                                        safeWebGlMode = safeWebGlMode
                                    )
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
                                    mainHandler.post {
                                        val isWebGlGame = session.renderer.equals("webgl2", ignoreCase = true) ||
                                            session.renderer.equals("webgl", ignoreCase = true)
                                        if (isWebGlGame) {
                                            safeWebGlMode = true
                                        } else {
                                            useSoftwareLayer = true
                                        }
                                        val canAutoRecover = isScreenActive &&
                                            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
                                            renderCrashCount < 1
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
                                            mainHandler.postDelayed(recoveryTask, 800L)
                                        } else if (isScreenActive) {
                                            hasFatalRendererFailure = true
                                        }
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
    }
}

private fun destroyWebViewSafely(webView: WebView?, rendererAlreadyGone: Boolean) {
    if (webView == null) return
    if (!destroyedWebViews.add(webView)) return
    val detachAndDestroy = {
        runCatching {
            if (!rendererAlreadyGone) {
                runCatching {
                    webView.evaluateJavascript(
                        "try{window.dispatchEvent(new Event('pagehide'));}catch(e){}",
                        null
                    )
                }
                webView.stopLoading()
                webView.loadUrl("about:blank")
                webView.onPause()
            }
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                runCatching {
                    WebViewCompat.removeWebMessageListener(webView, "PeykGamePort")
                }
            }
            webView.webChromeClient = null
            webView.webViewClient = WebViewClient()
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.removeAllViews()
        }
        // Always defer destroy() to the next main-loop tick to prevent re-entrant Chromium
        // teardown crashes inside AndroidView.onRelease or onRenderProcessGone.
        Handler(Looper.getMainLooper()).post {
            runCatching { webView.destroy() }
        }
    }
    if (Looper.myLooper() != Looper.getMainLooper()) {
        Handler(Looper.getMainLooper()).post { detachAndDestroy() }
    } else {
        detachAndDestroy()
    }
}
