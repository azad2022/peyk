package com.example.games

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.webkit.WebResourceResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.Locale

internal object GameOriginSecurity {
    fun buildIsolatedOriginLabel(gameId: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(gameId.toByteArray(Charsets.UTF_8))
        val hex = digest.take(10).joinToString("") { "%02x".format(it) }
        val sanitizedPrefix = gameId.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]"), "-")
            .trim('-')
            .take(16)
            .ifBlank { "game" }
        return "$sanitizedPrefix-$hex"
    }

    fun buildIsolatedHost(gameId: String): String =
        "${buildIsolatedOriginLabel(gameId)}.${GameEngineConstants.VIRTUAL_HOST_SUFFIX}"

    fun buildIsolatedOrigin(gameId: String): String =
        "https://${buildIsolatedHost(gameId)}"
}

internal object GameHapticsHelper {
    fun trigger(context: Context, kind: String) {
        runCatching {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator == null || !vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = when (kind.lowercase(Locale.ROOT)) {
                    "tick" -> VibrationEffect.createOneShot(12L, 70)
                    "light" -> VibrationEffect.createOneShot(20L, 100)
                    "medium" -> VibrationEffect.createOneShot(32L, 170)
                    "heavy" -> VibrationEffect.createOneShot(55L, 255)
                    "success" -> VibrationEffect.createWaveform(longArrayOf(0L, 24L, 45L, 38L), intArrayOf(0, 140, 0, 230), -1)
                    "error" -> VibrationEffect.createWaveform(longArrayOf(0L, 45L, 40L, 45L), intArrayOf(0, 220, 0, 190), -1)
                    else -> VibrationEffect.createOneShot(22L, 120)
                }
                vibrator.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                when (kind.lowercase(Locale.ROOT)) {
                    "tick", "light" -> vibrator.vibrate(18L)
                    "heavy" -> vibrator.vibrate(55L)
                    else -> vibrator.vibrate(30L)
                }
            }
        }
    }
}

internal const val PEYK_GAME_CSP_HEADER =
    "default-src 'self' 'unsafe-inline' 'wasm-unsafe-eval' data: blob:; " +
        "script-src 'self' 'unsafe-inline' 'wasm-unsafe-eval' blob:; " +
        "connect-src 'self' data: blob:; " +
        "media-src 'self' data: blob:; " +
        "img-src 'self' data: blob:; " +
        "font-src 'self' data: blob:; " +
        "worker-src 'self' blob:; " +
        "object-src 'none'; base-uri 'none'; form-action 'none';"

/**
 * NOTE on `connect-src`: we allow `'self'` ONLY so local WebGL/WASM games can `fetch('./models/car.glb')`
 * or `fetch('./physics.wasm')` from their isolated virtual origin. External network calls remain
 * strictly blocked by BOTH `settings.blockNetworkLoads = true` AND `shouldInterceptRequest` allowlist.
 */
