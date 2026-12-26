package com.example.games.ar

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin SE(3) rigid-body 3D math and Shared Multiplayer Spatial Coordinate Frame.
 *
 * How two phones share the SAME physical coordinate system completely offline over Wi-Fi Direct:
 * - Both phones scan or align to the same physical reference anchor (e.g. a QR spatial marker
 *   `PEYK_SPATIAL:v1:<sessionId>:<sizeCm>` taped on a table/wall, or a gravity-aligned floor anchor).
 * - Each phone stores the reference anchor's pose in its own LOCAL ARCore world frame: `T_local_ref`.
 * - Any local world point/pose maps into the SHARED arena frame via: `T_shared = inverse(T_local_ref) * T_local`.
 * - Any received shared point/pose from Wi-Fi Direct maps back to local ARCore space via: `T_local = T_local_ref * T_shared`.
 * - Optional gravity-leveling removes slight scan pitch/roll tilt so the arena floor stays perfectly horizontal.
 */
object PeykSE3Math {

    fun normalize(q: PeykQuat): PeykQuat {
        val len = sqrt(q.x * q.x + q.y * q.y + q.z * q.z + q.w * q.w)
        return if (len < 1e-6f) PeykQuat() else PeykQuat(q.x / len, q.y / len, q.z / len, q.w / len)
    }

    fun conjugate(q: PeykQuat): PeykQuat {
        val n = normalize(q)
        return PeykQuat(-n.x, -n.y, -n.z, n.w)
    }

    fun multiply(a: PeykQuat, b: PeykQuat): PeykQuat = normalize(
        PeykQuat(
            x = a.w * b.x + a.x * b.w + a.y * b.z - a.z * b.y,
            y = a.w * b.y - a.x * b.z + a.y * b.w + a.z * b.x,
            z = a.w * b.z + a.x * b.y - a.y * b.x + a.z * b.w,
            w = a.w * b.w - a.x * b.x - a.y * b.y - a.z * b.z
        )
    )

    fun slerp(aRaw: PeykQuat, bRaw: PeykQuat, tRaw: Float): PeykQuat {
        val t = tRaw.coerceIn(0f, 1f)
        val a = normalize(aRaw)
        var b = normalize(bRaw)
        var dot = a.x * b.x + a.y * b.y + a.z * b.z + a.w * b.w
        if (dot < 0f) {
            b = PeykQuat(-b.x, -b.y, -b.z, -b.w)
            dot = -dot
        }
        if (dot > 0.9995f) {
            return normalize(
                PeykQuat(
                    x = a.x + (b.x - a.x) * t,
                    y = a.y + (b.y - a.y) * t,
                    z = a.z + (b.z - a.z) * t,
                    w = a.w + (b.w - a.w) * t
                )
            )
        }
        val theta0 = kotlin.math.acos(dot.coerceIn(-1f, 1f))
        val theta = theta0 * t
        val sinTheta = sin(theta)
        val sinTheta0 = sin(theta0)
        val s0 = cos(theta) - dot * sinTheta / sinTheta0
        val s1 = sinTheta / sinTheta0
        return normalize(
            PeykQuat(
                x = s0 * a.x + s1 * b.x,
                y = s0 * a.y + s1 * b.y,
                z = s0 * a.z + s1 * b.z,
                w = s0 * a.w + s1 * b.w
            )
        )
    }

    fun rotateVector(qRaw: PeykQuat, v: PeykVec3): PeykVec3 {
        val q = normalize(qRaw)
        // Exact Rodrigues formula: v' = v + 2*w*(u x v) + 2*(u x (u x v))
        // Avoids normalizing pure vector quaternions (which would discard vector magnitude).
        val ux = q.x
        val uy = q.y
        val uz = q.z
        val w = q.w
        val tx = 2f * (uy * v.z - uz * v.y)
        val ty = 2f * (uz * v.x - ux * v.z)
        val tz = 2f * (ux * v.y - uy * v.x)
        return PeykVec3(
            x = v.x + w * tx + (uy * tz - uz * ty),
            y = v.y + w * ty + (uz * tx - ux * tz),
            z = v.z + w * tz + (ux * ty - uy * tx)
        )
    }

