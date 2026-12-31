package com.example.games

import com.example.data.local.InstalledGameEntity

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
