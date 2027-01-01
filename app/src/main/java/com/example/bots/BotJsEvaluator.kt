package com.example.bots

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream

const val BOT_MAX_ACTIONS_PER_EVENT = 8
const val BOT_MAX_STORAGE_BYTES = 64 * 1024
const val BOT_MAX_MESSAGE_LENGTH = 2000
const val BOT_EXECUTION_TIMEOUT_MS = 2500L

sealed interface BotAction {
    data class SendMessage(
        val text: String,
        val replyToMessageId: String? = null,
        val isSilent: Boolean = false
    ) : BotAction

    data class SendPoll(
        val question: String,
        val options: List<String>,
        val allowMultiple: Boolean = false
    ) : BotAction

    data class DeleteMessage(val messageId: String) : BotAction
    data class PinMessage(val messageId: String, val pinned: Boolean) : BotAction
    data class MuteMember(val memberId: String, val muted: Boolean) : BotAction
}

data class BotExecutionResult(
    val actions: List<BotAction> = emptyList(),
    val updatedStorageJson: String = "{}",
    val error: String? = null,
    val logs: List<String> = emptyList()
)

interface BotJsEvaluator {
    suspend fun evaluate(
        botScript: String,
        eventJson: String,
        storageJson: String,
        grantedPermissions: Set<BotPermission>,
        botId: String = "default"
    ): BotExecutionResult

    fun destroy() {}
}

/**
 * Parses the strict JSON output produced by the sandboxed JS runner.
 */
internal object BotResultParser {
    fun parse(rawJson: String, fallbackStorageJson: String): BotExecutionResult {
        val root = runCatching { JSONObject(rawJson) }.getOrElse {
            return BotExecutionResult(
                updatedStorageJson = fallbackStorageJson,
                error = "خروجی ربات قابل خواندن نبود."
            )
        }
        val error = root.optString("error", "").takeIf { it.isNotBlank() && it != "null" }
        val rawStorage = root.optString("storage", fallbackStorageJson)
            .ifBlank { fallbackStorageJson }
        val storageBytes = rawStorage.toByteArray(Charsets.UTF_8).size
        val storageIsValidObject = runCatching { JSONObject(rawStorage) }.isSuccess
        // Transactional safety: discard partial storage mutations if the bot threw an error.
        val safeStorage = if (error == null && storageBytes <= BOT_MAX_STORAGE_BYTES && storageIsValidObject) {
            rawStorage
        } else {
            fallbackStorageJson
        }

        val logsList = mutableListOf<String>()
        root.optJSONArray("logs")?.let { arr ->
            for (i in 0 until minOf(arr.length(), 10)) {
                logsList.add(arr.optString(i).take(240))
            }
        }

        val actionsList = mutableListOf<BotAction>()
        val actionsArr = root.optJSONArray("actions") ?: JSONArray()
        for (i in 0 until minOf(actionsArr.length(), BOT_MAX_ACTIONS_PER_EVENT)) {
            val item = actionsArr.optJSONObject(i) ?: continue
            when (item.optString("type")) {
                "SEND_MESSAGE" -> {
                    val text = item.optString("text", "").trim().take(BOT_MAX_MESSAGE_LENGTH)
                    if (text.isNotEmpty()) {
                        val replyTo = item.optString("replyToMessageId", "").takeIf { it.isNotBlank() && it != "null" }
                        actionsList.add(
                            BotAction.SendMessage(
                                text = text,
                                replyToMessageId = replyTo,
                                isSilent = item.optBoolean("isSilent", false)
                            )
                        )
                    }
                }
                "SEND_POLL" -> {
                    val question = item.optString("question", "").trim().take(240)
                    val optArr = item.optJSONArray("options") ?: JSONArray()
                    val options = optionsListSafe(optArr)
                    if (question.isNotEmpty() && options.size >= 2) {
                        actionsList.add(
                            BotAction.SendPoll(
                                question = question,
                                options = options,
                                allowMultiple = item.optBoolean("allowMultiple", false)
                            )
                        )
                    }
                }
                "DELETE_MESSAGE" -> {
                    val msgId = item.optString("messageId", "").trim()
                    if (msgId.isNotEmpty()) {
                        actionsList.add(BotAction.DeleteMessage(msgId))
                    }
                }
                "PIN_MESSAGE" -> {
                    val msgId = item.optString("messageId", "").trim()
                    if (msgId.isNotEmpty()) {
                        actionsList.add(BotAction.PinMessage(msgId, item.optBoolean("pinned", true)))
                    }
                }
                "MUTE_MEMBER" -> {
                    val memberId = item.optString("memberId", "").trim()
                    if (memberId.isNotEmpty()) {
                        actionsList.add(BotAction.MuteMember(memberId, item.optBoolean("muted", true)))
                    }
                }
            }
        }

        val finalError = error ?: when {
            storageBytes > BOT_MAX_STORAGE_BYTES ->
                "حجم حافظه ربات از سقف ۶۴ کیلوبایت عبور کرد و ذخیره نشد."
            !storageIsValidObject ->
                "ساختار حافظه ربات نامعتبر بود و ذخیره نشد."
            else -> null
        }

        return BotExecutionResult(
            actions = actionsList,
            updatedStorageJson = safeStorage,
            error = finalError,
            logs = logsList
        )
    }

