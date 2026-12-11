package com.example.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import com.example.games.NeonCity3DEngine
import com.example.games.NeonRingKind
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

private val AsphaltColor = Color(0xFF0F1626)
private val AsphaltFarColor = Color(0xFF161F36)
private val SidewalkColor = Color(0xFF283247)
private val CurbColor = Color(0xFF475569)
private val LaneYellow = Color(0xFFFACC15)
private val WarmWindowGold = Color(0xFFFFE4A0)
private val CoolWindowCyan = Color(0xFF9BE7FF)
private val ShopAwningWarm = Color(0xFFFFB74D)
private val LampGlowWarm = Color(0xFFFFE082)

private val CarBodyColors = arrayOf(
    Color(0xFF38BDF8), // Electric Blue Sedan
    Color(0xFFF43F5E), // Crimson Sport
    Color(0xFFE2E8F0), // Silver Coupe
    Color(0xFFFACC15), // City Taxi Yellow
    Color(0xFF10B981)  // Emerald Cruiser
)

private val PedCoatColors = arrayOf(
    Color(0xFFFB7185),
    Color(0xFF60A5FA),
    Color(0xFFFBBF24),
    Color(0xFF34D399),
    Color(0xFFE2E8F0),
    Color(0xFFC084FC)
)

internal fun DrawScope.drawLivingBoulevardAndSidewalks(
    scratch: NeonCityScratchBuffer,
    th: NeonCityThemeSpec,
    matchSeed: Int,
    timeSec: Float
) {
    val cell = NeonCity3DEngine.CELL_SIZE
    val baseGX = floor(scratch.camX / cell).toInt()
    val baseGZ = floor(scratch.camZ / cell).toInt()

    // Subtle city block ground grid behind buildings
    for (gz in (baseGZ + 1)..(baseGZ + 16)) {
        val z = gz * cell
        val distAlpha = (1f - (z - scratch.camZ) / MAX_DRAW_DIST).coerceIn(0.05f, 0.45f)
        if (scratch.project((baseGX - 8) * cell, 0f, z)) {
            val lx = scratch.outX; val ly = scratch.outY
            if (scratch.project((baseGX + 8) * cell, 0f, z)) {
                drawLine(th.gridColor.copy(alpha = distAlpha), Offset(lx, ly), Offset(scratch.outX, scratch.outY), strokeWidth = 1.1f)
            }
        }
    }
    for (gx in (baseGX - 7)..(baseGX + 7)) {
        val x = gx * cell
        if (scratch.project(x, 0f, scratch.camZ + 18f)) {
            val nx = scratch.outX; val ny = scratch.outY
            if (scratch.project(x, 0f, scratch.camZ + MAX_DRAW_DIST)) {
                drawLine(th.gridColor.copy(alpha = 0.24f), Offset(nx, ny), Offset(scratch.outX, scratch.outY), strokeWidth = 1.0f)
            }
        }
    }

    // 4-Lane Asphalt Boulevard + Raised Sidewalks + Crosswalks + Tall Streetlamps
    val roadW = NeonCity3DEngine.STREET_HALF_WIDTH
    val walkW = NeonCity3DEngine.SIDEWALK_OUTER
    val stepLen = 34f
    val startStep = floor(scratch.camZ / stepLen).toInt() + 1
    val endStep = startStep + 18

    var hasPrev = false
    var pRdLx = 0f; var pRdLy = 0f; var pRdRx = 0f; var pRdRy = 0f
    var pWkLx = 0f; var pWkLy = 0f; var pWkRx = 0f; var pWkRy = 0f
    var pCx = 0f; var pCy = 0f

    for (st in endStep downTo startStep) {
        val z = st * stepLen
        val cx = NeonCity3DEngine.corridorCenterX(z, matchSeed)
        val fogT = ((z - scratch.camZ) / MAX_DRAW_DIST).coerceIn(0f, 1f)
        val alpha = (1f - fogT).coerceIn(0.08f, 0.96f)

        if (!scratch.project(cx - walkW, 0.2f, z)) { hasPrev = false; continue }
        val wkLx = scratch.outX; val wkLy = scratch.outY
        if (!scratch.project(cx + walkW, 0.2f, z)) { hasPrev = false; continue }
        val wkRx = scratch.outX; val wkRy = scratch.outY
        if (!scratch.project(cx - roadW, 0.0f, z)) { hasPrev = false; continue }
        val rdLx = scratch.outX; val rdLy = scratch.outY
        if (!scratch.project(cx + roadW, 0.0f, z)) { hasPrev = false; continue }
        val rdRx = scratch.outX; val rdRy = scratch.outY
        if (!scratch.project(cx, 0.05f, z)) { hasPrev = false; continue }
        val midX = scratch.outX; val midY = scratch.outY

        if (hasPrev) {
            val roadCol = lerp(AsphaltColor, th.fogColor, fogT * 0.72f)
            val walkCol = lerp(SidewalkColor, th.fogColor, fogT * 0.78f)
            // Left & right raised concrete sidewalks
            drawQuad(scratch.path, wkLx, wkLy, rdLx, rdLy, pRdLx, pRdLy, pWkLx, pWkLy, walkCol)
            drawQuad(scratch.path, rdRx, rdRy, wkRx, wkRy, pWkRx, pWkRy, pRdRx, pRdRy, walkCol)
            // Central 4-lane asphalt boulevard
            drawQuad(scratch.path, rdLx, rdLy, rdRx, rdRy, pRdRx, pRdRy, pRdLx, pRdLy, roadCol)

            // Curb edge highlights
            drawLine(CurbColor.copy(alpha = alpha * 0.78f), Offset(rdLx, rdLy), Offset(pRdLx, pRdLy), strokeWidth = 2.0f)
            drawLine(CurbColor.copy(alpha = alpha * 0.78f), Offset(rdRx, rdRy), Offset(pRdRx, pRdRy), strokeWidth = 2.0f)

            // Double yellow median line & white dashed lane markings
            if (st % 2 == 0) {
                drawLine(LaneYellow.copy(alpha = alpha * 0.75f), Offset(midX, midY), Offset(pCx, pCy), strokeWidth = 2.1f)
                val lx1 = rdLx + (midX - rdLx) * 0.5f; val ly1 = rdLy + (midY - rdLy) * 0.5f
                val plx1 = pRdLx + (pCx - pRdLx) * 0.5f; val ply1 = pRdLy + (pCy - pRdLy) * 0.5f
                drawLine(Color.White.copy(alpha = alpha * 0.42f), Offset(lx1, ly1), Offset(plx1, ply1), strokeWidth = 1.4f)

                val rx1 = midX + (rdRx - midX) * 0.5f; val ry1 = midY + (rdRy - midY) * 0.5f
                val prx1 = pCx + (pRdRx - pCx) * 0.5f; val pry1 = pCy + (pRdRy - pCy) * 0.5f
                drawLine(Color.White.copy(alpha = alpha * 0.42f), Offset(rx1, ry1), Offset(prx1, pry1), strokeWidth = 1.4f)
            }

            // Pedestrian Zebra Crosswalks every 6 segments
            if (st % 6 == 0) {
                val cwAlpha = alpha * 0.60f
                for (stripe in -3..3) {
                    val f0 = (stripe + 3.5f) / 7f
                    val sx = rdLx + (rdRx - rdLx) * f0
                    val sy = rdLy + (rdRy - rdLy) * f0
                    val psx = pRdLx + (pRdRx - pRdLx) * f0
                    val psy = pRdLy + (pRdRy - pRdLy) * f0
                    drawLine(Color.White.copy(alpha = cwAlpha), Offset(sx, sy), Offset(psx, psy), strokeWidth = 2.2f)
                }
            }

            // Tall Curved Streetlamps on both sidewalks every 2 segments
            if (st % 2 == 0 && fogT < 0.85f) {
                drawStreetLampPair(scratch, cx, z, roadW + 1.5f, alpha, timeSec)
            }
        }

        pRdLx = rdLx; pRdLy = rdLy; pRdRx = rdRx; pRdRy = rdRy
        pWkLx = wkLx; pWkLy = wkLy; pWkRx = wkRx; pWkRy = wkRy
        pCx = midX; pCy = midY
        hasPrev = true
    }
}

