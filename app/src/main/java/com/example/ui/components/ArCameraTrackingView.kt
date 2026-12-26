package com.example.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import android.view.ViewGroup
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.games.LightWarsArMath
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class ArTrackingState(
    val azimuthDeg: Float = 0f,
    val elevationDeg: Float = 0f,
    val sensorAvailable: Boolean = false,
    val sensorLabel: String = "لمسی"
)

/**
 * Tracks real-world device heading (azimuth/elevation) using ROTATION_VECTOR
 * with automatic fallback to ACCELEROMETER + MAGNETIC_FIELD.
 * Axis remapping reads rotation strictly via View.display / DisplayManager.
 */
@Composable
fun rememberArOrientationTracker(
    enabled: Boolean = true
): Pair<State<ArTrackingState>, ArOrientationController> {
    val context = LocalContext.current
    val view = LocalView.current
    val state = remember { mutableStateOf(ArTrackingState()) }
    val controller = remember { ArOrientationController(state) }

    DisposableEffect(context, enabled) {
        if (!enabled) {
            onDispose { }
        } else {
            val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val rotationSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            val gameRotationSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            val accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            val magSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

            val rotMatrix = FloatArray(9)
            val remappedMatrix = FloatArray(9)
            val orientation = FloatArray(3)
            val lastAccel = FloatArray(3)
            val lastMag = FloatArray(3)
            var hasAccel = false
            var hasMag = false

            val activeRotSensor = gameRotationSensor ?: rotationSensor
            val useFusion = activeRotSensor != null
            val hasFallback = accelSensor != null && magSensor != null

            val label = when {
                gameRotationSensor != null -> "ژیروسکوپ AR"
                rotationSensor != null -> "قطب‌نما + ژیرو"
                hasFallback -> "شتاب‌سنج + قطب‌نما"
                else -> "کنترل لمسی"
            }

            state.value = state.value.copy(
                sensorAvailable = useFusion || hasFallback,
                sensorLabel = label
            )

            fun currentDisplayRotation(): Int {
                val viewRot = view.display?.rotation
                if (viewRot != null) return viewRot
                val dm = context.getSystemService(DisplayManager::class.java)
                return dm?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
            }

            fun processRotationMatrix(source: FloatArray) {
                // Upright AR camera frame: phone screen faces user, back camera points along -Z
                val rot = currentDisplayRotation()
                val (axisX, axisY) = when (rot) {
                    Surface.ROTATION_90 -> SensorManager.AXIS_Z to SensorManager.AXIS_MINUS_X
                    Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Z
                    Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Z to SensorManager.AXIS_X
                    else -> SensorManager.AXIS_X to SensorManager.AXIS_Z
                }
                val ok = SensorManager.remapCoordinateSystem(source, axisX, axisY, remappedMatrix)
                if (!ok) return
                SensorManager.getOrientation(remappedMatrix, orientation)
                val rawAzimuth = LightWarsArMath.normalizeAzimuth((orientation[0] * 180.0 / PI).toFloat())
                // Invert pitch so tilting phone skyward gives positive elevation degrees
                val rawElevation = ((-orientation[1] * 180.0 / PI).toFloat()).coerceIn(-52f, 52f)
                controller.onSensorSample(rawAzimuth, rawElevation, label)
            }

            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    when (event.sensor.type) {
                        Sensor.TYPE_GAME_ROTATION_VECTOR,
                        Sensor.TYPE_ROTATION_VECTOR -> {
                            SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                            processRotationMatrix(rotMatrix)
                        }
                        Sensor.TYPE_ACCELEROMETER -> {
                            System.arraycopy(event.values, 0, lastAccel, 0, 3)
                            hasAccel = true
                            if (hasMag && !useFusion) {
                                if (SensorManager.getRotationMatrix(rotMatrix, null, lastAccel, lastMag)) {
                                    processRotationMatrix(rotMatrix)
                                }
                            }
                        }
                        Sensor.TYPE_MAGNETIC_FIELD -> {
                            System.arraycopy(event.values, 0, lastMag, 0, 3)
                            hasMag = true
                            if (hasAccel && !useFusion) {
                                if (SensorManager.getRotationMatrix(rotMatrix, null, lastAccel, lastMag)) {
                                    processRotationMatrix(rotMatrix)
                                }
                            }
                        }
                    }
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }

            if (sensorManager != null) {
                if (activeRotSensor != null) {
                    sensorManager.registerListener(listener, activeRotSensor, SensorManager.SENSOR_DELAY_GAME)
                } else if (hasFallback) {
                    sensorManager.registerListener(listener, accelSensor, SensorManager.SENSOR_DELAY_GAME)
                    sensorManager.registerListener(listener, magSensor, SensorManager.SENSOR_DELAY_GAME)
                }
            }

            onDispose {
                sensorManager?.unregisterListener(listener)
            }
        }
    }

    return state to controller
}

