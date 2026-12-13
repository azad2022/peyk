package com.example

import com.example.media.CallMediaEngine
import kotlinx.coroutines.channels.Channel
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CallMediaEngineTest {

    @Test
    fun computeVideoTransformSpec_rotates90AndPreservesPortraitAspectRatio() {
        // Typical 640x480 landscape camera sensor held in portrait (90 degrees)
        val spec = CallMediaEngine.computeVideoTransformSpec(
            sourceWidth = 640,
            sourceHeight = 480,
            rotationDegrees = 90,
            maxDim = 320
        )
        assertEquals(90, spec.normalizedRotation)
        assertEquals(240, spec.targetWidth)
        assertEquals(320, spec.targetHeight)
        assertEquals(0.5f, spec.scale, 0.001f)
    }

    @Test
    fun computeVideoTransformSpec_rotates270FrontCameraAndCapsMaxDim() {
        val spec = CallMediaEngine.computeVideoTransformSpec(
            sourceWidth = 1280,
            sourceHeight = 720,
            rotationDegrees = 270,
            maxDim = 320
        )
        assertEquals(270, spec.normalizedRotation)
        assertEquals(180, spec.targetWidth)
        assertEquals(320, spec.targetHeight)
    }

    @Test
    fun computeVideoTransformSpec_doesNotUpscaleSmallFrames() {
        val spec = CallMediaEngine.computeVideoTransformSpec(
            sourceWidth = 240,
            sourceHeight = 180,
            rotationDegrees = 0,
            maxDim = 320
        )
        assertEquals(0, spec.normalizedRotation)
        assertEquals(240, spec.targetWidth)
        assertEquals(180, spec.targetHeight)
        assertEquals(1f, spec.scale, 0.001f)
    }

    @Test
    fun computeVideoTransformSpec_normalizesNegativeAndFullTurnRotations() {
        val neg90 = CallMediaEngine.computeVideoTransformSpec(640, 480, -90, 320)
        assertEquals(270, neg90.normalizedRotation)
        assertEquals(240, neg90.targetWidth)
        assertEquals(320, neg90.targetHeight)

        val turn360 = CallMediaEngine.computeVideoTransformSpec(640, 480, 360, 320)
        assertEquals(0, turn360.normalizedRotation)
        assertEquals(320, turn360.targetWidth)
        assertEquals(240, turn360.targetHeight)
    }

    @Test
    fun conflatedFrameChannel_dropsStaleFramesAndKeepsLatest() {
        val channel = Channel<ByteArray>(Channel.CONFLATED)
        val frame1 = byteArrayOf(1, 2, 3)
        val frame2 = byteArrayOf(4, 5, 6)
        val frame3 = byteArrayOf(7, 8, 9)

        assertTrue(channel.trySend(frame1).isSuccess)
        assertTrue(channel.trySend(frame2).isSuccess)
        assertTrue(channel.trySend(frame3).isSuccess)

        val received = channel.tryReceive().getOrNull()
        assertArrayEquals(frame3, received)
        assertTrue(channel.tryReceive().isFailure)
        channel.close()
    }

    @Test
    fun computeScreenCaptureSize_preservesAspectAndEnforcesEvenDimensions() {
        // 1080x2400 portrait phone -> scaled cleanly with even dimensions
        val (w, h) = CallMediaEngine.computeScreenCaptureSize(1080, 2400, 640)
        assertEquals(0, w % 2)
        assertEquals(0, h % 2)
        assertEquals(640, h)
        assertEquals(288, w)

        // Odd source dimensions still yield valid even dimensions >= 2
        val (oddW, oddH) = CallMediaEngine.computeScreenCaptureSize(721, 1281, 640)
        assertEquals(0, oddW % 2)
        assertEquals(0, oddH % 2)
        assertTrue(oddW >= 2 && oddH >= 2)
    }

    @Test
    fun computeScreenCaptureSize_handlesInvalidOrSmallInputsSafely() {
        assertEquals(360 to 640, CallMediaEngine.computeScreenCaptureSize(0, 0, 640))
        assertEquals(360 to 640, CallMediaEngine.computeScreenCaptureSize(720, 1280, 0))
        val (smallW, smallH) = CallMediaEngine.computeScreenCaptureSize(320, 480, 640)
        assertEquals(320, smallW)
        assertEquals(480, smallH)
    }

    @Test
    fun screenShareSpecs_scaleSensiblyAcrossQualityPresets() {
        assertTrue(
            CallMediaEngine.screenShareMaxDimForQuality(com.example.data.prefs.VideoCallQuality.DATA_SAVER) <
                CallMediaEngine.screenShareMaxDimForQuality(com.example.data.prefs.VideoCallQuality.BALANCED)
        )
        assertTrue(
            CallMediaEngine.screenShareMaxDimForQuality(com.example.data.prefs.VideoCallQuality.BALANCED) <
                CallMediaEngine.screenShareMaxDimForQuality(com.example.data.prefs.VideoCallQuality.HIGH)
        )
        assertTrue(
            CallMediaEngine.screenShareJpegQualityForQuality(com.example.data.prefs.VideoCallQuality.HIGH) in 50..90
        )
    }
}
