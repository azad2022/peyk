package com.example.p2p

import android.content.Context
import android.net.wifi.p2p.WifiP2pInfo
import com.example.data.local.CallLogEntity
import com.example.data.local.CallStatus
import com.example.data.local.ChatType
import com.example.data.local.GroupMemberEntity
import com.example.data.local.MemberRole
import com.example.data.local.MessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.MessageType
import com.example.data.local.PeerChatEntity
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.repository.ChatRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class ActivePeerConnection(
    val isSocketConnected: Boolean = false,
    val peerId: String? = null,
    val peerName: String = "",
    val peerIp: String? = null,
    val connectedPeerCount: Int = 0,
    val isPeerTyping: Boolean = false,
    val isPeerRecordingVoice: Boolean = false,
    val typingChatId: String = ""
)

sealed interface CallSignalingEvent {
    data class IncomingInvite(val callId: String, val peerId: String, val peerName: String, val isVideo: Boolean) : CallSignalingEvent
    data class Accepted(val callId: String) : CallSignalingEvent
    data class Rejected(val callId: String) : CallSignalingEvent
    data class Ended(val callId: String, val durationSec: Int) : CallSignalingEvent
    data class MediaStateChanged(val callId: String, val isMuted: Boolean, val isCameraOn: Boolean) : CallSignalingEvent
}

sealed interface GameSignalingEvent {
    data class InviteReceived(val invite: P2pPacket.GameInvite, val fromPeerId: String) : GameSignalingEvent
    data class JoinReceived(val packet: P2pPacket.GameJoin, val fromSessionId: String) : GameSignalingEvent
    data class PackageRequested(val packet: P2pPacket.GamePackageRequest, val fromSessionId: String) : GameSignalingEvent
    data class PackageInstalled(
        val gameId: String,
        val sessionId: String,
        val success: Boolean,
        val errorMessage: String? = null
    ) : GameSignalingEvent
    data class ReadyReceived(val packet: P2pPacket.GameReady) : GameSignalingEvent
    data class ActionReceived(val packet: P2pPacket.GameAction) : GameSignalingEvent
    data class StateReceived(val packet: P2pPacket.GameState) : GameSignalingEvent
    data class EndReceived(val packet: P2pPacket.GameEnd) : GameSignalingEvent
    data class LeaveReceived(val packet: P2pPacket.GameLeave) : GameSignalingEvent
}

private class ClientSession(
    val sessionId: String,
    val socket: Socket,
    val remoteIp: String?,
    val output: DataOutputStream,
    var peerId: String? = null,
    var peerName: String = ""
) {
    val writeLock = Any()
}

