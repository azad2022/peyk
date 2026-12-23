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
 * Hardened WebView host for Peyk plugins.
 *
 * Security guarantees:
 * - Serves plugin files strictly from `https://peykplugin.local/<token>/...` via [WebViewAssetLoader].
 * - Zero `file://` access (`allowFileAccess = false`, `allowContentAccess = false`).
 * - Communicates ONLY via `WebViewCompat.addWebMessageListener` bound to `https://peykplugin.local`.
 * - Fails CLOSED if `WebViewFeature.WEB_MESSAGE_LISTENER` is unsupported (never falls back to `@JavascriptInterface`).
 * - Enforces strict CSP (`connect-src 'none'`) and blocks all external/network/navigation requests.
 * - Isolates renderer crashes via `onRenderProcessGone`.
 */
class PluginWebViewRuntime(
    private val plugin: InstalledPluginEntity,
    private val permissionManager: PluginPermissionManager,
    private val storageRepository: PluginStorageRepository,
    private val lifecycleController: PluginLifecycleController,
    private val hostDelegate: PluginHostCapabilityDelegate,
    private val useSoftwareLayer: Boolean = false,
    private val initialBackgroundColor: Int = Color.WHITE,
    private val onRendererProcessGone: (() -> Unit)? = null
) {
    private val runtimeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val pluginToken: String = PluginPackageManager.sanitizeFolderName(plugin.pluginId)
    private val extractDir: File = File(plugin.extractDir)
    private val dispatcher = PluginBridgeDispatcher(
        plugin = plugin,
        permissionManager = permissionManager,
        storageRepository = storageRepository,
        hostDelegate = hostDelegate
    )

    private var webView: WebView? = null
    private var isDestroyed = false

    fun checkRuntimeSupport(): Boolean =
        WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)

    fun getEntryUrl(): String =
        "${PeykPluginConstants.VIRTUAL_ORIGIN}/$pluginToken/${plugin.entryPoint}"

    /**
     * Creates and configures the sandboxed WebView, or returns null while updating
     * [lifecycleController] to [PluginLifecyclePhase.UNSUPPORTED_WEBVIEW] if required
     * `androidx.webkit` security features are missing on this device.
     */
    @SuppressLint("SetJavaScriptEnabled", "RequiresFeature")
    fun createWebView(context: Context): WebView? {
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

        val assetLoader = WebViewAssetLoader.Builder()
            .setDomain(PeykPluginConstants.VIRTUAL_HOST)
            .addPathHandler("/$pluginToken/", PluginScopedPathHandler(extractDir, pluginToken, plugin.entryPoint))
            .build()

        val view = WebView(context).apply {
            setBackgroundColor(initialBackgroundColor)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
            }
            if (useSoftwareLayer) {
                setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            }
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = false // Plugin storage MUST go through PeykPlugin.storage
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
                useWideViewPort = true
                loadWithOverviewMode = true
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
                        !uri.host.equals(PeykPluginConstants.VIRTUAL_HOST, ignoreCase = true)
                    ) {
                        return blockedResponse()
                    }
                    val path = uri.path ?: return blockedResponse()
                    if (!path.startsWith("/$pluginToken/")) {
                        return blockedResponse()
                    }
                    return assetLoader.shouldInterceptRequest(uri) ?: blockedResponse()
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return true
                    val path = uri.path ?: return true
                    val isAllowedOrigin = uri.scheme.equals("https", ignoreCase = true) &&
                        uri.host.equals(PeykPluginConstants.VIRTUAL_HOST, ignoreCase = true) &&
                        path.startsWith("/$pluginToken/")
                    if (!isAllowedOrigin) return true
                    // Only permit main-frame navigation to HTML documents (prevents SVG script navigation)
                    val rel = path.removePrefix("/$pluginToken/").trimStart('/')
                    val ext = rel.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    return !(rel.isEmpty() || ext == "html" || ext == "htm")
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (!isDestroyed && url?.startsWith("${PeykPluginConstants.VIRTUAL_ORIGIN}/$pluginToken/") == true) {
                        lifecycleController.markRunning(plugin.pluginId)
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    if (request?.isForMainFrame == true) {
                        lifecycleController.markError(
                            plugin.pluginId,
                            "خطا در بارگذاری افزونه: ${error?.description ?: "خطای نامشخص"}"
                        )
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
                        PLUGIN_RUNTIME_TAG,
                        "Plugin WebView renderer terminated (plugin=${plugin.pluginId}, didCrash=$didCrash, priority=$priorityAtExit)"
                    )
                    isDestroyed = true
                    runtimeScope.cancel()
                    if (webView === view) webView = null
                    destroyWebViewSafely(view, rendererAlreadyGone = true)
                    val handler = onRendererProcessGone
                    if (handler != null) {
                        handler()
                    } else {
                        lifecycleController.markError(
                            plugin.pluginId,
                            "موتور اجرای افزونه متوقف شد (Renderer crash). برای ادامه افزونه را مجدداً باز کنید."
                        )
                    }
                    return true // Host app survives!
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                    // Consume cleanly without leaking plugin payloads into global logs
                    return true
                }
            }
        }

        // Strict origin-bound WebMessageListener — NO unrestricted @JavascriptInterface
        WebViewCompat.addWebMessageListener(
            view,
            PeykPluginConstants.WEB_MESSAGE_OBJECT_NAME,
            setOf(PeykPluginConstants.VIRTUAL_ORIGIN)
        ) { _, message, sourceOrigin, isMainFrame, replyProxy ->
            if (isDestroyed || !isMainFrame) return@addWebMessageListener
            if (sourceOrigin.toString() != PeykPluginConstants.VIRTUAL_ORIGIN) {
                return@addWebMessageListener
            }
            val raw = message.data ?: return@addWebMessageListener
            if (raw.length > PeykPluginConstants.MAX_RECORD_PAYLOAD_BYTES * 2) {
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
            runCatching { webView?.onPause() }
            lifecycleController.markPaused()
        }
    }

    fun onResume() {
        if (!isDestroyed) {
            runCatching { webView?.onResume() }
            lifecycleController.markResumed()
        }
    }

    fun canGoBackInPlugin(): Boolean =
        !isDestroyed && (webView?.canGoBack() == true)

    fun goBackInPlugin() {
        webView?.goBack()
    }

    /**
     * Reloads the active WebView. Returns false if the WebView is missing (e.g. after renderer crash)
     * so the host screen can recreate the runtime and WebView cleanly.
     */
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
        runtimeScope.cancel()
        val view = webView
        webView = null
        destroyWebViewSafely(view, rendererAlreadyGone = false)
        lifecycleController.markStopped()
    }

    private fun destroyWebViewSafely(view: WebView?, rendererAlreadyGone: Boolean) {
        if (view == null) return
        if (!destroyedPluginWebViews.add(view)) return
        val teardown = {
            runCatching {
                if (!rendererAlreadyGone) {
                    view.stopLoading()
                    view.onPause()
                    view.clearHistory()
                }
                if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                    runCatching {
                        WebViewCompat.removeWebMessageListener(
                            view,
                            PeykPluginConstants.WEB_MESSAGE_OBJECT_NAME
                        )
                    }
                }
                view.webChromeClient = null
                view.webViewClient = WebViewClient()
                (view.parent as? ViewGroup)?.removeView(view)
                view.removeAllViews()
                view.destroy()
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            teardown()
        } else {
            Handler(Looper.getMainLooper()).post { teardown() }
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

    /**
     * Resolves virtual URLs strictly inside the single plugin's extracted folder.
     * Injects CSP and the `PeykPlugin` SDK script into HTML entry documents.
     */
    private class PluginScopedPathHandler(
        private val extractDir: File,
        private val pluginToken: String,
        private val entryPoint: String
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

            val effectiveRel = cleanPath.ifEmpty { entryPoint }
            val file = PluginArchiveSecurity.resolveSafeAssetFile(extractDir, effectiveRel)
                ?: return null
            val mime = guessMimeType(effectiveRel)
            val isHtml = mime == "text/html"

            return if (isHtml) {
                val rawHtml = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return null
                val injectedHtml = injectSecurityAndSdk(rawHtml, "/$pluginToken/${PeykPluginConstants.SDK_SCRIPT_PATH}")
                WebResourceResponse(
                    "text/html",
                    "UTF-8",
                    200,
                    "OK",
                    commonHeaders,
                    ByteArrayInputStream(injectedHtml.toByteArray(Charsets.UTF_8))
                )
            } else {
                val stream = runCatching { FileInputStream(file) }.getOrNull() ?: return null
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

        private fun injectSecurityAndSdk(html: String, sdkSrc: String): String {
            val injection = """
                <meta http-equiv="Content-Security-Policy" content="${PeykPluginSdkScript.CSP_POLICY}">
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
}
