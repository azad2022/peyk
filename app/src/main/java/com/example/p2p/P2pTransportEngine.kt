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
import com.example.p2p.mesh.IncomingEnvelopeOutcome
import com.example.p2p.mesh.LanMeshDiscovery
import com.example.p2p.mesh.MeshAckPayload
import com.example.p2p.mesh.MeshChatReadPayload
import com.example.p2p.mesh.MeshDeletePayload
import com.example.p2p.mesh.MeshEditPayload
import com.example.p2p.mesh.MeshGroupMessagePayload
import com.example.p2p.mesh.MeshIdentityStore
import com.example.p2p.mesh.MeshPayloadKind
import com.example.p2p.mesh.MeshPinPayload
import com.example.p2p.mesh.MeshReactionPayload
import com.example.p2p.mesh.MeshRouter
import com.example.p2p.mesh.MeshTextPayload
import com.example.p2p.mesh.OutboundDispatchItem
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
import kotlinx.coroutines.channels.Channel
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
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
    data class MediaStateChanged(
        val callId: String,
        val isMuted: Boolean,
        val isCameraOn: Boolean,
        val isScreenSharing: Boolean = false
    ) : CallSignalingEvent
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

sealed interface AuthSignalingEvent {
    data class ChallengeReceived(val peerId: String, val displayName: String) : AuthSignalingEvent
    data class ResultReceived(
        val peerId: String,
        val displayName: String,
        val accepted: Boolean,
        val message: String
    ) : AuthSignalingEvent
}

private enum class TransportLinkType {
    WIFI_DIRECT,
    LAN_BRIDGE
}

