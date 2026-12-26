package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.games.LaserTagLockLevel
import com.example.games.LaserTagWeapon
import com.example.games.ar.PeykARDeviceTier
import com.example.games.ar.PeykARTargetBox
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

internal data class LaserTagVisualBeam(
    val id: String,
    val endX: Float,
    val endY: Float,
    val weapon: LaserTagWeapon,
    val isHit: Boolean,
    val isCrit: Boolean,
    val isIncoming: Boolean,
    val remainingMs: Long,
    val totalMs: Long
)

internal data class LaserTagFloatingCallout(
    val id: String,
    val text: String,
    val x: Float,
    val y: Float,
    val color: Color,
    val remainingMs: Long,
    val totalMs: Long
)

internal fun laserWeaponColor(weapon: LaserTagWeapon): Color = when (weapon) {
    LaserTagWeapon.PULSE -> Color(0xFF00E5FF)
    LaserTagWeapon.PLASMA -> Color(0xFFFF2E93)
    LaserTagWeapon.RAIL -> Color(0xFFFFD166)
}

@Composable
internal fun LaserTagArOverlayCanvas(
    activeTarget: PeykARTargetBox?,
    allCandidates: List<PeykARTargetBox>,
    isSoloPractice: Boolean,
    practiceTargetX: Float,
    practiceTargetY: Float,
    practiceHpFrac: Float,
    lockLevel: LaserTagLockLevel,
    activeWeapon: LaserTagWeapon,
    shieldActive: Boolean,
    damageFlash: Float,
    damageBannerName: String,
    recoilPulse: Float,
    hitMarkerPulse: Float,
    animTimeSec: Float,
    beams: List<LaserTagVisualBeam>,
    callouts: List<LaserTagFloatingCallout>,
    deviceTier: PeykARDeviceTier,
    textMeasurer: TextMeasurer,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val center = Offset(w * 0.5f, h * 0.5f)
        val accent = laserWeaponColor(activeWeapon)

        // Subtle vignette framing for crisp AR contrast over live camera
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color.Transparent, Color(0x55040914)),
                center = center,
                radius = max(w, h) * 0.78f
            )
        )

        // Draw faint secondary candidate outlines when multiple people are in view
        allCandidates.forEach { cand ->
            if (activeTarget != null && cand.id == activeTarget.id) return@forEach
            val l = cand.left * w
            val t = cand.top * h
            val cw = (cand.right - cand.left) * w
            val ch = (cand.bottom - cand.top) * h
            drawRoundRect(
                color = Color.White.copy(alpha = 0.25f),
                topLeft = Offset(l, t),
                size = Size(cw, ch),
                cornerRadius = CornerRadius(14f, 14f),
                style = Stroke(width = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)))
            )
        }

        // Virtual holographic torso silhouette for Solo Practice / Calibration
        if (isSoloPractice) {
            drawPracticeSilhouette(
                centerX = practiceTargetX * w,
                centerY = practiceTargetY * h,
                unit = minOf(w, h) * 0.16f,
                hpFrac = practiceHpFrac,
                timeSec = animTimeSec
            )
        }

        // Active locked torso-only bounding bracket (explicitly excluding face/head!)
        if (activeTarget != null) {
            drawTorsoLockOverlay(
                target = activeTarget,
                width = w,
                height = h,
                lockLevel = lockLevel,
                accent = accent,
                timeSec = animTimeSec,
                highDetail = deviceTier != PeykARDeviceTier.LOW
            )
        }

        // Energy beams (outgoing twin blasters OR incoming enemy hit)
        for (beam in beams) {
            val alpha = (beam.remainingMs.toFloat() / beam.totalMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
            if (beam.isIncoming) {
                val origin = Offset(beam.endX * w, h * 0.08f)
                drawLine(Color(0xFFFF4D6D).copy(alpha = alpha * 0.6f), origin, center, strokeWidth = 22f * alpha, cap = StrokeCap.Round)
                drawLine(Color.White.copy(alpha = alpha), origin, center, strokeWidth = 6f * alpha, cap = StrokeCap.Round)
            } else {
                val bCol = laserWeaponColor(beam.weapon)
                val dest = Offset(beam.endX * w, beam.endY * h)
                val baseW = when (beam.weapon) {
                    LaserTagWeapon.PULSE -> 11f
                    LaserTagWeapon.PLASMA -> 18f
                    LaserTagWeapon.RAIL -> 26f
                } * alpha
                listOf(Offset(w * 0.14f, h * 0.88f), Offset(w * 0.86f, h * 0.88f)).forEach { origin ->
                    drawLine(bCol.copy(alpha = alpha * 0.35f), origin, dest, strokeWidth = baseW * 1.9f, cap = StrokeCap.Round)
                    drawLine(bCol.copy(alpha = alpha * 0.95f), origin, dest, strokeWidth = baseW, cap = StrokeCap.Round)
                    drawLine(Color.White.copy(alpha = alpha), origin, dest, strokeWidth = (baseW * 0.35f).coerceAtLeast(2f), cap = StrokeCap.Round)
                }
                if (beam.isHit) {
                    val burstR = (if (beam.isCrit) 54f else 36f) * (1.25f - alpha * 0.45f)
                    drawCircle(
                        color = (if (beam.isCrit) Color(0xFFFFD166) else bCol).copy(alpha = alpha * 0.82f),
                        radius = burstR,
                        center = dest
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = alpha),
                        radius = burstR * 0.4f,
                        center = dest
                    )
                }
            }
        }

        // Floating HIT / CRIT / SHIELD callouts
        for (c in callouts) {
            val progress = (1f - c.remainingMs.toFloat() / c.totalMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
            val measured = textMeasurer.measure(
                text = c.text,
                style = TextStyle(
                    color = c.color.copy(alpha = (1f - progress * 0.9f).coerceIn(0f, 1f)),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            )
            drawText(
                textLayoutResult = measured,
                topLeft = Offset(
                    x = (c.x * w - measured.size.width / 2f).coerceIn(12f, max(12f, w - measured.size.width - 12f)),
                    y = (c.y * h - progress * 86f - 28f).coerceIn(72f, max(72f, h - 180f))
                )
            )
        }

        // EMP shield hexagonal energy border
        if (shieldActive) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Transparent, Color(0xFF00E5FF).copy(alpha = 0.24f)),
                    center = center,
                    radius = max(w, h) * 0.68f
                )
            )
            val hexR = minOf(w, h) * (0.42f + sin(animTimeSec * 4f) * 0.015f)
            val hex = Path()
            for (i in 0..5) {
                val a = (i * 60f - 30f) * (PI / 180.0)
                val px = center.x + cos(a).toFloat() * hexR
                val py = center.y + sin(a).toFloat() * hexR
                if (i == 0) hex.moveTo(px, py) else hex.lineTo(px, py)
            }
            hex.close()
            drawPath(hex, color = Color(0xFF00E5FF).copy(alpha = 0.42f), style = Stroke(width = 4f))
        }

        // Center dynamic Laser Tag reticle
        val lockColor = when (lockLevel) {
            LaserTagLockLevel.READY -> Color(0xFFFFD166)
            LaserTagLockLevel.LOCKED -> Color(0xFF22E58B)
            LaserTagLockLevel.NEAR -> accent
            LaserTagLockLevel.DETECTED -> Color(0xFF38BDF8)
            LaserTagLockLevel.NONE -> Color.White.copy(alpha = 0.85f)
        }
        val retR = (if (lockLevel == LaserTagLockLevel.READY) 28f else 38f) + recoilPulse * 14f
        drawCircle(lockColor.copy(alpha = 0.32f), radius = retR * 1.38f, center = center, style = Stroke(width = 2f))
        for (i in 0 until 4) {
            drawArc(
                color = lockColor,
                startAngle = i * 90f + 22f + (if (lockLevel == LaserTagLockLevel.READY) sin(animTimeSec * 10f) * 5f else 0f),
                sweepAngle = 46f,
                useCenter = false,
                topLeft = Offset(center.x - retR, center.y - retR),
                size = Size(retR * 2f, retR * 2f),
                style = Stroke(width = if (lockLevel == LaserTagLockLevel.READY) 5f else 3.2f, cap = StrokeCap.Round)
            )
        }
        if (lockLevel == LaserTagLockLevel.READY || lockLevel == LaserTagLockLevel.LOCKED) {
            rotate(degrees = 45f, pivot = center) {
                drawRect(lockColor, Offset(center.x - 8f, center.y - 8f), Size(16f, 16f), style = Stroke(width = 2.6f))
            }
        }
        drawCircle(lockColor, radius = 4.5f, center = center)

        // Hit-marker X confirmation
        if (hitMarkerPulse > 0.05f) {
            val c = Color(0xFFFFD166).copy(alpha = hitMarkerPulse)
            val inner = 12f
            val outer = 32f + (1f - hitMarkerPulse) * 10f
            listOf(1f to 1f, -1f to 1f, -1f to -1f, 1f to -1f).forEach { (dx, dy) ->
                drawLine(c, Offset(center.x + dx * inner, center.y + dy * inner), Offset(center.x + dx * outer, center.y + dy * outer), strokeWidth = 4.5f, cap = StrokeCap.Round)
            }
        }

        // Red damage vignette & attacker direction indicator
        if (damageFlash > 0.02f) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Transparent, Color(0xFFFF2E55).copy(alpha = damageFlash * 0.58f)),
                    center = center,
                    radius = max(w, h) * 0.65f
                )
            )
            if (damageBannerName.isNotBlank()) {
                val measured = textMeasurer.measure(
                    text = "اصابت از: $damageBannerName",
                    style = TextStyle(color = Color.White.copy(alpha = damageFlash), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                )
                drawText(measured, topLeft = Offset(center.x - measured.size.width / 2f, h * 0.25f))
            }
        }
    }
}

