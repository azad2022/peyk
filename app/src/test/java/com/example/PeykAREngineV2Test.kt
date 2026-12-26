package com.example

import com.example.games.ar.PeykARAimTracker
import com.example.games.ar.PeykARAnchorInfo
import com.example.games.ar.PeykARDepthSummary
import com.example.games.ar.PeykARJsonCodec
import com.example.games.ar.PeykARMarkerCodec
import com.example.games.ar.PeykARMeshChunk
import com.example.games.ar.PeykARMotionState
import com.example.games.ar.PeykARPlane
import com.example.games.ar.PeykARPoseJoint
import com.example.games.ar.PeykARSharedObject
import com.example.games.ar.PeykARTargetBox
import com.example.games.ar.PeykARTargetStatus
import com.example.games.ar.PeykARTargetTracker
import com.example.games.ar.PeykARTrackingMode
import com.example.games.ar.PeykARTrackingState
import com.example.games.ar.PeykMediaPipePoseTracker
import com.example.games.ar.PeykQuat
import com.example.games.ar.PeykRigidPose
import com.example.games.ar.PeykSE3Math
import com.example.games.ar.PeykSharedSpatialFrame
import com.example.games.ar.PeykVec3
import kotlinx.serialization.decodeFromString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Pure-JVM unit tests verifying Peyk Game Engine V2 AR math, SE(3) shared spatial alignment,
 * target tracking & depth fusion, sensor-fused aim tracking & shot proofs, MediaPipe skeleton
 * torso-only safety geometry, spatial marker codecs, and V2 JSON serialization.
 */
class PeykAREngineV2Test {

    @Test
    fun se3Math_inverseComposeRoundTripAndQuaternionNorm() {
        val pose = PeykRigidPose(
            position = PeykVec3(1.5f, -0.4f, 2.8f),
            rotation = PeykSE3Math.normalize(PeykQuat(0.1f, 0.7f, -0.2f, 0.65f))
        )
        val inv = PeykSE3Math.inverse(pose)
        val id = PeykSE3Math.compose(pose, inv)

        assertEquals(0f, id.position.x, 1e-4f)
        assertEquals(0f, id.position.y, 1e-4f)
        assertEquals(0f, id.position.z, 1e-4f)
        assertEquals(1f, abs(id.rotation.w), 1e-4f)

        val point = PeykVec3(3.2f, 1.1f, -4.5f)
        val local = PeykSE3Math.transformPoint(pose, point)
        val back = PeykSE3Math.transformPoint(inv, local)
        assertEquals(point.x, back.x, 1e-4f)
        assertEquals(point.y, back.y, 1e-4f)
        assertEquals(point.z, back.z, 1e-4f)
    }

    @Test
    fun se3Math_gravityLevelPoseRemovesPitchAndRollWhileKeepingYaw() {
        // Yaw 90° around Y, tilted slightly by pitch/roll
        val yaw90 = PeykSE3Math.poseFromYawDeg(PeykVec3(1f, 2f, 3f), 90f)
        val tilt = PeykSE3Math.normalize(PeykQuat(0.12f, 0f, -0.08f, 0.99f))
        val tilted = PeykRigidPose(
            position = PeykVec3(1f, 2f, 3f),
            rotation = PeykSE3Math.multiply(yaw90.rotation, tilt)
        )
        val leveled = PeykSE3Math.gravityLevelPose(tilted)
        val forward = PeykSE3Math.forwardRay(leveled)
        // Gravity-leveled forward vector must lie flat in XZ plane (y == 0)
        assertEquals(0f, forward.y, 1e-4f)
        assertEquals(1f, leveled.position.x, 1e-4f)
        assertEquals(2f, leveled.position.y, 1e-4f)
        assertEquals(3f, leveled.position.z, 1e-4f)
        // Yaw ~90° points mostly along -X
        assertTrue(forward.x < -0.9f)
    }

