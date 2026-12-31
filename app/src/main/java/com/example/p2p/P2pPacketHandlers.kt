package com.example.p2p

import com.example.data.local.CallLogEntity
import com.example.data.local.CallStatus
import com.example.data.local.ChatType
import com.example.data.local.FileDownloadState
import com.example.data.local.GroupMemberEntity
import com.example.data.local.MemberRole
import com.example.data.local.MessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.MessageType
import com.example.data.prefs.UserSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

internal suspend fun P2pTransportEngine.processIncomingPacket(session: ClientSession, packet: P2pPacket) {
    if (!session.isAuthenticated) {
        when (packet) {
            is P2pPacket.Heartbeat,
            is P2pPacket.Handshake,
            is P2pPacket.AuthChallenge,
            is P2pPacket.AuthSubmit,
            is P2pPacket.AuthResult -> Unit
            else -> return
        }
    }

    when (packet) {
        is P2pPacket.Heartbeat -> Unit
        is P2pPacket.Handshake -> handleHandshakePacket(session, packet)
        is P2pPacket.PeerCapabilities -> {
            session.confirmDownloadPrivate = packet.confirmDownloadPrivate
            session.confirmDownloadRooms = packet.confirmDownloadRooms
        }
        is P2pPacket.AuthChallenge -> {
            val peerId = packet.peerId.ifBlank { session.peerId ?: return }
            val name = packet.displayName.ifBlank { session.peerName }
            _authEvents.emit(AuthSignalingEvent.ChallengeReceived(peerId, name))
        }
        is P2pPacket.AuthSubmit -> handleAuthSubmitPacket(session, packet)
        is P2pPacket.AuthResult -> {
            _authEvents.emit(
                AuthSignalingEvent.ResultReceived(
                    peerId = session.peerId ?: "",
                    displayName = session.peerName,
                    accepted = packet.accepted,
                    message = packet.message
                )
            )
        }
        is P2pPacket.ProfileUpdate -> {
            val peerId = packet.peerId.ifBlank { session.peerId ?: return }
            session.peerName = packet.displayName
            if (!packet.publicKeyBase64.isNullOrBlank()) {
                meshRouter.registerDirectPeer(peerId, packet.displayName, packet.publicKeyBase64)
            }
            refreshConnectionState()
            chatRepository.ensurePeerChat(
                peerId = peerId,
                displayName = packet.displayName,
                deviceAddress = session.remoteIp ?: "",
                avatarBase64 = packet.avatarBase64
            )
        }
        is P2pPacket.TextMessage -> handleTextMessagePacket(session, packet)
        is P2pPacket.GroupSync -> handleGroupSyncPacket(packet)
        is P2pPacket.GroupMessage -> handleGroupMessagePacket(session, packet)
        is P2pPacket.PollVote -> {
            chatRepository.applyRemotePollVote(packet.messageId, packet.optionIndex, packet.delta)
            val voterId = session.peerId ?: ""
            if (voterId.isNotBlank() && packet.delta > 0) {
                onGroupPollVoteForBots?.invoke(
                    packet.chatId,
                    packet.messageId,
                    voterId,
                    session.peerName.ifBlank { "عضو گروه" },
                    packet.optionIndex
                )
            }
            relayToOtherSessions(session.sessionId, packet)
        }
        is P2pPacket.ChannelViewAck -> {
            chatRepository.incrementChannelView(packet.messageId)
            relayToOtherSessions(session.sessionId, packet)
        }
        is P2pPacket.GroupMemberAction -> handleGroupMemberActionPacket(session, packet)
        is P2pPacket.RoomJoinRequest -> handleRoomJoinRequestPacket(session, packet)
        is P2pPacket.TypingState -> handleTypingStatePacket(session, packet)
        is P2pPacket.MessageAck -> {
            val status = runCatching { MessageStatus.valueOf(packet.statusName) }.getOrNull() ?: return
            chatRepository.updateMessageStatus(packet.messageId, status)
        }
        is P2pPacket.ChatRead -> {
            val peerId = session.peerId ?: return
            chatRepository.markOutgoingMessagesRead(peerId)
        }
        is P2pPacket.EditMessage -> {
            chatRepository.editMessage(packet.messageId, packet.newContent)
            relayToOtherSessions(session.sessionId, packet)
        }
        is P2pPacket.DeleteMessage -> {
            chatRepository.deleteMessage(packet.messageId)
            relayToOtherSessions(session.sessionId, packet)
        }
        is P2pPacket.PinMessage -> {
            val targetChatId = chatRepository.getMessageChatId(packet.messageId) ?: session.peerId ?: return
            chatRepository.setMessagePinned(targetChatId, packet.messageId, packet.pinned)
            relayToOtherSessions(session.sessionId, packet)
        }
        is P2pPacket.ReactionUpdate -> {
            chatRepository.applyRemoteReaction(packet.messageId, packet.emoji, packet.added)
            relayToOtherSessions(session.sessionId, packet)
        }
        is P2pPacket.CallInvite,
        is P2pPacket.CallAccept,
        is P2pPacket.CallReject,
        is P2pPacket.CallEnd,
        is P2pPacket.CallMediaState -> handleCallPacket(session, packet)
        is P2pPacket.GameInvite,
        is P2pPacket.GameJoin,
        is P2pPacket.GamePackageRequest,
        is P2pPacket.GameReady,
        is P2pPacket.GameAction,
        is P2pPacket.GameActionAck,
        is P2pPacket.GameState,
        is P2pPacket.GamePrivateState,
        is P2pPacket.GameSyncRequest,
        is P2pPacket.GamePing,
        is P2pPacket.GamePong,
        is P2pPacket.GameRematchRequest,
        is P2pPacket.GameEnd,
        is P2pPacket.GameLeave -> handleGamePacket(session, packet)
        is P2pPacket.PluginSessionInvite,
        is P2pPacket.PluginSessionJoin,
        is P2pPacket.PluginSessionLeave,
        is P2pPacket.PluginSessionAction,
        is P2pPacket.PluginSessionActionAck,
        is P2pPacket.PluginSessionState,
        is P2pPacket.PluginSessionEnd,
        is P2pPacket.PluginSessionSyncRequest -> {
            // Direct authenticated peer sockets ONLY — never relay unauthenticated PluginSession packets
            val senderPeerId = session.peerId ?: return
            if (packet is P2pPacket.PluginSessionInvite &&
                packet.chatId.isNotBlank() &&
                chatRepository.isRoomDismissed(packet.chatId)
            ) {
                return
            }
            onPluginSessionPacket?.invoke(senderPeerId, packet)
        }
        is P2pPacket.ChatPluginConfigSync -> {
            // Direct authenticated Owner/Admin peer sockets ONLY — never relay unauthenticated config changes
            val senderPeerId = session.peerId ?: return
            if (packet.chatId.isBlank() || chatRepository.isRoomDismissed(packet.chatId)) return
            if (!chatRepository.isRemoteMemberAdminOrOwner(packet.chatId, senderPeerId)) return
            onChatPluginConfigSync?.invoke(senderPeerId, packet)
        }
        is P2pPacket.FileOffer -> handleFileOfferPacket(session, packet)
        is P2pPacket.FileDownloadRequest -> handleFileDownloadRequestPacket(session, packet)
        is P2pPacket.MeshPeerAnnouncement -> {
            val fromPeerId = session.peerId ?: packet.senderPeerId.ifBlank { return }
            val directIds = activeDirectPeerIds()
            val settings = prefsRepository.settingsFlow.first()
            val newlySealed = meshRouter.registerRelayedAnnouncements(
                fromDirectPeerId = fromPeerId,
                fromDirectPeerName = session.peerName.ifBlank { fromPeerId },
                announcements = packet.peers,
                directPeerIds = directIds,
                localDisplayName = settings.displayName
            )
            refreshConnectionState()
            val flushed = meshRouter.flushQueuedForConnectedPeer(
                connectedPeerId = fromPeerId,
                directPeerIds = directIds,
                allowMeshRelay = settings.allowMeshRelay,
                localDisplayName = settings.displayName
            )
            meshBridge.dispatchItems(newlySealed + flushed)
        }
        is P2pPacket.MeshEnvelope -> {
            val fromPeerId = session.peerId ?: return
            val settings = prefsRepository.settingsFlow.first()
            val outcome = meshRouter.onIncomingEnvelope(
                envelope = packet,
                fromDirectPeerId = fromPeerId,
                directPeerIds = activeDirectPeerIds(),
                allowMeshRelay = settings.allowMeshRelay
            )
            meshBridge.handleOutcome(outcome)
        }
    }
}