private fun DrawScope.drawStreetLampPair(
    scratch: NeonCityScratchBuffer,
    roadCenterX: Float,
    z: Float,
    offsetFromCenter: Float,
    alpha: Float,
    timeSec: Float
) {
    val poleH = 12.5f
    val shimmer = 0.88f + 0.12f * sin(timeSec * 3.2f + z * 0.05f)
    for (side in -1..1 step 2) {
        val px = roadCenterX + side * offsetFromCenter
        val armX = roadCenterX + side * (offsetFromCenter - 2.6f)
        if (!scratch.project(px, 0.2f, z)) continue
        val bx = scratch.outX; val by = scratch.outY
        if (!scratch.project(px, poleH, z)) continue
        val tx = scratch.outX; val ty = scratch.outY
        if (!scratch.project(armX, poleH - 0.5f, z)) continue
        val hx = scratch.outX; val hy = scratch.outY
        val s = scratch.outScale

        drawLine(Color(0xFF64748B).copy(alpha = alpha * 0.85f), Offset(bx, by), Offset(tx, ty), strokeWidth = (s * 0.55f).coerceIn(1.2f, 3.2f))
        drawLine(Color(0xFF94A3B8).copy(alpha = alpha * 0.85f), Offset(tx, ty), Offset(hx, hy), strokeWidth = (s * 0.45f).coerceIn(1.0f, 2.6f))
        val bulbR = (s * 1.45f).coerceIn(1.8f, 6.2f)
        drawCircle(LampGlowWarm.copy(alpha = alpha * 0.26f * shimmer), radius = bulbR * 2.5f, center = Offset(hx, hy))
        drawCircle(Color.White.copy(alpha = alpha * 0.92f), radius = bulbR * 0.72f, center = Offset(hx, hy))
    }
}

