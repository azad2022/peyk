package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppContainer
import com.example.data.local.InstalledPluginEntity
import com.example.plugins.PluginHostCapabilityDelegate
import com.example.plugins.PluginLifecycleController
import com.example.plugins.PluginLifecyclePhase
import com.example.plugins.PluginRuntimeEnvironment
import com.example.plugins.PluginWebViewRuntime
import com.example.ui.theme.AppDarkMode
import com.example.ui.theme.LocalChatPalette
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlin.math.max

private const val MAX_IMPORT_BYTES = 12 * 1024 * 1024
private const val MAX_RECEIPT_IMAGE_BYTES = 10 * 1024 * 1024

private data class CreateDocumentRequest(
    val suggestedName: String,
    val mimeType: String
)

private class DynamicCreateDocumentContract : ActivityResultContract<CreateDocumentRequest, Uri?>() {
    override fun createIntent(context: Context, input: CreateDocumentRequest): Intent {
        return Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = input.mimeType.ifBlank { "text/plain" }
            putExtra(Intent.EXTRA_TITLE, input.suggestedName)
        }
    }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? {
        return if (resultCode == Activity.RESULT_OK) intent?.data else null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginRuntimeScreen(
    pluginId: String,
    container: AppContainer,
    darkMode: AppDarkMode,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = LocalChatPalette.current
    val ioScope = rememberCoroutineScope()
    val systemDark = isSystemInDarkTheme()
    val isDarkResolved = when (darkMode) {
        AppDarkMode.DARK -> true
        AppDarkMode.LIGHT -> false
        AppDarkMode.SYSTEM -> systemDark
    }
    val latestIsDark by rememberUpdatedState(isDarkResolved)

    var pluginEntity by remember(pluginId) { mutableStateOf<InstalledPluginEntity?>(null) }
    var loadFinished by remember(pluginId) { mutableStateOf(false) }
    var retryNonce by remember(pluginId) { mutableIntStateOf(0) }
    var renderCrashCount by remember(pluginId) { mutableIntStateOf(0) }
    var useSoftwareLayer by remember(pluginId) { mutableStateOf(false) }
    var recoveringFromCrash by remember(pluginId) { mutableStateOf(false) }
    var isScreenActive by remember(pluginId) { mutableStateOf(true) }
    var pendingRecoveryRunnable by remember(pluginId) { mutableStateOf<Runnable?>(null) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val surfaceBackgroundArgb = MaterialTheme.colorScheme.surface.toArgb()

    // Pending async bridges for interactive Android launchers (SAF + Photo Picker)
    var pendingExportDeferred by remember { mutableStateOf<Pair<String, CompletableDeferred<JsonElement>>?>(null) }
    var pendingImportDeferred by remember { mutableStateOf<CompletableDeferred<JsonElement>?>(null) }
    var pendingImageDeferred by remember { mutableStateOf<CompletableDeferred<JsonElement>?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = DynamicCreateDocumentContract()
    ) { uri: Uri? ->
        val pending = pendingExportDeferred
        pendingExportDeferred = null
        if (pending == null) return@rememberLauncherForActivityResult
        val (content, deferred) = pending
        if (uri == null) {
            deferred.complete(buildJsonObject { put("saved", false); put("cancelled", true) })
            return@rememberLauncherForActivityResult
        }
        ioScope.launch(Dispatchers.IO) {
            val saved = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                    out.flush()
                } ?: error("خطا در باز کردن فایل خروجی")
                true
            }.getOrDefault(false)
            deferred.complete(buildJsonObject { put("saved", saved); put("uri", uri.toString()) })
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val deferred = pendingImportDeferred
        pendingImportDeferred = null
        if (deferred == null) return@rememberLauncherForActivityResult
        if (uri == null) {
            deferred.complete(buildJsonObject { put("selected", false) })
            return@rememberLauncherForActivityResult
        }
        ioScope.launch(Dispatchers.IO) {
            val contentResult = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val bytes = readBytesWithLimit(input, MAX_IMPORT_BYTES, "حجم فایل انتخاب‌شده بیش از ۱۲ مگابایت است.")
                    bytes.toString(Charsets.UTF_8)
                } ?: ""
            }
            contentResult.fold(
                onSuccess = { text ->
                    deferred.complete(
                        buildJsonObject {
                            put("selected", true)
                            put("content", text)
                        }
                    )
                },
                onFailure = { err ->
                    deferred.completeExceptionally(err)
                }
            )
        }
    }

    // Zero-permission Android Photo Picker for expense receipts
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        val deferred = pendingImageDeferred
        pendingImageDeferred = null
        if (deferred == null) return@rememberLauncherForActivityResult
        if (uri == null) {
            deferred.complete(buildJsonObject { put("selected", false) })
            return@rememberLauncherForActivityResult
        }
        ioScope.launch(Dispatchers.IO) {
            val encodedResult = runCatching { encodeReceiptImageDataUrl(context, uri) }
            encodedResult.fold(
                onSuccess = { dataUrl ->
                    deferred.complete(
                        buildJsonObject {
                            put("selected", true)
                            put("mimeType", "image/jpeg")
                            put("dataUrl", dataUrl)
                        }
                    )
                },
                onFailure = { err ->
                    deferred.completeExceptionally(err)
                }
            )
        }
    }

    LaunchedEffect(pluginId) {
        pluginEntity = container.pluginPackageManager.getPluginById(pluginId)
        loadFinished = true
    }

    val lifecycleController = remember(pluginId) { PluginLifecycleController() }
    val runtimeState by lifecycleController.state.collectAsStateWithLifecycle()
    val latestOnBack by rememberUpdatedState(onBack)

    val hostDelegate = remember(pluginId) {
        object : PluginHostCapabilityDelegate {
            override suspend fun exportFile(
                suggestedName: String,
                mimeType: String,
                content: String
            ): JsonElement {
                val deferred = CompletableDeferred<JsonElement>()
                pendingExportDeferred?.second?.complete(buildJsonObject { put("saved", false); put("cancelled", true) })
                pendingExportDeferred = content to deferred
                withContext(Dispatchers.Main) {
                    exportLauncher.launch(CreateDocumentRequest(suggestedName, mimeType))
                }
                return deferred.await()
            }

            override suspend fun importFile(mimeTypes: List<String>): JsonElement {
                val deferred = CompletableDeferred<JsonElement>()
                pendingImportDeferred?.complete(buildJsonObject { put("selected", false) })
                pendingImportDeferred = deferred
                withContext(Dispatchers.Main) {
                    importLauncher.launch(mimeTypes.toTypedArray())
                }
                return deferred.await()
            }

            override suspend fun pickImage(): JsonElement {
                val deferred = CompletableDeferred<JsonElement>()
                pendingImageDeferred?.complete(buildJsonObject { put("selected", false) })
                pendingImageDeferred = deferred
                withContext(Dispatchers.Main) {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
                return deferred.await()
            }

            override suspend fun closePlugin() {
                withContext(Dispatchers.Main) {
                    latestOnBack()
                }
            }

            override fun getEnvironment(): PluginRuntimeEnvironment = PluginRuntimeEnvironment(
                isDarkTheme = latestIsDark
            )
        }
    }

    val runtime = remember(pluginEntity?.pluginId, pluginEntity?.checksumSha256, retryNonce) {
        pluginEntity?.let { entity ->
            PluginWebViewRuntime(
                plugin = entity,
                permissionManager = container.pluginPermissionManager,
                storageRepository = container.pluginStorageRepository,
                lifecycleController = lifecycleController,
                hostDelegate = hostDelegate,
                useSoftwareLayer = useSoftwareLayer,
                initialBackgroundColor = surfaceBackgroundArgb,
                onRendererProcessGone = {
                    val canAutoRecover = isScreenActive &&
                        lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
                        renderCrashCount < 1
                    useSoftwareLayer = true
                    if (canAutoRecover) {
                        recoveringFromCrash = true
                        pendingRecoveryRunnable?.let(mainHandler::removeCallbacks)
                        val task = Runnable {
                            pendingRecoveryRunnable = null
                            if (isScreenActive) {
                                renderCrashCount += 1
                                recoveringFromCrash = false
                                retryNonce += 1
                            }
                        }
                        pendingRecoveryRunnable = task
                        mainHandler.postDelayed(task, 350L)
                    } else {
                        recoveringFromCrash = false
                        lifecycleController.markError(
                            entity.pluginId,
                            "موتور اجرای افزونه متوقف شد (Renderer crash). برای ادامه افزونه را مجدداً باز کنید."
                        )
                    }
                }
            )
        }
    }

    BackHandler {
        if (runtime?.canGoBackInPlugin() == true) {
            runtime.goBackInPlugin()
        } else {
            onBack()
        }
    }

    DisposableEffect(pluginId) {
        isScreenActive = true
        onDispose {
            isScreenActive = false
            pendingRecoveryRunnable?.let(mainHandler::removeCallbacks)
            pendingRecoveryRunnable = null
            pendingExportDeferred?.second?.cancel()
            pendingImportDeferred?.cancel()
            pendingImageDeferred?.cancel()
        }
    }

    DisposableEffect(lifecycleOwner, runtime) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> runtime?.onPause()
                Lifecycle.Event.ON_RESUME -> runtime?.onResume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runtime?.destroy()
        }
    }

    val triggerReload: () -> Unit = {
        pendingRecoveryRunnable?.let(mainHandler::removeCallbacks)
        pendingRecoveryRunnable = null
        recoveringFromCrash = false
        val reloaded = runtime?.reload() ?: false
        if (!reloaded) {
            retryNonce++
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.topBarContainer,
                    titleContentColor = palette.topBarContent,
                    navigationIconContentColor = palette.topBarContent,
                    actionIconContentColor = palette.topBarContent
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("plugin_runtime_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "خروج از افزونه"
                        )
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = pluginEntity?.name ?: "در حال اجرا...",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (pluginEntity?.isOfficial == true) {
                            Icon(
                                imageVector = Icons.Filled.Verified,
                                contentDescription = "رسمی پیک",
                                tint = palette.topBarContent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                },
                actions = {
                    if (runtime != null && runtimeState.phase != PluginLifecyclePhase.UNSUPPORTED_WEBVIEW) {
                        IconButton(
                            onClick = triggerReload,
                            modifier = Modifier.testTag("plugin_runtime_reload_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "بارگذاری مجدد افزونه")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
        ) {
            when {
                !loadFinished -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }

                pluginEntity == null -> {
                    RuntimeErrorPanel(
                        title = "افزونه پیدا نشد",
                        message = "این افزونه نصب نشده یا فایل‌های آن حذف شده‌اند.",
                        showRetry = false,
                        onRetry = {},
                        onBack = onBack
                    )
                }

                runtime != null -> {
                    if (runtimeState.phase == PluginLifecyclePhase.UNSUPPORTED_WEBVIEW) {
                        RuntimeErrorPanel(
                            title = "WebView پشتیبانی نمی‌شود",
                            message = runtimeState.errorMessage
                                ?: "نسخه Android System WebView این دستگاه از پل امن افزونه‌ها پشتیبانی نمی‌کند.",
                            showRetry = false,
                            onRetry = {},
                            onBack = onBack
                        )
                    } else if (runtimeState.phase == PluginLifecyclePhase.ERROR) {
                        RuntimeErrorPanel(
                            title = "خطا در اجرای افزونه",
                            message = runtimeState.errorMessage ?: "خطای غیرمنتظره رخ داد.",
                            showRetry = true,
                            onRetry = {
                                renderCrashCount = 0
                                useSoftwareLayer = true
                                recoveringFromCrash = false
                                retryNonce++
                            },
                            onBack = onBack
                        )
                    } else if (recoveringFromCrash) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 24.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text(
                                    text = "در حال بازیابی محیط اجرای افزونه...",
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        key(runtime, retryNonce) {
                            AndroidView(
                                factory = { ctx ->
                                    runtime.createWebView(ctx) ?: android.view.View(ctx)
                                },
                                onRelease = {
                                    runtime.destroy()
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("plugin_runtime_webview")
                            )
                        }

                        if (runtimeState.phase == PluginLifecyclePhase.LOADING) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(horizontal = 24.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                    Text(
                                        text = "در حال اجرای ایمن افزونه...",
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuntimeErrorPanel(
    title: String,
    message: String,
    showRetry: Boolean,
    onRetry: () -> Unit,
    onBack: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(52.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onBack,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("بازگشت", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (showRetry) {
                    Button(
                        onClick = onRetry,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("تلاش مجدد", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

private fun readBytesWithLimit(input: InputStream, maxBytes: Int, errorMessage: String): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(8192)
    var total = 0
    while (true) {
        val read = input.read(buf)
        if (read <= 0) break
        total += read
        if (total > maxBytes) {
            throw IllegalArgumentException(errorMessage)
        }
        out.write(buf, 0, read)
    }
    return out.toByteArray()
}

/**
 * Downscales and compresses a user-picked receipt image safely into a compact JPEG data URL
 * so it fits comfortably inside plugin_storage without exceeding record quotas.
 */
private fun encodeReceiptImageDataUrl(context: Context, uri: Uri): String {
    val rawBytes = context.contentResolver.openInputStream(uri)?.use { input ->
        readBytesWithLimit(
            input,
            MAX_RECEIPT_IMAGE_BYTES,
            "حجم تصویر انتخاب‌شده بیش از ۱۰ مگابایت است."
        )
    } ?: throw IllegalArgumentException("امکان خواندن تصویر انتخاب‌شده وجود ندارد.")
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        throw IllegalArgumentException("فرمت تصویر پشتیبانی نمی‌شود.")
    }
    val maxDim = max(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
    var sample = 1
    while (maxDim / sample > 960) sample *= 2

    val decoded = BitmapFactory.decodeByteArray(
        rawBytes,
        0,
        rawBytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample }
    ) ?: throw IllegalArgumentException("فرمت تصویر پشتیبانی نمی‌شود.")

    val out = ByteArrayOutputStream()
    try {
        var quality = 78
        decoded.compress(Bitmap.CompressFormat.JPEG, quality, out)
        while (out.size() > 280_000 && quality > 35) {
            out.reset()
            quality -= 12
            decoded.compress(Bitmap.CompressFormat.JPEG, quality, out)
        }
    } finally {
        decoded.recycle()
    }
    val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    return "data:image/jpeg;base64,$b64"
}
