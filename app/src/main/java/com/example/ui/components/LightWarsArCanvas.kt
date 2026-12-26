package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.games.ArExplosionRing
import com.example.games.ArFloatingPopup
import com.example.games.ArGameMode
import com.example.games.ArLaserBeam
import com.example.games.ArPlayerState
import com.example.games.ArTarget
import com.example.games.ArTargetKind
import com.example.games.ArWeaponType
import com.example.games.LightWarsArMath
import com.example.games.LightWarsState
import com.example.games.ar.PeykARDeviceTier
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal val ArNeonCyan = Color(0xFF00E5FF)
internal val ArNeonMagenta = Color(0xFFFF2E93)
internal val ArNeonGold = Color(0xFFFFD166)
internal val ArNeonGreen = Color(0xFF22E58B)
internal val ArNeonRed = Color(0xFFFF4D6D)
internal val ArHudBg = Color(0x9E06101F)

internal fun weaponAccentColor(weapon: ArWeaponType): Color = when (weapon) {
    ArWeaponType.PULSE_LASER -> ArNeonCyan
    ArWeaponType.PLASMA_BURST -> ArNeonMagenta
    ArWeaponType.RAIL_BEAM -> ArNeonGold
}

@Composable
internal fun LightWarsArWorldCanvas(
    state: LightWarsState,
    localPeerId: String,
    aimAzimuthDeg: Float,
    aimElevationDeg: Float,
    activeWeapon: ArWeaponType,
    isTargetLocked: Boolean,
    lockedIsCrit: Boolean,
    recoilPulse: Float,
    hitMarkerPulse: Float,
    damageFlash: Float,
    shieldActive: Boolean,
    animTimeSec: Float,
    beams: List<ArLaserBeam>,
    explosions: List<ArExplosionRing>,
    popups: List<ArFloatingPopup>,
    textMeasurer: TextMeasurer,
    deviceTier: PeykARDeviceTier = PeykARDeviceTier.MEDIUM,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val center = Offset(w * 0.5f, h * 0.5f)
        val shakeMag = damageFlash * 16f
        val shakeOffset = Offset(
            x = sin(animTimeSec * 90f) * shakeMag,
            y = cos(animTimeSec * 77f) * shakeMag
        )

        // Subtle atmospheric parallax energy motes scaled by device tier
        val moteCount = when (deviceTier) {
            PeykARDeviceTier.HIGH -> 20
            PeykARDeviceTier.MEDIUM -> 10
            PeykARDeviceTier.LOW -> 0
        }
        if (moteCount > 0) {
            for (i in 0 until moteCount) {
                val mx = ((i * 173f - aimAzimuthDeg * 6.5f + animTimeSec * 14f) % w + w) % w
                val my = ((i * 97f + aimElevationDeg * 5.2f + sin(animTimeSec + i) * 18f) % h + h) % h
                val mr = if (i % 3 == 0) 2.6f else 1.5f
                drawCircle(
                    color = (if (i % 2 == 0) ArNeonCyan else ArNeonMagenta).copy(alpha = 0.24f),
                    radius = mr,
                    center = Offset(mx, my)
                )
            }
        }

        // Active shield energy rim around viewport
        if (shieldActive) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Transparent, Color.Transparent, ArNeonCyan.copy(alpha = 0.28f)),
                    center = center,
                    radius = max(w, h) * 0.72f
                )
            )
        }

        // Render world targets sorted back-to-front by distance
        val sortedTargets = state.targets.sortedByDescending { it.distanceM }
        for (target in sortedTargets) {
            val proj = LightWarsArMath.project(
                aimAzimuthDeg = aimAzimuthDeg,
                aimElevationDeg = aimElevationDeg,
                targetAzimuthDeg = target.azimuthDeg,
                targetElevationDeg = target.elevationDeg
            )
            if (proj.isOnScreen) {
                val pos = Offset(
                    x = proj.screenX * w + shakeOffset.x,
                    y = proj.screenY * h + shakeOffset.y
                )
                val baseRadius = (w * 0.145f * (8.5f / target.distanceM.coerceIn(4.2f, 15f)))
                    .coerceIn(w * 0.048f, w * 0.19f)
                val radius = when (target.kind) {
                    ArTargetKind.BOSS_CORE -> baseRadius * 1.45f
                    ArTargetKind.ARMOR_DRONE -> baseRadius * 1.15f
                    else -> baseRadius
                }
                drawArTarget(target, pos, radius, animTimeSec, deviceTier)
            } else {
                drawOffscreenIndicator(
                    center = center,
                    width = w,
                    height = h,
                    angleRad = proj.offscreenEdgeAngleRad,
                    color = when {
                        target.kind == ArTargetKind.BOSS_CORE -> ArNeonGold
                        target.attackProgress > 0.65f -> ArNeonRed
                        target.kind == ArTargetKind.MEDKIT_ORB -> ArNeonGreen
                        target.kind == ArTargetKind.CRYSTAL_NODE -> ArNeonMagenta
                        else -> ArNeonCyan
                    },
                    isHighPriority = target.kind == ArTargetKind.BOSS_CORE || target.attackProgress > 0.65f
                )
            }
        }

        // Render multiplayer opponent beacons
        if (state.mode == ArGameMode.MULTIPLAYER_ARENA) {
            val enemies = state.players.filter { it.peerId != localPeerId && it.hp > 0 && it.respawnMs <= 0L }
            for (enemy in enemies) {
                val proj = LightWarsArMath.project(
                    aimAzimuthDeg = aimAzimuthDeg,
                    aimElevationDeg = aimElevationDeg,
                    targetAzimuthDeg = enemy.beaconAzimuthDeg,
                    targetElevationDeg = enemy.beaconElevationDeg
                )
                if (proj.isOnScreen) {
                    val pos = Offset(
                        x = proj.screenX * w + shakeOffset.x,
                        y = proj.screenY * h + shakeOffset.y
                    )
                    drawOpponentBeacon(enemy, pos, w * 0.115f, animTimeSec, textMeasurer)
                } else {
                    drawOffscreenIndicator(
                        center = center,
                        width = w,
                        height = h,
                        angleRad = proj.offscreenEdgeAngleRad,
                        color = ArNeonRed,
                        isHighPriority = true
                    )
                }
            }
        }

        // Explosion shockwave rings
        for (exp in explosions) {
            val proj = LightWarsArMath.project(aimAzimuthDeg, aimElevationDeg, exp.azimuthDeg, exp.elevationDeg)
            if (!proj.isOnScreen) continue
            val t = (1f - (exp.remainingMs.toFloat() / exp.totalMs.coerceAtLeast(1L).toFloat())).coerceIn(0f, 1f)
            val color = when (exp.colorKey) {
                "magenta" -> ArNeonMagenta
                "gold" -> ArNeonGold
                "green" -> ArNeonGreen
                "red" -> ArNeonRed
                else -> ArNeonCyan
            }
            val pos = Offset(proj.screenX * w, proj.screenY * h)
            val r = w * (0.04f + t * 0.18f)
            drawCircle(
                color = color.copy(alpha = (1f - t) * 0.9f),
                radius = r,
                center = pos,
                style = Stroke(width = (1f - t) * 9f + 2f)
            )
            // Radial spark ticks
            for (s in 0 until 8) {
                val a = s * (PI / 4.0) + t * 0.6f
                val inner = r * 0.72f
                val outer = r * 1.18f
                drawLine(
                    color = color.copy(alpha = (1f - t)),
                    start = Offset(pos.x + cos(a).toFloat() * inner, pos.y + sin(a).toFloat() * inner),
                    end = Offset(pos.x + cos(a).toFloat() * outer, pos.y + sin(a).toFloat() * outer),
                    strokeWidth = 3.2f,
                    cap = StrokeCap.Round
                )
            }
        }

        // Active laser beams (dual blaster nozzles converging on target/reticle)
        for (beam in beams) {
            val alpha = (beam.remainingMs.toFloat() / beam.totalMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
            if (beam.isEnemyBeam) {
                val proj = LightWarsArMath.project(aimAzimuthDeg, aimElevationDeg, beam.targetAzimuthDeg, beam.targetElevationDeg)
                val origin = Offset(
                    x = if (proj.isOnScreen) proj.screenX * w else w * 0.5f,
                    y = if (proj.isOnScreen) proj.screenY * h else h * 0.12f
                )
                drawLine(
                    color = ArNeonRed.copy(alpha = alpha * 0.55f),
                    start = origin,
                    end = center,
                    strokeWidth = 18f * alpha,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color.White.copy(alpha = alpha),
                    start = origin,
                    end = center,
                    strokeWidth = 5f * alpha,
                    cap = StrokeCap.Round
                )
            } else {
                val bColor = weaponAccentColor(beam.weapon)
                val targetPt = center
                val leftNozzle = Offset(w * 0.14f, h * 0.90f)
                val rightNozzle = Offset(w * 0.86f, h * 0.90f)
                val beamWidth = when (beam.weapon) {
                    ArWeaponType.PULSE_LASER -> 12f
                    ArWeaponType.PLASMA_BURST -> 20f
                    ArWeaponType.RAIL_BEAM -> 28f
                } * alpha

                listOf(leftNozzle, rightNozzle).forEach { startPt ->
                    drawLine(
                        color = bColor.copy(alpha = alpha * 0.38f),
                        start = startPt,
                        end = targetPt,
                        strokeWidth = beamWidth * 1.9f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = bColor.copy(alpha = alpha * 0.95f),
                        start = startPt,
                        end = targetPt,
                        strokeWidth = beamWidth,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color.White.copy(alpha = alpha),
                        start = startPt,
                        end = targetPt,
                        strokeWidth = (beamWidth * 0.35f).coerceAtLeast(2.2f),
                        cap = StrokeCap.Round
                    )
                    drawCircle(
                        color = bColor.copy(alpha = alpha * 0.7f),
                        radius = beamWidth * 1.6f,
                        center = startPt
                    )
                }
                if (beam.isHit) {
                    drawCircle(
                        color = (if (beam.isCrit) ArNeonGold else bColor).copy(alpha = alpha * 0.85f),
                        radius = (if (beam.isCrit) 38f else 24f) * (1.2f - alpha * 0.4f),
                        center = targetPt
                    )
                }
            }
        }

        // Floating damage & score popups
        for (pop in popups) {
            val proj = LightWarsArMath.project(aimAzimuthDeg, aimElevationDeg, pop.azimuthDeg, pop.elevationDeg)
            val progress = (1f - (pop.remainingMs.toFloat() / pop.totalMs.coerceAtLeast(1L).toFloat())).coerceIn(0f, 1f)
            val basePos = if (proj.isOnScreen) {
                Offset(proj.screenX * w, proj.screenY * h - progress * 72f - 28f)
            } else {
                Offset(center.x, center.y - 54f - progress * 50f)
            }
            val pColor = when {
                pop.isHeal -> ArNeonGreen
                pop.isCrit -> ArNeonGold
                pop.isKill -> ArNeonCyan
                else -> Color.White
            }
            val measured = textMeasurer.measure(
                text = pop.text,
                style = TextStyle(
                    color = pColor.copy(alpha = (1f - progress * 0.9f).coerceIn(0f, 1f)),
                    fontSize = if (pop.isCrit || pop.isKill) 16.sp else 13.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            )
            drawText(
                textLayoutResult = measured,
                topLeft = Offset(
                    x = (basePos.x - measured.size.width / 2f).coerceIn(12f, max(12f, w - measured.size.width - 12f)),
                    y = basePos.y.coerceIn(70f, max(70f, h - 180f))
                )
            )
        }

        // Dynamic sci-fi aiming reticle
        drawArReticle(
            center = center,
            accent = if (lockedIsCrit) ArNeonGold else weaponAccentColor(activeWeapon),
            isLocked = isTargetLocked,
            recoilPulse = recoilPulse,
            hitMarkerPulse = hitMarkerPulse,
            animTimeSec = animTimeSec
        )

        // Incoming damage red vignette flash
        if (damageFlash > 0.01f) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Transparent, ArNeonRed.copy(alpha = damageFlash * 0.55f)),
                    center = center,
                    radius = max(w, h) * 0.65f
                )
            )
        }
    }
}

