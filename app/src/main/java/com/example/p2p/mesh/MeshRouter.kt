package com.example.p2p.mesh

import com.example.data.local.MeshDao
import com.example.data.local.MeshKnownPeerEntity
import com.example.data.local.MeshQueuedPacketEntity
import com.example.data.local.MeshSeenPacketEntity
import com.example.p2p.MeshPeerRouteDto
import com.example.p2p.P2pJson
import com.example.p2p.P2pPacket
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class PeerLinkKind {
    DIRECT,
    RELAY,
    OFFLINE
}

data class PeerReachability(
    val peerId: String,
    val displayName: String,
    val kind: PeerLinkKind,
    val hopCount: Int = 0,
    val viaPeerId: String? = null,
    val viaPeerName: String? = null
)

object MeshPayloadKind {
    const val TEXT_MSG = "TEXT_MSG"
    const val ACK = "ACK"
    const val CHAT_READ = "CHAT_READ"
    const val GROUP_MSG = "GROUP_MSG"
    const val EDIT_MSG = "EDIT_MSG"
    const val DELETE_MSG = "DELETE_MSG"
    const val PIN_MSG = "PIN_MSG"
    const val REACTION = "REACTION"
}

@Serializable
data class MeshTextPayload(
    val messageId: String,
    val senderName: String,
    val content: String,
    val replyToMessageId: String? = null,
    val replyToSenderName: String? = null,
    val replyToSnippet: String? = null,
    val forwardedFromName: String? = null,
    val timestamp: Long
)

@Serializable
data class MeshAckPayload(
    val messageId: String,
    val statusName: String
)

@Serializable
data class MeshChatReadPayload(
    val readerPeerId: String,
    val timestamp: Long
)

@Serializable
data class MeshGroupMessagePayload(
    val chatId: String,
    val messageId: String,
    val senderId: String,
    val senderName: String,
    val typeName: String,
    val content: String,
    val pollJson: String? = null,
    val isSilent: Boolean = false,
    val authorSignature: String? = null,
    val forwardedFromName: String? = null,
    val replyToMessageId: String? = null,
    val replyToSenderName: String? = null,
    val replyToSnippet: String? = null,
    val timestamp: Long
)

@Serializable
data class MeshEditPayload(
    val messageId: String,
    val newContent: String
)

@Serializable
data class MeshDeletePayload(
    val messageId: String
)

@Serializable
data class MeshPinPayload(
    val messageId: String,
    val pinned: Boolean
)

@Serializable
data class MeshReactionPayload(
    val messageId: String,
    val emoji: String,
    val added: Boolean
)

interface MeshPersistenceStore {
    suspend fun getQueuedPackets(now: Long): List<MeshQueuedPacketEntity>
    suspend fun getAwaitingKeyPackets(targetPeerId: String, now: Long): List<MeshQueuedPacketEntity>
    suspend fun upsertQueuedPacket(packet: MeshQueuedPacketEntity)
    suspend fun deleteQueuedPacket(packetId: String)
    suspend fun pruneExpiredQueuedPackets(now: Long)
    suspend fun countThirdPartyQueuedPackets(): Int
    suspend fun deleteOldestThirdPartyQueuedPackets(deleteCount: Int)
    suspend fun hasSeenPacket(packetId: String): Boolean
    suspend fun markPacketSeen(packetId: String, seenAt: Long)
    suspend fun pruneOldSeenPackets(cutoffMs: Long)
    suspend fun getAllKnownPeers(): List<MeshKnownPeerEntity>
    suspend fun getKnownPeer(peerId: String): MeshKnownPeerEntity?
    suspend fun upsertKnownPeer(peer: MeshKnownPeerEntity)
}

