package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DismissedRoomDao {
    @Query("SELECT EXISTS(SELECT 1 FROM dismissed_rooms WHERE chatId = :chatId)")
    suspend fun isDismissed(chatId: String): Boolean

    @Query("SELECT chatId FROM dismissed_rooms")
    suspend fun getAllDismissedChatIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun markDismissed(entity: DismissedRoomEntity)

    @Query("DELETE FROM dismissed_rooms WHERE chatId = :chatId")
    suspend fun clearDismissed(chatId: String)

    @Query("DELETE FROM dismissed_rooms")
    suspend fun clearAll()
}

@Dao
interface PluginScopeGrantDao {
    @Query("SELECT * FROM plugin_scope_grants WHERE pluginId = :pluginId ORDER BY scopeKey ASC")
    fun observeGrantsForPlugin(pluginId: String): Flow<List<PluginScopeGrantEntity>>

    @Query("SELECT * FROM plugin_scope_grants WHERE pluginId = :pluginId ORDER BY scopeKey ASC")
    suspend fun getGrantsForPlugin(pluginId: String): List<PluginScopeGrantEntity>

    @Query("SELECT * FROM plugin_scope_grants WHERE pluginId = :pluginId AND scopeKey = :scopeKey LIMIT 1")
    suspend fun getGrant(pluginId: String, scopeKey: String): PluginScopeGrantEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGrant(grant: PluginScopeGrantEntity)

    @Query("DELETE FROM plugin_scope_grants WHERE pluginId = :pluginId AND scopeKey = :scopeKey")
    suspend fun deleteGrant(pluginId: String, scopeKey: String)

    @Query("DELETE FROM plugin_scope_grants WHERE pluginId = :pluginId")
    suspend fun clearGrantsForPlugin(pluginId: String)

    @Query("DELETE FROM plugin_scope_grants")
    suspend fun clearAll()
}

@Dao
interface ChatPluginConfigDao {
    @Query("SELECT * FROM chat_plugin_configs WHERE chatId = :chatId ORDER BY updatedAt DESC")
    fun observeConfigsForChat(chatId: String): Flow<List<ChatPluginConfigEntity>>

    @Query("SELECT * FROM chat_plugin_configs WHERE chatId = :chatId AND isEnabled = 1 ORDER BY updatedAt DESC")
    suspend fun getEnabledForChat(chatId: String): List<ChatPluginConfigEntity>

    @Query("SELECT * FROM chat_plugin_configs WHERE chatId = :chatId ORDER BY updatedAt DESC")
    suspend fun getConfigsForChat(chatId: String): List<ChatPluginConfigEntity>

    @Query("SELECT * FROM chat_plugin_configs WHERE chatId = :chatId AND pluginId = :pluginId LIMIT 1")
    suspend fun getConfig(chatId: String, pluginId: String): ChatPluginConfigEntity?

    @Query("SELECT * FROM chat_plugin_configs WHERE pluginId = :pluginId ORDER BY updatedAt DESC")
    suspend fun getConfigsForPlugin(pluginId: String): List<ChatPluginConfigEntity>

    @Query("SELECT * FROM chat_plugin_configs ORDER BY updatedAt DESC")
    fun observeAllConfigs(): Flow<List<ChatPluginConfigEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConfig(config: ChatPluginConfigEntity)

    @Query("DELETE FROM chat_plugin_configs WHERE chatId = :chatId AND pluginId = :pluginId")
    suspend fun deleteConfig(chatId: String, pluginId: String)

    @Query("DELETE FROM chat_plugin_configs WHERE chatId = :chatId")
    suspend fun clearForChat(chatId: String)

    @Query("DELETE FROM chat_plugin_configs WHERE pluginId = :pluginId")
    suspend fun clearForPlugin(pluginId: String)

    @Query("DELETE FROM chat_plugin_configs")
    suspend fun clearAll()
}

@Dao
interface PluginSessionDao {
    @Query("SELECT * FROM plugin_sessions ORDER BY updatedAt DESC")
    fun observeAllSessions(): Flow<List<PluginSessionEntity>>

    @Query("SELECT * FROM plugin_sessions WHERE status IN ('ACTIVE', 'INVITED') ORDER BY updatedAt DESC")
    fun observeActiveSessions(): Flow<List<PluginSessionEntity>>

    @Query("SELECT * FROM plugin_sessions WHERE status = 'ACTIVE' ORDER BY updatedAt DESC")
    suspend fun getActiveSessions(): List<PluginSessionEntity>

    @Query("SELECT * FROM plugin_sessions WHERE chatId = :chatId ORDER BY updatedAt DESC")
    fun observeSessionsForChat(chatId: String): Flow<List<PluginSessionEntity>>

    @Query("SELECT * FROM plugin_sessions WHERE pluginId = :pluginId ORDER BY updatedAt DESC")
    suspend fun getSessionsForPlugin(pluginId: String): List<PluginSessionEntity>

