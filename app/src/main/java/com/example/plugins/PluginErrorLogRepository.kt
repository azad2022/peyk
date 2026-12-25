package com.example.plugins

import com.example.data.local.PluginErrorLogDao
import com.example.data.local.PluginErrorLogEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext

/**
 * Bounded error-log repository isolating runtime/bridge/session/event/task errors per plugin.
 */
class PluginErrorLogRepository(
    private val dao: PluginErrorLogDao? = null
) {
    fun observeRecentLogs(limit: Int = 100): Flow<List<PluginErrorLogEntity>> =
        dao?.observeRecentLogs(limit) ?: flowOf(emptyList())

    fun observeLogsForPlugin(pluginId: String, limit: Int = 50): Flow<List<PluginErrorLogEntity>> =
        dao?.observeLogsForPlugin(pluginId, limit) ?: flowOf(emptyList())

    suspend fun getLogsForPlugin(pluginId: String, limit: Int = 50): List<PluginErrorLogEntity> =
        withContext(Dispatchers.IO) {
            dao?.getLogsForPlugin(pluginId, limit).orEmpty()
        }

    private val lastLoggedByKey = java.util.concurrent.ConcurrentHashMap<String, Long>()

    suspend fun recordError(
        pluginId: String,
        stage: String,
        code: String,
        message: String
    ) = withContext(Dispatchers.IO) {
        val target = dao ?: return@withContext
        val now = System.currentTimeMillis()
        val key = "$pluginId|$code"
        val prev = lastLoggedByKey[key]
        if (prev != null && now - prev < 2_000L) {
            return@withContext
        }
        lastLoggedByKey[key] = now
        runCatching {
            target.insertLog(
                PluginErrorLogEntity(
                    pluginId = pluginId,
                    stage = stage.take(32),
                    code = code.take(48),
                    message = message.take(400),
                    createdAt = now
                )
            )
            target.trimLogsForPlugin(pluginId, PeykPluginConstants.MAX_ERROR_LOGS_PER_PLUGIN)
        }
    }

    suspend fun clearForPlugin(pluginId: String) = withContext(Dispatchers.IO) {
        dao?.clearForPlugin(pluginId)
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        dao?.clearAll()
    }
}
