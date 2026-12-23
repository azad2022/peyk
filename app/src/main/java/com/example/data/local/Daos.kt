package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    @Query("SELECT * FROM peer_chats ORDER BY isPinned DESC, lastMessageTimestamp DESC")
    fun observeAllChats(): Flow<List<PeerChatEntity>>

    @Query("SELECT * FROM peer_chats WHERE peerId = :peerId LIMIT 1")
    fun observeChat(peerId: String): Flow<PeerChatEntity?>

    @Query("SELECT * FROM peer_chats WHERE peerId = :peerId LIMIT 1")
    suspend fun getChat(peerId: String): PeerChatEntity?

    @Query("SELECT * FROM peer_chats WHERE chatType = 'DIRECT'")
    suspend fun getDirectPeers(): List<PeerChatEntity>

    @Query("SELECT * FROM peer_chats WHERE chatType IN ('GROUP', 'CHANNEL')")
    suspend fun getRooms(): List<PeerChatEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChat(chat: PeerChatEntity)

    @Query("UPDATE peer_chats SET unreadCount = 0 WHERE peerId = :peerId")
    suspend fun clearUnread(peerId: String)

    @Query("UPDATE peer_chats SET isMuted = :muted WHERE peerId = :peerId")
    suspend fun setMuted(peerId: String, muted: Boolean)

    @Query("UPDATE peer_chats SET isPinned = :pinned WHERE peerId = :peerId")
    suspend fun setPinnedChat(peerId: String, pinned: Boolean)

    @Query("DELETE FROM peer_chats WHERE peerId = :peerId")
    suspend fun deleteChat(peerId: String)

    @Query("SELECT COUNT(*) FROM peer_chats")
    suspend fun countChats(): Int

    @Query("DELETE FROM peer_chats")
    suspend fun clearAllChats()
}

@Dao
interface GroupMemberDao {
    @Query("SELECT * FROM group_members WHERE chatId = :chatId ORDER BY role ASC, joinedAt ASC")
    fun observeMembers(chatId: String): Flow<List<GroupMemberEntity>>

    @Query("SELECT * FROM group_members WHERE chatId = :chatId")
    suspend fun getMembers(chatId: String): List<GroupMemberEntity>

