package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
object HomeRoute

@Serializable
data class ChatRoute(val chatId: String)

@Serializable
data class CreateRoomRoute(val isChannel: Boolean)

@Serializable
data class ChatInfoRoute(val chatId: String)

@Serializable
data class CallRoute(
    val callId: String,
    val peerId: String,
    val peerName: String,
    val isVideo: Boolean,
    val isIncoming: Boolean,
    val autoAccept: Boolean = false
)

@Serializable
data class MediaViewerRoute(
    val filePath: String,
    val title: String,
    val isVideo: Boolean = false
)

@Serializable
object UserGuideRoute

@Serializable
data class GamesHubRoute(val chatId: String? = null)

@Serializable
data class BotsHubRoute(val chatId: String? = null)

@Serializable
data class GamePlayRoute(val sessionId: String)

@Serializable
object SettingsRoute

@Serializable
object QrScannerRoute

@Serializable
object PluginsHubRoute

@Serializable
data class PluginRuntimeRoute(
    val pluginId: String,
    val chatId: String? = null,
    val sessionId: String? = null,
    val cardActionId: String? = null
)


