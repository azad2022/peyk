package com.example.games.ar

import android.content.Context
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.hardware.display.DisplayManager
import android.view.Surface
import com.google.ar.core.Anchor
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.CameraNotAvailableException
import com.google.ar.core.exceptions.NotYetAvailableException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.min

data class PeykARCoreFrameSnapshot(
    val timestampMs: Long,
    val trackingState: String,
    val trackingFailureReason: String,
    val cameraPoseLocal: PeykRigidPose?,
    val lightIntensity: Float,
    val planes: List<PeykARPlane>,
    val anchors: List<PeykARAnchorInfo>,
    val depthSummary: PeykARDepthSummary,
    val pointCloud: List<PeykARPointCloudSample>,
    val meshChunk: PeykARMeshChunk?
)

/**
 * Pure-Kotlin helper converting YUV_420_888 image planes into packed NV21 bytes in memory
 * for offline ZXing QR marker detection & MediaPipe Pose inference on ARCore frames.
 */
internal object PeykYuvConverter {
    fun yuv420ToNv21(
        yBuf: ByteBuffer,
        uBuf: ByteBuffer,
        vBuf: ByteBuffer,
        width: Int,
        height: Int,
        yRowStride: Int,
        yPixelStride: Int,
        uvRowStride: Int,
        uvPixelStride: Int,
        out: ByteArray
    ): Boolean {
        val required = width * height + (width * height) / 2
        if (out.size < required) return false
        var pos = 0
        for (row in 0 until height) {
            val rowOff = row * yRowStride
            if (yPixelStride == 1 && rowOff + width <= yBuf.limit()) {
                yBuf.position(rowOff)
                yBuf.get(out, pos, width)
                pos += width
            } else {
                for (col in 0 until width) {
                    val idx = rowOff + col * yPixelStride
                    out[pos++] = if (idx < yBuf.limit()) yBuf.get(idx) else 0
                }
            }
        }
        val uvHeight = height / 2
        val uvWidth = width / 2
        for (row in 0 until uvHeight) {
            val rowOff = row * uvRowStride
            for (col in 0 until uvWidth) {
                val idx = rowOff + col * uvPixelStride
                val vVal = if (idx < vBuf.limit()) vBuf.get(idx) else 128.toByte()
                val uVal = if (idx < uBuf.limit()) uBuf.get(idx) else 128.toByte()
                out[pos++] = vVal
                out[pos++] = uVal
            }
        }
        return true
    }
}

/**
 * Real Google ARCore Session, GL camera background renderer, Plane Detection,
 * Depth API (`acquireDepthImage16Bits`), Point Cloud, lightweight 3D Scene Mesh reconstruction,
 * Hit Testing, and 3D Spatial Anchors.
 *
 * Strictly offline & privacy-preserving: camera frames stay strictly in memory, never saved or sent.
 */
