package com.example.plugins

import kotlinx.serialization.Serializable

object PeykPluginConstants {
    const val PLUGIN_PACKAGE_EXTENSION = "peykplugin"
    const val PLUGIN_PACKAGE_MIME = "application/vnd.peyk.plugin+zip"
    const val PLUGIN_SCHEMA_VERSION = 2
    const val LEGACY_PLUGIN_SCHEMA_VERSION = 1
    val SUPPORTED_SCHEMA_VERSIONS = setOf(LEGACY_PLUGIN_SCHEMA_VERSION, PLUGIN_SCHEMA_VERSION)
    const val PEYK_PLUGIN_API_VERSION = 2
    const val RUNTIME_WEB = "web"

    const val OFFICIAL_BUILDING_PLUGIN_ID = "ir.peyk.building"
    const val OFFICIAL_BUILDING_ASSET_DIR = "plugins/ir.peyk.building"
    const val OFFICIAL_AUTO_PLUGIN_ID = "ir.peyk.auto"
    const val OFFICIAL_AUTO_ASSET_DIR = "plugins/ir.peyk.auto"
    const val STARTER_TEMPLATE_PLUGIN_ID = "ir.peyk.template.starter"
    const val STARTER_TEMPLATE_ASSET_DIR = "plugins/starter_template"

    const val VIRTUAL_HOST = "peykplugin.local"
    const val VIRTUAL_ORIGIN = "https://$VIRTUAL_HOST"
    const val WEB_MESSAGE_OBJECT_NAME = "__peykNativeBridge"
    const val SDK_SCRIPT_PATH = "__peyk_sdk/peyk-plugin-sdk.js"
    const val UI_KIT_CSS_PATH = "__peyk_sdk/peyk-ui-kit.css"

    const val MAX_ARCHIVE_BYTES = 10L * 1024L * 1024L
    const val MAX_UNCOMPRESSED_BYTES = 20L * 1024L * 1024L
    const val MAX_ENTRY_COUNT = 120
    const val MAX_MANIFEST_BYTES = 64 * 1024
    const val MAX_ICON_BYTES = 512 * 1024

    const val MAX_COLLECTION_LENGTH = 64
    const val MAX_RECORD_ID_LENGTH = 128
    const val MAX_RECORD_PAYLOAD_BYTES = 512 * 1024
    const val MAX_PLUGIN_STORAGE_BYTES = 15L * 1024L * 1024L
    const val MAX_PLUGIN_RECORD_COUNT = 10_000
    const val MAX_BATCH_OPERATIONS = 500

    const val MAX_BRIDGE_CALLS_PER_MINUTE = 180
    const val MAX_SESSION_STATE_BYTES = 64 * 1024
    const val MAX_SESSION_ACTION_BYTES = 16 * 1024
    const val MAX_CARD_JSON_BYTES = 16 * 1024
    const val MAX_INTENT_PAYLOAD_BYTES = 32 * 1024
    const val MAX_EVENT_PAYLOAD_BYTES = 8 * 1024
    const val MAX_PENDING_TASKS_PER_PLUGIN = 32
    const val MAX_ERROR_LOGS_PER_PLUGIN = 50
    const val MAX_FILE_TRANSFER_BYTES = 15 * 1024 * 1024
    const val BRIDGE_CHUNK_BYTES = 256 * 1024
    const val MAX_SINGLE_BRIDGE_MESSAGE_BYTES = MAX_RECORD_PAYLOAD_BYTES * 2

    val ALLOWED_CARD_ACTION_TYPES = setOf("open_plugin", "open_session")

    const val PERSONAL_SCOPE_KEY = "personal"
    fun chatScopeKey(chatId: String): String = "chat:$chatId"
}

object PluginUtf8 {
    fun byteLength(value: String): Int = value.toByteArray(Charsets.UTF_8).size

    fun exceedsLimit(value: String, maxBytes: Int): Boolean = byteLength(value) > maxBytes

