package com.example.p2p

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class RemoteMemberDto(
    val memberId: String,
    val displayName: String,
    val roleName: String,
    val isMuted: Boolean = false
)

@Serializable
sealed interface P2pPacket {
    @Serializable
    data class Handshake(
        val peerId: String,
        val displayName: String,
        val avatarBase64: String? = null,
        val requiresAuth: Boolean = false,
        val confirmDownloadPrivate: Boolean = false,
        val confirmDownloadRooms: Boolean = false,
        val publicKeyBase64: String? = null
    ) : P2pPacket

    @Serializable
    data class PeerCapabilities(
        val confirmDownloadPrivate: Boolean = false,
        val confirmDownloadRooms: Boolean = false
    ) : P2pPacket

    @Serializable
    data class AuthChallenge(
        val peerId: String,
        val displayName: String
    ) : P2pPacket

    @Serializable
    data class AuthSubmit(
        val password: String
    ) : P2pPacket

    @Serializable
    data class AuthResult(
        val accepted: Boolean,
        val message: String = ""
    ) : P2pPacket

    @Serializable
    data class ProfileUpdate(
        val peerId: String,
        val displayName: String,
        val avatarBase64: String? = null,
        val publicKeyBase64: String? = null
    ) : P2pPacket

    @Serializable
    data object Heartbeat : P2pPacket

    @Serializable
    data class TextMessage(
        val messageId: String,
        val senderName: String,
        val content: String,
        val replyToMessageId: String? = null,
        val replyToSenderName: String? = null,
        val replyToSnippet: String? = null,
        val forwardedFromName: String? = null,
        val pluginCardJson: String? = null,
        val timestamp: Long
    ) : P2pPacket

    @Serializable
    data class GroupSync(
        val chatId: String,
        val chatTypeName: String,
        val title: String,
        val description: String,
        val inviteLink: String,
        val ownerId: String,
        val isPublic: Boolean,
        val slowModeSec: Int,
        val onlyAdminsCanPost: Boolean,
        val signMessages: Boolean,
        val avatarBase64: String? = null,
        val members: List<RemoteMemberDto> = emptyList()
    ) : P2pPacket

    @Serializable
    data class GroupMessage(
        val chatId: String,
        val messageId: String,
        val senderId: String,
        val senderName: String,
        val typeName: String,
        val content: String,
        val pollJson: String? = null,
        val pluginCardJson: String? = null,
        val isSilent: Boolean = false,
        val authorSignature: String? = null,
        val forwardedFromName: String? = null,
        val replyToMessageId: String? = null,
        val replyToSenderName: String? = null,
        val replyToSnippet: String? = null,
        val timestamp: Long
    ) : P2pPacket

    @Serializable
    data class PollVote(
        val chatId: String,
        val messageId: String,
        val optionIndex: Int,
        val delta: Int
    ) : P2pPacket

    @Serializable
    data class ChannelViewAck(
        val chatId: String,
        val messageId: String
    ) : P2pPacket

    @Serializable
    data class GroupMemberAction(
        val chatId: String,
        val targetId: String,
        val targetName: String,
        val action: String, // ADD, REMOVE, LEAVE, ROLE_ADMIN, ROLE_MEMBER, MUTE, UNMUTE
        val senderPeerId: String = ""
    ) : P2pPacket

    @Serializable
    data class RoomJoinRequest(
        val chatId: String,
        val requesterPeerId: String,
        val requesterName: String,
        val inviteLink: String = ""
    ) : P2pPacket

    @Serializable
    data class TypingState(
        val isTyping: Boolean,
        val isRecordingVoice: Boolean = false,
        val chatId: String = ""
    ) : P2pPacket

    @Serializable
    data class MessageAck(
        val messageId: String,
        val statusName: String
    ) : P2pPacket

    @Serializable
    data object ChatRead : P2pPacket

    @Serializable
    data class EditMessage(
        val messageId: String,
        val newContent: String
    ) : P2pPacket

    @Serializable
    data class DeleteMessage(
        val messageId: String
    ) : P2pPacket

    @Serializable
    data class PinMessage(
        val messageId: String,
        val pinned: Boolean
    ) : P2pPacket