    fun add(a: PeykVec3, b: PeykVec3) = PeykVec3(a.x + b.x, a.y + b.y, a.z + b.z)
    fun sub(a: PeykVec3, b: PeykVec3) = PeykVec3(a.x - b.x, a.y - b.y, a.z - b.z)
    fun lerp(a: PeykVec3, b: PeykVec3, tRaw: Float): PeykVec3 {
        val t = tRaw.coerceIn(0f, 1f)
        return PeykVec3(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t)
    }

    fun length(v: PeykVec3): Float = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
    fun distance(a: PeykVec3, b: PeykVec3): Float = length(sub(a, b))

    fun normalizeVec(v: PeykVec3): PeykVec3 {
        val len = length(v)
        return if (len < 1e-6f) PeykVec3(0f, 0f, -1f) else PeykVec3(v.x / len, v.y / len, v.z / len)
    }

    fun inverse(pose: PeykRigidPose): PeykRigidPose {
        val qInv = conjugate(pose.rotation)
        val negT = PeykVec3(-pose.position.x, -pose.position.y, -pose.position.z)
        return PeykRigidPose(
            position = rotateVector(qInv, negT),
            rotation = qInv
        )
    }

    fun compose(a: PeykRigidPose, b: PeykRigidPose): PeykRigidPose = PeykRigidPose(
        position = add(a.position, rotateVector(a.rotation, b.position)),
        rotation = multiply(a.rotation, b.rotation)
    )

    fun transformPoint(pose: PeykRigidPose, point: PeykVec3): PeykVec3 =
        add(pose.position, rotateVector(pose.rotation, point))

    /** Keep only yaw rotation around global +Y (gravity axis) so floor planes stay level. */
    fun gravityLevelPose(pose: PeykRigidPose): PeykRigidPose {
        val forward = rotateVector(pose.rotation, PeykVec3(0f, 0f, -1f))
        val yawRad = atan2(-forward.x, -forward.z)
        val half = yawRad * 0.5f
        return PeykRigidPose(
            position = pose.position,
            rotation = normalize(PeykQuat(0f, sin(half), 0f, cos(half)))
        )
    }

    fun poseFromYawDeg(position: PeykVec3, yawDeg: Float): PeykRigidPose {
        val half = (yawDeg * PI.toFloat() / 180f) * 0.5f
        return PeykRigidPose(
            position = position,
            rotation = normalize(PeykQuat(0f, sin(half), 0f, cos(half)))
        )
    }

    fun blendPose(a: PeykRigidPose, b: PeykRigidPose, alpha: Float): PeykRigidPose = PeykRigidPose(
        position = lerp(a.position, b.position, alpha),
        rotation = slerp(a.rotation, b.rotation, alpha)
    )

    fun forwardRay(pose: PeykRigidPose): PeykVec3 =
        normalizeVec(rotateVector(pose.rotation, PeykVec3(0f, 0f, -1f)))

    fun quatToEulerDeg(qRaw: PeykQuat): Triple<Float, Float, Float> {
        val q = normalize(qRaw)
        // Yaw (Y), Pitch (X), Roll (Z) for ARCore right-handed Y-up frame
        val sinP = (2f * (q.w * q.x - q.y * q.z)).coerceIn(-1f, 1f)
        val pitchRad = kotlin.math.asin(sinP)
        val yawRad = atan2(2f * (q.w * q.y + q.x * q.z), 1f - 2f * (q.x * q.x + q.y * q.y))
        val rollRad = atan2(2f * (q.w * q.z + q.x * q.y), 1f - 2f * (q.x * q.x + q.z * q.z))
        val toDeg = (180.0 / PI).toFloat()
        return Triple(yawRad * toDeg, pitchRad * toDeg, rollRad * toDeg)
    }

    /** Signed shortest angular difference (toDeg - fromDeg) wrapped into (-180, 180]. */
    fun shortestAngleDeltaDeg(fromDeg: Float, toDeg: Float): Float {
        var delta = (toDeg - fromDeg) % 360f
        if (delta > 180f) delta -= 360f
        if (delta <= -180f) delta += 360f
        return delta
    }
}

/**
 * Stateful shared spatial coordinate manager & synced virtual object registry.
 * Thread-safe via synchronization lock.
 */