private suspend fun P2pTransportEngine.handleHandshakePacket(session: ClientSession, packet: P2pPacket.Handshake) {
    if (packet.peerId == localDeviceId) {
        runCatching { session.socket.close() }
        return
    }
    session.peerId = packet.peerId
    session.peerName = packet.displayName
    session.confirmDownloadPrivate = packet.confirmDownloadPrivate
    session.confirmDownloadRooms = packet.confirmDownloadRooms
    session.hasCompletedHandshake = true

    val settings = prefsRepository.settingsFlow.first()
    val requiresLocalAuth = settings.requireConnectionPassword && settings.connectionPassword.isNotBlank()
    if (requiresLocalAuth && !session.isAuthenticated) {
        meshRouter.registerDirectPeer(packet.peerId, packet.displayName, packet.publicKeyBase64)
        sendPacketToSession(
            session,
            P2pPacket.AuthChallenge(peerId = localDeviceId, displayName = settings.displayName)
        )
        refreshConnectionState()
        return
    }

    if (!deduplicatePeerSession(session, packet.peerId)) return
    onPeerSessionReady(session, packet.peerId, packet.displayName, packet.avatarBase64, packet.publicKeyBase64)
}

private suspend fun P2pTransportEngine.handleAuthSubmitPacket(session: ClientSession, packet: P2pPacket.AuthSubmit) {
    val settings = prefsRepository.settingsFlow.first()
    val expected = settings.connectionPassword
    val ok = !settings.requireConnectionPassword || expected.isBlank() || packet.password == expected
    if (ok) {
        session.isAuthenticated = true
        session.failedAuthAttempts = 0
        sendPacketToSession(session, P2pPacket.AuthResult(accepted = true))
        val peerId = session.peerId
        if (session.hasCompletedHandshake && !peerId.isNullOrBlank()) {
            if (deduplicatePeerSession(session, peerId)) {
                onPeerSessionReady(session, peerId, session.peerName, null, null)
            }
        } else {
            refreshConnectionState()
        }
    } else {
        session.failedAuthAttempts += 1
        val lockedOut = session.failedAuthAttempts >= 5
        sendPacketToSession(
            session,
            P2pPacket.AuthResult(
                accepted = false,
                message = if (lockedOut) {
                    "تعداد تلاش‌های ناموفق بیش از حد مجاز بود و اتصال بسته شد."
                } else {
                    "رمز عبور وارد شده اشتباه است."
                }
            )
        )
        if (lockedOut) {
            delay(200)
            runCatching { session.socket.close() }
        }
    }
}