internal fun serveIsolatedGameResource(
    extractRoot: File,
    relativePath: String,
    rangeHeader: String?
): WebResourceResponse {
    val decoded = runCatching { Uri.decode(relativePath) }.getOrDefault(relativePath)
    val cleanRel = decoded.replace('\\', '/').trimStart('/')
    if (cleanRel.equals("favicon.ico", ignoreCase = true)) {
        return emptyStatusResponse(404, "Not Found")
    }
    if (cleanRel.isBlank() || cleanRel.contains("..") || cleanRel.contains(":")) {
        return emptyStatusResponse(403, "Forbidden")
    }
    val target = File(extractRoot, cleanRel)
    val rootCanonical = extractRoot.canonicalPath + File.separator
    if (!target.canonicalPath.startsWith(rootCanonical) || !target.exists() || !target.isFile) {
        return emptyStatusResponse(404, "Not Found")
    }

    val mime = GameAssetRegistry.resolveMimeType(target.name)
    val ext = target.extension.lowercase(Locale.ROOT)
    val baseHeaders = mutableMapOf(
        "Content-Security-Policy" to PEYK_GAME_CSP_HEADER,
        "Cross-Origin-Resource-Policy" to "same-origin",
        "X-Content-Type-Options" to "nosniff"
    )

    if (ext == "html" || ext == "htm") {
        val rawHtml = runCatching { target.readText(Charsets.UTF_8) }.getOrNull()
            ?: return emptyStatusResponse(500, "Internal Error")
        val scriptTag = "<script>$PEYK_GAME_BOOTSTRAP_SCRIPT</script>"
        val headMatch = Regex("<head[^>]*>", RegexOption.IGNORE_CASE).find(rawHtml)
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
            baseHeaders,
            ByteArrayInputStream(injectedHtml.toByteArray(Charsets.UTF_8))
        )
    }

    val fileLen = target.length()
    if (!rangeHeader.isNullOrBlank() && GameAssetRegistry.isStreamable(target.name) && fileLen > 0L) {
        val match = Regex("bytes=(\\d*)-(\\d*)").find(rangeHeader.trim())
        if (match != null) {
            val startStr = match.groupValues[1]
            val endStr = match.groupValues[2]
            val start = startStr.toLongOrNull() ?: 0L
            val end = endStr.toLongOrNull()?.coerceAtMost(fileLen - 1L) ?: (fileLen - 1L)
            if (start in 0L..end && start < fileLen) {
                val contentLen = (end - start) + 1L
                baseHeaders["Accept-Ranges"] = "bytes"
                baseHeaders["Content-Range"] = "bytes $start-$end/$fileLen"
                baseHeaders["Content-Length"] = contentLen.toString()
                val raf = runCatching { RandomAccessFile(target, "r") }.getOrNull()
                    ?: return emptyStatusResponse(500, "Internal Error")
                raf.seek(start)
                val boundedStream = BoundedRandomAccessInputStream(raf, contentLen)
                return WebResourceResponse(mime, null, 206, "Partial Content", baseHeaders, boundedStream)
            }
        }
    }

    if (GameAssetRegistry.isStreamable(target.name)) {
        baseHeaders["Accept-Ranges"] = "bytes"
        baseHeaders["Content-Length"] = fileLen.toString()
    }
    val stream = runCatching { FileInputStream(target) }.getOrNull()
        ?: return emptyStatusResponse(500, "Internal Error")
    return WebResourceResponse(mime, null, 200, "OK", baseHeaders, stream)
}

private class BoundedRandomAccessInputStream(
    private val raf: RandomAccessFile,
    private var remaining: Long
) : FilterInputStream(ByteArrayInputStream(ByteArray(0))) {
    override fun read(): Int {
        if (remaining <= 0L) return -1
        val b = raf.read()
        if (b >= 0) remaining--
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (remaining <= 0L) return -1
        val toRead = minOf(len.toLong(), remaining).toInt()
        val n = raf.read(b, off, toRead)
        if (n > 0) remaining -= n
        return n
    }

    override fun close() {
        runCatching { raf.close() }
    }
}

internal fun emptyStatusResponse(code: Int, reason: String): WebResourceResponse =
    WebResourceResponse(
        "text/plain",
        "utf-8",
        code,
        reason,
        mapOf("Cross-Origin-Resource-Policy" to "same-origin"),
        ByteArrayInputStream(ByteArray(0))
    )

