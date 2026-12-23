package com.example.plugins

import kotlinx.serialization.Serializable

object PeykPluginConstants {
    const val PLUGIN_PACKAGE_EXTENSION = "peykplugin"
    const val PLUGIN_PACKAGE_MIME = "application/vnd.peyk.plugin+zip"
    const val PLUGIN_SCHEMA_VERSION = 1
    const val PEYK_PLUGIN_API_VERSION = 1
    const val RUNTIME_WEB = "web"

    const val OFFICIAL_BUILDING_PLUGIN_ID = "ir.peyk.building"
    const val OFFICIAL_BUILDING_ASSET_DIR = "plugins/ir.peyk.building"
    const val STARTER_TEMPLATE_PLUGIN_ID = "ir.peyk.template.starter"
    const val STARTER_TEMPLATE_ASSET_DIR = "plugins/starter_template"

    const val VIRTUAL_HOST = "peykplugin.local"
    const val VIRTUAL_ORIGIN = "https://$VIRTUAL_HOST"
    const val WEB_MESSAGE_OBJECT_NAME = "__peykNativeBridge"
    const val SDK_SCRIPT_PATH = "__peyk_sdk/peyk-plugin-sdk.js"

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
}

enum class PluginCapability(
    val id: String,
    val titleFa: String,
    val descriptionFa: String,
    val isSensitive: Boolean
) {
    STORAGE_PRIVATE(
        id = "storage.private",
        titleFa = "فضای ذخیره‌سازی اختصاصی",
        descriptionFa = "ذخیره و خواندن داده‌ها فقط در فضای ایزوله همین افزونه در دستگاه",
        isSensitive = false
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
    );

    companion object {
        private val byId = entries.associateBy { it.id }

        fun fromId(raw: String): PluginCapability? = byId[raw.trim().lowercase()]

        val allIds: Set<String> = byId.keys
    }
}

@Serializable
data class PeykPluginManifest(
    val schemaVersion: Int = PeykPluginConstants.PLUGIN_SCHEMA_VERSION,
    val pluginId: String,
    val name: String,
    val description: String = "",
    val version: String,
    val author: String = "",
    val minPeykApiVersion: Int = PeykPluginConstants.PEYK_PLUGIN_API_VERSION,
    val runtime: String = PeykPluginConstants.RUNTIME_WEB,
    val entryPoint: String = "index.html",
    val capabilities: List<String> = emptyList(),
    val icon: String? = null
)

@Serializable
data class PluginRuntimeEnvironment(
    val platform: String = "android",
    val hostApp: String = "PEYK",
    val apiVersion: Int = PeykPluginConstants.PEYK_PLUGIN_API_VERSION,
    val isDarkTheme: Boolean = false,
    val locale: String = "fa",
    val direction: String = "rtl",
    val offlineOnly: Boolean = true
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
    val isTrusted: Boolean
)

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
    val totalUncompressedBytes: Long
)