private suspend fun P2pTransportEngine.handleTextMessagePacket(session: ClientSession, packet: P2pPacket.TextMessage) {
    val peerId = session.peerId ?: return
    val settings = prefsRepository.settingsFlow.first()
    val isChatCurrentlyOpen = activeOpenChatId == peerId
    val msgStatus = if (isChatCurrentlyOpen && settings.sendReadReceipts) {
        MessageStatus.READ
    } else {
        MessageStatus.DELIVERED
    }
    val sanitizedCardJson = sanitizeIncomingPluginCard(packet.pluginCardJson)
    val hasCard = sanitizedCardJson != null
    val msg = MessageEntity(
        id = packet.messageId,
        chatId = peerId,
        senderId = peerId,
        senderName = packet.senderName,
        type = if (hasCard) MessageType.PLUGIN_CARD else MessageType.TEXT,
        content = packet.content,
        pluginCardJson = sanitizedCardJson,
        replyToMessageId = packet.replyToMessageId,
        replyToSenderName = packet.replyToSenderName,
        replyToSnippet = packet.replyToSnippet,
        forwardedFromName = packet.forwardedFromName,
        status = msgStatus,
        timestamp = packet.timestamp
    )
    chatRepository.saveMessage(msg, incrementUnread = !isChatCurrentlyOpen)
    onPluginMessageEvent?.invoke("chat.message.received", peerId, msg)
    sendPacketToSession(session, P2pPacket.MessageAck(packet.messageId, msgStatus.name))
}