internal interface PeykARBridgeDelegate {
    fun getCapabilitiesJson(): String
    fun getTrackingStateJson(): String
    fun getMotionStateJson(): String
    fun getPoseSkeletonJson(): String
    fun getPlanesJson(): String
    fun getDepthSummaryJson(): String
    fun sampleDepthMeters(normX: Float, normY: Float): Float?
    fun getPointCloudJson(maxPoints: Int): String
    fun getSceneMeshJson(): String
    fun hitTest(normX: Float, normY: Float, onResult: (String) -> Unit)
    fun createAnchor(normX: Float, normY: Float, label: String, onResult: (String?) -> Unit)
    fun createAnchorAtPose(poseJson: String, label: String, onResult: (String?) -> Unit)
    fun moveAnchor(anchorId: String, poseJson: String, onResult: (Boolean) -> Unit)
    fun removeAnchor(anchorId: String): Boolean
    fun listAnchorsJson(): String
    fun alignSharedFrame(method: String, markerSizeCm: Float): String
    fun getSharedFrameStateJson(): String
    fun toSharedPoseJson(localPoseJson: String): String?
    fun toLocalPoseJson(sharedPoseJson: String): String?
    fun getAimStateJson(): String
    fun buildShotProofJson(weaponId: String): String
    fun requestCameraPermission(onResult: (Boolean) -> Unit)
    fun startTracking(optionsJson: String): Result<String>
    fun stopTracking()
    fun calibrate()
}

