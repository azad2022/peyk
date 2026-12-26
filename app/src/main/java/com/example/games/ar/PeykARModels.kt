package com.example.games.ar

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.abs

/**
 * Standard AR capabilities that a `.peykgame` manifest may request.
 * Games only receive capabilities they declared AND the device/user granted.
 */
object PeykARCapabilityNames {
    const val CAMERA = "camera"
    const val MOTION_SENSORS = "motionSensors"
    const val BODY_TRACKING = "bodyTracking"
    const val POSE_ESTIMATION = "poseEstimation"
    const val MARKER_TRACKING = "markerTracking"
    const val SPATIAL_TRACKING = "spatialTracking"
    const val AR_CORE = "arCore"
    const val DEPTH_SENSING = "depthSensing"
    const val PLANE_DETECTION = "planeDetection"
    const val POINT_CLOUD = "pointCloud"
    const val SCENE_MESH = "sceneMesh"
    const val ANCHORS = "anchors"
    const val SHARED_SPATIAL = "sharedSpatial"
    const val HAPTICS = "haptics"
    const val AUDIO = "audio"

    val ALL: Set<String> = setOf(
        CAMERA,
        MOTION_SENSORS,
        BODY_TRACKING,
        POSE_ESTIMATION,
        MARKER_TRACKING,
        SPATIAL_TRACKING,
        AR_CORE,
        DEPTH_SENSING,
        PLANE_DETECTION,
        POINT_CLOUD,
        SCENE_MESH,
        ANCHORS,
        SHARED_SPATIAL,
        HAPTICS,
        AUDIO
    )

    val CAMERA_REQUIRED: Set<String> = setOf(
        CAMERA,
        BODY_TRACKING,
        POSE_ESTIMATION,
        MARKER_TRACKING,
        SPATIAL_TRACKING,
        AR_CORE,
        DEPTH_SENSING,
        PLANE_DETECTION,
        POINT_CLOUD,
        SCENE_MESH,
        ANCHORS,
        SHARED_SPATIAL
    )
}

@Serializable
enum class PeykARTrackingMode(val wireName: String) {
    NONE("none"),
    SENSOR_ONLY("sensor"),
    MARKER("marker"),
    BODY_HEURISTIC("body_heuristic"),
    POSE_MEDIAPIPE("mediapipe_pose"),
    ARCORE_SPATIAL("arcore")
}

@Serializable
enum class PeykARDeviceTier(val wireName: String) {
    LOW("low"),
    MEDIUM("medium"),
    HIGH("high")
}

@Serializable
enum class PeykARTargetStatus(val wireName: String) {
    TRACKING("tracking"),
    COASTING("coasting"),
    LOST("lost")
}

@Serializable
data class PeykVec3(
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f
)

@Serializable
data class PeykQuat(
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f,
    val w: Float = 1f
)

@Serializable
data class PeykRigidPose(
    val position: PeykVec3 = PeykVec3(),
    val rotation: PeykQuat = PeykQuat()
) {
    companion object {
        val IDENTITY = PeykRigidPose()
    }
}

@Serializable
data class PeykARPoseJoint(
    val index: Int,
    val name: String,
    val x: Float,
    val y: Float,
    val z: Float = 0f,
    val visibility: Float = 0f,
    val presence: Float = 0f
)

@Serializable
data class PeykARBodySkeleton(
    val personIndex: Int = 0,
    val timestampMs: Long = 0L,
    val joints: List<PeykARPoseJoint> = emptyList(),
    val torsoBox: PeykARTargetBox? = null,
    val shoulderWidthNorm: Float = 0f,
    val torsoHeightNorm: Float = 0f,
    val facingYawDeg: Float = 0f,
    val confidence: Float = 0f,
    val estimatedDistanceM: Float = 3.0f,
    val worldTorsoPos: PeykVec3? = null,
    val engine: String = "mediapipe_pose_landmarker_lite"
)

@Serializable
data class PeykARPlane(
    val id: String,
    val type: String, // "horizontal_up" | "horizontal_down" | "vertical"
    val centerPose: PeykRigidPose,
    val extentX: Float,
    val extentZ: Float,
    val polygon: List<PeykVec3> = emptyList(),
    val trackingState: String = "tracking"
)