class ArOrientationController(
    private val state: androidx.compose.runtime.MutableState<ArTrackingState>
) {
    private var hasInitialReference = false
    private var referenceAzimuthDeg = 0f
    private var rawLastAzimuth = 0f
    private var rawLastElevation = 0f
    private var touchOffsetAzimuth = 0f
    private var touchOffsetElevation = 0f
    private var smoothedAzimuth = 0f
    private var smoothedElevation = 0f

    fun onSensorSample(rawAz: Float, rawEl: Float, label: String) {
        rawLastAzimuth = rawAz
        rawLastElevation = rawEl
        if (!hasInitialReference) {
            referenceAzimuthDeg = rawAz
            hasInitialReference = true
        }
        val relAz = LightWarsArMath.normalizeAzimuth((rawAz - referenceAzimuthDeg) + touchOffsetAzimuth)
        val relEl = (rawEl + touchOffsetElevation).coerceIn(-46f, 46f)
        smoothedAzimuth = LightWarsArMath.lerpAngleDeg(smoothedAzimuth, relAz, 0.28f)
        smoothedElevation += (relEl - smoothedElevation) * 0.28f
        state.value = ArTrackingState(
            azimuthDeg = smoothedAzimuth,
            elevationDeg = smoothedElevation.coerceIn(-46f, 46f),
            sensorAvailable = true,
            sensorLabel = label
        )
    }

    fun applyDragDelta(deltaAzDeg: Float, deltaElDeg: Float) {
        touchOffsetAzimuth = LightWarsArMath.normalizeAzimuth(touchOffsetAzimuth + deltaAzDeg)
        touchOffsetElevation = (touchOffsetElevation + deltaElDeg).coerceIn(-42f, 42f)
        if (!state.value.sensorAvailable) {
            smoothedAzimuth = touchOffsetAzimuth
            smoothedElevation = touchOffsetElevation
            state.value = state.value.copy(
                azimuthDeg = smoothedAzimuth,
                elevationDeg = smoothedElevation
            )
        }
    }

    fun recenter() {
        referenceAzimuthDeg = rawLastAzimuth
        touchOffsetAzimuth = 0f
        touchOffsetElevation = 0f
        smoothedAzimuth = 0f
        smoothedElevation = if (state.value.sensorAvailable) rawLastElevation.coerceIn(-30f, 30f) else 0f
        state.value = state.value.copy(
            azimuthDeg = smoothedAzimuth,
            elevationDeg = smoothedElevation
        )
    }
}

/**
 * Live back-camera preview powered by CameraX, bound strictly to LocalLifecycleOwner.
 */
@Composable
fun ArCameraPreviewLayer(
    modifier: Modifier = Modifier,
    onCameraUnavailable: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var cameraFailed by remember { mutableStateOf(false) }

    if (cameraFailed) {
        HolographicArGridBackdrop(
            azimuthDeg = 0f,
            elevationDeg = 0f,
            modifier = modifier
        )
        return
    }

    var isDisposed by remember { mutableStateOf(false) }
    var cameraProviderRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                scaleType = PreviewView.ScaleType.FILL_CENTER
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            }
            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
            cameraProviderFuture.addListener({
                if (isDisposed) return@addListener
                runCatching {
                    val provider = cameraProviderFuture.get()
                    cameraProviderRef = provider
                    if (isDisposed) {
                        provider.unbindAll()
                        return@addListener
                    }
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val selector = when {
                        provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                        provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                        else -> throw IllegalStateException("No camera available")
                    }
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, selector, preview)
                }.onFailure {
                    if (!isDisposed) {
                        cameraFailed = true
                        onCameraUnavailable()
                    }
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        }
    )

    DisposableEffect(lifecycleOwner) {
        onDispose {
            isDisposed = true
            runCatching {
                cameraProviderRef?.unbindAll()
            }
            cameraProviderRef = null
        }
    }
}