internal fun DrawScope.drawRealisticArchitecturalBuilding(
    scratch: NeonCityScratchBuffer,
    slot: NeonDrawableSlot,
    th: NeonCityThemeSpec,
    timeSec: Float
) {
    val x = slot.x; val z = slot.z; val hw = slot.halfW; val bh = slot.height
    val fogT = ((slot.dist - 120f) / (MAX_DRAW_DIST - 120f)).coerceIn(0f, 1f)
    val fadeAlpha = (1f - slot.dist / MAX_DRAW_DIST).coerceIn(0.10f, 0.96f)

    // Style 0 splits into lower podium tower (68% height) + setback upper tier (full bh, narrower width)
    val isSetback = slot.archStyle == 0 && bh > 75f
    val mainH = if (isSetback) bh * 0.68f else bh

    if (!scratch.project(x - hw, 0f, z - hw)) return
    val blX = scratch.outX; val blY = scratch.outY
    if (!scratch.project(x + hw, 0f, z - hw)) return
    val brX = scratch.outX; val brY = scratch.outY
    if (!scratch.project(x - hw, mainH, z - hw)) return
    val tlX = scratch.outX; val tlY = scratch.outY; val tlS = scratch.outScale
    if (!scratch.project(x + hw, mainH, z - hw)) return
    val trX = scratch.outX; val trY = scratch.outY

    val edgeCol = when (slot.accentRole) {
        0 -> th.accent1
        1 -> th.accent2
        2 -> th.accent3
        else -> th.accent4
    }
    val frontCol = lerp(th.bldgFront, th.fogColor, fogT)
    val sideCol = lerp(th.bldgSide, th.fogColor, fogT)
    val roofCol = lerp(th.bldgRoof, th.fogColor, fogT)

    // Side Face
    var sideVisible = 0 // -1 left, +1 right
    var sbBotX = 0f; var sbBotY = 0f; var sbTopX = 0f; var sbTopY = 0f
    if (scratch.camX < x - hw) {
        if (scratch.project(x - hw, 0f, z + hw)) {
            sbBotX = scratch.outX; sbBotY = scratch.outY
            if (scratch.project(x - hw, mainH, z + hw)) {
                sbTopX = scratch.outX; sbTopY = scratch.outY
                sideVisible = -1
                drawQuad(scratch.path, sbBotX, sbBotY, blX, blY, tlX, tlY, sbTopX, sbTopY, sideCol)
            }
        }
    } else if (scratch.camX > x + hw) {
        if (scratch.project(x + hw, 0f, z + hw)) {
            sbBotX = scratch.outX; sbBotY = scratch.outY
            if (scratch.project(x + hw, mainH, z + hw)) {
                sbTopX = scratch.outX; sbTopY = scratch.outY
                sideVisible = 1
                drawQuad(scratch.path, brX, brY, sbBotX, sbBotY, sbTopX, sbTopY, trX, trY, sideCol)
            }
        }
    }

    // Roof Face + Parapet Rim
    var roofTlbX = tlX; var roofTlbY = tlY; var roofTrbX = trX; var roofTrbY = trY
    var hasRoof = false
    if (scratch.camY > mainH) {
        if (scratch.project(x - hw, mainH, z + hw)) {
            roofTlbX = scratch.outX; roofTlbY = scratch.outY
            if (scratch.project(x + hw, mainH, z + hw)) {
                roofTrbX = scratch.outX; roofTrbY = scratch.outY
                hasRoof = true
                drawQuad(scratch.path, tlX, tlY, trX, trY, roofTrbX, roofTrbY, roofTlbX, roofTlbY, roofCol)
            }
        }
    }

    // Front Face
    drawQuad(scratch.path, blX, blY, brX, brY, trX, trY, tlX, tlY, frontCol)

    val rimW = (tlS * 1.45f).coerceIn(1.2f, 4.2f)
    if (hasRoof) {
        val sideRim = edgeCol.copy(alpha = fadeAlpha * 0.65f)
        drawLine(sideRim, Offset(tlX, tlY), Offset(roofTlbX, roofTlbY), strokeWidth = rimW * 0.72f)
        drawLine(sideRim, Offset(trX, trY), Offset(roofTrbX, roofTrbY), strokeWidth = rimW * 0.72f)
        drawLine(sideRim, Offset(roofTlbX, roofTlbY), Offset(roofTrbX, roofTrbY), strokeWidth = rimW * 0.65f)
        // Helipad circle on Style 1 flat roofs when no setback
        if (slot.archStyle == 1 && !isSetback && slot.dist < 420f) {
            val rcx = (tlX + trX + roofTlbX + roofTrbX) * 0.25f
            val rcy = (tlY + trY + roofTlbY + roofTrbY) * 0.25f
            val hRad = (abs(trX - tlX) * 0.26f).coerceIn(3f, 18f)
            drawCircle(LaneYellow.copy(alpha = fadeAlpha * 0.7f), radius = hRad, center = Offset(rcx, rcy), style = Stroke(width = 1.6f))
        }
    }

    // Architectural Edge Frame + Vertical Curtain-Wall Mullions
    drawLine(edgeCol.copy(alpha = fadeAlpha * 0.92f), Offset(tlX, tlY), Offset(trX, trY), strokeWidth = rimW, cap = StrokeCap.Round)
    drawLine(edgeCol.copy(alpha = fadeAlpha * 0.50f), Offset(tlX, tlY), Offset(blX, blY), strokeWidth = rimW * 0.70f)
    drawLine(edgeCol.copy(alpha = fadeAlpha * 0.50f), Offset(trX, trY), Offset(brX, brY), strokeWidth = rimW * 0.70f)

    val faceW = abs(brX - blX)
    val faceH = abs(blY - tlY)

    // Street-Level Illuminated Shopfront Canopy & Lobby Windows (Bottom 12% of building)
    if (slot.dist < 460f && faceW > 14f && faceH > 20f) {
        val lobbyTopY = tlY + (blY - tlY) * 0.87f
        val lobbyH = (blY - lobbyTopY).coerceAtLeast(3f)
        drawRect(
            color = ShopAwningWarm.copy(alpha = fadeAlpha * 0.45f),
            topLeft = Offset(minOf(blX, brX) + faceW * 0.08f, lobbyTopY + lobbyH * 0.15f),
            size = Size(faceW * 0.84f, (lobbyH * 0.68f).coerceAtLeast(2f))
        )
        drawLine(
            color = WarmWindowGold.copy(alpha = fadeAlpha * 0.85f),
            start = Offset(blX, lobbyTopY),
            end = Offset(brX, lobbyTopY),
            strokeWidth = (tlS * 1.1f).coerceIn(1.2f, 3.2f)
        )
    }

    // Realistic Multi-Tone Window Matrix + Structural Floor Ledges
    if (slot.hasWindows && slot.dist < 520f && faceW > 12f) {
        val rows = minOf(9, (mainH / 16f).toInt()).coerceAtLeast(2)
        val cols = when {
            faceW > 52f -> 4
            faceW > 28f -> 3
            else -> 2
        }
        val totalSpanW = trX - tlX
        val cellGapX = totalSpanW / (cols + 1f)
        val winW = (abs(cellGapX) * 0.58f).coerceAtLeast(2f)
        val winH = (abs(blY - tlY) / (rows * 2.15f)).coerceIn(1.8f, 7.5f)
        val warmCol = lerp(WarmWindowGold, th.fogColor, fogT * 0.55f)
        val coolCol = lerp(CoolWindowCyan, th.fogColor, fogT * 0.55f)
        val accentCol = lerp(edgeCol, th.fogColor, fogT * 0.55f)

        for (r in 1..rows) {
            val frac = (r / (rows + 1f)) * 0.84f // Stop above lobby floor
            val wy = tlY + (blY - tlY) * frac
            // Horizontal structural floor-slab ledge on Style 2
            if (slot.archStyle == 2 && r % 2 == 0) {
                drawLine(
                    color = roofCol.copy(alpha = fadeAlpha * 0.72f),
                    start = Offset(tlX, wy - 1.5f),
                    end = Offset(trX, wy - 1.5f),
                    strokeWidth = (tlS * 0.9f).coerceIn(1f, 2.5f)
                )
            }
            for (c in 1..cols) {
                val roomHash = ((r * 7 + c * 13 + slot.accentRole * 3) % 7)
                if (roomHash == 0 || roomHash == 4) continue // natural unlit dark office rooms
                val wCol = when {
                    roomHash == 1 || (slot.warmLitMix > 0.5f && roomHash == 2) -> warmCol.copy(alpha = fadeAlpha * 0.78f)
                    roomHash == 3 -> coolCol.copy(alpha = fadeAlpha * 0.68f)
                    else -> accentCol.copy(alpha = fadeAlpha * 0.52f)
                }
                val wx = tlX + c * cellGapX - winW * 0.5f
                drawRect(color = wCol, topLeft = Offset(wx, wy), size = Size(winW, winH))
            }
        }

        // Side-wall architectural windows for true 3D building wrap-around!
        if (sideVisible != 0 && slot.dist < 380f) {
            val nearTopX = if (sideVisible == -1) tlX else trX
            val nearTopY = if (sideVisible == -1) tlY else trY
            val nearBotY = if (sideVisible == -1) blY else brY
            val sideSpanX = sbTopX - nearTopX
            if (abs(sideSpanX) > 6f) {
                for (r in 1..minOf(6, rows)) {
                    val frac = (r / (rows + 1f)) * 0.84f
                    val y0 = nearTopY + (nearBotY - nearTopY) * frac
                    val y1 = sbTopY + (sbBotY - sbTopY) * frac
                    drawLine(
                        color = warmCol.copy(alpha = fadeAlpha * 0.42f),
                        start = Offset(nearTopX + sideSpanX * 0.18f, y0 + (y1 - y0) * 0.18f),
                        end = Offset(nearTopX + sideSpanX * 0.82f, y0 + (y1 - y0) * 0.82f),
                        strokeWidth = (winH * 0.68f).coerceIn(1.2f, 4.5f)
                    )
                }
            }
        }
    }

    // Setback Upper Tier Crown (Style 0) OR Neon Rooftop Billboard (Style 2) OR Needle Spire (Style 3)
    if (isSetback) {
        val uhw = hw * 0.64f
        if (scratch.project(x - uhw, mainH, z - uhw)) {
            val ublX = scratch.outX; val ublY = scratch.outY
            if (scratch.project(x + uhw, mainH, z - uhw)) {
                val ubrX = scratch.outX; val ubrY = scratch.outY
                if (scratch.project(x - uhw, bh, z - uhw)) {
                    val utlX = scratch.outX; val utlY = scratch.outY
                    if (scratch.project(x + uhw, bh, z - uhw)) {
                        val utrX = scratch.outX; val utrY = scratch.outY
                        drawQuad(scratch.path, ublX, ublY, ubrX, ubrY, utrX, utrY, utlX, utlY, frontCol)
                        drawLine(th.accent2.copy(alpha = fadeAlpha * 0.95f), Offset(utlX, utlY), Offset(utrX, utrY), strokeWidth = rimW)
                        drawLine(edgeCol.copy(alpha = fadeAlpha * 0.70f), Offset(ublX, ublY), Offset(utlX, utlY), strokeWidth = rimW * 0.7f)
                        drawLine(edgeCol.copy(alpha = fadeAlpha * 0.70f), Offset(ubrX, ubrY), Offset(utrX, utrY), strokeWidth = rimW * 0.7f)
                    }
                }
            }
        }
    }

    // Rooftop Neon Hologram Billboard
    if (slot.hasBillboard && slot.dist < 480f && faceW > 18f) {
        val bbH = 12f
        val bbW = hw * 0.72f
        if (scratch.project(x - bbW, bh + 3f, z - hw * 0.5f)) {
            val b0x = scratch.outX; val b0y = scratch.outY
            if (scratch.project(x + bbW, bh + 3f + bbH, z - hw * 0.5f)) {
                val b1x = scratch.outX; val b1y = scratch.outY
                val pulse = 0.72f + 0.28f * sin(timeSec * 4.2f + x * 0.1f)
                val bwPx = abs(b1x - b0x).coerceAtLeast(8f)
                val bhPx = abs(b0y - b1y).coerceAtLeast(4f)
                val left = minOf(b0x, b1x)
                val top = minOf(b0y, b1y)
                drawRect(edgeCol.copy(alpha = fadeAlpha * 0.25f * pulse), Offset(left, top), Size(bwPx, bhPx))
                drawRect(edgeCol.copy(alpha = fadeAlpha * 0.90f * pulse), Offset(left, top), Size(bwPx, bhPx), style = Stroke(width = 1.6f))
                drawLine(th.accent2.copy(alpha = fadeAlpha * 0.85f), Offset(left + bwPx * 0.15f, top + bhPx * 0.5f), Offset(left + bwPx * 0.85f, top + bhPx * 0.5f), strokeWidth = 2.0f)
            }
        }
    }

    // Tall Tower Aviation Beacon Spire
    if ((bh > 110f || slot.archStyle == 3) && slot.dist < 620f) {
        if (scratch.project(x, bh + 22f, z)) {
            val spX = scratch.outX; val spY = scratch.outY
            val baseX = (tlX + trX) * 0.5f
            val baseY = if (isSetback) tlY - (blY - tlY) * 0.35f else (tlY + trY) * 0.5f
            drawLine(edgeCol.copy(alpha = fadeAlpha * 0.75f), Offset(baseX, baseY), Offset(spX, spY), strokeWidth = 1.8f)
            val beaconPulse = 0.35f + 0.65f * abs(sin(timeSec * 3.8f + x * 0.1f))
            drawCircle(
                color = Color(0xFFFF2A55).copy(alpha = fadeAlpha * beaconPulse),
                radius = (tlS * 2.5f).coerceIn(2.2f, 6.8f),
                center = Offset(spX, spY)
            )
        }
    }
}

