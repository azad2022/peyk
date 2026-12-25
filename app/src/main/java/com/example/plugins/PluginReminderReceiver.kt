package com.example.plugins

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.PeykApplication
import com.example.data.local.PluginTaskEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Durable offline local reminder scheduler using Android AlarmManager (no external dependencies,
 * no exact-alarm special permission required, zero background JS execution).
 */
object PluginLocalAlarmHelper {
    private const val ACTION_PLUGIN_REMINDER = "ir.peyk.action.PLUGIN_TASK_DUE"
    private const val EXTRA_TASK_ID = "task_id"

    fun schedule(context: Context, task: PluginTaskEntity) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, PluginReminderReceiver::class.java).apply {
            action = ACTION_PLUGIN_REMINDER
            putExtra(EXTRA_TASK_ID, task.taskId)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            task.taskId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val triggerAt = maxOf(System.currentTimeMillis() + 1_000L, task.scheduledAt)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }
    }

    fun cancel(context: Context, taskId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, PluginReminderReceiver::class.java).apply {
            action = ACTION_PLUGIN_REMINDER
            putExtra(EXTRA_TASK_ID, taskId)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            taskId.hashCode(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        runCatching { alarmManager.cancel(pi) }
        runCatching { pi.cancel() }
    }
}

class PluginReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext as? PeykApplication ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.container.pluginTaskScheduler.processDueTasks(
                    isPluginActive = { pid ->
                        app.container.pluginPackageManager.getPluginById(pid)?.isEnabled == true
                    },
                    handler = { task ->
                        runCatching {
                            val plugin = app.container.pluginPackageManager.getPluginById(task.pluginId)
                                ?: return@runCatching Unit
                            if (!plugin.isEnabled) return@runCatching Unit
                            if (task.kind == "reminder") {
                                postLocalReminderNotification(context, plugin.name, task)
                            }
                            Unit
                        }
                    }
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun postLocalReminderNotification(
        context: Context,
        pluginName: String,
        task: PluginTaskEntity
    ) {
        val mgr = NotificationManagerCompat.from(context)
        if (!mgr.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(
                NotificationChannel(
                    "peyk_plugin_notifications",
                    "اعلان افزونه‌های پیک",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }
        val notif = NotificationCompat.Builder(context, "peyk_plugin_notifications")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("یادآور: $pluginName")
            .setContentText(task.dedupKey.ifBlank { "وظیفه زمان‌بندی‌شده آماده است." })
            .setAutoCancel(true)
            .build()
        runCatching { mgr.notify(task.taskId.hashCode(), notif) }
    }
}
