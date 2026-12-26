package com.example.games.ar

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.util.Size
import android.view.Display
import android.view.Surface
import android.view.View
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.example.games.LightWarsArMath
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI

/**
 * Runtime hardware capability probe. Never assumes capabilities from phone model;
 * never requires ARCore or external downloads.
 */
object PeykARCapabilityDetector {
    fun detect(context: Context): PeykARCapabilities {
        val pm = context.packageManager
        val hasCamera = pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
        var hasBack = false
        var hasFront = false
        runCatching {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            cm?.cameraIdList?.forEach { id ->
                val facing = cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_BACK) hasBack = true
                if (facing == CameraCharacteristics.LENS_FACING_FRONT) hasFront = true
            }
        }
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val hasRot = sm?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) != null ||
            sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null
        val hasAccel = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
        val hasMag = sm?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null
        val hasGyro = sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val glEsVersion = am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0
        val hasGles3 = glEsVersion >= 0x00030000
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalRamGb = memInfo.totalMem.toFloat() / (1024f * 1024f * 1024f)
        val cores = Runtime.getRuntime().availableProcessors()

        val tier = when {
            totalRamGb >= 5.5f && cores >= 6 && hasGles3 -> PeykARDeviceTier.HIGH
            totalRamGb >= 3.2f && cores >= 4 -> PeykARDeviceTier.MEDIUM
            else -> PeykARDeviceTier.LOW
        }

        // Real runtime probe against bundled Google ARCore SDK + MediaPipe offline model
        val arCoreInstalled = runCatching {
            pm.getPackageInfo("com.google.ar.core", 0)
            true
        }.getOrDefault(false)
        val arCoreAvailability = runCatching {
            com.google.ar.core.ArCoreApk.getInstance().checkAvailability(context)
        }.getOrNull()
        val arCoreAvailable = arCoreAvailability == com.google.ar.core.ArCoreApk.Availability.SUPPORTED_INSTALLED
        val arCoreStatus = when (arCoreAvailability) {
            com.google.ar.core.ArCoreApk.Availability.SUPPORTED_INSTALLED -> "ready"
            com.google.ar.core.ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED -> "service_not_installed"
            com.google.ar.core.ArCoreApk.Availability.SUPPORTED_APK_TOO_OLD -> "service_outdated"
            com.google.ar.core.ArCoreApk.Availability.UNKNOWN_CHECKING -> "checking"
            else -> "unsupported_using_camera_sensor_fallback"
        }
        val poseModelBundled = PeykMediaPipePoseTracker.isModelBundled(context)
        val poseEstimationAvailable = hasCamera && poseModelBundled
        val bodyEngine = if (poseEstimationAvailable) "mediapipe_pose_landmarker_lite" else "yuv_heuristic_plus_zxing_marker"

        val (recW, recH) = when (tier) {
            PeykARDeviceTier.HIGH -> 640 to 480
            PeykARDeviceTier.MEDIUM -> 480 to 360
            PeykARDeviceTier.LOW -> 320 to 240
        }

        val summary = buildString {
            append(if (hasCamera) "دوربین فعال" else "بدون دوربین")
            append(" • ")
            append(if (hasRot) "ژیروسکوپ AR" else if (hasAccel && hasMag) "شتاب‌سنج + قطب‌نما" else "لمسی")
            append(" • ")
            append(if (arCoreAvailable) "ARCore آماده" else "حالت دوربین + حسگر (بدون ARCore)")
            if (poseEstimationAvailable) append(" • MediaPipe Pose")
        }

        return PeykARCapabilities(
            hasCamera = hasCamera,
            hasBackCamera = hasBack,
            hasFrontCamera = hasFront,
            hasRotationVector = hasRot,
            hasAccelerometer = hasAccel,
            hasMagnetometer = hasMag,
            hasGyroscope = hasGyro,
            hasOpenGlEs3 = hasGles3,
            arCoreInstalled = arCoreInstalled,
            arCoreAvailable = arCoreAvailable,
            arCoreDepthSupported = arCoreAvailable, // Refined dynamically once ARCore Session opens
            arCoreStatus = arCoreStatus,
            bodyTrackingAvailable = hasCamera,
            poseEstimationAvailable = poseEstimationAvailable,
            poseModelBundled = poseModelBundled,
            bodyTrackingEngine = bodyEngine,
            markerTrackingAvailable = hasCamera,
            sharedSpatialSupported = hasCamera,
            recommendedAnalysisWidth = recW,
            recommendedAnalysisHeight = recH,
            deviceTier = tier,
            summaryReason = summary
        )
    }
}

