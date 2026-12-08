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
        val avatarBase64: String? = null
    ) : P2pPacket

    @Serializable
    data class ProfileUpdate(
        val peerId: String,
        val displayName: String,
        val avatarBase64: String? = null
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
        val action: String, // ADD, REMOVE, ROLE_ADMIN, ROLE_MEMBER, MUTE, UNMUTE
        val senderPeerId: String = ""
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
        val isCameraOn: Boolean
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
        val payloadJson: String
    ) : P2pPacket

    @Serializable
    data class GameState(
        val sessionId: String,
        val version: Int,
        val turnPeerId: String,
        val stateJson: String
    ) : P2pPacket

    @Serializable
    data class GameEnd(
        val sessionId: String,
        val winnerPeerId: String,
        val winnerName: String,
        val summaryText: String,
        val scoresJson: String = "{}"
    ) : P2pPacket

    @Serializable
    data class GameLeave(
        val sessionId: String,
        val peerId: String
    ) : P2pPacket
}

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
