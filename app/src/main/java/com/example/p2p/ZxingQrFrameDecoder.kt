package com.example.p2p

import android.graphics.Rect
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Pure-ZXing luminance extraction and QR decoding utilities for CameraX YUV_420_888 frames.
 *
 * Handles:
 * - Direct and non-array ByteBuffers (reads safely via duplicate() + bulk/indexed gets)
 * - Arbitrary rowStride and pixelStride on the Y plane
 * - cropRect clipping
 * - rotationDegrees (0, 90, 180, 270)
 * - HybridBinarizer + GlobalHistogramBinarizer + inverted-luminance fallback for dark-mode QR screens
 * - Reusable buffers on a single background analyzer thread to avoid per-frame GC churn
 */
internal object ZxingQrFrameDecoder {

    private val qrHints: Map<DecodeHintType, Any> = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.CHARACTER_SET to "UTF-8",
        DecodeHintType.TRY_HARDER to true
    )

    internal fun extractCroppedYPlane(
        buffer: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
        cropLeft: Int = 0,
        cropTop: Int = 0,
        cropRight: Int = width,
        cropBottom: Int = height,
        reusableRow: ByteArray? = null,
        reusableOut: ByteArray? = null
    ): Triple<ByteArray, Int, Int>? {
        if (width <= 0 || height <= 0 || rowStride <= 0 || pixelStride <= 0) return null

        val left = cropLeft.coerceIn(0, width)
        val top = cropTop.coerceIn(0, height)
        val right = cropRight.coerceIn(left, width)
        val bottom = cropBottom.coerceIn(top, height)
        val outWidth = right - left
        val outHeight = bottom - top
        if (outWidth <= 0 || outHeight <= 0) return null

        val totalSize = outWidth * outHeight
        val out = if (reusableOut != null && reusableOut.size == totalSize) {
            reusableOut
        } else {
            ByteArray(totalSize)
        }

        val src = buffer.duplicate()
        val limit = src.limit()
        if (pixelStride == 1) {
            for (y in 0 until outHeight) {
                val srcOffset = (top + y) * rowStride + left
                if (srcOffset < 0 || srcOffset + outWidth > limit) {
                    val safeLen = (limit - srcOffset).coerceIn(0, outWidth)
                    if (safeLen > 0) {
                        src.position(srcOffset)
                        src.get(out, y * outWidth, safeLen)
                    }
                    break
                }
                src.position(srcOffset)
                src.get(out, y * outWidth, outWidth)
            }
        } else {
            val rowLen = (outWidth - 1) * pixelStride + 1
            val rowBuf = if (reusableRow != null && reusableRow.size >= rowLen) {
                reusableRow
            } else {
                ByteArray(rowLen)
            }
            for (y in 0 until outHeight) {
                val srcOffset = (top + y) * rowStride + left * pixelStride
                if (srcOffset < 0 || srcOffset >= limit) break
                val available = (limit - srcOffset).coerceAtMost(rowLen)
                src.position(srcOffset)
                src.get(rowBuf, 0, available)
                val dstRow = y * outWidth
                for (x in 0 until outWidth) {
                    val idx = x * pixelStride
                    out[dstRow + x] = if (idx < available) rowBuf[idx] else 0
                }
            }
        }

        return Triple(out, outWidth, outHeight)
    }

    internal fun rotateLuminance(
        data: ByteArray,
        width: Int,
        height: Int,
        rotationDegrees: Int,
        reusableOut: ByteArray? = null
    ): Triple<ByteArray, Int, Int> {
        val norm = ((rotationDegrees % 360) + 360) % 360
        if (norm == 0) return Triple(data, width, height)

        val out = if (reusableOut != null && reusableOut.size == width * height) {
            reusableOut
        } else {
            ByteArray(width * height)
        }

        when (norm) {
            90 -> {
                for (y in 0 until height) {
                    val srcRow = y * width
                    val dstX = height - 1 - y
                    for (x in 0 until width) {
                        out[x * height + dstX] = data[srcRow + x]
                    }
                }
                return Triple(out, height, width)
            }

            180 -> {
                val last = width * height - 1
                for (i in 0..last) {
                    out[last - i] = data[i]
                }
                return Triple(out, width, height)
            }

            270 -> {
                for (y in 0 until height) {
                    val srcRow = y * width
                    for (x in 0 until width) {
                        val dstY = width - 1 - x
                        out[dstY * height + y] = data[srcRow + x]
                    }
                }
                return Triple(out, height, width)
            }

            else -> return Triple(data, width, height)
        }
    }

    internal fun decodeLuminance(
        luminance: ByteArray,
        width: Int,
        height: Int,
        reader: QRCodeReader = QRCodeReader(),
        tryInverted: Boolean = false
    ): String? {
        if (width < 24 || height < 24 || luminance.size < width * height) return null

        val fullSource = PlanarYUVLuminanceSource(
            luminance,
            width,
            height,
            0,
            0,
            width,
            height,
            false
        )

        // Focus first on the central square (matches viewfinder area and cuts decode latency).
        val minDim = minOf(width, height)
        val centerSide = (minDim * 0.80f).toInt().coerceAtLeast(minOf(minDim, 160))
        val cx = (width - centerSide) / 2
        val cy = (height - centerSide) / 2
        val centerSource = runCatching {
            fullSource.crop(cx, cy, centerSide, centerSide)
        }.getOrNull()

        if (centerSource != null) {
            tryDecodeSource(centerSource, reader, tryInverted)?.let { return it }
        }

        // Fall back to the full frame so off-center QR codes still scan cleanly.
        return tryDecodeSource(fullSource, reader, tryInverted)
    }

    private fun tryDecodeSource(
        source: LuminanceSource,
        reader: QRCodeReader,
        tryInverted: Boolean
    ): String? {
        decodeWithBinarizer(BinaryBitmap(HybridBinarizer(source)), reader)?.let { return it }
        decodeWithBinarizer(BinaryBitmap(GlobalHistogramBinarizer(source)), reader)?.let { return it }
        if (tryInverted) {
            val inverted = source.invert()
            decodeWithBinarizer(BinaryBitmap(HybridBinarizer(inverted)), reader)?.let { return it }
            decodeWithBinarizer(BinaryBitmap(GlobalHistogramBinarizer(inverted)), reader)?.let { return it }
        }
        return null
    }

    private fun decodeWithBinarizer(bitmap: BinaryBitmap, reader: QRCodeReader): String? {
        return try {
            reader.decode(bitmap, qrHints)?.text?.takeIf { it.isNotBlank() }
        } catch (_: ReaderException) {
            null
        } finally {
            reader.reset()
        }
    }
}

