package com.example

import com.example.games.BUILT_IN_LASERTAG_AR_ID
import com.example.games.PeykGameArchiveSecurity
import com.example.games.PeykGameManifest
import java.io.File
import com.example.games.ar.PeykARCoordinateMapper
import com.example.games.ar.PeykARFrameAnalyzer
import com.example.games.ar.PeykARJsonCodec
import com.example.games.ar.PeykARMarkerCodec
import com.example.games.ar.PeykARTargetBox
import com.example.games.ar.PeykARTrackingMode
import com.example.games.ar.PeykARTrackingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PeykARRuntimeTest {

    @Test
    fun markerCodec_roundTripsAndRejectsInvalidPayloads() {
        val payload = PeykARMarkerCodec.buildPayload("peer-abc_123")
        assertTrue(payload.startsWith(PeykARMarkerCodec.PREFIX))
        assertEquals("peer-abc_123", PeykARMarkerCodec.parsePeerId(payload))
        assertNull(PeykARMarkerCodec.parsePeerId("https://evil.example/qr"))
        assertNull(PeykARMarkerCodec.parsePeerId(""))
        assertNull(PeykARMarkerCodec.parsePeerId(null))
        assertEquals("safe_id", PeykARMarkerCodec.parsePeerId(PeykARMarkerCodec.buildPayload("safe id")))
    }

    @Test
    fun coordinateMapper_handlesAllRotationsAndMirroring() {
        val p0 = PeykARCoordinateMapper.mapNormalizedPoint(0.2f, 0.3f, 0, mirrorX = false)
        assertEquals(0.2f, p0.first, 0.001f)
        assertEquals(0.3f, p0.second, 0.001f)

        val p90 = PeykARCoordinateMapper.mapNormalizedPoint(0.2f, 0.3f, 90, mirrorX = false)
        assertEquals(0.7f, p90.first, 0.001f)
        assertEquals(0.2f, p90.second, 0.001f)

        val p180 = PeykARCoordinateMapper.mapNormalizedPoint(0.2f, 0.3f, 180, mirrorX = false)
        assertEquals(0.8f, p180.first, 0.001f)
        assertEquals(0.7f, p180.second, 0.001f)

        val p270 = PeykARCoordinateMapper.mapNormalizedPoint(0.2f, 0.3f, 270, mirrorX = false)
        assertEquals(0.3f, p270.first, 0.001f)
        assertEquals(0.8f, p270.second, 0.001f)

        val mirrored = PeykARCoordinateMapper.mapNormalizedPoint(0.2f, 0.3f, 0, mirrorX = true)
        assertEquals(0.8f, mirrored.first, 0.001f)
    }

    @Test
    fun targetBox_excludesHeadAndDetectsTorsoAndCoreHits() {
        val box = PeykARTargetBox(
            left = 0.30f,
            top = 0.20f,
            right = 0.70f,
            bottom = 0.80f,
            centerX = 0.50f,
            centerY = 0.50f,
            torsoX = 0.50f,
            torsoY = 0.45f,
            confidence = 0.85f
        )
        // Upper head region (y = 0.21) must NOT register as torso hit
        assertFalse(box.containsTorsoHit(0.50f, 0.21f, tolerance = 0.02f))
        // Chest region hits cleanly
        assertTrue(box.containsTorsoHit(0.50f, 0.45f))
        assertTrue(box.isPreciseCoreHit(0.51f, 0.46f))
        // Far away misses
        assertFalse(box.containsTorsoHit(0.05f, 0.50f))
        assertFalse(box.isPreciseCoreHit(0.32f, 0.45f))
    }

    @Test
    fun frameAnalyzer_flagsLowLightAndCorruptBuffersSafely() {
        val emptyRes = PeykARFrameAnalyzer.analyzeLuminancePlane(
            yBytes = ByteArray(0),
            width = 160,
            height = 120,
            rowStride = 160,
            pixelStride = 1
        )
        assertTrue(emptyRes.candidates.isEmpty())

        val darkFrame = ByteArray(160 * 120) { 18.toByte() }
        val darkRes = PeykARFrameAnalyzer.analyzeLuminancePlane(
            yBytes = darkFrame,
            width = 160,
            height = 120,
            rowStride = 160,
            pixelStride = 1,
            strideStep = 2
        )
        assertTrue(darkRes.isLowLight)
        assertTrue(darkRes.luminance < 30f)
        assertTrue(darkRes.candidates.isEmpty())
    }

    @Test
    fun jsonCodec_roundTripsTrackingState() {
        val state = PeykARTrackingState(
            timestamp = 123456L,
            cameraActive = true,
            trackingMode = PeykARTrackingMode.MARKER,
            targetDetected = true,
            targetId = "peer_42",
            confidence = 0.96f,
            statusReason = "نشانگر حریف قفل شد"
        )
        val encoded = PeykARJsonCodec.encodeState(state)
        assertTrue(encoded.contains("peer_42"))
        assertTrue(encoded.contains("marker"))
        val opts = PeykARJsonCodec.decodeOptions("{\"enableMarkerTracking\":true,\"expectedOpponentPeerId\":\"peer_42\"}")
        assertTrue(opts.enableMarkerTracking)
        assertEquals("peer_42", opts.expectedOpponentPeerId)
        assertNotNull(PeykARJsonCodec.decodeOptions("invalid-json"))
    }

    @Test
    fun laserTagBuiltInId_isReservedAgainstSpoofing() {
        val manifest = PeykGameManifest(
            gameId = BUILT_IN_LASERTAG_AR_ID,
            title = "Fake Spoof",
            version = "1.0.0",
            entryPoint = "index.html"
        )
        val err = PeykGameArchiveSecurity.validateManifest(manifest, File("."), null)
        assertNotNull(err)
        assertTrue(err!!.contains(BUILT_IN_LASERTAG_AR_ID))
    }

    @Test
    fun frameAnalyzer_detectsUprightSilhouetteOnRotatedLandscapeSensor() {
        val w = 320
        val h = 240
        // Bright neutral background (lum=130)
        val buf = ByteArray(w * h) { 130.toByte() }
        // Paint a high-contrast portrait person stripe in sensor space rotated 90° CW:
        // In 90° CW, sensor (x, y) -> upright (1 - y/h, x/w).
        // Put person upright near X ≈ 0.25..0.42 (sensor y ≈ 140..180) and Y ≈ 0.25..0.78 (sensor x ≈ 80..250)
        for (y in 135..185) {
            for (x in 78..250) {
                val pattern = if (((x + y) / 4) % 2 == 0) 24 else 235
                buf[y * w + x] = pattern.toByte()
            }
        }
        val res = PeykARFrameAnalyzer.analyzeLuminancePlane(
            yBytes = buf,
            width = w,
            height = h,
            rowStride = w,
            pixelStride = 1,
            strideStep = 4,
            rotationDegrees = 90,
            mirrorX = false,
            detectBodyClusters = true
        )
        assertFalse(res.isLowLight)
        assertTrue("Expected rotated portrait silhouette to be detected", res.candidates.isNotEmpty())
        val box = res.candidates.first()
        // Upright X center must match 1 - ((135+185)/2 / 240) ≈ 0.333
        assertEquals(0.33f, box.centerX, 0.14f)
        // Upright Y must span middle torso region
        assertTrue(box.top in 0.10f..0.45f)
        assertTrue(box.bottom in 0.55f..0.95f)

        // Invalid pixelStride must return empty safely without crashing
        val invalid = PeykARFrameAnalyzer.analyzeLuminancePlane(
            yBytes = buf,
            width = w,
            height = h,
            rowStride = w,
            pixelStride = 0
        )
        assertTrue(invalid.candidates.isEmpty())
    }
}