internal fun DrawScope.drawMoving3DCar(
    scratch: NeonCityScratchBuffer,
    slot: NeonDrawableSlot
) {
    val cx = slot.x; val cz = slot.z
    val fogT = (slot.dist / MAX_DRAW_DIST).coerceIn(0f, 1f)
    val alpha = (1f - fogT).coerceIn(0.12f, 0.96f)
    val oncoming = slot.accentRole == 1
    val bodyCol = lerp(CarBodyColors[slot.seat % CarBodyColors.size], Color(0xFF101938), fogT * 0.65f)
    val hw = 2.1f
    val hl = 4.2f
    val hBase = 1.45f
    val hRoof = 2.45f

    if (!scratch.project(cx - hw, 0.1f, cz - hl)) return
    val flx = scratch.outX; val fly = scratch.outY; val sc = scratch.outScale
    if (!scratch.project(cx + hw, 0.1f, cz - hl)) return
    val frx = scratch.outX; val fry = scratch.outY
    if (!scratch.project(cx - hw, hBase, cz - hl)) return
    val tlx = scratch.outX; val tly = scratch.outY
    if (!scratch.project(cx + hw, hBase, cz - hl)) return
    val trx = scratch.outX; val tryY = scratch.outY

    // Lower Chassis Face
    drawQuad(scratch.path, flx, fly, frx, fry, trx, tryY, tlx, tly, bodyCol)

    // Upper Cabin Roof (projected back slightly)
    if (scratch.project(cx - hw * 0.78f, hRoof, cz - hl * 0.35f)) {
        val rlx = scratch.outX; val rly = scratch.outY
        if (scratch.project(cx + hw * 0.78f, hRoof, cz - hl * 0.35f)) {
            val rrx = scratch.outX; val rry = scratch.outY
            drawQuad(scratch.path, tlx, tly, trx, tryY, rrx, rry, rlx, rly, Color(0xFF0F172A).copy(alpha = alpha * 0.92f))
        }
    }

    // Glowing Headlights (oncoming) or Taillights (same direction) + Road Light Pool
    val lampCol = if (oncoming) Color(0xFFFFF8D6) else Color(0xFFFF2A55)
    val lRadius = (sc * 0.85f).coerceIn(1.5f, 6.0f)
    val lY = (fly + tly) * 0.5f
    val rY = (fry + tryY) * 0.5f
    val lxLamp = flx + (frx - flx) * 0.18f
    val rxLamp = flx + (frx - flx) * 0.82f
    drawCircle(lampCol.copy(alpha = alpha * 0.30f), radius = lRadius * 2.5f, center = Offset(lxLamp, lY))
    drawCircle(lampCol.copy(alpha = alpha * 0.30f), radius = lRadius * 2.5f, center = Offset(rxLamp, rY))
    drawCircle(lampCol.copy(alpha = alpha * 0.95f), radius = lRadius * 0.72f, center = Offset(lxLamp, lY))
    drawCircle(lampCol.copy(alpha = alpha * 0.95f), radius = lRadius * 0.72f, center = Offset(rxLamp, rY))
}