private suspend fun P2pTransportEngine.handleGroupSyncPacket(packet: P2pPacket.GroupSync) {
    val explicitRejoinById = pendingExplicitRejoinRoomIds.remove(packet.chatId)
    val matchedSlug = pendingExplicitRejoinSlugs.firstOrNull { slug ->
        PeykInviteLinkParser.matchesInviteLink(packet.inviteLink, slug)
    }
    val explicitRejoinBySlug = if (matchedSlug != null) {
        pendingExplicitRejoinSlugs.remove(matchedSlug)
        true
    } else false
    if (explicitRejoinById || explicitRejoinBySlug) {
        chatRepository.clearRoomDismissed(packet.chatId)
    } else if (chatRepository.isRoomDismissed(packet.chatId)) {
        return
    }
    val chatType = runCatching { ChatType.valueOf(packet.chatTypeName) }.getOrDefault(ChatType.GROUP)
    val myRemoteRole = packet.members.firstOrNull { it.memberId == localDeviceId }?.roleName
    val myRole = runCatching { MemberRole.valueOf(myRemoteRole ?: "MEMBER") }.getOrDefault(MemberRole.MEMBER)
    val members = packet.members.map { dto ->
        val resolvedId = if (dto.memberId == localDeviceId) "me" else dto.memberId
        GroupMemberEntity(
            chatId = packet.chatId,
            memberId = resolvedId,
            displayName = dto.displayName,
            role = runCatching { MemberRole.valueOf(dto.roleName) }.getOrDefault(MemberRole.MEMBER),
            isMuted = dto.isMuted
        )
    }
    chatRepository.upsertRemoteGroupOrChannel(
        chatId = packet.chatId,
        chatType = chatType,
        title = packet.title,
        description = packet.description,
        inviteLink = packet.inviteLink,
        ownerId = packet.ownerId,
        isPublic = packet.isPublic,
        slowModeSec = packet.slowModeSec,
        onlyAdminsCanPost = packet.onlyAdminsCanPost,
        signMessages = packet.signMessages,
        myRole = myRole,
        avatarBase64 = packet.avatarBase64,
        members = members
    )
    _syncedRoomIds.tryEmit(packet.chatId)
}

private fun sanitizeIncomingPluginCard(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    if (com.example.plugins.PluginUtf8.exceedsLimit(raw, com.example.plugins.PeykPluginConstants.MAX_CARD_JSON_BYTES)) {
        return null
    }
    return runCatching {
        val codec = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val decoded = codec.decodeFromString(com.example.plugins.PluginCardPayload.serializer(), raw)
        val clean = com.example.plugins.PluginCardValidator.sanitizeAndValidate(decoded) ?: return null
        val reencoded = codec.encodeToString(com.example.plugins.PluginCardPayload.serializer(), clean)
        if (com.example.plugins.PluginUtf8.exceedsLimit(reencoded, com.example.plugins.PeykPluginConstants.MAX_CARD_JSON_BYTES)) null else reencoded
    }.getOrNull()
}

private suspend fun P2pTransportEngine.handleGroupMessagePacket(session: ClientSession, packet: P2pPacket.GroupMessage) {
    if (chatRepository.isRoomDismissed(packet.chatId)) {
        return
    }
    val socketPeerId = session.peerId ?: return
    val remoteSenderId = packet.senderId.ifBlank { socketPeerId }
    val isBotSender = remoteSenderId.startsWith(com.example.bots.BOT_SENDER_PREFIX)
    if (isBotSender) {
        if (packet.messageId.isBlank() || remoteSenderId.length > 80) return
        val targetChat = chatRepository.getChat(packet.chatId) ?: return
        if (targetChat.chatType != ChatType.GROUP) return
        if (!chatRepository.isRemoteMemberAdminOrOwner(packet.chatId, socketPeerId)) return
    } else {
        // Prevent sender impersonation across direct socket: non-bot packets must match authenticated peerId
        if (packet.senderId.isNotBlank() && packet.senderId != socketPeerId) return
        if (!chatRepository.canRemoteSenderPostInRoom(packet.chatId, socketPeerId)) return
    }
    val isChatCurrentlyOpen = activeOpenChatId == packet.chatId
    val rawMsgType = runCatching { MessageType.valueOf(packet.typeName) }.getOrDefault(MessageType.TEXT)
    if (isBotSender && rawMsgType != MessageType.TEXT && rawMsgType != MessageType.POLL) return
    val sanitizedCardJson = if (rawMsgType == MessageType.PLUGIN_CARD) {
        sanitizeIncomingPluginCard(packet.pluginCardJson)
    } else null
    val msgType = if (rawMsgType == MessageType.PLUGIN_CARD && sanitizedCardJson == null) {
        MessageType.TEXT
    } else rawMsgType
    val safeSenderName = if (isBotSender) packet.senderName.trim().take(60) else packet.senderName
    val safeContent = if (isBotSender) packet.content.take(com.example.bots.BOT_MAX_MESSAGE_LENGTH) else packet.content
    val safeReplySender = if (isBotSender) packet.replyToSenderName?.take(60) else packet.replyToSenderName
    val safeReplySnippet = if (isBotSender) packet.replyToSnippet?.take(80) else packet.replyToSnippet
    val msg = MessageEntity(
        id = packet.messageId,
        chatId = packet.chatId,
        senderId = if (remoteSenderId == localDeviceId) "me" else remoteSenderId,
        senderName = safeSenderName,
        type = msgType,
        content = safeContent,
        pollJson = packet.pollJson,
        pluginCardJson = sanitizedCardJson,
        isSilent = packet.isSilent,
        authorSignature = packet.authorSignature,
        forwardedFromName = packet.forwardedFromName,
        replyToMessageId = packet.replyToMessageId,
        replyToSenderName = safeReplySender,
        replyToSnippet = safeReplySnippet,
        status = MessageStatus.READ,
        timestamp = packet.timestamp
    )
    chatRepository.saveMessage(msg, incrementUnread = !isChatCurrentlyOpen)
    if (!isBotSender) {
        onGroupMessageReceivedForBots?.invoke(packet.chatId, msg)
        onPluginMessageEvent?.invoke("chat.message.received", packet.chatId, msg)
    }
    relayToOtherSessions(session.sessionId, packet)
}