class RoomMeshPersistenceStore(private val dao: MeshDao) : MeshPersistenceStore {
    override suspend fun getQueuedPackets(now: Long): List<MeshQueuedPacketEntity> = dao.getQueuedPackets(now)
    override suspend fun getAwaitingKeyPackets(targetPeerId: String, now: Long): List<MeshQueuedPacketEntity> =
        dao.getAwaitingKeyPackets(targetPeerId, now)
    override suspend fun upsertQueuedPacket(packet: MeshQueuedPacketEntity) = dao.upsertQueuedPacket(packet)
    override suspend fun deleteQueuedPacket(packetId: String) = dao.deleteQueuedPacket(packetId)
    override suspend fun pruneExpiredQueuedPackets(now: Long) = dao.pruneExpiredQueuedPackets(now)
    override suspend fun countThirdPartyQueuedPackets(): Int = dao.countThirdPartyQueuedPackets()
    override suspend fun deleteOldestThirdPartyQueuedPackets(deleteCount: Int) =
        dao.deleteOldestThirdPartyQueuedPackets(deleteCount)
    override suspend fun hasSeenPacket(packetId: String): Boolean = dao.hasSeenPacket(packetId)
    override suspend fun markPacketSeen(packetId: String, seenAt: Long) =
        dao.markPacketSeen(MeshSeenPacketEntity(packetId, seenAt))
    override suspend fun pruneOldSeenPackets(cutoffMs: Long) = dao.pruneOldSeenPackets(cutoffMs)
    override suspend fun getAllKnownPeers(): List<MeshKnownPeerEntity> = dao.getAllKnownPeers()
    override suspend fun getKnownPeer(peerId: String): MeshKnownPeerEntity? = dao.getKnownPeer(peerId)
    override suspend fun upsertKnownPeer(peer: MeshKnownPeerEntity) = dao.upsertKnownPeer(peer)
}

class InMemoryMeshPersistenceStore : MeshPersistenceStore {
    private val queue = ConcurrentHashMap<String, MeshQueuedPacketEntity>()
    private val seen = ConcurrentHashMap<String, Long>()
    private val peers = ConcurrentHashMap<String, MeshKnownPeerEntity>()

    override suspend fun getQueuedPackets(now: Long): List<MeshQueuedPacketEntity> =
        queue.values.filter { it.expiresAt > now }.sortedBy { it.createdAt }

    override suspend fun getAwaitingKeyPackets(targetPeerId: String, now: Long): List<MeshQueuedPacketEntity> =
        queue.values.filter { it.awaitingTargetKey && it.targetPeerId == targetPeerId && it.expiresAt > now }
            .sortedBy { it.createdAt }

    override suspend fun upsertQueuedPacket(packet: MeshQueuedPacketEntity) {
        queue[packet.packetId] = packet
    }

    override suspend fun deleteQueuedPacket(packetId: String) {
        queue.remove(packetId)
    }

    override suspend fun pruneExpiredQueuedPackets(now: Long) {
        queue.entries.removeIf { it.value.expiresAt <= now }
    }

    override suspend fun countThirdPartyQueuedPackets(): Int =
        queue.values.count { !it.isLocalOrigin }

    override suspend fun deleteOldestThirdPartyQueuedPackets(deleteCount: Int) {
        if (deleteCount <= 0) return
        queue.values.filter { !it.isLocalOrigin }
            .sortedBy { it.createdAt }
            .take(deleteCount)
            .forEach { queue.remove(it.packetId) }
    }

    override suspend fun hasSeenPacket(packetId: String): Boolean = seen.containsKey(packetId)

    override suspend fun markPacketSeen(packetId: String, seenAt: Long) {
        seen[packetId] = seenAt
    }

    override suspend fun pruneOldSeenPackets(cutoffMs: Long) {
        seen.entries.removeIf { it.value < cutoffMs }
    }

    override suspend fun getAllKnownPeers(): List<MeshKnownPeerEntity> =
        peers.values.sortedByDescending { it.lastSeenAt }

    override suspend fun getKnownPeer(peerId: String): MeshKnownPeerEntity? = peers[peerId]

    override suspend fun upsertKnownPeer(peer: MeshKnownPeerEntity) {
        peers[peer.peerId] = peer
    }
}

data class OutboundDispatchItem(
    val targetSessionPeerId: String,
    val envelope: P2pPacket.MeshEnvelope
)

sealed interface IncomingEnvelopeOutcome {
    data object Dropped : IncomingEnvelopeOutcome
    data class DeliverDirect(
        val originPeerId: String,
        val originName: String,
        val originPublicKeyBase64: String,
        val chatId: String,
        val payloadKind: String,
        val plainJson: String,
        val hopCount: Int,
        val timestamp: Long
    ) : IncomingEnvelopeOutcome

    data class DeliverRoom(
        val originPeerId: String,
        val originName: String,
        val chatId: String,
        val payloadKind: String,
        val plainJson: String,
        val forwardToSessions: List<OutboundDispatchItem>,
        val timestamp: Long
    ) : IncomingEnvelopeOutcome

    data class ForwardOnly(
        val forwardToSessions: List<OutboundDispatchItem>
    ) : IncomingEnvelopeOutcome
}