private fun DrawScope.drawArTarget(
    target: ArTarget,
    center: Offset,
    radius: Float,
    timeSec: Float,
    deviceTier: PeykARDeviceTier
) {
    val isFlashing = target.hitFlashMs > 0L
    val mainColor = when {
        isFlashing -> Color.White
        target.kind == ArTargetKind.BOSS_CORE -> ArNeonGold
        target.kind == ArTargetKind.ARMOR_DRONE -> ArNeonMagenta
        target.kind == ArTargetKind.CRYSTAL_NODE -> Color(0xFFC084FC)
        target.kind == ArTargetKind.MEDKIT_ORB -> ArNeonGreen
        target.kind == ArTargetKind.OVERCHARGE_ORB -> ArNeonGold
        else -> ArNeonCyan
    }

    // Grounded parallax depth shadow beneath hovering 3D drone
    if (deviceTier != PeykARDeviceTier.LOW) {
        drawOval(
            color = Color.Black.copy(alpha = 0.28f),
            topLeft = Offset(center.x - radius * 0.78f, center.y + radius * 1.05f),
            size = Size(radius * 1.56f, radius * 0.28f)
        )
    }

    // Ambient holographic halo
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(mainColor.copy(alpha = 0.44f), mainColor.copy(alpha = 0.08f), Color.Transparent),
            center = center,
            radius = radius * 1.70f
        ),
        radius = radius * 1.70f,
        center = center
    )

    // Upper-left specular rim highlight for pseudo-3D volume
    if (deviceTier == PeykARDeviceTier.HIGH) {
        drawArc(
            color = Color.White.copy(alpha = 0.42f),
            startAngle = 200f,
            sweepAngle = 72f,
            useCenter = false,
            topLeft = Offset(center.x - radius * 0.66f, center.y - radius * 0.66f),
            size = Size(radius * 1.32f, radius * 1.32f),
            style = Stroke(width = 3.2f, cap = StrokeCap.Round)
        )
    }

    // Enemy attack telegraph ring (fills red before firing!)
    if (target.kind.canAttack && target.attackProgress > 0.12f) {
        val dangerColor = if (target.attackProgress > 0.72f) ArNeonRed else ArNeonGold
        drawArc(
            color = dangerColor.copy(alpha = 0.85f),
            startAngle = -90f,
            sweepAngle = 360f * target.attackProgress.coerceIn(0f, 1f),
            useCenter = false,
            topLeft = Offset(center.x - radius * 1.32f, center.y - radius * 1.32f),
            size = Size(radius * 2.64f, radius * 2.64f),
            style = Stroke(width = 4.5f, cap = StrokeCap.Round)
        )
    }

    when (target.kind) {
        ArTargetKind.SCOUT_DRONE -> {
            // Rotating gimbal arcs + twin energy wings
            rotate(degrees = timeSec * 55f, pivot = center) {
                drawArc(
                    color = mainColor.copy(alpha = 0.9f),
                    startAngle = 20f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2f, radius * 2f),
                    style = Stroke(width = 4f, cap = StrokeCap.Round)
                )
                drawArc(
                    color = mainColor.copy(alpha = 0.9f),
                    startAngle = 200f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2f, radius * 2f),
                    style = Stroke(width = 4f, cap = StrokeCap.Round)
                )
            }
            // Side stabilizer blades
            drawLine(
                color = mainColor,
                start = Offset(center.x - radius * 1.15f, center.y),
                end = Offset(center.x - radius * 0.55f, center.y),
                strokeWidth = 6f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = mainColor,
                start = Offset(center.x + radius * 0.55f, center.y),
                end = Offset(center.x + radius * 1.15f, center.y),
                strokeWidth = 6f,
                cap = StrokeCap.Round
            )
            // Core chassis + weak spot eye
            drawCircle(color = Color(0xFF071324), radius = radius * 0.60f, center = center)
            drawCircle(color = mainColor, radius = radius * 0.60f, center = center, style = Stroke(width = 3.5f))
            drawCircle(color = if (target.attackProgress > 0.65f) ArNeonRed else Color.White, radius = radius * 0.25f, center = center)
        }

        ArTargetKind.ARMOR_DRONE -> {
            drawPolygon(center, radius * 0.92f, sides = 6, color = Color(0xFF150A24), rotationDeg = 30f, filled = true)
            drawPolygon(center, radius * 0.92f, sides = 6, color = mainColor, rotationDeg = 30f, filled = false, stroke = 4.5f)
            rotate(degrees = -timeSec * 36f, pivot = center) {
                drawPolygon(center, radius * 0.58f, sides = 6, color = ArNeonCyan.copy(alpha = 0.85f), rotationDeg = 0f, filled = false, stroke = 2.6f)
            }
            drawCircle(color = if (isFlashing) Color.White else ArNeonGold, radius = radius * 0.24f, center = center)
        }

        ArTargetKind.CRYSTAL_NODE -> {
            val diamond = Path().apply {
                moveTo(center.x, center.y - radius)
                lineTo(center.x + radius * 0.62f, center.y)
                lineTo(center.x, center.y + radius)
                lineTo(center.x - radius * 0.62f, center.y)
                close()
            }
            drawPath(diamond, color = mainColor.copy(alpha = 0.45f))
            drawPath(diamond, color = mainColor, style = Stroke(width = 3.8f))
            drawCircle(color = Color.White, radius = radius * 0.20f, center = center)
        }

        ArTargetKind.BOSS_CORE -> {
            rotate(degrees = timeSec * 40f, pivot = center) {
                drawPolygon(center, radius * 1.05f, sides = 8, color = mainColor.copy(alpha = 0.9f), rotationDeg = 0f, filled = false, stroke = 5.5f)
                for (i in 0 until 4) {
                    val a = i * (PI / 2.0)
                    val sat = Offset(
                        center.x + cos(a).toFloat() * radius * 1.25f,
                        center.y + sin(a).toFloat() * radius * 1.25f
                    )
                    drawCircle(color = ArNeonMagenta, radius = radius * 0.16f, center = sat)
                }
            }
            rotate(degrees = -timeSec * 65f, pivot = center) {
                drawPolygon(center, radius * 0.72f, sides = 4, color = ArNeonCyan, rotationDeg = 45f, filled = false, stroke = 3.8f)
            }
            drawCircle(color = Color(0xFF1F0B1E), radius = radius * 0.46f, center = center)
            drawCircle(color = ArNeonRed, radius = radius * 0.30f + sin(timeSec * 8f) * 3f, center = center)
            drawCircle(color = Color.White, radius = radius * 0.14f, center = center)
        }

        ArTargetKind.MEDKIT_ORB -> {
            drawCircle(color = ArNeonGreen.copy(alpha = 0.28f), radius = radius * 0.85f, center = center)
            drawCircle(color = ArNeonGreen, radius = radius * 0.85f, center = center, style = Stroke(width = 3.5f))
            val arm = radius * 0.42f
            drawLine(Color.White, Offset(center.x - arm, center.y), Offset(center.x + arm, center.y), strokeWidth = 7f, cap = StrokeCap.Round)
            drawLine(Color.White, Offset(center.x, center.y - arm), Offset(center.x, center.y + arm), strokeWidth = 7f, cap = StrokeCap.Round)
        }

        ArTargetKind.OVERCHARGE_ORB -> {
            drawCircle(color = ArNeonGold.copy(alpha = 0.26f), radius = radius * 0.85f, center = center)
            drawCircle(color = ArNeonGold, radius = radius * 0.85f, center = center, style = Stroke(width = 3.5f))
            val bolt = Path().apply {
                moveTo(center.x + radius * 0.12f, center.y - radius * 0.48f)
                lineTo(center.x - radius * 0.24f, center.y + radius * 0.04f)
                lineTo(center.x + radius * 0.06f, center.y + radius * 0.04f)
                lineTo(center.x - radius * 0.14f, center.y + radius * 0.48f)
            }
            drawPath(bolt, color = Color.White, style = Stroke(width = 5f, cap = StrokeCap.Round))
        }
    }

    // Active energy shield dome on armored targets
    if (target.hasShield) {
        drawCircle(
            color = ArNeonCyan.copy(alpha = 0.55f),
            radius = radius * 1.18f,
            center = center,
            style = Stroke(width = 3f)
        )
    }

    // Compact floating HP bar when damaged (or always on Boss)
    if (target.hp < target.maxHp || target.kind == ArTargetKind.BOSS_CORE) {
        val frac = (target.hp.toFloat() / target.maxHp.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        val barW = radius * 1.55f
        val barH = 7f
        val topLeft = Offset(center.x - barW * 0.5f, center.y - radius - 20f)
        drawRect(color = Color.Black.copy(alpha = 0.65f), topLeft = topLeft, size = Size(barW, barH))
        drawRect(
            color = if (frac > 0.4f) mainColor else ArNeonRed,
            topLeft = topLeft,
            size = Size(barW * frac, barH)
        )
    }
}

