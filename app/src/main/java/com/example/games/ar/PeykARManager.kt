package com.example.games.ar

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.View
import androidx.camera.view.PreviewView
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.Executors

/**
 * Unified Peyk AR Runtime V2 orchestrator shared across native AR games
 * (`Light Wars AR`, `Laser Tag AR`) and sandboxed `.peykgame` WebView games via `window.PeykGame.ar`.
 *
 * Integrates:
 * - Real Google ARCore (Session, Motion Tracking, Plane Detection, Depth API, Point Cloud, Mesh, Hit Test, Anchors)
 * - Real offline MediaPipe Pose Landmarker (33-joint 3D skeleton, torso-only safety box)
 * - CameraX + ZXing QR markers (`PEYK_AR:v1:<peerId>` & `PEYK_SPATIAL:v1:<session>:<sizeCm>`) fallback
 * - Shared SE(3) Multiplayer Spatial Coordinate Frame
 * - Multi-target tracking (velocity, depth distance fusion, TRACKING/COASTING/LOST)
 * - Sensor-fused Aim Tracking & ShotProof generation
 *
 * Strictly privacy-preserving: camera frames stay strictly in memory on device,
 * never saved to disk, and never transmitted to any peer or server.
 */
class PeykARManager(
    context: Context
) {
    private val appContext = context.applicationContext
    val capabilities: PeykARCapabilities = PeykARCapabilityDetector.detect(appContext)
    val spatialProvider = PeykSpatialTrackingProvider(capabilities)
    val sharedFrame = PeykSharedSpatialFrame()
    val targetTracker = PeykARTargetTracker()
    val aimTracker = PeykARAimTracker()

    private val _trackingState = MutableStateFlow(
        PeykARTrackingState(
            cameraAvailable = capabilities.hasCamera,
            sensorAvailable = capabilities.hasRotationVector || (capabilities.hasAccelerometer && capabilities.hasMagnetometer),
            arCoreAvailable = capabilities.arCoreAvailable,
            deviceTier = capabilities.deviceTier,
            poseEngineActive = if (capabilities.poseEstimationAvailable) "ready" else "yuv_heuristic_fallback",
            statusReason = capabilities.summaryReason
        )
    )
    val trackingState: StateFlow<PeykARTrackingState> = _trackingState.asStateFlow()

    private val _planes = MutableStateFlow<List<PeykARPlane>>(emptyList())
    val planes: StateFlow<List<PeykARPlane>> = _planes.asStateFlow()

    private val _anchors = MutableStateFlow<List<PeykARAnchorInfo>>(emptyList())
    val anchors: StateFlow<List<PeykARAnchorInfo>> = _anchors.asStateFlow()

    private val _depthSummary = MutableStateFlow(PeykARDepthSummary(supported = capabilities.arCoreDepthSupported))
    val depthSummary: StateFlow<PeykARDepthSummary> = _depthSummary.asStateFlow()

    private val poseExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "peyk-mediapipe-pose").apply { isDaemon = true }
    }
    private val poseTracker = PeykMediaPipePoseTracker(
        context = appContext,
        deviceTier = capabilities.deviceTier,
        onPoseResult = ::handlePoseResults,
        onEngineStateChanged = { engineName, active ->
            _trackingState.update {
                it.copy(poseEngineActive = if (active) engineName else "yuv_heuristic_fallback")
            }
        }
    )

    private var arCoreController: PeykARCoreController? = null
    private var arCoreSurfaceView: GLSurfaceView? = null
    private var cameraController: PeykARCameraController? = null
    private var activeOptions = PeykARTrackingOptions()
    private var selectedTargetId: String? = null
    private var lastSelectedSeenMs: Long = 0L
    @Volatile private var latestSkeletons: List<PeykARBodySkeleton> = emptyList()
    @Volatile private var lastPoseTimestampMs: Long = 0L

    private val motionProvider = PeykMotionTrackingProvider(appContext) { motion ->
        _trackingState.update { prev ->
            val aim = aimTracker.computeAimState(
                motion = motion,
                cameraPoseLocal = prev.cameraPoseLocal,
                primaryTarget = prev.target,
                sharedFrame = sharedFrame
            )
            prev.copy(
                sensorAvailable = motion.sensorAvailable,
                motion = motion,
                aim = aim,
                timestamp = System.currentTimeMillis()
            )
        }
    }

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
        if ((options.enablePoseEstimation || options.enableBodyTracking) && capabilities.poseModelBundled) {
            poseExecutor.execute { poseTracker.initialize() }
        }
        arCoreController?.configureOptions(options)
        _trackingState.update { prev ->
            prev.copy(
                trackingAvailable = prev.cameraActive || prev.arCoreActive || prev.sensorAvailable,
                trackingMode = resolveTrackingMode(prev.arCoreActive, prev.cameraActive, prev.sensorAvailable, options)
            )
        }
    }

    /**
     * Binds a real Google ARCore GL surface view with live camera background, Plane Detection,
     * Depth API, Point Cloud, Scene Mesh, Hit Testing, Anchors, and in-memory Pose frame dispatch.
     */
    fun bindArCoreSurfaceView(
        surfaceView: GLSurfaceView,
        options: PeykARTrackingOptions = activeOptions,
        onError: (String) -> Unit = {}
    ): Boolean {
        activeOptions = options
        if (!capabilities.arCoreAvailable) {
            onError("ARCore روی این دستگاه نصب یا پشتیبانی نمی‌شود.")
            return false
        }
        stopCameraOnly()
        if ((options.enablePoseEstimation || options.enableBodyTracking) && capabilities.poseModelBundled) {
            poseExecutor.execute { poseTracker.initialize() }
        }
        val controller = PeykARCoreController(
            context = appContext,
            deviceTier = capabilities.deviceTier,
            sharedFrame = sharedFrame,
            onFrameSnapshot = ::handleArCoreSnapshot,
            onCameraImageForVision = { nv21, w, h, rotDeg ->
                if (options.enablePoseEstimation && poseTracker.isReady) {
                    poseTracker.processNv21Async(nv21, w, h, rotDeg, mirrorX = false)
                }
            },
            onError = { msg ->
                _trackingState.update {
                    it.copy(
                        arCoreActive = false,
                        trackingState = "stopped",
                        trackingFailureReason = msg,
                        statusReason = msg
                    )
                }
                onError(msg)
            }
        )
        controller.configureOptions(options)
        arCoreController = controller
        arCoreSurfaceView = surfaceView
        surfaceView.preserveEGLContextOnPause = true
        surfaceView.setEGLContextClientVersion(2)
        surfaceView.setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        surfaceView.setRenderer(controller)
        surfaceView.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        val ok = controller.createAndResume()
        if (ok) {
            surfaceView.onResume()
            _trackingState.update {
                it.copy(
                    arCoreActive = true,
                    cameraActive = true,
                    trackingAvailable = true,
                    trackingState = "tracking",
                    trackingMode = PeykARTrackingMode.ARCORE_SPATIAL,
                    statusReason = "ARCore فعال (عمق، سطوح و Anchor سه‌بعدی)"
                )
            }
        }
        return ok
    }

    fun pauseArCore() {
        runCatching { arCoreSurfaceView?.onPause() }
        arCoreController?.pause()
        _trackingState.update { it.copy(trackingState = if (it.arCoreActive) "paused" else it.trackingState) }
    }

    fun resumeArCore() {
        val ctrl = arCoreController ?: return
        if (ctrl.createAndResume()) {
            runCatching { arCoreSurfaceView?.onResume() }
            _trackingState.update { it.copy(trackingState = "tracking", arCoreActive = true) }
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
        if ((options.enablePoseEstimation || options.enableBodyTracking) && capabilities.poseModelBundled) {
            poseExecutor.execute { poseTracker.initialize() }
        }
        val controller = PeykARCameraController(
            context = appContext,
            capabilities = capabilities,
            onAnalysisResult = ::handleFrameAnalysis,
            onPoseFrameNv21 = { nv21, w, h, rotDeg, mirrorX ->
                if (options.enablePoseEstimation && poseTracker.isReady) {
                    poseTracker.processNv21Async(nv21, w, h, rotDeg, mirrorX)
                }
            },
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

    private fun handleArCoreSnapshot(snap: PeykARCoreFrameSnapshot) {
        _planes.value = snap.planes
        _anchors.value = snap.anchors
        _depthSummary.value = snap.depthSummary
        val camShared = snap.cameraPoseLocal?.let { sharedFrame.localToSharedPose(it) }
        val aim = aimTracker.computeAimState(
            motion = _trackingState.value.motion,
            cameraPoseLocal = snap.cameraPoseLocal,
            primaryTarget = _trackingState.value.target,
            sharedFrame = sharedFrame,
            nowMs = snap.timestampMs
        )
        _trackingState.update { prev ->
            prev.copy(
                timestamp = snap.timestampMs,
                arCoreActive = true,
                trackingState = snap.trackingState,
                trackingFailureReason = snap.trackingFailureReason,
                cameraPoseLocal = snap.cameraPoseLocal,
                cameraPoseShared = camShared,
                lightIntensity = snap.lightIntensity,
                planeCount = snap.planes.size,
                anchorCount = snap.anchors.size,
                pointCloudCount = snap.pointCloud.size,
                depthActive = snap.depthSummary.active,
                centerDepthM = snap.depthSummary.centerDepthM,
                sharedFrame = sharedFrame.getState(),
                aim = aim,
                trackingMode = when {
                    prev.target?.source == PeykARTrackingMode.MARKER.wireName -> PeykARTrackingMode.MARKER
                    prev.target?.source == PeykARTrackingMode.POSE_MEDIAPIPE.wireName -> PeykARTrackingMode.POSE_MEDIAPIPE
                    else -> PeykARTrackingMode.ARCORE_SPATIAL
                }
            )
        }
    }

    private fun handlePoseResults(skeletons: List<PeykARBodySkeleton>) {
        val now = System.currentTimeMillis()
        latestSkeletons = skeletons
        lastPoseTimestampMs = now
        val poseBoxes = skeletons.mapNotNull { it.torsoBox }
        if (poseBoxes.isEmpty()) return

        val (primary, trackedList) = targetTracker.update(
            detections = poseBoxes,
            nowMs = now,
            depthSampler = { nx, ny -> arCoreController?.sampleDepthAt(nx, ny) },
            selectedTargetId = selectedTargetId
        )
        val mainSkeleton = skeletons.firstOrNull()?.let { sk ->
            val depthM = primary?.estimatedDistanceM ?: sk.estimatedDistanceM
            sk.copy(estimatedDistanceM = depthM)
        }
        val aim = aimTracker.computeAimState(
            motion = _trackingState.value.motion,
            cameraPoseLocal = _trackingState.value.cameraPoseLocal,
            primaryTarget = primary,
            sharedFrame = sharedFrame,
            nowMs = now
        )
        _trackingState.update { prev ->
            // Prefer fresh QR marker target when locked; otherwise MediaPipe Pose torso!
            val keepMarker = prev.target?.source == PeykARTrackingMode.MARKER.wireName &&
                prev.target.status == PeykARTargetStatus.TRACKING.wireName
            val finalTarget = if (keepMarker) prev.target else primary
            prev.copy(
                timestamp = now,
                targetDetected = finalTarget != null,
                targetId = finalTarget?.markerPeerId ?: finalTarget?.id,
                confidence = finalTarget?.confidence ?: 0f,
                multipleTargetsDetected = !keepMarker && trackedList.size >= 2,
                poseEngineActive = poseTracker.engineName,
                trackingMode = if (keepMarker) PeykARTrackingMode.MARKER else PeykARTrackingMode.POSE_MEDIAPIPE,
                target = finalTarget,
                candidates = trackedList,
                skeleton = mainSkeleton,
                aim = aim,
                statusReason = when {
                    keepMarker -> "نشانگر حریف قفل شد"
                    trackedList.size >= 2 -> "چند نفر با MediaPipe Pose شناسایی شدند"
                    finalTarget != null -> "اسکلت و بالاتنه با MediaPipe Pose قفل شد"
                    else -> prev.statusReason
                }
            )
        }
    }

    private fun handleFrameAnalysis(out: PeykARAnalyzerOutput) {
        val now = out.timestampMs
        val rawMarker = out.markerTarget
        val poseFresh = (now - lastPoseTimestampMs) <= 600L && latestSkeletons.isNotEmpty()
        val poseBoxes = if (poseFresh) latestSkeletons.mapNotNull { it.torsoBox } else emptyList()

        // If a shared arena QR marker is scanned, auto-align shared spatial frame when sessionId matches!
        val spatialPayload = out.spatialMarkerPayload
        if (!spatialPayload.isNullOrBlank()) {
            val parsed = PeykARMarkerCodec.parseSpatialAnchorPayload(spatialPayload)
            if (parsed != null && (activeOptions.sessionId.isNullOrBlank() || activeOptions.sessionId == parsed.first)) {
                val refPose = arCoreController?.getLatestCameraPose()
                    ?: PeykSE3Math.poseFromYawDeg(PeykVec3(0f, 0f, -1.0f), _trackingState.value.motion.azimuthDeg)
                sharedFrame.alignToReferenceAnchor(
                    sessionId = parsed.first,
                    localAnchorPose = refPose,
                    method = "qr_spatial_anchor",
                    markerSizeCm = parsed.second,
                    confidence = 0.94f,
                    nowMs = now
                )
            }
        }

        val detections = when {
            rawMarker != null -> listOf(rawMarker) + poseBoxes.filterNot {
                PeykARCoordinateMapper.isRoughlySameTarget(it, rawMarker, 0.22f)
            }
            poseFresh -> poseBoxes
            else -> out.frameResult.candidates
        }

        if (!selectedTargetId.isNullOrBlank() && detections.none { it.id == selectedTargetId || it.markerPeerId == selectedTargetId }) {
            if (now - lastSelectedSeenMs > 1_200L) selectedTargetId = null
        }

        val (primary, trackedList) = targetTracker.update(
            detections = detections,
            nowMs = now,
            depthSampler = { nx, ny -> arCoreController?.sampleDepthAt(nx, ny) },
            selectedTargetId = selectedTargetId
        )

        val mode = when {
            rawMarker != null -> PeykARTrackingMode.MARKER
            primary?.source == PeykARTrackingMode.MARKER.wireName -> PeykARTrackingMode.MARKER
            primary?.source == PeykARTrackingMode.POSE_MEDIAPIPE.wireName -> PeykARTrackingMode.POSE_MEDIAPIPE
            primary != null -> PeykARTrackingMode.BODY_HEURISTIC
            arCoreController?.isRunning == true -> PeykARTrackingMode.ARCORE_SPATIAL
            _trackingState.value.sensorAvailable -> PeykARTrackingMode.SENSOR_ONLY
            else -> PeykARTrackingMode.NONE
        }

        val reason = when {
            out.frameResult.isLowLight -> "نور محیط کم است"
            out.frameResult.isBlurry -> "تصویر تار است؛ گوشی را ثابت‌تر نگه دارید"
            rawMarker != null -> "نشانگر حریف قفل شد"
            primary?.source == PeykARTrackingMode.POSE_MEDIAPIPE.wireName -> "اسکلت بالاتنه (MediaPipe Pose)"
            out.frameResult.multipleTargetsDetected -> "چند نفر در تصویر هستند؛ حریف را انتخاب یا نشانگر اسکن کنید"
            primary != null -> "محدوده بالاتنه شناسایی شد (Heuristic)"
            else -> "در حال جستجوی هدف..."
        }

        val aim = aimTracker.computeAimState(
            motion = _trackingState.value.motion,
            cameraPoseLocal = _trackingState.value.cameraPoseLocal,
            primaryTarget = primary,
            sharedFrame = sharedFrame,
            nowMs = now
        )

        _trackingState.update { prev ->
            prev.copy(
                timestamp = now,
                cameraActive = cameraController != null || arCoreController?.isRunning == true,
                trackingAvailable = true,
                trackingMode = mode,
                targetDetected = primary != null,
                targetId = primary?.markerPeerId ?: primary?.id,
                markerPayload = out.markerPayload,
                spatialMarkerPayload = spatialPayload ?: prev.spatialMarkerPayload,
                confidence = primary?.confidence ?: 0f,
                multipleTargetsDetected = rawMarker == null && trackedList.size >= 2,
                isLowLight = out.frameResult.isLowLight,
                isBlurry = out.frameResult.isBlurry,
                luminance = out.frameResult.luminance,
                sharpnessScore = out.frameResult.sharpnessScore,
                analysisFps = out.analysisFps,
                target = primary,
                candidates = trackedList,
                skeleton = if (poseFresh) latestSkeletons.firstOrNull() else null,
                sharedFrame = sharedFrame.getState(),
                aim = aim,
                statusReason = reason
            )
        }
    }

    // --- Public ARCore & Spatial APIs for Native Games + JS SDK ---
    fun hitTest(normX: Float, normY: Float, onResult: (List<PeykARHitResult>) -> Unit) {
        val ctrl = arCoreController
        if (ctrl == null || !ctrl.isRunning) {
            onResult(emptyList())
            return
        }
        ctrl.performHitTestAsync(normX, normY, onResult)
    }

    fun createAnchorAtScreen(
        normX: Float,
        normY: Float,
        label: String = "anchor",
        ownerPeerId: String? = null,
        onCreated: (PeykARAnchorInfo?) -> Unit
    ) {
        val ctrl = arCoreController
        if (ctrl == null || !ctrl.isRunning) {
            onCreated(null)
            return
        }
        ctrl.createAnchorAtScreen(normX, normY, label, ownerPeerId) { info ->
            _anchors.value = ctrl.getLatestAnchors()
            onCreated(info)
        }
    }

    fun createAnchorAtPose(
        localPose: PeykRigidPose,
        label: String = "anchor",
        ownerPeerId: String? = null,
        onCreated: (PeykARAnchorInfo?) -> Unit
    ) {
        val ctrl = arCoreController
        if (ctrl == null || !ctrl.isRunning) {
            onCreated(null)
            return
        }
        ctrl.createAnchorAtPose(localPose, label, ownerPeerId) { info ->
            _anchors.value = ctrl.getLatestAnchors()
            onCreated(info)
        }
    }

    fun moveAnchor(id: String, newLocalPose: PeykRigidPose, onMoved: (Boolean) -> Unit = {}) {
        val ctrl = arCoreController
        if (ctrl == null || !ctrl.isRunning) {
            onMoved(false)
            return
        }
        ctrl.moveAnchor(id, newLocalPose) { ok ->
            if (ok) _anchors.value = ctrl.getLatestAnchors()
            onMoved(ok)
        }
    }

    fun removeAnchor(id: String): Boolean {
        val ctrl = arCoreController ?: return false
        val ok = ctrl.removeAnchor(id)
        if (ok) _anchors.value = ctrl.getLatestAnchors()
        return ok
    }

    fun getPointCloud(maxPoints: Int = 256): List<PeykARPointCloudSample> =
        arCoreController?.getLatestPointCloud(maxPoints) ?: emptyList()

    fun getSceneMesh(): PeykARMeshChunk? = arCoreController?.getLatestMesh()

    fun sampleDepthAt(normX: Float, normY: Float): Float? = arCoreController?.sampleDepthAt(normX, normY)

    fun alignSharedFrameManual(
        sessionId: String,
        markerSizeCm: Float = 16f,
        method: String = "arcore_plane_manual"
    ): PeykARSharedFrameState {
        val localPose = arCoreController?.getLatestCameraPose()
            ?: PeykSE3Math.poseFromYawDeg(PeykVec3(0f, 0f, 0f), _trackingState.value.motion.azimuthDeg)
        val updated = sharedFrame.alignToReferenceAnchor(
            sessionId = sessionId,
            localAnchorPose = localPose,
            method = method,
            markerSizeCm = markerSizeCm,
            confidence = if (arCoreController?.isRunning == true) 0.90f else 0.65f
        )
        _trackingState.update { it.copy(sharedFrame = updated) }
        return updated
    }

    fun buildShotProof(weaponId: String): PeykARShotProof =
        aimTracker.buildShotProof(weaponId = weaponId, trackingState = _trackingState.value)

    fun applyDragDelta(deltaAzDeg: Float, deltaElDeg: Float) {
        motionProvider.applyDragDelta(deltaAzDeg, deltaElDeg)
    }

    fun calibrate() {
        motionProvider.calibrate()
        aimTracker.resetCalibration()
        targetTracker.clear()
    }

    fun stopCameraOnly() {
        cameraController?.release()
        cameraController = null
        arCoreController?.close()
        arCoreController = null
        arCoreSurfaceView = null
        targetTracker.clear()
        selectedTargetId = null
        latestSkeletons = emptyList()
        _planes.value = emptyList()
        _anchors.value = emptyList()
        _depthSummary.value = PeykARDepthSummary(supported = capabilities.arCoreDepthSupported)
        _trackingState.update {
            it.copy(
                cameraActive = false,
                arCoreActive = false,
                trackingState = "stopped",
                targetDetected = false,
                targetId = null,
                markerPayload = null,
                target = null,
                candidates = emptyList(),
                skeleton = null,
                confidence = 0f,
                multipleTargetsDetected = false,
                isLowLight = false,
                isBlurry = false,
                analysisFps = 0f,
                planeCount = 0,
                anchorCount = 0,
                pointCloudCount = 0,
                depthActive = false,
                centerDepthM = null,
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
        poseTracker.release()
        runCatching { poseExecutor.shutdownNow() }
    }

    private fun resolveTrackingMode(
        arCoreActive: Boolean,
        cameraActive: Boolean,
        sensorAvailable: Boolean,
        options: PeykARTrackingOptions
    ): PeykARTrackingMode = when {
        arCoreActive && options.enableSpatialTracking -> PeykARTrackingMode.ARCORE_SPATIAL
        cameraActive && options.enableMarkerTracking -> PeykARTrackingMode.MARKER
        cameraActive && options.enablePoseEstimation && poseTracker.isReady -> PeykARTrackingMode.POSE_MEDIAPIPE
        cameraActive && options.enableBodyTracking -> PeykARTrackingMode.BODY_HEURISTIC
        sensorAvailable -> PeykARTrackingMode.SENSOR_ONLY
        else -> PeykARTrackingMode.NONE
    }
}
