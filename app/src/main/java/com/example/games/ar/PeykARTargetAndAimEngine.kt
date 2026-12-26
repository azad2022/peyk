package com.example.games.ar

import com.example.games.LightWarsArMath
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Multi-target tracker with temporal association, velocity estimation, distance fusion
 * (ARCore Depth > MediaPipe Pose shoulders > QR marker > heuristic bbox), confidence decay,
 * and explicit `TRACKING` / `COASTING` / `LOST` state transitions.
 */
class PeykARTargetTracker {
    private data class TrackEntry(
        var box: PeykARTargetBox,
        var lastSeenMs: Long,
        var hits: Int = 1
    )

    private val tracks = LinkedHashMap<String, TrackEntry>()
    private val maxCoastMs = 520L
    private val maxForgetMs = 1_350L

    fun update(
        detections: List<PeykARTargetBox>,
        nowMs: Long,
        depthSampler: ((normX: Float, normY: Float) -> Float?)? = null,
        selectedTargetId: String? = null
    ): Pair<PeykARTargetBox?, List<PeykARTargetBox>> {
        val usedTrackIds = mutableSetOf<String>()

        detections.forEach { detRaw ->
            // Fuse real ARCore depth measurement into target distance whenever available
            val depthM = depthSampler?.invoke(detRaw.torsoX, detRaw.torsoY)?.takeIf { it in 0.35f..18f }
            val det = if (depthM != null) {
                detRaw.copy(estimatedDistanceM = depthM, depthVerified = true)
            } else detRaw

            // Match by markerPeerId first, then by proximity/IoU
            val matchEntry = tracks.entries.firstOrNull { (id, entry) ->
                id !in usedTrackIds && (
                    (!det.markerPeerId.isNullOrBlank() && entry.box.markerPeerId == det.markerPeerId) ||
                        PeykARCoordinateMapper.isRoughlySameTarget(entry.box, det, 0.24f)
                    )
            }

            if (matchEntry != null) {
                val (trackId, entry) = matchEntry
                usedTrackIds.add(trackId)
                val dtSec = ((nowMs - entry.lastSeenMs).coerceIn(16L, 500L)) / 1000f
                val prev = entry.box
                val alpha = when (det.source) {
                    PeykARTrackingMode.MARKER.wireName -> 0.58f
                    PeykARTrackingMode.POSE_MEDIAPIPE.wireName -> 0.46f
                    else -> 0.34f
                }
                val newCenterX = prev.centerX + (det.centerX - prev.centerX) * alpha
                val newCenterY = prev.centerY + (det.centerY - prev.centerY) * alpha
                val rawVx = (newCenterX - prev.centerX) / dtSec
                val rawVy = (newCenterY - prev.centerY) / dtSec
                val vx = prev.velocityX * 0.55f + rawVx * 0.45f
                val vy = prev.velocityY * 0.55f + rawVy * 0.45f
                val speed = hypot(vx.toDouble(), vy.toDouble()).toFloat()
                val newDist = if (det.depthVerified && prev.depthVerified) {
                    prev.estimatedDistanceM * 0.6f + det.estimatedDistanceM * 0.4f
                } else det.estimatedDistanceM

                entry.box = det.copy(
                    id = if (!det.markerPeerId.isNullOrBlank()) det.markerPeerId else trackId,
                    left = prev.left + (det.left - prev.left) * alpha,
                    top = prev.top + (det.top - prev.top) * alpha,
                    right = prev.right + (det.right - prev.right) * alpha,
                    bottom = prev.bottom + (det.bottom - prev.bottom) * alpha,
                    centerX = newCenterX,
                    centerY = newCenterY,
                    torsoX = prev.torsoX + (det.torsoX - prev.torsoX) * alpha,
                    torsoY = prev.torsoY + (det.torsoY - prev.torsoY) * alpha,
                    estimatedDistanceM = newDist.coerceIn(0.35f, 18f),
                    velocityX = vx.coerceIn(-4f, 4f),
                    velocityY = vy.coerceIn(-4f, 4f),
                    speedNormPerSec = speed.coerceIn(0f, 5f),
                    status = PeykARTargetStatus.TRACKING.wireName,
                    lostAgeMs = 0L
                )
                entry.lastSeenMs = nowMs
                entry.hits++
            } else {
                val id = if (!det.markerPeerId.isNullOrBlank()) det.markerPeerId else "trk_${det.id}_${tracks.size}"
                usedTrackIds.add(id)
                tracks[id] = TrackEntry(
                    box = det.copy(id = id, status = PeykARTargetStatus.TRACKING.wireName, lostAgeMs = 0L),
                    lastSeenMs = nowMs
                )
            }
        }

        // Update coasting/lost tracks and prune stale tracks
        val iter = tracks.entries.iterator()
        while (iter.hasNext()) {
            val (id, entry) = iter.next()
            if (id !in usedTrackIds) {
                val age = (nowMs - entry.lastSeenMs).coerceAtLeast(0L)
                if (age > maxForgetMs) {
                    iter.remove()
                    continue
                }
                val dtSec = (age.coerceAtMost(240L)) / 1000f
                val coastX = (entry.box.torsoX + entry.box.velocityX * dtSec * 0.4f).coerceIn(0.05f, 0.95f)
                val coastY = (entry.box.torsoY + entry.box.velocityY * dtSec * 0.4f).coerceIn(0.05f, 0.95f)
                val decay = (1f - age.toFloat() / maxForgetMs.toFloat()).coerceIn(0.05f, 1f)
                entry.box = entry.box.copy(
                    torsoX = coastX,
                    torsoY = coastY,
                    confidence = (entry.box.confidence * decay).coerceAtLeast(0.05f),
                    status = if (age <= maxCoastMs) PeykARTargetStatus.COASTING.wireName else PeykARTargetStatus.LOST.wireName,
                    lostAgeMs = age
                )
            }
        }

        // Prioritize marker-verified > MediaPipe Pose > user-selected > active tracking > center proximity
        val activeList = tracks.values
            .map { it.box }
            .filter { it.status != PeykARTargetStatus.LOST.wireName }
            .sortedByDescending { box ->
                val sourceBonus = when (box.source) {
                    PeykARTrackingMode.MARKER.wireName -> 1.0f
                    PeykARTrackingMode.POSE_MEDIAPIPE.wireName -> 0.65f
                    else -> 0.25f
                }
                val statusBonus = if (box.status == PeykARTargetStatus.TRACKING.wireName) 0.35f else 0f
                val centerBonus = (1f - abs(box.torsoX - 0.5f) * 1.2f).coerceIn(0f, 0.25f)
                sourceBonus + statusBonus + box.confidence * 0.5f + centerBonus
            }

        val primary = when {
            !selectedTargetId.isNullOrBlank() ->
                activeList.firstOrNull { it.id == selectedTargetId || it.markerPeerId == selectedTargetId }
                    ?: activeList.firstOrNull()
            else -> activeList.firstOrNull()
        }
        return primary to activeList.take(5)
    }

