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

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Durable offline local reminder scheduler using Android AlarmManager (no external dependencies,
 * no exact-alarm special permission required, zero background JS execution).
 */
object PluginLocalAlarmHelper {
    private const val ACTION_PLUGIN_REMINDER = "ir.peyk.action.PLUGIN_TASK_DUE"
    private const val EXTRA_TASK_ID = "task_id"
    private const val CHANNEL_ID = "peyk_plugin_notifications"
    private val json = Json { ignoreUnknownKeys = true }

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

    fun postReminderNotification(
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
                    CHANNEL_ID,
                    "اعلان افزونه‌های پیک",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }
        val payloadObj = runCatching {
            json.parseToJsonElement(task.payloadJson) as? JsonObject
        }.getOrNull()
        val payloadTitle = payloadObj?.get("title")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.take(80)
        val payloadBody = payloadObj?.get("body")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.take(240)
        val title = payloadTitle ?: "یادآور: $pluginName"
        val body = payloadBody ?: "یادآور زمان‌بندی‌شده افزونه «$pluginName» آماده بررسی است."
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .build()
        runCatching { mgr.notify(task.taskId.hashCode(), notif) }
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
                                PluginLocalAlarmHelper.postReminderNotification(context, plugin.name, task)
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
}