internal fun DrawScope.drawWalking3DPedestrian(
    scratch: NeonCityScratchBuffer,
    slot: NeonDrawableSlot,
    timeSec: Float
) {
    val px = slot.x; val pz = slot.z
    if (!scratch.project(px, 0.25f, pz)) return
    val footX = scratch.outX; val footY = scratch.outY; val sc = scratch.outScale
    if (!scratch.project(px, 2.3f, pz)) return
    val headX = scratch.outX; val headY = scratch.outY

    val hPx = abs(footY - headY)
    if (hPx < 2.2f) return
    val alpha = (1f - slot.dist / 420f).coerceIn(0.15f, 0.95f)
    val coatCol = PedCoatColors[slot.seat % PedCoatColors.size]
    val stride = sin(timeSec * 8.5f + slot.accentRole * 1.7f) * hPx * 0.18f
    val shoulderY = headY + hPx * 0.24f
    val hipY = headY + hPx * 0.62f

    // Sidewalk Shadow
    drawCircle(Color.Black.copy(alpha = alpha * 0.35f), radius = (hPx * 0.22f).coerceIn(1.5f, 6f), center = Offset(footX, footY))

    // Animated Walking Legs
    val limbW = (sc * 0.36f).coerceIn(1.2f, 3.4f)
    drawLine(Color(0xFF1E293B).copy(alpha = alpha), Offset(footX, hipY), Offset(footX - stride, footY), strokeWidth = limbW, cap = StrokeCap.Round)
    drawLine(Color(0xFF334155).copy(alpha = alpha), Offset(footX, hipY), Offset(footX + stride, footY), strokeWidth = limbW, cap = StrokeCap.Round)

    // Jacket Torso + Animated Arms
    drawLine(coatCol.copy(alpha = alpha), Offset(headX, shoulderY), Offset(footX, hipY), strokeWidth = (limbW * 1.65f).coerceIn(2f, 6.2f), cap = StrokeCap.Round)
    drawLine(coatCol.copy(alpha = alpha * 0.85f), Offset(headX, shoulderY), Offset(footX + stride * 0.8f, hipY * 0.95f + shoulderY * 0.05f), strokeWidth = limbW * 0.9f, cap = StrokeCap.Round)

    // Head
    drawCircle(Color(0xFFFDE68A).copy(alpha = alpha), radius = (hPx * 0.13f).coerceIn(1.4f, 4.5f), center = Offset(headX, headY + hPx * 0.08f))
}