    fun requireWithinLimit(value: String, maxBytes: Int, fieldLabel: String) {
        require(byteLength(value) <= maxBytes) {
            "حجم «$fieldLabel» بیش از سقف مجاز ($maxBytes بایت) است."
        }
    }
}

object PluginCardValidator {
    private val safePluginIdRegex = Regex("^[a-zA-Z0-9][a-zA-Z0-9._-]{2,63}$")
    private val safeActionIdRegex = Regex("^[a-zA-Z0-9._:-]{1,40}$")

    fun sanitizeAndValidate(raw: PluginCardPayload): PluginCardPayload? {
        val pid = raw.pluginId.trim()
        if (!safePluginIdRegex.matches(pid)) return null
        val title = raw.title.trim().take(100)
        if (title.isEmpty()) return null
        val pluginName = raw.pluginName.trim().ifEmpty { pid }.take(64)
        val description = raw.description.trim().take(300)
        val badge = raw.badge?.trim()?.take(24)?.takeIf { it.isNotEmpty() }
        val cardType = raw.cardType.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_").ifEmpty { "generic" }.take(32)
        val details = raw.details.take(8).mapNotNull { d ->
            val k = d.label.trim().take(40)
            val v = d.value.trim().take(80)
            if (k.isEmpty() || v.isEmpty()) null else PluginCardDetail(k, v)
        }
        val actions = raw.actions.take(3).mapNotNull { a ->
            val id = a.id.trim().take(32)
            val label = a.label.trim().take(32)
            val actionType = a.actionType.trim().lowercase()
            if (id.isEmpty() || !safeActionIdRegex.matches(id) || label.isEmpty()) return@mapNotNull null
            if (actionType !in PeykPluginConstants.ALLOWED_CARD_ACTION_TYPES) return@mapNotNull null
            val sid = a.sessionId?.trim()?.take(64)?.takeIf { it.isNotEmpty() }
            PluginCardAction(id = id, label = label, actionType = actionType, sessionId = sid)
        }
        val sessionId = raw.sessionId?.trim()?.take(64)?.takeIf { it.isNotEmpty() }
        return PluginCardPayload(
            pluginId = pid,
            pluginName = pluginName,
            cardType = cardType,
            title = title,
            description = description,
            badge = badge,
            details = details,
            actions = actions,
            sessionId = sessionId,
            createdAt = raw.createdAt
        )
    }
}

enum class PluginTrustTier(
    val id: String,
    val titleFa: String,
    val warningFa: String?
) {
    OFFICIAL(
        id = "OFFICIAL",
        titleFa = "رسمی و تأییدشده",
        warningFa = null
    ),
    SIGNED(
        id = "SIGNED",
        titleFa = "امضاشده توسط توسعه‌دهنده",
        warningFa = "امضای دیجیتال معتبر است؛ مجوزهای درخواستی را پیش از اجرا بررسی کنید."
    ),
    UNVERIFIED(
        id = "UNVERIFIED",
        titleFa = "تأییدنشده",
        warningFa = "این افزونه امضای دیجیتال معتبر ندارد و فقط از منبع مورد اعتماد نصب شود."
    );

    companion object {
        fun fromId(raw: String?): PluginTrustTier =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: UNVERIFIED
    }
}

