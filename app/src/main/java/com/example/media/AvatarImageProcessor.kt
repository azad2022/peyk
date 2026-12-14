package com.example.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

const val PROFILE_AVATAR_OUTPUT_SIZE = 800
const val PROFILE_AVATAR_JPEG_QUALITY = 94
const val P2P_AVATAR_WIRE_SIZE = 384
const val P2P_AVATAR_JPEG_QUALITY = 88
const val P2P_AVATAR_MAX_BYTES = 110 * 1024

data class AvatarCropTransform(
    val rotatedWidth: Float,
    val rotatedHeight: Float,
    val scale: Float,
    val maxShiftX: Float,
    val maxShiftY: Float,
    val clampedShiftX: Float,
    val clampedShiftY: Float,
    val panFractionX: Float,
    val panFractionY: Float
)

/**
 * Pure geometry helper shared between live Compose crop preview and off-screen Bitmap export
 * so WYSIWYG framing matches across screen densities and output sizes.
 */
fun computeAvatarCropTransform(
    sourceWidth: Int,
    sourceHeight: Int,
    rotationDegrees: Int,
    viewportSize: Float,
    zoom: Float,
    panFractionX: Float,
    panFractionY: Float
): AvatarCropTransform {
    val normRot = ((rotationDegrees % 360) + 360) % 360
    val swap = normRot == 90 || normRot == 270
    val rotW = (if (swap) sourceHeight else sourceWidth).coerceAtLeast(1).toFloat()
    val rotH = (if (swap) sourceWidth else sourceHeight).coerceAtLeast(1).toFloat()
    val baseSide = min(rotW, rotH)
    val safeZoom = zoom.coerceIn(1f, 5f)
    val scale = if (viewportSize > 0f) (viewportSize / baseSide) * safeZoom else 1f
    val dispW = rotW * scale
    val dispH = rotH * scale
    val maxShiftX = ((dispW - viewportSize) * 0.5f).coerceAtLeast(0f)
    val maxShiftY = ((dispH - viewportSize) * 0.5f).coerceAtLeast(0f)
    val clampedFracX = panFractionX.coerceIn(-1f, 1f)
    val clampedFracY = panFractionY.coerceIn(-1f, 1f)
    return AvatarCropTransform(
        rotatedWidth = rotW,
        rotatedHeight = rotH,
        scale = scale,
        maxShiftX = maxShiftX,
        maxShiftY = maxShiftY,
        clampedShiftX = clampedFracX * maxShiftX,
        clampedShiftY = clampedFracY * maxShiftY,
        panFractionX = clampedFracX,
        panFractionY = clampedFracY
    )
}

/**
 * Computes sample size for decoding while protecting the shorter edge (for square avatars)
 * and keeping the longest edge safely bounded against OOM.
 */
fun computeAvatarDecodeSampleSize(
    width: Int,
    height: Int,
    minShortDim: Int = 1024,
    maxLongDim: Int = 2048
): Int {
    if (width <= 0 || height <= 0) return 1
    var sampleSize = 1
    val shortDim = min(width, height)
    val longDim = max(width, height)
    while ((shortDim / (sampleSize * 2)) >= minShortDim &&
        (longDim / (sampleSize * 2)) >= minShortDim
    ) {
        sampleSize *= 2
    }
    while ((longDim / sampleSize) > maxLongDim * 2) {
        sampleSize *= 2
    }
    return sampleSize.coerceAtLeast(1)
}

/**
 * Decodes a photo for high-resolution avatar editing or saving, preserving EXIF orientation
 * and protecting the short edge from over-aggressive subsampling.
 */
fun decodeBitmapForAvatarCrop(
    file: File,
    minShortDim: Int = 1024,
    maxLongDim: Int = 2048
): Bitmap? {
    if (!file.exists() || file.length() == 0L) return null

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val decoded = runCatching {
            val source = ImageDecoder.createSource(file)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val sample = computeAvatarDecodeSampleSize(w, h, minShortDim, maxLongDim)
                if (sample > 1) {
                    decoder.setTargetSampleSize(sample)
                }
            }
        }.getOrNull()
        if (decoded != null) return decoded
    }

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    runCatching { BitmapFactory.decodeFile(file.absolutePath, bounds) }
    val inSampleSize = computeAvatarDecodeSampleSize(
        width = bounds.outWidth,
        height = bounds.outHeight,
        minShortDim = minShortDim,
        maxLongDim = maxLongDim
    )

    val raw = try {
        val opts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            this.inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeFile(file.absolutePath, opts)
    } catch (_: OutOfMemoryError) {
        runCatching {
            val retryOpts = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize * 2
                this.inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, retryOpts)
        }.getOrNull()
    } ?: return null

    val exifOrientation = runCatching {
        ExifInterface(file.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    val matrix = Matrix()
    when (exifOrientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f)
            matrix.postScale(-1f, 1f)
        }
        else -> return raw
    }

    return try {
        Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
            if (it != raw) raw.recycle()
        }
    } catch (_: Throwable) {
        raw
    }
}

