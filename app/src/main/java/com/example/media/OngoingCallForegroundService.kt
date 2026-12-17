package com.example.media

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.PeykApplication
import com.example.R

/**
 * Keeps ongoing Peyk voice and video calls alive while the user switches to other screens
 * inside Peyk or backgrounds the app to use other apps / lock the screen.
 */
class OngoingCallForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_HANGUP -> {
                (applicationContext as? PeykApplication)?.container?.callSessionManager?.endCall()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_TOGGLE_MUTE -> {
                (applicationContext as? PeykApplication)?.container?.callSessionManager?.toggleMute()
                return START_NOT_STICKY
            }

            ACTION_START_OR_UPDATE -> {
                val peerName = intent.getStringExtra(EXTRA_PEER_NAME).orEmpty().ifBlank { "مخاطب پیک" }
                val isVideo = intent.getBooleanExtra(EXTRA_IS_VIDEO, false)
                val isMuted = intent.getBooleanExtra(EXTRA_IS_MUTED, false)
                val statusLabel = intent.getStringExtra(EXTRA_STATUS_LABEL).orEmpty().ifBlank { "در حال مکالمه" }

                val hasAudioPerm = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED

                ensureNotificationChannel()
                val notification = buildCallNotification(
                    peerName = peerName,
                    isVideo = isVideo,
                    isMuted = isMuted,
                    statusLabel = statusLabel
                )

                val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasAudioPerm) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    0
                }

                // On Android 14+ (API 34+), foregroundServiceType="microphone" requires RECORD_AUDIO.
                // Start cleanly when permitted; avoid throwing SecurityException if mic was denied.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !hasAudioPerm) {
                    stopSelf()
                    return START_NOT_STICKY
                }

                val promoted = runCatching {
                    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
                    true
                }.getOrDefault(false)

                if (!promoted) {
                    stopSelf()
                }
                return START_NOT_STICKY
            }

            else -> {
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    private fun stopForegroundCompat() {
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        (applicationContext as? PeykApplication)?.container?.callSessionManager?.endCall()
        stopForegroundCompat()
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        stopForegroundCompat()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "تماس فعال صوتی و تصویری",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "تداوم برقراری تماس هنگام خروج از صفحه تماس یا کار با برنامه‌های دیگر"
                    setSound(null, null)
                    enableVibration(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildCallNotification(
        peerName: String,
        isVideo: Boolean,
        isMuted: Boolean,
        statusLabel: String
    ): Notification {
        val openCallIntent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_OPEN_ACTIVE_CALL
            putExtra(EXTRA_OPEN_ACTIVE_CALL, true)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openCallPendingIntent = PendingIntent.getActivity(
            this,
            2001,
            openCallIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val muteIntent = Intent(this, OngoingCallForegroundService::class.java).apply {
            action = ACTION_TOGGLE_MUTE
        }
        val mutePendingIntent = PendingIntent.getService(
            this,
            2002,
            muteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val hangupIntent = Intent(this, OngoingCallForegroundService::class.java).apply {
            action = ACTION_HANGUP
        }
        val hangupPendingIntent = PendingIntent.getService(
            this,
            2003,
            hangupIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val titlePrefix = if (isVideo) "تماس تصویری با" else "تماس صوتی با"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("$titlePrefix $peerName")
            .setContentText("$statusLabel • لمس برای بازگشت به تماس")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setUsesChronometer(false)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openCallPendingIntent)
            .addAction(
                if (isMuted) android.R.drawable.ic_lock_silent_mode_off else android.R.drawable.ic_lock_silent_mode,
                if (isMuted) "باصدا" else "بی‌صدا",
                mutePendingIntent
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "قطع تماس",
                hangupPendingIntent
            )
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "peyk_ongoing_call"
        private const val NOTIFICATION_ID = 4902

        const val ACTION_OPEN_ACTIVE_CALL = "com.example.action.OPEN_ACTIVE_CALL"
        const val EXTRA_OPEN_ACTIVE_CALL = "extra_open_active_call"

        private const val ACTION_START_OR_UPDATE = "com.example.action.ONGOING_CALL_START_OR_UPDATE"
        private const val ACTION_STOP = "com.example.action.ONGOING_CALL_STOP"
        private const val ACTION_HANGUP = "com.example.action.ONGOING_CALL_HANGUP"
        private const val ACTION_TOGGLE_MUTE = "com.example.action.ONGOING_CALL_TOGGLE_MUTE"

        private const val EXTRA_PEER_NAME = "extra_peer_name"
        private const val EXTRA_IS_VIDEO = "extra_is_video"
        private const val EXTRA_IS_MUTED = "extra_is_muted"
        private const val EXTRA_STATUS_LABEL = "extra_status_label"

        fun sync(
            context: Context,
            peerName: String,
            isVideo: Boolean,
            isMuted: Boolean,
            statusLabel: String
        ) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            val intent = Intent(context, OngoingCallForegroundService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_PEER_NAME, peerName)
                putExtra(EXTRA_IS_VIDEO, isVideo)
                putExtra(EXTRA_IS_MUTED, isMuted)
                putExtra(EXTRA_STATUS_LABEL, statusLabel)
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, OngoingCallForegroundService::class.java))
            }
        }
    }
}
