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

