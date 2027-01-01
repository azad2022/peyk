package com.example.ui.screens

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.HapticFeedbackConstants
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppContainer
import com.example.data.local.ChatType
import com.example.data.local.InstalledPluginEntity
import com.example.data.local.MessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.MessageType
import com.example.p2p.P2pPacket
import com.example.plugins.PeykPluginConstants
import com.example.plugins.PluginCardPayload
import com.example.plugins.PluginHostCapabilityDelegate
import com.example.plugins.PluginIntentEnvelope
import com.example.plugins.PluginLifecycleController
import com.example.plugins.PluginLifecyclePhase
import com.example.plugins.PluginRuntimeEnvironment
import com.example.plugins.PluginTrustTier
import com.example.plugins.PluginWebViewRuntime
import com.example.ui.theme.AppDarkMode
import com.example.ui.theme.LocalChatPalette
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID
import kotlin.math.max

private const val MAX_IMPORT_BYTES = PeykPluginConstants.MAX_FILE_TRANSFER_BYTES
private const val MAX_RECEIPT_IMAGE_BYTES = 10 * 1024 * 1024
private const val PLUGIN_NOTIFICATION_CHANNEL = "peyk_plugin_notifications"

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
    chatId: String? = null,
    sessionId: String? = null,
    cardActionId: String? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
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
    val jsonCodec = remember { Json { ignoreUnknownKeys = true; encodeDefaults = true } }

    var pluginEntity by remember(pluginId) { mutableStateOf<InstalledPluginEntity?>(null) }
    var chatContext by remember(chatId) { mutableStateOf<com.example.data.local.PeerChatEntity?>(null) }
    var canPublishCard by remember(chatId) { mutableStateOf(false) }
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

    // Host-mediated Intent confirmation dialog
    val pendingIntent by container.pluginIntentBus.pendingIntent.collectAsStateWithLifecycle()
    val installedPluginsForIntent by container.pluginPackageManager.installedPluginsFlow
        .collectAsStateWithLifecycle(initialValue = emptyList())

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
                val displayName = runCatching {
                    context.contentResolver.query(
                        uri,
                        arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    }
                }.getOrNull()?.take(120)
                val text = context.contentResolver.openInputStream(uri)?.use { input ->
                    readBytesWithLimit(input, MAX_IMPORT_BYTES, "حجم فایل انتخاب‌شده بیش از ۱۵ مگابایت است.")
                        .toString(Charsets.UTF_8)
                } ?: ""
                displayName to text
            }
            contentResult.fold(
                onSuccess = { (fileName, text) ->
                    deferred.complete(
                        buildJsonObject {
                            put("selected", true)
                            put("content", text)
                            if (!fileName.isNullOrBlank()) put("fileName", fileName)
                        }
                    )
                },
                onFailure = { err -> deferred.completeExceptionally(err) }
            )
        }
    }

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
                onFailure = { err -> deferred.completeExceptionally(err) }
            )
        }
    }

    LaunchedEffect(pluginId, chatId) {
        if (pluginId == PeykPluginConstants.OFFICIAL_BUILDING_PLUGIN_ID) {
            container.pluginPackageManager.ensureOfficialBuildingPluginInstalled()
        } else if (pluginId == PeykPluginConstants.OFFICIAL_AUTO_PLUGIN_ID) {
            container.pluginPackageManager.ensureOfficialAutoPluginInstalled()
        }
        pluginEntity = container.pluginPackageManager.getPluginById(pluginId)
        if (!chatId.isNullOrBlank()) {
            chatContext = container.chatRepository.getChat(chatId)
            canPublishCard = container.chatRepository.canLocalUserPostInChat(chatId)
        } else {
            chatContext = null
            canPublishCard = false
        }
        loadFinished = true
    }

    val scopeKey = remember(chatId) {
        if (!chatId.isNullOrBlank()) PeykPluginConstants.chatScopeKey(chatId)
        else PeykPluginConstants.PERSONAL_SCOPE_KEY
    }
    val lifecycleController = remember(pluginId) { PluginLifecycleController() }
    val runtimeState by lifecycleController.state.collectAsStateWithLifecycle()
    val latestOnBack by rememberUpdatedState(onBack)

    val hostDelegate = remember(pluginId, chatId, sessionId, cardActionId, canPublishCard) {
        object : PluginHostCapabilityDelegate {
            override suspend fun exportFile(suggestedName: String, mimeType: String, content: String): JsonElement {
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
                    photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                return deferred.await()
            }

            override suspend fun closePlugin() {
                withContext(Dispatchers.Main) { latestOnBack() }
            }

            override fun getEnvironment(): PluginRuntimeEnvironment = PluginRuntimeEnvironment(
                isDarkTheme = latestIsDark,
                chatId = chatId,
                chatType = chatContext?.chatType?.name,
                chatTitle = chatContext?.displayName,
                myRole = chatContext?.myRole?.name,
                sessionId = sessionId,
                cardActionId = cardActionId,
                canPublishCard = canPublishCard,
                sharedStorageMode = "local_chat_scoped"
            )

            override suspend fun publishCard(card: PluginCardPayload): JsonElement {
                val targetChatId = chatId?.takeIf { it.isNotBlank() }
                    ?: return buildJsonObject { put("ok", false); put("error", "گفتگوی فعالی انتخاب نشده است.") }
                val activePlugin = container.pluginPackageManager.getPluginById(pluginId)
                    ?: return buildJsonObject { put("ok", false); put("error", "افزونه نصب نیست.") }
                if (!activePlugin.isEnabled) {
                    return buildJsonObject { put("ok", false); put("error", "افزونه غیرفعال شده است.") }
                }
                val targetChatCheck = container.chatRepository.getChat(targetChatId)
                val isRoomCheck = targetChatCheck?.chatType == ChatType.GROUP || targetChatCheck?.chatType == ChatType.CHANNEL
                if (isRoomCheck && !container.pluginPackageManager.isPluginEnabledInChat(targetChatId, pluginId)) {
                    return buildJsonObject { put("ok", false); put("error", "این افزونه در این گروه/کانال فعال نیست.") }
                }
                val hasCardGrant = container.pluginPermissionManager.hasCapabilityInScope(
                    activePlugin,
                    com.example.plugins.PluginCapability.CARDS_PUBLISH,
                    scopeKey
                )
                if (!hasCardGrant) {
                    return buildJsonObject { put("ok", false); put("error", "مجوز ارسال کارت برای این افزونه فعال نیست.") }
                }
                if (!container.chatRepository.canLocalUserPostInChat(targetChatId)) {
                    return buildJsonObject { put("ok", false); put("error", "اجازه ارسال پیام یا کارت در این کانال/گروه ندارید.") }
                }
                val cleanCard = com.example.plugins.PluginCardValidator.sanitizeAndValidate(card)
                    ?: return buildJsonObject { put("ok", false); put("error", "ساختار کارت افزونه نامعتبر است.") }
                val settings = container.prefsRepository.settingsFlow.first()
                val encodedCard = jsonCodec.encodeToString(cleanCard)
                if (com.example.plugins.PluginUtf8.exceedsLimit(encodedCard, PeykPluginConstants.MAX_CARD_JSON_BYTES)) {
                    return buildJsonObject { put("ok", false); put("error", "حجم اطلاعات کارت بیش از سقف مجاز است.") }
                }
                val now = System.currentTimeMillis()
                val messageId = UUID.randomUUID().toString()
                val entity = MessageEntity(
                    id = messageId,
                    chatId = targetChatId,
                    senderId = "me",
                    senderName = settings.displayName,
                    type = MessageType.PLUGIN_CARD,
                    content = card.title,
                    pluginCardJson = encodedCard,
                    status = MessageStatus.SENT,
                    timestamp = now
                )
                container.chatRepository.saveMessage(entity, incrementUnread = false)
                val targetChat = container.chatRepository.getChat(targetChatId)
                if (targetChatId == "saved_messages") {
                    // Saved messages stay strictly local
                } else if (targetChat?.chatType == ChatType.GROUP || targetChat?.chatType == ChatType.CHANNEL) {
                    container.transportEngine.sendPacket(
                        P2pPacket.GroupMessage(
                            chatId = targetChatId,
                            messageId = messageId,
                            senderId = container.transportEngine.localDeviceId,
                            senderName = settings.displayName,
                            typeName = MessageType.PLUGIN_CARD.name,
                            content = card.title,
                            pluginCardJson = encodedCard,
                            timestamp = now
                        )
                    )
                } else {
                    container.transportEngine.sendDirectPacketOnly(
                        peerId = targetChatId,
                        packet = P2pPacket.TextMessage(
                            messageId = messageId,
                            senderName = settings.displayName,
                            content = card.title,
                            pluginCardJson = encodedCard,
                            timestamp = now
                        )
                    )
                }
                return buildJsonObject { put("ok", true); put("messageId", messageId) }
            }

            override suspend fun sendIntent(intent: PluginIntentEnvelope): JsonElement {
                val res = container.pluginIntentBus.requestUserConfirmationChecked(intent)
                return if (res.isSuccess) {
                    buildJsonObject {
                        put("ok", true)
                        put("intentId", res.getOrNull().orEmpty())
                        put("awaitingUserConfirmation", true)
                    }
                } else {
                    buildJsonObject {
                        put("ok", false)
                        put("error", res.exceptionOrNull()?.message ?: "خطای اعتبارسنجی Intent")
                    }
                }
            }

            override suspend fun receiveIntents(): JsonElement {
                val items = container.pluginIntentBus.consumeInboxForPlugin(pluginId)
                return buildJsonArray {
                    items.forEach { add(jsonCodec.encodeToJsonElement(PluginIntentEnvelope.serializer(), it)) }
                }
            }

            override suspend fun generateQr(text: String, sizePx: Int): JsonElement = withContext(Dispatchers.Default) {
                runCatching {
                    val writer = QRCodeWriter()
                    val matrix = writer.encode(text, BarcodeFormat.QR_CODE, sizePx, sizePx)
                    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
                    try {
                        for (x in 0 until sizePx) {
                            for (y in 0 until sizePx) {
                                bitmap.setPixel(x, y, if (matrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE)
                            }
                        }
                        val out = ByteArrayOutputStream()
                        bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
                        val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                        buildJsonObject {
                            put("ok", true)
                            put("dataUrl", "data:image/png;base64,$b64")
                        }
                    } finally {
                        bitmap.recycle()
                    }
                }.getOrElse { err ->
                    buildJsonObject {
                        put("ok", false)
                        put("error", err.message ?: "خطا در تولید کد QR")
                    }
                }
            }

            override suspend fun shareText(title: String, text: String): JsonElement {
                withContext(Dispatchers.Main) {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, title)
                        putExtra(Intent.EXTRA_TEXT, text)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching {
                        context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
                return buildJsonObject { put("ok", true) }
            }

            override suspend fun showNotification(title: String, body: String): JsonElement {
                val notifCompat = androidx.core.app.NotificationManagerCompat.from(context)
                if (!notifCompat.areNotificationsEnabled()) {
                    return buildJsonObject {
                        put("ok", false)
                        put("error", "مجوز نمایش اعلان در تنظیمات دستگاه غیرفعال است.")
                    }
                }
                val posted = withContext(Dispatchers.Main) {
                    runCatching {
                        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            mgr.createNotificationChannel(
                                NotificationChannel(
                                    PLUGIN_NOTIFICATION_CHANNEL,
                                    "اعلان افزونه‌های پیک",
                                    NotificationManager.IMPORTANCE_DEFAULT
                                )
                            )
                        }
                        val notif = NotificationCompat.Builder(context, PLUGIN_NOTIFICATION_CHANNEL)
                            .setSmallIcon(android.R.drawable.ic_dialog_info)
                            .setContentTitle(title)
                            .setContentText(body)
                            .setAutoCancel(true)
                            .build()
                        mgr.notify((pluginId + title).hashCode(), notif)
                        true
                    }.getOrDefault(false)
                }
                return if (posted) {
                    buildJsonObject { put("ok", true) }
                } else {
                    buildJsonObject { put("ok", false); put("error", "نمایش اعلان ناموفق بود.") }
                }
            }

            override suspend fun triggerHaptic(kind: String): JsonElement {
                val feedbackConst = when (kind.lowercase()) {
                    "heavy", "long_press" -> HapticFeedbackConstants.LONG_PRESS
                    "confirm" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.KEYBOARD_TAP
                    "reject", "error" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
                    else -> HapticFeedbackConstants.KEYBOARD_TAP
                }
                withContext(Dispatchers.Main) {
                    hostView.performHapticFeedback(feedbackConst)
                }
                return buildJsonObject { put("ok", true) }
            }
        }
    }

    val runtime = remember(pluginEntity?.pluginId, pluginEntity?.checksumSha256, retryNonce, scopeKey) {
        pluginEntity?.let { entity ->
            PluginWebViewRuntime(
                plugin = entity,
                permissionManager = container.pluginPermissionManager,
                storageRepository = container.pluginStorageRepository,
                lifecycleController = lifecycleController,
                hostDelegate = hostDelegate,
                scopeKey = scopeKey,
                chatId = chatId,
                sessionId = sessionId,
                sessionManager = container.pluginSessionManager,
                eventBus = container.pluginEventBus,
                taskScheduler = container.pluginTaskScheduler,
                errorLogRepository = container.pluginErrorLogRepository,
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
                        mainHandler.postDelayed(task, 500L)
                    } else {
                        recoveringFromCrash = false
                        lifecycleController.markError(
                            entity.pluginId,
                            "موتور اجرای افزونه متوقف شد (Renderer crash). برای ادامه افزونه را مجدداً باز کنید."
                        )
                    }
                },
                pluginStateProvider = { container.pluginPackageManager.getPluginById(entity.pluginId) }
            )
        }
    }

    // Host-mediated cross-plugin intent confirmation dialog (bound to exact intentId)
    pendingIntent?.let { queued ->
        val envelope = queued.envelope
        val validTargets = remember(installedPluginsForIntent, envelope.sourcePluginId) {
            installedPluginsForIntent.filter { it.isEnabled && it.pluginId != envelope.sourcePluginId }
        }
        val initialTarget = envelope.targetPluginId?.takeIf { tid -> validTargets.any { it.pluginId == tid } }
            ?: validTargets.firstOrNull()?.pluginId
        var selectedTargetId by remember(queued.intentId, initialTarget) {
            mutableStateOf(initialTarget)
        }
        var intentErrorText by remember(queued.intentId) { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { container.pluginIntentBus.dismissPendingIntent(queued.intentId) },
            title = { Text("تأیید ارسال داده بین افزونه‌ها") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("افزونه «${envelope.sourcePluginName.ifBlank { envelope.sourcePluginId }}» قصد دارد داده‌ای از نوع «${envelope.kind}» ارسال کند.")
                    if (envelope.title.isNotBlank()) {
                        Text(envelope.title, fontWeight = FontWeight.Bold)
                    }
                    intentErrorText?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    if (validTargets.isEmpty()) {
                        Text(
                            "هیچ افزونه مقصد فعالی برای دریافت این داده نصب نیست.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        Text("انتخاب افزونه مقصد:", style = MaterialTheme.typography.labelMedium)
                        validTargets.take(5).forEach { target ->
                            val isSelected = selectedTargetId == target.pluginId
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) palette.accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                onClick = {
                                    selectedTargetId = target.pluginId
                                    intentErrorText = null
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(
                                    text = target.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                    Text(
                        "این انتقال فقط با تأیید مستقیم شما انجام می‌شود.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !selectedTargetId.isNullOrBlank(),
                    onClick = {
                        val target = selectedTargetId ?: return@Button
                        ioScope.launch {
                            val approved = container.pluginIntentBus.approvePendingIntentChecked(queued.intentId, target)
                            if (approved.isFailure) {
                                intentErrorText = approved.exceptionOrNull()?.message ?: "تحویل داده مجاز نیست."
                            }
                        }
                    }
                ) { Text("تأیید") }
            },
            dismissButton = {
                TextButton(onClick = { container.pluginIntentBus.dismissPendingIntent(queued.intentId) }) { Text("لغو") }
            }
        )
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
        if (!reloaded) retryNonce++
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
                    val trustTier = PluginTrustTier.fromId(pluginEntity?.trustTier)
                    Column {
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
                            when (trustTier) {
                                PluginTrustTier.OFFICIAL -> Icon(
                                    imageVector = Icons.Filled.Verified,
                                    contentDescription = trustTier.titleFa,
                                    tint = palette.topBarContent,
                                    modifier = Modifier.size(16.dp)
                                )
                                PluginTrustTier.SIGNED -> Icon(
                                    imageVector = Icons.Filled.Info,
                                    contentDescription = trustTier.titleFa,
                                    tint = palette.topBarContent.copy(alpha = 0.9f),
                                    modifier = Modifier.size(16.dp)
                                )
                                PluginTrustTier.UNVERIFIED -> if (pluginEntity != null) {
                                    Icon(
                                        imageVector = Icons.Filled.WarningAmber,
                                        contentDescription = trustTier.titleFa,
                                        tint = palette.topBarContent.copy(alpha = 0.85f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                        val sub = listOfNotNull(
                            chatContext?.displayName?.let { "گفتگو: $it" },
                            sessionId?.let { "جلسه فعال" }
                        ).joinToString(" • ")
                        if (sub.isNotBlank()) {
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.topBarContent.copy(alpha = 0.82f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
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
                .imePadding()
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
                            modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text("در حال بازیابی محیط اجرای افزونه...", maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    } else {
                        key(runtime, retryNonce) {
                            AndroidView(
                                factory = { ctx -> runtime.createWebView(ctx) ?: android.view.View(ctx) },
                                onRelease = { runtime.destroy() },
                                modifier = Modifier.fillMaxSize().testTag("plugin_runtime_webview")
                            )
                        }
                        if (runtimeState.phase == PluginLifecyclePhase.LOADING) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                    Text("در حال اجرای ایمن افزونه...", maxLines = 2, overflow = TextOverflow.Ellipsis)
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
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(52.dp))
            Spacer(modifier = Modifier.height(12.dp))
            Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(modifier = Modifier.height(20.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("بازگشت", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (showRetry) {
                    Button(onClick = onRetry, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), modifier = Modifier.heightIn(min = 48.dp)) {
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
        if (total > maxBytes) throw IllegalArgumentException(errorMessage)
        out.write(buf, 0, read)
    }
    return out.toByteArray()
}

private fun encodeReceiptImageDataUrl(context: Context, uri: Uri): String {
    val rawBytes = context.contentResolver.openInputStream(uri)?.use { input ->
        readBytesWithLimit(input, MAX_RECEIPT_IMAGE_BYTES, "حجم تصویر انتخاب‌شده بیش از ۱۰ مگابایت است.")
    } ?: throw IllegalArgumentException("امکان خواندن تصویر انتخاب‌شده وجود ندارد.")
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IllegalArgumentException("فرمت تصویر پشتیبانی نمی‌شود.")
    val maxDim = max(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
    var sample = 1
    while (maxDim / sample > 960) sample *= 2
    val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: throw IllegalArgumentException("فرمت تصویر پشتیبانی نمی‌شود.")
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
