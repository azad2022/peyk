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
import com.example.games.ar.PeykARAimState
import com.example.games.ar.PeykARBodySkeleton
import com.example.games.ar.PeykARDeviceTier
import com.example.games.ar.PeykARTargetBox
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// Standalone Tactical Sports Palette (completely distinct from Light Wars Solar Amber/Cyan!)
internal val TagHudCarbon = Color(0xCC0A0F0E)
internal val TagEmerald = Color(0xFF10F5A0)
internal val TagCrimson = Color(0xFFF43F5E)
internal val TagAmber = Color(0xFFFACC15)
internal val TagSlate = Color(0xFFE2E8F0)

internal fun laserWeaponColor(weapon: LaserTagWeapon): Color = when (weapon) {
    LaserTagWeapon.PULSE -> TagEmerald
    LaserTagWeapon.PLASMA -> TagAmber
    LaserTagWeapon.RAIL -> TagCrimson
}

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

// BlazePose landmark bone pairs for torso, arms, and upper legs (face intentionally excluded)
private val SKELETON_BONES = listOf(
    11 to 12, // shoulders
    11 to 23, 12 to 24, // torso sides
    23 to 24, // hips
    11 to 13, 13 to 15, // left arm
    12 to 14, 14 to 16, // right arm
    23 to 25, 25 to 27, // left leg
    24 to 26, 26 to 28  // right leg
)

/**
 * Distinct Real-World Sports Smart-Scope Overlay for Laser Tag AR.
 * Draws live MediaPipe 33-joint pose skeleton, red dashed face-exclusion safety shield,
 * ARCore depth distance tag, velocity lead dot, confidence bars, and single pinpoint beam.
 */
