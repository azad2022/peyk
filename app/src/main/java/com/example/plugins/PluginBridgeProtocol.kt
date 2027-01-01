package com.example.plugins

import com.example.data.local.InstalledPluginEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Host-side bridge delegate for interactive native capabilities and messenger features.
 * Default implementations keep v1 callers/tests 100% source-compatible.
 */
interface PluginHostCapabilityDelegate {
    suspend fun exportFile(suggestedName: String, mimeType: String, content: String): JsonElement
    suspend fun importFile(mimeTypes: List<String>): JsonElement
    suspend fun pickImage(): JsonElement
    suspend fun closePlugin()
    fun getEnvironment(): PluginRuntimeEnvironment

    // SDK v2 optional native & ecosystem hooks
    suspend fun publishCard(card: PluginCardPayload): JsonElement =
        buildJsonObject { put("ok", false); put("error", "ارسال کارت در این صفحه فعال نیست.") }
    suspend fun sendIntent(intent: PluginIntentEnvelope): JsonElement =
        buildJsonObject { put("ok", false); put("error", "ارسال Intent در این صفحه فعال نیست.") }
    suspend fun receiveIntents(): JsonElement = buildJsonArray { }
    suspend fun generateQr(text: String, sizePx: Int): JsonElement =
        buildJsonObject { put("ok", false); put("error", "تولید QR در دسترس نیست.") }
    suspend fun scanQr(): JsonElement =
        buildJsonObject { put("ok", false); put("error", "اسکن QR در دسترس نیست.") }
    suspend fun shareText(title: String, text: String): JsonElement =
        buildJsonObject { put("ok", false); put("error", "اشتراک‌گذاری در دسترس نیست.") }
    suspend fun showNotification(title: String, body: String): JsonElement =
        buildJsonObject { put("ok", false); put("error", "اعلان محلی در دسترس نیست.") }
    suspend fun triggerHaptic(kind: String): JsonElement =
        buildJsonObject { put("ok", true) }
    suspend fun captureCamera(): JsonElement =
        buildJsonObject { put("ok", false); put("error", "دوربین در دسترس نیست.") }
    suspend fun recordAudio(maxDurationSec: Int): JsonElement =
        buildJsonObject { put("ok", false); put("error", "ضبط صوت در دسترس نیست.") }
}

/**
 * Structured JSON RPC dispatcher for the public `window.PeykPlugin` API (v1 + v2).
 * Enforces scoped capabilities, rate limiting, quota bounds, and error logging.
 */