    @Serializable
    data class ReactionUpdate(
        val messageId: String,
        val emoji: String,
        val added: Boolean
    ) : P2pPacket

    @Serializable
    data class CallInvite(
        val callId: String,
        val callerName: String,
        val isVideo: Boolean
    ) : P2pPacket

    @Serializable
    data class CallAccept(
        val callId: String
    ) : P2pPacket

    @Serializable
    data class CallReject(
        val callId: String
    ) : P2pPacket

    @Serializable
    data class CallEnd(
        val callId: String,
        val durationSec: Int
    ) : P2pPacket

    @Serializable
    data class CallMediaState(
        val callId: String,
        val isMuted: Boolean,
        val isCameraOn: Boolean,
        val isScreenSharing: Boolean = false
    ) : P2pPacket

    @Serializable
    data class GameInvite(
        val sessionId: String,
        val gameId: String,
        val gameTitle: String,
        val isBuiltIn: Boolean,
        val checksumSha256: String = "",
        val minPlayers: Int = 2,
        val maxPlayers: Int = 4,
        val hostPeerId: String,
        val hostName: String,
        val chatId: String = ""
    ) : P2pPacket

    @Serializable
    data class GameJoin(
        val sessionId: String,
        val peerId: String,
        val peerName: String,
        val hasGamePackage: Boolean
    ) : P2pPacket

    @Serializable
    data class GamePackageRequest(
        val sessionId: String,
        val gameId: String,
        val requesterPeerId: String
    ) : P2pPacket

    @Serializable
    data class GameReady(
        val sessionId: String,
        val peerId: String,
        val peerName: String
    ) : P2pPacket

    @Serializable
    data class GameAction(
        val sessionId: String,
        val senderPeerId: String,
        val senderName: String,
        val seq: Int,
        val payloadJson: String,
        val actionId: String = "",
        val reliable: Boolean = true,
        val timestamp: Long = 0L
    ) : P2pPacket

    @Serializable
    data class GameActionAck(
        val sessionId: String,
        val actionId: String,
        val seq: Int,
        val accepted: Boolean,
        val reason: String = ""
    ) : P2pPacket

    @Serializable
    data class GameState(
        val sessionId: String,
        val version: Int,
        val turnPeerId: String,
        val stateJson: String,
        val isPatch: Boolean = false,
        val timestamp: Long = 0L
    ) : P2pPacket

    @Serializable
    data class GamePrivateState(
        val sessionId: String,
        val targetPeerId: String,
        val version: Int,
        val stateJson: String,
        val timestamp: Long = 0L
    ) : P2pPacket

    @Serializable
    data class GameSyncRequest(
        val sessionId: String,
        val requesterPeerId: String,
        val knownVersion: Int = 0
    ) : P2pPacket

    @Serializable
    data class GamePing(
        val sessionId: String,
        val pingId: String,
        val sentAtMs: Long
    ) : P2pPacket

    @Serializable
    data class GamePong(
        val sessionId: String,
        val pingId: String,
        val sentAtMs: Long
    ) : P2pPacket

    @Serializable
    data class GameRematchRequest(
        val sessionId: String,
        val requesterPeerId: String,
        val requesterName: String
    ) : P2pPacket

    @Serializable
    data class GameEnd(
        val sessionId: String,
        val winnerPeerId: String,
        val winnerName: String,
        val summaryText: String,
        val scoresJson: String = "{}",
        val version: Int = 0
    ) : P2pPacket

    @Serializable
    data class GameLeave(
        val sessionId: String,
        val peerId: String
    ) : P2pPacket

    @Serializable
    data class PluginSessionInvite(
        val sessionId: String,
        val pluginId: String,
        val pluginName: String,
        val chatId: String = "",
        val title: String = "",
        val hostPeerId: String,
        val hostName: String,
        val minParticipants: Int = 1,
        val maxParticipants: Int = 32,
        val initialStateJson: String = "{}",
        val checksumSha256: String = "",
        val timestamp: Long = 0L
    ) : P2pPacket

    @Serializable
    data class PluginSessionJoin(
        val sessionId: String,
        val pluginId: String,
        val peerId: String,
        val peerName: String,
        val hasPluginInstalled: Boolean = true,
        val timestamp: Long = 0L
    ) : P2pPacket