@Composable
internal fun LaserTagArOverlayCanvas(
    activeTarget: PeykARTargetBox?,
    allCandidates: List<PeykARTargetBox>,
    skeleton: PeykARBodySkeleton?,
    aimState: PeykARAimState,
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
        val center = Offset(w * aimState.aimScreenX.coerceIn(0.2f, 0.8f), h * aimState.aimScreenY.coerceIn(0.2f, 0.8f))
        val accent = laserWeaponColor(activeWeapon)

        // Crisp tactical matte-carbon vignette framing (distinct sports optic look)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color.Transparent, Color.Transparent, Color(0x66060A09)),
                center = center,
                radius = max(w, h) * 0.72f
            )
        )

        // Subtle outer optical rangefinder edge ticks
        if (deviceTier != PeykARDeviceTier.LOW) {
            val tickCol = TagSlate.copy(alpha = 0.22f)
            for (i in 1..7) {
                val tx = w * (i / 8f)
                drawLine(tickCol, Offset(tx, h * 0.5f - 6f), Offset(tx, h * 0.5f + 6f), strokeWidth = 1.2f)
            }
        }

        // Secondary unselected candidates in multi-person view
        allCandidates.forEach { cand ->
            if (activeTarget != null && cand.id == activeTarget.id) return@forEach
            val l = cand.left * w
            val t = cand.top * h
            val cw = (cand.right - cand.left) * w
            val ch = (cand.bottom - cand.top) * h
            drawRoundRect(
                color = TagSlate.copy(alpha = 0.28f),
                topLeft = Offset(l, t),
                size = Size(cw, ch),
                cornerRadius = CornerRadius(8f, 8f),
                style = Stroke(width = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
            )
        }

        // Real live MediaPipe 33-joint articulated pose skeleton + face safety exclusion halo
        if (skeleton != null && skeleton.joints.size >= 25) {
            drawPoseSkeletonOverlay(skeleton, w, h, lockLevel, animTimeSec)
        }

        // Virtual tactical armor dummy in solo calibration mode
        if (isSoloPractice) {
            drawPracticeArmorPad(
                centerX = practiceTargetX * w,
                centerY = practiceTargetY * h,
                unit = min(w, h) * 0.16f,
                hpFrac = practiceHpFrac,
                timeSec = animTimeSec
            )
        }

        // Active Bio-Lock torso bracket + ARCore depth badge + confidence signal bars
        if (activeTarget != null) {
            drawSmartScopeBracket(
                target = activeTarget,
                width = w,
                height = h,
                lockLevel = lockLevel,
                accent = accent,
                timeSec = animTimeSec,
                textMeasurer = textMeasurer,
                highDetail = deviceTier != PeykARDeviceTier.LOW
            )
        }

        // Predictive velocity lead diamond for moving targets
        val predX = aimState.predictedTorsoX
        val predY = aimState.predictedTorsoY
        if (activeTarget != null && predX != null && predY != null && activeTarget.speedNormPerSec > 0.08f) {
            val leadPt = Offset(predX * w, predY * h)
            val torsoPt = Offset(activeTarget.torsoX * w, activeTarget.torsoY * h)
            drawLine(
                color = TagAmber.copy(alpha = 0.65f),
                start = torsoPt,
                end = leadPt,
                strokeWidth = 2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
            )
            rotate(degrees = 45f, pivot = leadPt) {
                drawRect(
                    color = TagAmber,
                    topLeft = Offset(leadPt.x - 7f, leadPt.y - 7f),
                    size = Size(14f, 14f),
                    style = Stroke(width = 2.2f)
                )
            }
        }

        // Single centered pinpoint tactical optic laser beam (distinct from Light Wars dual wing cannons!)
        for (beam in beams) {
            val alpha = (beam.remainingMs.toFloat() / beam.totalMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
            if (beam.isIncoming) {
                val origin = Offset(beam.endX * w, h * 0.06f)
                drawLine(TagCrimson.copy(alpha = alpha * 0.65f), origin, center, strokeWidth = 20f * alpha, cap = StrokeCap.Round)
                drawLine(Color.White.copy(alpha = alpha), origin, center, strokeWidth = 5f * alpha, cap = StrokeCap.Round)
            } else {
                val bCol = laserWeaponColor(beam.weapon)
                val origin = Offset(w * 0.50f, h * 0.94f)
                val dest = Offset(beam.endX * w, beam.endY * h)
                val coreW = when (beam.weapon) {
                    LaserTagWeapon.PULSE -> 7f
                    LaserTagWeapon.PLASMA -> 12f
                    LaserTagWeapon.RAIL -> 16f
                } * alpha
                drawLine(bCol.copy(alpha = alpha * 0.30f), origin, dest, strokeWidth = coreW * 2.4f, cap = StrokeCap.Round)
                drawLine(bCol.copy(alpha = alpha * 0.95f), origin, dest, strokeWidth = coreW, cap = StrokeCap.Round)
                drawLine(Color.White.copy(alpha = alpha), origin, dest, strokeWidth = (coreW * 0.38f).coerceAtLeast(1.8f), cap = StrokeCap.Round)
                if (beam.isHit) {
                    val burstR = (if (beam.isCrit) 44f else 28f) * (1.25f - alpha * 0.45f)
                    drawCircle((if (beam.isCrit) TagAmber else bCol).copy(alpha = alpha * 0.85f), burstR, dest, style = Stroke(width = 5f))
                    drawCircle(Color.White.copy(alpha = alpha), burstR * 0.35f, dest)
                }
            }
        }

        // Floating HIT / CRIT / RANGE-BONUS callouts
        for (c in callouts) {
            val progress = (1f - c.remainingMs.toFloat() / c.totalMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
            val measured = textMeasurer.measure(
                text = c.text,
                style = TextStyle(
                    color = c.color.copy(alpha = (1f - progress * 0.88f).coerceIn(0f, 1f)),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            )
            drawText(
                textLayoutResult = measured,
                topLeft = Offset(
                    x = (c.x * w - measured.size.width / 2f).coerceIn(14f, max(14f, w - measured.size.width - 14f)),
                    y = (c.y * h - progress * 82f - 28f).coerceIn(72f, max(72f, h - 190f))
                )
            )
        }

        // Tactical armored vest EMP shield rim
        if (shieldActive) {
            val inset = 12f
            drawRoundRect(
                color = TagEmerald.copy(alpha = 0.42f),
                topLeft = Offset(inset, inset),
                size = Size(w - inset * 2f, h - inset * 2f),
                cornerRadius = CornerRadius(32f, 32f),
                style = Stroke(width = 6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(24f, 12f), animTimeSec * 40f))
            )
        }

        // Precision Sports-Optic Crosshair (square tactical T-marks, totally distinct from Light Wars circle arcs!)
        val lockColor = when (lockLevel) {
            LaserTagLockLevel.READY -> TagCrimson
            LaserTagLockLevel.LOCKED -> TagEmerald
            LaserTagLockLevel.NEAR -> TagAmber
            LaserTagLockLevel.DETECTED -> TagSlate
            LaserTagLockLevel.NONE -> TagSlate.copy(alpha = 0.82f)
        }
        val gap = (if (lockLevel == LaserTagLockLevel.READY) 10f else 18f) + recoilPulse * 12f
        val arm = 18f
        val sw = if (lockLevel == LaserTagLockLevel.READY) 4.2f else 2.6f
        // Crisp 4-way optic mil-dot cross
        drawLine(lockColor, Offset(center.x - gap - arm, center.y), Offset(center.x - gap, center.y), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(lockColor, Offset(center.x + gap, center.y), Offset(center.x + gap + arm, center.y), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(lockColor, Offset(center.x, center.y - gap - arm), Offset(center.x, center.y - gap), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(lockColor, Offset(center.x, center.y + gap), Offset(center.x, center.y + gap + arm), strokeWidth = sw, cap = StrokeCap.Round)
        drawCircle(lockColor, radius = if (lockLevel == LaserTagLockLevel.READY) 5f else 3.2f, center = center)

        // Hit-marker diagonal confirm ticks
        if (hitMarkerPulse > 0.05f) {
            val hc = TagAmber.copy(alpha = hitMarkerPulse)
            val d1 = 9f
            val d2 = 24f + (1f - hitMarkerPulse) * 9f
            listOf(1f to 1f, -1f to 1f, -1f to -1f, 1f to -1f).forEach { (dx, dy) ->
                drawLine(hc, Offset(center.x + dx * d1, center.y + dy * d1), Offset(center.x + dx * d2, center.y + dy * d2), strokeWidth = 4f, cap = StrokeCap.Round)
            }
        }

        // Directional hit damage arc flash
        if (damageFlash > 0.02f) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Transparent, TagCrimson.copy(alpha = damageFlash * 0.62f)),
                    center = center,
                    radius = max(w, h) * 0.62f
                )
            )
            if (damageBannerName.isNotBlank()) {
                val measured = textMeasurer.measure(
                    text = "تگ شدی از: $damageBannerName",
                    style = TextStyle(color = Color.White.copy(alpha = damageFlash), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                )
                drawText(measured, topLeft = Offset(center.x - measured.size.width / 2f, h * 0.24f))
            }
        }
    }
}

private fun DrawScope.drawPoseSkeletonOverlay(
    skeleton: PeykARBodySkeleton,
    width: Float,
    height: Float,
    lockLevel: LaserTagLockLevel,
    timeSec: Float
) {
    val boneColor = when (lockLevel) {
        LaserTagLockLevel.READY -> TagCrimson.copy(alpha = 0.85f)
        LaserTagLockLevel.LOCKED -> TagEmerald.copy(alpha = 0.88f)
        else -> TagEmerald.copy(alpha = 0.58f)
    }

    // Draw articulated bones
    for ((aIdx, bIdx) in SKELETON_BONES) {
        val ja = skeleton.joints.getOrNull(aIdx) ?: continue
        val jb = skeleton.joints.getOrNull(bIdx) ?: continue
        if (ja.visibility < 0.30f || jb.visibility < 0.30f) continue
        drawLine(
            color = boneColor,
            start = Offset(ja.x * width, ja.y * height),
            end = Offset(jb.x * width, jb.y * height),
            strokeWidth = 3.2f,
            cap = StrokeCap.Round
        )
    }

    // Draw torso armored vest polygon connecting shoulders & hips
    val ls = skeleton.joints.getOrNull(11)
    val rs = skeleton.joints.getOrNull(12)
    val lh = skeleton.joints.getOrNull(23)
    val rh = skeleton.joints.getOrNull(24)
    if (ls != null && rs != null && lh != null && rh != null &&
        ls.visibility >= 0.30f && rs.visibility >= 0.30f && lh.visibility >= 0.22f && rh.visibility >= 0.22f
    ) {
        val vest = Path().apply {
            moveTo(ls.x * width, ls.y * height)
            lineTo(rs.x * width, rs.y * height)
            lineTo(rh.x * width, rh.y * height)
            lineTo(lh.x * width, lh.y * height)
            close()
        }
        drawPath(vest, color = boneColor.copy(alpha = 0.14f))
    }

    // Draw glowing joint nodes for torso/limbs (skipping 0..10 face landmarks!)
    for (idx in 11..28) {
        val j = skeleton.joints.getOrNull(idx) ?: continue
        if (j.visibility < 0.35f) continue
        val pt = Offset(j.x * width, j.y * height)
        drawCircle(Color.Black.copy(alpha = 0.55f), radius = 6.5f, center = pt)
        drawCircle(boneColor, radius = 4.2f, center = pt)
    }

    // Draw explicit red-dashed SAFETY EXCLUSION halo around nose/head so users know face is NEVER targeted
    val nose = skeleton.joints.getOrNull(0)
    if (nose != null && nose.visibility >= 0.35f && ls != null && rs != null) {
        val headCenter = Offset(nose.x * width, nose.y * height)
        val shoulderPx = kotlin.math.hypot(((ls.x - rs.x) * width).toDouble(), ((ls.y - rs.y) * height).toDouble()).toFloat()
        val haloR = (shoulderPx * 0.44f).coerceIn(24f, 88f)
        drawCircle(
            color = TagCrimson.copy(alpha = 0.58f + sin(timeSec * 4f) * 0.12f),
            radius = haloR,
            center = headCenter,
            style = Stroke(width = 2.4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 9f)))
        )
    }
}