@Serializable
data class PeykARAnchorInfo(
    val id: String,
    val label: String = "",
    val localPose: PeykRigidPose,
    val sharedPose: PeykRigidPose? = null,
    val trackingState: String = "tracking",
    val ownerPeerId: String? = null,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
)

@Serializable
data class PeykARHitResult(
    val hitType: String, // "plane" | "depth_point" | "point" | "instant_placement"
    val distanceM: Float,
    val localPose: PeykRigidPose,
    val sharedPose: PeykRigidPose? = null,
    val normal: PeykVec3 = PeykVec3(0f, 1f, 0f),
    val planeId: String? = null
)

@Serializable
data class PeykARDepthSummary(
    val supported: Boolean = false,
    val active: Boolean = false,
    val source: String = "none", // "arcore_depth" | "target_estimate" | "none"
    val width: Int = 0,
    val height: Int = 0,
    val centerDepthM: Float? = null,
    val minDepthM: Float? = null,
    val maxDepthM: Float? = null,
    val gridCols: Int = 0,
    val gridRows: Int = 0,
    val gridMeters: List<Float> = emptyList(),
    val timestampMs: Long = 0L
)

@Serializable
data class PeykARPointCloudSample(
    val x: Float,
    val y: Float,
    val z: Float,
    val confidence: Float
)

@Serializable
data class PeykARMeshChunk(
    val version: Int = 0,
    val source: String = "arcore_plane_depth_fusion",
    val vertices: List<Float> = emptyList(), // packed x,y,z
    val indices: List<Int> = emptyList(),    // packed triangle indices
    val planeCount: Int = 0,
    val depthPointCount: Int = 0,
    val timestampMs: Long = 0L
)

@Serializable
data class PeykARSharedObject(
    val id: String,
    val kind: String = "generic",
    val sharedPose: PeykRigidPose,
    val scale: Float = 1f,
    val ownerPeerId: String = "",
    val locked: Boolean = false,
    val payloadJson: String = "{}",
    val version: Int = 1,
    val updatedAtMs: Long = 0L
)

@Serializable
data class PeykARSharedFrameState(
    val aligned: Boolean = false,
    val sessionId: String = "",
    val method: String = "none", // "qr_spatial_anchor" | "arcore_plane_manual" | "none"
    val markerSizeCm: Float = 16f,
    val confidence: Float = 0f,
    val referenceLocalPose: PeykRigidPose? = null,
    val updatedAtMs: Long = 0L,
    val statusReason: String = "هم‌ترازی فضایی انجام نشده"
)

@Serializable
data class PeykARAimState(
    val aimScreenX: Float = 0.5f,
    val aimScreenY: Float = 0.5f,
    val azimuthDeg: Float = 0f,
    val elevationDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val angularVelAzDegSec: Float = 0f,
    val angularVelElDegSec: Float = 0f,
    val rayOriginLocal: PeykVec3 = PeykVec3(),
    val rayDirectionLocal: PeykVec3 = PeykVec3(0f, 0f, -1f),
    val rayOriginShared: PeykVec3? = null,
    val rayDirectionShared: PeykVec3? = null,
    val calibratedOffsetX: Float = 0f,
    val calibratedOffsetY: Float = 0f,
    val lockTargetId: String? = null,
    val lockScore: Float = 0f,
    val predictedTorsoX: Float? = null,
    val predictedTorsoY: Float? = null,
    val source: String = "sensor", // "arcore_camera_ray" | "sensor_fusion" | "touch_fallback"
    val timestampMs: Long = 0L
)

@Serializable
data class PeykARShotProof(
    val shotId: String,
    val weaponId: String = "pulse",
    val timestampMs: Long = 0L,
    val trackingAgeMs: Long = 0L,
    val trackingMode: String = "none",
    val targetId: String? = null,
    val markerPeerId: String? = null,
    val markerVerified: Boolean = false,
    val confidence: Float = 0f,
    val depthDistanceM: Float? = null,
    val aimScreenX: Float = 0.5f,
    val aimScreenY: Float = 0.5f,
    val aimState: PeykARAimState = PeykARAimState(),
    val targetBox: PeykARTargetBox? = null,
    val sharedFrameAligned: Boolean = false
)