internal fun DrawScope.draw3DEnergyRing(
    scratch: NeonCityScratchBuffer,
    slot: NeonDrawableSlot,
    th: NeonCityThemeSpec,
    timeSec: Float
) {
    if (!scratch.project(slot.x, slot.y, slot.z)) return
    val px = scratch.outX
    val py = scratch.outY
    val rad = slot.halfW * scratch.outScale
    if (rad < 2.5f || rad > size.width * 1.35f) return

    val baseAlpha = (1f - slot.dist / MAX_DRAW_DIST).coerceIn(0.18f, 1f)
    val ringColor = when {
        slot.ringHit -> Color(0xFF10B981)
        slot.ringKind == NeonRingKind.TURBO_GOLD -> Color(0xFFFACC15)
        slot.ringKind == NeonRingKind.SHIELD_CELL -> Color(0xFF34D399)
        else -> th.accent1
    }
    val innerColor = when {
        slot.ringHit -> Color(0xFF6EE7B7)
        slot.ringKind == NeonRingKind.TURBO_GOLD -> Color(0xFFFF2A85)
        else -> th.accent2
    }
    val strokeW = (rad * 0.11f).coerceIn(2.4f, 12f)
    val finalAlpha = if (slot.ringHit) baseAlpha * 0.28f else baseAlpha

    if (!slot.ringHit) {
        val pulse = 0.88f + 0.12f * sin(timeSec * 4.5f)
        drawCircle(color = innerColor.copy(alpha = finalAlpha * 0.14f), radius = rad * 0.88f, center = Offset(px, py))
        drawCircle(
            color = ringColor.copy(alpha = finalAlpha * 0.28f),
            radius = rad * 1.12f * pulse,
            center = Offset(px, py),
            style = Stroke(width = strokeW * 2.8f)
        )
    }
    drawCircle(color = ringColor.copy(alpha = finalAlpha), radius = rad, center = Offset(px, py), style = Stroke(width = strokeW))

    if (!slot.ringHit && rad > 12f) {
        val rot = timeSec * 2.6f
        for (t in 0 until 4) {
            val a = rot + t * (PI.toFloat() * 0.5f)
            val ix = px + cos(a) * (rad * 0.84f)
            val iy = py + sin(a) * (rad * 0.84f)
            val ox = px + cos(a) * (rad * 1.13f)
            val oy = py + sin(a) * (rad * 1.13f)
            drawLine(innerColor.copy(alpha = finalAlpha * 0.92f), Offset(ix, iy), Offset(ox, oy), strokeWidth = (strokeW * 0.65f).coerceAtLeast(1.8f), cap = StrokeCap.Round)
        }
    }
}

internal fun DrawScope.drawCraftGroundShadowAndLaser(
    scratch: NeonCityScratchBuffer,
    craftX: Float,
    craftY: Float,
    craftZ: Float,
    accent: Color
) {
    if (!scratch.project(craftX, 0.3f, craftZ)) return
    val gx = scratch.outX; val gy = scratch.outY
    val altFactor = (1f - (craftY - 14f) / 104f).coerceIn(0.22f, 1f)
    val shadowR = (scratch.outScale * (4.5f + altFactor * 4.5f)).coerceIn(6f, 44f)
    drawCircle(Color.Black.copy(alpha = 0.42f * altFactor), radius = shadowR, center = Offset(gx, gy))
    drawCircle(accent.copy(alpha = 0.30f * altFactor), radius = shadowR * 1.12f, center = Offset(gx, gy), style = Stroke(width = 1.6f))
    if (scratch.project(craftX, craftY - 2f, craftZ)) {
        drawLine(accent.copy(alpha = 0.18f * altFactor), Offset(scratch.outX, scratch.outY), Offset(gx, gy), strokeWidth = 1.4f)
    }
}