    @Query("SELECT * FROM group_members WHERE chatId = :chatId AND memberId = :memberId LIMIT 1")
    suspend fun getMember(chatId: String, memberId: String): GroupMemberEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMember(member: GroupMemberEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMembers(members: List<GroupMemberEntity>)

    @Query("UPDATE group_members SET role = :role WHERE chatId = :chatId AND memberId = :memberId")
    suspend fun updateMemberRole(chatId: String, memberId: String, role: MemberRole)

    @Query("UPDATE group_members SET isMuted = :muted WHERE chatId = :chatId AND memberId = :memberId")
    suspend fun setMemberMuted(chatId: String, memberId: String, muted: Boolean)

    @Query("DELETE FROM group_members WHERE chatId = :chatId AND memberId = :memberId")
    suspend fun removeMember(chatId: String, memberId: String)

    @Query("DELETE FROM group_members WHERE chatId = :chatId")
    suspend fun clearMembers(chatId: String)

    @Query("DELETE FROM group_members")
    suspend fun clearAllMembers()
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE chatId = :chatId ORDER BY timestamp ASC")
    fun observeMessages(chatId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE chatId = :chatId AND isPinned = 1 ORDER BY timestamp DESC LIMIT 1")
    fun observePinnedMessage(chatId: String): Flow<MessageEntity?>

    @Query("SELECT * FROM messages WHERE id = :id LIMIT 1")
    suspend fun getMessageById(id: String): MessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity)

    @Query("UPDATE messages SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: MessageStatus)

    @Query("UPDATE messages SET status = :status WHERE chatId = :chatId AND senderId = 'me' AND status != 'READ'")
    suspend fun markOutgoingRead(chatId: String, status: MessageStatus = MessageStatus.READ)

    @Query("UPDATE messages SET content = :newContent, isEdited = 1 WHERE id = :id")
    suspend fun editMessage(id: String, newContent: String)

    @Query("UPDATE messages SET reactionsCsv = :reactionsCsv, myReaction = :myReaction WHERE id = :id")
    suspend fun updateReactions(id: String, reactionsCsv: String, myReaction: String?)

    @Query("UPDATE messages SET pollJson = :pollJson WHERE id = :id")
    suspend fun updatePollJson(id: String, pollJson: String)

    @Query("UPDATE messages SET viewCount = viewCount + 1 WHERE id = :id")
    suspend fun incrementViewCount(id: String)

    @Query("UPDATE messages SET isPinned = 0 WHERE chatId = :chatId")
    suspend fun clearPinnedInChat(chatId: String)

    @Query("UPDATE messages SET isPinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: String, pinned: Boolean)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteMessage(id: String)

    @Query("DELETE FROM messages WHERE chatId = :chatId")
    suspend fun clearChatMessages(chatId: String)

    @Query("UPDATE messages SET downloadState = :state WHERE id = :id")
    suspend fun updateDownloadState(id: String, state: FileDownloadState)

    @Query("UPDATE messages SET filePath = :filePath, downloadState = :state WHERE id = :id")
    suspend fun updateFileDownloadResult(id: String, filePath: String?, state: FileDownloadState)

    @Query("UPDATE messages SET filePath = NULL, downloadState = :state WHERE filePath IS NOT NULL")
    suspend fun clearAllMediaFilePaths(state: FileDownloadState = FileDownloadState.NONE)

    @Query("SELECT COUNT(*) FROM messages")
    suspend fun countMessages(): Int

    @Query("DELETE FROM messages")
    suspend fun clearAllMessages()
}

@Dao
interface CallLogDao {
    @Query("SELECT * FROM call_logs ORDER BY timestamp DESC")
    fun observeAllCallLogs(): Flow<List<CallLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCallLog(log: CallLogEntity)

    @Query("SELECT COUNT(*) FROM call_logs")
    suspend fun countCallLogs(): Int

    @Query("DELETE FROM call_logs")
    suspend fun clearAll()
}

@Dao
interface InstalledGameDao {
    @Query("SELECT * FROM installed_games ORDER BY installedAt DESC")
    fun observeAllGames(): Flow<List<InstalledGameEntity>>

    @Query("SELECT * FROM installed_games ORDER BY installedAt DESC")
    suspend fun getAllGames(): List<InstalledGameEntity>

    @Query("SELECT * FROM installed_games WHERE gameId = :gameId LIMIT 1")
    suspend fun getGame(gameId: String): InstalledGameEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGame(game: InstalledGameEntity)

    @Query("DELETE FROM installed_games WHERE gameId = :gameId")
    suspend fun deleteGame(gameId: String)

    @Query("DELETE FROM installed_games")
    suspend fun clearAllGames()
}

@Dao
interface MeshDao {
    @Query("SELECT * FROM mesh_queued_packets WHERE expiresAt > :now ORDER BY createdAt ASC")
    suspend fun getQueuedPackets(now: Long): List<MeshQueuedPacketEntity>

    @Query("SELECT * FROM mesh_queued_packets WHERE awaitingTargetKey = 1 AND targetPeerId = :targetPeerId AND expiresAt > :now ORDER BY createdAt ASC")
    suspend fun getAwaitingKeyPackets(targetPeerId: String, now: Long): List<MeshQueuedPacketEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQueuedPacket(packet: MeshQueuedPacketEntity)

    @Query("DELETE FROM mesh_queued_packets WHERE packetId = :packetId")
    suspend fun deleteQueuedPacket(packetId: String)

    @Query("DELETE FROM mesh_queued_packets WHERE expiresAt <= :now")
    suspend fun pruneExpiredQueuedPackets(now: Long)

    @Query("SELECT COUNT(*) FROM mesh_queued_packets WHERE isLocalOrigin = 0")
    suspend fun countThirdPartyQueuedPackets(): Int

    @Query(
        "DELETE FROM mesh_queued_packets WHERE packetId IN (" +
            "SELECT packetId FROM mesh_queued_packets WHERE isLocalOrigin = 0 ORDER BY createdAt ASC LIMIT :deleteCount" +
            ")"
    )
    suspend fun deleteOldestThirdPartyQueuedPackets(deleteCount: Int)

    @Query("DELETE FROM mesh_queued_packets")
    suspend fun clearAllQueuedPackets()

    @Query("SELECT EXISTS(SELECT 1 FROM mesh_seen_packets WHERE packetId = :packetId)")
    suspend fun hasSeenPacket(packetId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun markPacketSeen(seen: MeshSeenPacketEntity)

    @Query("DELETE FROM mesh_seen_packets WHERE seenAt < :cutoffMs")
    suspend fun pruneOldSeenPackets(cutoffMs: Long)

    @Query("DELETE FROM mesh_seen_packets")
    suspend fun clearAllSeenPackets()

    @Query("SELECT * FROM mesh_known_peers ORDER BY lastSeenAt DESC")
    suspend fun getAllKnownPeers(): List<MeshKnownPeerEntity>

    @Query("SELECT * FROM mesh_known_peers WHERE peerId = :peerId LIMIT 1")
    suspend fun getKnownPeer(peerId: String): MeshKnownPeerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertKnownPeer(peer: MeshKnownPeerEntity)

    @Query("DELETE FROM mesh_known_peers")
    suspend fun clearAllKnownPeers()
}

@Dao
interface InstalledBotDao {
    @Query("SELECT * FROM installed_bots ORDER BY installedAt DESC")
    fun observeAllBots(): Flow<List<InstalledBotEntity>>

    @Query("SELECT * FROM installed_bots ORDER BY installedAt DESC")
    suspend fun getAllBots(): List<InstalledBotEntity>

    @Query("SELECT * FROM installed_bots WHERE botId = :botId LIMIT 1")
    suspend fun getBot(botId: String): InstalledBotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBot(bot: InstalledBotEntity)

    @Query("DELETE FROM installed_bots WHERE botId = :botId")
    suspend fun deleteBot(botId: String)

    @Query("DELETE FROM installed_bots")
    suspend fun clearAllBots()
}

@Dao
interface GroupBotDao {
    @Query("SELECT * FROM group_bots WHERE chatId = :chatId ORDER BY addedAt ASC")
    fun observeGroupBots(chatId: String): Flow<List<GroupBotEntity>>

    @Query("SELECT * FROM group_bots WHERE chatId = :chatId ORDER BY addedAt ASC")
    suspend fun getGroupBots(chatId: String): List<GroupBotEntity>

    @Query("SELECT * FROM group_bots WHERE chatId = :chatId AND isEnabled = 1 ORDER BY addedAt ASC")
    suspend fun getEnabledGroupBots(chatId: String): List<GroupBotEntity>

    @Query("SELECT * FROM group_bots WHERE botId = :botId")
    suspend fun getAttachmentsForBot(botId: String): List<GroupBotEntity>

    @Query("SELECT * FROM group_bots WHERE chatId = :chatId AND botId = :botId LIMIT 1")
    suspend fun getGroupBot(chatId: String, botId: String): GroupBotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGroupBot(groupBot: GroupBotEntity)

    @Query("UPDATE group_bots SET isEnabled = :enabled WHERE chatId = :chatId AND botId = :botId")
    suspend fun setEnabled(chatId: String, botId: String, enabled: Boolean)

    @Query("UPDATE group_bots SET grantedPermissionsCsv = :permissionsCsv WHERE chatId = :chatId AND botId = :botId")
    suspend fun updatePermissions(chatId: String, botId: String, permissionsCsv: String)

    @Query("UPDATE group_bots SET storageJson = :storageJson, lastError = :lastError, lastRunAt = :lastRunAt, runCount = runCount + 1 WHERE chatId = :chatId AND botId = :botId")
    suspend fun recordExecution(
        chatId: String,
        botId: String,
        storageJson: String,
        lastError: String?,
        lastRunAt: Long
    )

    @Query("UPDATE group_bots SET storageJson = '{}' WHERE chatId = :chatId AND botId = :botId")
    suspend fun clearStorage(chatId: String, botId: String)

    @Query("DELETE FROM group_bots WHERE chatId = :chatId AND botId = :botId")
    suspend fun removeGroupBot(chatId: String, botId: String)

    @Query("DELETE FROM group_bots WHERE botId = :botId")
    suspend fun removeAllByBotId(botId: String)

    @Query("DELETE FROM group_bots WHERE chatId = :chatId")
    suspend fun clearGroupBots(chatId: String)

    @Query("DELETE FROM group_bots")
    suspend fun clearAllGroupBots()
}

data class PluginStorageKey(
    val collection: String,
    val recordId: String
)

@Dao
interface InstalledPluginDao {
    @Query("SELECT * FROM installed_plugins ORDER BY isOfficial DESC, installedAt DESC")
    fun observeInstalledPlugins(): Flow<List<InstalledPluginEntity>>

    @Query("SELECT * FROM installed_plugins ORDER BY isOfficial DESC, installedAt DESC")
    suspend fun getAllPlugins(): List<InstalledPluginEntity>

    @Query("SELECT * FROM installed_plugins WHERE pluginId = :pluginId LIMIT 1")
    suspend fun getPluginById(pluginId: String): InstalledPluginEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlugin(plugin: InstalledPluginEntity)

    @Query("DELETE FROM installed_plugins WHERE pluginId = :pluginId")
    suspend fun deletePluginById(pluginId: String)

    @Query("DELETE FROM installed_plugins")
    suspend fun clearAllPlugins()
}

@Dao
interface PluginStorageDao {
    @Query(
        "SELECT * FROM plugin_storage WHERE pluginId = :pluginId AND collection = :collection AND recordId = :recordId LIMIT 1"
    )
    suspend fun getRecord(pluginId: String, collection: String, recordId: String): PluginStorageEntity?

    @Query(
        "SELECT * FROM plugin_storage WHERE pluginId = :pluginId AND collection = :collection ORDER BY updatedAt ASC, recordId ASC"
    )
    suspend fun listCollection(pluginId: String, collection: String): List<PluginStorageEntity>

    @Query("SELECT DISTINCT collection FROM plugin_storage WHERE pluginId = :pluginId ORDER BY collection ASC")
    suspend fun listCollections(pluginId: String): List<String>

    @Query("SELECT * FROM plugin_storage WHERE pluginId = :pluginId ORDER BY collection ASC, recordId ASC")
    suspend fun getAllRecordsForPlugin(pluginId: String): List<PluginStorageEntity>

    @Query("SELECT COUNT(*) FROM plugin_storage WHERE pluginId = :pluginId")
    suspend fun countRecordsForPlugin(pluginId: String): Int

    @Query("SELECT COALESCE(SUM(LENGTH(CAST(jsonPayload AS BLOB))), 0) FROM plugin_storage WHERE pluginId = :pluginId")
    suspend fun sumPayloadBytesForPlugin(pluginId: String): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecord(record: PluginStorageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecords(records: List<PluginStorageEntity>)

    @Query(
        "DELETE FROM plugin_storage WHERE pluginId = :pluginId AND collection = :collection AND recordId = :recordId"
    )
    suspend fun deleteRecord(pluginId: String, collection: String, recordId: String)

    @Query("DELETE FROM plugin_storage WHERE pluginId = :pluginId AND collection = :collection")
    suspend fun clearCollection(pluginId: String, collection: String)

    @Query("DELETE FROM plugin_storage WHERE pluginId = :pluginId")
    suspend fun clearPluginStorage(pluginId: String)

    @Query("DELETE FROM plugin_storage")
    suspend fun clearAllStorage()

    @androidx.room.Transaction
    suspend fun applyBatch(
        pluginId: String,
        upserts: List<PluginStorageEntity>,
        deletes: List<PluginStorageKey>,
        clearCollections: List<String> = emptyList()
    ) {
        clearCollections.forEach { collection ->
            clearCollection(pluginId, collection)
        }
        deletes.forEach { key ->
            deleteRecord(pluginId, key.collection, key.recordId)
        }
        if (upserts.isNotEmpty()) {
            // Enforce strict scoping even if caller somehow passed a different pluginId
            upsertRecords(upserts.map { it.copy(pluginId = pluginId) })
        }
    }

    @androidx.room.Transaction
    suspend fun replaceAllForPlugin(pluginId: String, records: List<PluginStorageEntity>) {
        clearPluginStorage(pluginId)
        if (records.isNotEmpty()) {
            upsertRecords(records.map { it.copy(pluginId = pluginId) })
        }
    }
}

