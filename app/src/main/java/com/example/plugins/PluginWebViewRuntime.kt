package com.example.plugins

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.MimeTypeMap
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.data.local.InstalledPluginEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.util.Collections
import java.util.Locale
import java.util.WeakHashMap

private const val PLUGIN_RUNTIME_TAG = "PluginWebViewRuntime"
private val destroyedPluginWebViews: MutableSet<WebView> =
    Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<WebView, Boolean>()))

/**
 * Hardened WebView host for Peyk plugins (Engine v2).
 *
 * Security guarantees:
 * - True per-plugin origin isolation: `https://<pluginLabel>.peykplugin.local/` via [WebViewAssetLoader].
 * - Zero `file://` access (`allowFileAccess = false`, `allowContentAccess = false`).
 * - Communicates ONLY via `WebViewCompat.addWebMessageListener` bound to the exact plugin origin.
 * - Fails CLOSED if `WebViewFeature.WEB_MESSAGE_LISTENER` is unsupported.
 * - Enforces strict CSP (`connect-src 'none'`), serves bundled Peyk UI Kit CSS, rate-limits bridge calls,
 *   and logs isolated runtime errors to [PluginErrorLogRepository].
 */
class PluginWebViewRuntime(
    private val plugin: InstalledPluginEntity,
    private val permissionManager: PluginPermissionManager,
    private val storageRepository: PluginStorageRepository,
    private val lifecycleController: PluginLifecycleController,
    private val hostDelegate: PluginHostCapabilityDelegate,
    private val scopeKey: String = PeykPluginConstants.PERSONAL_SCOPE_KEY,
    private val chatId: String? = null,
    private val sessionId: String? = null,
    private val sessionManager: PluginSessionManager? = null,
    private val eventBus: PluginEventBus? = null,
    private val taskScheduler: PluginTaskScheduler? = null,
    private val errorLogRepository: PluginErrorLogRepository? = null,
    private val useSoftwareLayer: Boolean = false,
    private val initialBackgroundColor: Int = Color.WHITE,
    private val onRendererProcessGone: (() -> Unit)? = null,
    private val pluginStateProvider: (suspend () -> InstalledPluginEntity?)? = null
) {
    private val runtimeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val pluginLabel: String = buildIsolatedOriginLabel(plugin.pluginId)
    private val isolatedHost: String = "$pluginLabel.${PeykPluginConstants.VIRTUAL_HOST}"
    private val isolatedOrigin: String = "https://$isolatedHost"
    private val extractDir: File = File(plugin.extractDir)

    private val dispatcher = PluginBridgeDispatcher(
        plugin = plugin,
        permissionManager = permissionManager,
        storageRepository = storageRepository,
        hostDelegate = hostDelegate,
        scopeKey = scopeKey,
        chatId = chatId,
        sessionId = sessionId,
        sessionManager = sessionManager,
        eventBus = eventBus,
        taskScheduler = taskScheduler,
        errorLogRepository = errorLogRepository,
        pluginStateProvider = pluginStateProvider
    )

    private var webView: WebView? = null
    private var isDestroyed = false

    fun checkRuntimeSupport(): Boolean =
        WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)

    fun getEntryUrl(): String = "$isolatedOrigin/${plugin.entryPoint}"

    @SuppressLint("SetJavaScriptEnabled", "RequiresFeature")
    fun createWebView(context: Context): WebView? {
        if (!plugin.isEnabled) {
            lifecycleController.markError(
                plugin.pluginId,
                "این افزونه توسط شما غیرفعال شده است. برای اجرا ابتدا آن را از مرکز افزونه‌ها فعال کنید."
            )
            return null
        }
        if (!checkRuntimeSupport()) {
            lifecycleController.markUnsupportedWebView(
                plugin.pluginId,
                "نسخه WebView اندروید این دستگاه از پل امن WebMessageListener پشتیبانی نمی‌کند. لطفاً Android System WebView را به‌روزرسانی کنید."
            )
            return null
        }
        if (!extractDir.exists() || !extractDir.isDirectory) {
            lifecycleController.markError(
                plugin.pluginId,
                "فایل‌های افزونه روی حافظه دستگاه پیدا نشد. لطفاً افزونه را دوباره نصب کنید."
            )
            return null
        }
        val entryFile = PluginArchiveSecurity.resolveSafeAssetFile(extractDir, plugin.entryPoint)
        if (entryFile == null) {
            lifecycleController.markError(
                plugin.pluginId,
                "فایل شروع افزونه (${plugin.entryPoint}) معتبر نیست یا پیدا نشد."
            )
            return null
        }

        lifecycleController.beginLoading(plugin.pluginId)

        val uiKitCss = runCatching {
            context.assets.open("plugins/sdk/peyk-ui-kit.css").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrDefault("")

        val assetLoader = WebViewAssetLoader.Builder()
            .setDomain(isolatedHost)
            .addPathHandler("/", PluginScopedPathHandler(extractDir, plugin.entryPoint, uiKitCss))
            .build()

        val view = WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(initialBackgroundColor)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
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
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                setSupportZoom(false)
                builtInZoomControls = false
                displayZoomControls = false
                loadsImagesAutomatically = true
                cacheMode = WebSettings.LOAD_NO_CACHE
                blockNetworkLoads = true
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    safeBrowsingEnabled = false
                }
            }
            isVerticalScrollBarEnabled = true
            isHorizontalScrollBarEnabled = false
            overScrollMode = WebView.OVER_SCROLL_NEVER

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse {
                    val uri = request?.url ?: return blockedResponse()
                    if (!uri.scheme.equals("https", ignoreCase = true) ||
                        !uri.host.equals(isolatedHost, ignoreCase = true)
                    ) {
                        return blockedResponse()
                    }
                    return assetLoader.shouldInterceptRequest(uri) ?: blockedResponse()
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return true
                    val isAllowedOrigin = uri.scheme.equals("https", ignoreCase = true) &&
                        uri.host.equals(isolatedHost, ignoreCase = true)
                    if (!isAllowedOrigin) return true
                    val rel = (uri.path ?: "").trimStart('/')
                    val ext = rel.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    return !(rel.isEmpty() || ext == "html" || ext == "htm")
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (!isDestroyed && url?.startsWith("$isolatedOrigin/") == true) {
                        lifecycleController.markRunning(plugin.pluginId)
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    if (request?.isForMainFrame == true) {
                        val msg = "خطا در بارگذاری افزونه: ${error?.description ?: "خطای نامشخص"}"
                        runtimeScope.launch {
                            errorLogRepository?.recordError(plugin.pluginId, "runtime", "PAGE_LOAD_ERROR", msg)
                        }
                        lifecycleController.markError(plugin.pluginId, msg)
                    }
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?
                ): Boolean {
                    val didCrash = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        detail?.didCrash() ?: true
                    } else true
                    val priorityAtExit = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        detail?.rendererPriorityAtExit() ?: -1
                    } else -1
                    Log.w(
                        PLUGIN_RUNTIME_TAG,
                        "Plugin WebView renderer terminated (plugin=${plugin.pluginId}, didCrash=$didCrash, priority=$priorityAtExit)"
                    )
                    val logRepo = errorLogRepository
                    val pid = plugin.pluginId
                    isDestroyed = true
                    runtimeScope.cancel()
                    if (logRepo != null) {
                        CoroutineScope(Dispatchers.IO).launch {
                            logRepo.recordError(pid, "runtime", "RENDERER_GONE", "موتور اجرای افزونه متوقف شد (didCrash=$didCrash)")
                        }
                    }
                    if (webView === view) webView = null
                    destroyWebViewSafely(view, rendererAlreadyGone = true)
                    val handler = onRendererProcessGone
                    Handler(Looper.getMainLooper()).post {
                        if (handler != null) {
                            handler()
                        } else {
                            lifecycleController.markError(
                                pid,
                                "موتور اجرای افزونه متوقف شد (Renderer crash). برای ادامه افزونه را مجدداً باز کنید."
                            )
                        }
                    }
                    return true
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                    if (consoleMessage?.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                        val errText = consoleMessage.message().orEmpty().take(300)
                        if (errText.isNotBlank()) {
                            runtimeScope.launch {
                                errorLogRepository?.recordError(plugin.pluginId, "runtime", "JS_ERROR", errText)
                            }
                        }
                    }
                    return true
                }
            }
        }

        // Strict per-plugin isolated origin-bound WebMessageListener
        WebViewCompat.addWebMessageListener(
            view,
            PeykPluginConstants.WEB_MESSAGE_OBJECT_NAME,
            setOf(isolatedOrigin)
        ) { _, message, sourceOrigin, isMainFrame, replyProxy ->
            if (isDestroyed || !isMainFrame) return@addWebMessageListener
            if (sourceOrigin.toString().trimEnd('/').lowercase(Locale.ROOT) != isolatedOrigin.lowercase(Locale.ROOT)) {
                return@addWebMessageListener
            }
            val raw = message.data ?: return@addWebMessageListener
            if (PluginUtf8.exceedsLimit(raw, PeykPluginConstants.MAX_SINGLE_BRIDGE_MESSAGE_BYTES)) {
                runCatching {
                    replyProxy.postMessage(
                        """{"id":"unknown","ok":false,"error":{"code":"PAYLOAD_TOO_LARGE","message":"حجم درخواست بیش از حد مجاز است."}}"""
                    )
                }
                return@addWebMessageListener
            }
            runtimeScope.launch {
                val response = dispatcher.handleRequest(raw)
                if (!isDestroyed) {
                    runCatching { replyProxy.postMessage(response) }
                }
            }
        }

        webView = view
        view.loadUrl(getEntryUrl())
        return view
    }

    fun onPause() {
        if (!isDestroyed) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    webView?.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, false)
                }
                webView?.onPause()
            }
            lifecycleController.markPaused()
        }
    }

    fun onResume() {
        if (!isDestroyed) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    webView?.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                }
                webView?.onResume()
            }
            lifecycleController.markResumed()
        }
    }

    fun canGoBackInPlugin(): Boolean = !isDestroyed && (webView?.canGoBack() == true)
    fun goBackInPlugin() { webView?.goBack() }

    fun reload(): Boolean {
        val current = webView
        if (isDestroyed || current == null) return false
        lifecycleController.beginLoading(plugin.pluginId)
        current.loadUrl(getEntryUrl())
        return true
    }

    fun destroy() {
        if (isDestroyed) return
        isDestroyed = true
        dispatcher.clearPendingTransfers()
        runtimeScope.cancel()
        val view = webView
        webView = null
        destroyWebViewSafely(view, rendererAlreadyGone = false)
        lifecycleController.markStopped()
    }

    private fun destroyWebViewSafely(view: WebView?, rendererAlreadyGone: Boolean) {
        if (view == null) return
        if (!destroyedPluginWebViews.add(view)) return
        val detachAndDestroy = {
            runCatching {
                if (!rendererAlreadyGone) {
                    view.stopLoading()
                    view.loadUrl("about:blank")
                    view.onPause()
                    view.clearHistory()
                }
                if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                    runCatching {
                        WebViewCompat.removeWebMessageListener(view, PeykPluginConstants.WEB_MESSAGE_OBJECT_NAME)
                    }
                }
                view.webChromeClient = null
                view.webViewClient = WebViewClient()
                (view.parent as? ViewGroup)?.removeView(view)
                view.removeAllViews()
            }
            // Always defer destroy() to the next main-loop tick to prevent re-entrant Chromium
            // teardown crashes inside AndroidView.onRelease or onRenderProcessGone.
            Handler(Looper.getMainLooper()).post {
                runCatching { view.destroy() }
            }
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post { detachAndDestroy() }
        } else {
            detachAndDestroy()
        }
    }

    private fun blockedResponse(): WebResourceResponse =
        WebResourceResponse(
            "text/plain",
            "UTF-8",
            403,
            "Forbidden",
            mapOf("Content-Security-Policy" to PeykPluginSdkScript.CSP_POLICY),
            ByteArrayInputStream(ByteArray(0))
        )

    private class PluginScopedPathHandler(
        private val extractDir: File,
        private val entryPoint: String,
        private val uiKitCss: String
    ) : WebViewAssetLoader.PathHandler {
        override fun handle(path: String): WebResourceResponse? {
            val cleanPath = path.trimStart('/')
            val commonHeaders = mapOf(
                "Content-Security-Policy" to PeykPluginSdkScript.CSP_POLICY,
                "Cache-Control" to "no-store",
                "X-Content-Type-Options" to "nosniff"
            )
            if (cleanPath == PeykPluginConstants.SDK_SCRIPT_PATH) {
                return WebResourceResponse(
                    "application/javascript",
                    "UTF-8",
                    200,
                    "OK",
                    commonHeaders,
                    ByteArrayInputStream(PeykPluginSdkScript.JS_SOURCE.toByteArray(Charsets.UTF_8))
                )
            }
            if (cleanPath == PeykPluginConstants.UI_KIT_CSS_PATH) {
                return WebResourceResponse(
                    "text/css",
                    "UTF-8",
                    200,
                    "OK",
                    commonHeaders,
                    ByteArrayInputStream(uiKitCss.toByteArray(Charsets.UTF_8))
                )
            }

            val effectiveRel = cleanPath.ifEmpty { entryPoint }
            val notFoundResponse = {
                WebResourceResponse(
                    "text/plain",
                    "UTF-8",
                    404,
                    "Not Found",
                    commonHeaders,
                    ByteArrayInputStream(ByteArray(0))
                )
            }
            val file = PluginArchiveSecurity.resolveSafeAssetFile(extractDir, effectiveRel) ?: return notFoundResponse()
            val mime = guessMimeType(effectiveRel)
            return if (mime == "text/html") {
                val rawHtml = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return notFoundResponse()
                val injectedHtml = injectSecurityAndSdk(
                    html = rawHtml,
                    sdkSrc = "/${PeykPluginConstants.SDK_SCRIPT_PATH}",
                    uiKitHref = "/${PeykPluginConstants.UI_KIT_CSS_PATH}"
                )
                WebResourceResponse(
                    "text/html",
                    "UTF-8",
                    200,
                    "OK",
                    commonHeaders,
                    ByteArrayInputStream(injectedHtml.toByteArray(Charsets.UTF_8))
                )
            } else {
                val stream = runCatching { FileInputStream(file) }.getOrNull() ?: return notFoundResponse()
                WebResourceResponse(
                    mime,
                    if (mime.startsWith("text/") || mime == "application/javascript" || mime == "application/json" || mime == "image/svg+xml") "UTF-8" else null,
                    200,
                    "OK",
                    commonHeaders,
                    stream
                )
            }
        }

        private fun injectSecurityAndSdk(html: String, sdkSrc: String, uiKitHref: String): String {
            val injection = """
                <meta http-equiv="Content-Security-Policy" content="${PeykPluginSdkScript.CSP_POLICY}">
                <link rel="stylesheet" href="$uiKitHref">
                <script src="$sdkSrc"></script>
            """.trimIndent()
            val headRegex = Regex("<head(\\s[^>]*)?>", RegexOption.IGNORE_CASE)
            val match = headRegex.find(html)
            return if (match != null) {
                html.substring(0, match.range.last + 1) + "\n" + injection + "\n" + html.substring(match.range.last + 1)
            } else {
                injection + "\n" + html
            }
        }

        private fun guessMimeType(path: String): String {
            val ext = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
            return when (ext) {
                "html", "htm" -> "text/html"
                "js", "mjs" -> "application/javascript"
                "css" -> "text/css"
                "json" -> "application/json"
                "svg" -> "image/svg+xml"
                "png" -> "image/png"
                "jpg", "jpeg" -> "image/jpeg"
                "webp" -> "image/webp"
                "woff2" -> "font/woff2"
                "woff" -> "font/woff"
                "ttf" -> "font/ttf"
                "txt", "csv" -> "text/plain"
                else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
            }
        }
    }

    companion object {
        /**
         * Converts a plugin ID into a strict DNS-safe label for true per-plugin origin isolation.
         */
        fun buildIsolatedOriginLabel(pluginId: String): String {
            val hash = PluginArchiveSecurity.sha256Hex(pluginId.toByteArray(Charsets.UTF_8)).take(8)
            val slug = pluginId.lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9]"), "-")
                .replace(Regex("-+"), "-")
                .trim('-')
                .take(40)
                .ifEmpty { "plugin" }
            return "p-$slug-$hash"
        }
    }
}