internal fun handleGameWebMessage(
    rawMessage: String,
    context: Context,
    scope: CoroutineScope,
    snapshotProvider: () -> ActiveGameSession,
    sessionManager: GameSessionManager,
    replyCallback: (String) -> Unit,
    arBridge: PeykARBridgeDelegate? = null
) {
    if (GameUtf8.exceedsLimit(rawMessage, GameEngineConstants.MAX_BRIDGE_MESSAGE_BYTES)) {
        sessionManager.appendConsoleLog("WARN", "Bridge", "پیام ارسالی از بازی بیش از سقف مجاز است و رد شد.")
        return
    }
    val msg = runCatching { JSONObject(rawMessage) }.getOrNull() ?: return
    val method = msg.optString("method")
    val reqId = msg.optString("id")
    val params = msg.optJSONObject("params") ?: JSONObject()
    val snap = snapshotProvider()

    fun sendOk(result: Any? = JSONObject()) {
        if (reqId.isBlank()) return
        val out = JSONObject().apply {
            put("type", "RPC_RESPONSE")
            put("id", reqId)
            put("ok", true)
            put("result", result ?: JSONObject.NULL)
        }
        replyCallback(out.toString())
    }

    fun sendErr(errorMsg: String) {
        if (reqId.isBlank()) return
        val out = JSONObject().apply {
            put("type", "RPC_RESPONSE")
            put("id", reqId)
            put("ok", false)
            put("error", errorMsg)
        }
        replyCallback(out.toString())
    }

    when (method) {
        "action.send" -> {
            val payload = params.optString("payloadJson", "{}")
            val reliable = params.optBoolean("reliable", true)
            sessionManager.sendAction(payload, reliable = reliable)
        }
        "state.broadcast" -> {
            val stateJson = params.optString("stateJson", "{}")
            val turnPeerId = params.optString("turnPeerId", "")
            sessionManager.broadcastState(turnPeerId, stateJson)
        }
        "state.patch" -> {
            val patchJson = params.optString("patchJson", "{}")
            val turnPeerId = params.optString("turnPeerId", "")
            sessionManager.sendStatePatch(turnPeerId, patchJson)
        }
        "state.private" -> {
            val targetPeerId = params.optString("targetPeerId", "")
            val stateJson = params.optString("stateJson", "{}")
            if (targetPeerId.isNotBlank()) {
                sessionManager.sendPrivateState(targetPeerId, stateJson)
            }
        }
        "game.finish" -> {
            val winnerPeerId = params.optString("winnerPeerId", "")
            val summaryText = params.optString("summaryText", "")
            val scoresJson = params.optString("scoresJson", "{}")
            val winnerName = snap.players.firstOrNull { it.peerId == winnerPeerId }?.name ?: winnerPeerId
            sessionManager.finishGame(winnerPeerId, winnerName, summaryText, scoresJson)
        }
        "game.ready" -> sessionManager.setLocalReady(params.optBoolean("ready", true))
        "game.rematch" -> sessionManager.requestRematch()
        "game.sync" -> sessionManager.requestSync()
        "haptics.trigger" -> GameHapticsHelper.trigger(context, params.optString("kind", "light"))
        "display.update" -> {
            val orientation = if (params.has("orientation") && !params.isNull("orientation")) params.optString("orientation") else null
            val keepScreenOn = if (params.has("keepScreenOn") && !params.isNull("keepScreenOn")) params.optBoolean("keepScreenOn") else null
            val fullscreen = if (params.has("fullscreen") && !params.isNull("fullscreen")) params.optBoolean("fullscreen") else null
            sessionManager.updateDisplayPreference(orientation, keepScreenOn, fullscreen)
        }
        "telemetry.update" -> {
            sessionManager.updateRendererTelemetry(
                fps = params.optInt("fps", 0),
                backend = params.optString("backend", ""),
                contextLost = params.optBoolean("contextLost", false)
            )
        }
        "console.log" -> {
            sessionManager.appendConsoleLog(
                level = params.optString("level", "LOG"),
                source = params.optString("source", "JS"),
                message = params.optString("message", "")
            )
        }
        "storage.get" -> {
            val key = params.optString("key")
            scope.launch {
                val value = sessionManager.storageRepository.get(snap.gameId, key)
                sendOk(if (value == null) JSONObject.NULL else value)
            }
        }
        "storage.set" -> {
            val key = params.optString("key")
            val valueJson = params.optString("valueJson", "null")
            scope.launch {
                sessionManager.storageRepository.set(snap.gameId, key, valueJson)
                    .onSuccess { sendOk(true) }
                    .onFailure { sendErr(it.message ?: "خطا در ذخیره‌سازی") }
            }
        }
        "storage.remove" -> {
            val key = params.optString("key")
            scope.launch {
                sessionManager.storageRepository.remove(snap.gameId, key)
                sendOk(true)
            }
        }
        "storage.keys" -> {
            scope.launch {
                val keys = sessionManager.storageRepository.listKeys(snap.gameId)
                sendOk(JSONArray(keys))
            }
        }
        "storage.clear" -> {
            scope.launch {
                sessionManager.storageRepository.clear(snap.gameId)
                sendOk(true)
            }
        }
        "stats.get" -> {
            scope.launch {
                val st = sessionManager.getGameStats(snap.gameId)
                sendOk(
                    JSONObject().apply {
                        put("playedCount", st.playedCount)
                        put("winCount", st.winCount)
                        put("lossCount", st.lossCount)
                        put("drawCount", st.drawCount)
                        put("bestScore", st.bestScore)
                        put("lastPlayedAt", st.lastPlayedAt)
                        put("lastWinnerName", st.lastWinnerName)
                    }
                )
            }
        }
        "ar.getCapabilities" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else sendOk(runCatching { JSONObject(bridge.getCapabilitiesJson()) }.getOrDefault(JSONObject()))
        }
        "ar.requestCamera" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else bridge.requestCameraPermission { granted ->
                sendOk(JSONObject().put("granted", granted))
            }
        }
        "ar.startTracking" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else {
                val optsJson = params.optString("optionsJson", "{}")
                bridge.startTracking(optsJson)
                    .onSuccess { stateJson -> sendOk(runCatching { JSONObject(stateJson) }.getOrDefault(JSONObject())) }
                    .onFailure { err -> sendErr(err.message ?: "دسترسی AR رد شد") }
            }
        }
        "ar.stopTracking" -> {
            arBridge?.stopTracking()
            sendOk(true)
        }
        "ar.getTrackingState" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else sendOk(runCatching { JSONObject(bridge.getTrackingStateJson()) }.getOrDefault(JSONObject()))
        }
        "ar.getMotionState" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else sendOk(runCatching { JSONObject(bridge.getMotionStateJson()) }.getOrDefault(JSONObject()))
        }
        "ar.calibrate" -> {
            arBridge?.calibrate()
            sendOk(true)
        }
        "ar.getPoseSkeleton" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else {
                val raw = bridge.getPoseSkeletonJson()
                sendOk(if (raw == "null") JSONObject.NULL else runCatching { JSONObject(raw) }.getOrDefault(JSONObject.NULL))
            }
        }
        "ar.getPlanes" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else sendOk(runCatching { JSONArray(bridge.getPlanesJson()) }.getOrDefault(JSONArray()))
        }
        "ar.getDepthSummary" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else sendOk(runCatching { JSONObject(bridge.getDepthSummaryJson()) }.getOrDefault(JSONObject()))
        }
        "ar.sampleDepth" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else {
                val x = params.optDouble("x", 0.5).toFloat()
                val y = params.optDouble("y", 0.5).toFloat()
                val d = bridge.sampleDepthMeters(x, y)
                sendOk(if (d == null) JSONObject.NULL else JSONObject().put("depthM", d.toDouble()))
            }
        }
        "ar.getPointCloud" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else {
                val maxPts = params.optInt("maxPoints", 256).coerceIn(1, 1024)
                sendOk(runCatching { JSONArray(bridge.getPointCloudJson(maxPts)) }.getOrDefault(JSONArray()))
            }
        }
        "ar.getSceneMesh" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else {
                val raw = bridge.getSceneMeshJson()
                sendOk(if (raw == "null") JSONObject.NULL else runCatching { JSONObject(raw) }.getOrDefault(JSONObject.NULL))
            }
        }
        "ar.hitTest" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else {
                val x = params.optDouble("x", 0.5).toFloat()
                val y = params.optDouble("y", 0.5).toFloat()
                bridge.hitTest(x, y) { hitsJson ->
                    sendOk(runCatching { JSONArray(hitsJson) }.getOrDefault(JSONArray()))
                }
            }
        }
        "ar.createAnchor" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else {
                val x = params.optDouble("x", 0.5).toFloat()
                val y = params.optDouble("y", 0.5).toFloat()
                val label = params.optString("label", "anchor")
                bridge.createAnchor(x, y, label) { ancJson ->
                    if (ancJson == null) sendOk(JSONObject.NULL)
                    else sendOk(runCatching { JSONObject(ancJson) }.getOrDefault(JSONObject.NULL))
                }
            }
        }
        "ar.createAnchorAtPose" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else {
                val poseJson = params.optString("poseJson", "{}")
                val label = params.optString("label", "anchor")
                bridge.createAnchorAtPose(poseJson, label) { ancJson ->
                    if (ancJson == null) sendOk(JSONObject.NULL)
                    else sendOk(runCatching { JSONObject(ancJson) }.getOrDefault(JSONObject.NULL))
                }
            }
        }
        "ar.moveAnchor" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else {
                val anchorId = params.optString("id", "")
                val poseJson = params.optString("poseJson", "{}")
                bridge.moveAnchor(anchorId, poseJson) { ok -> sendOk(ok) }
            }
        }
        "ar.removeAnchor" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else sendOk(bridge.removeAnchor(params.optString("id", "")))
        }
        "ar.listAnchors" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else sendOk(runCatching { JSONArray(bridge.listAnchorsJson()) }.getOrDefault(JSONArray()))
        }
        "ar.alignSharedFrame" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else {
                val method = params.optString("method", "arcore_plane_manual")
                val sizeCm = params.optDouble("markerSizeCm", 16.0).toFloat()
                sendOk(runCatching { JSONObject(bridge.alignSharedFrame(method, sizeCm)) }.getOrDefault(JSONObject()))
            }
        }
        "ar.getSharedFrameState" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else sendOk(runCatching { JSONObject(bridge.getSharedFrameStateJson()) }.getOrDefault(JSONObject()))
        }
        "ar.toSharedPose" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else {
                val res = bridge.toSharedPoseJson(params.optString("poseJson", "{}"))
                sendOk(if (res == null) JSONObject.NULL else runCatching { JSONObject(res) }.getOrDefault(JSONObject.NULL))
            }
        }
        "ar.toLocalPose" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else {
                val res = bridge.toLocalPoseJson(params.optString("poseJson", "{}"))
                sendOk(if (res == null) JSONObject.NULL else runCatching { JSONObject(res) }.getOrDefault(JSONObject.NULL))
            }
        }
        "ar.getAimState" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else sendOk(runCatching { JSONObject(bridge.getAimStateJson()) }.getOrDefault(JSONObject()))
        }
        "ar.buildShotProof" -> {
            val bridge = arBridge
            if (bridge == null) sendErr("AR Runtime در دسترس نیست")
            else {
                val weaponId = params.optString("weaponId", "pulse")
                sendOk(runCatching { JSONObject(bridge.buildShotProofJson(weaponId)) }.getOrDefault(JSONObject()))
            }
        }
    }
}

