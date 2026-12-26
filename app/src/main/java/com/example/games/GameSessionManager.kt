package com.example.games

import com.example.data.local.GameStatsDao
import com.example.data.local.GameStatsEntity
import com.example.data.local.GameStorageDao
import com.example.data.local.InstalledGameEntity
import com.example.data.prefs.UserPreferencesRepository
import com.example.media.PeykSoundEngine
import com.example.p2p.GameSignalingEvent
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
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class GamePlayerInfo(
    val peerId: String,
    val name: String,
    val seat: Int,
    val isHost: Boolean,
    val isReady: Boolean = true,
    val isBot: Boolean = false,
    val isDisconnected: Boolean = false
)

data class GameResultSummary(
    val winnerPeerId: String,
    val winnerName: String,
    val summaryText: String,
    val scoresJson: String = "{}"
)

sealed interface GameBridgeEvent {
    data class PlayerJoined(val player: GamePlayerInfo) : GameBridgeEvent
    data class Action(
        val senderPeerId: String,
        val senderName: String,
        val seq: Int,
        val payloadJson: String,
        val actionId: String = "",
        val reliable: Boolean = true
    ) : GameBridgeEvent
    data class ActionAck(
        val actionId: String,
        val seq: Int,
        val accepted: Boolean,
        val reason: String
    ) : GameBridgeEvent
    data class State(
        val version: Int,
        val turnPeerId: String,
        val stateJson: String
    ) : GameBridgeEvent
    data class StatePatch(
        val version: Int,
        val turnPeerId: String,
        val patchJson: String
    ) : GameBridgeEvent
    data class PrivateState(
        val version: Int,
        val stateJson: String
    ) : GameBridgeEvent
    data class PingUpdated(val rttMs: Int) : GameBridgeEvent
    data class RematchRequested(val requesterPeerId: String, val requesterName: String) : GameBridgeEvent
    data class PlayerDisconnected(val peerId: String) : GameBridgeEvent
    data class PlayerReconnected(val peerId: String) : GameBridgeEvent
    data class Ended(
        val winnerPeerId: String,
        val winnerName: String,
        val summaryText: String,
        val scoresJson: String
    ) : GameBridgeEvent
    data class PlayerLeft(val peerId: String) : GameBridgeEvent
}

data class ActiveGameSession(
    val sessionId: String,
    val gameId: String,
    val gameTitle: String,
    val isBuiltIn: Boolean,
    val isLocalOnly: Boolean,
    val isBotMode: Boolean,
    val myPeerId: String,
    val myName: String,
    val hostPeerId: String,
    val isHost: Boolean,
    val syncMode: String,
    val minPlayers: Int,
    val maxPlayers: Int,
    val players: List<GamePlayerInfo>,
    val stateVersion: Int = 0,
    val turnPeerId: String = "",
    val stateJson: String = "{}",
    val endedSummary: GameResultSummary? = null,
    val isTransferringPackage: Boolean = false,
    val transferStatusMessage: String? = null,
    val hostHasLeft: Boolean = false,
    val isHostReconnecting: Boolean = false,
    val expectedChecksum: String = "",
    val installedGame: InstalledGameEntity? = null,
    // Engine V2 live session properties
    val renderer: String = "canvas2d",
    val orientation: String = "any",
    val fullscreen: Boolean = false,
    val keepScreenOn: Boolean = true,
    val trustTier: String = "UNVERIFIED",
    val rttMs: Int = -1
)

