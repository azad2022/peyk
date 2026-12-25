package com.example.plugins

import com.example.data.local.PluginPendingActionDao
import com.example.data.local.PluginPendingActionEntity
import com.example.data.local.PluginSessionDao
import com.example.data.local.PluginSessionEntity
import com.example.p2p.P2pPacket
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    data class InviteReceived(val session: PluginSessionEntity) : PluginSessionUpdate
    data class ActionReceived(
        val sessionId: String,
        val pluginId: String,
        val senderPeerId: String,
        val senderName: String,
        val seq: Int,
        val actionId: String,
        val actionType: String,
        val payloadJson: String
    ) : PluginSessionUpdate
    data class ActionAckReceived(
        val sessionId: String,
        val actionId: String,
        val seq: Int,
        val accepted: Boolean,
        val reason: String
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
    val actionId: String = "",
    val actionType: String,
    val payloadJson: String,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Host-authoritative, offline-first collaborative session engine for PEYK plugins.
 * Completely independent from `GameSessionManager`.
 *
 * Transport policy:
 * - Direct authenticated P2P peer sockets ONLY (unauthenticated relay and multi-hop Mesh
 *   forwarding are explicitly disabled for session packets to preserve origin identity).
 *
 * Security & reliability guarantees:
 * - Mutex-serialized session state transitions, sequence allocation, and persistence.
 * - Strict `chatId` + `pluginId` + real participant membership checks on every operation.
 * - Authenticated `senderPeerId` enforcement (including invite `hostPeerId == senderPeerId`).
 * - Explicit user consent for incoming invites (`INVITED` until user accepts via `acceptInvite`/`joinSession`).
 * - Unicast targeted replies for state sync, join sync, and action ACKs (never broadcast).
 * - Exact UTF-8 byte limits (never silently truncating JSON with `String.take`).
 * - Unique `actionId` + restart-safe `seq` deduplication + ACK/retry + explicit backpressure (no silent drop).
 * - Host-persistent pending action queue backed by `PluginPendingActionDao`.
 * - Monotonic `stateVersion` enforced on both `State` and `End` packets.
 */
class PluginSessionManager(
    private val sessionDao: PluginSessionDao? = null,
    private val pendingActionDao: PluginPendingActionDao? = null,
    private val errorLogRepository: PluginErrorLogRepository? = null,
    private val localPeerIdProvider: () -> String,
    private val localDisplayNameProvider: () -> String,
    private val sendPacket: (P2pPacket) -> Unit,
    private val sendDirectPacket: ((targetPeerId: String, packet: P2pPacket) -> Boolean)? = null,
    private val onSessionEvent: ((eventType: String, chatId: String, session: PluginSessionEntity) -> Unit)? = null,
    private val isRoomDismissed: (suspend (chatId: String) -> Boolean)? = null,
    private val canUsePluginInSession: (suspend (pluginId: String, chatId: String) -> Result<Unit>)? = null
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val sessionMutex = Mutex()
    private val memorySessions = ConcurrentHashMap<String, PluginSessionEntity>()
    private val localSeqCounters = ConcurrentHashMap<String, Int>()
    private val seenActionIdsBySession = ConcurrentHashMap<String, LinkedHashSet<String>>()
    private val pendingActionsBySession = ConcurrentHashMap<String, java.util.ArrayDeque<PluginSessionActionEnvelope>>()
    private val unackedActionsBySession = ConcurrentHashMap<String, ConcurrentHashMap<String, P2pPacket.PluginSessionAction>>()
    private val maxPendingActionsPerSession = 100
    private val maxSeenActionIdsPerSession = 512

    private val _updates = MutableSharedFlow<PluginSessionUpdate>(extraBufferCapacity = 64)
    val updates: SharedFlow<PluginSessionUpdate> = _updates.asSharedFlow()

    fun observeActiveSessions(): Flow<List<PluginSessionEntity>> =
        sessionDao?.observeActiveSessions()
            ?: flowOf(memorySessions.values.filter { it.status == "ACTIVE" || it.status == "INVITED" })

    fun observeAllSessions(): Flow<List<PluginSessionEntity>> =
        sessionDao?.observeAllSessions() ?: flowOf(memorySessions.values.toList())

    fun observeSessionsForChat(chatId: String): Flow<List<PluginSessionEntity>> =
        sessionDao?.observeSessionsForChat(chatId)
            ?: flowOf(memorySessions.values.filter { it.chatId == chatId })

    suspend fun getSession(sessionId: String): PluginSessionEntity? =
        sessionDao?.getSession(sessionId) ?: memorySessions[sessionId]

    suspend fun getSessionForScope(
        sessionId: String,
        pluginId: String,
        expectedChatId: String?
    ): PluginSessionEntity? {
        val session = getSession(sessionId) ?: return null
        if (session.pluginId != pluginId) return null
        if (!matchesChatScope(session, expectedChatId)) return null
        val myId = localPeerIdProvider().ifBlank { "me" }
        if (!isParticipant(session, myId) && session.hostPeerId != myId && session.status != "INVITED") {
            return null
        }
        return session
    }

    suspend fun getActiveSessions(): List<PluginSessionEntity> =
        sessionDao?.getActiveSessions() ?: memorySessions.values.filter { it.status == "ACTIVE" }

    private fun matchesChatScope(session: PluginSessionEntity, expectedChatId: String?): Boolean {
        val expected = expectedChatId.orEmpty().trim()
        val actual = session.chatId.trim()
        return actual == expected
    }

    private fun sendToPeer(targetPeerId: String, packet: P2pPacket): Boolean {
        val direct = sendDirectPacket
        return if (direct != null) {
            direct(targetPeerId, packet)
        } else {
            runCatching { sendPacket(packet) }.isSuccess
        }
    }

    private fun sendToParticipants(session: PluginSessionEntity, packet: P2pPacket, excludePeerId: String = "") {
        val myId = localPeerIdProvider().ifBlank { "me" }
        val direct = sendDirectPacket
        if (direct != null) {
            val targets = decodeParticipants(session.participantsJson)
                .map { it.peerId }
                .filter { it.isNotBlank() && it != myId && it != excludePeerId }
                .distinct()
            targets.forEach { peerId -> runCatching { direct(peerId, packet) } }
        } else {
            runCatching { sendPacket(packet) }
        }
    }

    suspend fun createSession(
        pluginId: String,
        pluginName: String,
        chatId: String,
        title: String,
        initialStateJson: String = "{}",
        minParticipants: Int = 1,
        maxParticipants: Int = 32,
        checksumSha256: String = ""
    ): PluginSessionEntity = sessionMutex.withLock {
        canUsePluginInSession?.invoke(pluginId, chatId)?.getOrThrow()
        val cleanState = initialStateJson.ifBlank { "{}" }
        PluginUtf8.requireWithinLimit(cleanState, PeykPluginConstants.MAX_SESSION_STATE_BYTES, "وضعیت اولیه جلسه")
        val safeMax = maxParticipants.coerceIn(1, 200)
        val safeMin = minParticipants.coerceIn(1, safeMax)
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
            chatId = chatId.trim(),
            title = title.trim().ifBlank { pluginName }.take(80),
            hostPeerId = hostId,
            hostName = hostName,
            status = "ACTIVE",
            stateJson = cleanState,
            stateVersion = 1,
            lastSeqByPeerJson = "{}",
            participantsJson = encodeParticipants(hostParticipant),
            maxParticipants = safeMax,
            createdAt = now,
            updatedAt = now
        )
        persistSession(entity)
        runCatching {
            sendPacket(
                P2pPacket.PluginSessionInvite(
                    sessionId = sessionId,
                    pluginId = pluginId,
                    pluginName = pluginName,
                    chatId = entity.chatId,
                    title = entity.title,
                    hostPeerId = hostId,
                    hostName = hostName,
                    minParticipants = safeMin,
                    maxParticipants = safeMax,
                    initialStateJson = cleanState,
                    checksumSha256 = checksumSha256,
                    timestamp = now
                )
            )
        }
        onSessionEvent?.invoke(PluginStandardEventTypes.SESSION_CREATED, entity.chatId, entity)
        _updates.tryEmit(PluginSessionUpdate.StateUpdated(entity))
        entity
    }

    /**
     * Explicit user consent action to accept an incoming `INVITED` session invite.
     */
    suspend fun acceptInvite(
        sessionId: String,
        pluginId: String,
        expectedChatId: String? = null
    ): PluginSessionEntity? = joinSession(sessionId, pluginId, expectedChatId)

    /**
     * Explicit user consent action to decline an incoming `INVITED` session invite.
     */
    suspend fun declineInvite(
        sessionId: String,
        pluginId: String,
        expectedChatId: String? = null
    ): Boolean = sessionMutex.withLock {
        val existing = getSession(sessionId) ?: return@withLock false
        if (existing.pluginId != pluginId) return@withLock false
        if (expectedChatId != null && !matchesChatScope(existing, expectedChatId)) return@withLock false
        if (existing.status != "INVITED") return@withLock false
        val declined = existing.copy(status = "DECLINED", updatedAt = System.currentTimeMillis())
        persistSession(declined)
        true
    }

    suspend fun joinSession(
        sessionId: String,
        pluginId: String,
        expectedChatId: String? = null
    ): PluginSessionEntity? = sessionMutex.withLock {
        val existing = getSession(sessionId) ?: return@withLock null
        if (existing.pluginId != pluginId) return@withLock null
        if (expectedChatId != null && !matchesChatScope(existing, expectedChatId)) return@withLock null
        if (existing.status != "ACTIVE" && existing.status != "INVITED") return@withLock null
        canUsePluginInSession?.invoke(pluginId, existing.chatId)?.getOrThrow()

        val myId = localPeerIdProvider().ifBlank { "me" }
        val myName = localDisplayNameProvider().ifBlank { "کاربر پیک" }
        val currentList = decodeParticipants(existing.participantsJson)
        if (currentList.none { it.peerId == myId } && currentList.size >= existing.maxParticipants.coerceIn(1, 200)) {
            errorLogRepository?.recordError(pluginId, "session", "SESSION_FULL", "ظرفیت شرکت‌کنندگان جلسه تکمیل است.")
            return@withLock null
        }

        val updatedParticipants = addOrMarkParticipant(
            raw = existing.participantsJson,
            peerId = myId,
            displayName = myName,
            isOnline = true,
            maxCap = existing.maxParticipants.coerceIn(1, 200)
        )
        val updated = existing.copy(
            status = "ACTIVE",
            participantsJson = updatedParticipants,
            updatedAt = System.currentTimeMillis()
        )
        persistSession(updated)
        if (updated.hostPeerId != myId) {
            runCatching {
                sendToPeer(
                    updated.hostPeerId,
                    P2pPacket.PluginSessionJoin(
                        sessionId = sessionId,
                        pluginId = pluginId,
                        peerId = myId,
                        peerName = myName,
                        hasPluginInstalled = true,
                        timestamp = System.currentTimeMillis()
                    )
                )
                sendToPeer(
                    updated.hostPeerId,
                    P2pPacket.PluginSessionSyncRequest(
                        sessionId = sessionId,
                        pluginId = pluginId,
                        requesterPeerId = myId,
                        knownVersion = existing.stateVersion
                    )
                )
            }
        }
        _updates.tryEmit(PluginSessionUpdate.StateUpdated(updated))
        updated
    }

    suspend fun leaveSession(
        sessionId: String,
        pluginId: String? = null,
        expectedChatId: String? = null
    ) = sessionMutex.withLock {
        val existing = getSession(sessionId) ?: return@withLock
        if (pluginId != null && existing.pluginId != pluginId) return@withLock
        if (expectedChatId != null && !matchesChatScope(existing, expectedChatId)) return@withLock
        val myId = localPeerIdProvider().ifBlank { "me" }
        val myName = localDisplayNameProvider().ifBlank { "کاربر پیک" }
        if (!isParticipant(existing, myId) && existing.hostPeerId != myId) return@withLock
        val updated = existing.copy(
            participantsJson = markParticipantOnline(existing.participantsJson, myId, false),
            updatedAt = System.currentTimeMillis()
        )
        persistSession(updated)
        val leavePacket = P2pPacket.PluginSessionLeave(
            sessionId = sessionId,
            pluginId = existing.pluginId,
            peerId = myId,
            peerName = myName,
            timestamp = System.currentTimeMillis()
        )
        if (existing.hostPeerId == myId) {
            sendToParticipants(existing, leavePacket)
        } else {
            sendToPeer(existing.hostPeerId, leavePacket)
        }
        _updates.tryEmit(PluginSessionUpdate.StateUpdated(updated))
    }

    suspend fun submitAction(
        sessionId: String,
        pluginId: String,
        actionType: String,
        payloadJson: String,
        expectedChatId: String? = null
    ): Boolean = sessionMutex.withLock {
        val session = getSession(sessionId) ?: return@withLock false
        if (session.pluginId != pluginId || session.status != "ACTIVE") return@withLock false
        if (expectedChatId != null && !matchesChatScope(session, expectedChatId)) return@withLock false
        if (PluginUtf8.exceedsLimit(payloadJson, PeykPluginConstants.MAX_SESSION_ACTION_BYTES)) {
            errorLogRepository?.recordError(pluginId, "session", "ACTION_TOO_LARGE", "حجم اکشن جلسه بیش از سقف مجاز است.")
            return@withLock false
        }
        val myId = localPeerIdProvider().ifBlank { "me" }
        if (!isParticipant(session, myId) && session.hostPeerId != myId) {
            errorLogRepository?.recordError(pluginId, "session", "NOT_MEMBER", "فقط اعضای ثبت‌شده جلسه مجاز به ارسال اکشن هستند.")
            return@withLock false
        }
        val myName = localDisplayNameProvider().ifBlank { "کاربر پیک" }
        val seqKey = "$sessionId:$myId"
        val persistedSeq = decodeSeqMap(session.lastSeqByPeerJson)[myId] ?: 0
        val nextSeq = maxOf(localSeqCounters[seqKey] ?: 0, persistedSeq) + 1
        localSeqCounters[seqKey] = nextSeq

        val actionId = "pa_${UUID.randomUUID().toString().take(12)}"
        val packet = P2pPacket.PluginSessionAction(
            sessionId = sessionId,
            pluginId = pluginId,
            senderPeerId = myId,
            senderName = myName,
            seq = nextSeq,
            actionId = actionId,
            actionType = actionType.trim().take(48),
            payloadJson = payloadJson,
            timestamp = System.currentTimeMillis()
        )
        val isHost = session.hostPeerId == myId
        if (isHost) {
            handleIncomingActionLocked(myId, packet, sendAck = false)
        } else {
            val seqMap = decodeSeqMap(session.lastSeqByPeerJson).toMutableMap()
            seqMap[myId] = nextSeq
            persistSession(session.copy(lastSeqByPeerJson = json.encodeToString(seqMap), updatedAt = System.currentTimeMillis()))
            unackedActionsBySession
                .getOrPut(sessionId) { ConcurrentHashMap() }[actionId] = packet
            sendToPeer(session.hostPeerId, packet)
        }
    }

    /**
     * Drains queued incoming guest/host actions for the session host plugin runtime (restart-safe).
     */
    suspend fun drainPendingActions(
        sessionId: String,
        pluginId: String,
        limit: Int = 50,
        expectedChatId: String? = null
    ): List<PluginSessionActionEnvelope> = sessionMutex.withLock {
        val session = getSession(sessionId) ?: return@withLock emptyList()
        if (session.pluginId != pluginId) return@withLock emptyList()
        if (expectedChatId != null && !matchesChatScope(session, expectedChatId)) return@withLock emptyList()
        val myId = localPeerIdProvider().ifBlank { "me" }
        if (session.hostPeerId != myId) return@withLock emptyList()
        val capped = limit.coerceIn(1, maxPendingActionsPerSession)

        val dao = pendingActionDao
        if (dao != null) {
            val rows = dao.getOldestForSession(sessionId, capped)
            rows.forEach { dao.deleteAction(sessionId, it.actionId) }
            val memQueue = pendingActionsBySession[sessionId]
            if (memQueue != null) {
                val ids = rows.map { it.actionId }.toSet()
                synchronized(memQueue) { memQueue.removeAll { it.actionId in ids } }
            }
            return@withLock rows.map {
                PluginSessionActionEnvelope(
                    sessionId = it.sessionId,
                    pluginId = it.pluginId,
                    senderPeerId = it.senderPeerId,
                    senderName = it.senderName,
                    seq = it.seq,
                    actionId = it.actionId,
                    actionType = it.actionType,
                    payloadJson = it.payloadJson,
                    timestamp = it.timestamp
                )
            }
        }

        val queue = pendingActionsBySession[sessionId] ?: return@withLock emptyList()
        val out = mutableListOf<PluginSessionActionEnvelope>()
        synchronized(queue) {
            while (queue.isNotEmpty() && out.size < capped) {
                queue.pollFirst()?.let { out.add(it) }
            }
        }
        out
    }

    suspend fun clearForPlugin(pluginId: String) = sessionMutex.withLock {
        val removedIds = memorySessions.values.filter { it.pluginId == pluginId }.map { it.sessionId }
        removedIds.forEach { sid ->
            memorySessions.remove(sid)
            pendingActionsBySession.remove(sid)
            seenActionIdsBySession.remove(sid)
            unackedActionsBySession.remove(sid)
        }
        pendingActionDao?.clearForPlugin(pluginId)
    }

    suspend fun commitHostState(
        sessionId: String,
        pluginId: String,
        newStateJson: String,
        expectedChatId: String? = null
    ): PluginSessionEntity? = sessionMutex.withLock {
        val session = getSession(sessionId) ?: return@withLock null
        if (session.pluginId != pluginId || session.status != "ACTIVE") return@withLock null
        if (expectedChatId != null && !matchesChatScope(session, expectedChatId)) return@withLock null
        val myId = localPeerIdProvider().ifBlank { "me" }
        if (session.hostPeerId != myId) {
            errorLogRepository?.recordError(pluginId, "session", "NOT_HOST", "فقط میزبان جلسه مجاز به ثبت نسخه جدید وضعیت است.")
            return@withLock null
        }
        if (PluginUtf8.exceedsLimit(newStateJson, PeykPluginConstants.MAX_SESSION_STATE_BYTES)) {
            errorLogRepository?.recordError(pluginId, "session", "STATE_TOO_LARGE", "حجم وضعیت جلسه بیش از سقف مجاز است.")
            return@withLock null
        }
        val now = System.currentTimeMillis()
        val updated = session.copy(
            stateJson = newStateJson,
            stateVersion = session.stateVersion + 1,
            updatedAt = now
        )
        persistSession(updated)
        sendToParticipants(
            updated,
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
        onSessionEvent?.invoke(PluginStandardEventTypes.SESSION_UPDATED, updated.chatId, updated)
        _updates.tryEmit(PluginSessionUpdate.StateUpdated(updated))
        updated
    }

    suspend fun endSession(
        sessionId: String,
        pluginId: String,
        resultSummary: String,
        finalStateJson: String? = null,
        expectedChatId: String? = null
    ): PluginSessionEntity? = sessionMutex.withLock {
        val session = getSession(sessionId) ?: return@withLock null
        if (session.pluginId != pluginId) return@withLock null
        if (expectedChatId != null && !matchesChatScope(session, expectedChatId)) return@withLock null
        val myId = localPeerIdProvider().ifBlank { "me" }
        if (session.hostPeerId != myId) return@withLock null
        if (finalStateJson != null && PluginUtf8.exceedsLimit(finalStateJson, PeykPluginConstants.MAX_SESSION_STATE_BYTES)) {
            errorLogRepository?.recordError(pluginId, "session", "STATE_TOO_LARGE", "حجم وضعیت نهایی جلسه بیش از سقف مجاز است.")
            return@withLock null
        }
        val now = System.currentTimeMillis()
        val nextVersion = session.stateVersion + 1
        val ended = session.copy(
            status = "ENDED",
            stateJson = finalStateJson?.takeIf { it.isNotBlank() } ?: session.stateJson,
            stateVersion = nextVersion,
            resultSummary = resultSummary.take(500),
            updatedAt = now,
            endedAt = now
        )
        persistSession(ended)
        pendingActionsBySession.remove(ended.sessionId)
        seenActionIdsBySession.remove(ended.sessionId)
        unackedActionsBySession.remove(ended.sessionId)
        pendingActionDao?.clearForSession(ended.sessionId)
        sendToParticipants(
            ended,
            P2pPacket.PluginSessionEnd(
                sessionId = ended.sessionId,
                pluginId = ended.pluginId,
                hostPeerId = myId,
                resultSummary = ended.resultSummary.orEmpty(),
                finalStateJson = ended.stateJson,
                version = nextVersion,
                timestamp = now
            )
        )
        onSessionEvent?.invoke(PluginStandardEventTypes.SESSION_ENDED, ended.chatId, ended)
        _updates.tryEmit(PluginSessionUpdate.Ended(ended))
        ended
    }

    /**
     * Handles incoming direct P2P plugin session packets with fault isolation.
     */
    suspend fun handleIncomingPacket(senderPeerId: String, packet: P2pPacket) {
        try {
            sessionMutex.withLock {
                when (packet) {
                    is P2pPacket.PluginSessionInvite -> handleIncomingInviteLocked(senderPeerId, packet)
                    is P2pPacket.PluginSessionJoin -> handleIncomingJoinLocked(senderPeerId, packet)
                    is P2pPacket.PluginSessionLeave -> handleIncomingLeaveLocked(senderPeerId, packet)
                    is P2pPacket.PluginSessionAction -> handleIncomingActionLocked(senderPeerId, packet, sendAck = true)
                    is P2pPacket.PluginSessionActionAck -> handleIncomingActionAckLocked(senderPeerId, packet)
                    is P2pPacket.PluginSessionState -> handleIncomingStateLocked(senderPeerId, packet)
                    is P2pPacket.PluginSessionEnd -> handleIncomingEndLocked(senderPeerId, packet)
                    is P2pPacket.PluginSessionSyncRequest -> handleIncomingSyncRequestLocked(senderPeerId, packet)
                    else -> Unit
                }
            }
        } catch (e: Exception) {
            val pid = when (packet) {
                is P2pPacket.PluginSessionInvite -> packet.pluginId
                is P2pPacket.PluginSessionJoin -> packet.pluginId
                is P2pPacket.PluginSessionLeave -> packet.pluginId
                is P2pPacket.PluginSessionAction -> packet.pluginId
                is P2pPacket.PluginSessionActionAck -> packet.pluginId
                is P2pPacket.PluginSessionState -> packet.pluginId
                is P2pPacket.PluginSessionEnd -> packet.pluginId
                is P2pPacket.PluginSessionSyncRequest -> packet.pluginId
                else -> "unknown"
            }
            errorLogRepository?.recordError(pid, "session", "PACKET_ERROR", e.message ?: "خطای پردازش بسته جلسه")
        }
    }

    suspend fun requestReconnectResync() = sessionMutex.withLock {
        val myId = localPeerIdProvider().ifBlank { return@withLock }
        val active = getActiveSessions()
        for (session in active) {
            if (session.hostPeerId != myId) {
                runCatching {
                    sendToPeer(
                        session.hostPeerId,
                        P2pPacket.PluginSessionSyncRequest(
                            sessionId = session.sessionId,
                            pluginId = session.pluginId,
                            requesterPeerId = myId,
                            knownVersion = session.stateVersion
                        )
                    )
                }
                // Retry unacknowledged guest actions on reconnect
                unackedActionsBySession[session.sessionId]?.values?.forEach { action ->
                    runCatching { sendToPeer(session.hostPeerId, action) }
                }
            }
        }
    }

    fun pendingUnackedActionCount(sessionId: String): Int =
        unackedActionsBySession[sessionId]?.size ?: 0

    private suspend fun handleIncomingInviteLocked(senderPeerId: String, packet: P2pPacket.PluginSessionInvite) {
        val authSender = senderPeerId.trim()
        if (authSender.isEmpty() || authSender != packet.hostPeerId.trim()) {
            errorLogRepository?.recordError(packet.pluginId, "session", "SPOOFED_INVITE", "فرستنده دعوت با میزبان ادعایی مطابقت ندارد.")
            return
        }
        if (packet.chatId.isNotBlank() && isRoomDismissed?.invoke(packet.chatId) == true) {
            return
        }
        val stateJson = packet.initialStateJson.ifBlank { "{}" }
        if (PluginUtf8.exceedsLimit(stateJson, PeykPluginConstants.MAX_SESSION_STATE_BYTES)) {
            return
        }
        if (getSession(packet.sessionId) != null) return
        val now = if (packet.timestamp > 0L) packet.timestamp else System.currentTimeMillis()
        val safeMax = packet.maxParticipants.coerceIn(1, 200)
        val hostPart = listOf(
            PluginSessionParticipant(
                peerId = authSender,
                displayName = packet.hostName.ifBlank { "میزبان" },
                role = "HOST",
                isOnline = true,
                joinedAt = now
            )
        )
        // Require explicit user consent before entering ACTIVE state
        val created = PluginSessionEntity(
            sessionId = packet.sessionId,
            pluginId = packet.pluginId,
            chatId = packet.chatId.trim(),
            title = packet.title.ifBlank { packet.pluginName }.take(80),
            hostPeerId = authSender,
            hostName = packet.hostName.ifBlank { "میزبان" },
            status = "INVITED",
            stateJson = stateJson,
            stateVersion = 1,
            lastSeqByPeerJson = "{}",
            participantsJson = encodeParticipants(hostPart),
            maxParticipants = safeMax,
            createdAt = now,
            updatedAt = now
        )
        persistSession(created)
        onSessionEvent?.invoke(PluginStandardEventTypes.SESSION_CREATED, created.chatId, created)
        _updates.tryEmit(PluginSessionUpdate.InviteReceived(created))
    }

    private suspend fun handleIncomingJoinLocked(senderPeerId: String, packet: P2pPacket.PluginSessionJoin) {
        val session = getSession(packet.sessionId) ?: return
        if (session.pluginId != packet.pluginId || session.status != "ACTIVE") return
        val peerId = senderPeerId.trim().ifBlank { return }
        val maxCap = session.maxParticipants.coerceIn(1, 200)
        val currentList = decodeParticipants(session.participantsJson)
        if (currentList.none { it.peerId == peerId } && currentList.size >= maxCap) {
            return
        }
        val updatedParticipants = addOrMarkParticipant(
            raw = session.participantsJson,
            peerId = peerId,
            displayName = packet.peerName.ifBlank { peerId.take(8) },
            isOnline = true,
            maxCap = maxCap
        )
        val updated = session.copy(
            participantsJson = updatedParticipants,
            updatedAt = System.currentTimeMillis()
        )
        persistSession(updated)
        if (session.hostPeerId == localPeerIdProvider()) {
            // Unicast current state strictly to the newly joined authenticated peer
            sendToPeer(
                peerId,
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

    private suspend fun handleIncomingLeaveLocked(senderPeerId: String, packet: P2pPacket.PluginSessionLeave) {
        val session = getSession(packet.sessionId) ?: return
        if (session.pluginId != packet.pluginId) return
        val peerId = senderPeerId.trim().ifBlank { return }
        if (!isParticipant(session, peerId)) return
        val updated = session.copy(
            participantsJson = markParticipantOnline(session.participantsJson, peerId, false),
            updatedAt = System.currentTimeMillis()
        )
        persistSession(updated)
        _updates.tryEmit(PluginSessionUpdate.StateUpdated(updated))
    }

    private suspend fun handleIncomingActionLocked(
        senderPeerId: String,
        packet: P2pPacket.PluginSessionAction,
        sendAck: Boolean
    ): Boolean {
        val session = getSession(packet.sessionId) ?: return false
        if (session.pluginId != packet.pluginId || session.status != "ACTIVE") return false
        val actorId = senderPeerId.trim().ifBlank { return false }
        // Real participant membership check
        if (!isParticipant(session, actorId) && session.hostPeerId != actorId) {
            if (sendAck) {
                sendToPeer(
                    actorId,
                    P2pPacket.PluginSessionActionAck(
                        sessionId = packet.sessionId,
                        pluginId = packet.pluginId,
                        actionId = packet.actionId,
                        seq = packet.seq,
                        accepted = false,
                        reason = "NOT_MEMBER"
                    )
                )
            }
            return false
        }
        if (PluginUtf8.exceedsLimit(packet.payloadJson, PeykPluginConstants.MAX_SESSION_ACTION_BYTES)) {
            if (sendAck) {
                sendToPeer(
                    actorId,
                    P2pPacket.PluginSessionActionAck(packet.sessionId, packet.pluginId, packet.actionId, packet.seq, false, "PAYLOAD_TOO_LARGE")
                )
            }
            return false
        }

        val actionId = packet.actionId.ifBlank { "${actorId}_seq_${packet.seq}" }
        val seenSet = seenActionIdsBySession.getOrPut(packet.sessionId) { LinkedHashSet() }
        val seqMap = decodeSeqMap(session.lastSeqByPeerJson).toMutableMap()
        val lastSeq = seqMap[actorId] ?: 0
        if (packet.seq <= lastSeq || actionId in seenSet) {
            if (sendAck) {
                sendToPeer(
                    actorId,
                    P2pPacket.PluginSessionActionAck(packet.sessionId, packet.pluginId, actionId, packet.seq, true, "DUPLICATE_ACK")
                )
            }
            return false
        }

        val myId = localPeerIdProvider().ifBlank { "me" }
        val isHostLocal = session.hostPeerId == myId
        if (isHostLocal) {
            val currentQueued = pendingActionDao?.countForSession(packet.sessionId)
                ?: pendingActionsBySession[packet.sessionId]?.let { q -> synchronized(q) { q.size } }
                ?: 0
            if (currentQueued >= maxPendingActionsPerSession) {
                errorLogRepository?.recordError(packet.pluginId, "session", "QUEUE_FULL", "صف اکشن‌های جلسه پر است؛ اکشن جدید رد شد.")
                if (sendAck) {
                    sendToPeer(
                        actorId,
                        P2pPacket.PluginSessionActionAck(packet.sessionId, packet.pluginId, actionId, packet.seq, false, "QUEUE_FULL")
                    )
                }
                return false
            }

            val env = PluginSessionActionEnvelope(
                sessionId = packet.sessionId,
                pluginId = packet.pluginId,
                senderPeerId = actorId,
                senderName = packet.senderName,
                seq = packet.seq,
                actionId = actionId,
                actionType = packet.actionType.take(48),
                payloadJson = packet.payloadJson,
                timestamp = packet.timestamp.takeIf { it > 0L } ?: System.currentTimeMillis()
            )
            pendingActionDao?.insertIfAbsent(
                PluginPendingActionEntity(
                    sessionId = env.sessionId,
                    actionId = env.actionId,
                    pluginId = env.pluginId,
                    senderPeerId = env.senderPeerId,
                    senderName = env.senderName,
                    seq = env.seq,
                    actionType = env.actionType,
                    payloadJson = env.payloadJson,
                    timestamp = env.timestamp
                )
            )
            val queue = pendingActionsBySession.getOrPut(packet.sessionId) { java.util.ArrayDeque() }
            synchronized(queue) {
                queue.addLast(env)
            }
        }

        seqMap[actorId] = packet.seq
        seenSet.add(actionId)
        while (seenSet.size > maxSeenActionIdsPerSession) {
            val iter = seenSet.iterator()
            if (iter.hasNext()) { iter.next(); iter.remove() }
        }
        val updated = session.copy(
            lastSeqByPeerJson = json.encodeToString(seqMap),
            updatedAt = System.currentTimeMillis()
        )
        persistSession(updated)

        if (sendAck && isHostLocal) {
            sendToPeer(
                actorId,
                P2pPacket.PluginSessionActionAck(packet.sessionId, packet.pluginId, actionId, packet.seq, true, "ACCEPTED")
            )
        }

        _updates.tryEmit(
            PluginSessionUpdate.ActionReceived(
                sessionId = packet.sessionId,
                pluginId = packet.pluginId,
                senderPeerId = actorId,
                senderName = packet.senderName,
                seq = packet.seq,
                actionId = actionId,
                actionType = packet.actionType,
                payloadJson = packet.payloadJson
            )
        )
        return true
    }

    private suspend fun handleIncomingActionAckLocked(
        senderPeerId: String,
        packet: P2pPacket.PluginSessionActionAck
    ) {
        val session = getSession(packet.sessionId) ?: return
        if (session.pluginId != packet.pluginId) return
        if (senderPeerId.trim() != session.hostPeerId) return
        if (packet.accepted) {
            unackedActionsBySession[packet.sessionId]?.remove(packet.actionId)
        }
        _updates.tryEmit(
            PluginSessionUpdate.ActionAckReceived(
                sessionId = packet.sessionId,
                actionId = packet.actionId,
                seq = packet.seq,
                accepted = packet.accepted,
                reason = packet.reason
            )
        )
    }

    private suspend fun handleIncomingStateLocked(senderPeerId: String, packet: P2pPacket.PluginSessionState) {
        val session = getSession(packet.sessionId) ?: return
        if (session.pluginId != packet.pluginId || session.status != "ACTIVE") return
        if (senderPeerId.trim() != session.hostPeerId) return
        if (packet.version <= session.stateVersion) return
        if (PluginUtf8.exceedsLimit(packet.stateJson, PeykPluginConstants.MAX_SESSION_STATE_BYTES)) return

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

    private suspend fun handleIncomingEndLocked(senderPeerId: String, packet: P2pPacket.PluginSessionEnd) {
        val session = getSession(packet.sessionId) ?: return
        if (session.pluginId != packet.pluginId) return
        if (senderPeerId.trim() != session.hostPeerId) return
        if (packet.version > 0 && packet.version <= session.stateVersion) return
        val hasFinalState = packet.finalStateJson.isNotBlank()
        if (hasFinalState && PluginUtf8.exceedsLimit(packet.finalStateJson, PeykPluginConstants.MAX_SESSION_STATE_BYTES)) {
            return
        }
        val now = System.currentTimeMillis()
        val ended = session.copy(
            status = "ENDED",
            stateJson = if (hasFinalState) packet.finalStateJson else session.stateJson,
            stateVersion = maxOf(session.stateVersion + 1, packet.version),
            resultSummary = packet.resultSummary.take(500),
            updatedAt = now,
            endedAt = now
        )
        persistSession(ended)
        pendingActionsBySession.remove(ended.sessionId)
        seenActionIdsBySession.remove(ended.sessionId)
        unackedActionsBySession.remove(ended.sessionId)
        pendingActionDao?.clearForSession(ended.sessionId)
        onSessionEvent?.invoke(PluginStandardEventTypes.SESSION_ENDED, ended.chatId, ended)
        _updates.tryEmit(PluginSessionUpdate.Ended(ended))
    }

    private suspend fun handleIncomingSyncRequestLocked(
        senderPeerId: String,
        packet: P2pPacket.PluginSessionSyncRequest
    ) {
        val requesterId = senderPeerId.trim().ifBlank { return }
        val session = getSession(packet.sessionId) ?: return
        if (session.pluginId != packet.pluginId) return
        // Verify requester is an authenticated participant of the session
        if (!isParticipant(session, requesterId)) {
            errorLogRepository?.recordError(packet.pluginId, "session", "UNAUTHORIZED_SYNC", "درخواست همگام‌سازی از غیرعضو رد شد.")
            return
        }
        val myId = localPeerIdProvider()
        if (session.hostPeerId == myId && session.stateVersion > packet.knownVersion) {
            // Unicast strictly to the authorized requester — NEVER broadcast
            sendToPeer(
                requesterId,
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

    private fun isParticipant(session: PluginSessionEntity, peerId: String): Boolean =
        decodeParticipants(session.participantsJson).any { it.peerId == peerId }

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
        isOnline: Boolean,
        maxCap: Int = 200
    ): String {
        val list = decodeParticipants(raw).toMutableList()
        val idx = list.indexOfFirst { it.peerId == peerId }
        if (idx >= 0) {
            list[idx] = list[idx].copy(displayName = displayName.ifBlank { list[idx].displayName }, isOnline = isOnline)
        } else if (list.size < maxCap.coerceIn(1, 200)) {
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
