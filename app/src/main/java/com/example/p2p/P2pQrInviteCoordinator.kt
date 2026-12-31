package com.example.p2p

import com.example.data.local.GroupMemberEntity
import com.example.data.local.MemberRole
import com.example.data.prefs.UserSettings
import com.example.p2p.P2pTransportEngine.InviteLinkJoinResult
import com.example.p2p.P2pTransportEngine.QrConnectOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

internal fun P2pTransportEngine.getLocalQrShareHintImpl(): QrShareHint {
    val wifi = wifiDirectManager.state.value
    val pk = runCatching { meshIdentityStore.getOrCreateKeyPair().publicKeyBase64 }.getOrDefault("")
    return QrShareHint(
        localPeerId = localDeviceId,
        wifiDeviceName = wifi.localDeviceName,
        wifiMac = wifi.localDeviceAddress,
        lanIp = P2pWireIo.findLocalShareableLanIp().orEmpty(),
        publicKeyBase64 = pk
    )
}

internal suspend fun P2pTransportEngine.connectFromAccountQrImpl(account: PeykQrTarget.AccountQr): QrConnectOutcome {
    if (account.peerId == localDeviceId) return QrConnectOutcome.ALREADY_CONNECTED
    if (account.publicKeyBase64.isNotBlank()) {
        runCatching {
            meshRouter.registerDirectPeer(account.peerId, account.displayName, account.publicKeyBase64)
        }
    }
    chatRepository.ensurePeerChat(
        peerId = account.peerId,
        displayName = account.displayName,
        deviceAddress = account.lanIp.ifBlank { account.wifiMac.ifBlank { "qr" } }
    )
    return initiateQrTransportConnection(
        targetPeerId = account.peerId,
        wifiDeviceName = account.wifiDeviceName,
        wifiMac = account.wifiMac,
        lanIp = account.lanIp
    )
}

internal suspend fun P2pTransportEngine.joinAndConnectFromRoomQrImpl(room: PeykQrTarget.RoomQr): QrConnectOutcome {
    chatRepository.clearRoomDismissed(room.chatId)
    pendingExplicitRejoinRoomIds.add(room.chatId)
    val settings = prefsRepository.settingsFlow.first()
    val existing = chatRepository.getChat(room.chatId)
    if (existing == null) {
        val initialMembers = buildList {
            add(
                GroupMemberEntity(
                    chatId = room.chatId,
                    memberId = "me",
                    displayName = settings.displayName,
                    avatarPath = settings.avatarPath,
                    role = MemberRole.MEMBER
                )
            )
            val ownerOrHostId = room.ownerPeerId.ifBlank { room.hostPeerId }
            if (ownerOrHostId.isNotBlank() && ownerOrHostId != localDeviceId) {
                add(
                    GroupMemberEntity(
                        chatId = room.chatId,
                        memberId = ownerOrHostId,
                        displayName = room.hostName.ifBlank { "مدیر" },
                        role = MemberRole.OWNER
                    )
                )
            }
        }
        chatRepository.upsertRemoteGroupOrChannel(
            chatId = room.chatId,
            chatType = room.chatType,
            title = room.title,
            description = room.description,
            inviteLink = room.inviteLink,
            ownerId = room.ownerPeerId.ifBlank { room.hostPeerId },
            isPublic = room.isPublic,
            slowModeSec = room.slowModeSec,
            onlyAdminsCanPost = room.onlyAdminsCanPost,
            signMessages = room.signMessages,
            myRole = MemberRole.MEMBER,
            avatarBase64 = null,
            members = initialMembers
        )
    }

    val joinPacket = P2pPacket.RoomJoinRequest(
        chatId = room.chatId,
        requesterPeerId = localDeviceId,
        requesterName = settings.displayName
    )
    val targetPeerId = room.hostPeerId.ifBlank { room.ownerPeerId }
    val connectedHost = if (targetPeerId.isNotBlank()) {
        activeAuthenticatedSessions().firstOrNull { it.peerId == targetPeerId }
    } else null
    if (connectedHost != null) {
        sendPacketToSession(connectedHost, joinPacket)
        return QrConnectOutcome.ALREADY_CONNECTED
    }

    val anySessions = activeAuthenticatedSessions()
    if (anySessions.isNotEmpty()) {
        anySessions.forEach { sendPacketToSession(it, joinPacket) }
    }
    val key = targetPeerId.ifBlank { "*" }
    pendingRoomJoinRequests.getOrPut(key) { ConcurrentHashMap.newKeySet() }.add(room.chatId)

    return initiateQrTransportConnection(
        targetPeerId = targetPeerId,
        wifiDeviceName = room.wifiDeviceName,
        wifiMac = room.wifiMac,
        lanIp = room.lanIp
    )
}