class PeykARCoreController(
    context: Context,
    private val deviceTier: PeykARDeviceTier,
    private val sharedFrame: PeykSharedSpatialFrame,
    private val onFrameSnapshot: (PeykARCoreFrameSnapshot) -> Unit,
    private val onCameraImageForVision: ((nv21: ByteArray, width: Int, height: Int, rotDeg: Int) -> Unit)? = null,
    private val onError: (String) -> Unit = {}
) : GLSurfaceView.Renderer {

    private val appContext = context.applicationContext
    @Volatile var session: Session? = null
        private set
    @Volatile var isRunning = false
        private set
    @Volatile var isDepthSupported = false
        private set

    private var cameraTextureId: Int = -1
    private var shaderProgram: Int = 0
    private var posAttrib: Int = 0
    private var texAttrib: Int = 0
    private var quadCoords: FloatBuffer
    private var quadTexCoords: FloatBuffer
    private var transformedTexCoords: FloatBuffer

    private var viewportWidth = 0
    private var viewportHeight = 0
    private var displayRotation = Surface.ROTATION_0
    private var lastSnapshotEmitMs = 0L
    private var lastDepthReadMs = 0L
    private var lastVisionMs = 0L
    private var lastMeshVersion = 0
    private var lastMeshBuildMs = 0L
    private var nv21Scratch = ByteArray(0)
    private var depthGridCache = FloatArray(DEPTH_GRID_COLS * DEPTH_GRID_ROWS)
    private var depthCacheWidth = 0
    private var depthCacheHeight = 0
    private var lastDepthSummary = PeykARDepthSummary()
    private var latestPoints: List<PeykARPointCloudSample> = emptyList()
    private var latestPlanes: List<PeykARPlane> = emptyList()
    private var latestMesh: PeykARMeshChunk? = null
    private var latestCameraPose: PeykRigidPose? = null

    private data class AnchorRecord(
        val id: String,
        val label: String,
        val ownerPeerId: String?,
        val createdAtMs: Long,
        @Volatile var updatedAtMs: Long,
        @Volatile var anchor: Anchor
    )

    private val activeAnchors = ConcurrentHashMap<String, AnchorRecord>()
    private val pendingCommands = ConcurrentLinkedQueue<() -> Unit>()
    private var pendingHitResultCallback: Triple<Float, Float, (List<PeykARHitResult>) -> Unit>? = null

    private var enableDepth = true
    private var enablePlanes = true
    private var enablePointCloud = false
    private var enableSceneMesh = false
    private var enableVisionFrames = true

    init {
        val quad = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        val tex = floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f)
        quadCoords = ByteBuffer.allocateDirect(quad.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(quad); position(0) }
        quadTexCoords = ByteBuffer.allocateDirect(tex.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(tex); position(0) }
        transformedTexCoords = ByteBuffer.allocateDirect(tex.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    }

    fun configureOptions(options: PeykARTrackingOptions) {
        enableDepth = options.enableDepth
        enablePlanes = options.enablePlanes
        enablePointCloud = options.enablePointCloud
        enableSceneMesh = options.enableSceneMesh
        enableVisionFrames = options.enableBodyTracking || options.enablePoseEstimation || options.enableMarkerTracking
        pendingCommands.offer {
            session?.let { applySessionConfig(it) }
        }
    }

    fun createAndResume(): Boolean {
        val existing = session
        if (existing != null) {
            return resumeSession(existing)
        }
        val created = runCatching {
            val availability = ArCoreApk.getInstance().checkAvailability(appContext)
            if (!availability.isSupported) {
                onError("ARCore روی این دستگاه پشتیبانی نمی‌شود.")
                return false
            }
            if (availability == ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED ||
                availability == ArCoreApk.Availability.SUPPORTED_APK_TOO_OLD
            ) {
                onError("سرویس Google Play Services for AR نصب نیست؛ حالت دوربین + حسگر فعال شد.")
                return false
            }
            Session(appContext).also { applySessionConfig(it) }
        }.onFailure { err ->
            onError(err.message ?: "خطا در ایجاد نشست ARCore")
        }.getOrNull() ?: return false

        session = created
        return resumeSession(created)
    }

    private fun applySessionConfig(s: Session) {
        val cfg = s.config
        cfg.updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
        cfg.focusMode = Config.FocusMode.AUTO
        cfg.planeFindingMode = if (enablePlanes) Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL else Config.PlaneFindingMode.DISABLED
        isDepthSupported = s.isDepthModeSupported(Config.DepthMode.AUTOMATIC)
        cfg.depthMode = if (enableDepth && isDepthSupported) Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED
        cfg.lightEstimationMode = Config.LightEstimationMode.AMBIENT_INTENSITY
        s.configure(cfg)
    }

    private fun resumeSession(s: Session): Boolean {
        return runCatching {
            s.resume()
            isRunning = true
            true
        }.onFailure { err ->
            isRunning = false
            val msg = if (err is CameraNotAvailableException) "دوربین در دسترس نیست." else err.message ?: "خطا در ادامه ARCore"
            onError(msg)
        }.getOrDefault(false)
    }

    fun pause() {
        isRunning = false
        runCatching { session?.pause() }
    }

    fun close() {
        isRunning = false
        activeAnchors.values.forEach { runCatching { it.anchor.detach() } }
        activeAnchors.clear()
        runCatching { session?.close() }
        session = null
    }

    fun updateDisplayGeometry(rotation: Int, width: Int, height: Int) {
        displayRotation = rotation
        viewportWidth = width
        viewportHeight = height
        pendingCommands.offer {
            session?.setDisplayGeometry(displayRotation, viewportWidth, viewportHeight)
        }
    }

    fun performHitTestAsync(normX: Float, normY: Float, onResult: (List<PeykARHitResult>) -> Unit) {
        pendingHitResultCallback = Triple(normX.coerceIn(0f, 1f), normY.coerceIn(0f, 1f), onResult)
    }

    fun createAnchorAtScreen(
        normX: Float,
        normY: Float,
        label: String = "anchor",
        ownerPeerId: String? = null,
        onCreated: (PeykARAnchorInfo?) -> Unit
    ) {
        performHitTestAsync(normX, normY) { hits ->
            val first = hits.firstOrNull()
            if (first == null) {
                onCreated(null)
            } else {
                createAnchorAtPose(first.localPose, label, ownerPeerId, onCreated)
            }
        }
    }

    fun createAnchorAtPose(
        localPose: PeykRigidPose,
        label: String = "anchor",
        ownerPeerId: String? = null,
        onCreated: (PeykARAnchorInfo?) -> Unit
    ) {
        pendingCommands.offer {
            val s = session ?: run { onCreated(null); return@offer }
            val arPose = toArPose(localPose)
            val created = runCatching { s.createAnchor(arPose) }.getOrNull()
            if (created == null) {
                onCreated(null)
                return@offer
            }
            val now = System.currentTimeMillis()
            val id = "anc_${UUID.randomUUID().toString().take(8)}"
            val record = AnchorRecord(id, label, ownerPeerId, now, now, created)
            activeAnchors[id] = record
            onCreated(record.toInfo(sharedFrame))
        }
    }

    fun moveAnchor(id: String, newLocalPose: PeykRigidPose, onMoved: (Boolean) -> Unit = {}) {
        pendingCommands.offer {
            val s = session ?: run { onMoved(false); return@offer }
            val record = activeAnchors[id] ?: run { onMoved(false); return@offer }
            val replacement = runCatching { s.createAnchor(toArPose(newLocalPose)) }.getOrNull()
                ?: run { onMoved(false); return@offer }
            runCatching { record.anchor.detach() }
            record.anchor = replacement
            record.updatedAtMs = System.currentTimeMillis()
            onMoved(true)
        }
    }

    fun removeAnchor(id: String): Boolean {
        val removed = activeAnchors.remove(id) ?: return false
        pendingCommands.offer { runCatching { removed.anchor.detach() } }
        return true
    }

    fun clearAnchors() {
        val list = activeAnchors.values.toList()
        activeAnchors.clear()
        pendingCommands.offer { list.forEach { runCatching { it.anchor.detach() } } }
    }

    fun sampleDepthAt(normX: Float, normY: Float): Float? {
        if (!lastDepthSummary.active || depthGridCache.isEmpty()) return null
        val c = (normX.coerceIn(0f, 0.999f) * DEPTH_GRID_COLS).toInt()
        val r = (normY.coerceIn(0f, 0.999f) * DEPTH_GRID_ROWS).toInt()
        val v = depthGridCache[r * DEPTH_GRID_COLS + c]
        return v.takeIf { it > 0.1f && it < 20f }
    }

    fun getLatestPlanes(): List<PeykARPlane> = latestPlanes
    fun getLatestAnchors(): List<PeykARAnchorInfo> = activeAnchors.values.map { it.toInfo(sharedFrame) }
    fun getLatestDepthSummary(): PeykARDepthSummary = lastDepthSummary
    fun getLatestPointCloud(maxPoints: Int = 256): List<PeykARPointCloudSample> = latestPoints.take(maxPoints.coerceIn(1, 1024))
    fun getLatestMesh(): PeykARMeshChunk? = latestMesh
    fun getLatestCameraPose(): PeykRigidPose? = latestCameraPose

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.02f, 0.04f, 0.08f, 1f)
        val texIds = IntArray(1)
        GLES20.glGenTextures(1, texIds, 0)
        cameraTextureId = texIds[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTextureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        shaderProgram = buildOesShaderProgram()
        posAttrib = GLES20.glGetAttribLocation(shaderProgram, "a_Position")
        texAttrib = GLES20.glGetAttribLocation(shaderProgram, "a_TexCoord")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        viewportWidth = width
        viewportHeight = height
        val dm = appContext.getSystemService(DisplayManager::class.java)
        displayRotation = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        session?.setDisplayGeometry(displayRotation, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        while (true) {
            val cmd = pendingCommands.poll() ?: break
            runCatching { cmd() }
        }
        val s = session ?: return
        if (!isRunning) return

        runCatching {
            s.setCameraTextureName(cameraTextureId)
            val frame = s.update()
            drawCameraBackground(frame)
            processArFrame(s, frame)
        }.onFailure { err ->
            if (err is CameraNotAvailableException) {
                isRunning = false
                onError("دوربین ARCore قطع شد.")
            } else {
                Log.w(TAG, "ARCore frame error: ${err.message}")
            }
        }
    }

    private fun drawCameraBackground(frame: Frame) {
        if (shaderProgram == 0 || cameraTextureId < 0) return
        if (frame.hasDisplayGeometryChanged()) {
            quadTexCoords.position(0)
            transformedTexCoords.position(0)
            frame.transformCoordinates2d(
                com.google.ar.core.Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,
                quadCoords,
                com.google.ar.core.Coordinates2d.TEXTURE_NORMALIZED,
                transformedTexCoords
            )
        }
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glUseProgram(shaderProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTextureId)
        quadCoords.position(0)
        transformedTexCoords.position(0)
        GLES20.glVertexAttribPointer(posAttrib, 2, GLES20.GL_FLOAT, false, 0, quadCoords)
        GLES20.glVertexAttribPointer(texAttrib, 2, GLES20.GL_FLOAT, false, 0, transformedTexCoords)
        GLES20.glEnableVertexAttribArray(posAttrib)
        GLES20.glEnableVertexAttribArray(texAttrib)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posAttrib)
        GLES20.glDisableVertexAttribArray(texAttrib)
    }

    private fun processArFrame(s: Session, frame: Frame) {
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowMs = System.currentTimeMillis()
        val cam = frame.camera
        val camPose = if (cam.trackingState == TrackingState.TRACKING) fromArPose(cam.pose) else null
        latestCameraPose = camPose

        // Handle pending hit-test request on the live frame immediately
        pendingHitResultCallback?.let { req ->
            pendingHitResultCallback = null
            val px = req.first * viewportWidth.coerceAtLeast(1)
            val py = req.second * viewportHeight.coerceAtLeast(1)
            val results = frame.hitTest(px, py).take(6).map { hit ->
                val trackable = hit.trackable
                val hitType = when (trackable) {
                    is Plane -> "plane"
                    is com.google.ar.core.DepthPoint -> "depth_point"
                    is com.google.ar.core.Point -> "point"
                    else -> "instant_placement"
                }
                val localPose = fromArPose(hit.hitPose)
                val up = hit.hitPose.yAxis
                PeykARHitResult(
                    hitType = hitType,
                    distanceM = hit.distance,
                    localPose = localPose,
                    sharedPose = sharedFrame.localToSharedPose(localPose),
                    normal = PeykVec3(up[0], up[1], up[2]),
                    planeId = if (trackable is Plane) "plane_${trackable.hashCode()}" else null
                )
            }
            req.third(results)
        }

        // Depth API reading (rate-limited for thermal/CPU efficiency)
        val depthInterval = when (deviceTier) {
            PeykARDeviceTier.HIGH -> 100L
            PeykARDeviceTier.MEDIUM -> 160L
            PeykARDeviceTier.LOW -> 260L
        }
        if (enableDepth && isDepthSupported && cam.trackingState == TrackingState.TRACKING && (nowElapsed - lastDepthReadMs >= depthInterval)) {
            lastDepthReadMs = nowElapsed
            readDepthImage(frame, nowMs)
        }

        // Vision frame dispatch into MediaPipe Pose + ZXing marker detector (strictly in memory)
        val visionInterval = when (deviceTier) {
            PeykARDeviceTier.HIGH -> 80L
            PeykARDeviceTier.MEDIUM -> 130L
            PeykARDeviceTier.LOW -> 210L
        }
        val visionCb = onCameraImageForVision
        if (enableVisionFrames && visionCb != null && (nowElapsed - lastVisionMs >= visionInterval)) {
            lastVisionMs = nowElapsed
            val camImage = try { frame.acquireCameraImage() } catch (_: NotYetAvailableException) { null } catch (_: Exception) { null }
            if (camImage != null) {
                try {
                    val w = camImage.width
                    val h = camImage.height
                    val needSize = w * h + (w * h) / 2
                    if (nv21Scratch.size < needSize) nv21Scratch = ByteArray(needSize)
                    val planes = camImage.planes
                    if (planes.size >= 3) {
                        val ok = PeykYuvConverter.yuv420ToNv21(
                            yBuf = planes[0].buffer,
                            uBuf = planes[1].buffer,
                            vBuf = planes[2].buffer,
                            width = w,
                            height = h,
                            yRowStride = planes[0].rowStride,
                            yPixelStride = planes[0].pixelStride,
                            uvRowStride = planes[1].rowStride,
                            uvPixelStride = planes[1].pixelStride,
                            out = nv21Scratch
                        )
                        if (ok) {
                            val rotDeg = when (displayRotation) {
                                Surface.ROTATION_90 -> 0
                                Surface.ROTATION_180 -> 270
                                Surface.ROTATION_270 -> 180
                                else -> 90
                            }
                            visionCb(nv21Scratch, w, h, rotDeg)
                        }
                    }
                } finally {
                    runCatching { camImage.close() }
                }
            }
        }

        // Throttle high-level state emission to Compose / JS bridge (~12-20 Hz)
        val emitInterval = when (deviceTier) {
            PeykARDeviceTier.HIGH -> 55L
            PeykARDeviceTier.MEDIUM -> 85L
            PeykARDeviceTier.LOW -> 140L
        }
        if (nowElapsed - lastSnapshotEmitMs < emitInterval) return
        lastSnapshotEmitMs = nowElapsed

        // Planes
        val planes = if (enablePlanes) {
            s.getAllTrackables(Plane::class.java)
                .filter { it.trackingState == TrackingState.TRACKING && it.subsumedBy == null }
                .take(12)
                .map { plane ->
                    val center = fromArPose(plane.centerPose)
                    val polyBuf = plane.polygon
                    val polyPts = mutableListOf<PeykVec3>()
                    var i = 0
                    while (i + 1 < polyBuf.limit() && polyPts.size < 16) {
                        val lx = polyBuf.get(i)
                        val lz = polyBuf.get(i + 1)
                        val wp = plane.centerPose.transformPoint(floatArrayOf(lx, 0f, lz))
                        polyPts.add(PeykVec3(wp[0], wp[1], wp[2]))
                        i += 2
                    }
                    val pType = when (plane.type) {
                        Plane.Type.HORIZONTAL_UPWARD_FACING -> "horizontal_up"
                        Plane.Type.HORIZONTAL_DOWNWARD_FACING -> "horizontal_down"
                        else -> "vertical"
                    }
                    PeykARPlane(
                        id = "plane_${plane.hashCode()}",
                        type = pType,
                        centerPose = center,
                        extentX = plane.extentX,
                        extentZ = plane.extentZ,
                        polygon = polyPts,
                        trackingState = "tracking"
                    )
                }
        } else emptyList()
        latestPlanes = planes

        // Point cloud (capped for bandwidth/memory)
        val pts = if (enablePointCloud || enableSceneMesh) {
            val maxPts = when (deviceTier) {
                PeykARDeviceTier.HIGH -> 256
                PeykARDeviceTier.MEDIUM -> 128
                PeykARDeviceTier.LOW -> 64
            }
            val pc = frame.acquirePointCloud()
            try {
                val buf = pc.points
                val out = ArrayList<PeykARPointCloudSample>(min(maxPts, buf.remaining() / 4))
                var idx = 0
                while (idx + 3 < buf.limit() && out.size < maxPts) {
                    val conf = buf.get(idx + 3)
                    if (conf >= 0.25f) {
                        out.add(PeykARPointCloudSample(buf.get(idx), buf.get(idx + 1), buf.get(idx + 2), conf))
                    }
                    idx += 4
                }
                out
            } finally {
                runCatching { pc.release() }
            }
        } else emptyList()
        latestPoints = pts

        // Lightweight 3D scene mesh reconstruction from tracked plane polygons (fan triangulation)
        if (enableSceneMesh && (nowElapsed - lastMeshBuildMs >= 650L)) {
            lastMeshBuildMs = nowElapsed
            val verts = ArrayList<Float>()
            val indices = ArrayList<Int>()
            planes.forEach { pl ->
                if (pl.polygon.size >= 3) {
                    val baseIdx = verts.size / 3
                    verts.add(pl.centerPose.position.x)
                    verts.add(pl.centerPose.position.y)
                    verts.add(pl.centerPose.position.z)
                    pl.polygon.forEach { v ->
                        verts.add(v.x); verts.add(v.y); verts.add(v.z)
                    }
                    val n = pl.polygon.size
                    for (k in 0 until n) {
                        indices.add(baseIdx)
                        indices.add(baseIdx + 1 + k)
                        indices.add(baseIdx + 1 + ((k + 1) % n))
                    }
                }
            }
            lastMeshVersion++
            latestMesh = PeykARMeshChunk(
                version = lastMeshVersion,
                source = "arcore_plane_depth_fusion",
                vertices = verts,
                indices = indices,
                planeCount = planes.size,
                depthPointCount = pts.size,
                timestampMs = nowMs
            )
        }

        val anchors = activeAnchors.values.map { it.toInfo(sharedFrame) }
        val light = runCatching { frame.lightEstimate?.pixelIntensity ?: 1f }.getOrDefault(1f)
        val stateName = when (cam.trackingState) {
            TrackingState.TRACKING -> "tracking"
            TrackingState.PAUSED -> "paused"
            else -> "stopped"
        }
        val failureReason = if (cam.trackingState != TrackingState.TRACKING) {
            cam.trackingFailureReason.name.lowercase()
        } else ""

        onFrameSnapshot(
            PeykARCoreFrameSnapshot(
                timestampMs = nowMs,
                trackingState = stateName,
                trackingFailureReason = failureReason,
                cameraPoseLocal = camPose,
                lightIntensity = light,
                planes = planes,
                anchors = anchors,
                depthSummary = lastDepthSummary,
                pointCloud = pts,
                meshChunk = latestMesh
            )
        )
    }

    private fun readDepthImage(frame: Frame, nowMs: Long) {
        val depthImg = try {
            frame.acquireDepthImage16Bits()
        } catch (_: NotYetAvailableException) {
            return
        } catch (_: Exception) {
            return
        }
        try {
            val plane = depthImg.planes.firstOrNull() ?: return
            val w = depthImg.width
            val h = depthImg.height
            depthCacheWidth = w
            depthCacheHeight = h
            val buf = plane.buffer.order(ByteOrder.LITTLE_ENDIAN)
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride

            var minM = Float.MAX_VALUE
            var maxM = 0f
            val gridList = ArrayList<Float>(DEPTH_GRID_COLS * DEPTH_GRID_ROWS)
            for (gr in 0 until DEPTH_GRID_ROWS) {
                val py = ((gr + 0.5f) * h / DEPTH_GRID_ROWS).toInt().coerceIn(0, h - 1)
                for (gc in 0 until DEPTH_GRID_COLS) {
                    val px = ((gc + 0.5f) * w / DEPTH_GRID_COLS).toInt().coerceIn(0, w - 1)
                    val byteIdx = py * rowStride + px * pixelStride
                    val depthM = if (byteIdx + 1 < buf.limit()) {
                        val mm = buf.getShort(byteIdx).toInt() and 0xFFFF
                        if (mm in 150..20_000) mm / 1000f else 0f
                    } else 0f
                    depthGridCache[gr * DEPTH_GRID_COLS + gc] = depthM
                    gridList.add(depthM)
                    if (depthM > 0f) {
                        if (depthM < minM) minM = depthM
                        if (depthM > maxM) maxM = depthM
                    }
                }
            }
            val centerM = depthGridCache[(DEPTH_GRID_ROWS / 2) * DEPTH_GRID_COLS + (DEPTH_GRID_COLS / 2)]
                .takeIf { it > 0.1f }
            lastDepthSummary = PeykARDepthSummary(
                supported = true,
                active = true,
                source = "arcore_depth",
                width = w,
                height = h,
                centerDepthM = centerM,
                minDepthM = if (minM < Float.MAX_VALUE) minM else null,
                maxDepthM = if (maxM > 0f) maxM else null,
                gridCols = DEPTH_GRID_COLS,
                gridRows = DEPTH_GRID_ROWS,
                gridMeters = gridList,
                timestampMs = nowMs
            )
        } finally {
            runCatching { depthImg.close() }
        }
    }

    private fun AnchorRecord.toInfo(sharedFrame: PeykSharedSpatialFrame): PeykARAnchorInfo {
        val pose = fromArPose(anchor.pose)
        val tState = when (anchor.trackingState) {
            TrackingState.TRACKING -> "tracking"
            TrackingState.PAUSED -> "paused"
            else -> "stopped"
        }
        return PeykARAnchorInfo(
            id = id,
            label = label,
            localPose = pose,
            sharedPose = sharedFrame.localToSharedPose(pose),
            trackingState = tState,
            ownerPeerId = ownerPeerId,
            createdAtMs = createdAtMs,
            updatedAtMs = updatedAtMs
        )
    }

    private fun buildOesShaderProgram(): Int {
        val vSrc = """
            attribute vec4 a_Position;
            attribute vec2 a_TexCoord;
            varying vec2 v_TexCoord;
            void main() {
                gl_Position = a_Position;
                v_TexCoord = a_TexCoord;
            }
        """.trimIndent()
        val fSrc = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 v_TexCoord;
            uniform samplerExternalOES sTexture;
            void main() {
                gl_FragColor = texture2D(sTexture, v_TexCoord);
            }
        """.trimIndent()
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fSrc)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val sh = GLES20.glCreateShader(type)
        GLES20.glShaderSource(sh, src)
        GLES20.glCompileShader(sh)
        return sh
    }

    companion object {
        private const val TAG = "PeykARCoreController"
        const val DEPTH_GRID_COLS = 16
        const val DEPTH_GRID_ROWS = 12

        fun fromArPose(p: Pose): PeykRigidPose = PeykRigidPose(
            position = PeykVec3(p.tx(), p.ty(), p.tz()),
            rotation = PeykQuat(p.qx(), p.qy(), p.qz(), p.qw())
        )

        fun toArPose(p: PeykRigidPose): Pose = Pose(
            floatArrayOf(p.position.x, p.position.y, p.position.z),
            floatArrayOf(p.rotation.x, p.rotation.y, p.rotation.z, p.rotation.w)
        )
    }
}