    @Test
    fun sharedSpatialFrame_twoPhonesDifferentOriginsAgreeOnVirtualObject() {
        val sessionId = "arena_match_42"
        val phoneA = PeykSharedSpatialFrame()
        val phoneB = PeykSharedSpatialFrame()

        // Phone A starts facing north; physical QR anchor is at (0, 0, -2) yaw 0°
        val anchorInA = PeykSE3Math.poseFromYawDeg(PeykVec3(0f, 0f, -2f), 0f)
        phoneA.alignToReferenceAnchor(sessionId, anchorInA, markerSizeCm = 20f, nowMs = 1_000L)

        // Phone B starts 3m east and rotated 90° relative to Phone A; same physical anchor
        // sits at a completely different local ARCore coordinate & yaw.
        val anchorInB = PeykSE3Math.poseFromYawDeg(PeykVec3(2.5f, 0.3f, 1.2f), 90f)
        phoneB.alignToReferenceAnchor(sessionId, anchorInB, markerSizeCm = 20f, nowMs = 1_050L)

        // Phone A places a virtual shield crate 1m in front of the QR marker along arena -Z (local (0,0,-3))
        val objInA = PeykRigidPose(position = PeykVec3(0f, 0f, -3f))
        val sharedObjPose = phoneA.localToSharedPose(objInA)
        assertNotNull(sharedObjPose)
        assertEquals(0f, sharedObjPose!!.position.x, 1e-3f)
        assertEquals(0f, sharedObjPose.position.y, 1e-3f)
        assertEquals(-1f, sharedObjPose.position.z, 1e-3f)

        // Phone B transforms that shared object into its OWN local ARCore frame
        val objInB = phoneB.sharedToLocalPose(sharedObjPose)
        assertNotNull(objInB)
        // Distance from anchor to object MUST match identically on both phones (1.0m)
        val distA = PeykSE3Math.distance(anchorInA.position, objInA.position)
        val distB = PeykSE3Math.distance(anchorInB.position, objInB!!.position)
        assertEquals(distA, distB, 1e-3f)
        assertEquals(1.0f, distB, 1e-3f)
    }

    @Test
    fun sharedSpatialFrame_rejectsStaleObjectVersions() {
        val frame = PeykSharedSpatialFrame()
        val v2 = PeykARSharedObject(
            id = "crate_1",
            kind = "cover",
            ownerPeerId = "host",
            sharedPose = PeykRigidPose(PeykVec3(1f, 0f, -2f)),
            version = 2,
            updatedAtMs = 2_000L
        )
        val v1 = v2.copy(version = 1, updatedAtMs = 2_500L, sharedPose = PeykRigidPose(PeykVec3(9f, 9f, 9f)))
        assertTrue(frame.upsertSharedObject(v2))
        assertFalse(frame.upsertSharedObject(v1))
        assertEquals(1, frame.listSharedObjects().size)
        assertEquals(2, frame.listSharedObjects().first().version)
        assertEquals(1f, frame.listSharedObjects().first().sharedPose.position.x, 1e-4f)
        assertTrue(frame.removeSharedObject("crate_1"))
        assertTrue(frame.listSharedObjects().isEmpty())
    }

    @Test
    fun targetTracker_fusesDepthEstimatesVelocityAndTransitionsCoastToLost() {
        val tracker = PeykARTargetTracker()
        val det1 = PeykARTargetBox(
            id = "pose_0",
            left = 0.30f, top = 0.25f, right = 0.50f, bottom = 0.75f,
            centerX = 0.40f, centerY = 0.50f,
            torsoX = 0.40f, torsoY = 0.46f,
            confidence = 0.85f,
            source = PeykARTrackingMode.POSE_MEDIAPIPE.wireName,
            estimatedDistanceM = 4.2f
        )

        val (p1, list1) = tracker.update(
            detections = listOf(det1),
            nowMs = 1_000L,
            depthSampler = { _, _ -> 2.75f }
        )
        assertNotNull(p1)
        assertEquals(1, list1.size)
        assertTrue(p1!!.depthVerified)
        assertEquals(2.75f, p1.estimatedDistanceM, 1e-3f)
        assertEquals(PeykARTargetStatus.TRACKING.wireName, p1.status)

        // Target moves right over 100ms
        val det2 = det1.copy(left = 0.36f, right = 0.56f, centerX = 0.46f, torsoX = 0.46f)
        val (p2, _) = tracker.update(
            detections = listOf(det2),
            nowMs = 1_100L,
            depthSampler = { _, _ -> 2.60f }
        )
        assertNotNull(p2)
        assertTrue(p2!!.velocityX > 0f)
        assertTrue(p2.speedNormPerSec > 0f)

        // No detections for 300ms -> COASTING with decayed confidence
        val (pCoast, listCoast) = tracker.update(detections = emptyList(), nowMs = 1_400L)
        assertNotNull(pCoast)
        assertEquals(1, listCoast.size)
        assertEquals(PeykARTargetStatus.COASTING.wireName, pCoast!!.status)
        assertTrue(pCoast.confidence < p2.confidence)

        // No detections past maxCoastMs (520ms) -> filtered out from activeList
        val (pLost, listLost) = tracker.update(detections = emptyList(), nowMs = 1_750L)
        assertNull(pLost)
        assertTrue(listLost.isEmpty())
    }

