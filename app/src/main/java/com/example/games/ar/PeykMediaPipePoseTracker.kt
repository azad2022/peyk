package com.example.games.ar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.os.SystemClock
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Real offline Pose Estimation powered by MediaPipe Pose Landmarker (`pose_landmarker_lite.task`).
 *
 * Guarantees:
 * - 100% on-device inference (loads bundled APK asset `models/pose_landmarker_lite.task`, zero network).
 * - Non-blocking `RunningMode.LIVE_STREAM` with single in-flight backpressure drop.
 * - Automatic GPU -> CPU delegate fallback.
 * - Computes torso-only hit box strictly from shoulders (11,12) and hips (23,24), excluding face/eyes (0..10).
 * - Strictly zero frame storage or network transmission.
 */
class PeykMediaPipePoseTracker(
    context: Context,
    private val deviceTier: PeykARDeviceTier,
    private val onPoseResult: (List<PeykARBodySkeleton>) -> Unit,
    private val onEngineStateChanged: (engineName: String, active: Boolean) -> Unit = { _, _ -> }
) {
    private val appContext = context.applicationContext
    private var landmarker: PoseLandmarker? = null
    private val isReleased = AtomicBoolean(false)
    private val isInferenceBusy = AtomicBoolean(false)
    private var activeDelegateName = "none"
    private var lastSubmitMs = 0L

    private val minSubmitIntervalMs: Long = when (deviceTier) {
        PeykARDeviceTier.HIGH -> 55L    // ~18 Hz pose tracking
        PeykARDeviceTier.MEDIUM -> 90L  // ~11 Hz pose tracking
        PeykARDeviceTier.LOW -> 150L    // ~6.5 Hz pose tracking
    }

    private val maxPoses: Int = when (deviceTier) {
        PeykARDeviceTier.HIGH -> 2
        PeykARDeviceTier.MEDIUM -> 2
        PeykARDeviceTier.LOW -> 1
    }

    val isReady: Boolean get() = landmarker != null && !isReleased.get()
    val engineName: String
        get() = if (isReady) "mediapipe_pose_landmarker_lite_$activeDelegateName" else "unavailable"

    fun initialize(): Boolean {
        if (isReleased.get()) return false
        if (landmarker != null) return true
        if (!isModelBundled(appContext)) {
            onEngineStateChanged("model_missing", false)
            return false
        }

        // Try GPU first on HIGH tier only (avoids driver crashes on low/mid SoCs), then CPU fallback
        val delegates = if (deviceTier == PeykARDeviceTier.HIGH) {
            listOf(Delegate.GPU, Delegate.CPU)
        } else {
            listOf(Delegate.CPU)
        }

        for (delegate in delegates) {
            val created = runCatching {
                val baseOptions = BaseOptions.builder()
                    .setModelAssetPath(MODEL_ASSET_PATH)
                    .setDelegate(delegate)
                    .build()

                val options = PoseLandmarker.PoseLandmarkerOptions.builder()
                    .setBaseOptions(baseOptions)
                    .setRunningMode(RunningMode.LIVE_STREAM)
                    .setNumPoses(maxPoses)
                    .setMinPoseDetectionConfidence(0.45f)
                    .setMinPosePresenceConfidence(0.45f)
                    .setMinTrackingConfidence(0.45f)
                    .setResultListener { result, inputImage ->
                        try {
                            handleResult(result)
                        } finally {
                            isInferenceBusy.set(false)
                            runCatching { inputImage.close() }
                        }
                    }
                    .setErrorListener { error ->
                        isInferenceBusy.set(false)
                        Log.w(TAG, "MediaPipe pose error: ${error.message}")
                    }
                    .build()

                PoseLandmarker.createFromOptions(appContext, options)
            }.getOrNull()

            if (created != null) {
                landmarker = created
                activeDelegateName = if (delegate == Delegate.GPU) "gpu" else "cpu"
                onEngineStateChanged(engineName, true)
                return true
            }
        }

        onEngineStateChanged("init_failed", false)
        return false
    }

    /**
     * Submits a rotated upright Bitmap strictly in-memory for async LIVE_STREAM pose inference.
     * Drops the frame immediately if a previous inference is still running (zero backlog).
     */
    fun processBitmapAsync(bitmap: Bitmap, rotationDegrees: Int = 0, mirrorX: Boolean = false) {
        val active = landmarker ?: return
        if (isReleased.get()) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastSubmitMs < minSubmitIntervalMs) return
        if (!isInferenceBusy.compareAndSet(false, true)) return
        lastSubmitMs = now

        var transformed: Bitmap? = null
        var mpImage: MPImage? = null
        try {
            transformed = if (rotationDegrees != 0 || mirrorX) {
                val matrix = Matrix().apply {
                    if (rotationDegrees != 0) postRotate(rotationDegrees.toFloat())
                    if (mirrorX) postScale(-1f, 1f)
                }
                Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, false)
            } else {
                bitmap
            }
            mpImage = BitmapImageBuilder(transformed).build()
            active.detectAsync(mpImage, now)
            // MPImage owns the pixel copy inside detectAsync / resultListener closes it
        } catch (e: Exception) {
            isInferenceBusy.set(false)
            runCatching { mpImage?.close() }
            if (transformed != null && transformed !== bitmap) {
                runCatching { transformed.recycle() }
            }
            Log.w(TAG, "Pose frame dispatch dropped: ${e.message}")
        }
    }

    /**
     * Converts an NV21 byte buffer in memory to a downsampled RGB Bitmap for pose inference.
     * Never writes to disk and never retains frames beyond the single inference call.
     */
    fun processNv21Async(
        nv21: ByteArray,
        width: Int,
        height: Int,
        rotationDegrees: Int,
        mirrorX: Boolean = false
    ) {
        val active = landmarker ?: return
        if (isReleased.get() || width < 32 || height < 32) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastSubmitMs < minSubmitIntervalMs) return
        if (isInferenceBusy.get()) return

        var bmp: Bitmap? = null
        try {
            val yuv = YuvImage(nv21, ImageFormat.NV21, width, height, null)
            val baos = ByteArrayOutputStream(width * height / 4)
            if (!yuv.compressToJpeg(Rect(0, 0, width, height), 72, baos)) return
            val jpegBytes = baos.toByteArray()
            val decodeOpts = android.graphics.BitmapFactory.Options().apply {
                inSampleSize = if (max(width, height) > 512) 2 else 1
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            bmp = android.graphics.BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, decodeOpts)
                ?: return
            processBitmapAsync(bmp, rotationDegrees = rotationDegrees, mirrorX = mirrorX)
        } catch (_: Exception) {
            isInferenceBusy.set(false)
        } finally {
            // BitmapImageBuilder copies pixels natively; safe to recycle temporary bitmap on non-active path
            if (bmp != null && !isInferenceBusy.get()) {
                runCatching { bmp.recycle() }
            }
        }
    }

    private fun handleResult(result: PoseLandmarkerResult) {
        if (isReleased.get()) return
        val nowMs = System.currentTimeMillis()
        val skeletons = result.landmarks().mapIndexedNotNull { personIdx, lmList ->
            if (lmList.size < 25) return@mapIndexedNotNull null
            val joints = lmList.mapIndexed { idx, lm ->
                PeykARPoseJoint(
                    index = idx,
                    name = LANDMARK_NAMES.getOrElse(idx) { "lm_$idx" },
                    x = lm.x().coerceIn(0f, 1f),
                    y = lm.y().coerceIn(0f, 1f),
                    z = lm.z(),
                    visibility = lm.visibility().orElse(0f).coerceIn(0f, 1f),
                    presence = lm.presence().orElse(0f).coerceIn(0f, 1f)
                )
            }
            buildSkeletonFromJoints(personIdx, joints, nowMs, engineName)
        }
        onPoseResult(skeletons)
    }

    fun release() {
        if (isReleased.compareAndSet(false, true)) {
            val active = landmarker
            landmarker = null
            runCatching { active?.close() }
            isInferenceBusy.set(false)
        }
    }

    companion object {
        private const val TAG = "PeykPoseTracker"
        const val MODEL_ASSET_PATH = "models/pose_landmarker_lite.task"

        val LANDMARK_NAMES = listOf(
            "nose", "left_eye_inner", "left_eye", "left_eye_outer",
            "right_eye_inner", "right_eye", "right_eye_outer",
            "left_ear", "right_ear", "mouth_left", "mouth_right",
            "left_shoulder", "right_shoulder", "left_elbow", "right_elbow",
            "left_wrist", "right_wrist", "left_pinky", "right_pinky",
            "left_index", "right_index", "left_thumb", "right_thumb",
            "left_hip", "right_hip", "left_knee", "right_knee",
            "left_ankle", "right_ankle", "left_heel", "right_heel",
            "left_foot_index", "right_foot_index"
        )

        fun isModelBundled(context: Context): Boolean = runCatching {
            context.assets.open(MODEL_ASSET_PATH).use { it.available() > 100_000 }
        }.getOrDefault(false)

        /**
         * Pure-Kotlin skeleton -> safe torso-only bounding box conversion.
         * Extracted as a companion helper so JVM unit tests verify real geometry & face exclusion!
         */
        fun buildSkeletonFromJoints(
            personIndex: Int,
            joints: List<PeykARPoseJoint>,
            timestampMs: Long,
            engine: String = "mediapipe_pose_landmarker_lite"
        ): PeykARBodySkeleton? {
            if (joints.size < 25) return null
            val ls = joints[11] // left_shoulder
            val rs = joints[12] // right_shoulder
            val lh = joints[23] // left_hip
            val rh = joints[24] // right_hip

            val torsoVis = listOf(ls.visibility, rs.visibility, lh.visibility, rh.visibility)
            val meanVis = torsoVis.average().toFloat()
            if (ls.visibility < 0.28f && rs.visibility < 0.28f) return null

            val shoulderMinX = min(ls.x, rs.x)
            val shoulderMaxX = max(ls.x, rs.x)
            val shoulderSpan = hypot((ls.x - rs.x).toDouble(), (ls.y - rs.y).toDouble()).toFloat()
            val torsoTop = min(ls.y, rs.y)
            val hipsValid = lh.visibility >= 0.22f || rh.visibility >= 0.22f
            val hipY = if (hipsValid) max(lh.y, rh.y) else (torsoTop + max(0.18f, shoulderSpan * 1.45f)).coerceIn(0f, 1f)
            val hipMinX = if (hipsValid) min(lh.x, rh.x) else shoulderMinX
            val hipMaxX = if (hipsValid) max(lh.x, rh.x) else shoulderMaxX

            val boxLeft = (min(shoulderMinX, hipMinX) - shoulderSpan * 0.18f).coerceIn(0f, 1f)
            val boxRight = (max(shoulderMaxX, hipMaxX) + shoulderSpan * 0.18f).coerceIn(boxLeft + 0.04f, 1f)
            val torsoHeight = (hipY - torsoTop).coerceAtLeast(0.08f)

            // Expand slightly upward ONLY inside box bounds so containsTorsoHit()'s 16% upper trim protects head/neck
            val fullTop = (torsoTop - torsoHeight * 0.20f).coerceIn(0f, 1f)
            val fullBottom = (hipY + torsoHeight * 0.35f).coerceIn(fullTop + 0.08f, 1f)

            val chestX = ((ls.x + rs.x + if (hipsValid) (lh.x + rh.x) * 0.5f else (ls.x + rs.x)) / if (hipsValid) 3f else 2f).coerceIn(0f, 1f)
            val chestY = (torsoTop + torsoHeight * 0.40f).coerceIn(0f, 1f)

            // Estimate facing yaw from shoulder Z differential
            val facingYawDeg = Math.toDegrees(atan2((ls.z - rs.z).toDouble(), max(0.05, shoulderSpan.toDouble()))).toFloat()

            // Pinhole shoulder-width distance heuristic (average human shoulder span ≈ 0.42m, ~62° horizontal FOV)
            val estDistM = (0.42f / max(0.04f, shoulderSpan) * 0.85f).coerceIn(0.6f, 14f)

            val conf = (meanVis * 0.85f + (if (hipsValid) 0.12f else 0f)).coerceIn(0.30f, 0.96f)

            val torsoBox = PeykARTargetBox(
                id = "pose_$personIndex",
                left = boxLeft,
                top = fullTop,
                right = boxRight,
                bottom = fullBottom,
                centerX = (boxLeft + boxRight) * 0.5f,
                centerY = (fullTop + fullBottom) * 0.5f,
                torsoX = chestX,
                torsoY = chestY,
                shoulderWidth = shoulderSpan.coerceIn(0.05f, 0.90f),
                confidence = conf,
                source = PeykARTrackingMode.POSE_MEDIAPIPE.wireName,
                estimatedDistanceM = estDistM
            )

            return PeykARBodySkeleton(
                personIndex = personIndex,
                timestampMs = timestampMs,
                joints = joints,
                torsoBox = torsoBox,
                shoulderWidthNorm = shoulderSpan,
                torsoHeightNorm = torsoHeight,
                facingYawDeg = facingYawDeg,
                confidence = conf,
                estimatedDistanceM = estDistM,
                engine = engine
            )
        }
    }
}