class GameSessionManager(
    private val transportEngine: P2pTransportEngine,
    private val prefsRepository: UserPreferencesRepository,
    private val packageManager: PeykGamePackageManager,
    private val soundEngine: PeykSoundEngine? = null,
    gameStorageDao: GameStorageDao? = null,
    gameStatsDao: GameStatsDao? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sessionMutex = Mutex()
    val storageRepository = GameStorageRepository(gameStorageDao, gameStatsDao)

    private val _activeSession = MutableStateFlow<ActiveGameSession?>(null)
    val activeSession: StateFlow<ActiveGameSession?> = _activeSession.asStateFlow()

    private val _incomingInvite = MutableStateFlow<P2pPacket.GameInvite?>(null)
    val incomingInvite: StateFlow<P2pPacket.GameInvite?> = _incomingInvite.asStateFlow()

    private val _bridgeEvents = MutableSharedFlow<GameBridgeEvent>(extraBufferCapacity = 128)
    val bridgeEvents: SharedFlow<GameBridgeEvent> = _bridgeEvents.asSharedFlow()

    private val _consoleLogs = MutableStateFlow<List<GameConsoleEntry>>(emptyList())
    val consoleLogs: StateFlow<List<GameConsoleEntry>> = _consoleLogs.asStateFlow()

    private val _telemetry = MutableStateFlow(GameTelemetrySnapshot())
    val telemetry: StateFlow<GameTelemetrySnapshot> = _telemetry.asStateFlow()

    private val outgoingActionSeq = AtomicInteger(0)
    private val consoleSeq = AtomicLong(0)
    private val privateStateVersions = ConcurrentHashMap<String, Int>()
    private val lastPrivateStateByPeer = ConcurrentHashMap<String, String>()
    private val pendingPings = ConcurrentHashMap<String, Long>()
    private val seenActionIds = LinkedHashSet<String>()
    private val actionRateLimiter = GameRateLimiter(GameEngineConstants.MAX_ACTIONS_PER_SEC_PER_PEER)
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
            renderer = resolvedGame?.renderer ?: if (gameId == BUILT_IN_CHESS_ID || gameId == BUILT_IN_LIGHT_WARS_AR_ID || gameId == BUILT_IN_LASERTAG_AR_ID) "webgl2" else "canvas2d",
            orientation = resolvedGame?.orientation ?: if (gameId == BUILT_IN_LIGHT_WARS_AR_ID || gameId == BUILT_IN_LASERTAG_AR_ID) "portrait" else "any",
            fullscreen = resolvedGame?.fullscreen ?: (gameId == BUILT_IN_LIGHT_WARS_AR_ID || gameId == BUILT_IN_LASERTAG_AR_ID),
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
            renderer = resolvedGame?.renderer ?: if (gameId == BUILT_IN_CHESS_ID || gameId == BUILT_IN_LIGHT_WARS_AR_ID || gameId == BUILT_IN_LASERTAG_AR_ID) "webgl2" else "canvas2d",
            orientation = resolvedGame?.orientation ?: if (gameId == BUILT_IN_LIGHT_WARS_AR_ID || gameId == BUILT_IN_LASERTAG_AR_ID) "portrait" else "any",
            fullscreen = resolvedGame?.fullscreen ?: (gameId == BUILT_IN_LIGHT_WARS_AR_ID || gameId == BUILT_IN_LASERTAG_AR_ID),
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
        if (!force && !stateRateLimiter.allow("host_state")) {
            return
        }
        if (force) stateRateLimiter.allow("host_state")
        val nextVer = current.stateVersion + 1
        _activeSession.update {
            it?.copy(
                stateVersion = nextVer,
                turnPeerId = turnPeerId,
                stateJson = stateJson,
                endedSummary = null
            )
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

    /**
     * Sends confidential per-player state (e.g. secret cards, Mafia/Spy role, Battleship grid)
     * strictly unicast to [targetPeerId] — never relayed or broadcast to other players.
     */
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
                P2pPacket.GameReady(
                    sessionId = current.sessionId,
                    peerId = current.myPeerId,
                    peerName = current.myName
                )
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

    private suspend fun recordMatchStats(
        session: ActiveGameSession,
        winnerPeerId: String,
        winnerName: String,
        scoresJson: String
    ) {
        val isDraw = winnerPeerId.isBlank() || winnerPeerId.equals("draw", ignoreCase = true)
        val isWin = !isDraw && winnerPeerId == session.myPeerId
        val myScore = runCatching {
            val obj = JSONObject(scoresJson)
            if (obj.has(session.myPeerId)) obj.optInt(session.myPeerId) else null
        }.getOrNull()
        storageRepository.recordMatchResult(
            gameId = session.gameId,
            isWin = isWin,
            isDraw = isDraw,
            myScore = myScore,
            winnerName = winnerName
        )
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
                P2pPacket.GameLeave(
                    sessionId = current.sessionId,
                    peerId = transportEngine.localDeviceId
                )
            )
        }
    }

    private suspend fun handleSignalingEvent(event: GameSignalingEvent) {
        when (event) {
            is GameSignalingEvent.InviteReceived -> {
                val authHost = event.fromPeerId.trim()
                if (authHost.isEmpty() || authHost != event.invite.hostPeerId.trim()) return
                if (authHost == transportEngine.localDeviceId) return
                if (_activeSession.value?.sessionId == event.invite.sessionId) return
                _incomingInvite.value = event.invite
                soundEngine?.startIncomingGameRingtone()
            }

            is GameSignalingEvent.JoinReceived -> {
                val p = event.packet
                val authPeerId = event.fromPeerId.ifBlank { p.peerId }
                if (authPeerId == transportEngine.localDeviceId) return
                val current = _activeSession.value ?: return
                if (current.sessionId != p.sessionId) return

                val existing = current.players.firstOrNull { it.peerId == authPeerId }
                if (existing == null && current.players.size < current.maxPlayers) {
                    val newPlayer = GamePlayerInfo(
                        peerId = authPeerId,
                        name = p.peerName.ifBlank { "بازیکن" },
                        seat = current.players.size,
                        isHost = false,
                        isReady = p.hasGamePackage
                    )
                    _activeSession.update { sess ->
                        sess?.copy(
                            players = sess.players + newPlayer,
                            transferStatusMessage = if (!p.hasGamePackage && sess.isHost) {
                                "در حال ارسال خودکار بسته بازی به ${newPlayer.name}..."
                            } else {
                                "${newPlayer.name} وارد بازی شد"
                            }
                        )
                    }
                    soundEngine?.playGameConnected()
                    _bridgeEvents.emit(GameBridgeEvent.PlayerJoined(newPlayer))
                } else if (existing != null && existing.isDisconnected) {
                    _activeSession.update { sess ->
                        sess?.copy(
                            players = sess.players.map {
                                if (it.peerId == authPeerId) it.copy(isDisconnected = false, isReady = p.hasGamePackage) else it
                            },
                            transferStatusMessage = "${existing.name} دوباره متصل شد"
                        )
                    }
                    _bridgeEvents.emit(GameBridgeEvent.PlayerReconnected(authPeerId))
                }

                if (current.isHost) {
                    if (!p.hasGamePackage && !current.isBuiltIn) {
                        val game = current.installedGame ?: packageManager.getGame(current.gameId)
                        val archive = game?.let { packageManager.getArchiveFile(it) }
                        if (archive != null) {
                            transportEngine.sendGamePackageToPeer(
                                targetPeerId = authPeerId,
                                gameSessionId = current.sessionId,
                                gameId = current.gameId,
                                archiveFile = archive
                            ) { ok ->
                                _activeSession.update { sess ->
                                    if (sess?.sessionId != current.sessionId) sess else sess.copy(
                                        transferStatusMessage = if (ok) {
                                            "بسته بازی برای ${p.peerName} ارسال شد"
                                        } else {
                                            "ارسال خودکار بسته بازی به ${p.peerName} ناموفق بود"
                                        }
                                    )
                                }
                            }
                        }
                    } else {
                        pushSnapshotToPeer(current, authPeerId)
                    }
                }
            }

            is GameSignalingEvent.PackageRequested -> {
                val req = event.packet
                val authPeerId = event.fromPeerId.ifBlank { req.requesterPeerId }
                if (authPeerId == transportEngine.localDeviceId) return
                val current = _activeSession.value ?: return
                if (current.sessionId != req.sessionId || current.isBuiltIn || !current.isHost) return

                val game = current.installedGame ?: packageManager.getGame(req.gameId) ?: return
                val archive = packageManager.getArchiveFile(game) ?: return
                transportEngine.sendGamePackageToPeer(
                    targetPeerId = authPeerId,
                    gameSessionId = current.sessionId,
                    gameId = game.gameId,
                    archiveFile = archive
                )
            }

            is GameSignalingEvent.PackageInstalled -> {
                val current = _activeSession.value ?: return
                if (current.sessionId != event.sessionId) return
                if (event.success) {
                    val game = packageManager.getGame(event.gameId)
                    _activeSession.update { sess ->
                        sess?.copy(
                            isTransferringPackage = false,
                            transferStatusMessage = null,
                            syncMode = game?.syncMode ?: sess.syncMode,
                            renderer = game?.renderer ?: sess.renderer,
                            orientation = game?.orientation ?: sess.orientation,
                            fullscreen = game?.fullscreen ?: sess.fullscreen,
                            keepScreenOn = game?.keepScreenOn ?: sess.keepScreenOn,
                            trustTier = game?.trustTier ?: sess.trustTier,
                            installedGame = game ?: sess.installedGame,
                            players = sess.players.map {
                                if (it.peerId == sess.myPeerId) it.copy(isReady = true) else it
                            }
                        )
                    }
                    transportEngine.sendPacketToPeer(
                        current.hostPeerId,
                        P2pPacket.GameReady(
                            sessionId = current.sessionId,
                            peerId = current.myPeerId,
                            peerName = current.myName
                        )
                    )
                } else {
                    _activeSession.update { sess ->
                        sess?.copy(
                            isTransferringPackage = false,
                            transferStatusMessage = event.errorMessage ?: "خطا در نصب بسته بازی دریافتی"
                        )
                    }
                }
            }

            is GameSignalingEvent.ReadyReceived -> {
                val p = event.packet
                val authPeerId = event.fromPeerId.ifBlank { p.peerId }
                if (authPeerId == transportEngine.localDeviceId) return
                val current = _activeSession.value ?: return
                if (current.sessionId != p.sessionId) return
                _activeSession.update { sess ->
                    sess?.copy(
                        players = sess.players.map {
                            if (it.peerId == authPeerId) it.copy(isReady = true, isDisconnected = false) else it
                        },
                        transferStatusMessage = "${p.peerName} آماده بازی است"
                    )
                }
                soundEngine?.playGameConnected()
                if (current.isHost) {
                    pushSnapshotToPeer(current, authPeerId)
                }
            }

            is GameSignalingEvent.ActionReceived -> {
                val p = event.packet
                val authPeerId = event.fromPeerId.ifBlank { p.senderPeerId }
                if (authPeerId == transportEngine.localDeviceId) return
                val current = _activeSession.value ?: return
                if (current.sessionId != p.sessionId) return
                if (current.players.none { it.peerId == authPeerId }) {
                    if (current.isHost && p.actionId.isNotBlank() && p.reliable) {
                        transportEngine.sendPacketToPeer(
                            authPeerId,
                            P2pPacket.GameActionAck(p.sessionId, p.actionId, p.seq, false, "NOT_MEMBER")
                        )
                    }
                    return
                }
                val maxBytes = if (p.reliable) GameEngineConstants.MAX_ACTION_BYTES else GameEngineConstants.MAX_FAST_ACTION_BYTES
                if (GameUtf8.exceedsLimit(p.payloadJson, maxBytes)) {
                    if (current.isHost && p.actionId.isNotBlank() && p.reliable) {
                        transportEngine.sendPacketToPeer(
                            authPeerId,
                            P2pPacket.GameActionAck(p.sessionId, p.actionId, p.seq, false, "TOO_LARGE")
                        )
                    }
                    return
                }
                if (!actionRateLimiter.allow(authPeerId)) {
                    return
                }
                actionRateLimiter.allow("all_actions")
                val dedupKey = "$authPeerId:${p.actionId.ifBlank { "seq_${p.seq}" }}"
                if (p.reliable) {
                    val isDup = synchronized(seenActionIds) {
                        if (dedupKey in seenActionIds) true else {
                            seenActionIds.add(dedupKey)
                            while (seenActionIds.size > GameEngineConstants.MAX_SEEN_ACTION_IDS) {
                                val it = seenActionIds.iterator()
                                if (it.hasNext()) { it.next(); it.remove() }
                            }
                            false
                        }
                    }
                    if (isDup) {
                        if (current.isHost && p.actionId.isNotBlank()) {
                            transportEngine.sendPacketToPeer(
                                authPeerId,
                                P2pPacket.GameActionAck(p.sessionId, p.actionId, p.seq, true, "DUPLICATE_ACK")
                            )
                        }
                        return
                    }
                }
                if (current.isHost && p.actionId.isNotBlank() && p.reliable) {
                    transportEngine.sendPacketToPeer(
                        authPeerId,
                        P2pPacket.GameActionAck(p.sessionId, p.actionId, p.seq, true, "ACCEPTED")
                    )
                }
                val displayName = current.players.firstOrNull { it.peerId == authPeerId }?.name ?: p.senderName
                _bridgeEvents.emit(
                    GameBridgeEvent.Action(
                        senderPeerId = authPeerId,
                        senderName = displayName,
                        seq = p.seq,
                        payloadJson = p.payloadJson,
                        actionId = p.actionId,
                        reliable = p.reliable
                    )
                )
            }

            is GameSignalingEvent.ActionAckReceived -> {
                val p = event.packet
                val current = _activeSession.value ?: return
                if (current.sessionId != p.sessionId) return
                if (event.fromPeerId.isNotBlank() && event.fromPeerId != current.hostPeerId) return
                _bridgeEvents.emit(GameBridgeEvent.ActionAck(p.actionId, p.seq, p.accepted, p.reason))
            }

            is GameSignalingEvent.StateReceived -> {
                val p = event.packet
                val current = _activeSession.value ?: return
                if (current.sessionId != p.sessionId || current.isHost) return
                if (event.fromPeerId.isNotBlank() && event.fromPeerId != current.hostPeerId) return
                if (p.version <= current.stateVersion) return
                val maxAllowed = if (p.isPatch) GameEngineConstants.MAX_PATCH_BYTES else GameEngineConstants.MAX_STATE_BYTES
                if (GameUtf8.exceedsLimit(p.stateJson, maxAllowed)) return
                _telemetry.update { it.copy(lastStateBytes = GameUtf8.byteLength(p.stateJson)) }
                if (p.isPatch) {
                    _activeSession.update { sess ->
                        sess?.copy(stateVersion = p.version, turnPeerId = p.turnPeerId, endedSummary = null)
                    }
                    _bridgeEvents.emit(GameBridgeEvent.StatePatch(p.version, p.turnPeerId, p.stateJson))
                } else {
                    _activeSession.update { sess ->
                        sess?.copy(
                            stateVersion = p.version,
                            turnPeerId = p.turnPeerId,
                            stateJson = p.stateJson,
                            endedSummary = null,
                            isHostReconnecting = false
                        )
                    }
                    _bridgeEvents.emit(GameBridgeEvent.State(p.version, p.turnPeerId, p.stateJson))
                }
            }

            is GameSignalingEvent.PrivateStateReceived -> {
                val p = event.packet
                val current = _activeSession.value ?: return
                if (current.sessionId != p.sessionId || current.isHost) return
                if (event.fromPeerId != current.hostPeerId) return
                if (p.targetPeerId != current.myPeerId) return
                if (GameUtf8.exceedsLimit(p.stateJson, GameEngineConstants.MAX_PRIVATE_STATE_BYTES)) return
                _bridgeEvents.emit(GameBridgeEvent.PrivateState(p.version, p.stateJson))
            }

            is GameSignalingEvent.SyncRequested -> {
                val p = event.packet
                val current = _activeSession.value ?: return
                if (current.sessionId != p.sessionId || !current.isHost) return
                val authPeerId = event.fromPeerId.ifBlank { p.requesterPeerId }
                if (current.players.none { it.peerId == authPeerId }) return
                pushSnapshotToPeer(current, authPeerId)
            }

            is GameSignalingEvent.PingReceived -> {
                val p = event.packet
                val current = _activeSession.value ?: return
                if (current.sessionId != p.sessionId) return
                transportEngine.sendPacketToPeer(
                    event.fromPeerId,
                    P2pPacket.GamePong(sessionId = p.sessionId, pingId = p.pingId, sentAtMs = p.sentAtMs)
                )
            }

            is GameSignalingEvent.PongReceived -> {
                val p = event.packet
                val current = _activeSession.value ?: return
                if (current.sessionId != p.sessionId) return
                val sentAt = pendingPings.remove(p.pingId) ?: return
                val rtt = (System.currentTimeMillis() - sentAt).coerceIn(0L, 9_999L).toInt()
                _activeSession.update { it?.copy(rttMs = rtt, isHostReconnecting = false) }
                _bridgeEvents.emit(GameBridgeEvent.PingUpdated(rtt))
            }

            is GameSignalingEvent.RematchRequested -> {
                val p = event.packet
                val current = _activeSession.value ?: return
                if (current.sessionId != p.sessionId) return
                val authPeerId = event.fromPeerId.ifBlank { p.requesterPeerId }
                if (current.players.none { it.peerId == authPeerId }) return
                val name = current.players.firstOrNull { it.peerId == authPeerId }?.name ?: p.requesterName
                _bridgeEvents.emit(GameBridgeEvent.RematchRequested(authPeerId, name))
            }

            is GameSignalingEvent.EndReceived -> {
                val p = event.packet
                val current = _activeSession.value ?: return
                if (current.sessionId != p.sessionId) return
                if (event.fromPeerId.isNotBlank() && event.fromPeerId != current.hostPeerId) return
                if (p.version > 0 && p.version < current.stateVersion) return
                val summary = GameResultSummary(p.winnerPeerId, p.winnerName, p.summaryText, p.scoresJson)
                _activeSession.update {
                    it?.copy(
                        endedSummary = summary,
                        stateVersion = maxOf(it.stateVersion, p.version)
                    )
                }
                recordMatchStats(current, p.winnerPeerId, p.winnerName, p.scoresJson)
                _bridgeEvents.emit(
                    GameBridgeEvent.Ended(p.winnerPeerId, p.winnerName, p.summaryText, p.scoresJson)
                )
            }

            is GameSignalingEvent.LeaveReceived -> {
                val p = event.packet
                val authPeerId = event.fromPeerId.ifBlank { p.peerId }
                if (authPeerId == transportEngine.localDeviceId) return
                if (_incomingInvite.value?.sessionId == p.sessionId && authPeerId == _incomingInvite.value?.hostPeerId) {
                    _incomingInvite.value = null
                    soundEngine?.stopGameInviteTone()
                    return
                }
                val current = _activeSession.value ?: return
                if (current.sessionId != p.sessionId) return
                val leftName = current.players.firstOrNull { it.peerId == authPeerId }?.name ?: "بازیکن"
                val isHostLeaving = authPeerId == current.hostPeerId
                _activeSession.update { sess ->
                    sess?.copy(
                        players = sess.players.filterNot { it.peerId == authPeerId },
                        hostHasLeft = sess.hostHasLeft || isHostLeaving,
                        isTransferringPackage = if (isHostLeaving) false else sess.isTransferringPackage,
                        transferStatusMessage = if (isHostLeaving) {
                            "میزبان ($leftName) بازی را ترک کرد"
                        } else {
                            "$leftName بازی را ترک کرد"
                        }
                    )
                }
                _bridgeEvents.emit(GameBridgeEvent.PlayerLeft(authPeerId))
            }
        }
    }

    private fun pushSnapshotToPeer(current: ActiveGameSession, peerId: String) {
        if (current.stateVersion > 0) {
            transportEngine.sendPacketToPeer(
                peerId,
                P2pPacket.GameState(
                    sessionId = current.sessionId,
                    version = current.stateVersion,
                    turnPeerId = current.turnPeerId,
                    stateJson = current.stateJson,
                    isPatch = false,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
        val privState = lastPrivateStateByPeer[peerId]
        if (!privState.isNullOrBlank()) {
            transportEngine.sendPacketToPeer(
                peerId,
                P2pPacket.GamePrivateState(
                    sessionId = current.sessionId,
                    targetPeerId = peerId,
                    version = privateStateVersions[peerId] ?: 1,
                    stateJson = privState,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }
}