private fun DrawScope.drawOpponentBeacon(
    enemy: ArPlayerState,
    center: Offset,
    radius: Float,
    timeSec: Float,
    textMeasurer: TextMeasurer
) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(ArNeonRed.copy(alpha = 0.4f), Color.Transparent),
            center = center,
            radius = radius * 1.7f
        ),
        radius = radius * 1.7f,
        center = center
    )
    rotate(degrees = timeSec * 45f, pivot = center) {
        drawPolygon(center, radius, sides = 6, color = ArNeonRed, rotationDeg = 0f, filled = false, stroke = 4.5f)
    }
    if (enemy.isShieldActive) {
        drawCircle(
            color = ArNeonCyan.copy(alpha = 0.72f),
            radius = radius * 1.25f,
            center = center,
            style = Stroke(width = 4f)
        )
    }
    drawCircle(color = Color(0xFF280712), radius = radius * 0.56f, center = center)
    drawCircle(color = ArNeonGold, radius = radius * 0.24f, center = center)

    val hpFrac = (enemy.hp.toFloat() / enemy.maxHp.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
    val barW = radius * 1.7f
    val barTop = Offset(center.x - barW * 0.5f, center.y - radius - 20f)
    drawRect(Color.Black.copy(alpha = 0.7f), topLeft = barTop, size = Size(barW, 8f))
    drawRect(ArNeonRed, topLeft = barTop, size = Size(barW * hpFrac, 8f))

    val label = textMeasurer.measure(
        text = enemy.name.take(14),
        style = TextStyle(color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    )
    drawText(
        textLayoutResult = label,
        topLeft = Offset(center.x - label.size.width * 0.5f, center.y + radius + 8f)
    )
}

private fun DrawScope.drawOffscreenIndicator(
    center: Offset,
    width: Float,
    height: Float,
    angleRad: Float,
    color: Color,
    isHighPriority: Boolean
) {
    val rx = width * 0.41f
    val ry = height * 0.34f
    val pos = Offset(
        x = center.x + cos(angleRad) * rx,
        y = center.y + sin(angleRad) * ry
    )
    val tipLen = if (isHighPriority) 22f else 15f
    val pTip = Offset(pos.x + cos(angleRad) * tipLen, pos.y + sin(angleRad) * tipLen)
    val pLeft = Offset(pos.x + cos(angleRad + 2.3f) * tipLen * 0.85f, pos.y + sin(angleRad + 2.3f) * tipLen * 0.85f)
    val pRight = Offset(pos.x + cos(angleRad - 2.3f) * tipLen * 0.85f, pos.y + sin(angleRad - 2.3f) * tipLen * 0.85f)
    val path = Path().apply {
        moveTo(pTip.x, pTip.y)
        lineTo(pLeft.x, pLeft.y)
        lineTo(pRight.x, pRight.y)
        close()
    }
    drawPath(path, color = color.copy(alpha = if (isHighPriority) 0.92f else 0.72f))
}

private fun DrawScope.drawArReticle(
    center: Offset,
    accent: Color,
    isLocked: Boolean,
    recoilPulse: Float,
    hitMarkerPulse: Float,
    animTimeSec: Float
) {
    val baseR = 36f + recoilPulse * 14f - (if (isLocked) 6f else 0f)
    val ringColor = if (isLocked) accent else Color.White.copy(alpha = 0.85f)

    // Outer subtle tracking circle
    drawCircle(
        color = ringColor.copy(alpha = 0.38f),
        radius = baseR * 1.38f,
        center = center,
        style = Stroke(width = 1.8f)
    )

    // 4 tactical crosshair arcs
    val sweep = 42f
    for (i in 0 until 4) {
        val start = i * 90f + (if (isLocked) 24f + sin(animTimeSec * 8f) * 4f else 24f)
        drawArc(
            color = ringColor,
            startAngle = start,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = Offset(center.x - baseR, center.y - baseR),
            size = Size(baseR * 2f, baseR * 2f),
            style = Stroke(width = if (isLocked) 4.2f else 3f, cap = StrokeCap.Round)
        )
    }

    // Center lock diamond dot
    if (isLocked) {
        rotate(degrees = 45f, pivot = center) {
            drawRect(
                color = accent,
                topLeft = Offset(center.x - 8f, center.y - 8f),
                size = Size(16f, 16f),
                style = Stroke(width = 2.6f)
            )
        }
    }
    drawCircle(color = accent, radius = 4.2f, center = center)

    // Crisp X hit-marker confirmation flash
    if (hitMarkerPulse > 0.05f) {
        val inner = 12f
        val outer = 28f + (1f - hitMarkerPulse) * 10f
        val c = accent.copy(alpha = hitMarkerPulse)
        val dirs = listOf(1f to 1f, -1f to 1f, -1f to -1f, 1f to -1f)
        dirs.forEach { (dx, dy) ->
            drawLine(
                color = c,
                start = Offset(center.x + dx * inner, center.y + dy * inner),
                end = Offset(center.x + dx * outer, center.y + dy * outer),
                strokeWidth = 4f,
                cap = StrokeCap.Round
            )
        }
    }
}

private fun DrawScope.drawPolygon(
    center: Offset,
    radius: Float,
    sides: Int,
    color: Color,
    rotationDeg: Float,
    filled: Boolean,
    stroke: Float = 3f
) {
    val path = Path()
    for (i in 0 until sides) {
        val angle = ((i * 360f / sides) + rotationDeg) * (PI / 180.0)
        val x = center.x + cos(angle).toFloat() * radius
        val y = center.y + sin(angle).toFloat() * radius
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    if (filled) drawPath(path, color) else drawPath(path, color, style = Stroke(width = stroke))
}

@Composable
internal fun ArMiniRadarCompass(
    state: LightWarsState,
    localPeerId: String,
    aimAzimuthDeg: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val r = min(size.width, size.height) * 0.48f
        val c = Offset(size.width * 0.5f, size.height * 0.5f)
        drawCircle(color = ArHudBg, radius = r, center = c)
        drawCircle(color = ArNeonCyan.copy(alpha = 0.55f), radius = r, center = c, style = Stroke(width = 2f))
        drawCircle(color = ArNeonCyan.copy(alpha = 0.22f), radius = r * 0.55f, center = c, style = Stroke(width = 1.2f))

        // Player FOV cone pointing straight up
        val conePath = Path().apply {
            moveTo(c.x, c.y)
            lineTo(c.x - r * 0.48f, c.y - r * 0.86f)
            lineTo(c.x + r * 0.48f, c.y - r * 0.86f)
            close()
        }
        drawPath(conePath, color = ArNeonCyan.copy(alpha = 0.22f))

        // Targets relative to player's current facing azimuth
        for (t in state.targets) {
            val relDeg = LightWarsArMath.signedAngleDiff(aimAzimuthDeg, t.azimuthDeg)
            val rad = (relDeg - 90f) * (PI / 180.0)
            val distNorm = (t.distanceM / 15f).coerceIn(0.24f, 0.88f)
            val blip = Offset(c.x + cos(rad).toFloat() * r * distNorm, c.y + sin(rad).toFloat() * r * distNorm)
            val blipColor = when (t.kind) {
                ArTargetKind.BOSS_CORE -> ArNeonGold
                ArTargetKind.MEDKIT_ORB -> ArNeonGreen
                ArTargetKind.CRYSTAL_NODE -> ArNeonMagenta
                else -> ArNeonCyan
            }
            drawCircle(color = blipColor, radius = if (t.kind == ArTargetKind.BOSS_CORE) 5.5f else 3.6f, center = blip)
        }

        // Multiplayer opponent blips
        if (state.mode == ArGameMode.MULTIPLAYER_ARENA) {
            state.players.filter { it.peerId != localPeerId && it.hp > 0 }.forEach { enemy ->
                val relDeg = LightWarsArMath.signedAngleDiff(aimAzimuthDeg, enemy.beaconAzimuthDeg)
                val rad = (relDeg - 90f) * (PI / 180.0)
                val blip = Offset(c.x + cos(rad).toFloat() * r * 0.72f, c.y + sin(rad).toFloat() * r * 0.72f)
                drawCircle(color = ArNeonRed, radius = 4.8f, center = blip)
            }
        }

        drawCircle(color = Color.White, radius = 3.2f, center = c)
    }
}