class PluginBridgeDispatcher(
    private val plugin: InstalledPluginEntity,
    private val permissionManager: PluginPermissionManager,
    private val storageRepository: PluginStorageRepository,
    private val hostDelegate: PluginHostCapabilityDelegate,
    private val scopeKey: String = PeykPluginConstants.PERSONAL_SCOPE_KEY,
    private val chatId: String? = null,
    private val sessionId: String? = null,
    private val sessionManager: PluginSessionManager? = null,
    private val eventBus: PluginEventBus? = null,
    private val taskScheduler: PluginTaskScheduler? = null,
    private val errorLogRepository: PluginErrorLogRepository? = null,
    private val pluginStateProvider: (suspend () -> InstalledPluginEntity?)? = null
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val callTimestamps = ArrayDeque<Long>()

    private class PendingExportTransfer(
        val fileName: String,
        val mimeType: String,
        val expectedBytes: Int?,
        val expectedSha256: String?,
        val createdAtMs: Long = System.currentTimeMillis(),
        val buffer: ByteArrayOutputStream = ByteArrayOutputStream(),
        var nextIndex: Int = 0
    )

    private class PendingImportTransfer(
        val utf8Bytes: ByteArray,
        val sha256: String,
        val createdAtMs: Long = System.currentTimeMillis()
    )

    private val pendingExports = ConcurrentHashMap<String, PendingExportTransfer>()
    private val pendingImports = ConcurrentHashMap<String, PendingImportTransfer>()
    private val transferTtlMs = 5L * 60L * 1000L

    fun clearPendingTransfers() {
        pendingExports.clear()
        pendingImports.clear()
    }

    private fun pruneExpiredTransfers() {
        val now = System.currentTimeMillis()
        pendingExports.entries.removeIf { now - it.value.createdAtMs > transferTtlMs }
        pendingImports.entries.removeIf { now - it.value.createdAtMs > transferTtlMs }
    }

    private fun checkRateLimit() {
        val maxCalls = runCatching {
            json.decodeFromString(PluginResourceLimits.serializer(), plugin.resourceLimitsJson).maxBridgeCallsPerMinute
        }.getOrDefault(PeykPluginConstants.MAX_BRIDGE_CALLS_PER_MINUTE)
            .coerceIn(30, 600)
        val now = System.currentTimeMillis()
        synchronized(callTimestamps) {
            while (callTimestamps.isNotEmpty() && now - callTimestamps.peekFirst()!! > 60_000L) {
                callTimestamps.pollFirst()
            }
            if (callTimestamps.size >= maxCalls) {
                throw IllegalStateException("تعداد درخواست‌های افزونه بیش از سقف مجاز در دقیقه است.")
            }
            callTimestamps.addLast(now)
        }
    }

    suspend fun handleRequest(rawMessage: String): String {
        val requestId: String
        val method: String
        val params: JsonObject

        try {
            val root = json.parseToJsonElement(rawMessage).jsonObject
            requestId = root["id"]?.jsonPrimitive?.contentOrNull
                ?: return errorJson("unknown", "INVALID_REQUEST", "شناسه درخواست نامعتبر است.")
            method = root["method"]?.jsonPrimitive?.contentOrNull
                ?: return errorJson(requestId, "INVALID_REQUEST", "نام متد نامعتبر است.")
            params = root["params"]?.jsonObject ?: JsonObject(emptyMap())
        } catch (e: Exception) {
            errorLogRepository?.recordError(plugin.pluginId, "bridge", "INVALID_JSON", "درخواست JSON نامعتبر")
            return errorJson("unknown", "INVALID_JSON", "درخواست JSON نامعتبر است.")
        }

        return try {
            checkRateLimit()
            val result: JsonElement = dispatchMethod(method, params)
            buildJsonObject {
                put("id", requestId)
                put("ok", true)
                put("result", result)
            }.toString()
        } catch (e: PluginPermissionException) {
            errorLogRepository?.recordError(plugin.pluginId, "bridge", "PERMISSION_DENIED", e.message ?: method)
            errorJson(requestId, "PERMISSION_DENIED", e.message ?: "دسترسی مجاز نیست.")
        } catch (e: IllegalArgumentException) {
            errorJson(requestId, "INVALID_ARGUMENT", e.message ?: "پارامتر نامعتبر است.")
        } catch (e: IllegalStateException) {
            errorLogRepository?.recordError(plugin.pluginId, "bridge", "RATE_OR_STATE", e.message ?: method)
            errorJson(requestId, "LIMIT_EXCEEDED", e.message ?: "محدودیت منابع افزونه.")
        } catch (e: Exception) {
            errorLogRepository?.recordError(plugin.pluginId, "bridge", "RUNTIME_ERROR", e.message ?: method)
            errorJson(requestId, "RUNTIME_ERROR", e.message ?: "خطای داخلی در اجرای عملیات افزونه.")
        }
    }

    private suspend fun activePlugin(): InstalledPluginEntity {
        return pluginStateProvider?.invoke() ?: plugin
    }

    private suspend fun requireCap(cap: PluginCapability) {
        permissionManager.requireCapabilityInScope(activePlugin(), cap, scopeKey)
    }

    private fun sharedCollectionName(collection: String): String {
        val activeChat = chatId?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("ذخیره‌سازی مشترک فقط در محدوده یک گفتگو در دسترس است.")
        // Short SHA-256 hash guarantees two distinct chatIds sharing a prefix never collide
        val chatHash = PluginArchiveSecurity.sha256Hex(activeChat.toByteArray(Charsets.UTF_8)).take(12)
        val safeCol = collection.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(45)
        return "sh_${chatHash}_${safeCol}".take(PeykPluginConstants.MAX_COLLECTION_LENGTH)
    }

    private suspend fun dispatchMethod(method: String, params: JsonObject): JsonElement {
        return when (method) {
            "getInfo" -> {
                val current = activePlugin()
                val effective = permissionManager.getEffectiveCapabilities(current, scopeKey)
                val info = PluginPublicInfo(
                    pluginId = current.pluginId,
                    name = current.name,
                    description = current.description,
                    version = current.version,
                    author = current.author,
                    apiVersion = PeykPluginConstants.PEYK_PLUGIN_API_VERSION,
                    minPeykApiVersion = current.minPeykApiVersion,
                    schemaVersion = current.schemaVersion,
                    runtime = current.runtime,
                    capabilities = effective.map { it.id },
                    isOfficial = current.isOfficial,
                    isTrusted = current.isTrusted,
                    trustTier = current.trustTier,
                    publisherName = current.publisherName,
                    scopeKey = scopeKey,
                    chatId = chatId,
                    sessionId = sessionId
                )
                val encoded = json.encodeToJsonElement(PluginPublicInfo.serializer(), info).jsonObject
                buildJsonObject {
                    encoded.forEach { (k, v) -> put(k, v) }
                    put("sharedStorageMode", "local_chat_scoped")
                }
            }

            "getEnvironment" -> {
                json.encodeToJsonElement(
                    PluginRuntimeEnvironment.serializer(),
                    hostDelegate.getEnvironment()
                )
            }

            // --- v1 private storage ---
            "storage.get" -> {
                requireCap(PluginCapability.STORAGE_PRIVATE)
                val collection = params.requireString("collection")
                val recordId = params.requireString("recordId")
                val record = storageRepository.getRecord(plugin.pluginId, collection, recordId)
                storageRepository.recordToJson(record)
            }
            "storage.list" -> {
                requireCap(PluginCapability.STORAGE_PRIVATE)
                val collection = params.requireString("collection")
                storageRepository.recordListToJson(storageRepository.listCollection(plugin.pluginId, collection))
            }
            "storage.collections" -> {
                requireCap(PluginCapability.STORAGE_PRIVATE)
                val collections = storageRepository.listCollections(plugin.pluginId)
                buildJsonArray { collections.forEach { add(JsonPrimitive(it)) } }
            }
            "storage.set" -> {
                requireCap(PluginCapability.STORAGE_PRIVATE)
                val collection = params.requireString("collection")
                val recordId = params.requireString("recordId")
                val payload = params["payload"] ?: JsonNull
                storageRepository.recordToJson(storageRepository.setRecord(plugin.pluginId, collection, recordId, payload))
            }
            "storage.delete" -> {
                requireCap(PluginCapability.STORAGE_PRIVATE)
                storageRepository.deleteRecord(plugin.pluginId, params.requireString("collection"), params.requireString("recordId"))
                buildJsonObject { put("deleted", true) }
            }
            "storage.clearCollection" -> {
                requireCap(PluginCapability.STORAGE_PRIVATE)
                storageRepository.clearCollection(plugin.pluginId, params.requireString("collection"))
                buildJsonObject { put("cleared", true) }
            }
            "storage.clearAll" -> {
                requireCap(PluginCapability.STORAGE_PRIVATE)
                storageRepository.clearPluginData(plugin.pluginId)
                buildJsonObject { put("cleared", true) }
            }
            "storage.batch" -> {
                requireCap(PluginCapability.STORAGE_PRIVATE)
                val upserts = params["upserts"]?.jsonArray?.map { el ->
                    val obj = el.jsonObject
                    PluginBatchUpsertItem(
                        collection = obj.requireString("collection"),
                        recordId = obj.requireString("recordId"),
                        payload = obj["payload"] ?: JsonNull
                    )
                } ?: emptyList()
                val deletes = params["deletes"]?.jsonArray?.map { el ->
                    val obj = el.jsonObject
                    PluginBatchDeleteItem(
                        collection = obj.requireString("collection"),
                        recordId = obj.requireString("recordId")
                    )
                } ?: emptyList()
                val clears = params["clearCollections"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
                storageRepository.applyBatch(plugin.pluginId, PluginBatchRequest(upserts, deletes, clears))
                buildJsonObject {
                    put("applied", true)
                    put("upserts", upserts.size)
                    put("deletes", deletes.size)
                }
            }
            "storage.exportBackup" -> {
                requireCap(PluginCapability.STORAGE_PRIVATE)
                buildJsonObject { put("json", storageRepository.exportBackupJson(plugin.pluginId)) }
            }
            "storage.importBackup" -> {
                requireCap(PluginCapability.STORAGE_PRIVATE)
                val count = storageRepository.importBackupJson(plugin.pluginId, params.requireString("json"))
                buildJsonObject { put("imported", true); put("count", count) }
            }

            // --- v2 room-scoped shared storage ---
            "sharedStorage.get" -> {
                requireCap(PluginCapability.STORAGE_SHARED)
                val col = sharedCollectionName(params.requireString("collection"))
                storageRepository.recordToJson(storageRepository.getRecord(plugin.pluginId, col, params.requireString("recordId")))
            }
            "sharedStorage.list" -> {
                requireCap(PluginCapability.STORAGE_SHARED)
                val col = sharedCollectionName(params.requireString("collection"))
                storageRepository.recordListToJson(storageRepository.listCollection(plugin.pluginId, col))
            }
            "sharedStorage.set" -> {
                requireCap(PluginCapability.STORAGE_SHARED)
                val col = sharedCollectionName(params.requireString("collection"))
                val rec = storageRepository.setRecord(plugin.pluginId, col, params.requireString("recordId"), params["payload"] ?: JsonNull)
                storageRepository.recordToJson(rec)
            }
            "sharedStorage.delete" -> {
                requireCap(PluginCapability.STORAGE_SHARED)
                val col = sharedCollectionName(params.requireString("collection"))
                storageRepository.deleteRecord(plugin.pluginId, col, params.requireString("recordId"))
                buildJsonObject { put("deleted", true) }
            }

            // --- v1 files / media / lifecycle (with chunked transfer support) ---
            "files.export" -> {
                requireCap(PluginCapability.FILES_EXPORT)
                val fileName = params.requireString("fileName")
                val rawMime = params["mimeType"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val mimeType = if (safeMimeRegex.matches(rawMime)) rawMime else "text/plain"
                val content = params.requireString("content")
                PluginUtf8.requireWithinLimit(content, PeykPluginConstants.MAX_FILE_TRANSFER_BYTES, "فایل خروجی")
                hostDelegate.exportFile(sanitizeSuggestedName(fileName), mimeType, content)
            }
            "files.exportBegin" -> {
                requireCap(PluginCapability.FILES_EXPORT)
                pruneExpiredTransfers()
                if (pendingExports.size >= 4) {
                    throw IllegalStateException("تعداد انتقال‌های هم‌زمان فایل بیش از سقف مجاز است.")
                }
                val fileName = sanitizeSuggestedName(params.requireString("fileName"))
                val rawMime = params["mimeType"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val mimeType = if (safeMimeRegex.matches(rawMime)) rawMime else "text/plain"
                val expectedBytes = params["totalBytes"]?.jsonPrimitive?.intOrNull
                if (expectedBytes != null) {
                    require(expectedBytes in 0..PeykPluginConstants.MAX_FILE_TRANSFER_BYTES) {
                        "حجم فایل خروجی بیش از سقف مجاز (${PeykPluginConstants.MAX_FILE_TRANSFER_BYTES} بایت) است."
                    }
                }
                val expectedSha = params["sha256"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase()?.takeIf { it.length == 64 }
                val transferId = "exp_${UUID.randomUUID().toString().take(12)}"
                pendingExports[transferId] = PendingExportTransfer(
                    fileName = fileName,
                    mimeType = mimeType,
                    expectedBytes = expectedBytes,
                    expectedSha256 = expectedSha
                )
                buildJsonObject {
                    put("transferId", transferId)
                    put("chunkBytes", PeykPluginConstants.BRIDGE_CHUNK_BYTES)
                }
            }
            "files.exportChunk" -> {
                requireCap(PluginCapability.FILES_EXPORT)
                pruneExpiredTransfers()
                val transferId = params.requireString("transferId")
                val transfer = pendingExports[transferId]
                    ?: throw IllegalArgumentException("شناسه انتقال خروجی نامعتبر یا منقضی است.")
                val index = params["index"]?.jsonPrimitive?.intOrNull
                    ?: throw IllegalArgumentException("شماره قطعه (index) نامعتبر است.")
                val chunk = params["chunk"]?.jsonPrimitive?.contentOrNull
                    ?: throw IllegalArgumentException("محتوای قطعه نامعتبر است.")
                val chunkBytes = chunk.toByteArray(Charsets.UTF_8)
                require(chunkBytes.size <= PeykPluginConstants.BRIDGE_CHUNK_BYTES) {
                    "حجم هر قطعه بیش از سقف مجاز (${PeykPluginConstants.BRIDGE_CHUNK_BYTES} بایت) است."
                }
                synchronized(transfer) {
                    require(index == transfer.nextIndex) {
                        "ترتیب قطعات فایل نامعتبر است (انتظار: ${transfer.nextIndex})."
                    }
                    require(transfer.buffer.size() + chunkBytes.size <= PeykPluginConstants.MAX_FILE_TRANSFER_BYTES) {
                        pendingExports.remove(transferId)
                        "حجم کل فایل خروجی بیش از سقف مجاز است."
                    }
                    transfer.buffer.write(chunkBytes)
                    transfer.nextIndex += 1
                    buildJsonObject {
                        put("receivedBytes", transfer.buffer.size())
                        put("chunkIndex", index)
                    }
                }
            }
            "files.exportCommit" -> {
                requireCap(PluginCapability.FILES_EXPORT)
                pruneExpiredTransfers()
                val transferId = params.requireString("transferId")
                val transfer = pendingExports.remove(transferId)
                    ?: throw IllegalArgumentException("شناسه انتقال خروجی نامعتبر یا منقضی است.")
                val allBytes = synchronized(transfer) { transfer.buffer.toByteArray() }
                if (transfer.expectedBytes != null && allBytes.size != transfer.expectedBytes) {
                    throw IllegalArgumentException("اندازه نهایی فایل با مقدار اعلام‌شده مطابقت ندارد.")
                }
                if (transfer.expectedSha256 != null) {
                    val actualSha = PluginArchiveSecurity.sha256Hex(allBytes).lowercase()
                    require(actualSha == transfer.expectedSha256) {
                        "مجموعه کنترلی SHA-256 فایل با مقدار اعلام‌شده مطابقت ندارد."
                    }
                }
                val content = String(allBytes, Charsets.UTF_8)
                hostDelegate.exportFile(transfer.fileName, transfer.mimeType, content)
            }
            "files.exportAbort" -> {
                requireCap(PluginCapability.FILES_EXPORT)
                val transferId = params.requireString("transferId")
                pendingExports.remove(transferId)
                buildJsonObject { put("aborted", true) }
            }
            "files.import" -> {
                requireCap(PluginCapability.FILES_IMPORT)
                val mimeTypes = params["mimeTypes"]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    ?.filter { it.isNotBlank() }
                    ?.ifEmpty { listOf("application/json", "text/plain", "text/csv", "*/*") }
                    ?: listOf("application/json", "text/plain", "text/csv", "*/*")
                val raw = hostDelegate.importFile(mimeTypes)
                val obj = raw as? JsonObject
                val content = obj?.get("content")?.jsonPrimitive?.contentOrNull
                if (content != null && PluginUtf8.byteLength(content) > PeykPluginConstants.BRIDGE_CHUNK_BYTES * 2) {
                    throw IllegalStateException("حجم فایل واردشده برای ارسال یکجا بیش از سقف مجاز است؛ از importBegin/importChunk استفاده کنید.")
                }
                raw
            }
            "files.importBegin" -> {
                requireCap(PluginCapability.FILES_IMPORT)
                pruneExpiredTransfers()
                if (pendingImports.size >= 4) {
                    throw IllegalStateException("تعداد انتقال‌های هم‌زمان ورود فایل بیش از سقف مجاز است.")
                }
                val mimeTypes = params["mimeTypes"]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    ?.filter { it.isNotBlank() }
                    ?.ifEmpty { listOf("application/json", "text/plain", "text/csv", "*/*") }
                    ?: listOf("application/json", "text/plain", "text/csv", "*/*")
                val res = hostDelegate.importFile(mimeTypes)
                val obj = res as? JsonObject
                val selected = obj?.get("selected")?.jsonPrimitive?.contentOrNull == "true"
                if (!selected) {
                    buildJsonObject { put("selected", false) }
                } else {
                    val content = obj.get("content")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val fileName = obj.get("fileName")?.jsonPrimitive?.contentOrNull?.take(120)?.takeIf { it.isNotBlank() }
                    val bytes = content.toByteArray(Charsets.UTF_8)
                    require(bytes.size <= PeykPluginConstants.MAX_FILE_TRANSFER_BYTES) {
                        "حجم فایل انتخاب‌شده بیش از سقف مجاز است."
                    }
                    val sha = PluginArchiveSecurity.sha256Hex(bytes)
                    val transferId = "imp_${UUID.randomUUID().toString().take(12)}"
                    pendingImports[transferId] = PendingImportTransfer(utf8Bytes = bytes, sha256 = sha)
                    buildJsonObject {
                        put("selected", true)
                        put("transferId", transferId)
                        put("totalBytes", bytes.size)
                        put("chunkBytes", PeykPluginConstants.BRIDGE_CHUNK_BYTES)
                        put("sha256", sha)
                        if (fileName != null) put("fileName", fileName)
                    }
                }
            }
            "files.importChunk" -> {
                requireCap(PluginCapability.FILES_IMPORT)
                pruneExpiredTransfers()
                val transferId = params.requireString("transferId")
                val transfer = pendingImports[transferId]
                    ?: throw IllegalArgumentException("شناسه انتقال ورود فایل نامعتبر یا منقضی است.")
                val offset = (params["offset"]?.jsonPrimitive?.intOrNull ?: 0).coerceAtLeast(0)
                val requestedLen = (params["length"]?.jsonPrimitive?.intOrNull ?: PeykPluginConstants.BRIDGE_CHUNK_BYTES)
                    .coerceIn(1, PeykPluginConstants.BRIDGE_CHUNK_BYTES)
                val bytes = transfer.utf8Bytes
                if (offset >= bytes.size) {
                    buildJsonObject {
                        put("chunk", "")
                        put("offset", offset)
                        put("nextOffset", bytes.size)
                        put("eof", true)
                    }
                } else {
                    var end = minOf(offset + requestedLen, bytes.size)
                    // Back off if cutting in the middle of a UTF-8 continuation byte (0b10xxxxxx)
                    if (end < bytes.size) {
                        while (end > offset && (bytes[end].toInt() and 0xC0) == 0x80) {
                            end -= 1
                        }
                        if (end == offset) {
                            end = minOf(offset + requestedLen, bytes.size)
                        }
                    }
                    val chunkStr = String(bytes, offset, end - offset, Charsets.UTF_8)
                    buildJsonObject {
                        put("chunk", chunkStr)
                        put("offset", offset)
                        put("nextOffset", end)
                        put("eof", end >= bytes.size)
                    }
                }
            }
            "files.importClose" -> {
                requireCap(PluginCapability.FILES_IMPORT)
                val transferId = params.requireString("transferId")
                pendingImports.remove(transferId)
                buildJsonObject { put("closed", true) }
            }
            "media.pick" -> {
                requireCap(PluginCapability.MEDIA_PICK)
                hostDelegate.pickImage()
            }
            "lifecycle.close" -> {
                clearPendingTransfers()
                hostDelegate.closePlugin()
                buildJsonObject { put("closing", true) }
            }

            // --- v2 collaborative plugin sessions ---
            "sessions.create" -> {
                requireCap(PluginCapability.SESSION_COLLABORATE)
                val current = activePlugin()
                val mgr = sessionManager ?: throw IllegalStateException("سرویس جلسات مشارکتی فعال نیست.")
                val requestedChat = params["chatId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                if (!chatId.isNullOrBlank() && requestedChat != null && requestedChat != chatId) {
                    throw PluginPermissionException(
                        PluginCapability.SESSION_COLLABORATE.id,
                        "افزونه مجاز به ساخت جلسه در گفتگوی دیگر نیست."
                    )
                }
                val scopedChatId = chatId?.takeIf { it.isNotBlank() }
                    ?: if (requestedChat != null) {
                        throw PluginPermissionException(
                            PluginCapability.SESSION_COLLABORATE.id,
                            "برای ساخت جلسه گروهی، افزونه را از داخل همان گفتگو اجرا کنید."
                        )
                    } else ""
                val sessionCfg = runCatching {
                    json.decodeFromString(PluginSessionConfig.serializer(), current.sessionConfigJson)
                }.getOrNull()
                val created = mgr.createSession(
                    pluginId = current.pluginId,
                    pluginName = current.name,
                    chatId = scopedChatId,
                    title = params["title"]?.jsonPrimitive?.contentOrNull ?: current.name,
                    initialStateJson = params["initialState"]?.toString() ?: "{}",
                    minParticipants = sessionCfg?.minParticipants ?: 1,
                    maxParticipants = sessionCfg?.maxParticipants ?: 32,
                    checksumSha256 = current.checksumSha256
                )
                json.encodeToJsonElement(com.example.data.local.PluginSessionEntity.serializer(), created)
            }
            "sessions.acceptInvite" -> {
                requireCap(PluginCapability.SESSION_COLLABORATE)
                val current = activePlugin()
                val mgr = sessionManager ?: throw IllegalStateException("سرویس جلسات مشارکتی فعال نیست.")
                val targetId = params["sessionId"]?.jsonPrimitive?.contentOrNull ?: sessionId
                    ?: throw IllegalArgumentException("شناسه جلسه مشخص نیست.")
                val accepted = mgr.acceptInvite(targetId, current.pluginId, expectedChatId = chatId)
                    ?: throw IllegalArgumentException("دعوت‌نامه معتبر برای این جلسه در این گفتگو پیدا نشد.")
                json.encodeToJsonElement(com.example.data.local.PluginSessionEntity.serializer(), accepted)
            }
            "sessions.declineInvite" -> {
                requireCap(PluginCapability.SESSION_COLLABORATE)
                val current = activePlugin()
                val mgr = sessionManager ?: throw IllegalStateException("سرویس جلسات مشارکتی فعال نیست.")
                val targetId = params["sessionId"]?.jsonPrimitive?.contentOrNull ?: sessionId
                    ?: throw IllegalArgumentException("شناسه جلسه مشخص نیست.")
                val ok = mgr.declineInvite(targetId, current.pluginId, expectedChatId = chatId)
                buildJsonObject { put("declined", ok) }
            }
            "sessions.join" -> {
                requireCap(PluginCapability.SESSION_COLLABORATE)
                val current = activePlugin()
                val mgr = sessionManager ?: throw IllegalStateException("سرویس جلسات مشارکتی فعال نیست.")
                val targetId = params["sessionId"]?.jsonPrimitive?.contentOrNull ?: sessionId
                    ?: throw IllegalArgumentException("شناسه جلسه مشخص نیست.")
                val joined = mgr.joinSession(targetId, current.pluginId, expectedChatId = chatId)
                    ?: throw IllegalArgumentException("جلسه موردنظر در این گفتگو پیدا نشد یا مجاز نیست.")
                json.encodeToJsonElement(com.example.data.local.PluginSessionEntity.serializer(), joined)
            }
            "sessions.leave" -> {
                requireCap(PluginCapability.SESSION_COLLABORATE)
                val current = activePlugin()
                val mgr = sessionManager ?: throw IllegalStateException("سرویس جلسات مشارکتی فعال نیست.")
                val targetId = params["sessionId"]?.jsonPrimitive?.contentOrNull ?: sessionId
                    ?: throw IllegalArgumentException("شناسه جلسه مشخص نیست.")
                mgr.leaveSession(targetId, pluginId = current.pluginId, expectedChatId = chatId)
                buildJsonObject { put("left", true) }
            }
            "sessions.get" -> {
                requireCap(PluginCapability.SESSION_COLLABORATE)
                val current = activePlugin()
                val mgr = sessionManager ?: throw IllegalStateException("سرویس جلسات مشارکتی فعال نیست.")
                val targetId = params["sessionId"]?.jsonPrimitive?.contentOrNull ?: sessionId
                    ?: return JsonNull
                val entity = mgr.getSessionForScope(targetId, current.pluginId, expectedChatId = chatId) ?: return JsonNull
                json.encodeToJsonElement(com.example.data.local.PluginSessionEntity.serializer(), entity)
            }
            "sessions.submitAction" -> {
                requireCap(PluginCapability.SESSION_COLLABORATE)
                val current = activePlugin()
                val mgr = sessionManager ?: throw IllegalStateException("سرویس جلسات مشارکتی فعال نیست.")
                val targetId = params["sessionId"]?.jsonPrimitive?.contentOrNull ?: sessionId
                    ?: throw IllegalArgumentException("شناسه جلسه مشخص نیست.")
                val ok = mgr.submitAction(
                    sessionId = targetId,
                    pluginId = current.pluginId,
                    actionType = params["actionType"]?.jsonPrimitive?.contentOrNull ?: "action",
                    payloadJson = params["payload"]?.toString() ?: "{}",
                    expectedChatId = chatId
                )
                buildJsonObject { put("sent", ok) }
            }
            "sessions.commitState" -> {
                requireCap(PluginCapability.SESSION_COLLABORATE)
                val current = activePlugin()
                val mgr = sessionManager ?: throw IllegalStateException("سرویس جلسات مشارکتی فعال نیست.")
                val targetId = params["sessionId"]?.jsonPrimitive?.contentOrNull ?: sessionId
                    ?: throw IllegalArgumentException("شناسه جلسه مشخص نیست.")
                val updated = mgr.commitHostState(
                    sessionId = targetId,
                    pluginId = current.pluginId,
                    newStateJson = params["state"]?.toString() ?: "{}",
                    expectedChatId = chatId
                ) ?: throw IllegalStateException("به‌روزرسانی وضعیت فقط توسط میزبان جلسه فعال در این گفتگو مجاز است.")
                json.encodeToJsonElement(com.example.data.local.PluginSessionEntity.serializer(), updated)
            }
            "sessions.drainActions" -> {
                requireCap(PluginCapability.SESSION_COLLABORATE)
                val current = activePlugin()
                val mgr = sessionManager ?: throw IllegalStateException("سرویس جلسات مشارکتی فعال نیست.")
                val targetId = params["sessionId"]?.jsonPrimitive?.contentOrNull ?: sessionId
                    ?: throw IllegalArgumentException("شناسه جلسه مشخص نیست.")
                val limit = (params["limit"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 50).coerceIn(1, 100)
                val actions = mgr.drainPendingActions(targetId, current.pluginId, limit, expectedChatId = chatId)
                buildJsonArray {
                    actions.forEach {
                        add(json.encodeToJsonElement(PluginSessionActionEnvelope.serializer(), it))
                    }
                }
            }
            "sessions.end" -> {
                requireCap(PluginCapability.SESSION_COLLABORATE)
                val current = activePlugin()
                val mgr = sessionManager ?: throw IllegalStateException("سرویس جلسات مشارکتی فعال نیست.")
                val targetId = params["sessionId"]?.jsonPrimitive?.contentOrNull ?: sessionId
                    ?: throw IllegalArgumentException("شناسه جلسه مشخص نیست.")
                val ended = mgr.endSession(
                    sessionId = targetId,
                    pluginId = current.pluginId,
                    resultSummary = params["summary"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    finalStateJson = params["finalState"]?.toString(),
                    expectedChatId = chatId
                ) ?: throw IllegalStateException("پایان دادن به جلسه فقط توسط میزبان مجاز است.")
                json.encodeToJsonElement(com.example.data.local.PluginSessionEntity.serializer(), ended)
            }

            // --- v2 opt-in scoped event bus ---
            "events.drain" -> {
                requireCap(PluginCapability.EVENTS_SUBSCRIBE)
                val current = activePlugin()
                val events = eventBus?.drainEvents(current.pluginId, chatId, limit = 20).orEmpty()
                buildJsonArray {
                    events.forEach { add(json.encodeToJsonElement(PluginEventEnvelope.serializer(), it)) }
                }
            }

            // --- v2 native interactive plugin card ---
            "cards.publish" -> {
                requireCap(PluginCapability.CARDS_PUBLISH)
                val current = activePlugin()
                val env = hostDelegate.getEnvironment()
                if (!env.canPublishCard) {
                    throw PluginPermissionException(
                        PluginCapability.CARDS_PUBLISH.id,
                        "در این کانال یا گروه اجازه ارسال کارت افزونه ندارید."
                    )
                }
                val title = params.requireString("title")
                val details = params["details"]?.jsonArray?.take(8)?.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val k = obj["label"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val v = obj["value"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    PluginCardDetail(k, v)
                }.orEmpty()
                val actions = params["actions"]?.jsonArray?.take(3)?.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val label = obj["label"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val type = obj["actionType"]?.jsonPrimitive?.contentOrNull ?: "open_plugin"
                    val sid = obj["sessionId"]?.jsonPrimitive?.contentOrNull
                    PluginCardAction(id, label, type, sid)
                }.orEmpty()
                val rawCard = PluginCardPayload(
                    pluginId = current.pluginId,
                    pluginName = current.name,
                    cardType = params["cardType"]?.jsonPrimitive?.contentOrNull ?: "generic",
                    title = title,
                    description = params["description"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    badge = params["badge"]?.jsonPrimitive?.contentOrNull,
                    details = details,
                    actions = actions,
                    sessionId = params["sessionId"]?.jsonPrimitive?.contentOrNull ?: sessionId
                )
                val card = PluginCardValidator.sanitizeAndValidate(rawCard)
                    ?: throw IllegalArgumentException("اطلاعات کارت افزونه نامعتبر است.")
                val encodedCard = json.encodeToString(PluginCardPayload.serializer(), card)
                PluginUtf8.requireWithinLimit(encodedCard, PeykPluginConstants.MAX_CARD_JSON_BYTES, "کارت افزونه")
                hostDelegate.publishCard(card)
            }

            // --- v2 host-mediated intents ---
            "intents.send" -> {
                requireCap(PluginCapability.INTENTS_SEND)
                val envelope = PluginIntentEnvelope(
                    schemaVersion = 1,
                    kind = params.requireString("kind"),
                    sourcePluginId = plugin.pluginId,
                    sourcePluginName = plugin.name,
                    targetPluginId = params["targetPluginId"]?.jsonPrimitive?.contentOrNull,
                    title = params["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    payloadJson = params["payload"]?.toString() ?: "{}"
                )
                hostDelegate.sendIntent(envelope)
            }
            "intents.receive" -> {
                requireCap(PluginCapability.INTENTS_RECEIVE)
                hostDelegate.receiveIntents()
            }

            // --- v2 controlled native capabilities ---
            "native.generateQr" -> {
                requireCap(PluginCapability.NATIVE_QR_GENERATE)
                val text = params.requireString("text").take(2048)
                val size = (params["sizePx"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 512).coerceIn(128, 1024)
                hostDelegate.generateQr(text, size)
            }
            "native.scanQr" -> {
                requireCap(PluginCapability.NATIVE_QR_SCAN)
                hostDelegate.scanQr()
            }
            "native.shareText" -> {
                requireCap(PluginCapability.NATIVE_SHARE)
                hostDelegate.shareText(
                    title = params["title"]?.jsonPrimitive?.contentOrNull?.take(80) ?: plugin.name,
                    text = params.requireString("text").take(10_000)
                )
            }
            "native.notify" -> {
                requireCap(PluginCapability.NATIVE_NOTIFY)
                hostDelegate.showNotification(
                    title = params.requireString("title").take(80),
                    body = params["body"]?.jsonPrimitive?.contentOrNull?.take(240).orEmpty()
                )
            }
            "native.haptic" -> {
                requireCap(PluginCapability.NATIVE_HAPTIC)
                hostDelegate.triggerHaptic(params["kind"]?.jsonPrimitive?.contentOrNull ?: "click")
            }
            "native.captureCamera" -> {
                requireCap(PluginCapability.NATIVE_CAMERA)
                hostDelegate.captureCamera()
            }
            "native.recordAudio" -> {
                requireCap(PluginCapability.NATIVE_AUDIO_RECORD)
                val maxSec = (params["maxDurationSec"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 60).coerceIn(5, 180)
                hostDelegate.recordAudio(maxSec)
            }

            // --- v2 bounded tasks / reminders ---
            "tasks.schedule" -> {
                requireCap(PluginCapability.TASKS_SCHEDULE)
                val sched = taskScheduler ?: throw IllegalStateException("صف وظایف در دسترس نیست.")
                val scheduledAt = params["scheduledAt"]?.jsonPrimitive?.longOrNull ?: (System.currentTimeMillis() + 60_000L)
                val manifestTaskLimit = runCatching {
                    json.decodeFromString(PluginResourceLimits.serializer(), plugin.resourceLimitsJson).maxPendingTasks
                }.getOrDefault(PeykPluginConstants.MAX_PENDING_TASKS_PER_PLUGIN)
                    .coerceIn(1, PeykPluginConstants.MAX_PENDING_TASKS_PER_PLUGIN)
                val res = sched.scheduleTask(
                    pluginId = plugin.pluginId,
                    chatId = chatId.orEmpty(),
                    kind = params["kind"]?.jsonPrimitive?.contentOrNull ?: "reminder",
                    dedupKey = params["dedupKey"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    payloadJson = params["payload"]?.toString() ?: "{}",
                    scheduledAtMs = scheduledAt,
                    maxPendingLimit = manifestTaskLimit
                ).getOrThrow()
                json.encodeToJsonElement(com.example.data.local.PluginTaskEntity.serializer(), res)
            }
            "tasks.list" -> {
                requireCap(PluginCapability.TASKS_SCHEDULE)
                val tasks = taskScheduler?.getTasksForPlugin(plugin.pluginId).orEmpty()
                buildJsonArray {
                    tasks.forEach { add(json.encodeToJsonElement(com.example.data.local.PluginTaskEntity.serializer(), it)) }
                }
            }
            "tasks.cancel" -> {
                requireCap(PluginCapability.TASKS_SCHEDULE)
                taskScheduler?.cancelTask(plugin.pluginId, params.requireString("taskId"))
                buildJsonObject { put("cancelled", true) }
            }

            else -> throw IllegalArgumentException("متد «$method» در API نسخه ${PeykPluginConstants.PEYK_PLUGIN_API_VERSION} پیک وجود ندارد.")
        }
    }

    private fun JsonObject.requireString(key: String): String {
        val value = this[key]?.jsonPrimitive?.contentOrNull
        require(!value.isNullOrEmpty()) { "فیلد الزامی «$key» ارسال نشده است." }
        return value
    }

    private val safeMimeRegex = Regex("^[a-zA-Z0-9.+_-]+/[a-zA-Z0-9.+_-]+$")

    private fun sanitizeSuggestedName(raw: String): String {
        val cleaned = raw
            .replace(Regex("[^a-zA-Z0-9._\\-\\u0600-\\u06FF]"), "_")
            .trim()
            .trimStart('.', '_')
        return cleaned.ifEmpty { "peyk_export.txt" }.take(80)
    }

    private fun errorJson(id: String, code: String, message: String): String =
        buildJsonObject {
            put("id", id)
            put("ok", false)
            put(
                "error",
                buildJsonObject {
                    put("code", code)
                    put("message", message)
                }
            )
        }.toString()
}

/**
 * Serves the official `window.PeykPlugin` JavaScript SDK (v1 + v2) over `WebViewAssetLoader`.
 * Communicates strictly via origin-restricted `WebMessageListener` (`__peykNativeBridge`).
 */
object PeykPluginSdkScript {
    const val CSP_POLICY =
        "default-src 'none'; " +
            "script-src 'self'; " +
            "style-src 'self' 'unsafe-inline'; " +
            "img-src 'self' data: blob:; " +
            "font-src 'self'; " +
            "connect-src 'none'; " +
            "frame-src 'none'; " +
            "child-src 'none'; " +
            "object-src 'none'; " +
            "media-src 'none'; " +
            "base-uri 'none'; " +
            "form-action 'none';"

    val JS_SOURCE: String = """
        (function () {
          'use strict';
          if (window.PeykPlugin) return;

          var nativeBridge = window.${PeykPluginConstants.WEB_MESSAGE_OBJECT_NAME};
          var pending = new Map();
          var counter = 0;

          if (nativeBridge && typeof nativeBridge.addEventListener === 'function') {
            nativeBridge.addEventListener('message', function (event) {
              var raw = event && event.data;
              if (typeof raw !== 'string') return;
              var msg;
              try {
                msg = JSON.parse(raw);
              } catch (_) {
                return;
              }
              if (!msg || !msg.id) return;
              var entry = pending.get(msg.id);
              if (!entry) return;
              pending.delete(msg.id);
              clearTimeout(entry.timer);
              if (msg.ok) {
                entry.resolve(msg.result);
              } else {
                var errObj = msg.error || {};
                var err = new Error(errObj.message || 'Plugin API error');
                err.code = errObj.code || 'RUNTIME_ERROR';
                entry.reject(err);
              }
            });
          }

          function invoke(method, params, timeoutMs) {
            return new Promise(function (resolve, reject) {
              if (!nativeBridge || typeof nativeBridge.postMessage !== 'function') {
                var unavail = new Error('پل ارتباطی امن پیک در این WebView در دسترس نیست.');
                unavail.code = 'BRIDGE_UNAVAILABLE';
                reject(unavail);
                return;
              }
              counter += 1;
              var id = 'req_' + counter + '_' + Date.now();
              var wait = typeof timeoutMs === 'number' ? timeoutMs : 30000;
              var timer = setTimeout(function () {
                if (pending.has(id)) {
                  pending.delete(id);
                  var timeoutErr = new Error('زمان پاسخ‌گویی به درخواست پایان یافت: ' + method);
                  timeoutErr.code = 'TIMEOUT';
                  reject(timeoutErr);
                }
              }, wait);
              pending.set(id, { resolve: resolve, reject: reject, timer: timer });
              try {
                nativeBridge.postMessage(JSON.stringify({
                  id: id,
                  method: method,
                  params: params || {}
                }));
              } catch (e) {
                pending.delete(id);
                clearTimeout(timer);
                reject(e);
              }
            });
          }

          var api = {
            apiVersion: ${PeykPluginConstants.PEYK_PLUGIN_API_VERSION},
            getInfo: function () { return invoke('getInfo'); },
            getEnvironment: function () { return invoke('getEnvironment'); },
            storage: {
              get: function (c, id) { return invoke('storage.get', { collection: c, recordId: id }); },
              list: function (c) { return invoke('storage.list', { collection: c }); },
              collections: function () { return invoke('storage.collections'); },
              set: function (c, id, p) { return invoke('storage.set', { collection: c, recordId: id, payload: p }); },
              delete: function (c, id) { return invoke('storage.delete', { collection: c, recordId: id }); },
              clearCollection: function (c) { return invoke('storage.clearCollection', { collection: c }); },
              clearAll: function () { return invoke('storage.clearAll'); },
              batch: function (ops) { return invoke('storage.batch', ops || {}); },
              exportBackup: function () { return invoke('storage.exportBackup'); },
              importBackup: function (j) { return invoke('storage.importBackup', { json: j }); }
            },
            sharedStorage: {
              get: function (c, id) { return invoke('sharedStorage.get', { collection: c, recordId: id }); },
              list: function (c) { return invoke('sharedStorage.list', { collection: c }); },
              set: function (c, id, p) { return invoke('sharedStorage.set', { collection: c, recordId: id, payload: p }); },
              delete: function (c, id) { return invoke('sharedStorage.delete', { collection: c, recordId: id }); }
            },
            sessions: {
              create: function (opts) { return invoke('sessions.create', opts || {}); },
              acceptInvite: function (sessionId) { return invoke('sessions.acceptInvite', { sessionId: sessionId }); },
              declineInvite: function (sessionId) { return invoke('sessions.declineInvite', { sessionId: sessionId }); },
              join: function (sessionId) { return invoke('sessions.join', { sessionId: sessionId }); },
              leave: function (sessionId) { return invoke('sessions.leave', { sessionId: sessionId }); },
              get: function (sessionId) { return invoke('sessions.get', { sessionId: sessionId }); },
              submitAction: function (sessionId, actionType, payload) {
                return invoke('sessions.submitAction', { sessionId: sessionId, actionType: actionType, payload: payload });
              },
              commitState: function (sessionId, state) {
                return invoke('sessions.commitState', { sessionId: sessionId, state: state });
              },
              drainActions: function (sessionId, limit) {
                return invoke('sessions.drainActions', { sessionId: sessionId, limit: limit || 50 });
              },
              end: function (sessionId, summary, finalState) {
                return invoke('sessions.end', { sessionId: sessionId, summary: summary, finalState: finalState });
              }
            },
            events: {
              drain: function () { return invoke('events.drain'); }
            },
            cards: {
              publish: function (card) { return invoke('cards.publish', card || {}); }
            },
            intents: {
              send: function (intent) { return invoke('intents.send', intent || {}); },
              receive: function () { return invoke('intents.receive'); }
            },
            native: {
              generateQr: function (text, sizePx) { return invoke('native.generateQr', { text: text, sizePx: sizePx || 512 }); },
              scanQr: function () { return invoke('native.scanQr', {}, 120000); },
              shareText: function (title, text) { return invoke('native.shareText', { title: title, text: text }); },
              notify: function (title, body) { return invoke('native.notify', { title: title, body: body }); },
              haptic: function (kind) { return invoke('native.haptic', { kind: kind || 'click' }); },
              captureCamera: function () { return invoke('native.captureCamera', {}, 120000); },
              recordAudio: function (maxDurationSec) { return invoke('native.recordAudio', { maxDurationSec: maxDurationSec || 60 }, 180000); }
            },
            tasks: {
              schedule: function (opts) { return invoke('tasks.schedule', opts || {}); },
              list: function () { return invoke('tasks.list'); },
              cancel: function (taskId) { return invoke('tasks.cancel', { taskId: taskId }); }
            },
            files: {
              exportText: async function (fileName, content, mimeType) {
                var text = String(content == null ? '' : content);
                var mime = mimeType || 'text/plain';
                var maxInlineChars = 80000;
                if (text.length <= maxInlineChars) {
                  return invoke('files.export', { fileName: fileName, content: text, mimeType: mime }, 120000);
                }
                var enc = (typeof TextEncoder !== 'undefined') ? new TextEncoder() : null;
                var totalBytes = enc ? enc.encode(text).length : null;
                var beginOpts = { fileName: fileName, mimeType: mime };
                if (totalBytes !== null) beginOpts.totalBytes = totalBytes;
                var session = await invoke('files.exportBegin', beginOpts, 60000);
                var tid = session.transferId;
                var maxChunkBytes = session.chunkBytes || 262144;
                var maxChars = Math.max(4096, Math.floor(maxChunkBytes / 4));
                var pos = 0;
                var idx = 0;
                try {
                  while (pos < text.length) {
                    var end = Math.min(pos + maxChars, text.length);
                    if (end < text.length) {
                      var code = text.charCodeAt(end - 1);
                      if (code >= 0xD800 && code <= 0xDBFF) end -= 1;
                    }
                    if (end <= pos) end = Math.min(pos + 2, text.length);
                    await invoke('files.exportChunk', {
                      transferId: tid,
                      index: idx,
                      chunk: text.slice(pos, end)
                    }, 60000);
                    pos = end;
                    idx += 1;
                  }
                  return await invoke('files.exportCommit', { transferId: tid }, 120000);
                } catch (e) {
                  try { await invoke('files.exportAbort', { transferId: tid }); } catch (_) {}
                  throw e;
                }
              },
              importText: async function (mimeTypes) {
                var types = mimeTypes || ['application/json', 'text/plain', 'text/csv'];
                var meta = await invoke('files.importBegin', { mimeTypes: types }, 120000);
                if (!meta || !meta.selected) return { selected: false };
                var tid = meta.transferId;
                var parts = [];
                var offset = 0;
                try {
                  while (true) {
                    var res = await invoke('files.importChunk', {
                      transferId: tid,
                      offset: offset,
                      length: meta.chunkBytes || 262144
                    }, 60000);
                    parts.push(res.chunk || '');
                    offset = res.nextOffset || 0;
                    if (res.eof) break;
                  }
                  return { selected: true, content: parts.join(''), sha256: meta.sha256, fileName: meta.fileName || null };
                } finally {
                  try { await invoke('files.importClose', { transferId: tid }); } catch (_) {}
                }
              }
            },
            media: {
              pickImage: function () { return invoke('media.pick', {}, 120000); }
            },
            lifecycle: {
              close: function () { return invoke('lifecycle.close'); }
            }
          };

          Object.freeze(api.storage);
          Object.freeze(api.sharedStorage);
          Object.freeze(api.sessions);
          Object.freeze(api.events);
          Object.freeze(api.cards);
          Object.freeze(api.intents);
          Object.freeze(api.native);
          Object.freeze(api.tasks);
          Object.freeze(api.files);
          Object.freeze(api.media);
          Object.freeze(api.lifecycle);
          Object.freeze(api);

          Object.defineProperty(window, 'PeykPlugin', {
            value: api,
            writable: false,
            configurable: false,
            enumerable: true
          });
        })();
    """.trimIndent()
}