    private fun optionsListSafe(optArr: JSONArray): List<String> {
        val seen = LinkedHashSet<String>()
        for (j in 0 until minOf(optArr.length(), 10)) {
            val o = optArr.optString(j, "").trim().take(120)
            if (o.isNotEmpty()) seen.add(o)
            if (seen.size >= 10) break
        }
        return seen.toList()
    }
}

/**
 * Zero-network, zero-JavascriptInterface headless WebView sandbox for running custom `.peykbot`
 * JavaScript safely in compliance with Google Play Developer Policies.
 */
@SuppressLint("SetJavaScriptEnabled")
class HeadlessWebViewBotEvaluator(
    context: Context
) : BotJsEvaluator {
    private val appContext = context.applicationContext
    private val evalMutex = Mutex()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var webView: WebView? = null
    private var readyDeferred: CompletableDeferred<Boolean>? = null
    private var sandboxGeneration: Long = 0L
    private var lastLoadedBotId: String? = null
    private var forceReloadNext: Boolean = false
    private val idleTeardownRunnable = Runnable {
        if (evalMutex.tryLock()) {
            try {
                sandboxGeneration++
                destroyWebViewOnMain()
            } finally {
                evalMutex.unlock()
            }
        } else {
            scheduleIdleTeardown()
        }
    }

    private fun scheduleIdleTeardown() {
        mainHandler.removeCallbacks(idleTeardownRunnable)
        mainHandler.postDelayed(idleTeardownRunnable, IDLE_SHUTDOWN_MS)
    }

    override suspend fun evaluate(
        botScript: String,
        eventJson: String,
        storageJson: String,
        grantedPermissions: Set<BotPermission>,
        botId: String
    ): BotExecutionResult = evalMutex.withLock {
        val needsFreshRealm = forceReloadNext || (lastLoadedBotId != null && lastLoadedBotId != botId)
        val ready = ensureSandboxLoaded(forceReload = needsFreshRealm)
        if (!ready) {
            return@withLock BotExecutionResult(
                updatedStorageJson = storageJson,
                error = "موتور اجرای ایزوله ربات آماده نشد."
            )
        }
        forceReloadNext = false
        lastLoadedBotId = botId
        val permsJson = JSONArray(grantedPermissions.map { it.id }).toString()
        val invocation = "window.__peykRunBot(" +
            "${JSONObject.quote(botScript)}," +
            "${JSONObject.quote(eventJson)}," +
            "${JSONObject.quote(storageJson)}," +
            "${JSONObject.quote(permsJson)}" +
            ");"

        val result = withTimeoutOrNull(BOT_EXECUTION_TIMEOUT_MS) {
            evaluateJsString(invocation)
        } ?: run {
            Log.w(TAG, "Bot execution timed out; recycling sandbox WebView")
            forceReloadNext = true
            destroyInternal()
            return@withLock BotExecutionResult(
                updatedStorageJson = storageJson,
                error = "زمان اجرای ربات از حد مجاز (۲.۵ ثانیه) بیشتر شد."
            )
        }

        val unquoted = unquoteJsEvalResult(result)
            ?: return@withLock BotExecutionResult(
                updatedStorageJson = storageJson,
                error = "خروجی اجرای اسکریپت ربات خالی بود."
            )
        mainHandler.removeCallbacks(idleTeardownRunnable)
        val parsed = BotResultParser.parse(unquoted, storageJson)
        if (parsed.error != null) {
            // Reset JS realm after any script error to prevent half-mutated globals.
            forceReloadNext = true
        }
        scheduleIdleTeardown()
        parsed
    }

    private suspend fun ensureSandboxLoaded(forceReload: Boolean = false): Boolean {
        val currentDeferred = readyDeferred
        if (!forceReload && webView != null && currentDeferred != null && currentDeferred.isCompleted) {
            if (currentDeferred.await()) return true
        }
        val myGen = ++sandboxGeneration
        val deferred = CompletableDeferred<Boolean>()
        readyDeferred = deferred
        withContext(Dispatchers.Main) {
            if (myGen != sandboxGeneration) {
                if (!deferred.isCompleted) deferred.complete(false)
                return@withContext
            }
            runCatching {
                destroyWebViewOnMain()
                val wv = WebView(appContext).apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        // Avoid RENDERER_PRIORITY_WAIVED which triggers immediate LMKD SIGKILL (code -1);
                        // idle teardown cleanly destroys the headless WebView when unused instead.
                        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, false)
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
                        loadsImagesAutomatically = false
                        cacheMode = WebSettings.LOAD_NO_CACHE
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            safeBrowsingEnabled = false
                        }
                    }
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean = true

                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse {
                            val uri = request?.url
                            if (uri?.scheme == "https" && uri.host == SANDBOX_HOST && uri.path == "/runner.html") {
                                return WebResourceResponse(
                                    "text/html",
                                    "utf-8",
                                    200,
                                    "OK",
                                    mapOf(
                                        "Content-Security-Policy" to "default-src 'none'; script-src 'unsafe-inline' 'unsafe-eval'; connect-src 'none'; frame-src 'none'; child-src 'none'; img-src 'none'; media-src 'none'; font-src 'none'; style-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none';"
                                    ),
                                    ByteArrayInputStream(SANDBOX_RUNNER_HTML.toByteArray(Charsets.UTF_8))
                                )
                            }
                            return WebResourceResponse(
                                "text/plain",
                                "utf-8",
                                403,
                                "Forbidden",
                                emptyMap(),
                                ByteArrayInputStream(ByteArray(0))
                            )
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            if (myGen == sandboxGeneration && !deferred.isCompleted && url == SANDBOX_RUNNER_URL) {
                                deferred.complete(true)
                            }
                        }

                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: RenderProcessGoneDetail?
                        ): Boolean {
                            Log.w(TAG, "Bot sandbox renderer terminated; will recreate lazily")
                            mainHandler.removeCallbacks(idleTeardownRunnable)
                            if (webView === view) {
                                webView = null
                                readyDeferred = null
                                lastLoadedBotId = null
                            }
                            if (!deferred.isCompleted) deferred.complete(false)
                            mainHandler.post {
                                runCatching {
                                    view?.webChromeClient = null
                                    view?.webViewClient = WebViewClient()
                                    (view?.parent as? ViewGroup)?.removeView(view)
                                    view?.removeAllViews()
                                    view?.destroy()
                                }
                            }
                            return true
                        }
                    }
                    loadUrl(SANDBOX_RUNNER_URL)
                }
                if (myGen == sandboxGeneration) {
                    webView = wv
                } else {
                    runCatching { wv.destroy() }
                    if (!deferred.isCompleted) deferred.complete(false)
                }
            }.onFailure { err ->
                Log.e(TAG, "Failed to initialize headless bot WebView", err)
                if (!deferred.isCompleted) deferred.complete(false)
            }
        }
        return withTimeoutOrNull(4000L) { deferred.await() } ?: false
    }

    private suspend fun evaluateJsString(js: String): String? {
        val deferred = CompletableDeferred<String?>()
        withContext(Dispatchers.Main) {
            val wv = webView
            if (wv == null) {
                deferred.complete(null)
            } else {
                runCatching {
                    wv.evaluateJavascript(js) { res ->
                        if (!deferred.isCompleted) deferred.complete(res)
                    }
                }.onFailure {
                    if (!deferred.isCompleted) deferred.complete(null)
                }
            }
        }
        return deferred.await()
    }

    private fun unquoteJsEvalResult(raw: String?): String? {
        if (raw.isNullOrBlank() || raw == "null") return null
        return runCatching {
            JSONArray("[$raw]").optString(0, null)
        }.getOrNull() ?: raw
    }

    override fun destroy() {
        destroyInternal()
    }

    private fun destroyInternal() {
        sandboxGeneration++
        readyDeferred = null
        lastLoadedBotId = null
        if (Looper.myLooper() == Looper.getMainLooper()) {
            destroyWebViewOnMain()
        } else {
            mainHandler.post { destroyWebViewOnMain() }
        }
    }

    private fun destroyWebViewOnMain() {
        mainHandler.removeCallbacks(idleTeardownRunnable)
        val wv = webView ?: return
        webView = null
        readyDeferred = null
        lastLoadedBotId = null
        runCatching {
            wv.stopLoading()
            wv.loadUrl("about:blank")
            wv.onPause()
            wv.webChromeClient = null
            wv.webViewClient = WebViewClient()
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.removeAllViews()
        }
        mainHandler.post {
            runCatching { wv.destroy() }
        }
    }

    companion object {
        private const val TAG = "PeykBotSandbox"
        private const val IDLE_SHUTDOWN_MS = 30_000L
        private const val SANDBOX_HOST = "peykbot.local"
        private const val SANDBOX_RUNNER_URL = "https://$SANDBOX_HOST/runner.html"

        private val SANDBOX_RUNNER_HTML = """
            <!DOCTYPE html>
            <html><head><meta charset="utf-8"><script>
            (function() {
              "use strict";
              var nativeJsonParse = JSON.parse;
              var nativeJsonStringify = JSON.stringify;
              var nativeHasOwn = Object.prototype.hasOwnProperty;
              var nativeObjectKeys = Object.keys;
              var nativeFreeze = Object.freeze;
              var nativeIsArray = Array.isArray;
              var nativeCreate = Object.create;
              var nativeFunction = Function;

              function isSafeKey(k) {
                return !!k && k !== "__proto__" && k !== "constructor" && k !== "prototype";
              }
              function normalizeStorageKey(raw) {
                return String(raw == null ? "" : raw).trim().slice(0, 80);
              }

              function runBot(source, eventJson, storageJson, permsJson) {
                var actions = [];
                var logs = [];
                var errorMsg = null;
                var MAX_ACTIONS = $BOT_MAX_ACTIONS_PER_EVENT;
                var perms = nativeCreate(null);
                var storage = nativeCreate(null);
                var event = {};
                if (typeof source !== "string") {
                  return nativeJsonStringify({
                    actions: [],
                    storage: storageJson || "{}",
                    error: "کد ربات نامعتبر است.",
                    logs: []
                  });
                }
                try {
                  var permArr = nativeJsonParse(permsJson || "[]");
                  if (nativeIsArray(permArr)) {
                    for (var i = 0; i < permArr.length; i++) perms[String(permArr[i]).trim().toUpperCase()] = true;
                  }
                } catch (e) {}
                try {
                  var parsedStorage = nativeJsonParse(storageJson || "{}");
                  if (parsedStorage && typeof parsedStorage === "object" && !nativeIsArray(parsedStorage)) {
                    var sKeys = nativeObjectKeys(parsedStorage);
                    for (var sk = 0; sk < sKeys.length; sk++) {
                      var sKey = normalizeStorageKey(sKeys[sk]);
                      if (isSafeKey(sKey)) storage[sKey] = parsedStorage[sKeys[sk]];
                    }
                  }
                } catch (e) { storage = nativeCreate(null); }
                try { event = nativeJsonParse(eventJson || "{}") || {}; } catch (e) { event = {}; }

                function hasPerm(p) { return !!perms[String(p || "").trim().toUpperCase()]; }
                function pushAction(obj) {
                  if (actions.length >= MAX_ACTIONS) return false;
                  actions.push(obj);
                  return true;
                }

                var api = nativeFreeze({
                  hasPermission: hasPerm,
                  log: function(msg) {
                    if (logs.length < 10) logs.push(String(msg == null ? "" : msg).slice(0, 240));
                  },
                  reply: function(text) {
                    if (!hasPerm("SEND_MESSAGE")) return false;
                    var cleanText = String(text == null ? "" : text).trim();
                    if (!cleanText) return false;
                    return pushAction({
                      type: "SEND_MESSAGE",
                      text: cleanText,
                      replyToMessageId: event.messageId || ""
                    });
                  },
                  sendMessage: function(text, opts) {
                    if (!hasPerm("SEND_MESSAGE")) return false;
                    var cleanText = String(text == null ? "" : text).trim();
                    if (!cleanText) return false;
                    var o = opts && typeof opts === "object" ? opts : {};
                    return pushAction({
                      type: "SEND_MESSAGE",
                      text: cleanText,
                      replyToMessageId: typeof o.replyToMessageId === "string" ? o.replyToMessageId.trim() : "",
                      isSilent: !!o.isSilent
                    });
                  },
                  sendPoll: function(question, options, allowMultiple) {
                    if (!hasPerm("SEND_POLL")) return false;
                    var cleanQuestion = String(question == null ? "" : question).trim();
                    if (!cleanQuestion || !nativeIsArray(options)) return false;
                    var cleanOpts = [];
                    var seenOpt = nativeCreate(null);
                    for (var oi = 0; oi < options.length && cleanOpts.length < 10; oi++) {
                      var ov = String(options[oi] == null ? "" : options[oi]).trim().slice(0, 120);
                      if (ov && !seenOpt[ov]) {
                        seenOpt[ov] = true;
                        cleanOpts.push(ov);
                      }
                    }
                    if (cleanOpts.length < 2) return false;
                    return pushAction({
                      type: "SEND_POLL",
                      question: cleanQuestion,
                      options: cleanOpts,
                      allowMultiple: !!allowMultiple
                    });
                  },
                  deleteMessage: function(messageId) {
                    if (!hasPerm("DELETE_MESSAGE")) return false;
                    var targetId = String(messageId || event.messageId || "").trim();
                    if (!targetId) return false;
                    return pushAction({ type: "DELETE_MESSAGE", messageId: targetId });
                  },
                  pinMessage: function(messageId, pinned) {
                    if (!hasPerm("PIN_MESSAGE")) return false;
                    var targetId = String(messageId || event.messageId || "").trim();
                    if (!targetId) return false;
                    return pushAction({ type: "PIN_MESSAGE", messageId: targetId, pinned: pinned !== false });
                  },
                  muteMember: function(memberId, muted) {
                    if (!hasPerm("MUTE_MEMBER")) return false;
                    var targetMember = String(memberId || "").trim();
                    if (!targetMember) return false;
                    return pushAction({ type: "MUTE_MEMBER", memberId: targetMember, muted: muted !== false });
                  },
                  getMembers: function() {
                    if (!hasPerm("READ_MEMBERS")) return [];
                    return nativeIsArray(event.members) ? event.members.slice() : [];
                  },
                  getStorage: function(key, fallback) {
                    if (!hasPerm("BOT_STORAGE")) return fallback;
                    var k = normalizeStorageKey(key);
                    if (!isSafeKey(k)) return fallback;
                    return nativeHasOwn.call(storage, k) ? storage[k] : fallback;
                  },
                  setStorage: function(key, value) {
                    if (!hasPerm("BOT_STORAGE")) return false;
                    var k = normalizeStorageKey(key);
                    if (!isSafeKey(k)) return false;
                    storage[k] = value;
                    return true;
                  },
                  removeStorage: function(key) {
                    if (!hasPerm("BOT_STORAGE")) return false;
                    var k = normalizeStorageKey(key);
                    if (!isSafeKey(k)) return false;
                    delete storage[k];
                    return true;
                  },
                  getStorageKeys: function() {
                    if (!hasPerm("BOT_STORAGE")) return [];
                    return nativeObjectKeys(storage);
                  }
                });

                var handler = null;
                var PeykBot = {
                  onEvent: function(fn) {
                    if (typeof fn === "function") handler = fn;
                  }
                };

                try {
                  var runner = new nativeFunction(
                    "PeykBot", "api", "event",
                    "window", "globalThis", "self", "top", "parent", "frames",
                    "document", "location", "navigator", "history", "postMessage",
                    "importScripts", "Function", "Reflect", "Proxy",
                    "fetch", "XMLHttpRequest", "WebSocket", "EventSource",
                    "BroadcastChannel", "MessageChannel", "Worker", "SharedWorker", "ServiceWorker",
                    "localStorage", "sessionStorage", "indexedDB",
                    "alert", "confirm", "prompt",
                    "setTimeout", "setInterval", "setImmediate", "queueMicrotask", "requestAnimationFrame",
                    "\"use strict\";\n" + source
                  );
                  runner.call(
                    nativeCreate(null),
                    PeykBot, api, event,
                    undefined, undefined, undefined, undefined, undefined, undefined,
                    undefined, undefined, undefined, undefined, undefined,
                    undefined, undefined, undefined, undefined,
                    undefined, undefined, undefined, undefined,
                    undefined, undefined, undefined, undefined, undefined,
                    undefined, undefined, undefined,
                    undefined, undefined, undefined,
                    undefined, undefined, undefined, undefined, undefined
                  );
                  if (typeof handler === "function") {
                    handler(event, api);
                  } else if (typeof PeykBot.onCommand === "function" && event.type === "COMMAND") {
                    PeykBot.onCommand(event, api);
                  } else if (typeof PeykBot.onMessage === "function" && event.type === "MESSAGE") {
                    PeykBot.onMessage(event, api);
                  } else if (typeof PeykBot.onMemberJoin === "function" && event.type === "MEMBER_JOIN") {
                    PeykBot.onMemberJoin(event, api);
                  } else if (typeof PeykBot.onMemberLeave === "function" && event.type === "MEMBER_LEAVE") {
                    PeykBot.onMemberLeave(event, api);
                  } else if (typeof PeykBot.onPollVote === "function" && event.type === "POLL_VOTE") {
                    PeykBot.onPollVote(event, api);
                  }
                } catch (err) {
                  errorMsg = String(err && err.message ? err.message : err).slice(0, 300);
                }

                var serializedStorage = storageJson || "{}";
                if (errorMsg === null) {
                  try {
                    var encoded = nativeJsonStringify(storage);
                    if (typeof encoded === "string" && encoded.charAt(0) === "{") {
                      serializedStorage = encoded;
                    } else {
                      errorMsg = "ساختار حافظه ربات معتبر نبود و ذخیره نشد.";
                    }
                  } catch (e) {
                    errorMsg = "خطا در ذخیره‌سازی حافظه ربات (احتمالاً ارجاع حلقوی در JSON).";
                  }
                }
                return nativeJsonStringify({
                  actions: actions,
                  storage: serializedStorage,
                  error: errorMsg,
                  logs: logs
                });
              }

              Object.defineProperty(window, "__peykRunBot", {
                value: runBot,
                writable: false,
                configurable: false,
                enumerable: false
              });
              var disabledGlobals = [
                "eval", "Function", "fetch", "XMLHttpRequest", "WebSocket",
                "EventSource", "BroadcastChannel", "Worker", "SharedWorker",
                "localStorage", "sessionStorage", "indexedDB",
                "alert", "confirm", "prompt", "setTimeout", "setInterval"
              ];
              for (var dg = 0; dg < disabledGlobals.length; dg++) {
                try {
                  Object.defineProperty(window, disabledGlobals[dg], {
                    value: undefined,
                    writable: false,
                    configurable: false
                  });
                } catch (e) {}
              }
            })();
            </script></head><body></body></html>
        """.trimIndent()
    }
}