/**
 * Renders an exact high-resolution square bitmap from [source] according to [zoom],
 * normalized pan fractions [panFractionX]/[panFractionY], and [rotationDegrees].
 * Uses 2x intermediate supersampling when shrinking > 2x to avoid aliasing.
 */
fun cropTransformToSquareBitmap(
    source: Bitmap,
    panFractionX: Float = 0f,
    panFractionY: Float = 0f,
    zoom: Float = 1f,
    rotationDegrees: Int = 0,
    outputSize: Int = PROFILE_AVATAR_OUTPUT_SIZE
): Bitmap {
    val normRot = ((rotationDegrees % 360) + 360) % 360
    val preTransform = computeAvatarCropTransform(
        sourceWidth = source.width,
        sourceHeight = source.height,
        rotationDegrees = normRot,
        viewportSize = outputSize.toFloat(),
        zoom = zoom,
        panFractionX = panFractionX,
        panFractionY = panFractionY
    )

    val renderTargetSize = if (preTransform.scale < 0.5f && outputSize <= 1024) {
        outputSize * 2
    } else {
        outputSize
    }

    val renderTransform = computeAvatarCropTransform(
        sourceWidth = source.width,
        sourceHeight = source.height,
        rotationDegrees = normRot,
        viewportSize = renderTargetSize.toFloat(),
        zoom = zoom,
        panFractionX = panFractionX,
        panFractionY = panFractionY
    )

    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    val intermediate = Bitmap.createBitmap(renderTargetSize, renderTargetSize, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(intermediate)
    canvas.drawColor(Color.WHITE)

    val matrix = Matrix().apply {
        postTranslate(-source.width * 0.5f, -source.height * 0.5f)
        if (normRot != 0) postRotate(normRot.toFloat())
        postScale(renderTransform.scale, renderTransform.scale)
        postTranslate(
            renderTargetSize * 0.5f + renderTransform.clampedShiftX,
            renderTargetSize * 0.5f + renderTransform.clampedShiftY
        )
    }
    canvas.drawBitmap(source, matrix, paint)

    if (renderTargetSize == outputSize) {
        return intermediate
    }
    return progressiveDownscaleSquare(intermediate, outputSize, recycleSource = true)
}

/**
 * Downscales a square bitmap in smooth 2x stages until reaching [targetSize],
 * preserving crisp fine details compared to a single large bilinear jump.
 */
fun progressiveDownscaleSquare(
    source: Bitmap,
    targetSize: Int,
    recycleSource: Boolean = false
): Bitmap {
    var current = source
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    while (current.width > targetSize * 2 && current.height > targetSize * 2) {
        val nextW = max(targetSize, (current.width * 0.5f).roundToInt())
        val nextH = max(targetSize, (current.height * 0.5f).roundToInt())
        val step = Bitmap.createBitmap(nextW, nextH, Bitmap.Config.ARGB_8888)
        val c = Canvas(step)
        val m = Matrix().apply {
            setScale(nextW.toFloat() / current.width, nextH.toFloat() / current.height)
        }
        c.drawBitmap(current, m, paint)
        if (current !== source || recycleSource) {
            current.recycle()
        }
        current = step
    }
    if (current.width == targetSize && current.height == targetSize) {
        return current
    }
    val finalBmp = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
    val c = Canvas(finalBmp)
    c.drawColor(Color.WHITE)
    val m = Matrix().apply {
        setScale(targetSize.toFloat() / current.width, targetSize.toFloat() / current.height)
    }
    c.drawBitmap(current, m, paint)
    if (current !== source || recycleSource) {
        current.recycle()
    }
    return finalBmp
}

/**
 * Center-crops [source] into a crisp 1:1 square, progressively scales to [targetSize],
 * and encodes to JPEG without stretching or alpha-black artifacts.
 */
fun centerCropSquareAndEncodeJpeg(
    source: Bitmap,
    targetSize: Int = P2P_AVATAR_WIRE_SIZE,
    initialQuality: Int = P2P_AVATAR_JPEG_QUALITY,
    maxBytes: Int = P2P_AVATAR_MAX_BYTES
): ByteArray? {
    val square = cropTransformToSquareBitmap(
        source = source,
        panFractionX = 0f,
        panFractionY = 0f,
        zoom = 1f,
        rotationDegrees = 0,
        outputSize = targetSize
    )
    var encoded: ByteArray? = null
    try {
        val baos = ByteArrayOutputStream()
        var quality = initialQuality.coerceIn(72, 98)
        while (true) {
            baos.reset()
            if (!square.compress(Bitmap.CompressFormat.JPEG, quality, baos)) {
                encoded = null
                break
            }
            val bytes = baos.toByteArray()
            if (bytes.size <= maxBytes || quality <= 74) {
                encoded = bytes
                break
            }
            quality -= 4
        }
    } finally {
        square.recycle()
    }
    return encoded
}