    fun clear() {
        tracks.clear()
    }
}

/**
 * Sensor-fused AR Aim Tracking engine combining:
 * - ARCore camera world pose forward ray (when ARCore active) OR sensor-fused orientation
 * - Angular velocity estimation & lead prediction for moving targets
 * - User-calibrated crosshair offset
 * - Authoritative `PeykARShotProof` generation for multiplayer hit verification
 */
class PeykARAimTracker {
    private var calibratedOffsetX = 0f
    private var calibratedOffsetY = 0f
    private var lastAz = 0f
    private var lastEl = 0f
    private var lastTs = 0L
    private var smoothedVelAz = 0f
    private var smoothedVelEl = 0f

    fun setCalibrationOffset(offsetX: Float, offsetY: Float) {
        calibratedOffsetX = offsetX.coerceIn(-0.18f, 0.18f)
        calibratedOffsetY = offsetY.coerceIn(-0.18f, 0.18f)
    }

    fun resetCalibration() {
        calibratedOffsetX = 0f
        calibratedOffsetY = 0f
    }

    fun computeAimState(
        motion: PeykARMotionState,
        cameraPoseLocal: PeykRigidPose?,
        primaryTarget: PeykARTargetBox?,
        sharedFrame: PeykSharedSpatialFrame,
        nowMs: Long = System.currentTimeMillis()
    ): PeykARAimState {
        val dtSec = if (lastTs > 0L) ((nowMs - lastTs).coerceIn(8L, 250L)) / 1000f else 0.033f
        val dAz = PeykSE3Math.shortestAngleDeltaDeg(lastAz, motion.azimuthDeg)
        val dEl = motion.elevationDeg - lastEl
        if (lastTs > 0L) {
            smoothedVelAz = smoothedVelAz * 0.65f + (dAz / dtSec) * 0.35f
            smoothedVelEl = smoothedVelEl * 0.65f + (dEl / dtSec) * 0.35f
        }
        lastAz = motion.azimuthDeg
        lastEl = motion.elevationDeg
        lastTs = nowMs

        val aimX = (0.5f + calibratedOffsetX).coerceIn(0.15f, 0.85f)
        val aimY = (0.5f + calibratedOffsetY).coerceIn(0.15f, 0.85f)

        val originLocal: PeykVec3
        val dirLocal: PeykVec3
        val source: String
        if (cameraPoseLocal != null) {
            originLocal = cameraPoseLocal.position
            dirLocal = PeykSE3Math.forwardRay(cameraPoseLocal)
            source = "arcore_camera_ray"
        } else {
            originLocal = PeykVec3(0f, 0f, 0f)
            val azRad = Math.toRadians(motion.azimuthDeg.toDouble())
            val elRad = Math.toRadians(motion.elevationDeg.toDouble())
            val cosEl = kotlin.math.cos(elRad).toFloat()
            dirLocal = PeykSE3Math.normalizeVec(
                PeykVec3(
                    x = kotlin.math.sin(azRad).toFloat() * cosEl,
                    y = kotlin.math.sin(elRad).toFloat(),
                    z = -kotlin.math.cos(azRad).toFloat() * cosEl
                )
            )
            source = if (motion.sensorAvailable) "sensor_fusion" else "touch_fallback"
        }

        val originShared = sharedFrame.localToSharedPoint(originLocal)
        val dirShared = sharedFrame.localToSharedDirection(dirLocal)

        var lockScore = 0f
        var predX: Float? = null
        var predY: Float? = null
        var lockTargetId: String? = null
        if (primaryTarget != null && primaryTarget.status != PeykARTargetStatus.LOST.wireName) {
            lockTargetId = primaryTarget.markerPeerId ?: primaryTarget.id
            // 90ms lead prediction for responsive moving-target shooting
            predX = (primaryTarget.torsoX + primaryTarget.velocityX * 0.09f).coerceIn(0f, 1f)
            predY = (primaryTarget.torsoY + primaryTarget.velocityY * 0.09f).coerceIn(0f, 1f)
            val dist = hypot((aimX - primaryTarget.torsoX).toDouble(), (aimY - primaryTarget.torsoY).toDouble()).toFloat()
            val geomScore = (1f - dist / 0.35f).coerceIn(0f, 1f)
            lockScore = (geomScore * 0.65f + primaryTarget.confidence * 0.35f).coerceIn(0f, 1f)
            if (primaryTarget.containsTorsoHit(aimX, aimY, tolerance = 0.03f)) {
                lockScore = max(lockScore, 0.72f)
            }
        }

        return PeykARAimState(
            aimScreenX = aimX,
            aimScreenY = aimY,
            azimuthDeg = motion.azimuthDeg,
            elevationDeg = motion.elevationDeg,
            rollDeg = motion.rollDeg,
            angularVelAzDegSec = if (motion.angularVelAzDegSec != 0f) motion.angularVelAzDegSec else smoothedVelAz,
            angularVelElDegSec = if (motion.angularVelElDegSec != 0f) motion.angularVelElDegSec else smoothedVelEl,
            rayOriginLocal = originLocal,
            rayDirectionLocal = dirLocal,
            rayOriginShared = originShared,
            rayDirectionShared = dirShared,
            calibratedOffsetX = calibratedOffsetX,
            calibratedOffsetY = calibratedOffsetY,
            lockTargetId = lockTargetId,
            lockScore = lockScore,
            predictedTorsoX = predX,
            predictedTorsoY = predY,
            source = source,
            timestampMs = nowMs
        )
    }