enum class PluginCapability(
    val id: String,
    val titleFa: String,
    val descriptionFa: String,
    val isSensitive: Boolean,
    val isRoomScoped: Boolean = false
) {
    STORAGE_PRIVATE(
        id = "storage.private",
        titleFa = "فضای ذخیره‌سازی اختصاصی",
        descriptionFa = "ذخیره و خواندن داده‌ها فقط در فضای ایزوله همین افزونه در دستگاه",
        isSensitive = false
    ),
    STORAGE_SHARED(
        id = "storage.shared",
        titleFa = "ذخیره‌سازی محلی محدود به گفتگو",
        descriptionFa = "ذخیره محلی و ایزوله داده‌های مرتبط با یک گفتگو فقط روی همین دستگاه (همگام‌سازی چنددستگاهی از طریق جلسات انجام می‌شود)",
        isSensitive = true,
        isRoomScoped = true
    ),
    FILES_EXPORT(
        id = "files.export",
        titleFa = "خروجی و پشتیبان‌گیری فایل",
        descriptionFa = "ایجاد فایل پشتیبان یا گزارش (JSON/CSV) با تأیید مستقیم کاربر",
        isSensitive = true
    ),
    FILES_IMPORT(
        id = "files.import",
        titleFa = "بازیابی و ورود فایل",
        descriptionFa = "خواندن فایل انتخاب‌شده توسط کاربر برای بازیابی پشتیبان",
        isSensitive = true
    ),
    MEDIA_PICK(
        id = "media.pick",
        titleFa = "انتخاب تصویر یا رسید",
        descriptionFa = "انتخاب تصویر از گالری با انتخابگر بدون‌مجوز اندروید (Photo Picker)",
        isSensitive = true
    ),
    SESSION_COLLABORATE(
        id = "sessions.collaborate",
        titleFa = "جلسات مشارکتی آفلاین",
        descriptionFa = "ایجاد، پیوستن و همگام‌سازی جلسات گروهی P2P با سایر اعضا",
        isSensitive = true,
        isRoomScoped = true
    ),
    EVENTS_SUBSCRIBE(
        id = "events.subscribe",
        titleFa = "دریافت رویدادهای مجاز",
        descriptionFa = "دریافت رویدادهای مشخص‌شده در همان گفتگو بدون دسترسی به سایر چت‌ها",
        isSensitive = true,
        isRoomScoped = true
    ),
    CARDS_PUBLISH(
        id = "cards.publish",
        titleFa = "ارسال کارت تعاملی",
        descriptionFa = "ارسال کارت بومی افزونه در گفتگو با رعایت قوانین دسترسی گروه یا کانال",
        isSensitive = true,
        isRoomScoped = true
    ),
    INTENTS_SEND(
        id = "intents.send",
        titleFa = "ارسال داده به افزونه دیگر",
        descriptionFa = "ارسال ساختاریافته داده به سایر افزونه‌ها با تأیید مستقیم کاربر",
        isSensitive = true
    ),
    INTENTS_RECEIVE(
        id = "intents.receive",
        titleFa = "دریافت داده از افزونه دیگر",
        descriptionFa = "پذیرش داده‌های تأییدشده توسط کاربر از سایر افزونه‌ها",
        isSensitive = false
    ),
    NATIVE_QR_GENERATE(
        id = "native.qr.generate",
        titleFa = "تولید کد QR",
        descriptionFa = "ساخت تصویر QR آفلاین برای اشتراک‌گذاری اطلاعات افزونه",
        isSensitive = false
    ),
    NATIVE_QR_SCAN(
        id = "native.qr.scan",
        titleFa = "اسکن کد QR",
        descriptionFa = "باز کردن اسکنر QR با تأیید کاربر و برگرداندن متن اسکن‌شده",
        isSensitive = true
    ),
    NATIVE_SHARE(
        id = "native.share",
        titleFa = "اشتراک‌گذاری متنی",
        descriptionFa = "ارسال متن یا گزارش از طریق پنجره اشتراک‌گذاری اندروید",
        isSensitive = false
    ),
    NATIVE_NOTIFY(
        id = "native.notify",
        titleFa = "اعلان محلی",
        descriptionFa = "نمایش اعلان محلی آفلاین در دستگاه کاربر",
        isSensitive = false
    ),
    NATIVE_HAPTIC(
        id = "native.haptic",
        titleFa = "بازخورد لرزشی",
        descriptionFa = "ایجاد لرزش کوتاه لمسی برای تعامل بهتر",
        isSensitive = false
    ),
    NATIVE_CAMERA(
        id = "native.camera",
        titleFa = "ثبت عکس با دوربین",
        descriptionFa = "باز کردن دوربین دستگاه فقط با اقدام و تأیید مستقیم کاربر",
        isSensitive = true
    ),
    NATIVE_AUDIO_RECORD(
        id = "native.audio.record",
        titleFa = "ضبط صوت",
        descriptionFa = "ضبط پیام یا یادداشت صوتی فقط با اجازه صریح کاربر",
        isSensitive = true
    ),
    TASKS_SCHEDULE(
        id = "tasks.schedule",
        titleFa = "وظایف و یادآورهای زمان‌بندی‌شده",
        descriptionFa = "ثبت یادآورهای محدود آفلاین و صف ارسال مجدد",
        isSensitive = false
    );

    companion object {
        private val byId = entries.associateBy { it.id }

        fun fromId(raw: String): PluginCapability? = byId[raw.trim().lowercase()]

        val allIds: Set<String> = byId.keys
    }
}

