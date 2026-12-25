package com.example.plugins

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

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
 * Typed, versioned, strictly scoped, opt-in native Event Bus for PEYK plugins.
 * Does NOT execute background JavaScript; queues bounded metadata-only events per
 * authorized plugin with explicit backpressure and rate/loop protection.
 */
class PluginEventBus(
    private val maxBufferedEventsPerPlugin: Int = 50,
    private val maxEventsPerMinutePerPlugin: Int = 120
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val pluginBuffers = ConcurrentHashMap<String, ArrayDeque<PluginEventEnvelope>>()
    private val pluginRateWindows = ConcurrentHashMap<String, ArrayDeque<Long>>()
    private val droppedCounters = ConcurrentHashMap<String, AtomicInteger>()
    private val _liveEvents = MutableSharedFlow<Pair<String, PluginEventEnvelope>>(extraBufferCapacity = 64)
    val liveEvents: SharedFlow<Pair<String, PluginEventEnvelope>> = _liveEvents.asSharedFlow()

    val implementedEventTypes: Set<String> = setOf(
        PluginStandardEventTypes.CHAT_MESSAGE_RECEIVED,
        PluginStandardEventTypes.CHAT_MESSAGE_SENT,
        PluginStandardEventTypes.CHAT_MEMBER_JOINED,
        PluginStandardEventTypes.CHAT_MEMBER_LEFT,
        PluginStandardEventTypes.PEER_CONNECTED,
        PluginStandardEventTypes.PEER_DISCONNECTED,
        PluginStandardEventTypes.SESSION_CREATED,
        PluginStandardEventTypes.SESSION_UPDATED,
        PluginStandardEventTypes.SESSION_ENDED
    )

    fun isSupportedEventType(eventType: String): Boolean =
        eventType in implementedEventTypes

    fun getDroppedEventCount(pluginId: String): Int =
        droppedCounters[pluginId]?.get() ?: 0

    fun publishToPlugin(
        pluginId: String,
        subscribedEvents: Set<String>,
        allowedChatId: String?,
        envelope: PluginEventEnvelope
    ): Boolean {
        if (!isSupportedEventType(envelope.eventType)) return false
        if (envelope.eventType !in subscribedEvents) return false
        if (PluginUtf8.exceedsLimit(envelope.payloadJson, PeykPluginConstants.MAX_EVENT_PAYLOAD_BYTES)) {
            droppedCounters.getOrPut(pluginId) { AtomicInteger(0) }.incrementAndGet()
            return false
        }

        // Strict scope enforcement:
        // - Personal scope (allowedChatId blank) NEVER receives chat-scoped events.
        // - Chat scope only receives events for that exact chatId or global non-chat events.
        val allowed = allowedChatId?.trim().orEmpty()
        val eventChat = envelope.chatId?.trim().orEmpty()
        if (allowed.isEmpty() && eventChat.isNotEmpty()) return false
        if (allowed.isNotEmpty() && eventChat.isNotEmpty() && eventChat != allowed) return false

        // Per-plugin sliding-window rate/loop protection
        val now = System.currentTimeMillis()
        val rateWindow = pluginRateWindows.getOrPut(pluginId) { ArrayDeque() }
        synchronized(rateWindow) {
            while (rateWindow.isNotEmpty() && now - rateWindow.peekFirst()!! > 60_000L) {
                rateWindow.pollFirst()
            }
            if (rateWindow.size >= maxEventsPerMinutePerPlugin) {
                droppedCounters.getOrPut(pluginId) { AtomicInteger(0) }.incrementAndGet()
                return false
            }
            rateWindow.addLast(now)
        }

        // Explicit backpressure — reject new event when full rather than silently losing older ones
        val queue = pluginBuffers.getOrPut(pluginId) { ArrayDeque() }
        synchronized(queue) {
            if (queue.size >= maxBufferedEventsPerPlugin) {
                droppedCounters.getOrPut(pluginId) { AtomicInteger(0) }.incrementAndGet()
                return false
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
        val cleanScope = scopeChatId?.trim().orEmpty()
        synchronized(queue) {
            while (queue.isNotEmpty() && result.size < limit.coerceIn(1, maxBufferedEventsPerPlugin)) {
                val item = queue.pollFirst() ?: break
                val itemChat = item.chatId?.trim().orEmpty()
                val inScope = if (cleanScope.isEmpty()) {
                    itemChat.isEmpty()
                } else {
                    itemChat.isEmpty() || itemChat == cleanScope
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
        pluginRateWindows.remove(pluginId)
        droppedCounters.remove(pluginId)
    }

    fun encodeSubscriptions(events: List<String>): String =
        json.encodeToString(kotlinx.serialization.builtins.ListSerializer(kotlinx.serialization.serializer<String>()), events)

    fun decodeSubscriptions(raw: String): Set<String> =
        runCatching { json.decodeFromString<List<String>>(raw).toSet() }.getOrDefault(emptySet())
}