/**
 * Spatial tracking abstraction allowing seamless ARCore integration later while
 * honestly reporting fallback camera+sensor tracking today.
 */
class PeykSpatialTrackingProvider(private val capabilities: PeykARCapabilities) {
    val isArCoreActive: Boolean get() = capabilities.arCoreAvailable
    val activeBackendName: String
        get() = if (isArCoreActive) "arcore" else "camera_sensor_fusion"
}

/**
 * Rotation-safe device orientation tracker with automatic fallback chain:
 * GAME_ROTATION_VECTOR -> ROTATION_VECTOR -> ACCELEROMETER + MAGNETIC_FIELD.
 */
class PeykMotionTrackingProvider(
    private val context: Context,
    private val onMotionUpdate: (PeykARMotionState) -> Unit
) {
    private var sensorManager: SensorManager? = null
    private var listener: SensorEventListener? = null
    private var viewProvider: (() -> View?)? = null
    private var running = false

    private var hasInitialRef = false
    private var referenceAzimuthDeg = 0f
    private var rawLastAz = 0f
    private var rawLastEl = 0f
    private var touchOffsetAz = 0f
    private var touchOffsetEl = 0f
    private var smoothedAz = 0f
    private var smoothedEl = 0f
    private var smoothedRoll = 0f
    private var lastMotionTsMs = 0L
    private var velAzDegSec = 0f
    private var velElDegSec = 0f
    private var sensorAvailable = false
    private var sensorLabel = "کنترل لمسی"

    fun start(viewProvider: () -> View? = { null }) {
        if (running) return
        this.viewProvider = viewProvider
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        sensorManager = sm
        val gameRot = sm?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        val rotVec = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accel = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val mag = sm?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        val activeRot = gameRot ?: rotVec
        val useFusion = activeRot != null
        val hasFallback = accel != null && mag != null

        sensorAvailable = useFusion || hasFallback
        sensorLabel = when {
            gameRot != null -> "ژیروسکوپ AR"
            rotVec != null -> "قطب‌نما + ژیرو"
            hasFallback -> "شتاب‌سنج + قطب‌نما"
            else -> "کنترل لمسی"
        }

        val rotMatrix = FloatArray(9)
        val remapped = FloatArray(9)
        val orientation = FloatArray(3)
        val lastAccel = FloatArray(3)
        val lastMag = FloatArray(3)
        var hasAccelSample = false
        var hasMagSample = false

        fun displayRotation(): Int {
            val vRot = runCatching { viewProvider()?.display?.rotation }.getOrNull()
            if (vRot != null) return vRot
            val dm = context.getSystemService(DisplayManager::class.java)
            return dm?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        }

        fun process(source: FloatArray) {
            val (ax, ay) = when (displayRotation()) {
                Surface.ROTATION_90 -> SensorManager.AXIS_Z to SensorManager.AXIS_MINUS_X
                Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Z
                Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Z to SensorManager.AXIS_X
                else -> SensorManager.AXIS_X to SensorManager.AXIS_Z
            }
            if (!SensorManager.remapCoordinateSystem(source, ax, ay, remapped)) return
            SensorManager.getOrientation(remapped, orientation)
            val az = LightWarsArMath.normalizeAzimuth((orientation[0] * 180.0 / PI).toFloat())
            val el = ((-orientation[1] * 180.0 / PI).toFloat()).coerceIn(-52f, 52f)
            val roll = (orientation[2] * 180.0 / PI).toFloat().coerceIn(-90f, 90f)
            rawLastAz = az
            rawLastEl = el
            if (!hasInitialRef) {
                referenceAzimuthDeg = az
                hasInitialRef = true
            }
            val relAz = LightWarsArMath.normalizeAzimuth((az - referenceAzimuthDeg) + touchOffsetAz)
            val relEl = (el + touchOffsetEl).coerceIn(-46f, 46f)
            val nowMs = SystemClock.elapsedRealtime()
            val prevAz = smoothedAz
            val prevEl = smoothedEl
            smoothedAz = LightWarsArMath.lerpAngleDeg(smoothedAz, relAz, 0.28f)
            smoothedEl += (relEl - smoothedEl) * 0.28f
            smoothedRoll += (roll - smoothedRoll) * 0.22f
            if (lastMotionTsMs > 0L) {
                val dtSec = ((nowMs - lastMotionTsMs).coerceIn(8L, 250L)) / 1000f
                velAzDegSec = velAzDegSec * 0.6f + (PeykSE3Math.shortestAngleDeltaDeg(prevAz, smoothedAz) / dtSec) * 0.4f
                velElDegSec = velElDegSec * 0.6f + ((smoothedEl - prevEl) / dtSec) * 0.4f
            }
            lastMotionTsMs = nowMs
            onMotionUpdate(
                PeykARMotionState(
                    azimuthDeg = smoothedAz,
                    elevationDeg = smoothedEl.coerceIn(-46f, 46f),
                    rollDeg = smoothedRoll,
                    angularVelAzDegSec = velAzDegSec,
                    angularVelElDegSec = velElDegSec,
                    sensorAvailable = true,
                    sensorLabel = sensorLabel
                )
            )
        }

        val evListener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_GAME_ROTATION_VECTOR,
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                        process(rotMatrix)
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        System.arraycopy(event.values, 0, lastAccel, 0, 3)
                        hasAccelSample = true
                        if (!useFusion && hasMagSample &&
                            SensorManager.getRotationMatrix(rotMatrix, null, lastAccel, lastMag)
                        ) {
                            process(rotMatrix)
                        }
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        System.arraycopy(event.values, 0, lastMag, 0, 3)
                        hasMagSample = true
                        if (!useFusion && hasAccelSample &&
                            SensorManager.getRotationMatrix(rotMatrix, null, lastAccel, lastMag)
                        ) {
                            process(rotMatrix)
                        }
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        listener = evListener
        if (sm != null) {
            if (activeRot != null) {
                sm.registerListener(evListener, activeRot, SensorManager.SENSOR_DELAY_GAME)
            } else if (hasFallback) {
                sm.registerListener(evListener, accel, SensorManager.SENSOR_DELAY_GAME)
                sm.registerListener(evListener, mag, SensorManager.SENSOR_DELAY_GAME)
            }
        }
        onMotionUpdate(
            PeykARMotionState(
                azimuthDeg = smoothedAz,
                elevationDeg = smoothedEl,
                rollDeg = smoothedRoll,
                sensorAvailable = sensorAvailable,
                sensorLabel = sensorLabel
            )
        )
        running = true
    }

    fun applyDragDelta(deltaAzDeg: Float, deltaElDeg: Float) {
        touchOffsetAz = LightWarsArMath.normalizeAzimuth(touchOffsetAz + deltaAzDeg)
        touchOffsetEl = (touchOffsetEl + deltaElDeg).coerceIn(-42f, 42f)
        if (!sensorAvailable) {
            smoothedAz = touchOffsetAz
            smoothedEl = touchOffsetEl
            onMotionUpdate(
                PeykARMotionState(
                    azimuthDeg = smoothedAz,
                    elevationDeg = smoothedEl,
                    rollDeg = 0f,
                    sensorAvailable = false,
                    sensorLabel = sensorLabel
                )
            )
        }
    }

    fun calibrate() {
        referenceAzimuthDeg = rawLastAz
        touchOffsetAz = 0f
        touchOffsetEl = 0f
        smoothedAz = 0f
        smoothedEl = if (sensorAvailable) rawLastEl.coerceIn(-30f, 30f) else 0f
        onMotionUpdate(
            PeykARMotionState(
                azimuthDeg = smoothedAz,
                elevationDeg = smoothedEl,
                rollDeg = smoothedRoll,
                sensorAvailable = sensorAvailable,
                sensorLabel = sensorLabel
            )
        )
    }

    fun stop() {
        if (!running) return
        running = false
        listener?.let { sensorManager?.unregisterListener(it) }
        listener = null
    }
}