@Serializable
data class PluginPublisherInfo(
    val id: String = "",
    val name: String = "",
    val publicKeyBase64: String? = null
)

@Serializable
data class PluginSignatureInfo(
    val algorithm: String = "SHA256withECDSA",
    val valueBase64: String = "",
    val keyId: String? = null
)

@Serializable
data class PluginContributions(
    val groupTools: List<String> = emptyList(),
    val channelTools: List<String> = emptyList(),
    val cardTypes: List<String> = emptyList(),
    val intentKinds: List<String> = emptyList()
)

@Serializable
data class PluginSessionConfig(
    val supported: Boolean = false,
    val minParticipants: Int = 1,
    val maxParticipants: Int = 32,
    val hostAuthoritative: Boolean = true
)

@Serializable
data class PluginResourceLimits(
    val maxStorageBytes: Long = PeykPluginConstants.MAX_PLUGIN_STORAGE_BYTES,
    val maxRecords: Int = PeykPluginConstants.MAX_PLUGIN_RECORD_COUNT,
    val maxBridgeCallsPerMinute: Int = PeykPluginConstants.MAX_BRIDGE_CALLS_PER_MINUTE,
    val maxPendingTasks: Int = PeykPluginConstants.MAX_PENDING_TASKS_PER_PLUGIN
)

@Serializable
data class PeykPluginManifest(
    val schemaVersion: Int = PeykPluginConstants.LEGACY_PLUGIN_SCHEMA_VERSION,
    val pluginId: String,
    val name: String,
    val description: String = "",
    val version: String,
    val author: String = "",
    val minPeykApiVersion: Int = 1,
    val sdkVersion: Int = 1,
    val runtime: String = PeykPluginConstants.RUNTIME_WEB,
    val entryPoint: String = "index.html",
    val capabilities: List<String> = emptyList(),
    val icon: String? = null,
    val publisher: PluginPublisherInfo? = null,
    val signature: PluginSignatureInfo? = null,
    val contributions: PluginContributions? = null,
    val events: List<String> = emptyList(),
    val session: PluginSessionConfig? = null,
    val resourceLimits: PluginResourceLimits? = null
)

@Serializable
data class PluginRuntimeEnvironment(
    val platform: String = "android",
    val hostApp: String = "PEYK",
    val apiVersion: Int = PeykPluginConstants.PEYK_PLUGIN_API_VERSION,
    val isDarkTheme: Boolean = false,
    val locale: String = "fa",
    val direction: String = "rtl",
    val offlineOnly: Boolean = true,
    val chatId: String? = null,
    val chatType: String? = null,
    val chatTitle: String? = null,
    val myRole: String? = null,
    val sessionId: String? = null,
    val cardActionId: String? = null,
    val sharedStorageMode: String = "local_chat_scoped",
    val canPublishCard: Boolean = false
)