@Serializable
data class PeykARTargetBox(
    val id: String = "opponent",
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val centerX: Float,
    val centerY: Float,
    val torsoX: Float,
    val torsoY: Float,
    val shoulderWidth: Float = 0.22f,
    val confidence: Float = 0f,
    val source: String = "body_heuristic", // "mediapipe_pose" | "marker" | "body_heuristic"
    val markerPeerId: String? = null,
    val estimatedDistanceM: Float = 3.0f,
    val depthVerified: Boolean = false,
    val velocityX: Float = 0f,
    val velocityY: Float = 0f,
    val speedNormPerSec: Float = 0f,
    val status: String = PeykARTargetStatus.TRACKING.wireName,
    val worldPosition: PeykVec3? = null,
    val sharedPosition: PeykVec3? = null,
    val lostAgeMs: Long = 0L
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)

    /** Torso hit box intentionally excludes head/face/eyes for safe Laser Tag gameplay. */
    fun containsTorsoHit(aimX: Float, aimY: Float, tolerance: Float = 0.03f): Boolean {
        val torsoTop = (top + height * 0.16f).coerceIn(0f, 1f)
        val torsoBottom = (top + height * 0.72f).coerceIn(torsoTop, 1f)
        val padX = (width * 0.10f + tolerance).coerceAtLeast(0.03f)
        val padY = tolerance.coerceAtLeast(0.025f)
        return aimX in (left - padX)..(right + padX) && aimY in (torsoTop - padY)..(torsoBottom + padY)
    }

    /** Precise core-center hit inside the chest region (not face/head). */
    fun isPreciseCoreHit(aimX: Float, aimY: Float, radius: Float = 0.07f): Boolean {
        val dx = aimX - torsoX
        val dy = aimY - torsoY
        return (dx * dx + dy * dy) <= (radius * radius)
    }
}

@Serializable
data class PeykARMotionState(
    val azimuthDeg: Float = 0f,
    val elevationDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val angularVelAzDegSec: Float = 0f,
    val angularVelElDegSec: Float = 0f,
    val sensorAvailable: Boolean = false,
    val sensorLabel: String = "لمسی"
)

@Serializable
data class PeykARCapabilities(
    val hasCamera: Boolean = false,
    val hasBackCamera: Boolean = false,
    val hasFrontCamera: Boolean = false,
    val hasRotationVector: Boolean = false,
    val hasAccelerometer: Boolean = false,
    val hasMagnetometer: Boolean = false,
    val hasGyroscope: Boolean = false,
    val hasOpenGlEs3: Boolean = false,
    val arCoreInstalled: Boolean = false,
    val arCoreAvailable: Boolean = false,
    val arCoreDepthSupported: Boolean = false,
    val arCoreStatus: String = "unavailable",
    val bodyTrackingAvailable: Boolean = false,
    val poseEstimationAvailable: Boolean = false,
    val poseModelBundled: Boolean = false,
    val bodyTrackingEngine: String = "mediapipe_pose_landmarker_lite",
    val markerTrackingAvailable: Boolean = true,
    val sharedSpatialSupported: Boolean = true,
    val recommendedAnalysisWidth: Int = 640,
    val recommendedAnalysisHeight: Int = 480,
    val deviceTier: PeykARDeviceTier = PeykARDeviceTier.MEDIUM,
    val summaryReason: String = ""
)

@Serializable
data class PeykARTrackingOptions(
    val enableCamera: Boolean = true,
    val enableBodyTracking: Boolean = true,
    val enablePoseEstimation: Boolean = true,
    val enableMarkerTracking: Boolean = true,
    val enableMotionSensors: Boolean = true,
    val enableSpatialTracking: Boolean = false,
    val enableDepth: Boolean = true,
    val enablePlanes: Boolean = true,
    val enablePointCloud: Boolean = false,
    val enableSceneMesh: Boolean = false,
    val preferFrontCamera: Boolean = false,
    val expectedOpponentPeerId: String? = null,
    val sessionId: String? = null
)