private fun DrawScope.drawTorsoLockOverlay(
    target: PeykARTargetBox,
    width: Float,
    height: Float,
    lockLevel: LaserTagLockLevel,
    accent: Color,
    timeSec: Float,
    highDetail: Boolean
) {
    val l = target.left * width
    val r = target.right * width
    val t = target.top * height
    val b = target.bottom * height
    val bh = (b - t).coerceAtLeast(24f)

    // Torso-only zone intentionally starts below head/face/eyes!
    val torsoTop = t + bh * 0.16f
    val torsoBottom = t + bh * 0.72f
    val chest = Offset(target.torsoX * width, target.torsoY * height)

    val color = when (lockLevel) {
        LaserTagLockLevel.READY -> Color(0xFFFFD166)
        LaserTagLockLevel.LOCKED -> Color(0xFF22E58B)
        LaserTagLockLevel.NEAR -> accent
        else -> Color(0xFF38BDF8)
    }

    // Subtle shaded exclusion bar over upper head/neck area so players see head is NOT targetable
    if (highDetail) {
        drawRect(
            color = Color(0x33000000),
            topLeft = Offset(l, t),
            size = Size((r - l).coerceAtLeast(16f), bh * 0.16f)
        )
    }

    // Corner brackets around torso hit zone
    val cornerLen = ((r - l) * 0.22f).coerceIn(18f, 44f)
    val strokeW = if (lockLevel == LaserTagLockLevel.READY) 5f else 3.4f
    // Top-left
    drawLine(color, Offset(l, torsoTop), Offset(l + cornerLen, torsoTop), strokeWidth = strokeW, cap = StrokeCap.Round)
    drawLine(color, Offset(l, torsoTop), Offset(l, torsoTop + cornerLen), strokeWidth = strokeW, cap = StrokeCap.Round)
    // Top-right
    drawLine(color, Offset(r, torsoTop), Offset(r - cornerLen, torsoTop), strokeWidth = strokeW, cap = StrokeCap.Round)
    drawLine(color, Offset(r, torsoTop), Offset(r, torsoTop + cornerLen), strokeWidth = strokeW, cap = StrokeCap.Round)
    // Bottom-left
    drawLine(color, Offset(l, torsoBottom), Offset(l + cornerLen, torsoBottom), strokeWidth = strokeW, cap = StrokeCap.Round)
    drawLine(color, Offset(l, torsoBottom), Offset(l, torsoBottom - cornerLen), strokeWidth = strokeW, cap = StrokeCap.Round)
    // Bottom-right
    drawLine(color, Offset(r, torsoBottom), Offset(r - cornerLen, torsoBottom), strokeWidth = strokeW, cap = StrokeCap.Round)
    drawLine(color, Offset(r, torsoBottom), Offset(r, torsoBottom - cornerLen), strokeWidth = strokeW, cap = StrokeCap.Round)

    // Pulsing chest bullseye
    val ringR = 24f + sin(timeSec * 6f) * 3f
    drawCircle(color.copy(alpha = 0.22f), radius = ringR * 1.1f, center = chest)
    drawCircle(color, radius = ringR, center = chest, style = Stroke(width = 2.6f))
    drawCircle(color, radius = 5.5f, center = chest)
}