/**
 * Tactical holographic 3D horizon grid used when camera permission is denied,
 * device has no camera, or the player toggles Grid/Tactical AR mode.
 */
@Composable
fun HolographicArGridBackdrop(
    azimuthDeg: Float,
    elevationDeg: Float,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF040914),
                        Color(0xFF081427),
                        Color(0xFF0B1E33),
                        Color(0xFF050B16)
                    )
                )
            )
    ) {
        val w = size.width
        val h = size.height
        val horizonY = (h * 0.52f + (elevationDeg / 45f) * h * 0.38f).coerceIn(h * 0.14f, h * 0.88f)
        val gridCyan = Color(0xFF00E5FF)

        // Subtle atmospheric horizon glow
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Transparent,
                    gridCyan.copy(alpha = 0.14f),
                    Color(0xFF7C3AED).copy(alpha = 0.10f),
                    Color.Transparent
                ),
                startY = horizonY - h * 0.18f,
                endY = horizonY + h * 0.22f
            )
        )

        // Parallax starfield / AR spatial anchors
        val azShift = (azimuthDeg / 360f) * w * 2.4f
        for (i in 0..42) {
            val seedX = ((i * 197.3f + azShift) % w + w) % w
            val seedY = (((i * 83.7f) % (h * 0.86f)) + (elevationDeg * 2.6f) + h) % h
            val r = if (i % 5 == 0) 2.4f else 1.2f
            drawCircle(
                color = if (i % 4 == 0) gridCyan.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.25f),
                radius = r,
                center = Offset(seedX, seedY)
            )
        }

        // Horizon ring line
        drawLine(
            color = gridCyan.copy(alpha = 0.55f),
            start = Offset(0f, horizonY),
            end = Offset(w, horizonY),
            strokeWidth = 2.2f
        )

        // Azimuth compass ticks along horizon
        val centerDeg = LightWarsArMath.normalizeAzimuth(azimuthDeg)
        for (degOffset in -36..36 step 6) {
            val x = w * 0.5f + (degOffset / 56f) * w
            val tickH = if (((centerDeg.toInt() + degOffset) % 30) == 0) 18f else 8f
            drawLine(
                color = gridCyan.copy(alpha = 0.45f),
                start = Offset(x, horizonY - tickH),
                end = Offset(x, horizonY + tickH),
                strokeWidth = 1.6f
            )
        }

        // Perspective ground grid lines receding to vanishing point
        val vanish = Offset(w * 0.5f, horizonY)
        val colCount = 12
        val phaseShift = ((azimuthDeg % 15f) / 15f)
        for (i in -colCount..colCount) {
            val bottomX = w * 0.5f + (i - phaseShift) * (w * 0.16f)
            drawLine(
                color = gridCyan.copy(alpha = 0.18f),
                start = vanish,
                end = Offset(bottomX, h),
                strokeWidth = 1.4f
            )
        }

        // Horizontal perspective depth bands
        for (row in 1..9) {
            val t = row / 9f
            val y = horizonY + (h - horizonY) * (t * t)
            drawLine(
                color = gridCyan.copy(alpha = 0.10f + 0.16f * t),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.3f
            )
        }

        // Upper holographic dome arcs
        val domeR = w * 0.72f
        drawCircle(
            color = Color(0xFFA855F7).copy(alpha = 0.12f),
            radius = domeR,
            center = Offset(w * 0.5f, horizonY),
            style = Stroke(width = 1.4f)
        )
    }
}