    fun buildShotProof(
        weaponId: String,
        trackingState: PeykARTrackingState,
        shotId: String = "shot_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}",
        nowMs: Long = System.currentTimeMillis()
    ): PeykARShotProof {
        val target = trackingState.target
        val trackingAge = if (trackingState.timestamp > 0L) (nowMs - trackingState.timestamp).coerceAtLeast(0L) else 9_999L
        val markerVerified = target?.source == PeykARTrackingMode.MARKER.wireName
        return PeykARShotProof(
            shotId = shotId,
            weaponId = weaponId,
            timestampMs = nowMs,
            trackingAgeMs = trackingAge,
            trackingMode = trackingState.trackingMode.wireName,
            targetId = target?.id,
            markerPeerId = target?.markerPeerId,
            markerVerified = markerVerified,
            confidence = target?.confidence ?: trackingState.confidence,
            depthDistanceM = target?.estimatedDistanceM ?: trackingState.centerDepthM,
            aimScreenX = trackingState.aim.aimScreenX,
            aimScreenY = trackingState.aim.aimScreenY,
            aimState = trackingState.aim,
            targetBox = target,
            sharedFrameAligned = trackingState.sharedFrame.aligned
        )
    }

    fun computeIou(a: PeykARTargetBox, b: PeykARTargetBox): Float {
        val ix1 = max(a.left, b.left)
        val iy1 = max(a.top, b.top)
        val ix2 = min(a.right, b.right)
        val iy2 = min(a.bottom, b.bottom)
        val inter = max(0f, ix2 - ix1) * max(0f, iy2 - iy1)
        val union = a.width * a.height + b.width * b.height - inter
        return if (union <= 1e-5f) 0f else (inter / union).coerceIn(0f, 1f)
    }
}
