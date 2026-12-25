package com.example.plugins

import com.example.data.local.PluginTaskDao
import com.example.data.local.PluginTaskEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Bounded, offline-safe persistent task/reminder/retry queue backed by `plugin_tasks`.
 * Provides deduplication, attempt limits, backoff, and connectivity-triggered flush
 * without requiring unrestricted background JS execution or external servers.
 */
class PluginTaskScheduler(
    private val dao: PluginTaskDao? = null,
    private val errorLogRepository: PluginErrorLogRepository? = null
) {
    suspend fun scheduleTask(
        pluginId: String,
        chatId: String,
        kind: String,
        dedupKey: String,
        payloadJson: String,
        scheduledAtMs: Long,
        maxAttempts: Int = 3,
        maxPendingLimit: Int = PeykPluginConstants.MAX_PENDING_TASKS_PER_PLUGIN
    ): Result<PluginTaskEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val targetDao = dao ?: throw IllegalStateException("صف وظایف در دسترس نیست.")
            val cleanDedup = dedupKey.trim().take(80)
            if (cleanDedup.isNotEmpty()) {
                val existing = targetDao.findPendingByDedupKey(pluginId, cleanDedup)
                if (existing != null) {
                    return@runCatching existing
                }
            }
            val pendingCount = targetDao.countPendingForPlugin(pluginId)
            if (pendingCount >= maxPendingLimit.coerceIn(1, PeykPluginConstants.MAX_PENDING_TASKS_PER_PLUGIN)) {
                throw IllegalStateException("سقف تعداد وظایف در انتظار برای این افزونه پر شده است.")
            }
            val now = System.currentTimeMillis()
            val task = PluginTaskEntity(
                taskId = "pt_${UUID.randomUUID().toString().take(12)}",
                pluginId = pluginId,
                chatId = chatId,
                kind = kind.trim().ifBlank { "reminder" }.take(32),
                dedupKey = cleanDedup,
                payloadJson = payloadJson.take(8_192).ifBlank { "{}" },
                status = "PENDING",
                scheduledAt = scheduledAtMs.coerceAtLeast(now),
                attempts = 0,
                maxAttempts = maxAttempts.coerceIn(1, 5),
                createdAt = now,
                updatedAt = now
            )
            targetDao.upsertTask(task)
            task
        }
    }

    suspend fun getTasksForPlugin(pluginId: String): List<PluginTaskEntity> =
        withContext(Dispatchers.IO) {
            dao?.getTasksForPlugin(pluginId).orEmpty()
        }

    suspend fun cancelTask(pluginId: String, taskId: String) = withContext(Dispatchers.IO) {
        dao?.deleteTask(pluginId, taskId)
    }

    suspend fun clearForPlugin(pluginId: String) = withContext(Dispatchers.IO) {
        dao?.clearForPlugin(pluginId)
    }

    /**
     * Executes bounded due tasks with retry/backoff and error isolation.
     */
    suspend fun processDueTasks(
        nowMs: Long = System.currentTimeMillis(),
        handler: suspend (PluginTaskEntity) -> Result<Unit>
    ): Int = withContext(Dispatchers.IO) {
        val targetDao = dao ?: return@withContext 0
        val due = targetDao.getDueTasks(nowMs, limit = 25)
        var processed = 0
        for (task in due) {
            val result = runCatching { handler(task) }.getOrElse { Result.failure(it) }
            if (result.isSuccess) {
                targetDao.updateStatus(task.taskId, "DONE", nowMs)
                processed++
            } else {
                val errMsg = result.exceptionOrNull()?.message ?: "خطا در اجرای وظیفه"
                val nextAttempts = task.attempts + 1
                if (nextAttempts >= task.maxAttempts) {
                    targetDao.upsertTask(
                        task.copy(
                            attempts = nextAttempts,
                            status = "FAILED",
                            lastError = errMsg.take(240),
                            updatedAt = nowMs
                        )
                    )
                    errorLogRepository?.recordError(task.pluginId, "task", "TASK_FAILED", errMsg)
                } else {
                    val backoffMs = 60_000L * (1L shl nextAttempts.coerceAtMost(4))
                    targetDao.upsertTask(
                        task.copy(
                            attempts = nextAttempts,
                            scheduledAt = nowMs + backoffMs,
                            lastError = errMsg.take(240),
                            updatedAt = nowMs
                        )
                    )
                }
            }
        }
        processed
    }
}
