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
    CALL_EVENT,
    PLUGIN_CARD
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
    val pluginCardJson: String? = null,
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
    val installedAt: Long = System.currentTimeMillis(),
    // Engine V2 metadata
    val renderer: String = "canvas2d",
    val orientation: String = "any",
    val fullscreen: Boolean = false,
    val keepScreenOn: Boolean = true,
    val supportsPrivateState: Boolean = false,
    val targetFps: Int = 60,
    val trustTier: String = "UNVERIFIED",
    val publisherId: String? = null,
    val publicKeyBase64: String? = null,
    val signatureBase64: String? = null,
    val capabilitiesCsv: String = ""
)

@Serializable
@Entity(
    tableName = "game_storage",
    primaryKeys = ["gameId", "key"]
)
data class GameStorageEntity(
    val gameId: String,
    val key: String,
    val valueJson: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "game_stats")
data class GameStatsEntity(
    @PrimaryKey val gameId: String,
    val playedCount: Int = 0,
    val winCount: Int = 0,
    val lossCount: Int = 0,
    val drawCount: Int = 0,
    val bestScore: Int = 0,
    val lastPlayedAt: Long = 0L,
    val lastWinnerName: String = ""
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
    val trustTier: String = "UNVERIFIED",
    val publisherId: String? = null,
    val publisherName: String? = null,
    val publicKeyBase64: String? = null,
    val signatureBase64: String? = null,
    val isEnabled: Boolean = true,
    val sdkVersion: Int = 1,
    val contributionsJson: String = "{}",
    val eventSubscriptionsJson: String = "[]",
    val sessionConfigJson: String = "{}",
    val resourceLimitsJson: String = "{}",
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

@Serializable
@Entity(tableName = "dismissed_rooms")
data class DismissedRoomEntity(
    @PrimaryKey val chatId: String,
    val dismissedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "plugin_scope_grants",
    primaryKeys = ["pluginId", "scopeKey"]
)
data class PluginScopeGrantEntity(
    val pluginId: String,
    val scopeKey: String, // "personal" or "chat:<chatId>"
    val grantedCapabilitiesCsv: String = "",
    val isRevoked: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "chat_plugin_configs",
    primaryKeys = ["chatId", "pluginId"]
)
data class ChatPluginConfigEntity(
    val chatId: String,
    val pluginId: String,
    val isEnabled: Boolean = true,
    val enabledByPeerId: String = "me",
    val configVersion: Int = 1,
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "plugin_sessions")
data class PluginSessionEntity(
    @PrimaryKey val sessionId: String,
    val pluginId: String,
    val chatId: String = "",
    val title: String = "",
    val hostPeerId: String,
    val hostName: String = "",
    val status: String = "ACTIVE", // INVITED, ACTIVE, ENDED, DECLINED, ERROR
    val stateJson: String = "{}",
    val stateVersion: Int = 0,
    val lastSeqByPeerJson: String = "{}",
    val participantsJson: String = "[]",
    val maxParticipants: Int = 32,
    val resultSummary: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val endedAt: Long? = null
)

@Serializable
@Entity(
    tableName = "plugin_pending_actions",
    primaryKeys = ["sessionId", "actionId"]
)
data class PluginPendingActionEntity(
    val sessionId: String,
    val actionId: String,
    val pluginId: String,
    val senderPeerId: String,
    val senderName: String,
    val seq: Int,
    val actionType: String,
    val payloadJson: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "plugin_error_logs")
data class PluginErrorLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val pluginId: String,
    val stage: String, // runtime, bridge, session, event, intent, task, security
    val code: String = "ERROR",
    val message: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "plugin_tasks")
data class PluginTaskEntity(
    @PrimaryKey val taskId: String,
    val pluginId: String,
    val chatId: String = "",
    val kind: String = "reminder",
    val dedupKey: String = "",
    val payloadJson: String = "{}",
    val status: String = "PENDING", // PENDING, DONE, FAILED, CANCELLED
    val scheduledAt: Long = System.currentTimeMillis(),
    val attempts: Int = 0,
    val maxAttempts: Int = 3,
    val lastError: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