@Serializable
data class PeykARTrackingState(
    val timestamp: Long = 0L,
    val cameraAvailable: Boolean = false,
    val cameraActive: Boolean = false,
    val cameraPermissionGranted: Boolean = false,
    val trackingAvailable: Boolean = false,
    val trackingMode: PeykARTrackingMode = PeykARTrackingMode.NONE,
    val trackingState: String = "stopped", // "tracking" | "paused" | "stopped"
    val trackingFailureReason: String = "",
    val sensorAvailable: Boolean = false,
    val arCoreAvailable: Boolean = false,
    val arCoreActive: Boolean = false,
    val poseEngineActive: String = "none", // "mediapipe_pose_landmarker_lite" | "yuv_heuristic_fallback" | "none"
    val cameraPoseLocal: PeykRigidPose? = null,
    val cameraPoseShared: PeykRigidPose? = null,
    val lightIntensity: Float = 1f,
    val targetDetected: Boolean = false,
    val targetId: String? = null,
    val markerPayload: String? = null,
    val spatialMarkerPayload: String? = null,
    val confidence: Float = 0f,
    val multipleTargetsDetected: Boolean = false,
    val isLowLight: Boolean = false,
    val isBlurry: Boolean = false,
    val luminance: Float = 128f,
    val sharpnessScore: Float = 100f,
    val analysisFps: Float = 0f,
    val planeCount: Int = 0,
    val anchorCount: Int = 0,
    val pointCloudCount: Int = 0,
    val depthActive: Boolean = false,
    val centerDepthM: Float? = null,
    val deviceTier: PeykARDeviceTier = PeykARDeviceTier.MEDIUM,
    val target: PeykARTargetBox? = null,
    val candidates: List<PeykARTargetBox> = emptyList(),
    val skeleton: PeykARBodySkeleton? = null,
    val aim: PeykARAimState = PeykARAimState(),
    val sharedFrame: PeykARSharedFrameState = PeykARSharedFrameState(),
    val motion: PeykARMotionState = PeykARMotionState(),
    val statusReason: String = ""
)

object PeykARMarkerCodec {
    const val PREFIX = "PEYK_AR:v1:"
    const val SPATIAL_PREFIX = "PEYK_SPATIAL:v1:"

    fun buildPayload(peerId: String): String =
        "$PREFIX${peerId.trim().replace(Regex("[^A-Za-z0-9._-]"), "_").take(48)}"

    fun parsePeerId(rawPayload: String?): String? {
        if (rawPayload.isNullOrBlank()) return null
        val trimmed = rawPayload.trim()
        if (!trimmed.startsWith(PREFIX)) return null
        val peerId = trimmed.removePrefix(PREFIX).trim()
        return peerId.takeIf { it.isNotEmpty() && it.length <= 64 }
    }

    fun buildSpatialAnchorPayload(sessionId: String, markerSizeCm: Float = 16f): String {
        val cleanSession = sessionId.trim().replace(Regex("[^A-Za-z0-9._-]"), "_").take(48)
        val sizeInt = markerSizeCm.coerceIn(6f, 100f).toInt()
        return "$SPATIAL_PREFIX$cleanSession:$sizeInt"
    }

    fun parseSpatialAnchorPayload(rawPayload: String?): Pair<String, Float>? {
        if (rawPayload.isNullOrBlank()) return null
        val trimmed = rawPayload.trim()
        if (!trimmed.startsWith(SPATIAL_PREFIX)) return null
        val parts = trimmed.removePrefix(SPATIAL_PREFIX).split(":")
        val sessionId = parts.getOrNull(0)?.trim().orEmpty()
        if (sessionId.isEmpty() || sessionId.length > 64) return null
        val sizeCm = parts.getOrNull(1)?.toFloatOrNull()?.coerceIn(6f, 100f) ?: 16f
        return sessionId to sizeCm
    }
}

