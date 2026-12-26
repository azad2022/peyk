package com.example.games.ar

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Result of pure-Kotlin zero-Bitmap analysis over a CameraX YUV luminance plane.
 *
 * NOTE: Honesty guarantee — this analyzer uses lightweight YUV luminance/sharpness
 * and foreground-gradient/upper-body heuristic clustering (NOT a neural pose model like MediaPipe).
 * Exact player identification uses offline ZXing QR chest markers (`PEYK_AR:v1:<peerId>`).
 */
data class PeykARFrameAnalysisResult(
    val luminance: Float,
    val sharpnessScore: Float,
    val isLowLight: Boolean,
    val isBlurry: Boolean,
    val candidates: List<PeykARTargetBox>,
    val multipleTargetsDetected: Boolean
)

object PeykARFrameAnalyzer {
    const val LOW_LIGHT_THRESHOLD = 42f
    const val BLUR_THRESHOLD = 16f
    private const val GRID_COLS = 16
    private const val GRID_ROWS = 12

    fun analyzeLuminancePlane(
        yBytes: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int = 1,
        strideStep: Int = 4,
        rotationDegrees: Int = 0,
        mirrorX: Boolean = false,
        detectBodyClusters: Boolean = true
    ): PeykARFrameAnalysisResult {
        if (width < 16 || height < 16 || rowStride < width || pixelStride <= 0 || yBytes.isEmpty()) {
            return PeykARFrameAnalysisResult(
                luminance = 0f,
                sharpnessScore = 0f,
                isLowLight = true,
                isBlurry = true,
                candidates = emptyList(),
                multipleTargetsDetected = false
            )
        }

        val step = strideStep.coerceIn(2, 10)
        var lumSum = 0L
        var lumCount = 0
        var gradSum = 0L
        var gradCount = 0

        val cellEnergy = FloatArray(GRID_COLS * GRID_ROWS)
        val cellLumSum = FloatArray(GRID_COLS * GRID_ROWS)
        val cellCount = IntArray(GRID_COLS * GRID_ROWS)

        val maxRow = height - step
        val maxCol = width - step

        var y = 0
        while (y < maxRow) {
            val rowOff = y * rowStride
            val nextRowOff = (y + step) * rowStride
            val gridR = ((y * GRID_ROWS) / height).coerceIn(0, GRID_ROWS - 1)
            var x = 0
            while (x < maxCol) {
                val idx = rowOff + x * pixelStride
                val rightIdx = rowOff + (x + step) * pixelStride
                val downIdx = nextRowOff + x * pixelStride
                if (idx >= yBytes.size || rightIdx >= yBytes.size || downIdx >= yBytes.size) {
                    x += step
                    continue
                }
                val l0 = yBytes[idx].toInt() and 0xFF
                val lr = yBytes[rightIdx].toInt() and 0xFF
                val ld = yBytes[downIdx].toInt() and 0xFF
                val grad = abs(l0 - lr) + abs(l0 - ld)

                lumSum += l0
                lumCount++
                gradSum += grad
                gradCount++

                val gridC = ((x * GRID_COLS) / width).coerceIn(0, GRID_COLS - 1)
                val cellIdx = gridR * GRID_COLS + gridC
                cellEnergy[cellIdx] += grad.toFloat()
                cellLumSum[cellIdx] += l0.toFloat()
                cellCount[cellIdx]++

                x += step
            }
            y += step
        }

        if (lumCount == 0) {
            return PeykARFrameAnalysisResult(
                luminance = 0f,
                sharpnessScore = 0f,
                isLowLight = true,
                isBlurry = true,
                candidates = emptyList(),
                multipleTargetsDetected = false
            )
        }

        val meanLum = lumSum.toFloat() / lumCount.toFloat()
        val meanGrad = if (gradCount > 0) gradSum.toFloat() / gradCount.toFloat() else 0f
        val isLowLight = meanLum < LOW_LIGHT_THRESHOLD
        val isBlurry = !isLowLight && meanGrad < BLUR_THRESHOLD

        if (!detectBodyClusters || isLowLight) {
            return PeykARFrameAnalysisResult(
                luminance = meanLum,
                sharpnessScore = meanGrad,
                isLowLight = isLowLight,
                isBlurry = isBlurry,
                candidates = emptyList(),
                multipleTargetsDetected = false
            )
        }

        var globalCellMean = 0f
        var nonEmptyCells = 0
        for (i in cellEnergy.indices) {
            if (cellCount[i] > 0) {
                cellEnergy[i] /= cellCount[i].toFloat()
                cellLumSum[i] /= cellCount[i].toFloat()
                globalCellMean += cellEnergy[i]
                nonEmptyCells++
            }
        }
        if (nonEmptyCells > 0) globalCellMean /= nonEmptyCells.toFloat()

        // Account for landscape camera sensors rotated 90/270 deg in portrait phones so
        // silhouette columns always align with the upright screen horizontal axis.
        val normRot = ((rotationDegrees % 360) + 360) % 360
        val rotatedQuarterTurn = normRot == 90 || normRot == 270
        val horizBins = if (rotatedQuarterTurn) GRID_ROWS else GRID_COLS
        val vertBins = if (rotatedQuarterTurn) GRID_COLS else GRID_ROWS

        val binScores = FloatArray(horizBins)
        val binMinVert = IntArray(horizBins) { vertBins }
        val binMaxVert = IntArray(horizBins) { -1 }

        val activeThreshold = max(14f, globalCellMean * 1.32f)
        for (r in 0 until GRID_ROWS) {
            for (c in 0 until GRID_COLS) {
                val hIdx = if (rotatedQuarterTurn) r else c
                val vIdx = if (rotatedQuarterTurn) c else r
                // Trim very top/bottom edge bands of the upright view to ignore ceiling/floor noise
                if (vIdx == 0 || vIdx == vertBins - 1) continue
                val i = r * GRID_COLS + c
                val contrast = abs(cellLumSum[i] - meanLum) * 0.25f
                val salience = cellEnergy[i] + contrast
                if (salience >= activeThreshold) {
                    binScores[hIdx] += salience
                    if (vIdx < binMinVert[hIdx]) binMinVert[hIdx] = vIdx
                    if (vIdx > binMaxVert[hIdx]) binMaxVert[hIdx] = vIdx
                }
            }
        }

        // Group contiguous salient upright horizontal slices into distinct person-like silhouettes
        val clusters = mutableListOf<PeykARTargetBox>()
        val binActiveFloor = activeThreshold * 2.2f
        val minSpanH = 2
        val maxSpanH = (horizBins * 0.72f).toInt().coerceAtLeast(minSpanH + 1)
        var hIdx = 0
        while (hIdx < horizBins) {
            if (binScores[hIdx] >= binActiveFloor) {
                val startH = hIdx
                var peakEnergy = binScores[hIdx]
                var minV = binMinVert[hIdx]
                var maxV = binMaxVert[hIdx]
                while (hIdx + 1 < horizBins && binScores[hIdx + 1] >= binActiveFloor) {
                    hIdx++
                    peakEnergy = max(peakEnergy, binScores[hIdx])
                    minV = min(minV, binMinVert[hIdx])
                    maxV = max(maxV, binMaxVert[hIdx])
                }
                val endH = hIdx
                val spanH = (endH - startH) + 1
                val spanV = (maxV - minV) + 1
                if (spanH in minSpanH..maxSpanH && spanV >= 3) {
                    val left: Float
                    val right: Float
                    val top: Float
                    val bottom: Float
                    if (rotatedQuarterTurn) {
                        // In sensor space: rows = upright X axis, cols = upright Y axis
                        top = startH.toFloat() / GRID_ROWS.toFloat()
                        bottom = (endH + 1).toFloat() / GRID_ROWS.toFloat()
                        left = minV.toFloat() / GRID_COLS.toFloat()
                        right = (maxV + 1).toFloat() / GRID_COLS.toFloat()
                    } else {
                        left = startH.toFloat() / GRID_COLS.toFloat()
                        right = (endH + 1).toFloat() / GRID_COLS.toFloat()
                        top = minV.toFloat() / GRID_ROWS.toFloat()
                        bottom = (maxV + 1).toFloat() / GRID_ROWS.toFloat()
                    }
                    val mapped = PeykARCoordinateMapper.mapNormalizedBox(
                        left = left,
                        top = top,
                        right = right,
                        bottom = bottom,
                        rotationDegrees = rotationDegrees,
                        mirrorX = mirrorX
                    )
                    // Center-weighted modest confidence (capped honestly at 0.78 for heuristic mode)
                    val centerBonus = (1f - abs(mapped.centerX - 0.5f) * 1.4f).coerceIn(0f, 0.16f)
                    val energyBonus = (peakEnergy / (binActiveFloor * 3f)).coerceIn(0f, 0.25f)
                    val rawConf = (0.38f + centerBonus + energyBonus).coerceIn(0.35f, 0.78f)
                    clusters.add(
                        mapped.copy(
                            id = "body_${clusters.size + 1}",
                            confidence = rawConf,
                            source = PeykARTrackingMode.BODY_HEURISTIC.wireName
                        )
                    )
                }
            }
            hIdx++
        }

        val sorted = clusters.sortedByDescending {
            it.confidence - abs(it.centerX - 0.5f) * 0.25f
        }.take(4)

        return PeykARFrameAnalysisResult(
            luminance = meanLum,
            sharpnessScore = meanGrad,
            isLowLight = isLowLight,
            isBlurry = isBlurry,
            candidates = sorted,
            multipleTargetsDetected = sorted.size >= 2
        )
    }
}
