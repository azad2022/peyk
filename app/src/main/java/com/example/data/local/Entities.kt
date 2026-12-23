package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

enum class ChatType {
    DIRECT,
    SAVED_MESSAGES,
    GROUP,
    CHANNEL
}

enum class MemberRole {
    OWNER,
    ADMIN,
    MEMBER
}

enum class MessageType {
    TEXT,
    IMAGE,
    VIDEO,
    VOICE,
    FILE,
    POLL,
    CALL_EVENT
}

enum class MessageStatus {
    SENDING,
    SENT,
    DELIVERED,
    READ,
    FAILED
}

enum class CallStatus {
    COMPLETED,
    MISSED,
    REJECTED
}

enum class FileDownloadState {
    NONE,
    DOWNLOADED,
    PENDING_APPROVAL,
    DOWNLOADING
}

@Serializable
data class PollOption(
    val text: String,
    val votes: Int = 0
)

@Serializable
data class PollData(
    val question: String,
    val options: List<PollOption>,
    val allowMultiple: Boolean = false,
    val mySelectedIndices: List<Int> = emptyList()
)

@Serializable
@Entity(tableName = "peer_chats")
data class PeerChatEntity(
    @PrimaryKey val peerId: String,
    val displayName: String,
    val deviceAddress: String = "",
    val avatarPath: String? = null,
    val chatType: ChatType = ChatType.DIRECT,
    val description: String = "",
    val inviteLink: String = "",
    val ownerId: String = "me",
    val isPublic: Boolean = true,
    val memberCount: Int = 1,
    val slowModeSec: Int = 0,
    val onlyAdminsCanPost: Boolean = false,
    val signMessages: Boolean = false,
    val myRole: MemberRole = MemberRole.OWNER,
    val lastMessagePreview: String = "",
    val lastMessageTimestamp: Long = System.currentTimeMillis(),
    val lastMessageStatus: MessageStatus = MessageStatus.SENT,
    val lastMessageIsOutgoing: Boolean = true,
    val unreadCount: Int = 0,
    val isPinned: Boolean = false,
    val isMuted: Boolean = false,
    val avatarColorIndex: Int = 0,
    val lastSeenTimestamp: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "group_members",
    primaryKeys = ["chatId", "memberId"]
)
data class GroupMemberEntity(
    val chatId: String,
    val memberId: String,
    val displayName: String,
    val avatarPath: String? = null,
    val role: MemberRole = MemberRole.MEMBER,
    val isMuted: Boolean = false,
    val joinedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey val id: String,
    val chatId: String,
    val senderId: String, // "me" or peerId
    val senderName: String,
    val type: MessageType,
    val content: String = "",
    val filePath: String? = null,
    val fileName: String? = null,
    val fileSizeBytes: Long = 0L,
    val mimeType: String? = null,
    val durationSec: Int = 0,
    val waveformCsv: String = "",
    val replyToMessageId: String? = null,
    val replyToSenderName: String? = null,
    val replyToSnippet: String? = null,
    val reactionsCsv: String = "",
    val myReaction: String? = null,
    val pollJson: String? = null,
    val viewCount: Int = 1,
    val isSilent: Boolean = false,
    val authorSignature: String? = null,
    val forwardedFromName: String? = null,
    val status: MessageStatus = MessageStatus.SENT,
    val isPinned: Boolean = false,
    val isEdited: Boolean = false,
    val downloadState: FileDownloadState = FileDownloadState.NONE,
    val timestamp: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "call_logs")
data class CallLogEntity(
    @PrimaryKey val id: String,
    val peerId: String,
    val peerName: String,
    val isVideo: Boolean,
    val isOutgoing: Boolean,
    val status: CallStatus,
    val durationSec: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "installed_games")
data class InstalledGameEntity(
    @PrimaryKey val gameId: String,
    val title: String,
    val description: String = "",
    val author: String = "کاربر پیک",
    val version: String = "1.0.0",
    val minPlayers: Int = 2,
    val maxPlayers: Int = 4,
    val syncMode: String = "turn_based",
    val entryPoint: String = "index.html",
    val iconPath: String? = null,
    val extractDir: String,
    val packagePath: String,
    val checksumSha256: String,
    val installedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "mesh_queued_packets")
data class MeshQueuedPacketEntity(
    @PrimaryKey val packetId: String,
    val originPeerId: String,
    val targetPeerId: String,
    val chatId: String,
    val hopCount: Int = 0,
    val ttl: Int = 6,
    val pathCsv: String = "",
    val isLocalOrigin: Boolean = false,
    val awaitingTargetKey: Boolean = false,
    val pendingPayloadKind: String = "",
    val pendingPlainJson: String = "",
    val envelopeJson: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val expiresAt: Long
)

@Serializable
@Entity(tableName = "mesh_seen_packets")
data class MeshSeenPacketEntity(
    @PrimaryKey val packetId: String,
    val seenAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "mesh_known_peers")
data class MeshKnownPeerEntity(
    @PrimaryKey val peerId: String,
    val displayName: String,
    val publicKeyBase64: String = "",
    val viaPeerId: String? = null,
    val hopCount: Int = 1,
    val lastSeenAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "installed_bots")
data class InstalledBotEntity(
    @PrimaryKey val botId: String,
    val name: String,
    val description: String = "",
    val author: String = "کاربر پیک",
    val version: String = "1.0.0",
    val category: String = "custom",
    val entryPoint: String = "bot.js",
    val iconPath: String? = null,
    val extractDir: String,
    val packagePath: String,
    val checksumSha256: String,
    val requestedPermissionsCsv: String = "",
    val commandsJson: String = "[]",
    val triggersJson: String = "{}",
    val installedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "group_bots",
    primaryKeys = ["chatId", "botId"]
)
data class GroupBotEntity(
    val chatId: String,
    val botId: String,
    val isEnabled: Boolean = true,
    val grantedPermissionsCsv: String = "",
    val storageJson: String = "{}",
    val lastError: String? = null,
    val lastRunAt: Long = 0L,
    val runCount: Int = 0,
    val addedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "installed_plugins")
data class InstalledPluginEntity(
    @PrimaryKey val pluginId: String,
    val name: String,
    val description: String = "",
    val version: String = "1.0.0",
    val author: String = "",
    val minPeykApiVersion: Int = 1,
    val schemaVersion: Int = 1,
    val runtime: String = "web",
    val entryPoint: String = "index.html",
    val iconPath: String? = null,
    val extractDir: String,
    val packagePath: String,
    val checksumSha256: String,
    val capabilitiesCsv: String = "",
    val isOfficial: Boolean = false,
    val isTrusted: Boolean = false,
    val installedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "plugin_storage",
    primaryKeys = ["pluginId", "collection", "recordId"]
)
data class PluginStorageEntity(
    val pluginId: String,
    val collection: String,
    val recordId: String,
    val jsonPayload: String,
    val updatedAt: Long = System.currentTimeMillis()
)