private suspend fun P2pTransportEngine.handleGroupMemberActionPacket(
    session: ClientSession,
    packet: P2pPacket.GroupMemberAction
) {
    val actorPeerId = session.peerId ?: packet.senderPeerId
    val resolvedTargetId = if (packet.targetId == localDeviceId) "me" else packet.targetId
    val isSelfLeave = packet.action == "LEAVE" && actorPeerId.isNotBlank() && actorPeerId == packet.targetId
    if (!isSelfLeave && !chatRepository.isRemoteMemberAdminOrOwner(packet.chatId, actorPeerId)) return
    when (packet.action) {
        "ADD" -> {
            chatRepository.addMemberToRoom(
                packet.chatId,
                GroupMemberEntity(packet.chatId, resolvedTargetId, packet.targetName, role = MemberRole.MEMBER)
            )
            onGroupMemberChangedForBots?.invoke(packet.chatId, resolvedTargetId, packet.targetName, true)
            onPluginMemberEvent?.invoke(packet.chatId, resolvedTargetId, packet.targetName, true)
        }
        "LEAVE" -> {
            if (resolvedTargetId == "me") {
                chatRepository.deleteRoom(packet.chatId, markDismissed = true)
            } else {
                chatRepository.removeMemberFromRoom(packet.chatId, resolvedTargetId)
                onGroupMemberChangedForBots?.invoke(packet.chatId, resolvedTargetId, packet.targetName, false)
                onPluginMemberEvent?.invoke(packet.chatId, resolvedTargetId, packet.targetName, false)
            }
        }
        "REMOVE" -> {
            if (resolvedTargetId == "me") {
                chatRepository.deleteRoom(packet.chatId, markDismissed = true)
            } else {
                chatRepository.removeMemberFromRoom(packet.chatId, resolvedTargetId)
                onGroupMemberChangedForBots?.invoke(packet.chatId, resolvedTargetId, packet.targetName, false)
                onPluginMemberEvent?.invoke(packet.chatId, resolvedTargetId, packet.targetName, false)
            }
        }
        "ROLE_ADMIN" -> chatRepository.updateMemberRole(packet.chatId, resolvedTargetId, MemberRole.ADMIN)
        "ROLE_MEMBER" -> chatRepository.updateMemberRole(packet.chatId, resolvedTargetId, MemberRole.MEMBER)
        "MUTE" -> chatRepository.setMemberMuted(packet.chatId, resolvedTargetId, true)
        "UNMUTE" -> chatRepository.setMemberMuted(packet.chatId, resolvedTargetId, false)
    }
    relayToOtherSessions(session.sessionId, packet)
}