private fun DrawScope.drawSmartScopeBracket(
    target: PeykARTargetBox,
    width: Float,
    height: Float,
    lockLevel: LaserTagLockLevel,
    accent: Color,
    timeSec: Float,
    textMeasurer: TextMeasurer,
    highDetail: Boolean
) {
    val l = target.left * width
    val r = target.right * width
    val t = target.top * height
    val b = target.bottom * height
    val bh = (b - t).coerceAtLeast(28f)
    val torsoTop = t + bh * 0.16f
    val torsoBottom = t + bh * 0.72f
    val chest = Offset(target.torsoX * width, target.torsoY * height)

    val color = when (lockLevel) {
        LaserTagLockLevel.READY -> TagCrimson
        LaserTagLockLevel.LOCKED -> TagEmerald
        LaserTagLockLevel.NEAR -> TagAmber
        else -> accent
    }

    // Subtle shaded exclusion cap above torso
    if (highDetail) {
        drawRect(
            color = TagCrimson.copy(alpha = 0.08f),
            topLeft = Offset(l, t),
            size = Size((r - l).coerceAtLeast(16f), bh * 0.16f)
        )
    }

    // Crisp tactical square-corner brackets around torso zone
    val corner = ((r - l) * 0.24f).coerceIn(18f, 44f)
    val sw = if (lockLevel == LaserTagLockLevel.READY) 4.6f else 3.2f
    drawLine(color, Offset(l, torsoTop), Offset(l + corner, torsoTop), strokeWidth = sw)
    drawLine(color, Offset(l, torsoTop), Offset(l, torsoTop + corner), strokeWidth = sw)
    drawLine(color, Offset(r, torsoTop), Offset(r - corner, torsoTop), strokeWidth = sw)
    drawLine(color, Offset(r, torsoTop), Offset(r, torsoTop + corner), strokeWidth = sw)
    drawLine(color, Offset(l, torsoBottom), Offset(l + corner, torsoBottom), strokeWidth = sw)
    drawLine(color, Offset(l, torsoBottom), Offset(l, torsoBottom - corner), strokeWidth = sw)
    drawLine(color, Offset(r, torsoBottom), Offset(r - corner, torsoBottom), strokeWidth = sw)
    drawLine(color, Offset(r, torsoBottom), Offset(r, torsoBottom - corner), strokeWidth = sw)

    // Chest precision diamond
    val d = 18f + sin(timeSec * 6f) * 2.5f
    rotate(degrees = 45f, pivot = chest) {
        drawRect(color, Offset(chest.x - d, chest.y - d), Size(d * 2f, d * 2f), style = Stroke(width = 2.6f))
    }
    drawCircle(color, radius = 4.5f, center = chest)

    // Rangefinder distance + signal bars tag right above torso bracket
    val distLabel = if (target.depthVerified) {
        "عمق ${"%.1f".format(Locale.US, target.estimatedDistanceM)}m"
    } else {
        "~${"%.1f".format(Locale.US, target.estimatedDistanceM)}m"
    }
    val measured = textMeasurer.measure(
        text = distLabel,
        style = TextStyle(color = color, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
    )
    drawRoundRect(
        color = TagHudCarbon,
        topLeft = Offset(l, (torsoTop - 26f).coerceAtLeast(64f)),
        size = Size(measured.size.width + 38f, 22f),
        cornerRadius = CornerRadius(6f, 6f)
    )
    drawText(measured, topLeft = Offset(l + 6f, (torsoTop - 23f).coerceAtLeast(67f)))

    // 4 tiny confidence signal bars next to distance readout
    val barsFilled = (target.confidence * 4f).toInt().coerceIn(1, 4)
    val barsX = l + measured.size.width + 12f
    val barsBaseY = (torsoTop - 8f).coerceAtLeast(82f)
    for (i in 0 until 4) {
        val barH = 4f + i * 3f
        drawRect(
            color = if (i < barsFilled) color else TagSlate.copy(alpha = 0.22f),
            topLeft = Offset(barsX + i * 5.5f, barsBaseY - barH),
            size = Size(3.6f, barH)
        )
    }
}

private fun DrawScope.drawPracticeArmorPad(
    centerX: Float,
    centerY: Float,
    unit: Float,
    hpFrac: Float,
    timeSec: Float
) {
    val c = Offset(centerX, centerY)
    // Clean carbon sports armor vest silhouette (no head/face!)
    val padW = unit * 1.48f
    val padH = unit * 1.72f
    drawRoundRect(
        color = Color(0xCC0D1614),
        topLeft = Offset(centerX - padW / 2f, centerY - padH / 2f),
        size = Size(padW, padH),
        cornerRadius = CornerRadius(unit * 0.28f, unit * 0.28f)
    )
    drawRoundRect(
        color = TagEmerald.copy(alpha = 0.85f),
        topLeft = Offset(centerX - padW / 2f, centerY - padH / 2f),
        size = Size(padW, padH),
        cornerRadius = CornerRadius(unit * 0.28f, unit * 0.28f),
        style = Stroke(width = 4f)
    )
    // Diagonal tactical vest stripes
    val stripeColor = TagEmerald.copy(alpha = 0.20f)
    drawLine(stripeColor, Offset(centerX - padW * 0.35f, centerY - padH * 0.35f), Offset(centerX - padW * 0.1f, centerY + padH * 0.35f), strokeWidth = 4f)
    drawLine(stripeColor, Offset(centerX + padW * 0.35f, centerY - padH * 0.35f), Offset(centerX + padW * 0.1f, centerY + padH * 0.35f), strokeWidth = 4f)
    // Spinning crimson optical core
    rotate(degrees = timeSec * 52f, pivot = c) {
        drawRect(TagCrimson.copy(alpha = 0.85f), Offset(centerX - unit * 0.32f, centerY - unit * 0.32f), Size(unit * 0.64f, unit * 0.64f), style = Stroke(width = 3.2f))
    }
    drawCircle(TagAmber, radius = unit * 0.16f, center = c)
    // Slim armor bar above vest
    val barW = padW * 0.9f
    val barTop = Offset(centerX - barW / 2f, centerY - padH / 2f - 18f)
    drawRect(Color.Black.copy(alpha = 0.68f), barTop, Size(barW, 8f))
    drawRect(if (hpFrac > 0.35f) TagEmerald else TagCrimson, barTop, Size(barW * hpFrac.coerceIn(0f, 1f), 8f))
}
