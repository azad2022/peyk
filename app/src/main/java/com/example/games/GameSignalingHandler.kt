package com.example.games

import com.example.p2p.GameSignalingEvent
import com.example.p2p.P2pPacket
import kotlinx.coroutines.flow.update
import org.json.JSONObject

internal suspend fun GameSessionManager.handleSignalingEvent(event: GameSignalingEvent) {
    when (event) {
        is GameSignalingEvent.InviteReceived -> {
            val authHost = event.fromPeerId.trim()
            if (authHost.isEmpty() || authHost != event.invite.hostPeerId.trim()) return
            if (authHost == transportEngine.localDeviceId) return
            if (_activeSession.value?.sessionId == event.invite.sessionId) return
            _incomingInvite.value = event.invite
            soundEngine?.startIncomingGameRingtone()
        }

        is GameSignalingEvent.JoinReceived -> handleJoinReceived(event)
        is GameSignalingEvent.PackageRequested -> handlePackageRequested(event)
        is GameSignalingEvent.PackageInstalled -> handlePackageInstalled(event)
        is GameSignalingEvent.ReadyReceived -> handleReadyReceived(event)
        is GameSignalingEvent.ActionReceived -> handleActionReceived(event)

        is GameSignalingEvent.ActionAckReceived -> {
            val p = event.packet
            val current = _activeSession.value ?: return
            if (current.sessionId != p.sessionId) return
            if (event.fromPeerId.isNotBlank() && event.fromPeerId != current.hostPeerId) return
            _bridgeEvents.emit(GameBridgeEvent.ActionAck(p.actionId, p.seq, p.accepted, p.reason))
        }

        is GameSignalingEvent.StateReceived -> handleStateReceived(event)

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

        is GameSignalingEvent.EndReceived -> handleEndReceived(event)
        is GameSignalingEvent.LeaveReceived -> handleLeaveReceived(event)
    }
}

private suspend fun GameSessionManager.handleJoinReceived(event: GameSignalingEvent.JoinReceived) {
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

private suspend fun GameSessionManager.handlePackageRequested(event: GameSignalingEvent.PackageRequested) {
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

private suspend fun GameSessionManager.handlePackageInstalled(event: GameSignalingEvent.PackageInstalled) {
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

private fun GameSessionManager.handleReadyReceived(event: GameSignalingEvent.ReadyReceived) {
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

private suspend fun GameSessionManager.handleActionReceived(event: GameSignalingEvent.ActionReceived) {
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
    if (!actionRateLimiter.allow(authPeerId)) return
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

private suspend fun GameSessionManager.handleStateReceived(event: GameSignalingEvent.StateReceived) {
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

private suspend fun GameSessionManager.handleEndReceived(event: GameSignalingEvent.EndReceived) {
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

private suspend fun GameSessionManager.handleLeaveReceived(event: GameSignalingEvent.LeaveReceived) {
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

internal suspend fun GameSessionManager.recordMatchStats(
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

internal fun GameSessionManager.pushSnapshotToPeer(current: ActiveGameSession, peerId: String) {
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