class P2pTransportEngine(
    private val context: Context,
    private val chatRepository: ChatRepository,
    private val prefsRepository: UserPreferencesRepository,
    private val wifiDirectManager: WifiDirectManager
) {
    companion object {
        const val PORT_CONTROL = 8988
        const val PORT_FILE = 8989
        const val PORT_AUDIO_UDP = 8990
        const val PORT_VIDEO_TCP = 8991
        private const val MAX_FRAME_BYTES = 2 * 1024 * 1024
        private const val MAX_TRANSFER_FILE_BYTES = 512L * 1024L * 1024L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _connection = MutableStateFlow(ActivePeerConnection())
    val connection: StateFlow<ActivePeerConnection> = _connection.asStateFlow()

    private val _fileProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val fileProgress: StateFlow<Map<String, Float>> = _fileProgress.asStateFlow()

    private val _callEvents = MutableSharedFlow<CallSignalingEvent>(extraBufferCapacity = 16)
    val callEvents: SharedFlow<CallSignalingEvent> = _callEvents.asSharedFlow()

    private val _gameEvents = MutableSharedFlow<GameSignalingEvent>(extraBufferCapacity = 48)
    val gameEvents: SharedFlow<GameSignalingEvent> = _gameEvents.asSharedFlow()

    @Volatile
    var onReceiveGamePackage: (suspend (sessionId: String, gameId: String, file: File) -> Result<Unit>)? = null

    @Volatile
    var activeOpenChatId: String? = null

    private val sessions = ConcurrentHashMap<String, ClientSession>()
    private var controlServerSocket: ServerSocket? = null
    private var fileServerSocket: ServerSocket? = null

    private var controlServerJob: Job? = null
    private var fileServerJob: Job? = null
    private var clientConnectorJob: Job? = null
    private var typingClearJob: Job? = null

    val localDeviceId: String by lazy {
        val prefs = context.getSharedPreferences("peyk_device_id", Context.MODE_PRIVATE)
        prefs.getString("id", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("id", it).apply()
        }
    }

    init {
        wifiDirectManager.onConnectionEstablished = { info ->
            handleWifiDirectConnected(info)
        }
        wifiDirectManager.onConnectionLost = {
            resetSocketConnection()
        }
        startFileServer()
    }

    private fun handleWifiDirectConnected(info: WifiP2pInfo) {
        if (info.isGroupOwner) {
            if (controlServerSocket == null || controlServerSocket?.isClosed == true) {
                startControlServer()
            }
        } else {
            val goIp = info.groupOwnerAddress?.hostAddress
            if (!goIp.isNullOrBlank()) {
                val alreadyConnectedToHost = sessions.values.any { it.remoteIp == goIp && !it.socket.isClosed }
                if (!alreadyConnectedToHost) {
                    connectControlClient(goIp)
                }
            }
        }
    }

    private fun startControlServer() {
        controlServerJob?.cancel()
        controlServerJob = scope.launch {
            runCatching {
                controlServerSocket?.close()
                val server = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(PORT_CONTROL))
                }
                controlServerSocket = server
                while (isActive && !server.isClosed) {
                    val client = server.accept()
                    val remoteIp = client.inetAddress.hostAddress
                    launch {
                        handleControlSocket(client, remoteIp)
                    }
                }
            }
        }
    }

    private fun connectControlClient(hostIp: String) {
        clientConnectorJob?.cancel()
        clientConnectorJob = scope.launch {
            var attempts = 0
            while (isActive && attempts < 15) {
                attempts++
                val connected = runCatching {
                    val socket = Socket()
                    socket.connect(InetSocketAddress(hostIp, PORT_CONTROL), 3500)
                    handleControlSocket(socket, hostIp)
                    true
                }.getOrDefault(false)
                if (connected) break
                delay(1000)
            }
        }
    }

    private suspend fun handleControlSocket(socket: Socket, remoteIp: String?) {
        socket.keepAlive = true
        socket.soTimeout = 22_000
        val sessionId = UUID.randomUUID().toString()
        val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
        val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
        val session = ClientSession(sessionId, socket, remoteIp, output)
        sessions[sessionId] = session
        refreshConnectionState()

        val settings = prefsRepository.settingsFlow.first()
        val avatarB64 = chatRepository.encodeAvatarThumbnailBase64(settings.avatarPath)
        sendPacketToSession(
            session,
            P2pPacket.Handshake(
                peerId = localDeviceId,
                displayName = settings.displayName,
                avatarBase64 = avatarB64
            )
        )

        val hbJob = scope.launch {
            while (isActive && !socket.isClosed) {
                delay(6000)
                sendPacketToSession(session, P2pPacket.Heartbeat)
            }
        }

        try {
            while (scope.isActive && !socket.isClosed) {
                val json = readLengthPrefixedString(input) ?: break
                val packet = P2pJson.decodePacket(json) ?: continue
                processIncomingPacket(session, packet)
            }
        } catch (_: Exception) {
            // Connection closed or timed out
        } finally {
            hbJob.cancel()
            sessions.remove(sessionId)
            runCatching { socket.close() }
            refreshConnectionState()
        }
    }

    private fun refreshConnectionState() {
        val activeList = sessions.values.filter { !it.socket.isClosed }
        val primary = activeList.lastOrNull()
        _connection.update {
            it.copy(
                isSocketConnected = activeList.isNotEmpty(),
                peerId = primary?.peerId ?: it.peerId,
                peerName = primary?.peerName?.ifBlank { it.peerName } ?: it.peerName,
                peerIp = primary?.remoteIp,
                connectedPeerCount = activeList.size,
                isPeerTyping = if (activeList.isEmpty()) false else it.isPeerTyping,
                isPeerRecordingVoice = if (activeList.isEmpty()) false else it.isPeerRecordingVoice
            )
        }
    }

    private suspend fun processIncomingPacket(session: ClientSession, packet: P2pPacket) {
        when (packet) {
            is P2pPacket.Heartbeat -> Unit

            is P2pPacket.Handshake -> {
                session.peerId = packet.peerId
                session.peerName = packet.displayName
                refreshConnectionState()
                chatRepository.ensurePeerChat(
                    peerId = packet.peerId,
                    displayName = packet.displayName,
                    deviceAddress = session.remoteIp ?: "",
                    avatarBase64 = packet.avatarBase64
                )
                syncEligibleRoomsToSession(session, packet.peerId)
            }

            is P2pPacket.ProfileUpdate -> {
                val peerId = packet.peerId.ifBlank { session.peerId ?: return }
                session.peerName = packet.displayName
                refreshConnectionState()
                chatRepository.ensurePeerChat(
                    peerId = peerId,
                    displayName = packet.displayName,
                    deviceAddress = session.remoteIp ?: "",
                    avatarBase64 = packet.avatarBase64
                )
            }

            is P2pPacket.TextMessage -> {
                val peerId = session.peerId ?: return
                val isChatCurrentlyOpen = activeOpenChatId == peerId
                val msg = MessageEntity(
                    id = packet.messageId,
                    chatId = peerId,
                    senderId = peerId,
                    senderName = packet.senderName,
                    type = MessageType.TEXT,
                    content = packet.content,
                    replyToMessageId = packet.replyToMessageId,
                    replyToSenderName = packet.replyToSenderName,
                    replyToSnippet = packet.replyToSnippet,
                    forwardedFromName = packet.forwardedFromName,
                    status = if (isChatCurrentlyOpen) MessageStatus.READ else MessageStatus.DELIVERED,
                    timestamp = packet.timestamp
                )
                chatRepository.saveMessage(msg, incrementUnread = !isChatCurrentlyOpen)
                val ackStatus = if (isChatCurrentlyOpen) MessageStatus.READ else MessageStatus.DELIVERED
                sendPacketToSession(session, P2pPacket.MessageAck(packet.messageId, ackStatus.name))
            }

            is P2pPacket.GroupSync -> {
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
            }

            is P2pPacket.GroupMessage -> {
                val remoteSenderId = packet.senderId.ifBlank { session.peerId ?: return }
                if (!chatRepository.canRemoteSenderPostInRoom(packet.chatId, remoteSenderId)) {
                    return
                }
                val isChatCurrentlyOpen = activeOpenChatId == packet.chatId
                val msgType = runCatching { MessageType.valueOf(packet.typeName) }.getOrDefault(MessageType.TEXT)
                val msg = MessageEntity(
                    id = packet.messageId,
                    chatId = packet.chatId,
                    senderId = if (remoteSenderId == localDeviceId) "me" else remoteSenderId,
                    senderName = packet.senderName,
                    type = msgType,
                    content = packet.content,
                    pollJson = packet.pollJson,
                    isSilent = packet.isSilent,
                    authorSignature = packet.authorSignature,
                    forwardedFromName = packet.forwardedFromName,
                    replyToMessageId = packet.replyToMessageId,
                    replyToSenderName = packet.replyToSenderName,
                    replyToSnippet = packet.replyToSnippet,
                    status = MessageStatus.READ,
                    timestamp = packet.timestamp
                )
                chatRepository.saveMessage(msg, incrementUnread = !isChatCurrentlyOpen)
                relayToOtherSessions(session.sessionId, packet)
            }

            is P2pPacket.PollVote -> {
                chatRepository.applyRemotePollVote(packet.messageId, packet.optionIndex, packet.delta)
                relayToOtherSessions(session.sessionId, packet)
            }

            is P2pPacket.ChannelViewAck -> {
                chatRepository.incrementChannelView(packet.messageId)
                relayToOtherSessions(session.sessionId, packet)
            }

            is P2pPacket.GroupMemberAction -> {
                val actorPeerId = session.peerId ?: packet.senderPeerId
                if (!chatRepository.isRemoteMemberAdminOrOwner(packet.chatId, actorPeerId)) {
                    return
                }
                val resolvedTargetId = if (packet.targetId == localDeviceId) "me" else packet.targetId
                when (packet.action) {
                    "ADD" -> chatRepository.addMemberToRoom(
                        packet.chatId,
                        GroupMemberEntity(packet.chatId, resolvedTargetId, packet.targetName, role = MemberRole.MEMBER)
                    )
                    "REMOVE" -> {
                        if (resolvedTargetId == "me") {
                            chatRepository.deleteRoom(packet.chatId)
                        } else {
                            chatRepository.removeMemberFromRoom(packet.chatId, resolvedTargetId)
                        }
                    }
                    "ROLE_ADMIN" -> chatRepository.updateMemberRole(packet.chatId, resolvedTargetId, MemberRole.ADMIN)
                    "ROLE_MEMBER" -> chatRepository.updateMemberRole(packet.chatId, resolvedTargetId, MemberRole.MEMBER)
                    "MUTE" -> chatRepository.setMemberMuted(packet.chatId, resolvedTargetId, true)
                    "UNMUTE" -> chatRepository.setMemberMuted(packet.chatId, resolvedTargetId, false)
                }
                relayToOtherSessions(session.sessionId, packet)
            }

            is P2pPacket.TypingState -> {
                _connection.update {
                    it.copy(
                        isPeerTyping = packet.isTyping,
                        isPeerRecordingVoice = packet.isRecordingVoice,
                        typingChatId = packet.chatId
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

            is P2pPacket.CallInvite -> {
                val peerId = session.peerId ?: "peer"
                _callEvents.emit(
                    CallSignalingEvent.IncomingInvite(
                        callId = packet.callId,
                        peerId = peerId,
                        peerName = packet.callerName.ifBlank { session.peerName },
                        isVideo = packet.isVideo
                    )
                )
            }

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
            is P2pPacket.CallMediaState -> {
                _callEvents.emit(
                    CallSignalingEvent.MediaStateChanged(packet.callId, packet.isMuted, packet.isCameraOn)
                )
            }

            is P2pPacket.GameInvite -> {
                val peerId = session.peerId ?: packet.hostPeerId
                _gameEvents.emit(GameSignalingEvent.InviteReceived(packet, peerId))
                relayToOtherSessions(session.sessionId, packet)
            }

            is P2pPacket.GameJoin -> {
                _gameEvents.emit(GameSignalingEvent.JoinReceived(packet, session.sessionId))
                relayToOtherSessions(session.sessionId, packet)
            }

            is P2pPacket.GamePackageRequest -> {
                _gameEvents.emit(GameSignalingEvent.PackageRequested(packet, session.sessionId))
                relayToOtherSessions(session.sessionId, packet)
            }

            is P2pPacket.GameReady -> {
                _gameEvents.emit(GameSignalingEvent.ReadyReceived(packet))
                relayToOtherSessions(session.sessionId, packet)
            }

            is P2pPacket.GameAction -> {
                _gameEvents.emit(GameSignalingEvent.ActionReceived(packet))
                relayToOtherSessions(session.sessionId, packet)
            }

            is P2pPacket.GameState -> {
                _gameEvents.emit(GameSignalingEvent.StateReceived(packet))
                relayToOtherSessions(session.sessionId, packet)
            }

            is P2pPacket.GameEnd -> {
                _gameEvents.emit(GameSignalingEvent.EndReceived(packet))
                relayToOtherSessions(session.sessionId, packet)
            }

            is P2pPacket.GameLeave -> {
                _gameEvents.emit(GameSignalingEvent.LeaveReceived(packet))
                relayToOtherSessions(session.sessionId, packet)
            }
        }
    }

    private fun startFileServer() {
        fileServerJob?.cancel()
        fileServerJob = scope.launch {
            runCatching {
                fileServerSocket?.close()
                val server = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(PORT_FILE))
                }
                fileServerSocket = server
                while (isActive && !server.isClosed) {
                    val client = server.accept()
                    launch { receiveFileStream(client) }
                }
            }
        }
    }

    private suspend fun receiveFileStream(socket: Socket) {
        var outFile: File? = null
        try {
            socket.soTimeout = 30_000
            val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
            val headerJson = readLengthPrefixedString(input) ?: return
            val header = P2pJson.decodeFileHeader(headerJson) ?: return
            if (header.fileSizeBytes <= 0L || header.fileSizeBytes > MAX_TRANSFER_FILE_BYTES) {
                return
            }

            val senderIp = socket.inetAddress?.hostAddress
            val fallbackPeerId = header.senderPeerId.ifBlank {
                _connection.value.peerId ?: senderIp ?: "peer"
            }
            val destChatId = header.targetChatId.ifBlank { fallbackPeerId }

            val isGamePkg = header.typeName == com.example.games.TYPE_GAME_PACKAGE
            if (!isGamePkg && header.targetChatId.isNotBlank() &&
                !chatRepository.canRemoteSenderPostInRoom(header.targetChatId, fallbackPeerId)
            ) {
                return
            }

            val mediaDir = chatRepository.getMediaDir()
            val safeName = "${System.currentTimeMillis()}_${header.fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")}"
            val targetFile = File(mediaDir, safeName)
            if (!targetFile.canonicalPath.startsWith(mediaDir.canonicalPath + File.separator)) {
                return
            }
            outFile = targetFile

            var received = 0L
            val total = header.fileSizeBytes.coerceAtLeast(1L)
            val buffer = ByteArray(16384)

            FileOutputStream(targetFile).use { fos ->
                while (received < header.fileSizeBytes) {
                    val toRead = minOf(buffer.size.toLong(), header.fileSizeBytes - received).toInt()
                    val read = input.read(buffer, 0, toRead)
                    if (read <= 0) break
                    fos.write(buffer, 0, read)
                    received += read
                    _fileProgress.update { it + (header.messageId to (received.toFloat() / total.toFloat())) }
                }
            }
            _fileProgress.update { it - header.messageId }

            if (received != header.fileSizeBytes) {
                runCatching { targetFile.delete() }
                return
            }

            if (isGamePkg) {
                val gameSessionId = header.targetChatId
                val gameId = header.caption
                val targetPeerId = header.forwardedFromName.orEmpty()
                val installer = onReceiveGamePackage
                val shouldInstallHere = targetPeerId.isBlank() || targetPeerId == localDeviceId
                if (shouldInstallHere) {
                    val installResult = if (installer != null) {
                        installer.invoke(gameSessionId, gameId, targetFile)
                    } else {
                        Result.failure(IllegalStateException("نصب‌کننده بسته بازی آماده نیست."))
                    }
                    _gameEvents.emit(
                        GameSignalingEvent.PackageInstalled(
                            gameId = gameId,
                            sessionId = gameSessionId,
                            success = installResult.isSuccess,
                            errorMessage = installResult.exceptionOrNull()?.message
                        )
                    )
                }
                if (wifiDirectManager.state.value.isGroupOwner && targetPeerId != localDeviceId) {
                    relayGamePackageToPeers(
                        excludeIp = senderIp,
                        targetPeerId = targetPeerId,
                        header = header,
                        archiveFile = targetFile
                    )
                }
                runCatching { targetFile.delete() }
                return
            }

            val msgType = runCatching { MessageType.valueOf(header.typeName) }.getOrDefault(MessageType.FILE)
            val isChatOpen = activeOpenChatId == destChatId
            val msg = MessageEntity(
                id = header.messageId,
                chatId = destChatId,
                senderId = fallbackPeerId,
                senderName = header.senderName,
                type = msgType,
                content = header.caption,
                filePath = targetFile.absolutePath,
                fileName = header.fileName,
                fileSizeBytes = header.fileSizeBytes,
                mimeType = header.mimeType,
                durationSec = header.durationSec,
                waveformCsv = header.waveformCsv,
                isSilent = header.isSilent,
                authorSignature = header.authorSignature,
                forwardedFromName = header.forwardedFromName,
                replyToMessageId = header.replyToMessageId,
                replyToSenderName = header.replyToSenderName,
                replyToSnippet = header.replyToSnippet,
                status = if (isChatOpen) MessageStatus.READ else MessageStatus.DELIVERED,
                timestamp = header.timestamp
            )
            chatRepository.saveMessage(msg, incrementUnread = !isChatOpen)
            if (header.targetChatId.isBlank()) {
                val ackStatus = if (isChatOpen) MessageStatus.READ else MessageStatus.DELIVERED
                sendPacketToPeer(fallbackPeerId, P2pPacket.MessageAck(header.messageId, ackStatus.name))
            } else if (wifiDirectManager.state.value.isGroupOwner) {
                relayFileToOtherSessions(senderIp, msg, header.targetChatId)
            }
        } catch (_: Exception) {
            _fileProgress.update { it }
            outFile?.let { runCatching { it.delete() } }
        } finally {
            runCatching { socket.close() }
        }
    }

    private suspend fun syncEligibleRoomsToSession(session: ClientSession, remotePeerId: String) {
        val rooms = chatRepository.getRooms()
        for (room in rooms) {
            val members = chatRepository.getMembers(room.peerId)
            val isMember = members.any { it.memberId == remotePeerId }
            if (room.isPublic || isMember) {
                val avatarB64 = chatRepository.encodeAvatarThumbnailBase64(room.avatarPath)
                val dtos = members.map { m ->
                    RemoteMemberDto(
                        memberId = if (m.memberId == "me") localDeviceId else m.memberId,
                        displayName = m.displayName,
                        roleName = m.role.name,
                        isMuted = m.isMuted
                    )
                }
                sendPacketToSession(
                    session,
                    P2pPacket.GroupSync(
                        chatId = room.peerId,
                        chatTypeName = room.chatType.name,
                        title = room.displayName,
                        description = room.description,
                        inviteLink = room.inviteLink,
                        ownerId = if (room.ownerId == "me") localDeviceId else room.ownerId,
                        isPublic = room.isPublic,
                        slowModeSec = room.slowModeSec,
                        onlyAdminsCanPost = room.onlyAdminsCanPost,
                        signMessages = room.signMessages,
                        avatarBase64 = avatarB64,
                        members = dtos
                    )
                )
            }
        }
    }

    fun getPeerIp(peerId: String): String? {
        return sessions.values.firstOrNull { !it.socket.isClosed && it.peerId == peerId }?.remoteIp
            ?: _connection.value.peerIp
    }

    fun sendPacketToPeer(peerId: String, packet: P2pPacket) {
        val target = sessions.values.firstOrNull { !it.socket.isClosed && it.peerId == peerId }
        if (target != null) {
            sendPacketToSession(target, packet)
        } else {
            sendPacket(packet)
        }
    }

    fun broadcastRoomSync(chat: PeerChatEntity, members: List<GroupMemberEntity>) {
        if (sessions.isEmpty()) return
        scope.launch {
            val avatarB64 = chatRepository.encodeAvatarThumbnailBase64(chat.avatarPath)
            val dtos = members.map { m ->
                RemoteMemberDto(
                    memberId = if (m.memberId == "me") localDeviceId else m.memberId,
                    displayName = m.displayName,
                    roleName = m.role.name,
                    isMuted = m.isMuted
                )
            }
            sendPacket(
                P2pPacket.GroupSync(
                    chatId = chat.peerId,
                    chatTypeName = chat.chatType.name,
                    title = chat.displayName,
                    description = chat.description,
                    inviteLink = chat.inviteLink,
                    ownerId = if (chat.ownerId == "me") localDeviceId else chat.ownerId,
                    isPublic = chat.isPublic,
                    slowModeSec = chat.slowModeSec,
                    onlyAdminsCanPost = chat.onlyAdminsCanPost,
                    signMessages = chat.signMessages,
                    avatarBase64 = avatarB64,
                    members = dtos
                )
            )
        }
    }

    fun broadcastProfileUpdate() {
        if (sessions.isEmpty()) return
        scope.launch {
            val settings = prefsRepository.settingsFlow.first()
            val avatarB64 = chatRepository.encodeAvatarThumbnailBase64(settings.avatarPath)
            sendPacket(
                P2pPacket.ProfileUpdate(
                    peerId = localDeviceId,
                    displayName = settings.displayName,
                    avatarBase64 = avatarB64
                )
            )
        }
    }

    fun sendPacket(packet: P2pPacket) {
        val activeSessions = sessions.values.toList()
        if (activeSessions.isEmpty()) return
        scope.launch {
            activeSessions.forEach { session ->
                sendPacketToSession(session, packet)
            }
        }
    }

    private fun relayToOtherSessions(originSessionId: String, packet: P2pPacket) {
        if (!wifiDirectManager.state.value.isGroupOwner) return
        sessions.values.filter { it.sessionId != originSessionId }.forEach { other ->
            sendPacketToSession(other, packet)
        }
    }

    private fun sendPacketToSession(session: ClientSession, packet: P2pPacket) {
        scope.launch {
            runCatching {
                val payload = P2pJson.encodePacket(packet)
                synchronized(session.writeLock) {
                    writeLengthPrefixedString(session.output, payload)
                    session.output.flush()
                }
            }
        }
    }

    private fun relayFileToOtherSessions(excludeIp: String?, message: MessageEntity, roomChatId: String) {
        val ips = sessions.values.mapNotNull { it.remoteIp }.filter { it.isNotBlank() && it != excludeIp }.distinct()
        if (ips.isEmpty()) return
        dispatchFileBytesToIps(ips, message, roomChatId, message.senderId, message.senderName) {}
    }

    fun sendFileToActivePeer(
        message: MessageEntity,
        targetRoomChatId: String = "",
        onComplete: (Boolean) -> Unit = {}
    ) {
        val targetIps = if (targetRoomChatId.isNotBlank()) {
            sessions.values.mapNotNull { it.remoteIp }.filter { it.isNotBlank() }.distinct()
        } else {
            listOfNotNull(_connection.value.peerIp?.takeIf { it.isNotBlank() })
        }
        if (targetIps.isEmpty()) {
            onComplete(false)
            return
        }
        scope.launch {
            val settings = prefsRepository.settingsFlow.first()
            dispatchFileBytesToIps(
                targetIps = targetIps,
                message = message,
                targetRoomChatId = targetRoomChatId,
                senderPeerId = localDeviceId,
                senderDisplayName = settings.displayName,
                onComplete = onComplete
            )
        }
    }

    fun sendGamePackageToPeer(
        targetPeerId: String,
        gameSessionId: String,
        gameId: String,
        archiveFile: File,
        onComplete: (Boolean) -> Unit = {}
    ) {
        if (!archiveFile.exists() || archiveFile.length() == 0L) {
            onComplete(false)
            return
        }
        val specificIp = sessions.values
            .firstOrNull { !it.socket.isClosed && it.peerId == targetPeerId }
            ?.remoteIp
        val targetIps = if (!specificIp.isNullOrBlank()) {
            listOf(specificIp)
        } else {
            sessions.values.mapNotNull { it.remoteIp }.filter { it.isNotBlank() }.distinct()
        }
        if (targetIps.isEmpty()) {
            onComplete(false)
            return
        }
        scope.launch {
            val settings = prefsRepository.settingsFlow.first()
            val header = FileTransferHeader(
                messageId = "game_pkg_${gameSessionId}_$gameId",
                targetChatId = gameSessionId,
                senderPeerId = localDeviceId,
                senderName = settings.displayName,
                typeName = com.example.games.TYPE_GAME_PACKAGE,
                fileName = archiveFile.name,
                fileSizeBytes = archiveFile.length(),
                mimeType = com.example.games.GAME_PACKAGE_MIME,
                caption = gameId,
                forwardedFromName = targetPeerId,
                timestamp = System.currentTimeMillis()
            )
            val anySuccess = sendGamePackageHeaderToIps(targetIps, header, archiveFile, trackProgress = true)
            onComplete(anySuccess)
        }
    }

    private fun relayGamePackageToPeers(
        excludeIp: String?,
        targetPeerId: String,
        header: FileTransferHeader,
        archiveFile: File
    ) {
        val specificIp = if (targetPeerId.isNotBlank()) {
            sessions.values.firstOrNull {
                !it.socket.isClosed && it.peerId == targetPeerId && it.remoteIp != excludeIp
            }?.remoteIp
        } else null
        val targetIps = if (!specificIp.isNullOrBlank()) {
            listOf(specificIp)
        } else {
            sessions.values
                .mapNotNull { it.remoteIp }
                .filter { it.isNotBlank() && it != excludeIp }
                .distinct()
        }
        if (targetIps.isEmpty() || !archiveFile.exists()) return
        val copyFile = File(archiveFile.parentFile, "relay_${System.currentTimeMillis()}_${archiveFile.name}")
        if (!runCatching { archiveFile.copyTo(copyFile, overwrite = true) }.isSuccess) return
        scope.launch {
            try {
                sendGamePackageHeaderToIps(targetIps, header, copyFile, trackProgress = false)
            } finally {
                runCatching { copyFile.delete() }
            }
        }
    }

    private fun sendGamePackageHeaderToIps(
        targetIps: List<String>,
        header: FileTransferHeader,
        archiveFile: File,
        trackProgress: Boolean
    ): Boolean {
        val headerJson = P2pJson.encodeFileHeader(header)
        var anySuccess = false
        targetIps.forEach { ip ->
            val ok = runCatching {
                Socket().use { socket ->
                    socket.soTimeout = 30_000
                    socket.connect(InetSocketAddress(ip, PORT_FILE), 6000)
                    val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
                    writeLengthPrefixedString(out, headerJson)
                    val buffer = ByteArray(16384)
                    var sent = 0L
                    val total = archiveFile.length().coerceAtLeast(1L)
                    FileInputStream(archiveFile).use { fis ->
                        while (true) {
                            val read = fis.read(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                            sent += read
                            if (trackProgress) {
                                _fileProgress.update { it + (header.messageId to (sent.toFloat() / total.toFloat())) }
                            }
                        }
                    }
                    out.flush()
                    true
                }
            }.getOrDefault(false)
            if (ok) anySuccess = true
        }
        if (trackProgress) {
            _fileProgress.update { it - header.messageId }
        }
        return anySuccess
    }

    private fun dispatchFileBytesToIps(
        targetIps: List<String>,
        message: MessageEntity,
        targetRoomChatId: String,
        senderPeerId: String,
        senderDisplayName: String,
        onComplete: (Boolean) -> Unit
    ) {
        val filePath = message.filePath
        if (targetIps.isEmpty() || filePath.isNullOrBlank()) {
            onComplete(false)
            return
        }
        val file = File(filePath)
        if (!file.exists()) {
            onComplete(false)
            return
        }

        scope.launch {
            var anySuccess = false
            val header = FileTransferHeader(
                messageId = message.id,
                targetChatId = targetRoomChatId,
                senderPeerId = senderPeerId,
                senderName = senderDisplayName,
                typeName = message.type.name,
                fileName = message.fileName ?: file.name,
                fileSizeBytes = file.length(),
                mimeType = message.mimeType ?: "application/octet-stream",
                durationSec = message.durationSec,
                waveformCsv = message.waveformCsv,
                caption = message.content,
                isSilent = message.isSilent,
                authorSignature = message.authorSignature,
                forwardedFromName = message.forwardedFromName,
                replyToMessageId = message.replyToMessageId,
                replyToSenderName = message.replyToSenderName,
                replyToSnippet = message.replyToSnippet,
                timestamp = message.timestamp
            )
            val headerJson = P2pJson.encodeFileHeader(header)

            targetIps.forEach { ip ->
                val ok = runCatching {
                    val socket = Socket()
                    socket.soTimeout = 30_000
                    socket.connect(InetSocketAddress(ip, PORT_FILE), 6000)
                    val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
                    writeLengthPrefixedString(out, headerJson)

                    val buffer = ByteArray(16384)
                    var sent = 0L
                    val total = file.length().coerceAtLeast(1L)
                    FileInputStream(file).use { fis ->
                        while (true) {
                            val read = fis.read(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                            sent += read
                            _fileProgress.update { it + (message.id to (sent.toFloat() / total.toFloat())) }
                        }
                    }
                    out.flush()
                    socket.close()
                    true
                }.getOrDefault(false)
                if (ok) anySuccess = true
            }

            _fileProgress.update { it - message.id }
            chatRepository.updateMessageStatus(
                message.id,
                if (anySuccess) MessageStatus.SENT else MessageStatus.FAILED
            )
            onComplete(anySuccess)
        }
    }

    private fun writeLengthPrefixedString(out: DataOutputStream, text: String) {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        out.writeInt(bytes.size)
        out.write(bytes)
    }

    private fun readLengthPrefixedString(input: DataInputStream): String? {
        val len = input.readInt()
        if (len <= 0 || len > MAX_FRAME_BYTES) return null
        val bytes = ByteArray(len)
        input.readFully(bytes)
        return String(bytes, StandardCharsets.UTF_8)
    }

    private fun resetSocketConnection() {
        sessions.values.forEach { runCatching { it.socket.close() } }
        sessions.clear()
        runCatching { controlServerSocket?.close() }
        controlServerSocket = null
        _connection.value = ActivePeerConnection()
    }
}
