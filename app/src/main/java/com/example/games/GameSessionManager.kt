package com.example.games

import com.example.data.local.GameStatsDao
import com.example.data.local.GameStatsEntity
import com.example.data.local.GameStorageDao
import com.example.data.local.InstalledGameEntity
import com.example.data.prefs.UserPreferencesRepository
import com.example.media.PeykSoundEngine
import com.example.p2p.P2pPacket
import com.example.p2p.P2pTransportEngine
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class GameSessionManager(
    internal val transportEngine: P2pTransportEngine,
    private val prefsRepository: UserPreferencesRepository,
    internal val packageManager: PeykGamePackageManager,
    internal val soundEngine: PeykSoundEngine? = null,
    gameStorageDao: GameStorageDao? = null,
    gameStatsDao: GameStatsDao? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sessionMutex = Mutex()
    val storageRepository = GameStorageRepository(gameStorageDao, gameStatsDao)

    internal val _activeSession = MutableStateFlow<ActiveGameSession?>(null)
    val activeSession: StateFlow<ActiveGameSession?> = _activeSession.asStateFlow()

    internal val _incomingInvite = MutableStateFlow<P2pPacket.GameInvite?>(null)
    val incomingInvite: StateFlow<P2pPacket.GameInvite?> = _incomingInvite.asStateFlow()

    internal val _bridgeEvents = MutableSharedFlow<GameBridgeEvent>(extraBufferCapacity = 128)
    val bridgeEvents: SharedFlow<GameBridgeEvent> = _bridgeEvents.asSharedFlow()

    private val _consoleLogs = MutableStateFlow<List<GameConsoleEntry>>(emptyList())
    val consoleLogs: StateFlow<List<GameConsoleEntry>> = _consoleLogs.asStateFlow()

    internal val _telemetry = MutableStateFlow(GameTelemetrySnapshot())
    val telemetry: StateFlow<GameTelemetrySnapshot> = _telemetry.asStateFlow()

    private val outgoingActionSeq = AtomicInteger(0)
    private val consoleSeq = AtomicLong(0)
    internal val privateStateVersions = ConcurrentHashMap<String, Int>()
    internal val lastPrivateStateByPeer = ConcurrentHashMap<String, String>()
    internal val pendingPings = ConcurrentHashMap<String, Long>()
    internal val seenActionIds = LinkedHashSet<String>()
    internal val actionRateLimiter = GameRateLimiter(GameEngineConstants.MAX_ACTIONS_PER_SEC_PER_PEER)
    private val stateRateLimiter = GameRateLimiter(GameEngineConstants.MAX_STATE_BROADCASTS_PER_SEC)

    private var pingJob: Job? = null

    init {
        transportEngine.onReceiveGamePackage = { sessionId, gameId, archiveFile ->
            val active = _activeSession.value
            val pending = _incomingInvite.value
            val expectedChecksum = when {
                active != null && active.sessionId == sessionId && active.gameId == gameId ->
                    active.expectedChecksum.takeIf { it.isNotBlank() }
                pending != null && pending.sessionId == sessionId && pending.gameId == gameId ->
                    pending.checksumSha256.takeIf { it.isNotBlank() }
                else -> null
            }
            if (active != null && active.sessionId == sessionId && active.isHost) {
                Result.success(Unit)
            } else {
                packageManager.installFromArchiveFile(
                    archiveFile = archiveFile,
                    expectedChecksum = expectedChecksum,
                    expectedGameId = gameId
                ).map { }
            }
        }

        scope.launch {
            transportEngine.gameEvents.collect { event ->
                handleSignalingEvent(event)
            }
        }
    }

    private fun startPingLoop() {
        pingJob?.cancel()
        pingJob = scope.launch {
            while (isActive) {
                delay(GameEngineConstants.PING_INTERVAL_MS)
                val s = _activeSession.value ?: continue
                if (s.isLocalOnly || s.isHost || s.hostHasLeft) continue
                val pingId = UUID.randomUUID().toString().take(8)
                val now = System.currentTimeMillis()
                pendingPings[pingId] = now
                if (pendingPings.size > 16) {
                    val oldestKey = pendingPings.entries.minByOrNull { it.value }?.key
                    if (oldestKey != null) pendingPings.remove(oldestKey)
                }
                transportEngine.sendPacketToPeer(
                    s.hostPeerId,
                    P2pPacket.GamePing(sessionId = s.sessionId, pingId = pingId, sentAtMs = now)
                )
            }
        }
    }

    private fun resetSessionTransientState() {
        privateStateVersions.clear()
        lastPrivateStateByPeer.clear()
        pendingPings.clear()
        synchronized(seenActionIds) { seenActionIds.clear() }
        actionRateLimiter.clear()
        stateRateLimiter.clear()
        _consoleLogs.value = emptyList()
        _telemetry.value = GameTelemetrySnapshot()
    }

    fun appendConsoleLog(level: String, source: String, message: String) {
        val entry = GameConsoleEntry(
            id = consoleSeq.incrementAndGet(),
            level = level.uppercase().take(8),
            source = source.take(24),
            message = message.take(500)
        )
        _consoleLogs.update { list ->
            val next = list + entry
            if (next.size > GameEngineConstants.MAX_CONSOLE_LOGS) next.takeLast(GameEngineConstants.MAX_CONSOLE_LOGS) else next
        }
    }

    fun clearConsoleLogs() {
        _consoleLogs.value = emptyList()
    }

    fun updateRendererTelemetry(fps: Int, backend: String, contextLost: Boolean) {
        _telemetry.update { prev ->
            prev.copy(
                fps = fps.coerceIn(0, 240),
                rendererBackend = backend.take(24).ifBlank { prev.rendererBackend },
                webglContextLost = contextLost,
                statePacketsPerSec = stateRateLimiter.countInWindow("host_state"),
                actionPacketsPerSec = actionRateLimiter.countInWindow("all_actions")
            )
        }
    }

    fun updateDisplayPreference(
        orientation: String? = null,
        keepScreenOn: Boolean? = null,
        fullscreen: Boolean? = null
    ) {
        _activeSession.update { sess ->
            sess?.copy(
                orientation = orientation?.lowercase()?.takeIf { it in GameEngineConstants.SUPPORTED_ORIENTATIONS } ?: sess.orientation,
                keepScreenOn = keepScreenOn ?: sess.keepScreenOn,
                fullscreen = fullscreen ?: sess.fullscreen
            )
        }
    }

    private fun leavePreviousNonLocalSession(newSessionId: String? = null) {
        val prev = _activeSession.value ?: return
        if (!prev.isLocalOnly && prev.sessionId != newSessionId) {
            transportEngine.sendPacket(
                P2pPacket.GameLeave(
                    sessionId = prev.sessionId,
                    peerId = transportEngine.localDeviceId
                )
            )
        }
    }

    suspend fun startLocalSession(
        gameId: String,
        gameTitle: String,
        isBuiltIn: Boolean,
        isBotMode: Boolean,
        syncMode: String = "turn_based",
        minPlayers: Int = 2,
        maxPlayers: Int = 4,
        localPlayerCount: Int = 2,
        installedGame: InstalledGameEntity? = null
    ): ActiveGameSession = sessionMutex.withLock {
        leavePreviousNonLocalSession()
        resetSessionTransientState()
        val settings = prefsRepository.settingsFlow.first()
        val myId = "local_p1"
        val minLocalPlayers = if (minPlayers <= 1 && localPlayerCount <= 1) 1 else 2
        val resolvedCount = localPlayerCount.coerceIn(minLocalPlayers, maxPlayers.coerceAtLeast(minLocalPlayers))
        val playersList = buildList {
            add(GamePlayerInfo(myId, settings.displayName, seat = 0, isHost = true, isReady = true))
            val botNames = listOf("عقاب آهنی", "شهاب نقره‌ای", "طوفان آبی")
            for (seat in 1 until resolvedCount) {
                val peerId = if (isBotMode) "bot_ai_$seat" else "local_p${seat + 1}"
                val name = if (isBotMode) {
                    if (resolvedCount == 2) "ربات هوشمند پیک" else botNames.getOrElse(seat - 1) { "ربات $seat" }
                } else {
                    "بازیکن ${seat + 1}"
                }
                add(GamePlayerInfo(peerId, name, seat = seat, isHost = false, isReady = true, isBot = isBotMode))
            }
        }
        val resolvedGame = installedGame ?: if (!isBuiltIn) packageManager.getGame(gameId) else null
        outgoingActionSeq.set(0)
        val session = ActiveGameSession(
            sessionId = "local_${UUID.randomUUID().toString().take(8)}",
            gameId = gameId,
            gameTitle = gameTitle,
            isBuiltIn = isBuiltIn,
            isLocalOnly = true,
            isBotMode = isBotMode,
            myPeerId = myId,
            myName = settings.displayName,
            hostPeerId = myId,
            isHost = true,
            syncMode = resolvedGame?.syncMode ?: syncMode,
            minPlayers = resolvedGame?.minPlayers ?: minPlayers,
            maxPlayers = resolvedGame?.maxPlayers ?: maxPlayers,
            players = playersList,
            turnPeerId = myId,
            installedGame = resolvedGame,
            renderer = resolvedGame?.renderer ?: if (gameId == BUILT_IN_CHESS_ID) "webgl2" else "canvas2d",
            orientation = resolvedGame?.orientation ?: "any",
            fullscreen = resolvedGame?.fullscreen ?: false,
            keepScreenOn = resolvedGame?.keepScreenOn ?: true,
            trustTier = if (isBuiltIn) GameTrustTier.OFFICIAL.name else (resolvedGame?.trustTier ?: GameTrustTier.UNVERIFIED.name)
        )
        _activeSession.value = session
        session
    }

    suspend fun hostMultiplayerSession(
        gameId: String,
        gameTitle: String,
        isBuiltIn: Boolean,
        syncMode: String = "turn_based",
        minPlayers: Int = 2,
        maxPlayers: Int = 4,
        chatId: String = "",
        installedGame: InstalledGameEntity? = null
    ): ActiveGameSession = sessionMutex.withLock {
        leavePreviousNonLocalSession()
        resetSessionTransientState()
        val settings = prefsRepository.settingsFlow.first()
        val myId = transportEngine.localDeviceId
        val sessionId = "game_${UUID.randomUUID().toString().take(10)}"
        val resolvedGame = installedGame ?: if (!isBuiltIn) packageManager.getGame(gameId) else null
        outgoingActionSeq.set(0)
        val session = ActiveGameSession(
            sessionId = sessionId,
            gameId = gameId,
            gameTitle = gameTitle,
            isBuiltIn = isBuiltIn,
            isLocalOnly = false,
            isBotMode = false,
            myPeerId = myId,
            myName = settings.displayName,
            hostPeerId = myId,
            isHost = true,
            syncMode = resolvedGame?.syncMode ?: syncMode,
            minPlayers = resolvedGame?.minPlayers ?: minPlayers,
            maxPlayers = resolvedGame?.maxPlayers ?: maxPlayers,
            players = listOf(
                GamePlayerInfo(
                    peerId = myId,
                    name = settings.displayName,
                    seat = 0,
                    isHost = true,
                    isReady = true
                )
            ),
            turnPeerId = myId,
            transferStatusMessage = if (transportEngine.connection.value.isSocketConnected) {
                "دعوت‌نامه بازی ارسال شد؛ در انتظار پیوستن بازیکن..."
            } else {
                "هشدار: دستگاه دیگری از طریق Wi-Fi Direct متصل نیست."
            },
            installedGame = resolvedGame,
            renderer = resolvedGame?.renderer ?: if (gameId == BUILT_IN_CHESS_ID) "webgl2" else "canvas2d",
            orientation = resolvedGame?.orientation ?: "any",
            fullscreen = resolvedGame?.fullscreen ?: false,
            keepScreenOn = resolvedGame?.keepScreenOn ?: true,
            trustTier = if (isBuiltIn) GameTrustTier.OFFICIAL.name else (resolvedGame?.trustTier ?: GameTrustTier.UNVERIFIED.name)
        )
        _activeSession.value = session

        if (transportEngine.connection.value.isSocketConnected) {
            soundEngine?.playGameInviteSent()
            transportEngine.sendPacket(
                P2pPacket.GameInvite(
                    sessionId = sessionId,
                    gameId = gameId,
                    gameTitle = gameTitle,
                    isBuiltIn = isBuiltIn,
                    checksumSha256 = resolvedGame?.checksumSha256.orEmpty(),
                    minPlayers = session.minPlayers,
                    maxPlayers = session.maxPlayers,
                    hostPeerId = myId,
                    hostName = settings.displayName,
                    chatId = chatId
                )
            )
        }
        session
    }

    suspend fun acceptIncomingInvite(invite: P2pPacket.GameInvite): ActiveGameSession = sessionMutex.withLock {
        leavePreviousNonLocalSession(invite.sessionId)
        resetSessionTransientState()
        _incomingInvite.value = null
        soundEngine?.stopGameInviteTone()
        val settings = prefsRepository.settingsFlow.first()
        val myId = transportEngine.localDeviceId
        outgoingActionSeq.set(0)

        val installed = if (!invite.isBuiltIn) packageManager.getGame(invite.gameId) else null
        val hasValidPackage = invite.isBuiltIn || (
            installed != null &&
                (invite.checksumSha256.isBlank() || installed.checksumSha256.equals(invite.checksumSha256, ignoreCase = true))
            )

        val session = ActiveGameSession(
            sessionId = invite.sessionId,
            gameId = invite.gameId,
            gameTitle = invite.gameTitle,
            isBuiltIn = invite.isBuiltIn,
            isLocalOnly = false,
            isBotMode = false,
            myPeerId = myId,
            myName = settings.displayName,
            hostPeerId = invite.hostPeerId,
            isHost = false,
            syncMode = installed?.syncMode ?: "turn_based",
            minPlayers = invite.minPlayers,
            maxPlayers = invite.maxPlayers,
            players = listOf(
                GamePlayerInfo(invite.hostPeerId, invite.hostName, seat = 0, isHost = true, isReady = true),
                GamePlayerInfo(myId, settings.displayName, seat = 1, isHost = false, isReady = hasValidPackage)
            ),
            turnPeerId = invite.hostPeerId,
            isTransferringPackage = !hasValidPackage,
            transferStatusMessage = if (!hasValidPackage) {
                "در حال دریافت و نصب خودکار بسته بازی از ${invite.hostName}..."
            } else {
                null
            },
            expectedChecksum = invite.checksumSha256,
            installedGame = if (hasValidPackage) installed else null,
            renderer = installed?.renderer ?: if (invite.gameId == BUILT_IN_CHESS_ID) "webgl2" else "canvas2d",
            orientation = installed?.orientation ?: "any",
            fullscreen = installed?.fullscreen ?: false,
            keepScreenOn = installed?.keepScreenOn ?: true,
            trustTier = if (invite.isBuiltIn) GameTrustTier.OFFICIAL.name else (installed?.trustTier ?: GameTrustTier.UNVERIFIED.name)
        )
        _activeSession.value = session
        startPingLoop()

        transportEngine.sendPacketToPeer(
            invite.hostPeerId,
            P2pPacket.GameJoin(
                sessionId = invite.sessionId,
                peerId = myId,
                peerName = settings.displayName,
                hasGamePackage = hasValidPackage
            )
        )

        if (!hasValidPackage) {
            transportEngine.sendPacketToPeer(
                invite.hostPeerId,
                P2pPacket.GamePackageRequest(
                    sessionId = invite.sessionId,
                    gameId = invite.gameId,
                    requesterPeerId = myId
                )
            )
        } else {
            soundEngine?.playGameConnected()
            transportEngine.sendPacketToPeer(
                invite.hostPeerId,
                P2pPacket.GameReady(
                    sessionId = invite.sessionId,
                    peerId = myId,
                    peerName = settings.displayName
                )
            )
        }
        session
    }

    fun dismissOrRejectInvite(invite: P2pPacket.GameInvite) {
        if (_incomingInvite.value?.sessionId == invite.sessionId) {
            _incomingInvite.value = null
            soundEngine?.stopGameInviteTone()
        }
        transportEngine.sendPacketToPeer(
            invite.hostPeerId,
            P2pPacket.GameLeave(
                sessionId = invite.sessionId,
                peerId = transportEngine.localDeviceId
            )
        )
    }

    fun sendAction(payloadJson: String, reliable: Boolean = true) {
        val session = _activeSession.value ?: return
        val maxBytes = if (reliable) GameEngineConstants.MAX_ACTION_BYTES else GameEngineConstants.MAX_FAST_ACTION_BYTES
        if (GameUtf8.exceedsLimit(payloadJson, maxBytes)) {
            appendConsoleLog("WARN", "Bridge", "حجم اکشن ارسالی از سقف مجاز ($maxBytes بایت) بیشتر است.")
            return
        }
        val seq = outgoingActionSeq.incrementAndGet()
        val actionId = "ga_${UUID.randomUUID().toString().take(10)}"
        actionRateLimiter.allow("all_actions")
        if (session.isLocalOnly || session.isHost) {
            scope.launch {
                _bridgeEvents.emit(
                    GameBridgeEvent.Action(
                        senderPeerId = session.myPeerId,
                        senderName = session.myName,
                        seq = seq,
                        payloadJson = payloadJson,
                        actionId = actionId,
                        reliable = reliable
                    )
                )
            }
            if (session.isHost && !session.isLocalOnly) {
                transportEngine.sendPacket(
                    P2pPacket.GameAction(
                        sessionId = session.sessionId,
                        senderPeerId = session.myPeerId,
                        senderName = session.myName,
                        seq = seq,
                        payloadJson = payloadJson,
                        actionId = actionId,
                        reliable = reliable,
                        timestamp = System.currentTimeMillis()
                    )
                )
            }
        } else {
            transportEngine.sendPacketToPeer(
                session.hostPeerId,
                P2pPacket.GameAction(
                    sessionId = session.sessionId,
                    senderPeerId = session.myPeerId,
                    senderName = session.myName,
                    seq = seq,
                    payloadJson = payloadJson,
                    actionId = actionId,
                    reliable = reliable,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    fun broadcastState(turnPeerId: String, stateJson: String, force: Boolean = false) {
        val current = _activeSession.value ?: return
        if (!current.isHost) {
            appendConsoleLog("WARN", "Security", "فقط میزبان مجاز به انتشار وضعیت عمومی بازی است.")
            return
        }
        val bytes = GameUtf8.byteLength(stateJson)
        if (bytes > GameEngineConstants.MAX_STATE_BYTES) {
            appendConsoleLog("ERROR", "Bridge", "حجم وضعیت بازی ($bytes بایت) از سقف مجاز ۱۲۸KB بیشتر است.")
            return
        }
        if (!force && !stateRateLimiter.allow("host_state")) return
        if (force) stateRateLimiter.allow("host_state")
        val nextVer = current.stateVersion + 1
        _activeSession.update {
            it?.copy(stateVersion = nextVer, turnPeerId = turnPeerId, stateJson = stateJson, endedSummary = null)
        }
        _telemetry.update { it.copy(lastStateBytes = bytes, statePacketsPerSec = stateRateLimiter.countInWindow("host_state")) }
        scope.launch {
            _bridgeEvents.emit(GameBridgeEvent.State(nextVer, turnPeerId, stateJson))
        }
        if (!current.isLocalOnly) {
            transportEngine.sendPacket(
                P2pPacket.GameState(
                    sessionId = current.sessionId,
                    version = nextVer,
                    turnPeerId = turnPeerId,
                    stateJson = stateJson,
                    isPatch = false,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    fun sendStatePatch(turnPeerId: String, patchJson: String) {
        val current = _activeSession.value ?: return
        if (!current.isHost) return
        val bytes = GameUtf8.byteLength(patchJson)
        if (bytes > GameEngineConstants.MAX_PATCH_BYTES) {
            appendConsoleLog("WARN", "Bridge", "حجم State Patch از سقف ۳۲KB بیشتر است.")
            return
        }
        if (!stateRateLimiter.allow("host_state")) return
        val nextVer = current.stateVersion + 1
        _activeSession.update {
            it?.copy(stateVersion = nextVer, turnPeerId = turnPeerId, endedSummary = null)
        }
        _telemetry.update { it.copy(lastStateBytes = bytes, statePacketsPerSec = stateRateLimiter.countInWindow("host_state")) }
        scope.launch {
            _bridgeEvents.emit(GameBridgeEvent.StatePatch(nextVer, turnPeerId, patchJson))
        }
        if (!current.isLocalOnly) {
            transportEngine.sendPacket(
                P2pPacket.GameState(
                    sessionId = current.sessionId,
                    version = nextVer,
                    turnPeerId = turnPeerId,
                    stateJson = patchJson,
                    isPatch = true,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    fun sendPrivateState(targetPeerId: String, stateJson: String) {
        val current = _activeSession.value ?: return
        if (!current.isHost) {
            appendConsoleLog("WARN", "Security", "فقط میزبان مجاز به ارسال وضعیت خصوصی است.")
            return
        }
        if (GameUtf8.exceedsLimit(stateJson, GameEngineConstants.MAX_PRIVATE_STATE_BYTES)) {
            appendConsoleLog("ERROR", "Bridge", "حجم وضعیت خصوصی از سقف ۶۴KB بیشتر است.")
            return
        }
        if (current.players.none { it.peerId == targetPeerId }) {
            appendConsoleLog("WARN", "Bridge", "بازیکن مقصد در اتاق بازی حضور ندارد.")
            return
        }
        val nextVer = (privateStateVersions[targetPeerId] ?: 0) + 1
        privateStateVersions[targetPeerId] = nextVer
        lastPrivateStateByPeer[targetPeerId] = stateJson
        if (targetPeerId == current.myPeerId) {
            scope.launch {
                _bridgeEvents.emit(GameBridgeEvent.PrivateState(nextVer, stateJson))
            }
        } else if (!current.isLocalOnly) {
            transportEngine.sendPacketToPeer(
                targetPeerId,
                P2pPacket.GamePrivateState(
                    sessionId = current.sessionId,
                    targetPeerId = targetPeerId,
                    version = nextVer,
                    stateJson = stateJson,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    fun setLocalReady(isReady: Boolean) {
        val current = _activeSession.value ?: return
        _activeSession.update { sess ->
            sess?.copy(
                players = sess.players.map {
                    if (it.peerId == sess.myPeerId) it.copy(isReady = isReady) else it
                }
            )
        }
        if (!current.isLocalOnly && !current.isHost && isReady) {
            transportEngine.sendPacketToPeer(
                current.hostPeerId,
                P2pPacket.GameReady(sessionId = current.sessionId, peerId = current.myPeerId, peerName = current.myName)
            )
        }
    }

    fun requestRematch() {
        val current = _activeSession.value ?: return
        if (current.isHost || current.isLocalOnly) {
            scope.launch {
                _bridgeEvents.emit(GameBridgeEvent.RematchRequested(current.myPeerId, current.myName))
            }
        } else {
            transportEngine.sendPacketToPeer(
                current.hostPeerId,
                P2pPacket.GameRematchRequest(
                    sessionId = current.sessionId,
                    requesterPeerId = current.myPeerId,
                    requesterName = current.myName
                )
            )
        }
    }

    fun requestSync() {
        val current = _activeSession.value ?: return
        if (current.isLocalOnly || current.isHost) return
        transportEngine.sendPacketToPeer(
            current.hostPeerId,
            P2pPacket.GameSyncRequest(
                sessionId = current.sessionId,
                requesterPeerId = current.myPeerId,
                knownVersion = current.stateVersion
            )
        )
    }

    fun finishGame(winnerPeerId: String, winnerName: String, summaryText: String, scoresJson: String = "{}") {
        val current = _activeSession.value ?: return
        if (!current.isHost && !current.isLocalOnly) {
            appendConsoleLog("WARN", "Security", "فقط میزبان مجاز به ثبت پایان رسمی بازی است.")
            return
        }
        val nextVer = current.stateVersion + 1
        val summary = GameResultSummary(winnerPeerId, winnerName, summaryText, scoresJson)
        _activeSession.update { it?.copy(endedSummary = summary, stateVersion = nextVer) }
        scope.launch {
            recordMatchStats(current, winnerPeerId, winnerName, scoresJson)
            _bridgeEvents.emit(GameBridgeEvent.Ended(winnerPeerId, winnerName, summaryText, scoresJson))
        }
        if (!current.isLocalOnly) {
            transportEngine.sendPacket(
                P2pPacket.GameEnd(
                    sessionId = current.sessionId,
                    winnerPeerId = winnerPeerId,
                    winnerName = winnerName,
                    summaryText = summaryText,
                    scoresJson = scoresJson,
                    version = nextVer
                )
            )
        }
    }

    suspend fun getGameStats(gameId: String): GameStatsEntity = storageRepository.getStats(gameId)

    fun clearEndedSummary() {
        _activeSession.update { it?.copy(endedSummary = null) }
    }

    fun retryPackageRequest() {
        val current = _activeSession.value ?: return
        if (current.isHost || current.isBuiltIn || current.isLocalOnly || current.hostHasLeft) return
        _activeSession.update {
            it?.copy(
                isTransferringPackage = true,
                transferStatusMessage = "در حال درخواست مجدد بسته بازی از میزبان..."
            )
        }
        transportEngine.sendPacketToPeer(
            current.hostPeerId,
            P2pPacket.GamePackageRequest(
                sessionId = current.sessionId,
                gameId = current.gameId,
                requesterPeerId = current.myPeerId
            )
        )
    }

    fun leaveSession() {
        pingJob?.cancel()
        pingJob = null
        val current = _activeSession.value
        _activeSession.value = null
        resetSessionTransientState()
        if (current != null && !current.isLocalOnly) {
            transportEngine.sendPacket(
                P2pPacket.GameLeave(sessionId = current.sessionId, peerId = transportEngine.localDeviceId)
            )
        }
    }
}
