package com.example.plugins

import com.example.data.local.PluginTaskDao
import com.example.data.local.PluginTaskEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Bounded, offline-safe persistent local task/reminder/retry queue backed by `plugin_tasks`.
 *
 * Guarantees:
 * - Zero background JavaScript execution (native-only notifications/status tracking).
 * - Exact UTF-8 byte validation on task payloads.
 * - Optional host `onTaskScheduled` / `onTaskCancelled` hooks wired to Android `AlarmManager`
 *   so local reminders fire reliably even when Wi-Fi Direct is disconnected.
 * - Automatically skips/cancels tasks belonging to uninstalled or disabled plugins.
 */
class PluginTaskScheduler(
    private val dao: PluginTaskDao? = null,
    private val errorLogRepository: PluginErrorLogRepository? = null,
    private val onTaskScheduled: ((PluginTaskEntity) -> Unit)? = null,
    private val onTaskCancelled: ((taskId: String) -> Unit)? = null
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
            val cleanPayload = payloadJson.ifBlank { "{}" }
            PluginUtf8.requireWithinLimit(cleanPayload, 8_192, "داده وظیفه زمان‌بندی‌شده")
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
                payloadJson = cleanPayload,
                status = "PENDING",
                scheduledAt = scheduledAtMs.coerceAtLeast(now),
                attempts = 0,
                maxAttempts = maxAttempts.coerceIn(1, 5),
                createdAt = now,
                updatedAt = now
            )
            targetDao.upsertTask(task)
            runCatching { onTaskScheduled?.invoke(task) }
            task
        }
    }

    suspend fun getTasksForPlugin(pluginId: String): List<PluginTaskEntity> =
        withContext(Dispatchers.IO) {
            dao?.getTasksForPlugin(pluginId).orEmpty()
        }

    suspend fun cancelTask(pluginId: String, taskId: String) = withContext(Dispatchers.IO) {
        dao?.deleteTask(pluginId, taskId)
        runCatching { onTaskCancelled?.invoke(taskId) }
    }

    suspend fun clearForPlugin(pluginId: String) = withContext(Dispatchers.IO) {
        val existing = dao?.getTasksForPlugin(pluginId).orEmpty()
        existing.forEach { runCatching { onTaskCancelled?.invoke(it.taskId) } }
        dao?.clearForPlugin(pluginId)
    }

    /**
     * Executes bounded due tasks with retry/backoff and error isolation.
     * Skips (marks CANCELLED) tasks for deleted or disabled plugins if [isPluginActive] returns false.
     */
    suspend fun processDueTasks(
        nowMs: Long = System.currentTimeMillis(),
        isPluginActive: (suspend (String) -> Boolean)? = null,
        handler: suspend (PluginTaskEntity) -> Result<Unit>
    ): Int = withContext(Dispatchers.IO) {
        val targetDao = dao ?: return@withContext 0
        val due = targetDao.getDueTasks(nowMs, limit = 25)
        var processed = 0
        for (task in due) {
            if (isPluginActive != null && !isPluginActive(task.pluginId)) {
                targetDao.updateStatus(task.taskId, "CANCELLED", nowMs)
                runCatching { onTaskCancelled?.invoke(task.taskId) }
                continue
            }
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
                    val rescheduled = task.copy(
                        attempts = nextAttempts,
                        scheduledAt = nowMs + backoffMs,
                        lastError = errMsg.take(240),
                        updatedAt = nowMs
                    )
                    targetDao.upsertTask(rescheduled)
                    runCatching { onTaskScheduled?.invoke(rescheduled) }
                }
            }
        }
        processed
    }
}
