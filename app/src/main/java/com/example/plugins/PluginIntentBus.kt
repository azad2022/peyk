package com.example.plugins

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * Host-mediated, versioned cross-plugin Intent bus.
 * Zero direct storage access between plugins; every cross-plugin transfer requires
 * schema validation AND explicit user confirmation in the host UI.
 */
class PluginIntentBus {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _pendingIntent = MutableStateFlow<PluginIntentEnvelope?>(null)
    val pendingIntent: StateFlow<PluginIntentEnvelope?> = _pendingIntent.asStateFlow()

    private val deliveredInbox = mutableMapOf<String, MutableList<PluginIntentEnvelope>>()

    fun validateIntent(envelope: PluginIntentEnvelope): Result<PluginIntentEnvelope> = runCatching {
        if (envelope.schemaVersion < 1) {
            throw IllegalArgumentException("نسخه اسکیمای Intent نامعتبر است.")
        }
        if (envelope.kind !in PluginStandardIntentKinds.all) {
            throw IllegalArgumentException("نوع داده Intent (${envelope.kind}) پشتیبانی نمی‌شود.")
        }
        if (envelope.sourcePluginId.isBlank()) {
            throw IllegalArgumentException("شناسه افزونه مبدأ الزامی است.")
        }
        if (!envelope.targetPluginId.isNullOrBlank() && envelope.targetPluginId == envelope.sourcePluginId) {
            throw IllegalArgumentException("افزونه نمی‌تواند Intent را برای خودش ارسال کند.")
        }
        val payloadBytes = envelope.payloadJson.toByteArray(Charsets.UTF_8).size
        if (payloadBytes > PeykPluginConstants.MAX_INTENT_PAYLOAD_BYTES) {
            throw IllegalArgumentException("حجم داده ارسالی بیش از سقف مجاز است.")
        }
        // Validate JSON object structure
        json.parseToJsonElement(envelope.payloadJson).jsonObject
        envelope.copy(title = envelope.title.trim().take(100))
    }

    fun requestUserConfirmation(envelope: PluginIntentEnvelope): Result<Unit> {
        val validated = validateIntent(envelope).getOrElse { return Result.failure(it) }
        _pendingIntent.value = validated
        return Result.success(Unit)
    }

    fun approvePendingIntent(targetPluginId: String): PluginIntentEnvelope? {
        val current = _pendingIntent.value ?: return null
        if (targetPluginId.isBlank() || targetPluginId == current.sourcePluginId) {
            return null
        }
        _pendingIntent.value = null
        val finalEnvelope = current.copy(targetPluginId = targetPluginId)
        synchronized(deliveredInbox) {
            val list = deliveredInbox.getOrPut(targetPluginId) { mutableListOf() }
            if (list.size >= 20) list.removeAt(0)
            list.add(finalEnvelope)
        }
        return finalEnvelope
    }

    fun dismissPendingIntent() {
        _pendingIntent.value = null
    }

    fun consumeInboxForPlugin(pluginId: String): List<PluginIntentEnvelope> {
        synchronized(deliveredInbox) {
            val items = deliveredInbox.remove(pluginId) ?: return emptyList()
            return items.toList()
        }
    }

    fun clearForPlugin(pluginId: String) {
        synchronized(deliveredInbox) {
            deliveredInbox.remove(pluginId)
        }
        if (_pendingIntent.value?.sourcePluginId == pluginId || _pendingIntent.value?.targetPluginId == pluginId) {
            _pendingIntent.value = null
        }
    }
}
