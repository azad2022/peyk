package com.example.p2p

import android.content.Context
import android.net.wifi.p2p.WifiP2pInfo
import com.example.data.local.FileDownloadState
import com.example.data.local.GroupMemberEntity
import com.example.data.local.MeshDao
import com.example.data.local.MessageEntity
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
    internal val chatRepository: ChatRepository,
    internal val prefsRepository: UserPreferencesRepository,
    internal val wifiDirectManager: WifiDirectManager,
    meshDao: MeshDao? = null
) {
    companion object {
        const val PORT_CONTROL = 8988
        const val PORT_FILE = 8989
        const val PORT_AUDIO_UDP = 8990
        const val PORT_VIDEO_TCP = 8991
    }

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    internal val _connection = MutableStateFlow(ActivePeerConnection())
    val connection: StateFlow<ActivePeerConnection> = _connection.asStateFlow()

    private val _peerReachability = MutableStateFlow<Map<String, PeerReachability>>(emptyMap())
    val peerReachability: StateFlow<Map<String, PeerReachability>> = _peerReachability.asStateFlow()

    internal val _callEvents = MutableSharedFlow<CallSignalingEvent>(extraBufferCapacity = 16)
    val callEvents: SharedFlow<CallSignalingEvent> = _callEvents.asSharedFlow()

    internal val _gameEvents = MutableSharedFlow<GameSignalingEvent>(extraBufferCapacity = 48)
    val gameEvents: SharedFlow<GameSignalingEvent> = _gameEvents.asSharedFlow()

    internal val _authEvents = MutableSharedFlow<AuthSignalingEvent>(extraBufferCapacity = 16)
    val authEvents: SharedFlow<AuthSignalingEvent> = _authEvents.asSharedFlow()

    internal val _syncedRoomIds = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val syncedRoomIds: SharedFlow<String> = _syncedRoomIds.asSharedFlow()

    private val inFlightLanPeers = ConcurrentHashMap.newKeySet<String>()
    internal val pendingRoomJoinRequests = ConcurrentHashMap<String, MutableSet<String>>()
    internal val pendingInviteLinkJoins = ConcurrentHashMap<String, MutableSet<String>>()
    internal val pendingExplicitRejoinRoomIds = ConcurrentHashMap.newKeySet<String>()
    internal val pendingExplicitRejoinSlugs = ConcurrentHashMap.newKeySet<String>()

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

    internal fun logDiag(message: String) {
        onDiagnosticLog?.invoke(message)
    }

    internal val sessions = ConcurrentHashMap<String, ClientSession>()
    private var controlServerSocket: ServerSocket? = null
    private var controlServerJob: Job? = null
    private var clientConnectorJob: Job? = null
    internal var typingClearJob: Job? = null

    @Volatile
    private var activeConnectingHostIp: String? = null

    @Volatile
    internal var manualDisconnectUntilMs: Long = 0L

    val localDeviceId: String by lazy {
        val prefs = context.getSharedPreferences("peyk_device_id", Context.MODE_PRIVATE)
        prefs.getString("id", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("id", it).apply()
        }
    }

    internal val meshIdentityStore by lazy { MeshIdentityStore(context) }
    private val meshStore by lazy {
        if (meshDao != null) RoomMeshPersistenceStore(meshDao) else InMemoryMeshPersistenceStore()
    }
    internal val meshRouter by lazy {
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

    internal val fileTransferEngine = P2pFileTransferEngine(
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

    internal val meshBridge by lazy {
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

    internal suspend fun handleControlSocket(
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

    internal fun activeAuthenticatedSessions(): List<ClientSession> =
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

    internal fun activeDirectPeerIds(): Set<String> =
        activeAuthenticatedSessions().mapNotNull { it.peerId?.takeIf { id -> id.isNotBlank() } }.toSet()

    private fun activeDirectPeersMap(): Map<String, String> =
        activeAuthenticatedSessions()
            .filter { !it.peerId.isNullOrBlank() }
            .associate { (it.peerId!!) to it.peerName.ifBlank { it.peerId!! } }

    internal fun refreshConnectionState() {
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

    fun getLocalQrShareHint(): QrShareHint = getLocalQrShareHintImpl()

    suspend fun connectFromAccountQr(account: PeykQrTarget.AccountQr): QrConnectOutcome =
        connectFromAccountQrImpl(account)

    suspend fun joinAndConnectFromRoomQr(room: PeykQrTarget.RoomQr): QrConnectOutcome =
        joinAndConnectFromRoomQrImpl(room)

    suspend fun requestJoinRoomByInviteLink(
        rawLink: String,
        hintPeerId: String? = null
    ): InviteLinkJoinResult = requestJoinRoomByInviteLinkImpl(rawLink, hintPeerId)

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

    internal fun relayToOtherSessions(originSessionId: String, packet: P2pPacket) {
        if (!wifiDirectManager.state.value.isGroupOwner) return
        sessions.values.filter { it.sessionId != originSessionId && !it.socket.isClosed && it.isAuthenticated }
            .forEach { other -> sendPacketToSession(other, packet) }
    }

    internal fun sendPacketToSession(session: ClientSession, packet: P2pPacket) {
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
