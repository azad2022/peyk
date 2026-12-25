package com.example.plugins

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class PluginEventEnvelope(
    val eventId: String = UUID.randomUUID().toString(),
    val version: Int = 1,
    val eventType: String,
    val chatId: String? = null,
    val payloadJson: String = "{}",
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Typed, versioned, scoped, opt-in native Event Bus for PEYK plugins.
 * Does NOT execute background JavaScript; instead queues bounded events per authorized plugin
 * for delivery when the plugin runtime is active.
 */
class PluginEventBus(
    private val maxBufferedEventsPerPlugin: Int = 50
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val pluginBuffers = ConcurrentHashMap<String, ArrayDeque<PluginEventEnvelope>>()
    private val _liveEvents = MutableSharedFlow<Pair<String, PluginEventEnvelope>>(extraBufferCapacity = 64)
    val liveEvents: SharedFlow<Pair<String, PluginEventEnvelope>> = _liveEvents.asSharedFlow()

    fun isSupportedEventType(eventType: String): Boolean =
        eventType in PluginStandardEventTypes.all

    fun publishToPlugin(
        pluginId: String,
        subscribedEvents: Set<String>,
        allowedChatId: String?,
        envelope: PluginEventEnvelope
    ): Boolean {
        if (!isSupportedEventType(envelope.eventType)) return false
        if (envelope.eventType !in subscribedEvents) return false
        // Strict scope enforcement: chat-scoped events are never leaked to plugins outside that chat
        if (!allowedChatId.isNullOrBlank() && !envelope.chatId.isNullOrBlank() && envelope.chatId != allowedChatId) {
            return false
        }
        val queue = pluginBuffers.getOrPut(pluginId) { ArrayDeque() }
        synchronized(queue) {
            while (queue.size >= maxBufferedEventsPerPlugin) {
                queue.pollFirst()
            }
            queue.addLast(envelope)
        }
        _liveEvents.tryEmit(pluginId to envelope)
        return true
    }

    fun drainEvents(
        pluginId: String,
        scopeChatId: String?,
        limit: Int = 20
    ): List<PluginEventEnvelope> {
        val queue = pluginBuffers[pluginId] ?: return emptyList()
        val result = mutableListOf<PluginEventEnvelope>()
        val skipped = mutableListOf<PluginEventEnvelope>()
        synchronized(queue) {
            while (queue.isNotEmpty() && result.size < limit) {
                val item = queue.pollFirst() ?: break
                val inScope = if (scopeChatId.isNullOrBlank()) {
                    // Personal mode must NEVER drain chat-scoped events from groups/channels
                    item.chatId.isNullOrBlank()
                } else {
                    item.chatId.isNullOrBlank() || item.chatId == scopeChatId
                }
                if (inScope) {
                    result.add(item)
                } else {
                    skipped.add(item)
                }
            }
            skipped.asReversed().forEach { queue.addFirst(it) }
        }
        return result
    }

    fun clearPlugin(pluginId: String) {
        pluginBuffers.remove(pluginId)
    }

    fun encodeSubscriptions(events: List<String>): String =
        json.encodeToString(kotlinx.serialization.builtins.ListSerializer(kotlinx.serialization.serializer<String>()), events)

    fun decodeSubscriptions(raw: String): Set<String> =
        runCatching { json.decodeFromString<List<String>>(raw).toSet() }.getOrDefault(emptySet())
}