object PeykARJsonCodec {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    fun encodeState(state: PeykARTrackingState): String = json.encodeToString(state)
    fun encodeCapabilities(caps: PeykARCapabilities): String = json.encodeToString(caps)
    fun encodeMotion(motion: PeykARMotionState): String = json.encodeToString(motion)
    fun encodeSkeleton(skeleton: PeykARBodySkeleton?): String =
        if (skeleton == null) "null" else json.encodeToString(skeleton)
    fun encodePlanes(planes: List<PeykARPlane>): String = json.encodeToString(planes)
    fun encodeAnchors(anchors: List<PeykARAnchorInfo>): String = json.encodeToString(anchors)
    fun encodeHits(hits: List<PeykARHitResult>): String = json.encodeToString(hits)
    fun encodeDepth(depth: PeykARDepthSummary): String = json.encodeToString(depth)
    fun encodePointCloud(points: List<PeykARPointCloudSample>): String = json.encodeToString(points)
    fun encodeMesh(mesh: PeykARMeshChunk): String = json.encodeToString(mesh)
    fun encodeSharedFrame(frame: PeykARSharedFrameState): String = json.encodeToString(frame)
    fun encodeSharedObjects(objects: List<PeykARSharedObject>): String = json.encodeToString(objects)
    fun encodeAim(aim: PeykARAimState): String = json.encodeToString(aim)
    fun encodeShotProof(proof: PeykARShotProof): String = json.encodeToString(proof)
    fun encodeRigidPose(pose: PeykRigidPose): String = json.encodeToString(pose)
    fun decodeRigidPose(raw: String): PeykRigidPose? = runCatching {
        if (raw.isBlank() || raw == "{}") null else json.decodeFromString<PeykRigidPose>(raw)
    }.getOrNull()

    fun decodeOptions(raw: String): PeykARTrackingOptions = runCatching {
        if (raw.isBlank() || raw == "{}") PeykARTrackingOptions()
        else json.decodeFromString<PeykARTrackingOptions>(raw)
    }.getOrDefault(PeykARTrackingOptions())

    fun decodeSharedObject(raw: String): PeykARSharedObject? = runCatching {
        if (raw.isBlank() || raw == "{}") null else json.decodeFromString<PeykARSharedObject>(raw)
    }.getOrNull()
}

/**
 * Pure helper to map image-sensor coordinates into upright portrait normalized screen space [0..1].
 */
object PeykARCoordinateMapper {
    fun mapNormalizedPoint(
        srcX: Float,
        srcY: Float,
        rotationDegrees: Int,
        mirrorX: Boolean = false
    ): Pair<Float, Float> {
        val x0 = srcX.coerceIn(0f, 1f)
        val y0 = srcY.coerceIn(0f, 1f)
        val (rx, ry) = when (((rotationDegrees % 360) + 360) % 360) {
            90 -> (1f - y0) to x0
            180 -> (1f - x0) to (1f - y0)
            270 -> y0 to (1f - x0)
            else -> x0 to y0
        }
        val finalX = if (mirrorX) (1f - rx) else rx
        return finalX.coerceIn(0f, 1f) to ry.coerceIn(0f, 1f)
    }

    fun mapNormalizedBox(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        rotationDegrees: Int,
        mirrorX: Boolean = false
    ): PeykARTargetBox {
        val p1 = mapNormalizedPoint(left, top, rotationDegrees, mirrorX)
        val p2 = mapNormalizedPoint(right, top, rotationDegrees, mirrorX)
        val p3 = mapNormalizedPoint(left, bottom, rotationDegrees, mirrorX)
        val p4 = mapNormalizedPoint(right, bottom, rotationDegrees, mirrorX)
        val xs = listOf(p1.first, p2.first, p3.first, p4.first)
        val ys = listOf(p1.second, p2.second, p3.second, p4.second)
        val minX = xs.minOrNull() ?: 0f
        val maxX = xs.maxOrNull() ?: 1f
        val minY = ys.minOrNull() ?: 0f
        val maxY = ys.maxOrNull() ?: 1f
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val h = (maxY - minY).coerceAtLeast(0.01f)
        val w = (maxX - minX).coerceAtLeast(0.01f)
        val estDist = (0.95f / maxOf(w, h * 0.65f)).coerceIn(0.8f, 12f)
        return PeykARTargetBox(
            left = minX,
            top = minY,
            right = maxX,
            bottom = maxY,
            centerX = cx,
            centerY = cy,
            torsoX = cx,
            torsoY = (minY + h * 0.42f).coerceIn(0f, 1f),
            shoulderWidth = w.coerceIn(0.08f, 0.85f),
            estimatedDistanceM = estDist
        )
    }

    fun isRoughlySameTarget(a: PeykARTargetBox, b: PeykARTargetBox, maxShift: Float = 0.14f): Boolean =
        abs(a.centerX - b.centerX) <= maxShift && abs(a.centerY - b.centerY) <= maxShift
}
