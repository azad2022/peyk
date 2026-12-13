package com.example.media

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.PeykApplication
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Foreground service compliant with Android 14+ (API 34+) `mediaProjection` requirements.
 * Promotes to foreground BEFORE invoking `MediaProjectionManager.getMediaProjection(...)`,
 * captures display frames via `VirtualDisplay` + `ImageReader`, handles `rowStride` padding,
 * and pushes frames cleanly into `CallMediaEngine`.
 */
class ScreenCaptureForegroundService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var reusableStagingBitmap: Bitmap? = null
    private var projectionCallback: MediaProjection.Callback? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopCaptureInternal()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                ensureNotificationChannel()
                val notification = buildOngoingNotification()
                val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                } else {
                    0
                }
                val foregroundStarted = runCatching {
                    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
                    true
                }.getOrDefault(false)

                if (!foregroundStarted) {
                    _lastError.value = "امکان راه‌اندازی سرویس اشتراک‌گذاری صفحه وجود ندارد."
                    stopCaptureInternal()
                    stopSelf()
                    return START_NOT_STICKY
                }

                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData = extractResultData(intent)
                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    _lastError.value = "مجوز دسترسی به صفحه نمایش تایید نشد."
                    stopCaptureInternal()
                    stopSelf()
                    return START_NOT_STICKY
                }

                startCapture(resultCode, resultData)
                return START_NOT_STICKY
            }

            else -> {
                stopCaptureInternal()
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun extractResultData(intent: Intent): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
    }

    private fun startCapture(resultCode: Int, resultData: Intent) {
        stopCaptureInternal()
        _lastError.value = null

        val started = runCatching {
            val projectionManager =
                getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = projectionManager.getMediaProjection(resultCode, resultData)
                ?: error("MediaProjection null")
            mediaProjection = projection

            val callback = object : MediaProjection.Callback() {
                override fun onStop() {
                    mainHandler.post {
                        stopCaptureInternal()
                        stopSelf()
                    }
                }
            }
            projectionCallback = callback
            projection.registerCallback(callback, mainHandler)

            val (screenW, screenH, densityDpi) = resolveDisplayMetrics()
            val quality = (applicationContext as? PeykApplication)
                ?.container
                ?.callMediaEngine
                ?.let { CallMediaEngine.screenShareMaxDimForQuality(it.currentVideoQuality()) }
                ?: DEFAULT_MAX_CAPTURE_DIM
            val (captureW, captureH) = CallMediaEngine.computeScreenCaptureSize(
                screenWidth = screenW,
                screenHeight = screenH,
                maxDim = quality
            )

            val thread = HandlerThread("PeykScreenCapture", Process.THREAD_PRIORITY_BACKGROUND)
            thread.start()
            captureThread = thread
            val handler = Handler(thread.looper)
            captureHandler = handler

            val reader = ImageReader.newInstance(captureW, captureH, PixelFormat.RGBA_8888, 2)
            imageReader = reader
            reader.setOnImageAvailableListener({ r -> processAvailableImage(r) }, handler)

            virtualDisplay = projection.createVirtualDisplay(
                "PeykScreenShare",
                captureW,
                captureH,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler
            )
            true
        }.getOrElse { err ->
            _lastError.value = err.localizedMessage ?: "خطا در شروع اشتراک‌گذاری صفحه"
            false
        }

        if (started) {
            _isCapturing.value = true
        } else {
            stopCaptureInternal()
            stopSelf()
        }
    }

    private fun processAvailableImage(reader: ImageReader) {
        val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return
        try {
            val plane = image.planes.firstOrNull() ?: return
            val buffer = plane.buffer ?: return
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val imgWidth = image.width
            val imgHeight = image.height
            if (imgWidth <= 0 || imgHeight <= 0 || pixelStride <= 0) return

            val rowPadding = (rowStride - pixelStride * imgWidth).coerceAtLeast(0)
            val bufferWidth = imgWidth + (rowPadding / pixelStride)
            if (bufferWidth < imgWidth) return

            var staging = reusableStagingBitmap
            if (staging == null || staging.width != bufferWidth || staging.height != imgHeight || staging.isRecycled) {
                staging?.recycle()
                staging = Bitmap.createBitmap(bufferWidth, imgHeight, Bitmap.Config.ARGB_8888)
                reusableStagingBitmap = staging
            }
            buffer.rewind()
            staging.copyPixelsFromBuffer(buffer)

            val engine = (applicationContext as? PeykApplication)?.container?.callMediaEngine ?: return
            if (bufferWidth == imgWidth) {
                engine.pushScreenShareBitmap(staging)
            } else {
                val cropped = Bitmap.createBitmap(staging, 0, 0, imgWidth, imgHeight)
                try {
                    engine.pushScreenShareBitmap(cropped)
                } finally {
                    if (cropped !== staging && !cropped.isRecycled) {
                        cropped.recycle()
                    }
                }
            }
        } catch (_: Throwable) {
            // Safely ignore transient buffer states during teardown or rotation
        } finally {
            runCatching { image.close() }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveDisplayMetrics(): Triple<Int, Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val densityDpi = resources.configuration.densityDpi.takeIf { it > 0 }
            ?: DisplayMetrics.DENSITY_HIGH
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            val w = bounds.width().coerceAtLeast(360)
            val h = bounds.height().coerceAtLeast(640)
            return Triple(w, h, densityDpi)
        }
        val metrics = DisplayMetrics()
        val display = wm.defaultDisplay
        runCatching { display?.getRealMetrics(metrics) }.onFailure {
            runCatching { display?.getMetrics(metrics) }
        }
        val w = metrics.widthPixels.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels.coerceAtLeast(360)
        val h = metrics.heightPixels.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels.coerceAtLeast(640)
        val dpi = metrics.densityDpi.takeIf { it > 0 } ?: densityDpi
        return Triple(w, h, dpi)
    }

    private fun stopCaptureInternal() {
        _isCapturing.value = false
        runCatching { imageReader?.setOnImageAvailableListener(null, null) }
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        val projection = mediaProjection
        val callback = projectionCallback
        if (projection != null && callback != null) {
            runCatching { projection.unregisterCallback(callback) }
        }
        projectionCallback = null
        runCatching { projection?.stop() }
        mediaProjection = null
        captureHandler?.removeCallbacksAndMessages(null)
        captureHandler = null
        runCatching { captureThread?.quitSafely() }
        captureThread = null
        runCatching { reusableStagingBitmap?.recycle() }
        reusableStagingBitmap = null
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        stopCaptureInternal()
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        stopCaptureInternal()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "اشتراک‌گذاری صفحه تماس تصویری",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "نمایش وضعیت اشتراک‌گذاری صفحه گوشی هنگام تماس ویدیویی در پیک"
                    setSound(null, null)
                    enableVibration(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildOngoingNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            1001,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, ScreenCaptureForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1002,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("اشتراک‌گذاری صفحه در تماس ویدیویی")
            .setContentText("صفحه گوشی شما در حال ارسال برای مخاطب است")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentPendingIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "توقف اشتراک",
                stopPendingIntent
            )
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "peyk_screen_share"
        private const val NOTIFICATION_ID = 4901
        private const val DEFAULT_MAX_CAPTURE_DIM = 640

        private const val ACTION_START = "com.example.action.SCREEN_SHARE_START"
        private const val ACTION_STOP = "com.example.action.SCREEN_SHARE_STOP"
        private const val EXTRA_RESULT_CODE = "extra_result_code"
        private const val EXTRA_RESULT_DATA = "extra_result_data"

        private val _isCapturing = MutableStateFlow(false)
        val isCapturing: StateFlow<Boolean> = _isCapturing.asStateFlow()

        private val _lastError = MutableStateFlow<String?>(null)
        val lastError: StateFlow<String?> = _lastError.asStateFlow()

        fun clearError() {
            _lastError.value = null
        }

        fun start(context: Context, resultCode: Int, resultData: Intent) {
            val intent = Intent(context, ScreenCaptureForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, resultData)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            _isCapturing.value = false
            runCatching {
                context.stopService(Intent(context, ScreenCaptureForegroundService::class.java))
            }
        }
    }
}