private suspend fun P2pTransportEngine.handleRoomJoinRequestPacket(
    session: ClientSession,
    packet: P2pPacket.RoomJoinRequest
) {
    val room = (if (packet.chatId.isNotBlank()) chatRepository.getChat(packet.chatId) else null)
        ?: (if (packet.inviteLink.isNotBlank()) {
            chatRepository.getRooms().firstOrNull {
                PeykInviteLinkParser.matchesInviteLink(it.inviteLink, packet.inviteLink)
            }
        } else null)
        ?: return
    if (room.chatType != ChatType.GROUP && room.chatType != ChatType.CHANNEL) return
    val joinerId = packet.requesterPeerId.ifBlank { session.peerId ?: return }
    val joinerName = packet.requesterName.ifBlank { session.peerName.ifBlank { joinerId.take(8) } }
    val existingMembers = chatRepository.getMembers(room.peerId)
    if (existingMembers.none { it.memberId == joinerId }) {
        chatRepository.addMemberToRoom(
            room.peerId,
            GroupMemberEntity(
                chatId = room.peerId,
                memberId = joinerId,
                displayName = joinerName,
                role = MemberRole.MEMBER
            )
        )
        onGroupMemberChangedForBots?.invoke(room.peerId, joinerId, joinerName, true)
    }
    val updatedMembers = chatRepository.getMembers(room.peerId)
    val avatarB64 = chatRepository.encodeAvatarThumbnailBase64(room.avatarPath)
    sendPacketToSession(session, P2pWireIo.buildGroupSyncPacket(room, updatedMembers, localDeviceId, avatarB64))
}

private fun P2pTransportEngine.handleTypingStatePacket(session: ClientSession, packet: P2pPacket.TypingState) {
    val resolvedChatId = if (packet.chatId.startsWith("grp_") || packet.chatId.startsWith("ch_")) {
        packet.chatId
    } else {
        session.peerId ?: packet.chatId
    }
    _connection.update {
        it.copy(
            isPeerTyping = packet.isTyping,
            isPeerRecordingVoice = packet.isRecordingVoice,
            typingChatId = resolvedChatId
        )
    }
    typingClearJob?.cancel()
    if (packet.isTyping || packet.isRecordingVoice) {
        typingClearJob = scope.launch {
            delay(4000)
            _connection.update {
                it.copy(isPeerTyping = false, isPeerRecordingVoice = false, typingChatId = "")
            }
        }
    }
}

private suspend fun P2pTransportEngine.handleCallPacket(session: ClientSession, packet: P2pPacket) {
    when (packet) {
        is P2pPacket.CallInvite -> _callEvents.emit(
            CallSignalingEvent.IncomingInvite(
                callId = packet.callId,
                peerId = session.peerId ?: "peer",
                peerName = packet.callerName.ifBlank { session.peerName },
                isVideo = packet.isVideo
            )
        )
        is P2pPacket.CallAccept -> _callEvents.emit(CallSignalingEvent.Accepted(packet.callId))
        is P2pPacket.CallReject -> {
            _callEvents.emit(CallSignalingEvent.Rejected(packet.callId))
            val peerId = session.peerId ?: return
            chatRepository.insertCallLog(
                CallLogEntity(
                    id = packet.callId,
                    peerId = peerId,
                    peerName = session.peerName,
                    isVideo = false,
                    isOutgoing = true,
                    status = CallStatus.REJECTED
                )
            )
        }
        is P2pPacket.CallEnd -> _callEvents.emit(CallSignalingEvent.Ended(packet.callId, packet.durationSec))
        is P2pPacket.CallMediaState -> _callEvents.emit(
            CallSignalingEvent.MediaStateChanged(
                callId = packet.callId,
                isMuted = packet.isMuted,
                isCameraOn = packet.isCameraOn,
                isScreenSharing = packet.isScreenSharing
            )
        )
        else -> Unit
    }
}

