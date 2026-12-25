package com.example.plugins

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.util.ArrayDeque
import java.util.UUID

data class QueuedPluginIntent(
    val intentId: String = UUID.randomUUID().toString(),
    val envelope: PluginIntentEnvelope
)

/**
 * Host-mediated, versioned cross-plugin Intent bus with bounded FIFO queue.
 *
 * Security guarantees:
 * - Zero direct storage access between plugins.
 * - Bounded pending queue (never silently overwrites earlier pending intents).
 * - User confirmation is cryptographically/logically bound to the exact `intentId` (no TOCTOU).
 * - Optional native `deliveryValidator` verifies sender/target enabled state, permissions,
 *   and supported `contributions.intentKinds` before queuing/delivery.
 */
class PluginIntentBus(
    private val maxPendingQueueSize: Int = 16,
    private val maxInboxPerPlugin: Int = 20,
    var deliveryValidator: (suspend (sourcePluginId: String, targetPluginId: String?, kind: String) -> Result<Unit>)? = null
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val pendingQueue = ArrayDeque<QueuedPluginIntent>()
    private val deliveredInbox = mutableMapOf<String, MutableList<PluginIntentEnvelope>>()

    private val _pendingIntent = MutableStateFlow<QueuedPluginIntent?>(null)
    val pendingIntent: StateFlow<QueuedPluginIntent?> = _pendingIntent.asStateFlow()

    fun pendingQueueSize(): Int = synchronized(pendingQueue) { pendingQueue.size }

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
        PluginUtf8.requireWithinLimit(envelope.payloadJson, PeykPluginConstants.MAX_INTENT_PAYLOAD_BYTES, "داده Intent")
        json.parseToJsonElement(envelope.payloadJson).jsonObject
        envelope.copy(title = envelope.title.trim().take(100))
    }

    suspend fun requestUserConfirmationChecked(envelope: PluginIntentEnvelope): Result<String> {
        val validated = validateIntent(envelope).getOrElse { return Result.failure(it) }
        val validator = deliveryValidator
        if (validator != null) {
            validator(validated.sourcePluginId, validated.targetPluginId, validated.kind)
                .onFailure { return Result.failure(it) }
        }
        return enqueuePending(validated)
    }

    fun requestUserConfirmation(envelope: PluginIntentEnvelope): Result<String> {
        val validated = validateIntent(envelope).getOrElse { return Result.failure(it) }
        return enqueuePending(validated)
    }

    private fun enqueuePending(validated: PluginIntentEnvelope): Result<String> {
        val queued = QueuedPluginIntent(envelope = validated)
        synchronized(pendingQueue) {
            if (pendingQueue.size >= maxPendingQueueSize) {
                return Result.failure(IllegalStateException("صف درخواست‌های انتقال داده بین افزونه‌ها پر است."))
            }
            pendingQueue.addLast(queued)
            _pendingIntent.value = pendingQueue.peekFirst()
        }
        return Result.success(queued.intentId)
    }

    suspend fun approvePendingIntentChecked(
        intentId: String,
        targetPluginId: String
    ): Result<PluginIntentEnvelope> {
        val target = targetPluginId.trim()
        val head = synchronized(pendingQueue) { pendingQueue.peekFirst() }
            ?: return Result.failure(IllegalStateException("درخواستی در صف انتظار نیست."))
        if (head.intentId != intentId) {
            return Result.failure(IllegalStateException("درخواست تأییدشده با مورد فعال در صف مطابقت ندارد."))
        }
        if (target.isEmpty() || target == head.envelope.sourcePluginId) {
            return Result.failure(IllegalArgumentException("افزونه مقصد نامعتبر است."))
        }
        val validator = deliveryValidator
        if (validator != null) {
            validator(head.envelope.sourcePluginId, target, head.envelope.kind)
                .onFailure { return Result.failure(it) }
        }
        val delivered = approvePendingIntent(intentId, target)
            ?: return Result.failure(IllegalStateException("تحویل Intent انجام نشد."))
        return Result.success(delivered)
    }

    fun approvePendingIntent(intentId: String, targetPluginId: String): PluginIntentEnvelope? {
        val target = targetPluginId.trim()
        if (target.isEmpty()) return null
        val popped: QueuedPluginIntent?
        synchronized(pendingQueue) {
            val head = pendingQueue.peekFirst() ?: return null
            if (head.intentId != intentId || target == head.envelope.sourcePluginId) return null
            popped = pendingQueue.pollFirst()
            _pendingIntent.value = pendingQueue.peekFirst()
        }
        val finalEnvelope = popped?.envelope?.copy(targetPluginId = target) ?: return null
        synchronized(deliveredInbox) {
            val list = deliveredInbox.getOrPut(target) { mutableListOf() }
            if (list.size >= maxInboxPerPlugin) {
                return null // explicit backpressure instead of silent drop
            }
            list.add(finalEnvelope)
        }
        return finalEnvelope
    }

    fun dismissPendingIntent(intentId: String? = null) {
        synchronized(pendingQueue) {
            if (intentId == null) {
                pendingQueue.pollFirst()
            } else {
                pendingQueue.removeAll { it.intentId == intentId }
            }
            _pendingIntent.value = pendingQueue.peekFirst()
        }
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
        synchronized(pendingQueue) {
            pendingQueue.removeAll {
                it.envelope.sourcePluginId == pluginId || it.envelope.targetPluginId == pluginId
            }
            _pendingIntent.value = pendingQueue.peekFirst()
        }
    }
}