data class PeykARAnalyzerOutput(
    val timestampMs: Long,
    val frameResult: PeykARFrameAnalysisResult,
    val markerTarget: PeykARTargetBox?,
    val markerPayload: String?,
    val spatialMarkerPayload: String? = null,
    val analysisFps: Float
)

/**
 * Single-owner CameraX Preview + ImageAnalysis controller.
 * - Uses STRATEGY_KEEP_ONLY_LATEST to eliminate frame backlog.
 * - Runs all analysis off the UI thread.
 * - Guarantees ImageProxy.close() on every path including exceptions.
 * - Decodes offline ZXing `PEYK_AR:v1:<peerId>` chest markers & `PEYK_SPATIAL:v1:<session>:<sizeCm>` arena markers.
 * - Optionally forwards in-memory NV21 frames to MediaPipe Pose Landmarker (never persisted or transmitted).
 */
class PeykARCameraController(
    private val context: Context,
    private val capabilities: PeykARCapabilities,
    private val onAnalysisResult: (PeykARAnalyzerOutput) -> Unit,
    private val onPoseFrameNv21: ((nv21: ByteArray, width: Int, height: Int, rotDeg: Int, mirrorX: Boolean) -> Unit)? = null,
    private val onCameraError: (String) -> Unit
) {
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "peyk-ar-analyzer").apply { isDaemon = true }
    }
    private val isDisposed = AtomicBoolean(false)
    private var cameraProvider: ProcessCameraProvider? = null
    private var yBuffer = ByteArray(0)
    private var nv21Buffer = ByteArray(0)

    private var lastAnalysisMs = 0L
    private var lastMarkerMs = 0L
    private var adaptiveMinIntervalMs = when (capabilities.deviceTier) {
        PeykARDeviceTier.HIGH -> 50L
        PeykARDeviceTier.MEDIUM -> 80L
        PeykARDeviceTier.LOW -> 130L
    }
    private var analyzedFramesWindow = 0
    private var fpsWindowStartMs = SystemClock.elapsedRealtime()
    private var currentAnalysisFps = 0f

    private val qrReader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to false
            )
        )
    }

    fun bind(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        options: PeykARTrackingOptions
    ) {
        isDisposed.set(false)
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (isDisposed.get()) return@addListener
            runCatching {
                val provider = future.get()
                cameraProvider = provider
                if (isDisposed.get()) {
                    provider.unbindAll()
                    return@addListener
                }
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(capabilities.recommendedAnalysisWidth, capabilities.recommendedAnalysisHeight),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                        )
                    )
                    .build()
                val useFront = options.preferFrontCamera && provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                val selector = when {
                    useFront -> CameraSelector.DEFAULT_FRONT_CAMERA
                    provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                    provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                    else -> throw IllegalStateException("No camera available")
                }

                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                    .build()
                    .also { useCase ->
                        useCase.setAnalyzer(analysisExecutor) { proxy ->
                            analyzeFrameSafely(proxy, options, mirrorX = useFront)
                        }
                    }

                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
            }.onFailure { err ->
                if (!isDisposed.get()) {
                    onCameraError(err.message ?: "خطا در راه‌اندازی دوربین AR")
                }
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun analyzeFrameSafely(
        imageProxy: ImageProxy,
        options: PeykARTrackingOptions,
        mirrorX: Boolean
    ) {
        val startMs = SystemClock.elapsedRealtime()
        try {
            if (isDisposed.get()) return
            if (startMs - lastAnalysisMs < adaptiveMinIntervalMs) return
            lastAnalysisMs = startMs

            val plane = imageProxy.planes.firstOrNull() ?: return
            val buf = plane.buffer
            val size = buf.remaining()
            val width = imageProxy.width
            val height = imageProxy.height
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride
            val rotDeg = imageProxy.imageInfo.rotationDegrees
            val requiredSize = maxOf(size, rowStride * height)
            if (yBuffer.size < requiredSize) {
                yBuffer = ByteArray(requiredSize)
            }
            buf.get(yBuffer, 0, size)

            val strideStep = when (capabilities.deviceTier) {
                PeykARDeviceTier.HIGH -> 4
                PeykARDeviceTier.MEDIUM -> 5
                PeykARDeviceTier.LOW -> 6
            }

            val frameRes = PeykARFrameAnalyzer.analyzeLuminancePlane(
                yBytes = yBuffer,
                width = width,
                height = height,
                rowStride = rowStride,
                pixelStride = pixelStride,
                strideStep = strideStep,
                rotationDegrees = rotDeg,
                mirrorX = mirrorX,
                detectBodyClusters = options.enableBodyTracking
            )

            // Forward in-memory NV21 frame to MediaPipe Pose Landmarker when enabled
            val poseCb = onPoseFrameNv21
            if (options.enablePoseEstimation && poseCb != null && !frameRes.isLowLight && imageProxy.planes.size >= 3) {
                val needSize = width * height + (width * height) / 2
                if (nv21Buffer.size < needSize) nv21Buffer = ByteArray(needSize)
                val p0 = imageProxy.planes[0]
                val p1 = imageProxy.planes[1]
                val p2 = imageProxy.planes[2]
                val converted = runCatching {
                    PeykYuvConverter.yuv420ToNv21(
                        yBuf = p0.buffer,
                        uBuf = p1.buffer,
                        vBuf = p2.buffer,
                        width = width,
                        height = height,
                        yRowStride = p0.rowStride,
                        yPixelStride = p0.pixelStride,
                        uvRowStride = p1.rowStride,
                        uvPixelStride = p1.pixelStride,
                        out = nv21Buffer
                    )
                }.getOrDefault(false)
                if (converted) {
                    poseCb(nv21Buffer, width, height, rotDeg, mirrorX)
                }
            }

            var markerTarget: PeykARTargetBox? = null
            var markerPayload: String? = null
            var spatialMarkerPayload: String? = null
            if (options.enableMarkerTracking && pixelStride == 1 && !frameRes.isLowLight && (startMs - lastMarkerMs) >= 120L) {
                lastMarkerMs = startMs
                val decoded = runCatching {
                    val src = PlanarYUVLuminanceSource(
                        yBuffer,
                        rowStride,
                        height,
                        0,
                        0,
                        width,
                        height,
                        false
                    )
                    qrReader.decodeWithState(BinaryBitmap(HybridBinarizer(src)))
                }.getOrNull()
                qrReader.reset()
                val text = decoded?.text
                val spatialParsed = PeykARMarkerCodec.parseSpatialAnchorPayload(text)
                if (spatialParsed != null) {
                    spatialMarkerPayload = text
                }
                val markerPeerId = PeykARMarkerCodec.parsePeerId(text)
                if (decoded != null && markerPeerId != null) {
                    val expected = options.expectedOpponentPeerId
                    if (expected.isNullOrBlank() || expected == markerPeerId) {
                        val pts = decoded.resultPoints
                        if (!pts.isNullOrEmpty()) {
                            var minX = width.toFloat()
                            var maxX = 0f
                            var minY = height.toFloat()
                            var maxY = 0f
                            pts.forEach { p ->
                                if (p != null) {
                                    if (p.x < minX) minX = p.x
                                    if (p.x > maxX) maxX = p.x
                                    if (p.y < minY) minY = p.y
                                    if (p.y > maxY) maxY = p.y
                                }
                            }
                            // Expand marker chest tag box slightly to represent full torso target zone
                            val mw = (maxX - minX).coerceAtLeast(width * 0.08f)
                            val mh = (maxY - minY).coerceAtLeast(height * 0.08f)
                            val padX = mw * 0.65f
                            val padTop = mh * 0.50f
                            val padBottom = mh * 0.90f
                            val mapped = PeykARCoordinateMapper.mapNormalizedBox(
                                left = ((minX - padX) / width).coerceIn(0f, 1f),
                                top = ((minY - padTop) / height).coerceIn(0f, 1f),
                                right = ((maxX + padX) / width).coerceIn(0f, 1f),
                                bottom = ((maxY + padBottom) / height).coerceIn(0f, 1f),
                                rotationDegrees = rotDeg,
                                mirrorX = mirrorX
                            )
                            markerTarget = mapped.copy(
                                id = markerPeerId,
                                confidence = 0.96f,
                                source = PeykARTrackingMode.MARKER.wireName,
                                markerPeerId = markerPeerId
                            )
                            markerPayload = text
                        }
                    }
                }
            }

            // Adaptive FPS / latency feedback loop
            analyzedFramesWindow++
            val nowEnd = SystemClock.elapsedRealtime()
            val frameCostMs = nowEnd - startMs
            if (frameCostMs > 55L && adaptiveMinIntervalMs < 200L) {
                adaptiveMinIntervalMs += 15L
            } else if (frameCostMs < 28L && adaptiveMinIntervalMs > 55L) {
                adaptiveMinIntervalMs -= 5L
            }
            val elapsedWin = nowEnd - fpsWindowStartMs
            if (elapsedWin >= 1000L) {
                currentAnalysisFps = (analyzedFramesWindow * 1000f) / elapsedWin.toFloat()
                analyzedFramesWindow = 0
                fpsWindowStartMs = nowEnd
            }

            onAnalysisResult(
                PeykARAnalyzerOutput(
                    timestampMs = System.currentTimeMillis(),
                    frameResult = frameRes,
                    markerTarget = markerTarget,
                    markerPayload = markerPayload,
                    spatialMarkerPayload = spatialMarkerPayload,
                    analysisFps = currentAnalysisFps
                )
            )
        } catch (_: Exception) {
            // Safely drop corrupt frame; imageProxy is ALWAYS closed in finally below
        } finally {
            runCatching { imageProxy.close() }
        }
    }

    fun unbind() {
        isDisposed.set(true)
        runCatching { cameraProvider?.unbindAll() }
        cameraProvider = null
    }

    fun release() {
        unbind()
        runCatching { analysisExecutor.shutdownNow() }
    }
}
