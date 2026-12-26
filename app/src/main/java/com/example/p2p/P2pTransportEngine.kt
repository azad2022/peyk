package com.example.p2p

import android.content.Context
import android.net.wifi.p2p.WifiP2pInfo
import com.example.data.local.CallLogEntity
import com.example.data.local.CallStatus
import com.example.data.local.ChatType
import com.example.data.local.FileDownloadState
import com.example.data.local.GroupMemberEntity
import com.example.data.local.MemberRole
import com.example.data.local.MeshDao
import com.example.data.local.MessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.MessageType
import com.example.data.local.PeerChatEntity
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.repository.ChatRepository
import com.example.p2p.mesh.InMemoryMeshPersistenceStore
import com.example.p2p.mesh.LanMeshDiscovery
import com.example.p2p.mesh.MeshIdentityStore
import com.example.p2p.mesh.MeshRouter
import com.example.p2p.mesh.PeerReachability
import com.example.p2p.mesh.RoomMeshPersistenceStore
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
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class P2pTransportEngine(
    private val context: Context,
    private val chatRepository: ChatRepository,
    private val prefsRepository: UserPreferencesRepository,
    private val wifiDirectManager: WifiDirectManager,
    meshDao: MeshDao? = null
) {
    companion object {
        const val PORT_CONTROL = 8988
        const val PORT_FILE = 8989
        const val PORT_AUDIO_UDP = 8990
        const val PORT_VIDEO_TCP = 8991
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _connection = MutableStateFlow(ActivePeerConnection())
    val connection: StateFlow<ActivePeerConnection> = _connection.asStateFlow()

    private val _peerReachability = MutableStateFlow<Map<String, PeerReachability>>(emptyMap())
    val peerReachability: StateFlow<Map<String, PeerReachability>> = _peerReachability.asStateFlow()

    private val _callEvents = MutableSharedFlow<CallSignalingEvent>(extraBufferCapacity = 16)
    val callEvents: SharedFlow<CallSignalingEvent> = _callEvents.asSharedFlow()

    private val _gameEvents = MutableSharedFlow<GameSignalingEvent>(extraBufferCapacity = 48)
    val gameEvents: SharedFlow<GameSignalingEvent> = _gameEvents.asSharedFlow()

    private val _authEvents = MutableSharedFlow<AuthSignalingEvent>(extraBufferCapacity = 16)
    val authEvents: SharedFlow<AuthSignalingEvent> = _authEvents.asSharedFlow()

    private val _syncedRoomIds = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val syncedRoomIds: SharedFlow<String> = _syncedRoomIds.asSharedFlow()

    private val inFlightLanPeers = ConcurrentHashMap.newKeySet<String>()
    private val pendingRoomJoinRequests = ConcurrentHashMap<String, MutableSet<String>>()
    private val pendingInviteLinkJoins = ConcurrentHashMap<String, MutableSet<String>>()
    private val pendingExplicitRejoinRoomIds = ConcurrentHashMap.newKeySet<String>()
    private val pendingExplicitRejoinSlugs = ConcurrentHashMap.newKeySet<String>()

    sealed interface InviteLinkJoinResult {
        data class OpenedRoom(val chatId: String) : InviteLinkJoinResult
        data object SyncRequested : InviteLinkJoinResult
        data object QueuedOffline : InviteLinkJoinResult
    }

    enum class QrConnectOutcome {
        ALREADY_CONNECTED,
        CONNECTING_DIRECT_IP,
        CONNECTING_WIFI_DIRECT,
        SCANNING_NEARBY,
        PERMISSION_REQUIRED,
        CHAT_READY_OFFLINE
    }

    @Volatile
    var onReceiveGamePackage: (suspend (sessionId: String, gameId: String, file: File) -> Result<Unit>)? = null

    @Volatile
    var onGroupMessageReceivedForBots: ((chatId: String, message: MessageEntity) -> Unit)? = null

    @Volatile
    var onGroupMemberChangedForBots: ((chatId: String, memberId: String, memberName: String, joined: Boolean) -> Unit)? = null
    @Volatile
    var onGroupPollVoteForBots: ((chatId: String, messageId: String, voterId: String, voterName: String, optionIndex: Int) -> Unit)? = null

    @Volatile
    var onPluginSessionPacket: ((senderPeerId: String, packet: P2pPacket) -> Unit)? = null

    @Volatile
    var onChatPluginConfigSync: (suspend (senderPeerId: String, packet: P2pPacket.ChatPluginConfigSync) -> Boolean)? = null

    @Volatile
    var getChatPluginConfigsForSync: (suspend (chatId: String) -> List<com.example.data.local.ChatPluginConfigEntity>)? = null

    @Volatile
    var onPluginMessageEvent: ((eventType: String, chatId: String, message: MessageEntity) -> Unit)? = null

    @Volatile
    var onPluginMemberEvent: ((chatId: String, memberId: String, memberName: String, joined: Boolean) -> Unit)? = null

    @Volatile
    var onPluginPeerEvent: ((peerId: String, peerName: String, connected: Boolean) -> Unit)? = null

    @Volatile
    var activeOpenChatId: String? = null

    @Volatile
    var onDiagnosticLog: ((String) -> Unit)? = null

    private fun logDiag(message: String) {
        onDiagnosticLog?.invoke(message)
    }

    private val sessions = ConcurrentHashMap<String, ClientSession>()
    private var controlServerSocket: ServerSocket? = null
    private var controlServerJob: Job? = null
    private var clientConnectorJob: Job? = null
    private var typingClearJob: Job? = null

    @Volatile
    private var activeConnectingHostIp: String? = null

    @Volatile
    private var manualDisconnectUntilMs: Long = 0L

    val localDeviceId: String by lazy {
        val prefs = context.getSharedPreferences("peyk_device_id", Context.MODE_PRIVATE)
        prefs.getString("id", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("id", it).apply()
        }
    }

    private val meshIdentityStore by lazy { MeshIdentityStore(context) }
    private val meshStore by lazy {
        if (meshDao != null) RoomMeshPersistenceStore(meshDao) else InMemoryMeshPersistenceStore()
    }
    private val meshRouter by lazy {
        MeshRouter(
            localPeerId = localDeviceId,
            localKeyPair = meshIdentityStore.getOrCreateKeyPair(),
            store = meshStore
        )
    }
    private val lanDiscovery by lazy {
        LanMeshDiscovery(
            context = context,
            scope = scope,
            localPeerId = localDeviceId,
            controlPort = PORT_CONTROL,
            onPeerDiscovered = { peerId, ip, port ->
                handleLanPeerDiscovered(peerId, ip, port)
            }
        )
    }

    private val fileTransferEngine = P2pFileTransferEngine(
        scope = scope,
        chatRepository = chatRepository,
        prefsRepository = prefsRepository,
        wifiDirectManager = wifiDirectManager,
        sessions = sessions,
        gameEvents = _gameEvents,
        localDeviceIdProvider = { localDeviceId },
        primaryPeerIdProvider = { _connection.value.peerId },
        primaryPeerIpProvider = { _connection.value.peerIp },
        activeOpenChatIdProvider = { activeOpenChatId },
        gamePackageInstallerProvider = { onReceiveGamePackage },
        sendPacketToSession = ::sendPacketToSession,
        sendPacketToPeer = ::sendPacketToPeer
    )

    val fileProgress: StateFlow<Map<String, Float>> = fileTransferEngine.fileProgress

    private val meshBridge by lazy {
        P2pMeshBridge(
            meshRouter = meshRouter,
            chatRepository = chatRepository,
            prefsRepository = prefsRepository,
            localDeviceIdProvider = { localDeviceId },
            activeOpenChatIdProvider = { activeOpenChatId },
            activeSessionsProvider = ::activeAuthenticatedSessions,
            directPeerIdsProvider = ::activeDirectPeerIds,
            directPeersMapProvider = ::activeDirectPeersMap,
            reachabilityProvider = { _peerReachability.value },
            isPeerDirectlyConnected = ::isPeerDirectlyConnected,
            sendPacketToSession = ::sendPacketToSession
        )
    }

    init {
        wifiDirectManager.onConnectionEstablished = { info ->
            handleWifiDirectConnected(info)
        }
        wifiDirectManager.onConnectionLost = {
            resetWifiDirectSessions()
        }
        wifiDirectManager.onDiscoveryActivityChanged = { busy ->
            lanDiscovery.setP2pBusy(busy)
        }
        startControlServer()
        fileTransferEngine.ensureServerStarted()
        scope.launch(Dispatchers.IO) {
            lanDiscovery.start()
        }
    }

    private fun handleWifiDirectConnected(info: WifiP2pInfo) {
        manualDisconnectUntilMs = 0L
        lanDiscovery.setP2pBusy(false)
        if (info.isGroupOwner) {
            logDiag("TCP: حالت میزبان آماده پورت $PORT_CONTROL (isGO=true)")
            if (controlServerSocket == null || controlServerSocket?.isClosed == true) {
                startControlServer()
            }
            fileTransferEngine.ensureServerStarted()
        } else {
            val goIp = info.groupOwnerAddress?.hostAddress
            if (!goIp.isNullOrBlank()) {
                val alreadyConnectedToHost = sessions.values.any { it.remoteIp == goIp && !it.socket.isClosed }
                val alreadyConnectingToHost = clientConnectorJob?.isActive == true && activeConnectingHostIp == goIp
                if (!alreadyConnectedToHost && !alreadyConnectingToHost) {
                    logDiag("TCP: تلاش اتصال سوکت به میزبان $goIp:$PORT_CONTROL")
                    connectControlClient(goIp, TransportLinkType.WIFI_DIRECT)
                }
            } else {
                logDiag("TCP: IP میزبان خالی است؛ انتظار دریافت مجدد ConnectionInfo")
            }
        }
    }

    private fun handleLanPeerDiscovered(peerId: String, ip: String, port: Int) {
        if (peerId == localDeviceId) return
        if (System.currentTimeMillis() < manualDisconnectUntilMs) return
        val alreadyConnected = sessions.values.any {
            !it.socket.isClosed && (it.peerId == peerId || it.remoteIp == ip)
        }
        if (alreadyConnected || !inFlightLanPeers.add(peerId)) return

        scope.launch {
            try {
                // Deterministic tie-breaker so only one peer opens TCP immediately;
                // if the other peer is behind AP isolation, fallback after 2.5s.
                if (localDeviceId > peerId) {
                    delay(2500L)
                }
                if (System.currentTimeMillis() < manualDisconnectUntilMs) return@launch
                val stillMissing = sessions.values.none {
                    !it.socket.isClosed && (it.peerId == peerId || it.remoteIp == ip)
                }
                if (stillMissing) {
                    val socket = Socket()
                    runCatching {
                        socket.connect(InetSocketAddress(ip, port), 3500)
                        handleControlSocket(
                            socket = socket,
                            remoteIp = ip,
                            transportType = TransportLinkType.LAN_BRIDGE,
                            isOutgoing = true
                        )
                    }.onFailure {
                        runCatching { socket.close() }
                    }
                }
            } finally {
                inFlightLanPeers.remove(peerId)
            }
        }
    }

    private fun startControlServer() {
        if (controlServerSocket != null && controlServerSocket?.isClosed == false) return
        controlServerJob?.cancel()
        controlServerJob = scope.launch {
            var bindAttempt = 0
            while (isActive && bindAttempt < 6) {
                bindAttempt++
                val boundResult = runCatching {
                    controlServerSocket?.close()
                    val server = ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(PORT_CONTROL))
                    }
                    controlServerSocket = server
                    bindAttempt = 0
                    while (isActive && !server.isClosed) {
                        val client = server.accept()
                        val remoteIp = client.inetAddress.hostAddress
                        val linkType = if (remoteIp?.startsWith("192.168.49.") == true) {
                            TransportLinkType.WIFI_DIRECT
                        } else {
                            TransportLinkType.LAN_BRIDGE
                        }
                        launch {
                            handleControlSocket(
                                socket = client,
                                remoteIp = remoteIp,
                                transportType = linkType,
                                isOutgoing = false
                            )
                        }
                    }
                }
                if (boundResult.isSuccess || !isActive) break
                delay(800L)
            }
        }
    }

    private fun connectControlClient(hostIp: String, transportType: TransportLinkType = TransportLinkType.WIFI_DIRECT) {
        clientConnectorJob?.cancel()
        activeConnectingHostIp = hostIp
        clientConnectorJob = scope.launch {
            var lastError: Throwable? = null
            var connectedSuccessfully = false
            var attempts = 0
            try {
                while (isActive && attempts < 18 && System.currentTimeMillis() >= manualDisconnectUntilMs) {
                    attempts++
                    var attemptSocket: Socket? = null
                    val attemptResult = runCatching {
                        val socket = P2pWireIo.connectSocketWithP2pFallback(hostIp, PORT_CONTROL, 3500)
                        attemptSocket = socket
                        connectedSuccessfully = true
                        handleControlSocket(
                            socket = socket,
                            remoteIp = hostIp,
                            transportType = transportType,
                            isOutgoing = true
                        )
                    }
                    if (attemptResult.isSuccess) break
                    lastError = attemptResult.exceptionOrNull()
                    if (attempts == 1 && lastError != null) {
                        logDiag("TCP: تلاش اول به $hostIp ناکام (${lastError.javaClass.simpleName}: ${lastError.message ?: "-"})")
                    }
                    attemptSocket?.let { s -> runCatching { s.close() } }
                    delay(1000)
                }
                if (!connectedSuccessfully && attempts > 0 && System.currentTimeMillis() >= manualDisconnectUntilMs) {
                    logDiag("TCP: عدم اتصال به $hostIp بعد از $attempts تلاش (${lastError?.javaClass?.simpleName ?: "Timeout"})")
                }
            } finally {
                if (activeConnectingHostIp == hostIp) {
                    activeConnectingHostIp = null
                }
            }
        }
    }

    private suspend fun handleControlSocket(
        socket: Socket,
        remoteIp: String?,
        transportType: TransportLinkType,
        isOutgoing: Boolean
    ) {
        val sessionId = UUID.randomUUID().toString()
        var hbJob: Job? = null
        var writerJob: Job? = null
        var sessionRef: ClientSession? = null
        try {
            socket.keepAlive = true
            socket.soTimeout = 22_000
            val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
            val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
            val settings = runCatching { prefsRepository.settingsFlow.first() }
                .getOrDefault(com.example.data.prefs.UserSettings())
            val requiresLocalAuth = settings.requireConnectionPassword && settings.connectionPassword.isNotBlank()
            val session = ClientSession(
                sessionId = sessionId,
                socket = socket,
                remoteIp = remoteIp,
                output = output,
                transportType = transportType,
                isOutgoing = isOutgoing,
                isAuthenticated = !requiresLocalAuth
            )
            sessionRef = session
            sessions[sessionId] = session
            logDiag("TCP: سوکت ${if (isOutgoing) "خروجی" else "ورودی"} با ${remoteIp ?: "?"} برقرار شد")
            refreshConnectionState()

            writerJob = scope.launch {
                try {
                    for (packet in session.outboundQueue) {
                        if (socket.isClosed) break
                        val payload = P2pJson.encodePacket(packet)
                        synchronized(session.writeLock) {
                            P2pWireIo.writeLengthPrefixedString(session.output, payload)
                            session.output.flush()
                        }
                    }
                } catch (_: Exception) {
                    runCatching { socket.close() }
                }
            }

            val avatarB64 = runCatching {
                chatRepository.encodeAvatarThumbnailBase64(settings.avatarPath)
            }.getOrNull()
            val localPubKey = runCatching {
                meshIdentityStore.getOrCreateKeyPair().publicKeyBase64
            }.getOrNull()
            sendPacketToSession(
                session,
                P2pPacket.Handshake(
                    peerId = localDeviceId,
                    displayName = settings.displayName,
                    avatarBase64 = avatarB64,
                    requiresAuth = requiresLocalAuth,
                    confirmDownloadPrivate = settings.confirmDownloadPrivate,
                    confirmDownloadRooms = settings.confirmDownloadRooms,
                    publicKeyBase64 = localPubKey
                )
            )

            hbJob = scope.launch {
                while (isActive && !socket.isClosed) {
                    delay(6000)
                    sendPacketToSession(session, P2pPacket.Heartbeat)
                }
            }

            while (scope.isActive && !socket.isClosed) {
                val json = P2pWireIo.readLengthPrefixedString(input) ?: break
                val packet = P2pJson.decodePacket(json) ?: continue
                processIncomingPacket(session, packet)
            }
        } catch (e: Exception) {
            logDiag("TCP: قطع نشست ${remoteIp ?: "?"} (${e.javaClass.simpleName})")
        } finally {
            hbJob?.cancel()
            sessionRef?.outboundQueue?.close()
            writerJob?.cancel()
            sessions.remove(sessionId)
            sessionRef?.peerId?.let { lostPeerId ->
                val stillConnectedDirect = sessions.values.any { !it.socket.isClosed && it.peerId == lostPeerId }
                if (!stillConnectedDirect) {
                    meshRouter.clearLiveRoutesVia(lostPeerId)
                }
            }
            runCatching { socket.close() }
            refreshConnectionState()

            val wifiState = wifiDirectManager.state.value
            val shouldReconnectClient =
                transportType == TransportLinkType.WIFI_DIRECT &&
                    isOutgoing &&
                    !remoteIp.isNullOrBlank() &&
                    System.currentTimeMillis() >= manualDisconnectUntilMs &&
                    wifiState.isConnected &&
                    !wifiState.isGroupOwner &&
                    wifiState.groupOwnerIp == remoteIp &&
                    sessions.values.none { !it.socket.isClosed && it.remoteIp == remoteIp }
            if (shouldReconnectClient) {
                scope.launch {
                    delay(1200)
                    val latest = wifiDirectManager.state.value
                    if (System.currentTimeMillis() >= manualDisconnectUntilMs &&
                        latest.isConnected &&
                        !latest.isGroupOwner &&
                        latest.groupOwnerIp == remoteIp &&
                        sessions.values.none { !it.socket.isClosed && it.remoteIp == remoteIp }
                    ) {
                        connectControlClient(remoteIp, TransportLinkType.WIFI_DIRECT)
                    }
                }
            }
        }
    }

    private fun activeAuthenticatedSessions(): List<ClientSession> =
        sessions.values
            .filter {
                !it.socket.isClosed &&
                    it.hasCompletedHandshake &&
                    it.isAuthenticated &&
                    !it.peerId.isNullOrBlank()
            }
            .sortedWith(
                compareBy<ClientSession>(
                    { if (it.transportType == TransportLinkType.WIFI_DIRECT) 0 else 1 },
                    { it.peerId ?: "" },
                    { it.sessionId }
                )
            )

    private fun activeDirectPeerIds(): Set<String> =
        activeAuthenticatedSessions().mapNotNull { it.peerId?.takeIf { id -> id.isNotBlank() } }.toSet()

    private fun activeDirectPeersMap(): Map<String, String> =
        activeAuthenticatedSessions()
            .filter { !it.peerId.isNullOrBlank() }
            .associate { (it.peerId!!) to it.peerName.ifBlank { it.peerId!! } }

    private fun refreshConnectionState() {
        val activeList = activeAuthenticatedSessions()
        val uniquePeerCount = activeList.mapNotNull { it.peerId }.distinct().size
        val primary = activeList.firstOrNull()
        _connection.update {
            it.copy(
                isSocketConnected = activeList.isNotEmpty(),
                peerId = primary?.peerId,
                peerName = primary?.peerName?.ifBlank { primary.peerId ?: "" } ?: "",
                peerIp = primary?.remoteIp,
                connectedPeerCount = uniquePeerCount,
                isPeerTyping = if (activeList.isEmpty()) false else it.isPeerTyping,
                isPeerRecordingVoice = if (activeList.isEmpty()) false else it.isPeerRecordingVoice,
                typingChatId = if (activeList.isEmpty()) "" else it.typingChatId
            )
        }
        _peerReachability.value = meshRouter.getReachabilitySnapshot(activeDirectPeersMap())
    }

    private suspend fun processIncomingPacket(session: ClientSession, packet: P2pPacket) {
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

    private suspend fun handleHandshakePacket(session: ClientSession, packet: P2pPacket.Handshake) {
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

    private suspend fun handleAuthSubmitPacket(session: ClientSession, packet: P2pPacket.AuthSubmit) {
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

    private suspend fun handleTextMessagePacket(session: ClientSession, packet: P2pPacket.TextMessage) {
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

    private suspend fun handleGroupSyncPacket(packet: P2pPacket.GroupSync) {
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

    private suspend fun handleGroupMessagePacket(session: ClientSession, packet: P2pPacket.GroupMessage) {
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

    private suspend fun handleGroupMemberActionPacket(session: ClientSession, packet: P2pPacket.GroupMemberAction) {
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

    private suspend fun handleRoomJoinRequestPacket(session: ClientSession, packet: P2pPacket.RoomJoinRequest) {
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

    private fun handleTypingStatePacket(session: ClientSession, packet: P2pPacket.TypingState) {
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

    private suspend fun handleCallPacket(session: ClientSession, packet: P2pPacket) {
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

    private suspend fun handleGamePacket(session: ClientSession, packet: P2pPacket) {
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

    private suspend fun handleFileOfferPacket(session: ClientSession, packet: P2pPacket.FileOffer) {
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

    private suspend fun handleFileDownloadRequestPacket(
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

    private suspend fun syncEligibleRoomsToSession(session: ClientSession, remotePeerId: String) {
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

    fun broadcastChatPluginConfigSync(config: com.example.data.local.ChatPluginConfigEntity) {
        sendPacket(
            P2pPacket.ChatPluginConfigSync(
                chatId = config.chatId,
                pluginId = config.pluginId,
                isEnabled = config.isEnabled,
                configVersion = config.configVersion,
                updatedByPeerId = localDeviceId,
                updatedAt = config.updatedAt
            )
        )
    }

    fun getPeerIp(peerId: String): String? {
        return sessions.values.firstOrNull { !it.socket.isClosed && it.isAuthenticated && it.peerId == peerId }?.remoteIp
            ?: _connection.value.peerIp
    }

    fun isPeerDirectlyConnected(peerId: String): Boolean {
        return sessions.values.any { !it.socket.isClosed && it.isAuthenticated && it.peerId == peerId }
    }

    private fun deduplicatePeerSession(current: ClientSession, remotePeerId: String): Boolean {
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

    private suspend fun onPeerSessionReady(
        session: ClientSession,
        peerId: String,
        displayName: String,
        avatarBase64: String?,
        publicKeyBase64: String?
    ) {
        val settings = runCatching { prefsRepository.settingsFlow.first() }
            .getOrDefault(com.example.data.prefs.UserSettings())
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

    suspend fun sendDirectTextMessage(
        targetPeerId: String,
        message: MessageEntity,
        senderDisplayName: String
    ): Boolean = meshBridge.sendDirectTextMessage(targetPeerId, message, senderDisplayName)

    suspend fun sendRoomMessagePacket(packet: P2pPacket.GroupMessage): Boolean =
        meshBridge.sendRoomMessagePacket(packet)

    suspend fun sendMeshChatMutation(chatId: String, isRoom: Boolean, packet: P2pPacket) =
        meshBridge.sendMeshChatMutation(chatId, isRoom, packet)

    suspend fun sendChatReadReceipt(peerId: String) = meshBridge.sendChatReadReceipt(peerId)

    fun submitConnectionPassword(peerId: String, password: String) {
        val target = sessions.values.firstOrNull {
            !it.socket.isClosed && (it.peerId == peerId || peerId.isBlank())
        } ?: sessions.values.firstOrNull { !it.socket.isClosed }
        if (target != null) {
            sendPacketToSession(target, P2pPacket.AuthSubmit(password))
        }
    }

    fun broadcastCapabilities() {
        val activeSessions = activeAuthenticatedSessions()
        if (activeSessions.isEmpty()) return
        scope.launch {
            val settings = prefsRepository.settingsFlow.first()
            val packet = P2pPacket.PeerCapabilities(
                confirmDownloadPrivate = settings.confirmDownloadPrivate,
                confirmDownloadRooms = settings.confirmDownloadRooms
            )
            activeSessions.forEach { sendPacketToSession(it, packet) }
        }
    }

    fun enforceConnectionPasswordOnSessions() {
        val active = sessions.values.filter { !it.socket.isClosed }
        if (active.isEmpty()) return
        scope.launch {
            val settings = prefsRepository.settingsFlow.first()
            if (!settings.requireConnectionPassword || settings.connectionPassword.isBlank()) return@launch
            active.forEach { session ->
                session.isAuthenticated = false
                session.failedAuthAttempts = 0
                sendPacketToSession(
                    session,
                    P2pPacket.AuthChallenge(peerId = localDeviceId, displayName = settings.displayName)
                )
            }
            refreshConnectionState()
        }
    }

    suspend fun approveAndRequestFileDownload(message: MessageEntity): Boolean {
        fileTransferEngine.approveDownloadId(message.id)
        chatRepository.updateDownloadState(message.id, FileDownloadState.DOWNLOADING)
        val active = activeAuthenticatedSessions()
        if (active.isEmpty()) {
            chatRepository.updateDownloadState(message.id, FileDownloadState.PENDING_APPROVAL)
            fileTransferEngine.revokeApprovedDownloadId(message.id)
            return false
        }
        val req = P2pPacket.FileDownloadRequest(messageId = message.id, requesterPeerId = localDeviceId)
        val directSession = active.firstOrNull { it.peerId == message.senderId }
        if (directSession != null) {
            sendPacketToSession(directSession, req)
        } else {
            active.forEach { sendPacketToSession(it, req) }
        }
        return true
    }

    fun sendPacketToPeer(peerId: String, packet: P2pPacket) {
        val target = activeAuthenticatedSessions().firstOrNull { it.peerId == peerId }
        if (target != null) {
            sendPacketToSession(target, packet)
        } else {
            sendPacket(packet)
        }
    }

    /** Sends strictly to a directly connected authenticated peer with NO broadcast fallback. */
    fun sendDirectPacketOnly(peerId: String, packet: P2pPacket): Boolean {
        val target = activeAuthenticatedSessions().firstOrNull { it.peerId == peerId } ?: return false
        sendPacketToSession(target, packet)
        return true
    }

    fun getLocalQrShareHint(): QrShareHint {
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

    suspend fun connectFromAccountQr(account: PeykQrTarget.AccountQr): QrConnectOutcome {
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

    suspend fun joinAndConnectFromRoomQr(room: PeykQrTarget.RoomQr): QrConnectOutcome {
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

    suspend fun requestJoinRoomByInviteLink(
        rawLink: String,
        hintPeerId: String? = null
    ): InviteLinkJoinResult {
        val decoded = PeykQrCodec.decode(rawLink.trim())
        if (decoded is PeykQrTarget.RoomQr) {
            joinAndConnectFromRoomQr(decoded)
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
            .getOrDefault(com.example.data.prefs.UserSettings())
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

        val syncedRoom = kotlinx.coroutines.withTimeoutOrNull(2000L) {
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

    private fun initiateQrTransportConnection(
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
                        socket.connect(InetSocketAddress(cleanIp, PORT_CONTROL), 3500)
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

    fun broadcastRoomSync(chat: PeerChatEntity, members: List<GroupMemberEntity>) {
        if (sessions.isEmpty()) return
        scope.launch {
            val avatarB64 = chatRepository.encodeAvatarThumbnailBase64(chat.avatarPath)
            sendPacket(P2pWireIo.buildGroupSyncPacket(chat, members, localDeviceId, avatarB64))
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
                    avatarBase64 = avatarB64,
                    publicKeyBase64 = meshIdentityStore.getOrCreateKeyPair().publicKeyBase64
                )
            )
        }
    }

    fun sendPacket(packet: P2pPacket) {
        val activeSessions = activeAuthenticatedSessions()
        if (activeSessions.isEmpty()) return
        scope.launch {
            activeSessions.forEach { session -> sendPacketToSession(session, packet) }
        }
    }

    private fun relayToOtherSessions(originSessionId: String, packet: P2pPacket) {
        if (!wifiDirectManager.state.value.isGroupOwner) return
        sessions.values.filter { it.sessionId != originSessionId && !it.socket.isClosed && it.isAuthenticated }
            .forEach { other -> sendPacketToSession(other, packet) }
    }

    private fun sendPacketToSession(session: ClientSession, packet: P2pPacket) {
        if (session.socket.isClosed) return
        val sent = session.outboundQueue.trySend(packet).isSuccess
        if (!sent) {
            scope.launch {
                runCatching {
                    val payload = P2pJson.encodePacket(packet)
                    synchronized(session.writeLock) {
                        P2pWireIo.writeLengthPrefixedString(session.output, payload)
                        session.output.flush()
                    }
                }.onFailure {
                    runCatching { session.socket.close() }
                }
            }
        }
    }

    fun sendFileToActivePeer(
        message: MessageEntity,
        targetRoomChatId: String = "",
        targetDirectPeerId: String = "",
        onComplete: (Boolean) -> Unit = {}
    ) = fileTransferEngine.sendFileToActivePeer(message, targetRoomChatId, targetDirectPeerId, onComplete)

    fun sendGamePackageToPeer(
        targetPeerId: String,
        gameSessionId: String,
        gameId: String,
        archiveFile: File,
        onComplete: (Boolean) -> Unit = {}
    ) = fileTransferEngine.sendGamePackageToPeer(targetPeerId, gameSessionId, gameId, archiveFile, onComplete)

    fun clearManualDisconnectCooldown() {
        manualDisconnectUntilMs = 0L
    }

    fun disconnectAllSessions() {
        manualDisconnectUntilMs = System.currentTimeMillis() + 12_000L
        clientConnectorJob?.cancel()
        clientConnectorJob = null
        inFlightLanPeers.clear()
        typingClearJob?.cancel()
        val snapshot = sessions.values.toList()
        sessions.clear()
        snapshot.forEach { session ->
            session.peerId?.let { meshRouter.clearLiveRoutesVia(it) }
            runCatching { session.socket.close() }
        }
        refreshConnectionState()
    }

    private fun resetWifiDirectSessions() {
        clientConnectorJob?.cancel()
        clientConnectorJob = null
        sessions.entries.toList().forEach { (sid, session) ->
            if (session.transportType == TransportLinkType.WIFI_DIRECT ||
                session.remoteIp?.startsWith("192.168.49.") == true
            ) {
                sessions.remove(sid)
                session.peerId?.let { meshRouter.clearLiveRoutesVia(it) }
                runCatching { session.socket.close() }
            }
        }
        refreshConnectionState()
    }
}
