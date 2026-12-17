package com.example.games

import com.example.data.local.InstalledGameEntity
import com.example.data.prefs.UserPreferencesRepository
import com.example.media.PeykSoundEngine
import com.example.p2p.GameSignalingEvent
import com.example.p2p.P2pPacket
import com.example.p2p.P2pTransportEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

data class GamePlayerInfo(
    val peerId: String,
    val name: String,
    val seat: Int,
    val isHost: Boolean,
    val isReady: Boolean = true,
    val isBot: Boolean = false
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
        val payloadJson: String
    ) : GameBridgeEvent
    data class State(
        val version: Int,
        val turnPeerId: String,
        val stateJson: String
    ) : GameBridgeEvent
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
    val expectedChecksum: String = "",
    val installedGame: InstalledGameEntity? = null
)

class GameSessionManager(
    private val transportEngine: P2pTransportEngine,
    private val prefsRepository: UserPreferencesRepository,
    private val packageManager: PeykGamePackageManager,
    private val soundEngine: PeykSoundEngine? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _activeSession = MutableStateFlow<ActiveGameSession?>(null)
    val activeSession: StateFlow<ActiveGameSession?> = _activeSession.asStateFlow()

    private val _incomingInvite = MutableStateFlow<P2pPacket.GameInvite?>(null)
    val incomingInvite: StateFlow<P2pPacket.GameInvite?> = _incomingInvite.asStateFlow()

    private val _bridgeEvents = MutableSharedFlow<GameBridgeEvent>(extraBufferCapacity = 64)
    val bridgeEvents: SharedFlow<GameBridgeEvent> = _bridgeEvents.asSharedFlow()

    private val outgoingActionSeq = AtomicInteger(0)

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
    ): ActiveGameSession {
        leavePreviousNonLocalSession()
        val settings = prefsRepository.settingsFlow.first()
        val myId = "local_p1"
        val resolvedCount = localPlayerCount.coerceIn(2, maxPlayers.coerceAtLeast(2))
        val playersList = buildList {
            add(GamePlayerInfo(myId, settings.displayName, seat = 0, isHost = true, isReady = true))
            val botNames = listOf("عقاب آهنی", "شهاب نقره‌ای", "طوفان آبی")
            for (seat in 1 until resolvedCount) {
                val peerId = if (isBotMode) "bot_ai_$seat" else "local_p${seat + 1}"
                val name = if (isBotMode) {
                    if (resolvedCount == 2) "ربات هوشمند پیک" else botNames.getOrElse(seat - 1) { "ربات ${seat}" }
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
            syncMode = syncMode,
            minPlayers = minPlayers,
            maxPlayers = maxPlayers,
            players = playersList,
            turnPeerId = myId,
            installedGame = resolvedGame
        )
        _activeSession.value = session
        return session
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
    ): ActiveGameSession {
        leavePreviousNonLocalSession()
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
            installedGame = resolvedGame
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
        return session
    }

    suspend fun acceptIncomingInvite(invite: P2pPacket.GameInvite): ActiveGameSession {
        leavePreviousNonLocalSession(invite.sessionId)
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
            installedGame = if (hasValidPackage) installed else null
        )
        _activeSession.value = session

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
        return session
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

    fun sendAction(payloadJson: String) {
        val session = _activeSession.value ?: return
        val seq = outgoingActionSeq.incrementAndGet()
        if (session.isLocalOnly || session.isHost) {
            scope.launch {
                _bridgeEvents.emit(
                    GameBridgeEvent.Action(
                        senderPeerId = session.myPeerId,
                        senderName = session.myName,
                        seq = seq,
                        payloadJson = payloadJson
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
                        payloadJson = payloadJson
                    )
                )
            }
        } else {
            transportEngine.sendPacket(
                P2pPacket.GameAction(
                    sessionId = session.sessionId,
                    senderPeerId = session.myPeerId,
                    senderName = session.myName,
                    seq = seq,
                    payloadJson = payloadJson
                )
            )
        }
    }

    fun broadcastState(turnPeerId: String, stateJson: String) {
        val current = _activeSession.value ?: return
        if (!current.isHost) return
        val nextVer = current.stateVersion + 1
        _activeSession.update {
            it?.copy(
                stateVersion = nextVer,
                turnPeerId = turnPeerId,
                stateJson = stateJson,
                endedSummary = null
            )
        }
        scope.launch {
            _bridgeEvents.emit(GameBridgeEvent.State(nextVer, turnPeerId, stateJson))
        }
        if (!current.isLocalOnly) {
            transportEngine.sendPacket(
                P2pPacket.GameState(
                    sessionId = current.sessionId,
                    version = nextVer,
                    turnPeerId = turnPeerId,
                    stateJson = stateJson
                )
            )
        }
    }

    fun finishGame(winnerPeerId: String, winnerName: String, summaryText: String, scoresJson: String = "{}") {
        val current = _activeSession.value ?: return
        val summary = GameResultSummary(winnerPeerId, winnerName, summaryText, scoresJson)
        _activeSession.update { it?.copy(endedSummary = summary) }
        scope.launch {
            _bridgeEvents.emit(GameBridgeEvent.Ended(winnerPeerId, winnerName, summaryText, scoresJson))
        }
        if (!current.isLocalOnly) {
            transportEngine.sendPacket(
                P2pPacket.GameEnd(
                    sessionId = current.sessionId,
                    winnerPeerId = winnerPeerId,
                    winnerName = winnerName,
                    summaryText = summaryText,
                    scoresJson = scoresJson
                )
            )
        }
    }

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
        val current = _activeSession.value
        _activeSession.value = null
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
                if (event.invite.hostPeerId == transportEngine.localDeviceId) return
                if (_activeSession.value?.sessionId == event.invite.sessionId) return
                _incomingInvite.value = event.invite
                soundEngine?.startIncomingGameRingtone()
            }

            is GameSignalingEvent.JoinReceived -> {
                val p = event.packet
                if (p.peerId == transportEngine.localDeviceId) return
                val current = _activeSession.value ?: return
                if (current.sessionId != p.sessionId) return

                val alreadyExists = current.players.any { it.peerId == p.peerId }
                if (!alreadyExists && current.players.size < current.maxPlayers) {
                    val newPlayer = GamePlayerInfo(
                        peerId = p.peerId,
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
                }

                if (current.isHost) {
                    if (!p.hasGamePackage && !current.isBuiltIn) {
                        val game = current.installedGame ?: packageManager.getGame(current.gameId)
                        val archive = game?.let { packageManager.getArchiveFile(it) }
                        if (archive != null) {
                            transportEngine.sendGamePackageToPeer(
                                targetPeerId = p.peerId,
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
                    } else if (current.stateVersion > 0) {
                        transportEngine.sendPacketToPeer(
                            p.peerId,
                            P2pPacket.GameState(
                                sessionId = current.sessionId,
                                version = current.stateVersion,
                                turnPeerId = current.turnPeerId,
                                stateJson = current.stateJson
                            )
                        )
                    }
                }
            }

            is GameSignalingEvent.PackageRequested -> {
                val req = event.packet
                if (req.requesterPeerId == transportEngine.localDeviceId) return
                val current = _activeSession.value ?: return
                if (current.sessionId != req.sessionId || current.isBuiltIn) return
                if (!current.isHost) return

                val game = current.installedGame ?: packageManager.getGame(req.gameId) ?: return
                val archive = packageManager.getArchiveFile(game) ?: return
                transportEngine.sendGamePackageToPeer(
                    targetPeerId = req.requesterPeerId,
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
                if (p.peerId == transportEngine.localDeviceId) return
                val current = _activeSession.value ?: return
                if (current.sessionId != p.sessionId) return
                _activeSession.update { sess ->
                    if (sess == null) null else {
                        val updated = sess.players.map {
                            if (it.peerId == p.peerId) it.copy(isReady = true) else it
                        }
                        sess.copy(players = updated, transferStatusMessage = "${p.peerName} آماده بازی است")
                    }
                }
                soundEngine?.playGameConnected()
                if (current.isHost && current.stateVersion > 0) {
                    transportEngine.sendPacketToPeer(
                        p.peerId,
                        P2pPacket.GameState(
                            sessionId = current.sessionId,
                            version = current.stateVersion,
                            turnPeerId = current.turnPeerId,
                            stateJson = current.stateJson
                        )
                    )
                }
            }

            is GameSignalingEvent.ActionReceived -> {
                val p = event.packet
                if (p.senderPeerId == transportEngine.localDeviceId) return
                val current = _activeSession.value ?: return
                if (current.sessionId != p.sessionId) return
                _bridgeEvents.emit(
                    GameBridgeEvent.Action(
                        senderPeerId = p.senderPeerId,
                        senderName = p.senderName,
                        seq = p.seq,
                        payloadJson = p.payloadJson
                    )
                )
            }

            is GameSignalingEvent.StateReceived -> {
                val p = event.packet
                val current = _activeSession.value ?: return
                if (current.sessionId != p.sessionId || current.isHost) return
                if (p.version <= current.stateVersion) return
                _activeSession.update { sess ->
                    sess?.copy(
                        stateVersion = p.version,
                        turnPeerId = p.turnPeerId,
                        stateJson = p.stateJson,
                        endedSummary = null
                    )
                }
                _bridgeEvents.emit(GameBridgeEvent.State(p.version, p.turnPeerId, p.stateJson))
            }

            is GameSignalingEvent.EndReceived -> {
                val p = event.packet
                val current = _activeSession.value ?: return
                if (current.sessionId != p.sessionId) return
                val summary = GameResultSummary(p.winnerPeerId, p.winnerName, p.summaryText, p.scoresJson)
                _activeSession.update { it?.copy(endedSummary = summary) }
                _bridgeEvents.emit(
                    GameBridgeEvent.Ended(p.winnerPeerId, p.winnerName, p.summaryText, p.scoresJson)
                )
            }

            is GameSignalingEvent.LeaveReceived -> {
                val p = event.packet
                if (p.peerId == transportEngine.localDeviceId) return
                if (_incomingInvite.value?.sessionId == p.sessionId) {
                    _incomingInvite.value = null
                    soundEngine?.stopGameInviteTone()
                    return
                }
                val current = _activeSession.value ?: return
                if (current.sessionId != p.sessionId) return
                val leftName = current.players.firstOrNull { it.peerId == p.peerId }?.name ?: "بازیکن"
                val isHostLeaving = p.peerId == current.hostPeerId
                _activeSession.update { sess ->
                    sess?.copy(
                        players = sess.players.filterNot { it.peerId == p.peerId },
                        hostHasLeft = sess.hostHasLeft || isHostLeaving,
                        isTransferringPackage = if (isHostLeaving) false else sess.isTransferringPackage,
                        transferStatusMessage = if (isHostLeaving) {
                            "میزبان ($leftName) بازی را ترک کرد"
                        } else {
                            "$leftName بازی را ترک کرد"
                        }
                    )
                }
                _bridgeEvents.emit(GameBridgeEvent.PlayerLeft(p.peerId))
            }
        }
    }
}