@Serializable
data class PluginPublicInfo(
    val pluginId: String,
    val name: String,
    val description: String,
    val version: String,
    val author: String,
    val apiVersion: Int,
    val minPeykApiVersion: Int,
    val schemaVersion: Int,
    val runtime: String,
    val capabilities: List<String>,
    val isOfficial: Boolean,
    val isTrusted: Boolean,
    val trustTier: String = PluginTrustTier.UNVERIFIED.id,
    val publisherName: String? = null,
    val scopeKey: String = PeykPluginConstants.PERSONAL_SCOPE_KEY,
    val chatId: String? = null,
    val sessionId: String? = null
)

@Serializable
data class PluginCardDetail(
    val label: String,
    val value: String
)

@Serializable
data class PluginCardAction(
    val id: String,
    val label: String,
    val actionType: String = "open_plugin", // open_plugin, open_session
    val sessionId: String? = null
)

@Serializable
data class PluginCardPayload(
    val pluginId: String,
    val pluginName: String,
    val cardType: String = "generic",
    val title: String,
    val description: String = "",
    val badge: String? = null,
    val details: List<PluginCardDetail> = emptyList(),
    val actions: List<PluginCardAction> = emptyList(),
    val sessionId: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
data class PluginIntentEnvelope(
    val schemaVersion: Int = 1,
    val kind: String, // task, event, expense, contact, document, location, message_ref, form_submission
    val sourcePluginId: String,
    val sourcePluginName: String = "",
    val targetPluginId: String? = null,
    val title: String = "",
    val payloadJson: String = "{}",
    val createdAt: Long = System.currentTimeMillis()
)

object PluginStandardEventTypes {
    const val CHAT_MESSAGE_RECEIVED = "chat.message.received"
    const val CHAT_MESSAGE_SENT = "chat.message.sent"
    const val CHAT_MEMBER_JOINED = "chat.member.joined"
    const val CHAT_MEMBER_LEFT = "chat.member.left"
    const val PEER_CONNECTED = "peer.connected"
    const val PEER_DISCONNECTED = "peer.disconnected"
    const val SESSION_CREATED = "plugin.session.created"
    const val SESSION_UPDATED = "plugin.session.updated"
    const val SESSION_ENDED = "plugin.session.ended"
    const val FILE_RECEIVED = "file.received"

    val all: Set<String> = setOf(
        CHAT_MESSAGE_RECEIVED,
        CHAT_MESSAGE_SENT,
        CHAT_MEMBER_JOINED,
        CHAT_MEMBER_LEFT,
        PEER_CONNECTED,
        PEER_DISCONNECTED,
        SESSION_CREATED,
        SESSION_UPDATED,
        SESSION_ENDED,
        FILE_RECEIVED
    )
}

object PluginStandardIntentKinds {
    const val TASK = "task"
    const val EVENT = "event"
    const val EXPENSE = "expense"
    const val CONTACT = "contact"
    const val DOCUMENT = "document"
    const val LOCATION = "location"
    const val MESSAGE_REF = "message_ref"
    const val FORM_SUBMISSION = "form_submission"

    val all: Set<String> = setOf(
        TASK, EVENT, EXPENSE, CONTACT, DOCUMENT, LOCATION, MESSAGE_REF, FORM_SUBMISSION
    )
}

class PluginSecurityException(message: String) : Exception(message)

class PluginPermissionException(
    val capability: String,
    message: String
) : Exception(message)

data class ValidatedPluginPackage(
    val manifest: PeykPluginManifest,
    val grantedCapabilities: List<PluginCapability>,
    val normalizedEntryPoint: String,
    val normalizedIconPath: String?,
    val checksumSha256: String,
    val entryCount: Int,
    val totalUncompressedBytes: Long,
    val isSignatureValid: Boolean = false,
    val signingDigestSha256: String = checksumSha256
)