internal suspend fun P2pTransportEngine.requestJoinRoomByInviteLinkImpl(
    rawLink: String,
    hintPeerId: String? = null
): InviteLinkJoinResult {
    val decoded = PeykQrCodec.decode(rawLink.trim())
    if (decoded is PeykQrTarget.RoomQr) {
        joinAndConnectFromRoomQrImpl(decoded)
        return InviteLinkJoinResult.OpenedRoom(decoded.chatId)
    }
    val normalized = PeykInviteLinkParser.normalizeInviteSlug(rawLink)
    if (!normalized.startsWith("peyk.offline/", ignoreCase = true) ||
        normalized.length <= "peyk.offline/".length
    ) {
        return InviteLinkJoinResult.QueuedOffline
    }

    val existing = chatRepository.getRooms().firstOrNull {
        PeykInviteLinkParser.matchesInviteLink(it.inviteLink, normalized)
    }
    if (existing != null) {
        chatRepository.clearRoomDismissed(existing.peerId)
        return InviteLinkJoinResult.OpenedRoom(existing.peerId)
    }
    pendingExplicitRejoinSlugs.add(normalized)

    val settings = runCatching { prefsRepository.settingsFlow.first() }
        .getOrDefault(UserSettings())
    val joinPacket = P2pPacket.RoomJoinRequest(
        chatId = "",
        requesterPeerId = localDeviceId,
        requesterName = settings.displayName,
        inviteLink = normalized
    )

    val activeSessions = activeAuthenticatedSessions()
    val hintedSession = if (!hintPeerId.isNullOrBlank()) {
        activeSessions.firstOrNull { it.peerId == hintPeerId }
    } else null
    val sentAny = if (activeSessions.isNotEmpty()) {
        if (hintedSession != null) {
            sendPacketToSession(hintedSession, joinPacket)
        }
        activeSessions
            .filter { it.sessionId != hintedSession?.sessionId }
            .forEach { sendPacketToSession(it, joinPacket) }
        true
    } else {
        false
    }

    if (!sentAny) {
        val key = hintPeerId?.takeIf { it.isNotBlank() } ?: "*"
        pendingInviteLinkJoins.getOrPut(key) { ConcurrentHashMap.newKeySet() }.add(normalized)
        return InviteLinkJoinResult.QueuedOffline
    }

    val syncedRoom = withTimeoutOrNull(2000L) {
        syncedRoomIds.first { syncedChatId ->
            val candidate = chatRepository.getChat(syncedChatId)
            candidate != null && PeykInviteLinkParser.matchesInviteLink(candidate.inviteLink, normalized)
        }
    }
    return if (syncedRoom != null) {
        pendingInviteLinkJoins[hintPeerId ?: "*"]?.remove(normalized)
        pendingInviteLinkJoins["*"]?.remove(normalized)
        InviteLinkJoinResult.OpenedRoom(syncedRoom)
    } else {
        // Keep queued in case another peer who actually owns the room connects next.
        val key = hintPeerId?.takeIf { it.isNotBlank() } ?: "*"
        pendingInviteLinkJoins.getOrPut(key) { ConcurrentHashMap.newKeySet() }.add(normalized)
        InviteLinkJoinResult.SyncRequested
    }
}

private fun P2pTransportEngine.initiateQrTransportConnection(
    targetPeerId: String,
    wifiDeviceName: String,
    wifiMac: String,
    lanIp: String
): QrConnectOutcome {
    manualDisconnectUntilMs = 0L
    if (targetPeerId.isNotBlank() && isPeerDirectlyConnected(targetPeerId)) {
        return QrConnectOutcome.ALREADY_CONNECTED
    }
    val cleanIp = lanIp.trim()
    var startedDirectIp = false
    if (cleanIp.isNotBlank() && cleanIp != P2pWireIo.findLocalShareableLanIp()) {
        val alreadyOnIp = sessions.values.any { !it.socket.isClosed && it.remoteIp == cleanIp }
        if (!alreadyOnIp) {
            startedDirectIp = true
            scope.launch(Dispatchers.IO) {
                val socket = Socket()
                runCatching {
                    socket.connect(InetSocketAddress(cleanIp, P2pTransportEngine.PORT_CONTROL), 3500)
                    handleControlSocket(
                        socket = socket,
                        remoteIp = cleanIp,
                        transportType = if (cleanIp.startsWith("192.168.49.")) TransportLinkType.WIFI_DIRECT else TransportLinkType.LAN_BRIDGE,
                        isOutgoing = true
                    )
                }.onFailure {
                    runCatching { socket.close() }
                }
            }
        }
    }

    val matchedPeer = wifiDirectManager.findMatchingPeer(wifiDeviceName, wifiMac)
    if (matchedPeer != null) {
        wifiDirectManager.connectToPeer(matchedPeer)
        return QrConnectOutcome.CONNECTING_WIFI_DIRECT
    }

    if (startedDirectIp) return QrConnectOutcome.CONNECTING_DIRECT_IP

    if (wifiDeviceName.isNotBlank() || PeykQrCodec.isUsableMac(wifiMac)) {
        wifiDirectManager.setPendingQrTarget(wifiDeviceName, wifiMac)
        val readiness = wifiDirectManager.refreshScanReadiness()
        if (readiness.isReadyToScan) {
            val hasLiveSocket = _connection.value.isSocketConnected
            wifiDirectManager.discoverPeers(allowExitEmptyHostGroup = !hasLiveSocket)
            return QrConnectOutcome.SCANNING_NEARBY
        }
        return QrConnectOutcome.PERMISSION_REQUIRED
    }
    return QrConnectOutcome.CHAT_READY_OFFLINE
}