private suspend fun P2pTransportEngine.handleGamePacket(session: ClientSession, packet: P2pPacket) {
    val authPeerId = session.peerId?.takeIf { it.isNotBlank() } ?: return
    val event: GameSignalingEvent = when (packet) {
        is P2pPacket.GameInvite -> GameSignalingEvent.InviteReceived(packet, authPeerId)
        is P2pPacket.GameJoin -> GameSignalingEvent.JoinReceived(packet, session.sessionId, authPeerId)
        is P2pPacket.GamePackageRequest -> GameSignalingEvent.PackageRequested(packet, session.sessionId, authPeerId)
        is P2pPacket.GameReady -> GameSignalingEvent.ReadyReceived(packet, authPeerId)
        is P2pPacket.GameAction -> GameSignalingEvent.ActionReceived(packet, authPeerId)
        is P2pPacket.GameActionAck -> GameSignalingEvent.ActionAckReceived(packet, authPeerId)
        is P2pPacket.GameState -> GameSignalingEvent.StateReceived(packet, authPeerId)
        is P2pPacket.GamePrivateState -> GameSignalingEvent.PrivateStateReceived(packet, authPeerId)
        is P2pPacket.GameSyncRequest -> GameSignalingEvent.SyncRequested(packet, authPeerId)
        is P2pPacket.GamePing -> GameSignalingEvent.PingReceived(packet, authPeerId)
        is P2pPacket.GamePong -> GameSignalingEvent.PongReceived(packet, authPeerId)
        is P2pPacket.GameRematchRequest -> GameSignalingEvent.RematchRequested(packet, authPeerId)
        is P2pPacket.GameEnd -> GameSignalingEvent.EndReceived(packet, authPeerId)
        is P2pPacket.GameLeave -> GameSignalingEvent.LeaveReceived(packet, authPeerId)
        else -> return
    }
    _gameEvents.emit(event)
    // NEVER relay private per-player state or point-to-point control/ACK/ping packets
    val isUnicastOnly = packet is P2pPacket.GamePrivateState ||
        packet is P2pPacket.GameActionAck ||
        packet is P2pPacket.GameSyncRequest ||
        packet is P2pPacket.GamePing ||
        packet is P2pPacket.GamePong
    if (!isUnicastOnly) {
        relayToOtherSessions(session.sessionId, packet)
    }
}

private suspend fun P2pTransportEngine.handleFileOfferPacket(session: ClientSession, packet: P2pPacket.FileOffer) {
    val header = packet.header
    val fallbackPeerId = header.senderPeerId.ifBlank { session.peerId ?: return }
    val destChatId = header.targetChatId.ifBlank { fallbackPeerId }
    if (header.targetChatId.isNotBlank() &&
        !chatRepository.canRemoteSenderPostInRoom(header.targetChatId, fallbackPeerId)
    ) {
        return
    }
    val isChatOpen = activeOpenChatId == destChatId
    val settings = prefsRepository.settingsFlow.first()
    val msgStatus = if (isChatOpen && settings.sendReadReceipts) MessageStatus.READ else MessageStatus.DELIVERED
    val offerMsg = P2pWireIo.buildIncomingFileMessage(
        header = header,
        destChatId = destChatId,
        senderId = fallbackPeerId,
        filePath = null,
        status = msgStatus,
        downloadState = FileDownloadState.PENDING_APPROVAL
    )
    chatRepository.saveMessage(offerMsg, incrementUnread = !isChatOpen)
    if (header.targetChatId.isBlank()) {
        sendPacketToSession(session, P2pPacket.MessageAck(header.messageId, msgStatus.name))
    } else {
        relayToOtherSessions(session.sessionId, packet)
    }
}

private suspend fun P2pTransportEngine.handleFileDownloadRequestPacket(
    session: ClientSession,
    packet: P2pPacket.FileDownloadRequest
) {
    val localMsg = chatRepository.getMessageById(packet.messageId)
    val localPath = localMsg?.filePath
    val requesterIp = session.remoteIp
    if (localMsg != null && !localPath.isNullOrBlank() && File(localPath).exists() && !requesterIp.isNullOrBlank()) {
        val isRoom = localMsg.chatId != session.peerId &&
            (localMsg.chatId.startsWith("grp_") || localMsg.chatId.startsWith("ch_"))
        fileTransferEngine.dispatchFileBytesToIps(
            targetIps = listOf(requesterIp),
            message = localMsg,
            targetRoomChatId = if (isRoom) localMsg.chatId else "",
            senderPeerId = localDeviceId,
            senderDisplayName = localMsg.senderName,
            onComplete = {}
        )
    } else {
        relayToOtherSessions(session.sessionId, packet)
    }
}

