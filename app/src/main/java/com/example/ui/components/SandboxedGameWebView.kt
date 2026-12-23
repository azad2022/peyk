package com.example.ui.components

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.Keep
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.games.ActiveGameSession
import com.example.games.GameBridgeEvent
import com.example.games.GameSessionManager
import com.example.ui.theme.LocalChatPalette
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.net.URLConnection
import java.util.Collections
import java.util.WeakHashMap

private const val SANDBOX_ORIGIN = "https://peykgame.local"
private const val TAG = "SandboxedGameWebView"
private val destroyedWebViews: MutableSet<WebView> =
    Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<WebView, Boolean>()))

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SandboxedGameWebView(
    session: ActiveGameSession,
    sessionManager: GameSessionManager,
    modifier: Modifier = Modifier
) {
    val palette = LocalChatPalette.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val installedGame = session.installedGame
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

    fun currentSessionSnapshot(): ActiveGameSession {
        return sessionManager.activeSession.value?.takeIf { it.sessionId == session.sessionId } ?: session
    }

    fun buildContextJson(s: ActiveGameSession): String {
        val playersArr = JSONArray()
        s.players.forEach { p ->
            playersArr.put(
                JSONObject().apply {
                    put("peerId", p.peerId)
                    put("name", p.name)
                    put("seat", p.seat)
                    put("isHost", p.isHost)
                    put("isReady", p.isReady)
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
            put("players", playersArr)
        }.toString()
    }

    fun dispatchImmediately(webView: WebView, eventObj: JSONObject) {
        if (isDisposed) return
        val quoted = JSONObject.quote(eventObj.toString())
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
        dispatchImmediately(webView, eventObj)
    }

    LaunchedEffect(session.sessionId) {
        sessionManager.bridgeEvents.collect { ev ->
            val wv = webViewRef
            when (ev) {
                is GameBridgeEvent.PlayerJoined -> {
                    val eventJson = JSONObject().apply {
                        put("type", "PLAYER_JOINED")
                        put("player", JSONObject().apply {
                            put("peerId", ev.player.peerId)
                            put("name", ev.player.name)
                            put("seat", ev.player.seat)
                            put("isHost", ev.player.isHost)
                        })
                    }
                    dispatchJsEvent(wv, eventJson)
                }
                is GameBridgeEvent.Action -> {
                    val payloadVal = runCatching { JSONObject(ev.payloadJson) }.getOrNull() ?: ev.payloadJson
                    val eventJson = JSONObject().apply {
                        put("type", "ACTION")
                        put("senderPeerId", ev.senderPeerId)
                        put("senderName", ev.senderName)
                        put("seq", ev.seq)
                        put("payload", payloadVal)
                    }
                    dispatchJsEvent(wv, eventJson)
                }
                is GameBridgeEvent.State -> {
                    val stateVal = runCatching { JSONObject(ev.stateJson) }.getOrNull() ?: ev.stateJson
                    val eventJson = JSONObject().apply {
                        put("type", "STATE")
                        put("version", ev.version)
                        put("turnPeerId", ev.turnPeerId)
                        put("state", stateVal)
                    }
                    dispatchJsEvent(wv, eventJson)
                }
                is GameBridgeEvent.Ended -> {
                    val scoresVal = runCatching { JSONObject(ev.scoresJson) }.getOrNull() ?: JSONObject()
                    val eventJson = JSONObject().apply {
                        put("type", "GAME_END")
                        put("winnerPeerId", ev.winnerPeerId)
                        put("winnerName", ev.winnerName)
                        put("summaryText", ev.summaryText)
                        put("scores", scoresVal)
                    }
                    dispatchJsEvent(wv, eventJson)
                }
                is GameBridgeEvent.PlayerLeft -> {
                    val eventJson = JSONObject().apply {
                        put("type", "PLAYER_LEFT")
                        put("peerId", ev.peerId)
                    }
                    dispatchJsEvent(wv, eventJson)
                }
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
                        Lifecycle.Event.ON_PAUSE -> runCatching { wv.onPause() }
                        Lifecycle.Event.ON_RESUME -> runCatching { wv.onResume() }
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
        if (hasFatalRendererFailure) {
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
                    text = "موتور اجرای بازی با خطای موقت متوقف شد",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "برای ایمنی برنامه، صفحه بازی متوقف شد. می‌توانید دوباره بازی را بارگذاری کنید.",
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

                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("sandbox_game_webview"),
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
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
                            }
                            if (useSoftwareLayer) {
                                setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                            }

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
                                blockNetworkLoads = true
                                loadsImagesAutomatically = true
                                cacheMode = WebSettings.LOAD_NO_CACHE
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    safeBrowsingEnabled = false
                                }
                            }

                            val jsBridge = PeykGameJsBridge(
                                snapshotProvider = ::currentSessionSnapshot,
                                contextJsonProvider = { buildContextJson(currentSessionSnapshot()) },
                                sessionManager = sessionManager
                            )
                            addJavascriptInterface(jsBridge, "AndroidPeykBridge")

                            webChromeClient = object : WebChromeClient() {
                                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean = true
                            }

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val uri = request?.url ?: return true
                                    return uri.scheme != "https" || uri.host != "peykgame.local"
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val uri = request?.url ?: return blockedResponse()
                                    if (uri.scheme != "https" || uri.host != "peykgame.local") {
                                        return blockedResponse()
                                    }
                                    val rawPath = uri.path?.trimStart('/').orEmpty().ifBlank { entryRelative }
                                    if (rawPath.equals("favicon.ico", ignoreCase = true)) {
                                        return emptyNotFoundResponse()
                                    }
                                    return serveLocalGameFile(extractRoot, rawPath) ?: blockedResponse()
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    val wv = view ?: return
                                    if (isDisposed || webViewRef !== wv) return
                                    injectPeykGameApiIfMissing(wv)
                                    val snap = currentSessionSnapshot()
                                    val initEvent = JSONObject().apply {
                                        put("type", "INIT")
                                        put("context", JSONObject(buildContextJson(snap)))
                                    }
                                    dispatchImmediately(wv, initEvent)
                                    if (snap.stateVersion > 0 && snap.stateJson != "{}") {
                                        val stateObj = runCatching { JSONObject(snap.stateJson) }.getOrNull()
                                        val stateEvent = JSONObject().apply {
                                            put("type", "STATE")
                                            put("version", snap.stateVersion)
                                            put("turnPeerId", snap.turnPeerId)
                                            put("state", stateObj ?: snap.stateJson)
                                        }
                                        dispatchImmediately(wv, stateEvent)
                                    }
                                    isPageLoaded = true
                                    val queued = pendingEvents.toList()
                                    pendingEvents.clear()
                                    queued.forEach { evJson ->
                                        dispatchImmediately(wv, evJson)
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
                                        "WebView renderer process terminated (didCrash=$didCrash, priority=$priorityAtExit)"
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

                            loadUrl("$SANDBOX_ORIGIN/$entryRelative")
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
    val teardown = {
        runCatching {
            if (!rendererAlreadyGone) {
                webView.stopLoading()
                webView.onPause()
            }
            webView.removeJavascriptInterface("AndroidPeykBridge")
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

private const val PEYK_BOOTSTRAP_SCRIPT = """(function(){if(!window.__peykListeners)window.__peykListeners=[];if(!window.__peykDispatch){window.__peykDispatch=function(raw){try{var ev=typeof raw==='string'?JSON.parse(raw):raw;window.__peykListeners.forEach(function(cb){try{cb(ev);}catch(e){}});}catch(e){}};}if(!window.PeykGame){window.PeykGame={getContext:function(){try{return JSON.parse(AndroidPeykBridge.getContextJson());}catch(e){return{players:[]};}},sendAction:function(p){AndroidPeykBridge.sendAction(JSON.stringify(p||{}));},broadcastState:function(s,t){AndroidPeykBridge.broadcastState(JSON.stringify(s||{}),t||'');},finishGame:function(w,m,sc){AndroidPeykBridge.finishGame(w||'',m||'',JSON.stringify(sc||{}));},onEvent:function(cb){if(typeof cb==='function')window.__peykListeners.push(cb);}};}})();"""

private fun injectPeykGameApiIfMissing(view: WebView?) {
    view?.evaluateJavascript(PEYK_BOOTSTRAP_SCRIPT, null)
}

private fun blockedResponse(): WebResourceResponse =
    WebResourceResponse(
        "text/plain",
        "utf-8",
        403,
        "Forbidden",
        emptyMap(),
        ByteArrayInputStream(ByteArray(0))
    )

private fun emptyNotFoundResponse(): WebResourceResponse =
    WebResourceResponse(
        "text/plain",
        "utf-8",
        404,
        "Not Found",
        emptyMap(),
        ByteArrayInputStream(ByteArray(0))
    )

private fun serveLocalGameFile(extractRoot: File, relativePath: String): WebResourceResponse? {
    val cleanRel = Uri.decode(relativePath).replace('\\', '/').trimStart('/')
    if (cleanRel.isBlank() || cleanRel.contains("..")) return null
    val target = File(extractRoot, cleanRel)
    val rootCanonical = extractRoot.canonicalPath + File.separator
    if (!target.canonicalPath.startsWith(rootCanonical) || !target.exists() || !target.isFile) {
        return null
    }
    val ext = target.extension.lowercase()
    val mime = when (ext) {
        "html", "htm" -> "text/html"
        "js", "mjs" -> "application/javascript"
        "css" -> "text/css"
        "json" -> "application/json"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "svg" -> "image/svg+xml"
        "wav" -> "audio/wav"
        "mp3" -> "audio/mpeg"
        "ogg" -> "audio/ogg"
        "gif" -> "image/gif"
        "ico" -> "image/x-icon"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        "woff2" -> "font/woff2"
        "wasm" -> "application/wasm"
        else -> URLConnection.guessContentTypeFromName(target.name) ?: "application/octet-stream"
    }
    val headers = mapOf(
        "Content-Security-Policy" to "default-src 'self' 'unsafe-inline' data: blob:; connect-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none';"
    )
    if (ext == "html" || ext == "htm") {
        val rawHtml = runCatching { target.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        val scriptTag = "<script>$PEYK_BOOTSTRAP_SCRIPT</script>"
        val headRegex = Regex("<head[^>]*>", RegexOption.IGNORE_CASE)
        val headMatch = headRegex.find(rawHtml)
        val injectedHtml = if (headMatch != null) {
            rawHtml.replaceRange(headMatch.range, "${headMatch.value}\n$scriptTag")
        } else {
            "$scriptTag\n$rawHtml"
        }
        return WebResourceResponse(
            mime,
            "utf-8",
            200,
            "OK",
            headers,
            ByteArrayInputStream(injectedHtml.toByteArray(Charsets.UTF_8))
        )
    }
    val stream = runCatching { FileInputStream(target) }.getOrNull() ?: return null
    return WebResourceResponse(mime, "utf-8", 200, "OK", headers, stream)
}

@Keep
private class PeykGameJsBridge(
    private val snapshotProvider: () -> ActiveGameSession,
    private val contextJsonProvider: () -> String,
    private val sessionManager: GameSessionManager
) {
    @Keep
    @JavascriptInterface
    fun getContextJson(): String = contextJsonProvider()

    @Keep
    @JavascriptInterface
    fun sendAction(payloadJson: String) {
        sessionManager.sendAction(payloadJson)
    }

    @Keep
    @JavascriptInterface
    fun broadcastState(stateJson: String, turnPeerId: String) {
        sessionManager.broadcastState(turnPeerId, stateJson)
    }

    @Keep
    @JavascriptInterface
    fun finishGame(winnerPeerId: String, summaryText: String, scoresJson: String) {
        val winnerName = snapshotProvider().players
            .firstOrNull { it.peerId == winnerPeerId }?.name
            ?: winnerPeerId
        sessionManager.finishGame(winnerPeerId, winnerName, summaryText, scoresJson)
    }
}