internal fun DrawScope.drawOrigamiCyberJet3D(
    scratch: NeonCityScratchBuffer,
    wx: Float, wy: Float, wz: Float,
    rollRad: Float,
    pitchRad: Float,
    scale: Float,
    accent: Color,
    trim: Color,
    isBoosting: Boolean,
    invulnerable: Boolean,
    recordTrail: Boolean,
    timeSec: Float
) {
    val cosR = cos(rollRad); val sinR = sin(rollRad)
    val cosP = cos(pitchRad); val sinP = sin(pitchRad)

    val fx = 0f; val fy = sinP; val fz = cosP
    val rx = cosR; val ry = sinR * cosP; val rz = -sinR * sinP
    val ux = -sinR; val uy = cosR * cosP; val uz = -cosR * sinP

    fun vx(lx: Float, ly: Float, lz: Float) = wx + (rx * lx + ux * ly + fx * lz) * scale
    fun vy(lx: Float, ly: Float, lz: Float) = wy + (ry * lx + uy * ly + fy * lz) * scale
    fun vz(lx: Float, ly: Float, lz: Float) = wz + (rz * lx + uz * ly + fz * lz) * scale

    val noseX = vx(0f, 0.05f, 1.30f); val noseY = vy(0f, 0.05f, 1.30f); val noseZ = vz(0f, 0.05f, 1.30f)
    val tailVX = vx(0f, 0.0f, -0.82f); val tailVY = vy(0f, 0.0f, -0.82f); val tailVZ = vz(0f, 0.0f, -0.82f)
    val keelX = vx(0f, -0.34f, -0.58f); val keelY = vy(0f, -0.34f, -0.58f); val keelZ = vz(0f, -0.34f, -0.58f)
    val lCrX = vx(-0.20f, 0.12f, -0.78f); val lCrY = vy(-0.20f, 0.12f, -0.78f); val lCrZ = vz(-0.20f, 0.12f, -0.78f)
    val rCrX = vx(0.20f, 0.12f, -0.78f); val rCrY = vy(0.20f, 0.12f, -0.78f); val rCrZ = vz(0.20f, 0.12f, -0.78f)
    val lTipX = vx(-0.92f, 0.22f, -0.95f); val lTipY = vy(-0.92f, 0.22f, -0.95f); val lTipZ = vz(-0.92f, 0.22f, -0.95f)
    val rTipX = vx(0.92f, 0.22f, -0.95f); val rTipY = vy(0.92f, 0.22f, -0.95f); val rTipZ = vz(0.92f, 0.22f, -0.95f)
    val lMidX = vx(-0.48f, 0.14f, -0.14f); val lMidY = vy(-0.48f, 0.14f, -0.14f); val lMidZ = vz(-0.48f, 0.14f, -0.14f)
    val rMidX = vx(0.48f, 0.14f, -0.14f); val rMidY = vy(0.48f, 0.14f, -0.14f); val rMidZ = vz(0.48f, 0.14f, -0.14f)
    val lWltX = vx(-0.98f, 0.42f, -0.98f); val lWltY = vy(-0.98f, 0.42f, -0.98f); val lWltZ = vz(-0.98f, 0.42f, -0.98f)
    val rWltX = vx(0.98f, 0.42f, -0.98f); val rWltY = vy(0.98f, 0.42f, -0.98f); val rWltZ = vz(0.98f, 0.42f, -0.98f)

    if (recordTrail) {
        if (scratch.project(lTipX, lTipY, lTipZ)) {
            val lx = scratch.outX; val ly = scratch.outY
            if (scratch.project(rTipX, rTipY, rTipZ)) {
                val idx = scratch.trailHead
                scratch.trailL[idx] = Offset(lx, ly)
                scratch.trailR[idx] = Offset(scratch.outX, scratch.outY)
                scratch.trailHead = (idx + 1) % scratch.trailL.size
                if (scratch.trailFilled < scratch.trailL.size) scratch.trailFilled++
            }
        }
        val cnt = scratch.trailFilled
        val cap = scratch.trailL.size
        for (i in 1 until cnt) {
            val cur = (scratch.trailHead - i + cap) % cap
            val prev = (cur - 1 + cap) % cap
            val ageFade = (1f - i / cnt.toFloat()) * (if (isBoosting) 0.78f else 0.40f)
            drawLine(accent.copy(alpha = ageFade), scratch.trailL[cur], scratch.trailL[prev], strokeWidth = if (isBoosting) 3.8f else 2.2f, cap = StrokeCap.Round)
            drawLine(trim.copy(alpha = ageFade), scratch.trailR[cur], scratch.trailR[prev], strokeWidth = if (isBoosting) 3.8f else 2.2f, cap = StrokeCap.Round)
        }
    }

    var facetCount = 0
    fun pushTri(
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float,
        lit: Color, dark: Color, edge: Color
    ) {
        if (facetCount >= scratch.jetFacets.size) return
        if (!scratch.project(ax, ay, az)) return
        val x0 = scratch.outX; val y0 = scratch.outY; val d0 = scratch.outZ
        if (!scratch.project(bx, by, bz)) return
        val x1 = scratch.outX; val y1 = scratch.outY; val d1 = scratch.outZ
        if (!scratch.project(cx, cy, cz)) return
        val x2 = scratch.outX; val y2 = scratch.outY; val d2 = scratch.outZ

        val uxv = bx - ax; val uyv = by - ay; val uzv = bz - az
        val vxv = cx - ax; val vyv = cy - ay; val vzv = cz - az
        val nx = uyv * vzv - uzv * vyv
        val ny = uzv * vxv - uxv * vzv
        val nz = uxv * vyv - uyv * vxv
        val nLen = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-4f)
        val dot = ((nx * -0.35f + ny * 0.85f + nz * 0.38f) / nLen).coerceIn(-1f, 1f)
        val mix = (0.38f + 0.44f * ((dot + 1f) * 0.5f) + 0.18f * abs(dot)).coerceIn(0f, 1f)

        val f = scratch.jetFacets[facetCount++]
        f.x0 = x0; f.y0 = y0; f.x1 = x1; f.y1 = y1; f.x2 = x2; f.y2 = y2
        f.depth = (d0 + d1 + d2) / 3f
        f.fill = lerp(dark, lit, mix)
        f.edge = edge
    }

    val wingLight = Color(0xFFF8FAFC)
    val wingDark = Color(0xFF94A3B8)
    val bellyShade = Color(0xFF334155)

    pushTri(noseX, noseY, noseZ, tailVX, tailVY, tailVZ, keelX, keelY, keelZ, accent, bellyShade, trim)
    pushTri(noseX, noseY, noseZ, lCrX, lCrY, lCrZ, tailVX, tailVY, tailVZ, wingDark, bellyShade, accent)
    pushTri(noseX, noseY, noseZ, tailVX, tailVY, tailVZ, rCrX, rCrY, rCrZ, wingDark, bellyShade, accent)
    pushTri(noseX, noseY, noseZ, lTipX, lTipY, lTipZ, lCrX, lCrY, lCrZ, wingLight, wingDark, accent)
    pushTri(noseX, noseY, noseZ, rCrX, rCrY, rCrZ, rTipX, rTipY, rTipZ, wingLight, wingDark, accent)
    pushTri(lMidX, lMidY, lMidZ, lWltX, lWltY, lWltZ, lTipX, lTipY, lTipZ, accent, trim, Color.White)
    pushTri(rMidX, rMidY, rMidZ, rTipX, rTipY, rTipZ, rWltX, rWltY, rWltZ, accent, trim, Color.White)

    for (i in 1 until facetCount) {
        val key = scratch.jetFacets[i]
        var j = i - 1
        while (j >= 0 && scratch.jetFacets[j].depth < key.depth) {
            scratch.jetFacets[j + 1] = scratch.jetFacets[j]
            j--
        }
        scratch.jetFacets[j + 1] = key
    }

    val p = scratch.path
    for (i in 0 until facetCount) {
        val f = scratch.jetFacets[i]
        p.reset()
        p.moveTo(f.x0, f.y0)
        p.lineTo(f.x1, f.y1)
        p.lineTo(f.x2, f.y2)
        p.close()
        drawPath(path = p, color = f.fill)
        drawPath(path = p, color = f.edge.copy(alpha = 0.88f), style = Stroke(width = 1.4f, join = StrokeJoin.Round))
    }

    val flicker = 0.85f + 0.30f * abs(sin(timeSec * 28f))
    val glowRadius = (if (isBoosting) 12.5f else 6.8f) * flicker
    if (scratch.project(tailVX, tailVY, tailVZ)) {
        drawCircle(color = trim.copy(alpha = 0.42f), radius = glowRadius * 2.1f, center = Offset(scratch.outX, scratch.outY))
        drawCircle(color = Color.White.copy(alpha = 0.94f), radius = glowRadius * 0.74f, center = Offset(scratch.outX, scratch.outY))
    }
    if (scratch.project(lCrX, lCrY, lCrZ)) {
        drawCircle(color = accent.copy(alpha = 0.48f), radius = glowRadius * 1.0f, center = Offset(scratch.outX, scratch.outY))
    }
    if (scratch.project(rCrX, rCrY, rCrZ)) {
        drawCircle(color = accent.copy(alpha = 0.48f), radius = glowRadius * 1.0f, center = Offset(scratch.outX, scratch.outY))
    }

    // Supersonic Mach Shockwave Cone during Boost!
    if (isBoosting && scratch.project(noseX, noseY, noseZ - 2.5f)) {
        val coneR = (scratch.outScale * 11f).coerceIn(22f, 92f)
        drawCircle(
            color = accent.copy(alpha = 0.24f),
            radius = coneR,
            center = Offset(scratch.outX, scratch.outY),
            style = Stroke(width = 3.0f)
        )
    }

    if (invulnerable && scratch.project(wx, wy, wz)) {
        val bubbleR = (scratch.outScale * 9.5f).coerceIn(22f, 84f)
        drawCircle(color = accent.copy(alpha = 0.16f), radius = bubbleR, center = Offset(scratch.outX, scratch.outY))
        drawCircle(color = accent.copy(alpha = 0.72f), radius = bubbleR, center = Offset(scratch.outX, scratch.outY), style = Stroke(width = 2.2f))
    }
}

internal fun DrawScope.drawQuad(
    path: Path,
    x0: Float, y0: Float,
    x1: Float, y1: Float,
    x2: Float, y2: Float,
    x3: Float, y3: Float,
    fill: Color
) {
    path.reset()
    path.moveTo(x0, y0)
    path.lineTo(x1, y1)
    path.lineTo(x2, y2)
    path.lineTo(x3, y3)
    path.close()
    drawPath(path = path, color = fill)
}