private fun DrawScope.drawPracticeSilhouette(
    centerX: Float,
    centerY: Float,
    unit: Float,
    hpFrac: Float,
    timeSec: Float
) {
    val c = Offset(centerX, centerY)
    val glow = Color(0xFF00E5FF)
    drawCircle(
        brush = Brush.radialGradient(listOf(glow.copy(alpha = 0.28f), Color.Transparent), c, unit * 1.85f),
        radius = unit * 1.85f,
        center = c
    )
    // Stylized holographic torso target pad (no face)
    drawRoundRect(
        color = Color(0x88081C32),
        topLeft = Offset(centerX - unit * 0.72f, centerY - unit * 0.90f),
        size = Size(unit * 1.44f, unit * 1.80f),
        cornerRadius = CornerRadius(unit * 0.34f, unit * 0.34f)
    )
    drawRoundRect(
        color = glow.copy(alpha = 0.85f),
        topLeft = Offset(centerX - unit * 0.72f, centerY - unit * 0.90f),
        size = Size(unit * 1.44f, unit * 1.80f),
        cornerRadius = CornerRadius(unit * 0.34f, unit * 0.34f),
        style = Stroke(width = 4f)
    )
    rotate(degrees = timeSec * 48f, pivot = c) {
        drawCircle(Color(0xFFFF2E93).copy(alpha = 0.85f), radius = unit * 0.48f, center = c, style = Stroke(width = 3.5f))
    }
    drawCircle(Color(0xFFFFD166), radius = unit * 0.20f, center = c)
    // Health bar above virtual torso pad
    val barW = unit * 1.3f
    val barTop = Offset(centerX - barW / 2f, centerY - unit * 1.15f)
    drawRect(Color.Black.copy(alpha = 0.65f), barTop, Size(barW, 9f))
    drawRect(if (hpFrac > 0.35f) Color(0xFF22E58B) else Color(0xFFFF4D6D), barTop, Size(barW * hpFrac.coerceIn(0f, 1f), 9f))
}