internal const val PEYK_GAME_BOOTSTRAP_SCRIPT = """(function(){
if(window.__peykGameV2Ready)return;
window.__peykGameV2Ready=true;
var listeners=[];
var pendingRpc={};
var rpcSeq=0;
var cachedCtx={players:[],rttMs:-1,renderer:'canvas2d',orientation:'any'};
function post(method,params,id){
  try{
    if(window.PeykGamePort&&window.PeykGamePort.postMessage){
      window.PeykGamePort.postMessage(JSON.stringify({id:id||'',method:method,params:params||{}}));
    }
  }catch(e){}
}
function callRpc(method,params){
  return new Promise(function(resolve,reject){
    var id='gr_'+(++rpcSeq);
    pendingRpc[id]={resolve:resolve,reject:reject};
    post(method,params,id);
    setTimeout(function(){
      if(pendingRpc[id]){
        var p=pendingRpc[id];delete pendingRpc[id];
        p.reject(new Error('timeout'));
      }
    },8000);
  });
}
window.__peykDispatch=function(raw){
  try{
    var ev=typeof raw==='string'?JSON.parse(raw):raw;
    if(!ev)return;
    if(ev.type==='RPC_RESPONSE'){
      var entry=pendingRpc[ev.id];
      if(entry){
        delete pendingRpc[ev.id];
        if(ev.ok)entry.resolve(ev.result);
        else entry.reject(new Error(ev.error||'Bridge error'));
      }
      return;
    }
    if(ev.type==='INIT'&&ev.context){
      cachedCtx=ev.context;
    }else if(ev.type==='CONTEXT_UPDATE'&&ev.context){
      cachedCtx=ev.context;
      return;
    }else if(ev.type==='PING_UPDATE'){
      cachedCtx.rttMs=ev.rttMs;
    }else if(ev.type==='PLAYER_JOINED'&&ev.player){
      var exists=cachedCtx.players&&cachedCtx.players.some(function(p){return p.peerId===ev.player.peerId;});
      if(!exists){cachedCtx.players=(cachedCtx.players||[]).concat([ev.player]);}
    }else if(ev.type==='PLAYER_LEFT'&&ev.peerId){
      cachedCtx.players=(cachedCtx.players||[]).filter(function(p){return p.peerId!==ev.peerId;});
    }else if(ev.type==='PLAYER_RECONNECTED'&&ev.peerId){
      cachedCtx.players=(cachedCtx.players||[]).map(function(p){return p.peerId===ev.peerId?Object.assign({},p,{isDisconnected:false}):p;});
    }else if(ev.type==='PLAYER_DISCONNECTED'&&ev.peerId){
      cachedCtx.players=(cachedCtx.players||[]).map(function(p){return p.peerId===ev.peerId?Object.assign({},p,{isDisconnected:true}):p;});
    }
    listeners.slice().forEach(function(cb){try{cb(ev);}catch(err){post('console.log',{level:'ERROR',source:'Listener',message:String(err&&err.message||err)});}});
  }catch(e){}
};
window.PeykGame={
  getApiVersion:function(){return 2;},
  getContext:function(){return cachedCtx;},
  sendAction:function(p){post('action.send',{payloadJson:JSON.stringify(p||{}),reliable:true});},
  sendActionReliable:function(p){post('action.send',{payloadJson:JSON.stringify(p||{}),reliable:true});},
  sendActionFast:function(p){post('action.send',{payloadJson:JSON.stringify(p||{}),reliable:false});},
  broadcastState:function(s,t){post('state.broadcast',{stateJson:JSON.stringify(s||{}),turnPeerId:t||''});},
  sendStatePatch:function(patch,t){post('state.patch',{patchJson:JSON.stringify(patch||{}),turnPeerId:t||''});},
  sendPrivateState:function(targetPeerId,s){post('state.private',{targetPeerId:targetPeerId||'',stateJson:JSON.stringify(s||{})});},
  finishGame:function(w,m,sc){post('game.finish',{winnerPeerId:w||'',summaryText:m||'',scoresJson:JSON.stringify(sc||{})});},
  setReady:function(r){post('game.ready',{ready:!!r});},
  requestRematch:function(){post('game.rematch',{});},
  requestSync:function(){post('game.sync',{});},
  log:function(level,msg){post('console.log',{level:level||'LOG',source:'Game',message:String(msg||'')});},
  onEvent:function(cb){if(typeof cb==='function')listeners.push(cb);},
  storage:{
    get:function(k){return callRpc('storage.get',{key:String(k||'')}).then(function(v){if(v===null||v===undefined)return null;try{return JSON.parse(v);}catch(e){return v;}});},
    set:function(k,v){return callRpc('storage.set',{key:String(k||''),valueJson:JSON.stringify(v===undefined?null:v)});},
    remove:function(k){return callRpc('storage.remove',{key:String(k||'')});},
    keys:function(){return callRpc('storage.keys',{});},
    clear:function(){return callRpc('storage.clear',{});}
  },
  stats:{
    get:function(){return callRpc('stats.get',{});}
  },
  haptics:{
    impact:function(kind){post('haptics.trigger',{kind:kind||'light'});},
    success:function(){post('haptics.trigger',{kind:'success'});},
    error:function(){post('haptics.trigger',{kind:'error'});},
    tick:function(){post('haptics.trigger',{kind:'tick'});}
  },
  display:{
    setKeepScreenOn:function(v){post('display.update',{keepScreenOn:!!v});},
    setOrientation:function(o){post('display.update',{orientation:String(o||'any')});},
    setFullscreen:function(v){post('display.update',{fullscreen:!!v});}
  },
  ar:{
    getCapabilities:function(){return callRpc('ar.getCapabilities',{});},
    requestCamera:function(){return callRpc('ar.requestCamera',{});},
    startTracking:function(opts){return callRpc('ar.startTracking',{optionsJson:JSON.stringify(opts||{})});},
    stopTracking:function(){return callRpc('ar.stopTracking',{});},
    getTrackingState:function(){return callRpc('ar.getTrackingState',{});},
    getMotionState:function(){return callRpc('ar.getMotionState',{});},
    getPoseSkeleton:function(){return callRpc('ar.getPoseSkeleton',{});},
    getPlanes:function(){return callRpc('ar.getPlanes',{});},
    getDepthSummary:function(){return callRpc('ar.getDepthSummary',{});},
    sampleDepth:function(x,y){return callRpc('ar.sampleDepth',{x:x,y:y});},
    getPointCloud:function(maxPoints){return callRpc('ar.getPointCloud',{maxPoints:maxPoints||256});},
    getSceneMesh:function(){return callRpc('ar.getSceneMesh',{});},
    hitTest:function(x,y){return callRpc('ar.hitTest',{x:x,y:y});},
    createAnchor:function(x,y,label){return callRpc('ar.createAnchor',{x:x,y:y,label:label||'anchor'});},
    createAnchorAtPose:function(pose,label){return callRpc('ar.createAnchorAtPose',{poseJson:JSON.stringify(pose||{}),label:label||'anchor'});},
    moveAnchor:function(id,pose){return callRpc('ar.moveAnchor',{id:String(id||''),poseJson:JSON.stringify(pose||{})});},
    removeAnchor:function(id){return callRpc('ar.removeAnchor',{id:String(id||'')});},
    listAnchors:function(){return callRpc('ar.listAnchors',{});},
    alignSharedFrame:function(method,markerSizeCm){return callRpc('ar.alignSharedFrame',{method:method||'arcore_plane_manual',markerSizeCm:markerSizeCm||16});},
    getSharedFrameState:function(){return callRpc('ar.getSharedFrameState',{});},
    toSharedPose:function(pose){return callRpc('ar.toSharedPose',{poseJson:JSON.stringify(pose||{})});},
    toLocalPose:function(pose){return callRpc('ar.toLocalPose',{poseJson:JSON.stringify(pose||{})});},
    getAimState:function(){return callRpc('ar.getAimState',{});},
    buildShotProof:function(weaponId){return callRpc('ar.buildShotProof',{weaponId:weaponId||'pulse'});},
    calibrate:function(){post('ar.calibrate',{});},
    onTrackingUpdate:function(cb){if(typeof cb==='function')listeners.push(function(ev){if(ev&&ev.type==='AR_TRACKING_UPDATE')cb(ev.state);});},
    onTargetDetected:function(cb){if(typeof cb==='function')listeners.push(function(ev){if(ev&&ev.type==='AR_TARGET_DETECTED')cb(ev.state);});},
    onTargetLost:function(cb){if(typeof cb==='function')listeners.push(function(ev){if(ev&&ev.type==='AR_TARGET_LOST')cb(ev.state);});},
    onPoseUpdate:function(cb){if(typeof cb==='function')listeners.push(function(ev){if(ev&&ev.type==='AR_POSE_UPDATE')cb(ev.skeleton);});},
    onPlanesUpdate:function(cb){if(typeof cb==='function')listeners.push(function(ev){if(ev&&ev.type==='AR_PLANES_UPDATE')cb(ev.planes);});},
    onDepthUpdate:function(cb){if(typeof cb==='function')listeners.push(function(ev){if(ev&&ev.type==='AR_DEPTH_UPDATE')cb(ev.depth);});},
    onSharedFrameUpdate:function(cb){if(typeof cb==='function')listeners.push(function(ev){if(ev&&ev.type==='AR_SHARED_FRAME_UPDATE')cb(ev.sharedFrame);});},
    onAnchorsUpdate:function(cb){if(typeof cb==='function')listeners.push(function(ev){if(ev&&ev.type==='AR_ANCHORS_UPDATE')cb(ev.anchors);});}
  }
};
window.addEventListener('error',function(e){
  post('console.log',{level:'ERROR',source:'Window',message:(e&&e.message||'Error')+(e&&e.lineno?' @L'+e.lineno:'')});
});
window.addEventListener('unhandledrejection',function(e){
  var r=e&&e.reason;
  post('console.log',{level:'ERROR',source:'Promise',message:String(r&&r.message||r||'Unhandled rejection')});
});
var frames=0,lastTick=performance.now(),backend='',ctxLost=false;
function detectBackend(){
  if(backend)return backend;
  var c=document.querySelector('canvas');
  if(!c)return 'DOM';
  try{
    var gl2=c.getContext('webgl2');if(gl2){backend='WebGL2';return backend;}
  }catch(e){}
  try{
    var gl=c.getContext('webgl');if(gl){backend='WebGL1';return backend;}
  }catch(e){}
  backend='Canvas2D';return backend;
}
document.addEventListener('webglcontextlost',function(){ctxLost=true;post('console.log',{level:'ERROR',source:'WebGL',message:'WebGL context lost!'});},true);
document.addEventListener('webglcontextrestored',function(){ctxLost=false;post('console.log',{level:'SYS',source:'WebGL',message:'WebGL context restored'});},true);
function tickFps(){
  frames++;
  var now=performance.now();
  if(now-lastTick>=1000){
    var fps=Math.round((frames*1000)/(now-lastTick));
    frames=0;lastTick=now;
    post('telemetry.update',{fps:fps,backend:detectBackend(),contextLost:ctxLost});
  }
  requestAnimationFrame(tickFps);
}
requestAnimationFrame(tickFps);
})();"""
