package com.example.p2p

import com.example.data.local.MessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.MessageType
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.repository.ChatRepository
import com.example.p2p.mesh.IncomingEnvelopeOutcome
import com.example.p2p.mesh.MeshAckPayload
import com.example.p2p.mesh.MeshChatReadPayload
import com.example.p2p.mesh.MeshDeletePayload
import com.example.p2p.mesh.MeshEditPayload
import com.example.p2p.mesh.MeshGroupMessagePayload
import com.example.p2p.mesh.MeshPayloadKind
import com.example.p2p.mesh.MeshPinPayload
import com.example.p2p.mesh.MeshReactionPayload
import com.example.p2p.mesh.MeshRouter
import com.example.p2p.mesh.MeshTextPayload
import com.example.p2p.mesh.OutboundDispatchItem
import com.example.p2p.mesh.PeerLinkKind
import com.example.p2p.mesh.PeerReachability
import kotlinx.coroutines.flow.first

/**
 * Coordinates encrypted Mesh routing, Store-Carry-Forward dispatch, peer announcements,
 * and incoming Mesh payload application for [P2pTransportEngine].
 */
internal class P2pMeshBridge(
    private val meshRouter: MeshRouter,
    private val chatRepository: ChatRepository,
    private val prefsRepository: UserPreferencesRepository,
    private val localDeviceIdProvider: () -> String,
    private val activeOpenChatIdProvider: () -> String?,
    private val activeSessionsProvider: () -> List<ClientSession>,
    private val directPeerIdsProvider: () -> Set<String>,
    private val directPeersMapProvider: () -> Map<String, String>,
    private val reachabilityProvider: () -> Map<String, PeerReachability>,
    private val isPeerDirectlyConnected: (String) -> Boolean,
    private val sendPacketToSession: (ClientSession, P2pPacket) -> Unit
) {
    suspend fun broadcastPeerAnnouncements() {
        val active = activeSessionsProvider()
        if (active.size < 2) return
        val directMap = directPeersMapProvider()
        active.forEach { targetSession ->
            val pid = targetSession.peerId ?: return@forEach
            val announcement = meshRouter.buildAnnouncementForDirectPeer(pid, directMap)
            if (announcement.peers.isNotEmpty()) {
                sendPacketToSession(targetSession, announcement)
            }
        }
    }

    fun dispatchItems(items: List<OutboundDispatchItem>) {
        if (items.isEmpty()) return
        val active = activeSessionsProvider()
        items.forEach { item ->
            val targetSession = active.firstOrNull { it.peerId == item.targetSessionPeerId }
            if (targetSession != null) {
                sendPacketToSession(targetSession, item.envelope)
            }
        }
    }

    suspend fun handleOutcome(outcome: IncomingEnvelopeOutcome) {
        when (outcome) {
            is IncomingEnvelopeOutcome.Dropped -> Unit

            is IncomingEnvelopeOutcome.ForwardOnly -> {
                dispatchItems(outcome.forwardToSessions)
            }

            is IncomingEnvelopeOutcome.DeliverRoom -> {
                dispatchItems(outcome.forwardToSessions)
                applyRoomPayload(outcome)
            }

            is IncomingEnvelopeOutcome.DeliverDirect -> {
                applyDirectPayload(outcome)
            }
        }
    }

    private suspend fun applyDirectPayload(outcome: IncomingEnvelopeOutcome.DeliverDirect) {
        val settings = prefsRepository.settingsFlow.first()
        when (outcome.payloadKind) {
            MeshPayloadKind.TEXT_MSG -> {
                val payload = meshRouter.decodeJson<MeshTextPayload>(outcome.plainJson) ?: return
                chatRepository.ensurePeerChat(
                    peerId = outcome.originPeerId,
                    displayName = payload.senderName.ifBlank { outcome.originName },
                    deviceAddress = "mesh"
                )
                val isChatOpen = activeOpenChatIdProvider() == outcome.originPeerId
                val ackStatus = if (isChatOpen && settings.sendReadReceipts) {
                    MessageStatus.READ
                } else {
                    MessageStatus.DELIVERED
                }
                val msg = MessageEntity(
                    id = payload.messageId,
                    chatId = outcome.originPeerId,
                    senderId = outcome.originPeerId,
                    senderName = payload.senderName.ifBlank { outcome.originName },
                    type = MessageType.TEXT,
                    content = payload.content,
                    replyToMessageId = payload.replyToMessageId,
                    replyToSenderName = payload.replyToSenderName,
                    replyToSnippet = payload.replyToSnippet,
                    forwardedFromName = payload.forwardedFromName,
                    status = ackStatus,
                    timestamp = payload.timestamp
                )
                chatRepository.saveMessage(msg, incrementUnread = !isChatOpen)

                val ackJson = meshRouter.encodeJson(MeshAckPayload(payload.messageId, ackStatus.name))
                val dispatches = meshRouter.enqueueOrCreateDirectEnvelope(
                    originName = settings.displayName,
                    targetPeerId = outcome.originPeerId,
                    chatId = outcome.originPeerId,
                    payloadKind = MeshPayloadKind.ACK,
                    plainJson = ackJson,
                    directPeerIds = directPeerIdsProvider()
                )
                dispatchItems(dispatches)
            }

            MeshPayloadKind.ACK -> {
                val ack = meshRouter.decodeJson<MeshAckPayload>(outcome.plainJson) ?: return
                val status = runCatching { MessageStatus.valueOf(ack.statusName) }.getOrNull() ?: return
                chatRepository.updateMessageStatus(ack.messageId, status)
                meshRouter.markPacketDeliveredById(ack.messageId)
            }

            MeshPayloadKind.CHAT_READ -> {
                chatRepository.markOutgoingMessagesRead(outcome.originPeerId)
            }

            MeshPayloadKind.EDIT_MSG -> {
                val edit = meshRouter.decodeJson<MeshEditPayload>(outcome.plainJson) ?: return
                chatRepository.editMessage(edit.messageId, edit.newContent)
            }

            MeshPayloadKind.DELETE_MSG -> {
                val del = meshRouter.decodeJson<MeshDeletePayload>(outcome.plainJson) ?: return
                chatRepository.deleteMessage(del.messageId)
            }

            MeshPayloadKind.PIN_MSG -> {
                val pin = meshRouter.decodeJson<MeshPinPayload>(outcome.plainJson) ?: return
                val targetChatId = chatRepository.getMessageChatId(pin.messageId) ?: outcome.originPeerId
                chatRepository.setMessagePinned(targetChatId, pin.messageId, pin.pinned)
            }

            MeshPayloadKind.REACTION -> {
                val react = meshRouter.decodeJson<MeshReactionPayload>(outcome.plainJson) ?: return
                chatRepository.applyRemoteReaction(react.messageId, react.emoji, react.added)
            }
        }
    }

    private suspend fun applyRoomPayload(outcome: IncomingEnvelopeOutcome.DeliverRoom) {
        val localDeviceId = localDeviceIdProvider()
        when (outcome.payloadKind) {
            MeshPayloadKind.GROUP_MSG -> {
                val gm = meshRouter.decodeJson<MeshGroupMessagePayload>(outcome.plainJson) ?: return
                val remoteSenderId = gm.senderId.ifBlank { outcome.originPeerId }
                if (!chatRepository.canRemoteSenderPostInRoom(gm.chatId, remoteSenderId)) {
                    return
                }
                val isChatOpen = activeOpenChatIdProvider() == gm.chatId
                val msgType = runCatching { MessageType.valueOf(gm.typeName) }.getOrDefault(MessageType.TEXT)
                val msg = MessageEntity(
                    id = gm.messageId,
                    chatId = gm.chatId,
                    senderId = if (remoteSenderId == localDeviceId) "me" else remoteSenderId,
                    senderName = gm.senderName,
                    type = msgType,
                    content = gm.content,
                    pollJson = gm.pollJson,
                    isSilent = gm.isSilent,
                    authorSignature = gm.authorSignature,
                    forwardedFromName = gm.forwardedFromName,
                    replyToMessageId = gm.replyToMessageId,
                    replyToSenderName = gm.replyToSenderName,
                    replyToSnippet = gm.replyToSnippet,
                    status = MessageStatus.READ,
                    timestamp = gm.timestamp
                )
                chatRepository.saveMessage(msg, incrementUnread = !isChatOpen)
            }

            MeshPayloadKind.EDIT_MSG -> {
                val edit = meshRouter.decodeJson<MeshEditPayload>(outcome.plainJson) ?: return
                chatRepository.editMessage(edit.messageId, edit.newContent)
            }

            MeshPayloadKind.DELETE_MSG -> {
                val del = meshRouter.decodeJson<MeshDeletePayload>(outcome.plainJson) ?: return
                chatRepository.deleteMessage(del.messageId)
            }

            MeshPayloadKind.PIN_MSG -> {
                val pin = meshRouter.decodeJson<MeshPinPayload>(outcome.plainJson) ?: return
                val targetChatId = chatRepository.getMessageChatId(pin.messageId) ?: outcome.chatId
                chatRepository.setMessagePinned(targetChatId, pin.messageId, pin.pinned)
            }

            MeshPayloadKind.REACTION -> {
                val react = meshRouter.decodeJson<MeshReactionPayload>(outcome.plainJson) ?: return
                chatRepository.applyRemoteReaction(react.messageId, react.emoji, react.added)
            }
        }
    }

    suspend fun sendDirectTextMessage(
        targetPeerId: String,
        message: MessageEntity,
        senderDisplayName: String
    ): Boolean {
        val directSession = activeSessionsProvider().firstOrNull { it.peerId == targetPeerId }
        if (directSession != null) {
            sendPacketToSession(
                directSession,
                P2pPacket.TextMessage(
                    messageId = message.id,
                    senderName = senderDisplayName,
                    content = message.content,
                    replyToMessageId = message.replyToMessageId,
                    replyToSenderName = message.replyToSenderName,
                    replyToSnippet = message.replyToSnippet,
                    forwardedFromName = message.forwardedFromName,
                    timestamp = message.timestamp
                )
            )
            return true
        }

        val payloadJson = meshRouter.encodeJson(
            MeshTextPayload(
                messageId = message.id,
                senderName = senderDisplayName,
                content = message.content,
                replyToMessageId = message.replyToMessageId,
                replyToSenderName = message.replyToSenderName,
                replyToSnippet = message.replyToSnippet,
                forwardedFromName = message.forwardedFromName,
                timestamp = message.timestamp
            )
        )
        val dispatches = meshRouter.enqueueOrCreateDirectEnvelope(
            packetId = message.id,
            originName = senderDisplayName,
            targetPeerId = targetPeerId,
            chatId = targetPeerId,
            payloadKind = MeshPayloadKind.TEXT_MSG,
            plainJson = payloadJson,
            directPeerIds = directPeerIdsProvider(),
            timestamp = message.timestamp,
            persistForCarryForward = true
        )
        dispatchItems(dispatches)
        val hasLiveRelayRoute = reachabilityProvider()[targetPeerId]?.kind == PeerLinkKind.RELAY
        return dispatches.isNotEmpty() && hasLiveRelayRoute
    }

    suspend fun sendRoomMessagePacket(packet: P2pPacket.GroupMessage): Boolean {
        val active = activeSessionsProvider()
        if (active.isNotEmpty()) {
            active.forEach { sendPacketToSession(it, packet) }
        }
        val payloadJson = meshRouter.encodeJson(
            MeshGroupMessagePayload(
                chatId = packet.chatId,
                messageId = packet.messageId,
                senderId = packet.senderId,
                senderName = packet.senderName,
                typeName = packet.typeName,
                content = packet.content,
                pollJson = packet.pollJson,
                isSilent = packet.isSilent,
                authorSignature = packet.authorSignature,
                forwardedFromName = packet.forwardedFromName,
                replyToMessageId = packet.replyToMessageId,
                replyToSenderName = packet.replyToSenderName,
                replyToSnippet = packet.replyToSnippet,
                timestamp = packet.timestamp
            )
        )
        val dispatches = meshRouter.createAndQueueRoomEnvelope(
            packetId = packet.messageId,
            originName = packet.senderName,
            chatId = packet.chatId,
            payloadKind = MeshPayloadKind.GROUP_MSG,
            plainJson = payloadJson,
            directPeerIds = directPeerIdsProvider(),
            timestamp = packet.timestamp
        )
        dispatchItems(dispatches)
        return active.isNotEmpty()
    }

    suspend fun sendMeshChatMutation(
        chatId: String,
        isRoom: Boolean,
        packet: P2pPacket
    ) {
        val directSessions = activeSessionsProvider()
        if (isRoom) {
            directSessions.forEach { sendPacketToSession(it, packet) }
        } else {
            directSessions.firstOrNull { it.peerId == chatId }?.let { sendPacketToSession(it, packet) }
        }

        val settings = prefsRepository.settingsFlow.first()
        val (kind, json) = when (packet) {
            is P2pPacket.EditMessage -> MeshPayloadKind.EDIT_MSG to meshRouter.encodeJson(
                MeshEditPayload(packet.messageId, packet.newContent)
            )
            is P2pPacket.DeleteMessage -> MeshPayloadKind.DELETE_MSG to meshRouter.encodeJson(
                MeshDeletePayload(packet.messageId)
            )
            is P2pPacket.PinMessage -> MeshPayloadKind.PIN_MSG to meshRouter.encodeJson(
                MeshPinPayload(packet.messageId, packet.pinned)
            )
            is P2pPacket.ReactionUpdate -> MeshPayloadKind.REACTION to meshRouter.encodeJson(
                MeshReactionPayload(packet.messageId, packet.emoji, packet.added)
            )
            else -> return
        }

        val directIds = directPeerIdsProvider()
        val dispatches = if (isRoom) {
            meshRouter.createAndQueueRoomEnvelope(
                originName = settings.displayName,
                chatId = chatId,
                payloadKind = kind,
                plainJson = json,
                directPeerIds = directIds
            )
        } else {
            if (isPeerDirectlyConnected(chatId)) return
            meshRouter.enqueueOrCreateDirectEnvelope(
                originName = settings.displayName,
                targetPeerId = chatId,
                chatId = chatId,
                payloadKind = kind,
                plainJson = json,
                directPeerIds = directIds
            )
        }
        dispatchItems(dispatches)
    }

    suspend fun sendChatReadReceipt(peerId: String) {
        val direct = activeSessionsProvider().firstOrNull { it.peerId == peerId }
        if (direct != null) {
            sendPacketToSession(direct, P2pPacket.ChatRead)
            return
        }
        if (reachabilityProvider()[peerId] != null) {
            val settings = prefsRepository.settingsFlow.first()
            val json = meshRouter.encodeJson(MeshChatReadPayload(localDeviceIdProvider(), System.currentTimeMillis()))
            val dispatches = meshRouter.enqueueOrCreateDirectEnvelope(
                originName = settings.displayName,
                targetPeerId = peerId,
                chatId = peerId,
                payloadKind = MeshPayloadKind.CHAT_READ,
                plainJson = json,
                directPeerIds = directPeerIdsProvider(),
                persistForCarryForward = false
            )
            dispatchItems(dispatches)
        }
    }
}