    @Serializable
    data class PluginSessionLeave(
        val sessionId: String,
        val pluginId: String,
        val peerId: String,
        val peerName: String = "",
        val timestamp: Long = 0L
    ) : P2pPacket

    @Serializable
    data class PluginSessionAction(
        val sessionId: String,
        val pluginId: String,
        val senderPeerId: String,
        val senderName: String,
        val seq: Int,
        val actionId: String = "",
        val actionType: String = "action",
        val payloadJson: String = "{}",
        val timestamp: Long = 0L
    ) : P2pPacket

    @Serializable
    data class PluginSessionActionAck(
        val sessionId: String,
        val pluginId: String,
        val actionId: String,
        val seq: Int,
        val accepted: Boolean,
        val reason: String = ""
    ) : P2pPacket

    @Serializable
    data class PluginSessionState(
        val sessionId: String,
        val pluginId: String,
        val version: Int,
        val hostPeerId: String,
        val stateJson: String,
        val participantsJson: String = "[]",
        val timestamp: Long = 0L
    ) : P2pPacket

    @Serializable
    data class PluginSessionEnd(
        val sessionId: String,
        val pluginId: String,
        val hostPeerId: String,
        val resultSummary: String = "",
        val finalStateJson: String = "",
        val version: Int = 0,
        val timestamp: Long = 0L
    ) : P2pPacket

    @Serializable
    data class PluginSessionSyncRequest(
        val sessionId: String,
        val pluginId: String,
        val requesterPeerId: String,
        val knownVersion: Int = 0
    ) : P2pPacket

    @Serializable
    data class ChatPluginConfigSync(
        val chatId: String,
        val pluginId: String,
        val isEnabled: Boolean,
        val configVersion: Int,
        val updatedByPeerId: String,
        val updatedAt: Long = 0L
    ) : P2pPacket

    @Serializable
    data class FileOffer(
        val header: FileTransferHeader
    ) : P2pPacket

    @Serializable
    data class FileDownloadRequest(
        val messageId: String,
        val requesterPeerId: String
    ) : P2pPacket

    @Serializable
    data class MeshPeerAnnouncement(
        val senderPeerId: String,
        val peers: List<MeshPeerRouteDto> = emptyList()
    ) : P2pPacket

    @Serializable
    data class MeshEnvelope(
        val packetId: String,
        val originPeerId: String,
        val originName: String,
        val originPublicKeyBase64: String,
        val targetPeerId: String,
        val chatId: String,
        val hopCount: Int = 0,
        val ttl: Int = 6,
        val visitedPeerIds: List<String> = emptyList(),
        val payloadKind: String,
        val isEncrypted: Boolean = true,
        val ivBase64: String = "",
        val payloadBase64: String,
        val signatureBase64: String,
        val timestamp: Long
    ) : P2pPacket
}

@Serializable
data class MeshPeerRouteDto(
    val peerId: String,
    val displayName: String,
    val publicKeyBase64: String = "",
    val hopCount: Int = 1,
    val viaPeerId: String? = null,
    val lastSeenAt: Long = 0L
)

@Serializable
data class FileTransferHeader(
    val messageId: String,
    val targetChatId: String = "",
    val senderPeerId: String = "",
    val senderName: String,
    val typeName: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val mimeType: String,
    val durationSec: Int = 0,
    val waveformCsv: String = "",
    val caption: String = "",
    val isSilent: Boolean = false,
    val authorSignature: String? = null,
    val forwardedFromName: String? = null,
    val replyToMessageId: String? = null,
    val replyToSenderName: String? = null,
    val replyToSnippet: String? = null,
    val timestamp: Long
)

object P2pJson {
    val codec = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodePacket(packet: P2pPacket): String = codec.encodeToString(packet)
    fun decodePacket(raw: String): P2pPacket? = runCatching { codec.decodeFromString<P2pPacket>(raw) }.getOrNull()
    fun encodeFileHeader(header: FileTransferHeader): String = codec.encodeToString(header)
    fun decodeFileHeader(raw: String): FileTransferHeader? = runCatching { codec.decodeFromString<FileTransferHeader>(raw) }.getOrNull()
}