    @Query("SELECT * FROM plugin_sessions WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getSession(sessionId: String): PluginSessionEntity?

    @Query("SELECT * FROM plugin_sessions WHERE sessionId = :sessionId LIMIT 1")
    fun observeSession(sessionId: String): Flow<PluginSessionEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: PluginSessionEntity)

    @Query("DELETE FROM plugin_sessions WHERE sessionId = :sessionId")
    suspend fun deleteSession(sessionId: String)

    @Query("DELETE FROM plugin_sessions WHERE pluginId = :pluginId")
    suspend fun clearForPlugin(pluginId: String)

    @Query("DELETE FROM plugin_sessions WHERE chatId = :chatId")
    suspend fun clearForChat(chatId: String)

    @Query("DELETE FROM plugin_sessions")
    suspend fun clearAll()
}

@Dao
interface PluginPendingActionDao {
    @Query("SELECT * FROM plugin_pending_actions WHERE sessionId = :sessionId ORDER BY timestamp ASC, seq ASC LIMIT :limit")
    suspend fun getOldestForSession(sessionId: String, limit: Int): List<PluginPendingActionEntity>

    @Query("SELECT COUNT(*) FROM plugin_pending_actions WHERE sessionId = :sessionId")
    suspend fun countForSession(sessionId: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(action: PluginPendingActionEntity): Long

    @Query("DELETE FROM plugin_pending_actions WHERE sessionId = :sessionId AND actionId = :actionId")
    suspend fun deleteAction(sessionId: String, actionId: String)

    @Query("DELETE FROM plugin_pending_actions WHERE sessionId = :sessionId")
    suspend fun clearForSession(sessionId: String)

    @Query("DELETE FROM plugin_pending_actions WHERE pluginId = :pluginId")
    suspend fun clearForPlugin(pluginId: String)

    @Query("DELETE FROM plugin_pending_actions")
    suspend fun clearAll()
}

@Dao
interface PluginErrorLogDao {
    @Query("SELECT * FROM plugin_error_logs ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecentLogs(limit: Int = 100): Flow<List<PluginErrorLogEntity>>

    @Query("SELECT * FROM plugin_error_logs WHERE pluginId = :pluginId ORDER BY createdAt DESC LIMIT :limit")
    fun observeLogsForPlugin(pluginId: String, limit: Int = 50): Flow<List<PluginErrorLogEntity>>

    @Query("SELECT * FROM plugin_error_logs WHERE pluginId = :pluginId ORDER BY createdAt DESC LIMIT :limit")
    suspend fun getLogsForPlugin(pluginId: String, limit: Int = 50): List<PluginErrorLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: PluginErrorLogEntity)

    @Query(
        "DELETE FROM plugin_error_logs WHERE pluginId = :pluginId AND id NOT IN (" +
            "SELECT id FROM plugin_error_logs WHERE pluginId = :pluginId ORDER BY createdAt DESC LIMIT :keepCount" +
            ")"
    )
    suspend fun trimLogsForPlugin(pluginId: String, keepCount: Int = 50)

    @Query("DELETE FROM plugin_error_logs WHERE pluginId = :pluginId")
    suspend fun clearForPlugin(pluginId: String)

    @Query("DELETE FROM plugin_error_logs")
    suspend fun clearAll()
}

@Dao
interface PluginTaskDao {
    @Query("SELECT * FROM plugin_tasks WHERE status = 'PENDING' AND scheduledAt <= :now ORDER BY scheduledAt ASC LIMIT :limit")
    suspend fun getDueTasks(now: Long, limit: Int = 25): List<PluginTaskEntity>

    @Query("SELECT * FROM plugin_tasks WHERE pluginId = :pluginId ORDER BY scheduledAt ASC")
    suspend fun getTasksForPlugin(pluginId: String): List<PluginTaskEntity>

    @Query("SELECT * FROM plugin_tasks WHERE pluginId = :pluginId AND dedupKey = :dedupKey AND status = 'PENDING' LIMIT 1")
    suspend fun findPendingByDedupKey(pluginId: String, dedupKey: String): PluginTaskEntity?

    @Query("SELECT COUNT(*) FROM plugin_tasks WHERE pluginId = :pluginId AND status = 'PENDING'")
    suspend fun countPendingForPlugin(pluginId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: PluginTaskEntity)

    @Query("UPDATE plugin_tasks SET status = :status, updatedAt = :updatedAt WHERE taskId = :taskId")
    suspend fun updateStatus(taskId: String, status: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM plugin_tasks WHERE taskId = :taskId AND pluginId = :pluginId")
    suspend fun deleteTask(pluginId: String, taskId: String)

    @Query("DELETE FROM plugin_tasks WHERE pluginId = :pluginId")
    suspend fun clearForPlugin(pluginId: String)

    @Query("DELETE FROM plugin_tasks")
    suspend fun clearAll()
}
