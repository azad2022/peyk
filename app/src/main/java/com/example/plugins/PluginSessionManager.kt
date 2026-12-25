package com.example.plugins

import com.example.data.local.PluginSessionDao
import com.example.data.local.PluginSessionEntity
import com.example.p2p.P2pPacket
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class PluginSessionParticipant(
    val peerId: String,
    val displayName: String,
    val role: String = "PARTICIPANT", // HOST, PARTICIPANT
    val isOnline: Boolean = true,
    val joinedAt: Long = System.currentTimeMillis()
)

sealed interface PluginSessionUpdate {
    data class StateUpdated(val session: PluginSessionEntity) : PluginSessionUpdate
    data class ActionReceived(
        val sessionId: String,
        val pluginId: String,
        val senderPeerId: String,
        val senderName: String,
        val seq: Int,
        val actionType: String,
        val payloadJson: String
    ) : PluginSessionUpdate
    data class Ended(val session: PluginSessionEntity) : PluginSessionUpdate
}

@Serializable
data class PluginSessionActionEnvelope(
    val sessionId: String,
    val pluginId: String,
    val senderPeerId: String,
    val senderName: String,
    val seq: Int,
    val actionType: String,
    val payloadJson: String,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Host-authoritative, offline-first collaborative session engine for PEYK plugins.
 * Completely independent from `GameSessionManager`.
 *
 * Guarantees:
 * - Authenticated `senderPeerId` enforcement against host/actor impersonation.
 * - Restart-safe sequence deduplication per `(sessionId, senderPeerId)`.
 * - Monotonic `stateVersion` assigned strictly by session host.
 * - Bounded host action queue (`drainPendingActions`) so host plugins process guest actions.
 * - Bounded state & action payload sizes and max participant limits.
 * - Reconnect state resync via `PluginSessionSyncRequest`.
 * - Fault isolation via `PluginErrorLogRepository`.
 */
class PluginSessionManager(
    private val sessionDao: PluginSessionDao? = null,
    private val errorLogRepository: PluginErrorLogRepository? = null,
    private val localPeerIdProvider: () -> String,
    private val localDisplayNameProvider: () -> String,
    private val sendPacket: (P2pPacket) -> Unit,
    private val onSessionEvent: ((eventType: String, chatId: String, session: PluginSessionEntity) -> Unit)? = null,
    private val isRoomDismissed: (suspend (chatId: String) -> Boolean)? = null
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val memorySessions = ConcurrentHashMap<String, PluginSessionEntity>()
    private val localSeqCounters = ConcurrentHashMap<String, Int>()
    private val maxParticipantsBySession = ConcurrentHashMap<String, Int>()
    private val pendingActionsBySession = ConcurrentHashMap<String, java.util.ArrayDeque<PluginSessionActionEnvelope>>()
    private val maxPendingActionsPerSession = 100

    private val _updates = MutableSharedFlow<PluginSessionUpdate>(extraBufferCapacity = 64)
    val updates: SharedFlow<PluginSessionUpdate> = _updates.asSharedFlow()

    fun observeActiveSessions(): Flow<List<PluginSessionEntity>> =
        sessionDao?.observeActiveSessions() ?: flowOf(memorySessions.values.filter { it.status == "ACTIVE" })

    fun observeAllSessions(): Flow<List<PluginSessionEntity>> =
        sessionDao?.observeAllSessions() ?: flowOf(memorySessions.values.toList())

    fun observeSessionsForChat(chatId: String): Flow<List<PluginSessionEntity>> =
        sessionDao?.observeSessionsForChat(chatId)
            ?: flowOf(memorySessions.values.filter { it.chatId == chatId })

    suspend fun getSession(sessionId: String): PluginSessionEntity? =
        sessionDao?.getSession(sessionId) ?: memorySessions[sessionId]

    suspend fun getActiveSessions(): List<PluginSessionEntity> =
        sessionDao?.getActiveSessions() ?: memorySessions.values.filter { it.status == "ACTIVE" }

    suspend fun createSession(
        pluginId: String,
        pluginName: String,
        chatId: String,
        title: String,
        initialStateJson: String = "{}",
        minParticipants: Int = 1,
        maxParticipants: Int = 32,
        checksumSha256: String = ""
    ): PluginSessionEntity {
        val safeState = initialStateJson.take(PeykPluginConstants.MAX_SESSION_STATE_BYTES).ifBlank { "{}" }
        val hostId = localPeerIdProvider().ifBlank { "me" }
        val hostName = localDisplayNameProvider().ifBlank { "کاربر پیک" }
        val now = System.currentTimeMillis()
        val sessionId = "ps_${UUID.randomUUID().toString().take(12)}"
        val hostParticipant = listOf(
            PluginSessionParticipant(
                peerId = hostId,
                displayName = hostName,
                role = "HOST",
                isOnline = true,
                joinedAt = now
            )
        )
        val entity = PluginSessionEntity(
            sessionId = sessionId,
            pluginId = pluginId,
            chatId = chatId,
            title = title.trim().ifBlank { pluginName }.take(80),
            hostPeerId = hostId,
            hostName = hostName,
            status = "ACTIVE",
            stateJson = safeState,
            stateVersion = 1,
            lastSeqByPeerJson = "{}",
            participantsJson = encodeParticipants(hostParticipant),
            createdAt = now,
            updatedAt = now
        )
        maxParticipantsBySession[sessionId] = maxParticipants.coerceIn(1, 200)
        persistSession(entity)
        runCatching {
            sendPacket(
                P2pPacket.PluginSessionInvite(
                    sessionId = sessionId,
                    pluginId = pluginId,
                    pluginName = pluginName,
                    chatId = chatId,
                    title = entity.title,
                    hostPeerId = hostId,
                    hostName = hostName,
                    minParticipants = minParticipants.coerceAtLeast(1),
                    maxParticipants = maxParticipants.coerceIn(1, 200),
                    initialStateJson = safeState,
                    checksumSha256 = checksumSha256,
                    timestamp = now
                )
            )
        }
        onSessionEvent?.invoke(PluginStandardEventTypes.SESSION_CREATED, chatId, entity)
        _updates.tryEmit(PluginSessionUpdate.StateUpdated(entity))
        return entity
    }

    suspend fun joinSession(sessionId: String, pluginId: String): PluginSessionEntity? {
        val myId = localPeerIdProvider().ifBlank { "me" }
        val myName = localDisplayNameProvider().ifBlank { "کاربر پیک" }
        val existing = getSession(sessionId) ?: return null
        val updatedParticipants = addOrMarkParticipant(
            raw = existing.participantsJson,
            peerId = myId,
            displayName = myName,
            isOnline = true
        )
        val updated = existing.copy(
            participantsJson = updatedParticipants,
            updatedAt = System.currentTimeMillis()
        )
        persistSession(updated)
        runCatching {
            sendPacket(
                P2pPacket.PluginSessionJoin(
                    sessionId = sessionId,
                    pluginId = pluginId,
                    peerId = myId,
                    peerName = myName,
                    hasPluginInstalled = true,
                    timestamp = System.currentTimeMillis()
                )
            )
            sendPacket(
                P2pPacket.PluginSessionSyncRequest(
                    sessionId = sessionId,
                    pluginId = pluginId,
                    requesterPeerId = myId,
                    knownVersion = existing.stateVersion
                )
            )
        }
        _updates.tryEmit(PluginSessionUpdate.StateUpdated(updated))
        return updated
    }

    suspend fun leaveSession(sessionId: String) {
        val existing = getSession(sessionId) ?: return
        val myId = localPeerIdProvider().ifBlank { "me" }
        val myName = localDisplayNameProvider().ifBlank { "کاربر پیک" }
        val updated = existing.copy(
            participantsJson = markParticipantOnline(existing.participantsJson, myId, false),
            updatedAt = System.currentTimeMillis()
        )
        persistSession(updated)
        runCatching {
            sendPacket(
                P2pPacket.PluginSessionLeave(
                    sessionId = sessionId,
                    pluginId = existing.pluginId,
                    peerId = myId,
                    peerName = myName,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
        _updates.tryEmit(PluginSessionUpdate.StateUpdated(updated))
    }

    suspend fun submitAction(
        sessionId: String,
        pluginId: String,
        actionType: String,
        payloadJson: String
    ): Boolean {
        val session = getSession(sessionId) ?: return false
        if (session.pluginId != pluginId || session.status != "ACTIVE") return false
        if (payloadJson.toByteArray(Charsets.UTF_8).size > PeykPluginConstants.MAX_SESSION_ACTION_BYTES) {
            errorLogRepository?.recordError(pluginId, "session", "ACTION_TOO_LARGE", "حجم اکشن جلسه بیش از سقف مجاز است.")
            return false
        }
        val myId = localPeerIdProvider().ifBlank { "me" }
        val myName = localDisplayNameProvider().ifBlank { "کاربر پیک" }
        val seqKey = "$sessionId:$myId"
        // Persist & recover seq from session so app restarts never reset a peer's seq back to 1
        val persistedSeq = decodeSeqMap(session.lastSeqByPeerJson)[myId] ?: 0
        val nextSeq = maxOf(localSeqCounters[seqKey] ?: 0, persistedSeq) + 1
        localSeqCounters[seqKey] = nextSeq

        val packet = P2pPacket.PluginSessionAction(
            sessionId = sessionId,
            pluginId = pluginId,
            senderPeerId = myId,
            senderName = myName,
            seq = nextSeq,
            actionType = actionType.take(48),
            payloadJson = payloadJson,
            timestamp = System.currentTimeMillis()
        )
        val isHost = session.hostPeerId == myId
        if (isHost) {
            handleIncomingAction(myId, packet)
        } else {
            val seqMap = decodeSeqMap(session.lastSeqByPeerJson).toMutableMap()
            seqMap[myId] = nextSeq
            persistSession(session.copy(lastSeqByPeerJson = json.encodeToString(seqMap), updatedAt = System.currentTimeMillis()))
            runCatching { sendPacket(packet) }
        }
        return true
    }

    /**
     * Drains queued incoming guest/host actions for the session host plugin runtime.
     */
    suspend fun drainPendingActions(
        sessionId: String,
        pluginId: String,
        limit: Int = 50
    ): List<PluginSessionActionEnvelope> {
        val session = getSession(sessionId) ?: return emptyList()
        if (session.pluginId != pluginId) return emptyList()
        val myId = localPeerIdProvider().ifBlank { "me" }
        if (session.hostPeerId != myId) return emptyList()
        val queue = pendingActionsBySession[sessionId] ?: return emptyList()
        val out = mutableListOf<PluginSessionActionEnvelope>()
        synchronized(queue) {
            while (queue.isNotEmpty() && out.size < limit.coerceIn(1, maxPendingActionsPerSession)) {
                queue.pollFirst()?.let { out.add(it) }
            }
        }
        return out
    }

    fun clearForPlugin(pluginId: String) {
        val removedIds = memorySessions.values.filter { it.pluginId == pluginId }.map { it.sessionId }
        removedIds.forEach { sid ->
            memorySessions.remove(sid)
            pendingActionsBySession.remove(sid)
            maxParticipantsBySession.remove(sid)
        }
    }

    suspend fun commitHostState(
        sessionId: String,
        pluginId: String,
        newStateJson: String
    ): PluginSessionEntity? {
        val session = getSession(sessionId) ?: return null
        if (session.pluginId != pluginId || session.status != "ACTIVE") return null
        val myId = localPeerIdProvider().ifBlank { "me" }
        if (session.hostPeerId != myId) {
            errorLogRepository?.recordError(pluginId, "session", "NOT_HOST", "فقط میزبان جلسه مجاز به ثبت نسخه جدید وضعیت است.")
            return null
        }
        if (newStateJson.toByteArray(Charsets.UTF_8).size > PeykPluginConstants.MAX_SESSION_STATE_BYTES) {
            errorLogRepository?.recordError(pluginId, "session", "STATE_TOO_LARGE", "حجم وضعیت جلسه بیش از سقف مجاز است.")
            return null
        }
        val now = System.currentTimeMillis()
        val updated = session.copy(
            stateJson = newStateJson,
            stateVersion = session.stateVersion + 1,
            updatedAt = now
        )
        persistSession(updated)
        runCatching {
            sendPacket(
                P2pPacket.PluginSessionState(
                    sessionId = updated.sessionId,
                    pluginId = updated.pluginId,
                    version = updated.stateVersion,
                    hostPeerId = myId,
                    stateJson = updated.stateJson,
                    participantsJson = updated.participantsJson,
                    timestamp = now
                )
            )
        }
        onSessionEvent?.invoke(PluginStandardEventTypes.SESSION_UPDATED, updated.chatId, updated)
        _updates.tryEmit(PluginSessionUpdate.StateUpdated(updated))
        return updated
    }

    suspend fun endSession(
        sessionId: String,
        pluginId: String,
        resultSummary: String,
        finalStateJson: String? = null
    ): PluginSessionEntity? {
        val session = getSession(sessionId) ?: return null
        if (session.pluginId != pluginId) return null
        val myId = localPeerIdProvider().ifBlank { "me" }
        if (session.hostPeerId != myId) return null
        val now = System.currentTimeMillis()
        val ended = session.copy(
            status = "ENDED",
            stateJson = finalStateJson?.take(PeykPluginConstants.MAX_SESSION_STATE_BYTES) ?: session.stateJson,
            stateVersion = session.stateVersion + 1,
            resultSummary = resultSummary.take(500),
            updatedAt = now,
            endedAt = now
        )
        persistSession(ended)
        pendingActionsBySession.remove(ended.sessionId)
        maxParticipantsBySession.remove(ended.sessionId)
        runCatching {
            sendPacket(
                P2pPacket.PluginSessionEnd(
                    sessionId = ended.sessionId,
                    pluginId = ended.pluginId,
                    hostPeerId = myId,
                    resultSummary = ended.resultSummary.orEmpty(),
                    finalStateJson = ended.stateJson,
                    timestamp = now
                )
            )
        }
        onSessionEvent?.invoke(PluginStandardEventTypes.SESSION_ENDED, ended.chatId, ended)
        _updates.tryEmit(PluginSessionUpdate.Ended(ended))
        return ended
    }

    /**
     * Handles all incoming P2P plugin session packets with fault isolation.
     */
    suspend fun handleIncomingPacket(senderPeerId: String, packet: P2pPacket) {
        try {
            when (packet) {
                is P2pPacket.PluginSessionInvite -> handleIncomingInvite(packet)
                is P2pPacket.PluginSessionJoin -> handleIncomingJoin(senderPeerId, packet)
                is P2pPacket.PluginSessionLeave -> handleIncomingLeave(senderPeerId, packet)
                is P2pPacket.PluginSessionAction -> handleIncomingAction(senderPeerId, packet)
                is P2pPacket.PluginSessionState -> handleIncomingState(senderPeerId, packet)
                is P2pPacket.PluginSessionEnd -> handleIncomingEnd(senderPeerId, packet)
                is P2pPacket.PluginSessionSyncRequest -> handleIncomingSyncRequest(packet)
                else -> Unit
            }
        } catch (e: Exception) {
            val pid = when (packet) {
                is P2pPacket.PluginSessionInvite -> packet.pluginId
                is P2pPacket.PluginSessionJoin -> packet.pluginId
                is P2pPacket.PluginSessionLeave -> packet.pluginId
                is P2pPacket.PluginSessionAction -> packet.pluginId
                is P2pPacket.PluginSessionState -> packet.pluginId
                is P2pPacket.PluginSessionEnd -> packet.pluginId
                is P2pPacket.PluginSessionSyncRequest -> packet.pluginId
                else -> "unknown"
            }
            errorLogRepository?.recordError(pid, "session", "PACKET_ERROR", e.message ?: "خطای پردازش بسته جلسه")
        }
    }

    suspend fun requestReconnectResync() {
        val myId = localPeerIdProvider().ifBlank { return }
        val active = getActiveSessions()
        for (session in active) {
            if (session.hostPeerId != myId) {
                runCatching {
                    sendPacket(
                        P2pPacket.PluginSessionSyncRequest(
                            sessionId = session.sessionId,
                            pluginId = session.pluginId,
                            requesterPeerId = myId,
                            knownVersion = session.stateVersion
                        )
                    )
                }
            }
        }
    }

    private suspend fun handleIncomingInvite(packet: P2pPacket.PluginSessionInvite) {
        if (packet.chatId.isNotBlank() && isRoomDismissed?.invoke(packet.chatId) == true) {
            return
        }
        val existing = getSession(packet.sessionId)
        if (existing != null) return
        val now = if (packet.timestamp > 0L) packet.timestamp else System.currentTimeMillis()
        maxParticipantsBySession[packet.sessionId] = packet.maxParticipants.coerceIn(1, 200)
        val hostPart = listOf(
            PluginSessionParticipant(
                peerId = packet.hostPeerId,
                displayName = packet.hostName.ifBlank { "میزبان" },
                role = "HOST",
                isOnline = true,
                joinedAt = now
            )
        )
        val created = PluginSessionEntity(
            sessionId = packet.sessionId,
            pluginId = packet.pluginId,
            chatId = packet.chatId,
            title = packet.title.ifBlank { packet.pluginName }.take(80),
            hostPeerId = packet.hostPeerId,
            hostName = packet.hostName.ifBlank { "میزبان" },
            status = "ACTIVE",
            stateJson = packet.initialStateJson.take(PeykPluginConstants.MAX_SESSION_STATE_BYTES).ifBlank { "{}" },
            stateVersion = 1,
            lastSeqByPeerJson = "{}",
            participantsJson = encodeParticipants(hostPart),
            createdAt = now,
            updatedAt = now
        )
        persistSession(created)
        onSessionEvent?.invoke(PluginStandardEventTypes.SESSION_CREATED, created.chatId, created)
        _updates.tryEmit(PluginSessionUpdate.StateUpdated(created))
    }

    private suspend fun handleIncomingJoin(senderPeerId: String, packet: P2pPacket.PluginSessionJoin) {
        val session = getSession(packet.sessionId) ?: return
        if (session.pluginId != packet.pluginId || session.status != "ACTIVE") return
        // Strictly use authenticated socket peerId to prevent participant spoofing
        val peerId = senderPeerId.ifBlank { return }
        val maxCap = maxParticipantsBySession[session.sessionId] ?: 200
        val currentList = decodeParticipants(session.participantsJson)
        if (currentList.none { it.peerId == peerId } && currentList.size >= maxCap) {
            return
        }
        val updatedParticipants = addOrMarkParticipant(
            raw = session.participantsJson,
            peerId = peerId,
            displayName = packet.peerName.ifBlank { peerId.take(8) },
            isOnline = true
        )
        val updated = session.copy(
            participantsJson = updatedParticipants,
            updatedAt = System.currentTimeMillis()
        )
        persistSession(updated)
        if (session.hostPeerId == localPeerIdProvider()) {
            sendPacket(
                P2pPacket.PluginSessionState(
                    sessionId = updated.sessionId,
                    pluginId = updated.pluginId,
                    version = updated.stateVersion,
                    hostPeerId = updated.hostPeerId,
                    stateJson = updated.stateJson,
                    participantsJson = updated.participantsJson,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
        _updates.tryEmit(PluginSessionUpdate.StateUpdated(updated))
    }

    private suspend fun handleIncomingLeave(senderPeerId: String, packet: P2pPacket.PluginSessionLeave) {
        val session = getSession(packet.sessionId) ?: return
        if (session.pluginId != packet.pluginId) return
        val peerId = senderPeerId.ifBlank { return }
        val updated = session.copy(
            participantsJson = markParticipantOnline(session.participantsJson, peerId, false),
            updatedAt = System.currentTimeMillis()
        )
        persistSession(updated)
        _updates.tryEmit(PluginSessionUpdate.StateUpdated(updated))
    }

    private suspend fun handleIncomingAction(senderPeerId: String, packet: P2pPacket.PluginSessionAction) {
        val session = getSession(packet.sessionId) ?: return
        if (session.pluginId != packet.pluginId || session.status != "ACTIVE") return
        // Strictly attribute action to the authenticated socket senderPeerId
        val actorId = senderPeerId.ifBlank { return }
        if (packet.payloadJson.toByteArray(Charsets.UTF_8).size > PeykPluginConstants.MAX_SESSION_ACTION_BYTES) return

        // Strict sequence deduplication per authenticated peer
        val seqMap = decodeSeqMap(session.lastSeqByPeerJson).toMutableMap()
        val lastSeq = seqMap[actorId] ?: 0
        if (packet.seq <= lastSeq) {
            return // Duplicate or out-of-order stale action
        }
        seqMap[actorId] = packet.seq
        val updated = session.copy(
            lastSeqByPeerJson = json.encodeToString(seqMap),
            updatedAt = System.currentTimeMillis()
        )
        persistSession(updated)

        if (session.hostPeerId == localPeerIdProvider().ifBlank { "me" }) {
            val queue = pendingActionsBySession.getOrPut(packet.sessionId) { java.util.ArrayDeque() }
            val env = PluginSessionActionEnvelope(
                sessionId = packet.sessionId,
                pluginId = packet.pluginId,
                senderPeerId = actorId,
                senderName = packet.senderName,
                seq = packet.seq,
                actionType = packet.actionType.take(48),
                payloadJson = packet.payloadJson,
                timestamp = packet.timestamp.takeIf { it > 0L } ?: System.currentTimeMillis()
            )
            synchronized(queue) {
                while (queue.size >= maxPendingActionsPerSession) {
                    queue.pollFirst()
                }
                queue.addLast(env)
            }
        }

        _updates.tryEmit(
            PluginSessionUpdate.ActionReceived(
                sessionId = packet.sessionId,
                pluginId = packet.pluginId,
                senderPeerId = actorId,
                senderName = packet.senderName,
                seq = packet.seq,
                actionType = packet.actionType,
                payloadJson = packet.payloadJson
            )
        )
    }

    private suspend fun handleIncomingState(senderPeerId: String, packet: P2pPacket.PluginSessionState) {
        val session = getSession(packet.sessionId) ?: return
        if (session.pluginId != packet.pluginId || session.status != "ACTIVE") return
        // STRICT host authentication: never trust self-declared packet.hostPeerId
        if (senderPeerId != session.hostPeerId) return
        if (packet.version <= session.stateVersion) return
        if (packet.stateJson.toByteArray(Charsets.UTF_8).size > PeykPluginConstants.MAX_SESSION_STATE_BYTES) return

        val updated = session.copy(
            stateJson = packet.stateJson,
            stateVersion = packet.version,
            participantsJson = packet.participantsJson.ifBlank { session.participantsJson },
            updatedAt = System.currentTimeMillis()
        )
        persistSession(updated)
        onSessionEvent?.invoke(PluginStandardEventTypes.SESSION_UPDATED, updated.chatId, updated)
        _updates.tryEmit(PluginSessionUpdate.StateUpdated(updated))
    }

    private suspend fun handleIncomingEnd(senderPeerId: String, packet: P2pPacket.PluginSessionEnd) {
        val session = getSession(packet.sessionId) ?: return
        if (session.pluginId != packet.pluginId) return
        // STRICT host authentication: never trust self-declared packet.hostPeerId
        if (senderPeerId != session.hostPeerId) return
        val now = System.currentTimeMillis()
        val ended = session.copy(
            status = "ENDED",
            stateJson = packet.finalStateJson.take(PeykPluginConstants.MAX_SESSION_STATE_BYTES).ifBlank { session.stateJson },
            resultSummary = packet.resultSummary.take(500),
            updatedAt = now,
            endedAt = now
        )
        persistSession(ended)
        pendingActionsBySession.remove(ended.sessionId)
        maxParticipantsBySession.remove(ended.sessionId)
        onSessionEvent?.invoke(PluginStandardEventTypes.SESSION_ENDED, ended.chatId, ended)
        _updates.tryEmit(PluginSessionUpdate.Ended(ended))
    }

    private suspend fun handleIncomingSyncRequest(packet: P2pPacket.PluginSessionSyncRequest) {
        val session = getSession(packet.sessionId) ?: return
        if (session.pluginId != packet.pluginId) return
        val myId = localPeerIdProvider()
        if (session.hostPeerId == myId && session.stateVersion > packet.knownVersion) {
            sendPacket(
                P2pPacket.PluginSessionState(
                    sessionId = session.sessionId,
                    pluginId = session.pluginId,
                    version = session.stateVersion,
                    hostPeerId = session.hostPeerId,
                    stateJson = session.stateJson,
                    participantsJson = session.participantsJson,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    private suspend fun persistSession(entity: PluginSessionEntity) {
        memorySessions[entity.sessionId] = entity
        sessionDao?.upsertSession(entity)
    }

    private fun decodeSeqMap(raw: String): Map<String, Int> =
        runCatching { json.decodeFromString<Map<String, Int>>(raw) }.getOrDefault(emptyMap())

    fun decodeParticipants(raw: String): List<PluginSessionParticipant> =
        runCatching { json.decodeFromString<List<PluginSessionParticipant>>(raw) }.getOrDefault(emptyList())

    private fun encodeParticipants(list: List<PluginSessionParticipant>): String =
        json.encodeToString(list)

    private fun addOrMarkParticipant(
        raw: String,
        peerId: String,
        displayName: String,
        isOnline: Boolean
    ): String {
        val list = decodeParticipants(raw).toMutableList()
        val idx = list.indexOfFirst { it.peerId == peerId }
        if (idx >= 0) {
            list[idx] = list[idx].copy(displayName = displayName.ifBlank { list[idx].displayName }, isOnline = isOnline)
        } else if (list.size < 200) {
            list.add(
                PluginSessionParticipant(
                    peerId = peerId,
                    displayName = displayName,
                    role = "PARTICIPANT",
                    isOnline = isOnline
                )
            )
        }
        return encodeParticipants(list)
    }

    private fun markParticipantOnline(raw: String, peerId: String, isOnline: Boolean): String {
        val list = decodeParticipants(raw).map {
            if (it.peerId == peerId) it.copy(isOnline = isOnline) else it
        }
        return encodeParticipants(list)
    }
}