    @Test
    fun aimTracker_usesArCoreRayLeadPredictionAndBuildsShotProof() {
        val aimTracker = PeykARAimTracker()
        aimTracker.setCalibrationOffset(0.02f, -0.01f)
        val shared = PeykSharedSpatialFrame()
        shared.alignToReferenceAnchor("s1", PeykRigidPose.IDENTITY, nowMs = 500L)

        val target = PeykARTargetBox(
            id = "enemy_1",
            left = 0.40f, top = 0.25f, right = 0.64f, bottom = 0.78f,
            centerX = 0.52f, centerY = 0.50f,
            torsoX = 0.52f, torsoY = 0.49f,
            confidence = 0.92f,
            source = PeykARTrackingMode.MARKER.wireName,
            markerPeerId = "peer_b",
            estimatedDistanceM = 3.1f,
            depthVerified = true,
            velocityX = 0.5f,
            velocityY = 0f,
            status = PeykARTargetStatus.TRACKING.wireName
        )

        val cameraPose = PeykSE3Math.poseFromYawDeg(PeykVec3(0f, 1.5f, 0f), 0f)
        val aim = aimTracker.computeAimState(
            motion = PeykARMotionState(azimuthDeg = 0f, elevationDeg = 0f, sensorAvailable = true),
            cameraPoseLocal = cameraPose,
            primaryTarget = target,
            sharedFrame = shared,
            nowMs = 1_000L
        )
        assertEquals("arcore_camera_ray", aim.source)
        assertEquals(0.52f, aim.aimScreenX, 1e-4f)
        assertEquals(0.49f, aim.aimScreenY, 1e-4f)
        assertTrue(aim.lockScore >= 0.72f)
        assertEquals("peer_b", aim.lockTargetId)
        assertNotNull(aim.predictedTorsoX)
        assertTrue(aim.predictedTorsoX!! > target.torsoX) // 90ms positive lead

        val state = PeykARTrackingState(
            timestamp = 980L,
            trackingMode = PeykARTrackingMode.MARKER,
            confidence = 0.92f,
            target = target,
            aim = aim,
            sharedFrame = shared.getState()
        )
        val proof = aimTracker.buildShotProof(weaponId = "rail", trackingState = state, shotId = "shot_99", nowMs = 1_000L)
        assertEquals("shot_99", proof.shotId)
        assertEquals("rail", proof.weaponId)
        assertEquals(20L, proof.trackingAgeMs)
        assertTrue(proof.markerVerified)
        assertTrue(proof.sharedFrameAligned)
        assertEquals(3.1f, proof.depthDistanceM!!, 1e-3f)

        assertEquals(1f, aimTracker.computeIou(target, target), 1e-4f)
    }

