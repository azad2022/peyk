package com.example.games.ar

import android.content.Context
import android.view.View
import androidx.camera.view.PreviewView
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Unified Peyk AR Runtime orchestrator shared across native AR games
 * (`Light Wars AR`, `Laser Tag AR`) and sandboxed `.peykgame` WebView games via `window.PeykGame.ar`.
 *
 * Strictly privacy-preserving: camera frames are analyzed strictly in-memory on device,
 * never saved, and never transmitted to any peer or server.
 */
class PeykARManager(
    context: Context
) {
    private val appContext = context.applicationContext
    val capabilities: PeykARCapabilities = PeykARCapabilityDetector.detect(appContext)
    val spatialProvider = PeykSpatialTrackingProvider(capabilities)

    private val _trackingState = MutableStateFlow(
        PeykARTrackingState(
            cameraAvailable = capabilities.hasCamera,
            sensorAvailable = capabilities.hasRotationVector || (capabilities.hasAccelerometer && capabilities.hasMagnetometer),
            arCoreAvailable = capabilities.arCoreAvailable,
            deviceTier = capabilities.deviceTier,
            statusReason = capabilities.summaryReason
        )
    )
    val trackingState: StateFlow<PeykARTrackingState> = _trackingState.asStateFlow()

    private val motionProvider = PeykMotionTrackingProvider(appContext) { motion ->
        _trackingState.update { prev ->
            prev.copy(
                sensorAvailable = motion.sensorAvailable,
                motion = motion,
                timestamp = System.currentTimeMillis()
            )
        }
    }

    private var cameraController: PeykARCameraController? = null
    private var activeOptions = PeykARTrackingOptions()
    private var smoothedTarget: PeykARTargetBox? = null
    private var selectedTargetId: String? = null
    private var lastSelectedSeenMs: Long = 0L
    private var lastTargetSeenMs: Long = 0L

    fun setCameraPermissionGranted(granted: Boolean) {
        _trackingState.update {
            it.copy(
                cameraPermissionGranted = granted,
                statusReason = if (granted) capabilities.summaryReason else "مجوز دوربین داده نشده؛ حالت جایگزین فعال است."
            )
        }
        if (!granted) {
            stopCameraOnly()
        }
    }

    fun selectTargetCandidate(candidateId: String?) {
        selectedTargetId = candidateId
        lastSelectedSeenMs = System.currentTimeMillis()
    }

    fun startTracking(
        options: PeykARTrackingOptions = PeykARTrackingOptions(),
        viewProvider: () -> View? = { null }
    ) {
        activeOptions = options
        if (options.enableMotionSensors) {
            motionProvider.start(viewProvider)
        }
        _trackingState.update { prev ->
            prev.copy(
                trackingAvailable = prev.cameraActive || prev.sensorAvailable,
                trackingMode = when {
                    spatialProvider.isArCoreActive && options.enableSpatialTracking -> PeykARTrackingMode.ARCORE_SPATIAL
                    prev.cameraActive && options.enableMarkerTracking -> PeykARTrackingMode.MARKER
                    prev.cameraActive && options.enableBodyTracking -> PeykARTrackingMode.BODY_HEURISTIC
                    prev.sensorAvailable -> PeykARTrackingMode.SENSOR_ONLY
                    else -> PeykARTrackingMode.NONE
                }
            )
        }
    }

    fun bindCameraPreview(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        options: PeykARTrackingOptions = activeOptions,
        onCameraError: (String) -> Unit = {}
    ) {
        activeOptions = options
        if (!capabilities.hasCamera) {
            onCameraError("دوربین روی این دستگاه در دسترس نیست.")
            return
        }
        stopCameraOnly()
        val controller = PeykARCameraController(
            context = appContext,
            capabilities = capabilities,
            onAnalysisResult = ::handleFrameAnalysis,
            onCameraError = { msg ->
                _trackingState.update {
                    it.copy(
                        cameraActive = false,
                        trackingMode = if (it.sensorAvailable) PeykARTrackingMode.SENSOR_ONLY else PeykARTrackingMode.NONE,
                        statusReason = msg
                    )
                }
                onCameraError(msg)
            }
        )
        cameraController = controller
        _trackingState.update {
            it.copy(
                cameraActive = true,
                trackingAvailable = true
            )
        }
        controller.bind(lifecycleOwner, previewView, options)
    }

    private fun handleFrameAnalysis(out: PeykARAnalyzerOutput) {
        val now = out.timestampMs
        val rawMarker = out.markerTarget
        val candidates = if (rawMarker != null) {
            listOf(rawMarker) + out.frameResult.candidates.filterNot {
                PeykARCoordinateMapper.isRoughlySameTarget(it, rawMarker, 0.22f)
            }
        } else {
            out.frameResult.candidates
        }

        val chosen: PeykARTargetBox? = when {
            rawMarker != null -> rawMarker
            !selectedTargetId.isNullOrBlank() -> {
                val match = candidates.firstOrNull { it.id == selectedTargetId }
                if (match != null) {
                    lastSelectedSeenMs = now
                    match
                } else {
                    if (now - lastSelectedSeenMs > 1_200L) {
                        selectedTargetId = null
                    }
                    candidates.firstOrNull()
                }
            }
            else -> candidates.firstOrNull()
        }

        // Smooth bounding box transitions to keep targeting reticle rock-steady
        val smoothed = if (chosen != null) {
            lastTargetSeenMs = now
            val prev = smoothedTarget
            if (prev != null && PeykARCoordinateMapper.isRoughlySameTarget(prev, chosen, 0.24f) && prev.source == chosen.source) {
                val a = if (chosen.source == PeykARTrackingMode.MARKER.wireName) 0.55f else 0.34f
                chosen.copy(
                    left = prev.left + (chosen.left - prev.left) * a,
                    top = prev.top + (chosen.top - prev.top) * a,
                    right = prev.right + (chosen.right - prev.right) * a,
                    bottom = prev.bottom + (chosen.bottom - prev.bottom) * a,
                    centerX = prev.centerX + (chosen.centerX - prev.centerX) * a,
                    centerY = prev.centerY + (chosen.centerY - prev.centerY) * a,
                    torsoX = prev.torsoX + (chosen.torsoX - prev.torsoX) * a,
                    torsoY = prev.torsoY + (chosen.torsoY - prev.torsoY) * a
                )
            } else {
                chosen
            }
        } else if (smoothedTarget != null && (now - lastTargetSeenMs) <= 450L) {
            // Brief grace hold prevents flicker during rapid motion
            smoothedTarget!!.copy(confidence = (smoothedTarget!!.confidence * 0.85f).coerceAtLeast(0.15f))
        } else {
            null
        }
        smoothedTarget = smoothed

        val mode = when {
            rawMarker != null -> PeykARTrackingMode.MARKER
            smoothed?.source == PeykARTrackingMode.MARKER.wireName -> PeykARTrackingMode.MARKER
            smoothed != null -> PeykARTrackingMode.BODY_HEURISTIC
            spatialProvider.isArCoreActive -> PeykARTrackingMode.ARCORE_SPATIAL
            _trackingState.value.sensorAvailable -> PeykARTrackingMode.SENSOR_ONLY
            else -> PeykARTrackingMode.NONE
        }

        val reason = when {
            out.frameResult.isLowLight -> "نور محیط کم است"
            out.frameResult.isBlurry -> "تصویر تار است؛ گوشی را ثابت‌تر نگه دارید"
            rawMarker != null -> "نشانگر حریف قفل شد"
            out.frameResult.multipleTargetsDetected -> "چند نفر در تصویر هستند؛ حریف را انتخاب یا نشانگر اسکن کنید"
            smoothed != null -> "محدوده بالاتنه شناسایی شد"
            else -> "در حال جستجوی هدف..."
        }

        _trackingState.update { prev ->
            prev.copy(
                timestamp = now,
                cameraActive = cameraController != null,
                trackingAvailable = true,
                trackingMode = mode,
                targetDetected = smoothed != null,
                targetId = smoothed?.markerPeerId ?: smoothed?.id,
                markerPayload = out.markerPayload,
                confidence = smoothed?.confidence ?: 0f,
                multipleTargetsDetected = rawMarker == null && out.frameResult.multipleTargetsDetected,
                isLowLight = out.frameResult.isLowLight,
                isBlurry = out.frameResult.isBlurry,
                luminance = out.frameResult.luminance,
                sharpnessScore = out.frameResult.sharpnessScore,
                analysisFps = out.analysisFps,
                target = smoothed,
                candidates = candidates,
                statusReason = reason
            )
        }
    }

    fun applyDragDelta(deltaAzDeg: Float, deltaElDeg: Float) {
        motionProvider.applyDragDelta(deltaAzDeg, deltaElDeg)
    }

    fun calibrate() {
        motionProvider.calibrate()
        smoothedTarget = null
    }

    fun stopCameraOnly() {
        cameraController?.release()
        cameraController = null
        smoothedTarget = null
        selectedTargetId = null
        _trackingState.update {
            it.copy(
                cameraActive = false,
                targetDetected = false,
                targetId = null,
                markerPayload = null,
                target = null,
                candidates = emptyList(),
                confidence = 0f,
                multipleTargetsDetected = false,
                isLowLight = false,
                isBlurry = false,
                analysisFps = 0f,
                trackingMode = if (it.sensorAvailable) PeykARTrackingMode.SENSOR_ONLY else PeykARTrackingMode.NONE
            )
        }
    }

    fun stopTracking() {
        stopCameraOnly()
        motionProvider.stop()
    }

    fun release() {
        stopTracking()
    }
}