/**
 * Throttled single-threaded CameraX [ImageAnalysis.Analyzer] powered by ZXing.
 * Always closes [ImageProxy] in a finally block and avoids allocating per-frame arrays.
 */
internal class ZxingQrImageAnalyzer(
    private val minFrameIntervalMs: Long = 140L,
    private val isPaused: () -> Boolean,
    private val onQrDecoded: (String) -> Unit
) : ImageAnalysis.Analyzer {

    private val reader = QRCodeReader()
    private val lastAnalyzedMs = AtomicLong(0L)
    private val isStopped = AtomicBoolean(false)
    private var frameCounter = 0
    private var reusableY: ByteArray? = null
    private var reusableRow: ByteArray? = null
    private var reusableRotated: ByteArray? = null

    fun stop() {
        isStopped.set(true)
    }

    override fun analyze(imageProxy: ImageProxy) {
        try {
            if (isStopped.get() || isPaused()) return

            val nowMs = System.currentTimeMillis()
            val prevMs = lastAnalyzedMs.get()
            if (nowMs - prevMs < minFrameIntervalMs) return
            if (!lastAnalyzedMs.compareAndSet(prevMs, nowMs)) return

            val yPlane = imageProxy.planes.firstOrNull() ?: return
            val crop: Rect = imageProxy.cropRect
            val extracted = ZxingQrFrameDecoder.extractCroppedYPlane(
                buffer = yPlane.buffer,
                width = imageProxy.width,
                height = imageProxy.height,
                rowStride = yPlane.rowStride,
                pixelStride = yPlane.pixelStride,
                cropLeft = crop.left,
                cropTop = crop.top,
                cropRight = crop.right,
                cropBottom = crop.bottom,
                reusableRow = reusableRow,
                reusableOut = reusableY
            ) ?: return

            reusableY = extracted.first
            val rowNeeded = ((extracted.second - 1) * yPlane.pixelStride + 1).coerceAtLeast(1)
            if (yPlane.pixelStride > 1 && (reusableRow == null || reusableRow!!.size < rowNeeded)) {
                reusableRow = ByteArray(rowNeeded)
            }

            val rotated = ZxingQrFrameDecoder.rotateLuminance(
                data = extracted.first,
                width = extracted.second,
                height = extracted.third,
                rotationDegrees = imageProxy.imageInfo.rotationDegrees,
                reusableOut = reusableRotated
            )
            if (rotated.first !== extracted.first) {
                reusableRotated = rotated.first
            }

            frameCounter += 1
            val tryInverted = (frameCounter % 3) == 0
            val decoded = ZxingQrFrameDecoder.decodeLuminance(
                luminance = rotated.first,
                width = rotated.second,
                height = rotated.third,
                reader = reader,
                tryInverted = tryInverted
            )
            if (!decoded.isNullOrBlank() && !isStopped.get() && !isPaused()) {
                onQrDecoded(decoded)
            }
        } catch (_: Throwable) {
            // Never allow malformed camera frames to crash the analysis executor.
        } finally {
            imageProxy.close()
        }
    }
}
