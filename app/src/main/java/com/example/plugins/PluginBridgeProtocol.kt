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
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.util.ArrayDeque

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
                val effective = permissionManager.getEffectiveCapabilities(plugin, scopeKey)
                val info = PluginPublicInfo(
                    pluginId = plugin.pluginId,
                    name = plugin.name,
                    description = plugin.description,
                    version = plugin.version,
                    author = plugin.author,
                    apiVersion = PeykPluginConstants.PEYK_PLUGIN_API_VERSION,
                    minPeykApiVersion = plugin.minPeykApiVersion,
                    schemaVersion = plugin.schemaVersion,
                    runtime = plugin.runtime,
                    capabilities = effective.map { it.id },
                    isOfficial = plugin.isOfficial,
                    isTrusted = plugin.isTrusted,
                    trustTier = plugin.trustTier,
                    publisherName = plugin.publisherName,
                    scopeKey = scopeKey,
                    chatId = chatId,
                    sessionId = sessionId
                )
                json.encodeToJsonElement(PluginPublicInfo.serializer(), info)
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

            // --- v1 files / media / lifecycle ---
            "files.export" -> {
                requireCap(PluginCapability.FILES_EXPORT)
                val fileName = params.requireString("fileName")
                val rawMime = params["mimeType"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val mimeType = if (safeMimeRegex.matches(rawMime)) rawMime else "text/plain"
                val content = params.requireString("content")
                require(content.toByteArray(Charsets.UTF_8).size <= 15 * 1024 * 1024) {
                    "حجم فایل خروجی بیش از حد مجاز است."
                }
                hostDelegate.exportFile(sanitizeSuggestedName(fileName), mimeType, content)
            }
            "files.import" -> {
                requireCap(PluginCapability.FILES_IMPORT)
                val mimeTypes = params["mimeTypes"]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    ?.filter { it.isNotBlank() }
                    ?.ifEmpty { listOf("application/json", "text/plain", "text/csv", "*/*") }
                    ?: listOf("application/json", "text/plain", "text/csv", "*/*")
                hostDelegate.importFile(mimeTypes)
            }
            "media.pick" -> {
                requireCap(PluginCapability.MEDIA_PICK)
                hostDelegate.pickImage()
            }
            "lifecycle.close" -> {
                hostDelegate.closePlugin()
                buildJsonObject { put("closing", true) }
            }

            // --- v2 collaborative plugin sessions ---
            "sessions.create" -> {
                requireCap(PluginCapability.SESSION_COLLABORATE)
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
                    json.decodeFromString(PluginSessionConfig.serializer(), plugin.sessionConfigJson)
                }.getOrNull()
                val created = mgr.createSession(
                    pluginId = plugin.pluginId,
                    pluginName = plugin.name,
                    chatId = scopedChatId,
                    title = params["title"]?.jsonPrimitive?.contentOrNull ?: plugin.name,
                    initialStateJson = params["initialState"]?.toString() ?: "{}",
                    minParticipants = sessionCfg?.minParticipants ?: 1,
                    maxParticipants = sessionCfg?.maxParticipants ?: 32,
                    checksumSha256 = plugin.checksumSha256
                )
                json.encodeToJsonElement(com.example.data.local.PluginSessionEntity.serializer(), created)
            }
            "sessions.join" -> {
                requireCap(PluginCapability.SESSION_COLLABORATE)
                val mgr = sessionManager ?: throw IllegalStateException("سرویس جلسات مشارکتی فعال نیست.")
                val targetId = params["sessionId"]?.jsonPrimitive?.contentOrNull ?: sessionId
                    ?: throw IllegalArgumentException("شناسه جلسه مشخص نیست.")
                val joined = mgr.joinSession(targetId, plugin.pluginId)
                    ?: throw IllegalArgumentException("جلسه موردنظر پیدا نشد.")
                json.encodeToJsonElement(com.example.data.local.PluginSessionEntity.serializer(), joined)
            }
            "sessions.leave" -> {
                requireCap(PluginCapability.SESSION_COLLABORATE)
                val mgr = sessionManager ?: throw IllegalStateException("سرویس جلسات مشارکتی فعال نیست.")
                val targetId = params["sessionId"]?.jsonPrimitive?.contentOrNull ?: sessionId
                    ?: throw IllegalArgumentException("شناسه جلسه مشخص نیست.")
                mgr.leaveSession(targetId)
                buildJsonObject { put("left", true) }
            }
            "sessions.get" -> {
                requireCap(PluginCapability.SESSION_COLLABORATE)
                val mgr = sessionManager ?: throw IllegalStateException("سرویس جلسات مشارکتی فعال نیست.")
                val targetId = params["sessionId"]?.jsonPrimitive?.contentOrNull ?: sessionId
                    ?: return JsonNull
                val entity = mgr.getSession(targetId) ?: return JsonNull
                if (entity.pluginId != plugin.pluginId) return JsonNull
                json.encodeToJsonElement(com.example.data.local.PluginSessionEntity.serializer(), entity)
            }
            "sessions.submitAction" -> {
                requireCap(PluginCapability.SESSION_COLLABORATE)
                val mgr = sessionManager ?: throw IllegalStateException("سرویس جلسات مشارکتی فعال نیست.")
                val targetId = params["sessionId"]?.jsonPrimitive?.contentOrNull ?: sessionId
                    ?: throw IllegalArgumentException("شناسه جلسه مشخص نیست.")
                val ok = mgr.submitAction(
                    sessionId = targetId,
                    pluginId = plugin.pluginId,
                    actionType = params["actionType"]?.jsonPrimitive?.contentOrNull ?: "action",
                    payloadJson = params["payload"]?.toString() ?: "{}"
                )
                buildJsonObject { put("sent", ok) }
            }
            "sessions.commitState" -> {
                requireCap(PluginCapability.SESSION_COLLABORATE)
                val mgr = sessionManager ?: throw IllegalStateException("سرویس جلسات مشارکتی فعال نیست.")
                val targetId = params["sessionId"]?.jsonPrimitive?.contentOrNull ?: sessionId
                    ?: throw IllegalArgumentException("شناسه جلسه مشخص نیست.")
                val updated = mgr.commitHostState(targetId, plugin.pluginId, params["state"]?.toString() ?: "{}")
                    ?: throw IllegalStateException("به‌روزرسانی وضعیت فقط توسط میزبان جلسه فعال مجاز است.")
                json.encodeToJsonElement(com.example.data.local.PluginSessionEntity.serializer(), updated)
            }
            "sessions.drainActions" -> {
                requireCap(PluginCapability.SESSION_COLLABORATE)
                val mgr = sessionManager ?: throw IllegalStateException("سرویس جلسات مشارکتی فعال نیست.")
                val targetId = params["sessionId"]?.jsonPrimitive?.contentOrNull ?: sessionId
                    ?: throw IllegalArgumentException("شناسه جلسه مشخص نیست.")
                val limit = (params["limit"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 50).coerceIn(1, 100)
                val actions = mgr.drainPendingActions(targetId, plugin.pluginId, limit)
                buildJsonArray {
                    actions.forEach {
                        add(json.encodeToJsonElement(PluginSessionActionEnvelope.serializer(), it))
                    }
                }
            }
            "sessions.end" -> {
                requireCap(PluginCapability.SESSION_COLLABORATE)
                val mgr = sessionManager ?: throw IllegalStateException("سرویس جلسات مشارکتی فعال نیست.")
                val targetId = params["sessionId"]?.jsonPrimitive?.contentOrNull ?: sessionId
                    ?: throw IllegalArgumentException("شناسه جلسه مشخص نیست.")
                val ended = mgr.endSession(
                    sessionId = targetId,
                    pluginId = plugin.pluginId,
                    resultSummary = params["summary"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    finalStateJson = params["finalState"]?.toString()
                ) ?: throw IllegalStateException("پایان دادن به جلسه فقط توسط میزبان مجاز است.")
                json.encodeToJsonElement(com.example.data.local.PluginSessionEntity.serializer(), ended)
            }

            // --- v2 opt-in scoped event bus ---
            "events.drain" -> {
                requireCap(PluginCapability.EVENTS_SUBSCRIBE)
                val events = eventBus?.drainEvents(plugin.pluginId, chatId, limit = 20).orEmpty()
                buildJsonArray {
                    events.forEach { add(json.encodeToJsonElement(PluginEventEnvelope.serializer(), it)) }
                }
            }

            // --- v2 native interactive plugin card ---
            "cards.publish" -> {
                requireCap(PluginCapability.CARDS_PUBLISH)
                val env = hostDelegate.getEnvironment()
                if (!env.canPublishCard) {
                    throw PluginPermissionException(
                        PluginCapability.CARDS_PUBLISH.id,
                        "در این کانال یا گروه اجازه ارسال کارت افزونه ندارید."
                    )
                }
                val title = params.requireString("title").take(100)
                val details = params["details"]?.jsonArray?.take(8)?.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val k = obj["label"]?.jsonPrimitive?.contentOrNull?.take(40) ?: return@mapNotNull null
                    val v = obj["value"]?.jsonPrimitive?.contentOrNull?.take(80) ?: return@mapNotNull null
                    PluginCardDetail(k, v)
                }.orEmpty()
                val actions = params["actions"]?.jsonArray?.take(3)?.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull?.take(32) ?: return@mapNotNull null
                    val label = obj["label"]?.jsonPrimitive?.contentOrNull?.take(32) ?: return@mapNotNull null
                    val type = obj["actionType"]?.jsonPrimitive?.contentOrNull ?: "open_plugin"
                    val sid = obj["sessionId"]?.jsonPrimitive?.contentOrNull
                    PluginCardAction(id, label, type, sid)
                }.orEmpty()
                val card = PluginCardPayload(
                    pluginId = plugin.pluginId,
                    pluginName = plugin.name,
                    cardType = params["cardType"]?.jsonPrimitive?.contentOrNull?.take(32) ?: "generic",
                    title = title,
                    description = params["description"]?.jsonPrimitive?.contentOrNull?.take(300).orEmpty(),
                    badge = params["badge"]?.jsonPrimitive?.contentOrNull?.take(24),
                    details = details,
                    actions = actions,
                    sessionId = params["sessionId"]?.jsonPrimitive?.contentOrNull ?: sessionId
                )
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
              exportText: function (fileName, content, mimeType) {
                return invoke('files.export', { fileName: fileName, content: content, mimeType: mimeType || 'text/plain' }, 120000);
              },
              importText: function (mimeTypes) {
                return invoke('files.import', { mimeTypes: mimeTypes || ['application/json', 'text/plain', 'text/csv'] }, 120000);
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