class PeykSharedSpatialFrame {
    private val lock = Any()
    private var state = PeykARSharedFrameState()
    private var refLocalPose: PeykRigidPose? = null
    private var refLocalInverse: PeykRigidPose? = null
    private val sharedObjects = LinkedHashMap<String, PeykARSharedObject>()

    fun getState(): PeykARSharedFrameState = synchronized(lock) { state }

    /**
     * Aligns this device's local ARCore world frame to the shared arena origin.
     * Passing an existing pose blends smoothly on re-scan to eliminate visual popping.
     */
    fun alignToReferenceAnchor(
        sessionId: String,
        localAnchorPose: PeykRigidPose,
        method: String = "qr_spatial_anchor",
        markerSizeCm: Float = 16f,
        confidence: Float = 0.9f,
        gravityAlign: Boolean = true,
        nowMs: Long = System.currentTimeMillis()
    ): PeykARSharedFrameState = synchronized(lock) {
        val candidate = if (gravityAlign) PeykSE3Math.gravityLevelPose(localAnchorPose) else PeykRigidPose(
            position = localAnchorPose.position,
            rotation = PeykSE3Math.normalize(localAnchorPose.rotation)
        )
        val prev = refLocalPose
        val blended = if (prev != null && state.sessionId == sessionId && abs(PeykSE3Math.distance(prev.position, candidate.position)) < 0.75f) {
            PeykSE3Math.blendPose(prev, candidate, 0.35f)
        } else {
            candidate
        }
        refLocalPose = blended
        refLocalInverse = PeykSE3Math.inverse(blended)
        state = PeykARSharedFrameState(
            aligned = true,
            sessionId = sessionId,
            method = method,
            markerSizeCm = markerSizeCm.coerceIn(6f, 100f),
            confidence = confidence.coerceIn(0f, 1f),
            referenceLocalPose = blended,
            updatedAtMs = nowMs,
            statusReason = when (method) {
                "qr_spatial_anchor" -> "مختصات فضایی مشترک با نشانگر QR هم‌تراز شد"
                "arcore_plane_manual" -> "مختصات فضایی مشترک روی سطح ARCore هم‌تراز شد"
                else -> "مختصات فضایی هم‌تراز شد"
            }
        )
        state
    }

    fun reset() = synchronized(lock) {
        refLocalPose = null
        refLocalInverse = null
        sharedObjects.clear()
        state = PeykARSharedFrameState()
    }

    fun localToSharedPose(localPose: PeykRigidPose): PeykRigidPose? = synchronized(lock) {
        val inv = refLocalInverse ?: return null
        PeykSE3Math.compose(inv, localPose)
    }

    fun sharedToLocalPose(sharedPose: PeykRigidPose): PeykRigidPose? = synchronized(lock) {
        val ref = refLocalPose ?: return null
        PeykSE3Math.compose(ref, sharedPose)
    }

    fun localToSharedPoint(localPoint: PeykVec3): PeykVec3? = synchronized(lock) {
        val inv = refLocalInverse ?: return null
        PeykSE3Math.transformPoint(inv, localPoint)
    }

    fun sharedToLocalPoint(sharedPoint: PeykVec3): PeykVec3? = synchronized(lock) {
        val ref = refLocalPose ?: return null
        PeykSE3Math.transformPoint(ref, sharedPoint)
    }

    fun localToSharedDirection(localDir: PeykVec3): PeykVec3? = synchronized(lock) {
        val inv = refLocalInverse ?: return null
        PeykSE3Math.normalizeVec(PeykSE3Math.rotateVector(inv.rotation, localDir))
    }

    fun upsertSharedObject(obj: PeykARSharedObject): Boolean = synchronized(lock) {
        val existing = sharedObjects[obj.id]
        if (existing != null && obj.version < existing.version) return false
        if (existing != null && obj.version == existing.version && obj.updatedAtMs < existing.updatedAtMs) return false
        sharedObjects[obj.id] = obj
        if (sharedObjects.size > 128) {
            val firstKey = sharedObjects.keys.firstOrNull()
            if (firstKey != null) sharedObjects.remove(firstKey)
        }
        true
    }

    fun removeSharedObject(id: String): Boolean = synchronized(lock) {
        sharedObjects.remove(id) != null
    }

    fun listSharedObjects(): List<PeykARSharedObject> = synchronized(lock) {
        sharedObjects.values.toList()
    }
}