private suspend fun P2pTransportEngine.syncEligibleRoomsToSession(session: ClientSession, remotePeerId: String) {
    val rooms = chatRepository.getRooms()
    for (room in rooms) {
        val members = chatRepository.getMembers(room.peerId)
        val isMember = members.any { it.memberId == remotePeerId }
        if (room.isPublic || isMember) {
            val avatarB64 = chatRepository.encodeAvatarThumbnailBase64(room.avatarPath)
            sendPacketToSession(session, P2pWireIo.buildGroupSyncPacket(room, members, localDeviceId, avatarB64))
            val canSyncConfigs = room.myRole == MemberRole.OWNER || room.myRole == MemberRole.ADMIN
            if (canSyncConfigs) {
                val configs = runCatching { getChatPluginConfigsForSync?.invoke(room.peerId) }.getOrNull().orEmpty()
                for (cfg in configs) {
                    sendPacketToSession(
                        session,
                        P2pPacket.ChatPluginConfigSync(
                            chatId = cfg.chatId,
                            pluginId = cfg.pluginId,
                            isEnabled = cfg.isEnabled,
                            configVersion = cfg.configVersion,
                            updatedByPeerId = localDeviceId,
                            updatedAt = cfg.updatedAt
                        )
                    )
                }
            }
        }
    }
}

private fun P2pTransportEngine.deduplicatePeerSession(current: ClientSession, remotePeerId: String): Boolean {
    val others = sessions.values.filter {
        it.sessionId != current.sessionId && !it.socket.isClosed && it.peerId == remotePeerId
    }
    if (others.isEmpty()) return true

    val sameTransportKeepCurrent =
        (localDeviceId < remotePeerId && current.isOutgoing) ||
            (localDeviceId > remotePeerId && !current.isOutgoing)

    for (other in others) {
        val currentPreferred = when {
            current.transportType != other.transportType ->
                current.transportType == TransportLinkType.WIFI_DIRECT
            else -> sameTransportKeepCurrent
        }
        if (currentPreferred) {
            sessions.remove(other.sessionId)
            runCatching { other.socket.close() }
        } else {
            sessions.remove(current.sessionId)
            runCatching { current.socket.close() }
            refreshConnectionState()
            return false
        }
    }
    return true
}

private suspend fun P2pTransportEngine.onPeerSessionReady(
    session: ClientSession,
    peerId: String,
    displayName: String,
    avatarBase64: String?,
    publicKeyBase64: String?
) {
    val settings = runCatching { prefsRepository.settingsFlow.first() }
        .getOrDefault(UserSettings())
    logDiag("Handshake تکمیل شد: ${displayName.ifBlank { peerId }} (${session.transportType.name})")
    val newlySealed = runCatching {
        meshRouter.registerDirectPeer(
            peerId = peerId,
            displayName = displayName,
            publicKeyBase64 = publicKeyBase64,
            localDisplayName = settings.displayName
        )
    }.getOrDefault(emptyList())
    refreshConnectionState()
    runCatching {
        chatRepository.ensurePeerChat(
            peerId = peerId,
            displayName = displayName,
            deviceAddress = session.remoteIp ?: "",
            avatarBase64 = avatarBase64
        )
    }
    runCatching { syncEligibleRoomsToSession(session, peerId) }
    val queuedRoomIds = pendingRoomJoinRequests.remove(peerId).orEmpty() +
        (pendingRoomJoinRequests.remove("*").orEmpty())
    queuedRoomIds.forEach { roomChatId ->
        sendPacketToSession(
            session,
            P2pPacket.RoomJoinRequest(
                chatId = roomChatId,
                requesterPeerId = localDeviceId,
                requesterName = settings.displayName
            )
        )
    }
    val queuedInviteLinks = pendingInviteLinkJoins.remove(peerId).orEmpty() +
        (pendingInviteLinkJoins.remove("*").orEmpty())
    queuedInviteLinks.forEach { inviteLink ->
        sendPacketToSession(
            session,
            P2pPacket.RoomJoinRequest(
                chatId = "",
                requesterPeerId = localDeviceId,
                requesterName = settings.displayName,
                inviteLink = inviteLink
            )
        )
    }
    runCatching { meshBridge.broadcastPeerAnnouncements() }

    val directIds = activeDirectPeerIds()
    val flushed = runCatching {
        meshRouter.flushQueuedForConnectedPeer(
            connectedPeerId = peerId,
            directPeerIds = directIds,
            allowMeshRelay = settings.allowMeshRelay,
            localDisplayName = settings.displayName
        )
    }.getOrDefault(emptyList())
    meshBridge.dispatchItems(newlySealed + flushed)
}