    @Test
    fun mediaPipeSkeleton_computesTorsoOnlyBoxExcludingHeadAndFace() {
        val joints = MutableList(33) { idx ->
            PeykARPoseJoint(index = idx, name = "lm_$idx", x = 0.5f, y = 0.5f, visibility = 0.9f)
        }
        // Nose/face at y = 0.14 (well above shoulders)
        joints[0] = PeykARPoseJoint(0, "nose", x = 0.50f, y = 0.14f, visibility = 0.99f)
        joints[11] = PeykARPoseJoint(11, "left_shoulder", x = 0.38f, y = 0.34f, z = -0.05f, visibility = 0.95f)
        joints[12] = PeykARPoseJoint(12, "right_shoulder", x = 0.62f, y = 0.34f, z = 0.05f, visibility = 0.95f)
        joints[23] = PeykARPoseJoint(23, "left_hip", x = 0.41f, y = 0.62f, visibility = 0.90f)
        joints[24] = PeykARPoseJoint(24, "right_hip", x = 0.59f, y = 0.62f, visibility = 0.90f)

        val skel = PeykMediaPipePoseTracker.buildSkeletonFromJoints(0, joints, timestampMs = 1_234L)
        assertNotNull(skel)
        val box = skel!!.torsoBox
        assertNotNull(box)
        assertEquals(PeykARTrackingMode.POSE_MEDIAPIPE.wireName, box!!.source)
        // Torso hit check must accept chest and REJECT face/nose!
        assertTrue(box.containsTorsoHit(0.50f, 0.46f))
        assertFalse(box.containsTorsoHit(0.50f, 0.14f))
        assertTrue(skel.estimatedDistanceM in 0.6f..14f)
        assertTrue(skel.shoulderWidthNorm > 0.2f)
    }

    @Test
    fun spatialMarkerCodec_roundTripsAndRejectsInvalidPayloads() {
        val payload = PeykARMarkerCodec.buildSpatialAnchorPayload("room 01/arena", 24f)
        assertTrue(payload.startsWith(PeykARMarkerCodec.SPATIAL_PREFIX))
        val parsed = PeykARMarkerCodec.parseSpatialAnchorPayload(payload)
        assertNotNull(parsed)
        assertEquals("room_01_arena", parsed!!.first)
        assertEquals(24f, parsed.second, 1e-3f)

        assertNull(PeykARMarkerCodec.parseSpatialAnchorPayload("PEYK_AR:v1:peer_a"))
        assertNull(PeykARMarkerCodec.parseSpatialAnchorPayload("PEYK_SPATIAL:v1::20"))
        assertNull(PeykARMarkerCodec.parseSpatialAnchorPayload("random_qr"))
    }

    @Test
    fun jsonCodec_roundTripsV2SpatialTypes() {
        val plane = PeykARPlane(
            id = "p1",
            type = "horizontal_up",
            centerPose = PeykRigidPose(PeykVec3(0f, -1.2f, -2f)),
            extentX = 2.4f,
            extentZ = 1.8f,
            polygon = listOf(PeykVec3(-1f, 0f, -1f), PeykVec3(1f, 0f, -1f), PeykVec3(0f, 0f, 1f))
        )
        val anchor = PeykARAnchorInfo(
            id = "a1",
            label = "flag",
            localPose = PeykRigidPose(PeykVec3(0.5f, 0f, -1.5f)),
            sharedPose = PeykRigidPose(PeykVec3(0.5f, 0f, 0.5f)),
            ownerPeerId = "peer_a"
        )
        val depth = PeykARDepthSummary(
            supported = true,
            active = true,
            centerDepthM = 2.3f,
            minDepthM = 0.8f,
            maxDepthM = 7.5f,
            gridCols = 2,
            gridRows = 2,
            gridMeters = listOf(1.2f, 2.3f, 3.4f, 4.5f)
        )
        val mesh = PeykARMeshChunk(
            version = 4,
            vertices = listOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, -1f),
            indices = listOf(0, 1, 2)
        )

        val decodedPlane = PeykARJsonCodec.json.decodeFromString<PeykARPlane>(PeykARJsonCodec.encodePlanes(listOf(plane)).removeSurrounding("[", "]"))
        val decodedAnchor = PeykARJsonCodec.json.decodeFromString<PeykARAnchorInfo>(PeykARJsonCodec.encodeAnchors(listOf(anchor)).removeSurrounding("[", "]"))
        val decodedDepth = PeykARJsonCodec.json.decodeFromString<PeykARDepthSummary>(PeykARJsonCodec.encodeDepth(depth))
        val decodedMesh = PeykARJsonCodec.json.decodeFromString<PeykARMeshChunk>(PeykARJsonCodec.encodeMesh(mesh))

        assertEquals(plane.id, decodedPlane.id)
        assertEquals(plane.polygon.size, decodedPlane.polygon.size)
        assertEquals(anchor.label, decodedAnchor.label)
        assertEquals(depth.centerDepthM!!, decodedDepth.centerDepthM!!, 1e-4f)
        assertEquals(mesh.indices, decodedMesh.indices)
    }
}