private class ClientSession(
    val sessionId: String,
    val socket: Socket,
    val remoteIp: String?,
    val output: DataOutputStream,
    val transportType: TransportLinkType,
    val isOutgoing: Boolean,
    var peerId: String? = null,
    var peerName: String = "",
    @Volatile var hasCompletedHandshake: Boolean = false,
    @Volatile var isAuthenticated: Boolean = true,
    var failedAuthAttempts: Int = 0,
    @Volatile var confirmDownloadPrivate: Boolean = false,
    @Volatile var confirmDownloadRooms: Boolean = false
) {
    val writeLock = Any()
    val outboundQueue = Channel<P2pPacket>(Channel.UNLIMITED)
}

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
        private const val MAX_FRAME_BYTES = 2 * 1024 * 1024
        private const val MAX_TRANSFER_FILE_BYTES = 512L * 1024L * 1024L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _connection = MutableStateFlow(ActivePeerConnection())
    val connection: StateFlow<ActivePeerConnection> = _connection.asStateFlow()

    private val _peerReachability = MutableStateFlow<Map<String, PeerReachability>>(emptyMap())
    val peerReachability: StateFlow<Map<String, PeerReachability>> = _peerReachability.asStateFlow()

    private val _fileProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val fileProgress: StateFlow<Map<String, Float>> = _fileProgress.asStateFlow()

    private val _callEvents = MutableSharedFlow<CallSignalingEvent>(extraBufferCapacity = 16)
    val callEvents: SharedFlow<CallSignalingEvent> = _callEvents.asSharedFlow()

    private val _gameEvents = MutableSharedFlow<GameSignalingEvent>(extraBufferCapacity = 48)
    val gameEvents: SharedFlow<GameSignalingEvent> = _gameEvents.asSharedFlow()

    private val _authEvents = MutableSharedFlow<AuthSignalingEvent>(extraBufferCapacity = 16)
    val authEvents: SharedFlow<AuthSignalingEvent> = _authEvents.asSharedFlow()

    private val approvedDownloadIds = ConcurrentHashMap.newKeySet<String>()
    private val inFlightLanPeers = ConcurrentHashMap.newKeySet<String>()
    private val pendingRoomJoinRequests = ConcurrentHashMap<String, MutableSet<String>>()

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
    var activeOpenChatId: String? = null

    @Volatile
    var onDiagnosticLog: ((String) -> Unit)? = null

    private fun logDiag(message: String) {
        onDiagnosticLog?.invoke(message)
    }

    private val sessions = ConcurrentHashMap<String, ClientSession>()
    private var controlServerSocket: ServerSocket? = null
    private var fileServerSocket: ServerSocket? = null

    private var controlServerJob: Job? = null
    private var fileServerJob: Job? = null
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
        startFileServer()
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
            if (fileServerSocket == null || fileServerSocket?.isClosed == true) {
                startFileServer()
            }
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

    private fun findLocalWifiP2pAddress(): InetAddress? {
        return runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val ifName = iface.name.lowercase()
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address &&
                        (ifName.startsWith("p2p") || addr.hostAddress?.startsWith("192.168.49.") == true)
                    ) {
                        return@runCatching addr
                    }
                }
            }
            null
        }.getOrNull()
    }

    private fun connectSocketWithP2pFallback(hostIp: String, port: Int, timeoutMs: Int): Socket {
        val localP2pAddr = if (hostIp.startsWith("192.168.49.")) findLocalWifiP2pAddress() else null
        if (localP2pAddr != null) {
            val p2pBound = Socket()
            try {
                p2pBound.bind(InetSocketAddress(localP2pAddr, 0))
                p2pBound.connect(InetSocketAddress(hostIp, port), timeoutMs)
                return p2pBound
            } catch (_: Exception) {
                runCatching { p2pBound.close() }
            }
        }
        val unbound = Socket()
        return try {
            unbound.connect(InetSocketAddress(hostIp, port), timeoutMs)
            unbound
        } catch (err: Exception) {
            runCatching { unbound.close() }
            throw err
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
                        val socket = connectSocketWithP2pFallback(hostIp, PORT_CONTROL, 3500)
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
                            writeLengthPrefixedString(session.output, payload)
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
                val json = readLengthPrefixedString(input) ?: break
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

            is P2pPacket.Handshake -> {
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
                        P2pPacket.AuthChallenge(
                            peerId = localDeviceId,
                            displayName = settings.displayName
                        )
                    )
                    refreshConnectionState()
                    return
                }

                if (!deduplicatePeerSession(session, packet.peerId)) {
                    return
                }
                onPeerSessionReady(session, packet.peerId, packet.displayName, packet.avatarBase64, packet.publicKeyBase64)
            }

            is P2pPacket.PeerCapabilities -> {
                session.confirmDownloadPrivate = packet.confirmDownloadPrivate
                session.confirmDownloadRooms = packet.confirmDownloadRooms
            }

            is P2pPacket.AuthChallenge -> {
                val peerId = packet.peerId.ifBlank { session.peerId ?: return }
                val name = packet.displayName.ifBlank { session.peerName }
                _authEvents.emit(AuthSignalingEvent.ChallengeReceived(peerId, name))
            }

            is P2pPacket.AuthSubmit -> {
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

            is P2pPacket.AuthResult -> {
                val peerId = session.peerId ?: ""
                val name = session.peerName
                _authEvents.emit(
                    AuthSignalingEvent.ResultReceived(
                        peerId = peerId,
                        displayName = name,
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

            is P2pPacket.TextMessage -> {
                val peerId = session.peerId ?: return
                val settings = prefsRepository.settingsFlow.first()
                val isChatCurrentlyOpen = activeOpenChatId == peerId
                val msgStatus = if (isChatCurrentlyOpen && settings.sendReadReceipts) {
                    MessageStatus.READ
                } else {
                    MessageStatus.DELIVERED
                }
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
                    status = msgStatus,
                    timestamp = packet.timestamp
                )
                chatRepository.saveMessage(msg, incrementUnread = !isChatCurrentlyOpen)
                sendPacketToSession(session, P2pPacket.MessageAck(packet.messageId, msgStatus.name))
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

            is P2pPacket.RoomJoinRequest -> {
                val room = chatRepository.getChat(packet.chatId) ?: return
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
                }
                val updatedMembers = chatRepository.getMembers(room.peerId)
                val avatarB64 = chatRepository.encodeAvatarThumbnailBase64(room.avatarPath)
                val dtos = updatedMembers.map { m ->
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

            is P2pPacket.TypingState -> {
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
                    CallSignalingEvent.MediaStateChanged(
                        callId = packet.callId,
                        isMuted = packet.isMuted,
                        isCameraOn = packet.isCameraOn,
                        isScreenSharing = packet.isScreenSharing
                    )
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

            is P2pPacket.FileOffer -> {
                val header = packet.header
                val fallbackPeerId = header.senderPeerId.ifBlank { session.peerId ?: return }
                val destChatId = header.targetChatId.ifBlank { fallbackPeerId }
                if (header.targetChatId.isNotBlank() &&
                    !chatRepository.canRemoteSenderPostInRoom(header.targetChatId, fallbackPeerId)
                ) {
                    return
                }
                val msgType = runCatching { MessageType.valueOf(header.typeName) }.getOrDefault(MessageType.FILE)
                val isChatOpen = activeOpenChatId == destChatId
                val settings = prefsRepository.settingsFlow.first()
                val msgStatus = if (isChatOpen && settings.sendReadReceipts) {
                    MessageStatus.READ
                } else {
                    MessageStatus.DELIVERED
                }
                val offerMsg = MessageEntity(
                    id = header.messageId,
                    chatId = destChatId,
                    senderId = fallbackPeerId,
                    senderName = header.senderName,
                    type = msgType,
                    content = header.caption,
                    filePath = null,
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
                    status = msgStatus,
                    downloadState = FileDownloadState.PENDING_APPROVAL,
                    timestamp = header.timestamp
                )
                chatRepository.saveMessage(offerMsg, incrementUnread = !isChatOpen)
                if (header.targetChatId.isBlank()) {
                    sendPacketToSession(session, P2pPacket.MessageAck(header.messageId, msgStatus.name))
                } else {
                    relayToOtherSessions(session.sessionId, packet)
                }
            }

            is P2pPacket.FileDownloadRequest -> {
                val localMsg = chatRepository.getMessageById(packet.messageId)
                val localPath = localMsg?.filePath
                val requesterIp = session.remoteIp
                if (localMsg != null && !localPath.isNullOrBlank() && File(localPath).exists() && !requesterIp.isNullOrBlank()) {
                    val isRoom = localMsg.chatId != session.peerId &&
                        (localMsg.chatId.startsWith("grp_") || localMsg.chatId.startsWith("ch_"))
                    dispatchFileBytesToIps(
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
                dispatchMeshItems(newlySealed + flushed)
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
                handleMeshOutcome(outcome)
            }
        }
    }

    private fun startFileServer() {
        if (fileServerSocket != null && fileServerSocket?.isClosed == false) return
        fileServerJob?.cancel()
        fileServerJob = scope.launch {
            var bindAttempt = 0
            while (isActive && bindAttempt < 6) {
                bindAttempt++
                val boundResult = runCatching {
                    fileServerSocket?.close()
                    val server = ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(PORT_FILE))
                    }
                    fileServerSocket = server
                    bindAttempt = 0
                    while (isActive && !server.isClosed) {
                        val client = server.accept()
                        launch { receiveFileStream(client) }
                    }
                }
                if (boundResult.isSuccess || !isActive) break
                delay(800L)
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
            val settings = prefsRepository.settingsFlow.first()

            val isGamePkg = header.typeName == com.example.games.TYPE_GAME_PACKAGE
            if (settings.requireConnectionPassword && settings.connectionPassword.isNotBlank()) {
                val isSenderAuthed = sessions.values.any {
                    !it.socket.isClosed && it.isAuthenticated &&
                        (it.remoteIp == senderIp || it.peerId == fallbackPeerId)
                }
                if (!isSenderAuthed) return
            }

            if (!isGamePkg && header.targetChatId.isNotBlank() &&
                !chatRepository.canRemoteSenderPostInRoom(header.targetChatId, fallbackPeerId)
            ) {
                return
            }

            if (!isGamePkg) {
                val requiresManualConfirm = if (header.targetChatId.isBlank()) {
                    settings.confirmDownloadPrivate
                } else {
                    settings.confirmDownloadRooms
                }
                val wasApproved = approvedDownloadIds.remove(header.messageId)
                if (requiresManualConfirm && !wasApproved) {
                    val msgType = runCatching { MessageType.valueOf(header.typeName) }.getOrDefault(MessageType.FILE)
                    val isChatOpen = activeOpenChatId == destChatId
                    val pendingMsg = MessageEntity(
                        id = header.messageId,
                        chatId = destChatId,
                        senderId = fallbackPeerId,
                        senderName = header.senderName,
                        type = msgType,
                        content = header.caption,
                        filePath = null,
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
                        status = if (isChatOpen && settings.sendReadReceipts) MessageStatus.READ else MessageStatus.DELIVERED,
                        downloadState = FileDownloadState.PENDING_APPROVAL,
                        timestamp = header.timestamp
                    )
                    chatRepository.saveMessage(pendingMsg, incrementUnread = !isChatOpen)
                    if (header.targetChatId.isBlank()) {
                        val ackStatus = if (isChatOpen && settings.sendReadReceipts) MessageStatus.READ else MessageStatus.DELIVERED
                        sendPacketToPeer(fallbackPeerId, P2pPacket.MessageAck(header.messageId, ackStatus.name))
                    }
                    return
                }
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

            val existingPending = chatRepository.getMessageById(header.messageId)
            if (existingPending != null && existingPending.filePath.isNullOrBlank()) {
                chatRepository.completeApprovedFileDownload(header.messageId, targetFile.absolutePath)
                return
            }

            val msgType = runCatching { MessageType.valueOf(header.typeName) }.getOrDefault(MessageType.FILE)
            val isChatOpen = activeOpenChatId == destChatId
            val ackStatus = if (isChatOpen && settings.sendReadReceipts) MessageStatus.READ else MessageStatus.DELIVERED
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
                status = ackStatus,
                downloadState = FileDownloadState.DOWNLOADED,
                timestamp = header.timestamp
            )
            chatRepository.saveMessage(msg, incrementUnread = !isChatOpen)
            if (header.targetChatId.isBlank()) {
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
        return sessions.values.firstOrNull { !it.socket.isClosed && it.isAuthenticated && it.peerId == peerId }?.remoteIp
            ?: _connection.value.peerIp
    }

    fun isPeerDirectlyConnected(peerId: String): Boolean {
        return sessions.values.any { !it.socket.isClosed && it.isAuthenticated && it.peerId == peerId }
    }

    /**
     * Resolves duplicate simultaneous sockets to the same remotePeerId.
     * Prefers Wi-Fi Direct over LAN Bridge and deterministically breaks ties on same transport.
     * Returns true if [current] won and remains active, false if [current] lost and was closed.
     */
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
        runCatching { broadcastMeshPeerAnnouncements() }

        val directIds = activeDirectPeerIds()
        val flushed = runCatching {
            meshRouter.flushQueuedForConnectedPeer(
                connectedPeerId = peerId,
                directPeerIds = directIds,
                allowMeshRelay = settings.allowMeshRelay,
                localDisplayName = settings.displayName
            )
        }.getOrDefault(emptyList())
        dispatchMeshItems(newlySealed + flushed)
    }

    private suspend fun broadcastMeshPeerAnnouncements() {
        val active = activeAuthenticatedSessions()
        if (active.size < 2) return
        val directMap = activeDirectPeersMap()
        active.forEach { targetSession ->
            val pid = targetSession.peerId ?: return@forEach
            val announcement = meshRouter.buildAnnouncementForDirectPeer(pid, directMap)
            if (announcement.peers.isNotEmpty()) {
                sendPacketToSession(targetSession, announcement)
            }
        }
    }

    private fun dispatchMeshItems(items: List<OutboundDispatchItem>) {
        if (items.isEmpty()) return
        val active = activeAuthenticatedSessions()
        items.forEach { item ->
            val targetSession = active.firstOrNull { it.peerId == item.targetSessionPeerId }
            if (targetSession != null) {
                sendPacketToSession(targetSession, item.envelope)
            }
        }
    }

    private suspend fun handleMeshOutcome(outcome: IncomingEnvelopeOutcome) {
        when (outcome) {
            is IncomingEnvelopeOutcome.Dropped -> Unit

            is IncomingEnvelopeOutcome.ForwardOnly -> {
                dispatchMeshItems(outcome.forwardToSessions)
            }

            is IncomingEnvelopeOutcome.DeliverRoom -> {
                dispatchMeshItems(outcome.forwardToSessions)
                applyMeshRoomPayload(outcome)
            }

            is IncomingEnvelopeOutcome.DeliverDirect -> {
                applyMeshDirectPayload(outcome)
            }
        }
    }

    private suspend fun applyMeshDirectPayload(outcome: IncomingEnvelopeOutcome.DeliverDirect) {
        val settings = prefsRepository.settingsFlow.first()
        when (outcome.payloadKind) {
            MeshPayloadKind.TEXT_MSG -> {
                val payload = meshRouter.decodeJson<MeshTextPayload>(outcome.plainJson) ?: return
                chatRepository.ensurePeerChat(
                    peerId = outcome.originPeerId,
                    displayName = payload.senderName.ifBlank { outcome.originName },
                    deviceAddress = "mesh"
                )
                val isChatOpen = activeOpenChatId == outcome.originPeerId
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
                    directPeerIds = activeDirectPeerIds()
                )
                dispatchMeshItems(dispatches)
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

    private suspend fun applyMeshRoomPayload(outcome: IncomingEnvelopeOutcome.DeliverRoom) {
        when (outcome.payloadKind) {
            MeshPayloadKind.GROUP_MSG -> {
                val gm = meshRouter.decodeJson<MeshGroupMessagePayload>(outcome.plainJson) ?: return
                val remoteSenderId = gm.senderId.ifBlank { outcome.originPeerId }
                if (!chatRepository.canRemoteSenderPostInRoom(gm.chatId, remoteSenderId)) {
                    return
                }
                val isChatOpen = activeOpenChatId == gm.chatId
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

    /**
     * Sends a direct message immediately over an active socket (direct or live Mesh relay),
     * or encrypts and queues it in Store-Carry-Forward if the peer is currently unreachable.
     * Returns true if dispatched live over a socket right now, false if queued offline.
     */
    suspend fun sendDirectTextMessage(
        targetPeerId: String,
        message: MessageEntity,
        senderDisplayName: String
    ): Boolean {
        val directSession = activeAuthenticatedSessions().firstOrNull { it.peerId == targetPeerId }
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
            directPeerIds = activeDirectPeerIds(),
            timestamp = message.timestamp,
            persistForCarryForward = true
        )
        dispatchMeshItems(dispatches)
        val hasLiveRelayRoute = _peerReachability.value[targetPeerId]?.kind == com.example.p2p.mesh.PeerLinkKind.RELAY
        return dispatches.isNotEmpty() && hasLiveRelayRoute
    }

    suspend fun sendRoomMessagePacket(packet: P2pPacket.GroupMessage): Boolean {
        val active = activeAuthenticatedSessions()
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
            directPeerIds = activeDirectPeerIds(),
            timestamp = packet.timestamp
        )
        // Only transmit MeshEnvelope to neighbors when we don't also double-send GroupMessage over the same direct hop
        // (Wait: receivers ignore duplicate messageIds because Room insert is REPLACE and MessageDao uses message.id)
        dispatchMeshItems(dispatches)
        return active.isNotEmpty()
    }

    suspend fun sendMeshChatMutation(
        chatId: String,
        isRoom: Boolean,
        packet: P2pPacket
    ) {
        val directSessions = activeAuthenticatedSessions()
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

        val directIds = activeDirectPeerIds()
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
        dispatchMeshItems(dispatches)
    }

    suspend fun sendChatReadReceipt(peerId: String) {
        val direct = activeAuthenticatedSessions().firstOrNull { it.peerId == peerId }
        if (direct != null) {
            sendPacketToSession(direct, P2pPacket.ChatRead)
            return
        }
        if (_peerReachability.value[peerId] != null) {
            val settings = prefsRepository.settingsFlow.first()
            val json = meshRouter.encodeJson(MeshChatReadPayload(localDeviceId, System.currentTimeMillis()))
            val dispatches = meshRouter.enqueueOrCreateDirectEnvelope(
                originName = settings.displayName,
                targetPeerId = peerId,
                chatId = peerId,
                payloadKind = MeshPayloadKind.CHAT_READ,
                plainJson = json,
                directPeerIds = activeDirectPeerIds(),
                persistForCarryForward = false
            )
            dispatchMeshItems(dispatches)
        }
    }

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
                    P2pPacket.AuthChallenge(
                        peerId = localDeviceId,
                        displayName = settings.displayName
                    )
                )
            }
            refreshConnectionState()
        }
    }

    suspend fun approveAndRequestFileDownload(message: MessageEntity): Boolean {
        approvedDownloadIds.add(message.id)
        chatRepository.updateDownloadState(message.id, FileDownloadState.DOWNLOADING)
        val active = activeAuthenticatedSessions()
        if (active.isEmpty()) {
            chatRepository.updateDownloadState(message.id, FileDownloadState.PENDING_APPROVAL)
            approvedDownloadIds.remove(message.id)
            return false
        }
        val req = P2pPacket.FileDownloadRequest(
            messageId = message.id,
            requesterPeerId = localDeviceId
        )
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

    fun getLocalQrShareHint(): QrShareHint {
        val wifi = wifiDirectManager.state.value
        val pk = runCatching { meshIdentityStore.getOrCreateKeyPair().publicKeyBase64 }.getOrDefault("")
        return QrShareHint(
            localPeerId = localDeviceId,
            wifiDeviceName = wifi.localDeviceName,
            wifiMac = wifi.localDeviceAddress,
            lanIp = findLocalShareableLanIp().orEmpty(),
            publicKeyBase64 = pk
        )
    }

    private fun findLocalShareableLanIp(): String? {
        return runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
            var fallbackSiteLocal: String? = null
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        val name = iface.name.lowercase()
                        if (name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan")) {
                            return@runCatching ip
                        }
                        if (fallbackSiteLocal == null) {
                            fallbackSiteLocal = ip
                        }
                    }
                }
            }
            fallbackSiteLocal
        }.getOrNull()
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
        if (cleanIp.isNotBlank() && cleanIp != findLocalShareableLanIp()) {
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

        if (startedDirectIp) {
            return QrConnectOutcome.CONNECTING_DIRECT_IP
        }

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
            activeSessions.forEach { session ->
                sendPacketToSession(session, packet)
            }
        }
    }

    private fun relayToOtherSessions(originSessionId: String, packet: P2pPacket) {
        if (!wifiDirectManager.state.value.isGroupOwner) return
        sessions.values.filter { it.sessionId != originSessionId && !it.socket.isClosed && it.isAuthenticated }
            .forEach { other ->
                sendPacketToSession(other, packet)
            }
    }

    private fun sendPacketToSession(session: ClientSession, packet: P2pPacket) {
        if (session.socket.isClosed) return
        val sent = session.outboundQueue.trySend(packet).isSuccess
        if (!sent) {
            scope.launch {
                runCatching {
                    val payload = P2pJson.encodePacket(packet)
                    synchronized(session.writeLock) {
                        writeLengthPrefixedString(session.output, payload)
                        session.output.flush()
                    }
                }.onFailure {
                    runCatching { session.socket.close() }
                }
            }
        }
    }

    private fun relayFileToOtherSessions(excludeIp: String?, message: MessageEntity, roomChatId: String) {
        val others = sessions.values.filter {
            !it.socket.isClosed && it.isAuthenticated && !it.remoteIp.isNullOrBlank() && it.remoteIp != excludeIp
        }
        val manualSessions = others.filter { it.confirmDownloadRooms }
        val autoIps = others.filter { !it.confirmDownloadRooms }.mapNotNull { it.remoteIp }.distinct()
        if (manualSessions.isNotEmpty()) {
            val file = message.filePath?.let { File(it) }
            if (file != null && file.exists()) {
                val header = buildFileHeader(message, file, roomChatId, message.senderId, message.senderName)
                manualSessions.forEach { sendPacketToSession(it, P2pPacket.FileOffer(header)) }
            }
        }
        if (autoIps.isNotEmpty()) {
            dispatchFileBytesToIps(autoIps, message, roomChatId, message.senderId, message.senderName) {}
        }
    }

    fun sendFileToActivePeer(
        message: MessageEntity,
        targetRoomChatId: String = "",
        targetDirectPeerId: String = "",
        onComplete: (Boolean) -> Unit = {}
    ) {
        val targetSessions = if (targetRoomChatId.isNotBlank()) {
            sessions.values.filter { !it.socket.isClosed && it.isAuthenticated && !it.remoteIp.isNullOrBlank() }
        } else if (targetDirectPeerId.isNotBlank()) {
            sessions.values.filter {
                !it.socket.isClosed && it.isAuthenticated && !it.remoteIp.isNullOrBlank() && it.peerId == targetDirectPeerId
            }
        } else {
            val primaryIp = _connection.value.peerIp?.takeIf { it.isNotBlank() }
            sessions.values.filter {
                !it.socket.isClosed && it.isAuthenticated && !it.remoteIp.isNullOrBlank() &&
                    (primaryIp == null || it.remoteIp == primaryIp)
            }
        }
        if (targetSessions.isEmpty()) {
            onComplete(false)
            return
        }
        val filePath = message.filePath
        val file = if (!filePath.isNullOrBlank()) File(filePath) else null
        if (file == null || !file.exists()) {
            onComplete(false)
            return
        }
        scope.launch {
            val settings = prefsRepository.settingsFlow.first()
            val isRoom = targetRoomChatId.isNotBlank()
            val manualSessions = targetSessions.filter {
                if (isRoom) it.confirmDownloadRooms else it.confirmDownloadPrivate
            }
            val autoIps = targetSessions.filter {
                if (isRoom) !it.confirmDownloadRooms else !it.confirmDownloadPrivate
            }.mapNotNull { it.remoteIp }.distinct()

            var offerSent = false
            if (manualSessions.isNotEmpty()) {
                val header = buildFileHeader(message, file, targetRoomChatId, localDeviceId, settings.displayName)
                manualSessions.forEach { s ->
                    sendPacketToSession(s, P2pPacket.FileOffer(header))
                    offerSent = true
                }
            }

            if (autoIps.isNotEmpty()) {
                dispatchFileBytesToIps(
                    targetIps = autoIps,
                    message = message,
                    targetRoomChatId = targetRoomChatId,
                    senderPeerId = localDeviceId,
                    senderDisplayName = settings.displayName,
                    onComplete = { ok -> onComplete(ok || offerSent) }
                )
            } else {
                chatRepository.updateMessageStatus(
                    message.id,
                    if (offerSent) MessageStatus.SENT else MessageStatus.FAILED
                )
                onComplete(offerSent)
            }
        }
    }

    private fun buildFileHeader(
        message: MessageEntity,
        file: File,
        targetRoomChatId: String,
        senderPeerId: String,
        senderDisplayName: String
    ) = FileTransferHeader(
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
                connectSocketWithP2pFallback(ip, PORT_FILE, 6000).use { socket ->
                    socket.soTimeout = 30_000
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
                    val socket = connectSocketWithP2pFallback(ip, PORT_FILE, 6000)
                    socket.soTimeout = 30_000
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
