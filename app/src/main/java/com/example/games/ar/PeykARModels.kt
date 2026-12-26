package com.example.games.ar

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.abs

/**
 * Standard AR capabilities that a game manifest may request.
 * Games only receive capabilities they declared AND the device/user granted.
 */
object PeykARCapabilityNames {
    const val CAMERA = "camera"
    const val MOTION_SENSORS = "motionSensors"
    const val BODY_TRACKING = "bodyTracking"
    const val MARKER_TRACKING = "markerTracking"
    const val SPATIAL_TRACKING = "spatialTracking"
    const val AR_CORE = "arCore"
    const val HAPTICS = "haptics"
    const val AUDIO = "audio"

    val ALL: Set<String> = setOf(
        CAMERA,
        MOTION_SENSORS,
        BODY_TRACKING,
        MARKER_TRACKING,
        SPATIAL_TRACKING,
        AR_CORE,
        HAPTICS,
        AUDIO
    )

    val CAMERA_REQUIRED: Set<String> = setOf(CAMERA, BODY_TRACKING, MARKER_TRACKING)
}

@Serializable
enum class PeykARTrackingMode(val wireName: String) {
    NONE("none"),
    SENSOR_ONLY("sensor"),
    MARKER("marker"),
    BODY_HEURISTIC("body_heuristic"),
    ARCORE_SPATIAL("arcore")
}

@Serializable
enum class PeykARDeviceTier(val wireName: String) {
    LOW("low"),
    MEDIUM("medium"),
    HIGH("high")
}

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
    val source: String = "body_heuristic", // "marker" | "body_heuristic"
    val markerPeerId: String? = null,
    val estimatedDistanceM: Float = 3.0f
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
    val arCoreStatus: String = "unavailable",
    val bodyTrackingAvailable: Boolean = false,
    val bodyTrackingEngine: String = "yuv_heuristic_v1",
    val markerTrackingAvailable: Boolean = true,
    val recommendedAnalysisWidth: Int = 640,
    val recommendedAnalysisHeight: Int = 480,
    val deviceTier: PeykARDeviceTier = PeykARDeviceTier.MEDIUM,
    val summaryReason: String = ""
)

@Serializable
data class PeykARTrackingOptions(
    val enableCamera: Boolean = true,
    val enableBodyTracking: Boolean = true,
    val enableMarkerTracking: Boolean = true,
    val enableMotionSensors: Boolean = true,
    val enableSpatialTracking: Boolean = false,
    val preferFrontCamera: Boolean = false,
    val expectedOpponentPeerId: String? = null
)

@Serializable
data class PeykARTrackingState(
    val timestamp: Long = 0L,
    val cameraAvailable: Boolean = false,
    val cameraActive: Boolean = false,
    val cameraPermissionGranted: Boolean = false,
    val trackingAvailable: Boolean = false,
    val trackingMode: PeykARTrackingMode = PeykARTrackingMode.NONE,
    val sensorAvailable: Boolean = false,
    val arCoreAvailable: Boolean = false,
    val targetDetected: Boolean = false,
    val targetId: String? = null,
    val markerPayload: String? = null,
    val confidence: Float = 0f,
    val multipleTargetsDetected: Boolean = false,
    val isLowLight: Boolean = false,
    val isBlurry: Boolean = false,
    val luminance: Float = 128f,
    val sharpnessScore: Float = 100f,
    val analysisFps: Float = 0f,
    val deviceTier: PeykARDeviceTier = PeykARDeviceTier.MEDIUM,
    val target: PeykARTargetBox? = null,
    val candidates: List<PeykARTargetBox> = emptyList(),
    val motion: PeykARMotionState = PeykARMotionState(),
    val statusReason: String = ""
)

object PeykARMarkerCodec {
    const val PREFIX = "PEYK_AR:v1:"

    fun buildPayload(peerId: String): String =
        "$PREFIX${peerId.trim().replace(Regex("[^A-Za-z0-9._-]"), "_").take(48)}"

    fun parsePeerId(rawPayload: String?): String? {
        if (rawPayload.isNullOrBlank()) return null
        val trimmed = rawPayload.trim()
        if (!trimmed.startsWith(PREFIX)) return null
        val peerId = trimmed.removePrefix(PREFIX).trim()
        return peerId.takeIf { it.isNotEmpty() && it.length <= 64 }
    }
}

object PeykARJsonCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    fun encodeState(state: PeykARTrackingState): String = json.encodeToString(state)
    fun encodeCapabilities(caps: PeykARCapabilities): String = json.encodeToString(caps)
    fun encodeMotion(motion: PeykARMotionState): String = json.encodeToString(motion)
    fun decodeOptions(raw: String): PeykARTrackingOptions = runCatching {
        if (raw.isBlank() || raw == "{}") PeykARTrackingOptions()
        else json.decodeFromString<PeykARTrackingOptions>(raw)
    }.getOrDefault(PeykARTrackingOptions())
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