class MeshRouter(
    val localPeerId: String,
    private val localKeyPair: MeshKeyPair,
    private val store: MeshPersistenceStore
) {
    companion object {
        const val ROOM_TARGET_PREFIX = "ROOM:"
        const val DEFAULT_TTL = 6
        const val PACKET_TTL_MS = 72L * 60L * 60L * 1000L
        const val SEEN_RETENTION_MS = 7L * 24L * 60L * 60L * 1000L
        const val MAX_THIRD_PARTY_QUEUE = 200
        const val MAX_ROOM_HOPS = 6

        fun roomTargetId(chatId: String): String = "$ROOM_TARGET_PREFIX$chatId"
        fun isRoomTarget(targetPeerId: String): Boolean = targetPeerId.startsWith(ROOM_TARGET_PREFIX)
        fun extractRoomChatId(targetPeerId: String): String = targetPeerId.removePrefix(ROOM_TARGET_PREFIX)
    }

    /**
     * In-memory active relay routes learned from live neighbors:
     * peerId -> (viaPeerId, hopCount, displayName, lastUpdatedMs)
     */
    private val liveRelayRoutes = ConcurrentHashMap<String, PeerReachability>()

    fun clearLiveRoutesVia(disconnectedDirectPeerId: String) {
        liveRelayRoutes.entries.removeIf { it.value.viaPeerId == disconnectedDirectPeerId }
    }

    fun clearAllLiveRoutes() {
        liveRelayRoutes.clear()
    }

    suspend fun registerDirectPeer(
        peerId: String,
        displayName: String,
        publicKeyBase64: String?,
        now: Long = System.currentTimeMillis(),
        localDisplayName: String = ""
    ): List<OutboundDispatchItem> {
        if (peerId.isBlank() || peerId == localPeerId) return emptyList()
        val existing = store.getKnownPeer(peerId)
        val validKey = publicKeyBase64?.takeIf { MeshCrypto.isValidPublicKey(it) }
            ?: existing?.publicKeyBase64.orEmpty()
        store.upsertKnownPeer(
            MeshKnownPeerEntity(
                peerId = peerId,
                displayName = displayName.ifBlank { existing?.displayName ?: peerId },
                publicKeyBase64 = validKey,
                viaPeerId = null,
                hopCount = 0,
                lastSeenAt = now
            )
        )
        liveRelayRoutes.remove(peerId)
        return if (validKey.isNotBlank()) {
            sealAwaitingPacketsForPeer(
                targetPeerId = peerId,
                targetPublicKeyBase64 = validKey,
                dispatchViaPeerId = peerId,
                now = now,
                localDisplayName = localDisplayName
            )
        } else {
            emptyList()
        }
    }

    suspend fun registerRelayedAnnouncements(
        fromDirectPeerId: String,
        fromDirectPeerName: String,
        announcements: List<MeshPeerRouteDto>,
        directPeerIds: Set<String>,
        now: Long = System.currentTimeMillis(),
        localDisplayName: String = ""
    ): List<OutboundDispatchItem> {
        val newlySealed = mutableListOf<OutboundDispatchItem>()
        for (dto in announcements) {
            if (dto.peerId.isBlank() || dto.peerId == localPeerId || dto.peerId in directPeerIds) continue
            val newHopCount = (dto.hopCount + 1).coerceAtMost(MAX_ROOM_HOPS)
            if (newHopCount > MAX_ROOM_HOPS) continue

            val existing = store.getKnownPeer(dto.peerId)
            val validNewKey = dto.publicKeyBase64.takeIf { MeshCrypto.isValidPublicKey(it) }
            // Key pinning against spoofing from unauthenticated relays:
            // keep the first valid key we learned unless the key wasn't set yet.
            val effectiveKey = when {
                existing != null && existing.publicKeyBase64.isNotBlank() -> existing.publicKeyBase64
                validNewKey != null -> validNewKey
                else -> ""
            }
            if (existing != null && existing.publicKeyBase64.isNotBlank() &&
                validNewKey != null && existing.publicKeyBase64 != validNewKey
            ) {
                continue
            }

            store.upsertKnownPeer(
                MeshKnownPeerEntity(
                    peerId = dto.peerId,
                    displayName = dto.displayName.ifBlank { existing?.displayName ?: dto.peerId },
                    publicKeyBase64 = effectiveKey,
                    viaPeerId = fromDirectPeerId,
                    hopCount = newHopCount,
                    lastSeenAt = now
                )
            )

            val currentLive = liveRelayRoutes[dto.peerId]
            if (currentLive == null || newHopCount <= currentLive.hopCount || currentLive.viaPeerId == fromDirectPeerId) {
                liveRelayRoutes[dto.peerId] = PeerReachability(
                    peerId = dto.peerId,
                    displayName = dto.displayName.ifBlank { existing?.displayName ?: dto.peerId },
                    kind = PeerLinkKind.RELAY,
                    hopCount = newHopCount,
                    viaPeerId = fromDirectPeerId,
                    viaPeerName = fromDirectPeerName.ifBlank { fromDirectPeerId }
                )
            }

            if (effectiveKey.isNotBlank()) {
                newlySealed += sealAwaitingPacketsForPeer(
                    targetPeerId = dto.peerId,
                    targetPublicKeyBase64 = effectiveKey,
                    dispatchViaPeerId = fromDirectPeerId,
                    now = now,
                    localDisplayName = localDisplayName
                )
            }
        }
        return newlySealed
    }

    suspend fun buildAnnouncementForDirectPeer(
        recipientDirectPeerId: String,
        directPeers: Map<String, String> // peerId -> displayName
    ): P2pPacket.MeshPeerAnnouncement {
        val routes = mutableListOf<MeshPeerRouteDto>()
        val knownMap = store.getAllKnownPeers().associateBy { it.peerId }
        for ((peerId, name) in directPeers) {
            if (peerId == recipientDirectPeerId || peerId == localPeerId) continue
            routes += MeshPeerRouteDto(
                peerId = peerId,
                displayName = name,
                publicKeyBase64 = knownMap[peerId]?.publicKeyBase64.orEmpty(),
                hopCount = 1,
                viaPeerId = localPeerId,
                lastSeenAt = System.currentTimeMillis()
            )
        }
        for ((peerId, route) in liveRelayRoutes) {
            if (peerId == recipientDirectPeerId || peerId == localPeerId || route.viaPeerId == recipientDirectPeerId) continue
            if (routes.any { it.peerId == peerId }) continue
            routes += MeshPeerRouteDto(
                peerId = peerId,
                displayName = route.displayName,
                publicKeyBase64 = knownMap[peerId]?.publicKeyBase64.orEmpty(),
                hopCount = route.hopCount,
                viaPeerId = route.viaPeerId,
                lastSeenAt = System.currentTimeMillis()
            )
        }
        return P2pPacket.MeshPeerAnnouncement(
            senderPeerId = localPeerId,
            peers = routes
        )
    }

    fun getReachabilitySnapshot(directPeers: Map<String, String>): Map<String, PeerReachability> {
        val result = linkedMapOf<String, PeerReachability>()
        directPeers.forEach { (peerId, name) ->
            result[peerId] = PeerReachability(
                peerId = peerId,
                displayName = name,
                kind = PeerLinkKind.DIRECT,
                hopCount = 0
            )
        }
        liveRelayRoutes.forEach { (peerId, route) ->
            if (!result.containsKey(peerId) && route.viaPeerId != null && directPeers.containsKey(route.viaPeerId)) {
                result[peerId] = route
            }
        }
        return result
    }

    suspend fun enqueueOrCreateDirectEnvelope(
        packetId: String = UUID.randomUUID().toString(),
        originName: String,
        targetPeerId: String,
        chatId: String = targetPeerId,
        payloadKind: String,
        plainJson: String,
        directPeerIds: Set<String>,
        timestamp: Long = System.currentTimeMillis(),
        persistForCarryForward: Boolean = true
    ): List<OutboundDispatchItem> {
        val expiresAt = timestamp + PACKET_TTL_MS
        val knownTarget = store.getKnownPeer(targetPeerId)
        val targetPubKey = knownTarget?.publicKeyBase64.orEmpty()

        if (targetPubKey.isBlank() || !MeshCrypto.isValidPublicKey(targetPubKey)) {
            if (persistForCarryForward) {
                store.upsertQueuedPacket(
                    MeshQueuedPacketEntity(
                        packetId = packetId,
                        originPeerId = localPeerId,
                        targetPeerId = targetPeerId,
                        chatId = chatId,
                        hopCount = 0,
                        ttl = DEFAULT_TTL,
                        pathCsv = localPeerId,
                        isLocalOrigin = true,
                        awaitingTargetKey = true,
                        pendingPayloadKind = payloadKind,
                        pendingPlainJson = plainJson,
                        envelopeJson = "",
                        createdAt = timestamp,
                        expiresAt = expiresAt
                    )
                )
            }
            return emptyList()
        }

        val envelope = buildSignedEncryptedEnvelope(
            packetId = packetId,
            originName = originName,
            targetPeerId = targetPeerId,
            targetPublicKeyBase64 = targetPubKey,
            chatId = chatId,
            payloadKind = payloadKind,
            plainJson = plainJson,
            timestamp = timestamp
        ) ?: return emptyList()

        store.markPacketSeen(packetId, timestamp)

        val targets = selectForwardSessions(
            targetPeerId = targetPeerId,
            visited = setOf(localPeerId),
            directPeerIds = directPeerIds
        )

        // Retain in local outbox for Store-Carry-Forward if target isn't directly connected
        // (or until ACK arrives / direct delivery succeeds).
        val deliveredDirectly = targetPeerId in directPeerIds && targets.any { it == targetPeerId }
        if (persistForCarryForward && !deliveredDirectly) {
            val forwardedTo = (setOf(localPeerId) + targets).joinToString(",")
            store.upsertQueuedPacket(
                MeshQueuedPacketEntity(
                    packetId = packetId,
                    originPeerId = localPeerId,
                    targetPeerId = targetPeerId,
                    chatId = chatId,
                    hopCount = 0,
                    ttl = DEFAULT_TTL,
                    pathCsv = forwardedTo,
                    isLocalOrigin = true,
                    awaitingTargetKey = false,
                    envelopeJson = P2pJson.encodePacket(envelope),
                    createdAt = timestamp,
                    expiresAt = expiresAt
                )
            )
        }

        return targets.map { sessionPeerId ->
            OutboundDispatchItem(sessionPeerId, envelope)
        }
    }

    suspend fun createAndQueueRoomEnvelope(
        packetId: String = UUID.randomUUID().toString(),
        originName: String,
        chatId: String,
        payloadKind: String,
        plainJson: String,
        directPeerIds: Set<String>,
        timestamp: Long = System.currentTimeMillis()
    ): List<OutboundDispatchItem> {
        val targetId = roomTargetId(chatId)
        val payloadB64 = MeshCrypto.encodeBase64(plainJson.toByteArray(StandardCharsets.UTF_8))
        val sig = MeshCrypto.signEnvelope(
            packetId = packetId,
            originPeerId = localPeerId,
            targetPeerId = targetId,
            chatId = chatId,
            payloadKind = payloadKind,
            isEncrypted = false,
            ivBase64 = "",
            payloadBase64 = payloadB64,
            timestamp = timestamp,
            privateKeyBase64 = localKeyPair.privateKeyBase64
        )
        val envelope = P2pPacket.MeshEnvelope(
            packetId = packetId,
            originPeerId = localPeerId,
            originName = originName,
            originPublicKeyBase64 = localKeyPair.publicKeyBase64,
            targetPeerId = targetId,
            chatId = chatId,
            hopCount = 0,
            ttl = DEFAULT_TTL,
            visitedPeerIds = listOf(localPeerId),
            payloadKind = payloadKind,
            isEncrypted = false,
            ivBase64 = "",
            payloadBase64 = payloadB64,
            signatureBase64 = sig,
            timestamp = timestamp
        )
        store.markPacketSeen(packetId, timestamp)

        val targets = directPeerIds.filter { it != localPeerId }
        val visited = (setOf(localPeerId) + targets).joinToString(",")
        store.upsertQueuedPacket(
            MeshQueuedPacketEntity(
                packetId = packetId,
                originPeerId = localPeerId,
                targetPeerId = targetId,
                chatId = chatId,
                hopCount = 0,
                ttl = DEFAULT_TTL,
                pathCsv = visited,
                isLocalOrigin = true,
                awaitingTargetKey = false,
                envelopeJson = P2pJson.encodePacket(envelope),
                createdAt = timestamp,
                expiresAt = timestamp + PACKET_TTL_MS
            )
        )
        return targets.map { OutboundDispatchItem(it, envelope) }
    }

    suspend fun onIncomingEnvelope(
        envelope: P2pPacket.MeshEnvelope,
        fromDirectPeerId: String,
        directPeerIds: Set<String>,
        allowMeshRelay: Boolean,
        now: Long = System.currentTimeMillis()
    ): IncomingEnvelopeOutcome {
        if (envelope.ttl <= 0 || envelope.originPeerId.isBlank() || envelope.originPeerId == localPeerId) {
            return IncomingEnvelopeOutcome.Dropped
        }
        if (localPeerId in envelope.visitedPeerIds) {
            return IncomingEnvelopeOutcome.Dropped
        }
        if (store.hasSeenPacket(envelope.packetId)) {
            return IncomingEnvelopeOutcome.Dropped
        }

        // Verify signature & check pinned key consistency
        val sigOk = MeshCrypto.verifyEnvelopeSignature(
            packetId = envelope.packetId,
            originPeerId = envelope.originPeerId,
            targetPeerId = envelope.targetPeerId,
            chatId = envelope.chatId,
            payloadKind = envelope.payloadKind,
            isEncrypted = envelope.isEncrypted,
            ivBase64 = envelope.ivBase64,
            payloadBase64 = envelope.payloadBase64,
            timestamp = envelope.timestamp,
            signatureBase64 = envelope.signatureBase64,
            publicKeyBase64 = envelope.originPublicKeyBase64
        )
        if (!sigOk) {
            return IncomingEnvelopeOutcome.Dropped
        }

        val knownOrigin = store.getKnownPeer(envelope.originPeerId)
        if (knownOrigin != null &&
            knownOrigin.publicKeyBase64.isNotBlank() &&
            knownOrigin.publicKeyBase64 != envelope.originPublicKeyBase64 &&
            fromDirectPeerId != envelope.originPeerId
        ) {
            // Relayed spoof attempt with mismatched key
            return IncomingEnvelopeOutcome.Dropped
        }

        store.markPacketSeen(envelope.packetId, now)

        // Learn/update origin route so reverse ACKs find their way back
        if (knownOrigin == null || knownOrigin.publicKeyBase64.isBlank() || fromDirectPeerId == envelope.originPeerId) {
            store.upsertKnownPeer(
                MeshKnownPeerEntity(
                    peerId = envelope.originPeerId,
                    displayName = envelope.originName.ifBlank { knownOrigin?.displayName ?: envelope.originPeerId },
                    publicKeyBase64 = envelope.originPublicKeyBase64,
                    viaPeerId = if (fromDirectPeerId == envelope.originPeerId) null else fromDirectPeerId,
                    hopCount = envelope.hopCount + 1,
                    lastSeenAt = now
                )
            )
        }
        if (fromDirectPeerId != envelope.originPeerId && envelope.originPeerId !in directPeerIds) {
            val fromName = store.getKnownPeer(fromDirectPeerId)?.displayName ?: fromDirectPeerId
            val hop = (envelope.hopCount + 1).coerceAtMost(MAX_ROOM_HOPS)
            val prev = liveRelayRoutes[envelope.originPeerId]
            if (prev == null || hop <= prev.hopCount) {
                liveRelayRoutes[envelope.originPeerId] = PeerReachability(
                    peerId = envelope.originPeerId,
                    displayName = envelope.originName.ifBlank { envelope.originPeerId },
                    kind = PeerLinkKind.RELAY,
                    hopCount = hop,
                    viaPeerId = fromDirectPeerId,
                    viaPeerName = fromName
                )
            }
        }

        // Case 1: Addressed specifically to us
        if (envelope.targetPeerId == localPeerId) {
            val plainBytes = if (envelope.isEncrypted) {
                MeshCrypto.decryptFromPeer(
                    ivBase64 = envelope.ivBase64,
                    cipherBase64 = envelope.payloadBase64,
                    recipientPrivateKeyBase64 = localKeyPair.privateKeyBase64,
                    senderPublicKeyBase64 = envelope.originPublicKeyBase64,
                    packetId = envelope.packetId
                ) ?: return IncomingEnvelopeOutcome.Dropped
            } else {
                runCatching { MeshCrypto.decodeBase64(envelope.payloadBase64) }.getOrNull()
                    ?: return IncomingEnvelopeOutcome.Dropped
            }
            val plainJson = String(plainBytes, StandardCharsets.UTF_8)
            return IncomingEnvelopeOutcome.DeliverDirect(
                originPeerId = envelope.originPeerId,
                originName = envelope.originName,
                originPublicKeyBase64 = envelope.originPublicKeyBase64,
                chatId = envelope.originPeerId,
                payloadKind = envelope.payloadKind,
                plainJson = plainJson,
                hopCount = envelope.hopCount,
                timestamp = envelope.timestamp
            )
        }

        // Case 2: Room broadcast (grp_ / ch_)
        if (isRoomTarget(envelope.targetPeerId)) {
            val plainBytes = runCatching { MeshCrypto.decodeBase64(envelope.payloadBase64) }.getOrNull()
                ?: return IncomingEnvelopeOutcome.Dropped
            val plainJson = String(plainBytes, StandardCharsets.UTF_8)
            val roomChatId = extractRoomChatId(envelope.targetPeerId)
            val forwards = if (allowMeshRelay && envelope.ttl > 1) {
                prepareForwardAndStore(envelope, fromDirectPeerId, directPeerIds, now)
            } else {
                emptyList()
            }
            return IncomingEnvelopeOutcome.DeliverRoom(
                originPeerId = envelope.originPeerId,
                originName = envelope.originName,
                chatId = roomChatId,
                payloadKind = envelope.payloadKind,
                plainJson = plainJson,
                forwardToSessions = forwards,
                timestamp = envelope.timestamp
            )
        }

        // Case 3: Third-party unicast DM envelope
        if (!allowMeshRelay) {
            return IncomingEnvelopeOutcome.Dropped
        }
        val forwards = prepareForwardAndStore(envelope, fromDirectPeerId, directPeerIds, now)
        return IncomingEnvelopeOutcome.ForwardOnly(forwards)
    }

    suspend fun flushQueuedForConnectedPeer(
        connectedPeerId: String,
        directPeerIds: Set<String>,
        allowMeshRelay: Boolean,
        now: Long = System.currentTimeMillis(),
        localDisplayName: String = ""
    ): List<OutboundDispatchItem> {
        store.pruneExpiredQueuedPackets(now)
        store.pruneOldSeenPackets(now - SEEN_RETENTION_MS)

        val out = mutableListOf<OutboundDispatchItem>()
        val known = store.getKnownPeer(connectedPeerId)
        if (known != null && known.publicKeyBase64.isNotBlank()) {
            out += sealAwaitingPacketsForPeer(
                targetPeerId = connectedPeerId,
                targetPublicKeyBase64 = known.publicKeyBase64,
                dispatchViaPeerId = connectedPeerId,
                now = now,
                localDisplayName = localDisplayName
            )
        }

        val queued = store.getQueuedPackets(now)
        for (item in queued) {
            if (item.awaitingTargetKey || item.envelopeJson.isBlank()) continue
            if (!item.isLocalOrigin && !allowMeshRelay) continue
            if (item.ttl <= 0) {
                store.deleteQueuedPacket(item.packetId)
                continue
            }
            val alreadyDeliveredNodes = item.pathCsv.split(",").filter { it.isNotBlank() }.toSet()
            if (connectedPeerId in alreadyDeliveredNodes) continue

            val envelope = P2pJson.decodePacket(item.envelopeJson) as? P2pPacket.MeshEnvelope ?: continue
            val isFinalTarget = item.targetPeerId == connectedPeerId
            if (isFinalTarget || isRoomTarget(item.targetPeerId) || item.targetPeerId !in directPeerIds) {
                out += OutboundDispatchItem(connectedPeerId, envelope)
                if (isFinalTarget && !item.isLocalOrigin) {
                    // Carry-forward relay handed directly to final recipient
                    store.deleteQueuedPacket(item.packetId)
                } else {
                    val updatedPath = (alreadyDeliveredNodes + connectedPeerId).joinToString(",")
                    store.upsertQueuedPacket(item.copy(pathCsv = updatedPath))
                }
            }
        }
        return out
    }

    suspend fun markPacketDeliveredById(packetId: String) {
        store.deleteQueuedPacket(packetId)
    }

    private suspend fun prepareForwardAndStore(
        envelope: P2pPacket.MeshEnvelope,
        fromDirectPeerId: String,
        directPeerIds: Set<String>,
        now: Long
    ): List<OutboundDispatchItem> {
        val nextTtl = envelope.ttl - 1
        if (nextTtl <= 0) return emptyList()

        val updatedVisited = (envelope.visitedPeerIds + localPeerId + fromDirectPeerId).distinct()
        val forwardedEnvelope = envelope.copy(
            hopCount = envelope.hopCount + 1,
            ttl = nextTtl,
            visitedPeerIds = updatedVisited
        )

        val visitedSet = updatedVisited.toSet()
        val targets = selectForwardSessions(
            targetPeerId = envelope.targetPeerId,
            visited = visitedSet,
            directPeerIds = directPeerIds
        )

        val deliveredDirectlyToTarget =
            !isRoomTarget(envelope.targetPeerId) &&
                envelope.targetPeerId in directPeerIds &&
                envelope.targetPeerId in targets

        if (!deliveredDirectlyToTarget) {
            enforceThirdPartyBudget()
            val storedVisited = (visitedSet + targets).joinToString(",")
            store.upsertQueuedPacket(
                MeshQueuedPacketEntity(
                    packetId = envelope.packetId,
                    originPeerId = envelope.originPeerId,
                    targetPeerId = envelope.targetPeerId,
                    chatId = envelope.chatId,
                    hopCount = forwardedEnvelope.hopCount,
                    ttl = forwardedEnvelope.ttl,
                    pathCsv = storedVisited,
                    isLocalOrigin = false,
                    awaitingTargetKey = false,
                    envelopeJson = P2pJson.encodePacket(forwardedEnvelope),
                    createdAt = envelope.timestamp,
                    expiresAt = envelope.timestamp + PACKET_TTL_MS
                )
            )
        }

        return targets.map { OutboundDispatchItem(it, forwardedEnvelope) }
    }

    private suspend fun selectForwardSessions(
        targetPeerId: String,
        visited: Set<String>,
        directPeerIds: Set<String>
    ): List<String> {
        if (!isRoomTarget(targetPeerId)) {
            if (targetPeerId in directPeerIds && targetPeerId !in visited) {
                return listOf(targetPeerId)
            }
            val liveVia = liveRelayRoutes[targetPeerId]?.viaPeerId
            if (liveVia != null && liveVia in directPeerIds && liveVia !in visited) {
                return listOf(liveVia)
            }
            val storedVia = store.getKnownPeer(targetPeerId)?.viaPeerId
            if (storedVia != null && storedVia in directPeerIds && storedVia !in visited) {
                return listOf(storedVia)
            }
        }
        return directPeerIds.filter { it != localPeerId && it !in visited }
    }

    private suspend fun sealAwaitingPacketsForPeer(
        targetPeerId: String,
        targetPublicKeyBase64: String,
        dispatchViaPeerId: String = targetPeerId,
        now: Long,
        localDisplayName: String = ""
    ): List<OutboundDispatchItem> {
        val awaiting = store.getAwaitingKeyPackets(targetPeerId, now)
        if (awaiting.isEmpty()) return emptyList()
        val sealed = mutableListOf<OutboundDispatchItem>()
        for (item in awaiting) {
            val envelope = buildSignedEncryptedEnvelope(
                packetId = item.packetId,
                originName = localDisplayName.ifBlank { item.originPeerId },
                targetPeerId = targetPeerId,
                targetPublicKeyBase64 = targetPublicKeyBase64,
                chatId = item.chatId,
                payloadKind = item.pendingPayloadKind,
                plainJson = item.pendingPlainJson,
                timestamp = item.createdAt
            ) ?: continue
            store.markPacketSeen(item.packetId, now)
            val updatedPath = listOf(localPeerId, dispatchViaPeerId).distinct().joinToString(",")
            store.upsertQueuedPacket(
                item.copy(
                    awaitingTargetKey = false,
                    pendingPayloadKind = "",
                    pendingPlainJson = "",
                    envelopeJson = P2pJson.encodePacket(envelope),
                    pathCsv = updatedPath
                )
            )
            sealed += OutboundDispatchItem(dispatchViaPeerId, envelope)
        }
        return sealed
    }

    private fun buildSignedEncryptedEnvelope(
        packetId: String,
        originName: String,
        targetPeerId: String,
        targetPublicKeyBase64: String,
        chatId: String,
        payloadKind: String,
        plainJson: String,
        timestamp: Long
    ): P2pPacket.MeshEnvelope? {
        val box = MeshCrypto.encryptForPeer(
            plaintext = plainJson.toByteArray(StandardCharsets.UTF_8),
            senderPrivateKeyBase64 = localKeyPair.privateKeyBase64,
            recipientPublicKeyBase64 = targetPublicKeyBase64,
            packetId = packetId
        ) ?: return null

        val sig = MeshCrypto.signEnvelope(
            packetId = packetId,
            originPeerId = localPeerId,
            targetPeerId = targetPeerId,
            chatId = chatId,
            payloadKind = payloadKind,
            isEncrypted = true,
            ivBase64 = box.ivBase64,
            payloadBase64 = box.cipherBase64,
            timestamp = timestamp,
            privateKeyBase64 = localKeyPair.privateKeyBase64
        )
        return P2pPacket.MeshEnvelope(
            packetId = packetId,
            originPeerId = localPeerId,
            originName = originName,
            originPublicKeyBase64 = localKeyPair.publicKeyBase64,
            targetPeerId = targetPeerId,
            chatId = chatId,
            hopCount = 0,
            ttl = DEFAULT_TTL,
            visitedPeerIds = listOf(localPeerId),
            payloadKind = payloadKind,
            isEncrypted = true,
            ivBase64 = box.ivBase64,
            payloadBase64 = box.cipherBase64,
            signatureBase64 = sig,
            timestamp = timestamp
        )
    }

    private suspend fun enforceThirdPartyBudget() {
        val count = store.countThirdPartyQueuedPackets()
        if (count >= MAX_THIRD_PARTY_QUEUE) {
            store.deleteOldestThirdPartyQueuedPackets(count - MAX_THIRD_PARTY_QUEUE + 1)
        }
    }

    inline fun <reified T> encodeJson(value: T): String = P2pJson.codec.encodeToString(value)
    inline fun <reified T> decodeJson(raw: String): T? =
        runCatching { P2pJson.codec.decodeFromString<T>(raw) }.getOrNull()
}
