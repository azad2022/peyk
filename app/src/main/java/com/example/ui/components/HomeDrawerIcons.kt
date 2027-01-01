package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Semantic, full-color 24.dp vector icons for the side navigation drawer.
 * Designed to harmonize with the official green Cafe Bazaar basket icon (`ic_cafe_bazaar`)
 * while giving Games and Plugins distinct sculpted 3D depth within the exact same 24.dp bounds.
 */

@Composable
fun DrawerBookmarkIcon(
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Soft drop shadow
        val shadow = Path().apply {
            moveTo(w * 0.24f, h * 0.14f)
            lineTo(w * 0.76f, h * 0.14f)
            quadraticTo(w * 0.82f, h * 0.14f, w * 0.82f, h * 0.22f)
            lineTo(w * 0.82f, h * 0.90f)
            lineTo(w * 0.50f, h * 0.72f)
            lineTo(w * 0.18f, h * 0.90f)
            lineTo(w * 0.18f, h * 0.22f)
            quadraticTo(w * 0.18f, h * 0.14f, w * 0.24f, h * 0.14f)
            close()
        }
        drawPath(shadow, color = Color(0xFF0D47A1).copy(alpha = 0.28f))

        // Main cobalt-azure bookmark ribbon
        val ribbon = Path().apply {
            moveTo(w * 0.24f, h * 0.08f)
            lineTo(w * 0.76f, h * 0.08f)
            quadraticTo(w * 0.82f, h * 0.08f, w * 0.82f, h * 0.16f)
            lineTo(w * 0.82f, h * 0.86f)
            lineTo(w * 0.50f, h * 0.67f)
            lineTo(w * 0.18f, h * 0.86f)
            lineTo(w * 0.18f, h * 0.16f)
            quadraticTo(w * 0.18f, h * 0.08f, w * 0.24f, h * 0.08f)
            close()
        }
        drawPath(
            path = ribbon,
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF42A5F5), Color(0xFF1E88E5), Color(0xFF1565C0))
            )
        )

        // Subtle inner shine bevel
        drawLine(
            color = Color.White.copy(alpha = 0.48f),
            start = Offset(w * 0.28f, h * 0.15f),
            end = Offset(w * 0.72f, h * 0.15f),
            strokeWidth = w * 0.055f,
            cap = StrokeCap.Round
        )

        // Crisp golden star center emblem
        drawStarBadge(
            cx = w * 0.50f,
            cy = h * 0.39f,
            outerR = w * 0.145f,
            innerR = w * 0.068f,
            color = Color(0xFFFFE082)
        )
    }
}

@Composable
fun DrawerRadarIcon(
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val c = Offset(w * 0.5f, h * 0.5f)
        val r = w * 0.43f

        // Soft glowing disc background
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF26C6DA).copy(alpha = if (isDark) 0.28f else 0.20f),
                    Color(0xFF00838F).copy(alpha = if (isDark) 0.10f else 0.08f),
                    Color.Transparent
                ),
                center = c,
                radius = r * 1.12f
            ),
            radius = r * 1.05f,
            center = c
        )

        // Sweep wedge
        val wedge = Path().apply {
            moveTo(c.x, c.y)
            arcTo(
                rect = Rect(c.x - r * 0.88f, c.y - r * 0.88f, c.x + r * 0.88f, c.y + r * 0.88f),
                startAngleDegrees = -78f,
                sweepAngleDegrees = 58f,
                forceMoveTo = false
            )
            close()
        }
        drawPath(
            path = wedge,
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF26C6DA).copy(alpha = 0.65f),
                    Color(0xFF00ACC1).copy(alpha = 0.22f)
                ),
                center = c,
                radius = r * 0.9f
            )
        )

        // Outer concentric cyan ring
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF26C6DA), Color(0xFF00838F))
            ),
            radius = r * 0.88f,
            center = c,
            style = Stroke(width = w * 0.085f)
        )

        // Middle ring
        drawCircle(
            color = Color(0xFF00ACC1).copy(alpha = 0.85f),
            radius = r * 0.54f,
            center = c,
            style = Stroke(width = w * 0.07f)
        )

        // Sweep needle
        drawLine(
            color = Color(0xFF00E5FF),
            start = c,
            end = Offset(
                c.x + cos(-24.0 * PI / 180.0).toFloat() * r * 0.82f,
                c.y + sin(-24.0 * PI / 180.0).toFloat() * r * 0.82f
            ),
            strokeWidth = w * 0.075f,
            cap = StrokeCap.Round
        )

        // Nearby peer dot
        drawCircle(
            color = Color(0xFF00E676),
            radius = w * 0.085f,
            center = Offset(c.x + r * 0.34f, c.y - r * 0.44f)
        )
        drawCircle(
            color = Color.White,
            radius = w * 0.032f,
            center = Offset(c.x + r * 0.32f, c.y - r * 0.46f)
        )

        // Center beacon core
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF80DEEA), Color(0xFF00838F)),
                center = Offset(c.x - w * 0.02f, c.y - h * 0.02f),
                radius = w * 0.14f
            ),
            radius = w * 0.125f,
            center = c
        )
    }
}

@Composable
fun DrawerSettingsIcon(
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val c = Offset(w * 0.5f, h * 0.5f)
        val outerR = w * 0.44f
        val innerR = w * 0.32f
        val toothCount = 8

        val gearPath = Path()
        for (i in 0 until toothCount) {
            val baseAngle = (i.toDouble() / toothCount) * 2.0 * PI
            val step = (2.0 * PI) / toothCount
            val a1 = baseAngle - step * 0.24
            val a2 = baseAngle - step * 0.14
            val a3 = baseAngle + step * 0.14
            val a4 = baseAngle + step * 0.24
            val p1 = Offset(c.x + cos(a1).toFloat() * innerR, c.y + sin(a1).toFloat() * innerR)
            val p2 = Offset(c.x + cos(a2).toFloat() * outerR, c.y + sin(a2).toFloat() * outerR)
            val p3 = Offset(c.x + cos(a3).toFloat() * outerR, c.y + sin(a3).toFloat() * outerR)
            val p4 = Offset(c.x + cos(a4).toFloat() * innerR, c.y + sin(a4).toFloat() * innerR)
            if (i == 0) gearPath.moveTo(p1.x, p1.y) else gearPath.lineTo(p1.x, p1.y)
            gearPath.lineTo(p2.x, p2.y)
            gearPath.lineTo(p3.x, p3.y)
            gearPath.lineTo(p4.x, p4.y)
        }
        gearPath.close()

        // Main steel-indigo gradient gear
        drawPath(
            path = gearPath,
            brush = Brush.linearGradient(
                colors = if (isDark) {
                    listOf(Color(0xFFB0BEC5), Color(0xFF607D8B), Color(0xFF455A64))
                } else {
                    listOf(Color(0xFF78909C), Color(0xFF546E7A), Color(0xFF37474F))
                },
                start = Offset(0f, 0f),
                end = Offset(w, h)
            )
        )

        // Inner bevel ring
        drawCircle(
            color = Color.White.copy(alpha = 0.25f),
            radius = w * 0.25f,
            center = c,
            style = Stroke(width = w * 0.055f)
        )

        // Hollow core matching drawer surface contrast
        drawCircle(
            brush = Brush.radialGradient(
                colors = if (isDark) {
                    listOf(Color(0xFF1E293B), Color(0xFF0F172A))
                } else {
                    listOf(Color(0xFFE2E8F0), Color(0xFFCBD5E1))
                },
                center = c,
                radius = w * 0.16f
            ),
            radius = w * 0.155f,
            center = c
        )

        // Accent core ring
        drawCircle(
            color = if (isDark) Color(0xFF90CAF9) else Color(0xFF455A64),
            radius = w * 0.155f,
            center = c,
            style = Stroke(width = w * 0.045f)
        )
    }
}

/**
 * Animated colored 3D glossy gamepad icon — strictly constrained to the exact 24.dp menu slot.
 * Features continuous floating levitation, dynamic 3D extrusion shift as it tilts,
 * grounded reactive shadow, sweeping gloss sheen, and twinkling jewel ABXY buttons.
 */
@Composable
fun DrawerGames3DIcon(
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "games_3d_icon")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "games_3d_phase"
    )
    val buttonPulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "games_3d_buttons"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        val bob = sin(phase) * h * 0.042f           // Floating vertical levitation
        val tiltDeg = sin(phase * 0.5f) * 5.5f      // Gentle 3D rocking angle
        val extrudeX = cos(phase) * w * 0.030f      // Shifting 3D bevel parallax X
        val extrudeY = h * 0.068f + sin(phase) * h * 0.012f
        val shadowScale = 1f + sin(phase) * 0.12f   // Shadow reacts inversely to height
        val shadowAlpha = (0.30f - sin(phase) * 0.07f).coerceIn(0.16f, 0.38f)

        // Contact drop shadow anchored inside the 24.dp box
        val shW = w * 0.78f * shadowScale
        val shH = h * 0.16f * (0.94f + sin(phase) * 0.06f)
        drawOval(
            color = Color(0xFF311B92).copy(alpha = shadowAlpha),
            topLeft = Offset((w - shW) * 0.5f, h * 0.80f - shH * 0.5f),
            size = Size(shW, shH)
        )

        withTransform({
            translate(left = 0f, top = bob)
            rotate(degrees = tiltDeg, pivot = Offset(w * 0.5f, h * 0.48f))
        }) {
            // Helper to build the sculpted gamepad contour shifted by (dx, dy)
            fun gamepadPath(dx: Float, dy: Float): Path = Path().apply {
                moveTo(w * 0.21f + dx, h * 0.24f + dy)
                lineTo(w * 0.79f + dx, h * 0.24f + dy)
                cubicTo(
                    w * 0.92f + dx, h * 0.24f + dy,
                    w * 0.95f + dx, h * 0.51f + dy,
                    w * 0.87f + dx, h * 0.69f + dy
                )
                cubicTo(
                    w * 0.83f + dx, h * 0.78f + dy,
                    w * 0.73f + dx, h * 0.78f + dy,
                    w * 0.67f + dx, h * 0.67f + dy
                )
                lineTo(w * 0.61f + dx, h * 0.57f + dy)
                lineTo(w * 0.39f + dx, h * 0.57f + dy)
                lineTo(w * 0.33f + dx, h * 0.67f + dy)
                cubicTo(
                    w * 0.27f + dx, h * 0.78f + dy,
                    w * 0.17f + dx, h * 0.78f + dy,
                    w * 0.13f + dx, h * 0.69f + dy
                )
                cubicTo(
                    w * 0.05f + dx, h * 0.51f + dy,
                    w * 0.08f + dx, h * 0.24f + dy,
                    w * 0.21f + dx, h * 0.24f + dy
                )
                close()
            }

            // Rear shoulder bumpers moving slightly behind the face for parallax
            val bumperDx = extrudeX * 0.55f
            val bumperDy = -h * 0.045f + extrudeY * 0.2f
            drawRoundRect(
                color = Color(0xFF4527A0),
                topLeft = Offset(w * 0.17f + bumperDx, h * 0.21f + bumperDy),
                size = Size(w * 0.21f, h * 0.11f),
                cornerRadius = CornerRadius(w * 0.055f, w * 0.055f)
            )
            drawRoundRect(
                color = Color(0xFF4527A0),
                topLeft = Offset(w * 0.62f + bumperDx, h * 0.21f + bumperDy),
                size = Size(w * 0.21f, h * 0.11f),
                cornerRadius = CornerRadius(w * 0.055f, w * 0.055f)
            )

            // Lower 3D extruded gamepad shell (parallax-shifted opposite light)
            drawPath(
                path = gamepadPath(dx = extrudeX, dy = extrudeY),
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF4C1D95), Color(0xFF281270))
                )
            )

            // Subtle mid-extrusion bevel edge for solid plastic thickness
            drawPath(
                path = gamepadPath(dx = extrudeX * 0.5f, dy = extrudeY * 0.5f),
                color = Color(0xFF5B21B6)
            )

            // Upper sculpted 3D glossy face shell
            val topShell = gamepadPath(dx = 0f, dy = 0f)
            drawPath(
                path = topShell,
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFFC4B5FD), Color(0xFF7C3AED), Color(0xFF5B21B6)),
                    start = Offset(w * 0.15f + extrudeX * 1.4f, h * 0.18f),
                    end = Offset(w * 0.85f, h * 0.78f)
                )
            )

            // Animated sweeping gloss glint along top ridge
            val sheenFrac = (sin(phase) * 0.5f + 0.5f)
            val sheenStart = w * (0.20f + sheenFrac * 0.28f)
            val sheenEnd = (sheenStart + w * 0.28f).coerceAtMost(w * 0.78f)
            drawLine(
                color = Color.White.copy(alpha = 0.58f),
                start = Offset(sheenStart, h * 0.285f),
                end = Offset(sheenEnd, h * 0.285f),
                strokeWidth = w * 0.050f,
                cap = StrokeCap.Round
            )
            // Soft base rim reflection
            drawLine(
                color = Color.White.copy(alpha = 0.24f),
                start = Offset(w * 0.22f, h * 0.285f),
                end = Offset(w * 0.78f, h * 0.285f),
                strokeWidth = w * 0.036f,
                cap = StrokeCap.Round
            )

            // 3D Raised D-Pad (left side, slight parallax offset)
            val padDx = -extrudeX * 0.35f
            drawRoundRect(
                color = Color(0xFF2E1065).copy(alpha = 0.60f),
                topLeft = Offset(w * 0.258f + padDx, h * 0.358f),
                size = Size(w * 0.085f, h * 0.205f),
                cornerRadius = CornerRadius(w * 0.024f, w * 0.024f)
            )
            drawRoundRect(
                color = Color(0xFF2E1065).copy(alpha = 0.60f),
                topLeft = Offset(w * 0.193f + padDx, h * 0.422f),
                size = Size(w * 0.212f, h * 0.082f),
                cornerRadius = CornerRadius(w * 0.024f, w * 0.024f)
            )
            drawRoundRect(
                color = Color(0xFFF8FAFC),
                topLeft = Offset(w * 0.253f + padDx, h * 0.335f),
                size = Size(w * 0.085f, h * 0.200f),
                cornerRadius = CornerRadius(w * 0.024f, w * 0.024f)
            )
            drawRoundRect(
                color = Color(0xFFF8FAFC),
                topLeft = Offset(w * 0.188f + padDx, h * 0.398f),
                size = Size(w * 0.212f, h * 0.078f),
                cornerRadius = CornerRadius(w * 0.024f, w * 0.024f)
            )

            // Jewel-toned 3D glossy ABXY buttons with animated sequential sparkle/press
            fun drawJewelButton(idx: Int, cx: Float, cy: Float, base: Color, highlight: Color) {
                val dist = kotlin.math.abs(buttonPulse - idx).let { d ->
                    minOf(d, 4f - d)
                }
                val glow = (1f - dist).coerceIn(0f, 1f)
                val pressDy = glow * h * 0.012f
                val btnR = w * (0.054f + glow * 0.011f)
                val bx = cx + padDx
                val by = cy + pressDy
                drawCircle(
                    color = Color(0xFF1E1B4B).copy(alpha = 0.55f),
                    radius = w * 0.056f,
                    center = Offset(bx, cy + h * 0.020f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(if (glow > 0.3f) Color.White else highlight, base),
                        center = Offset(bx - w * 0.015f, by - h * 0.015f),
                        radius = btnR * 1.25f
                    ),
                    radius = btnR,
                    center = Offset(bx, by)
                )
            }
            drawJewelButton(0, w * 0.70f, h * 0.355f, Color(0xFF10B981), Color(0xFFA7F3D0)) // Green
            drawJewelButton(1, w * 0.78f, h * 0.435f, Color(0xFFEF4444), Color(0xFFFECACA)) // Red
            drawJewelButton(2, w * 0.70f, h * 0.515f, Color(0xFF38BDF8), Color(0xFFBAE6FD)) // Blue
            drawJewelButton(3, w * 0.62f, h * 0.435f, Color(0xFFF59E0B), Color(0xFFFDE68A)) // Amber
        }
    }
}

/**
 * Animated colored 3D rotating interlocking plugin cube — strictly constrained to the exact 24.dp menu slot.
 * Renders a genuine 3D yaw/pitch projected cube with painter-sorted visible faces, directional shading,
 * floating contact shadow, and a breathing snap-in top stud + glowing connector beacon.
 */
@Composable
fun DrawerPlugins3DIcon(
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "plugins_3d_icon")
    val spinAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "plugins_3d_spin"
    )
    val studLift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "plugins_3d_stud"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f

        // Smooth continuous Y-axis rotation viewed from slightly above with gentle levitation bob
        val yaw = spinAngle
        val pitch = 0.56f + sin(spinAngle) * 0.06f
        val bob = sin(spinAngle * 2f) * h * 0.028f
        val scale = w * 0.220f
        val cy = h * 0.495f + bob

        val cosY = cos(yaw)
        val sinY = sin(yaw)
        val cosP = cos(pitch)
        val sinP = sin(pitch)

        // Reactive contact shadow below the rotating 3D cube
        val shFactor = 0.88f + cos(spinAngle * 2f) * 0.10f
        val shW = w * 0.58f * shFactor
        val shH = h * 0.12f * shFactor
        drawOval(
            color = Color(0xFFBF360C).copy(alpha = (0.30f - sin(spinAngle * 2f) * 0.06f).coerceIn(0.18f, 0.36f)),
            topLeft = Offset((w - shW) * 0.5f, h * 0.88f - shH * 0.5f),
            size = Size(shW, shH)
        )

        data class Vec3(val x: Float, val y: Float, val z: Float)

        fun project(v: Vec3): Offset {
            // Rotate around Y (yaw)
            val rx = v.x * cosY + v.z * sinY
            val rz = -v.x * sinY + v.z * cosY
            // Pitch camera downward (negative z = closer to viewer, +y tilts toward viewer)
            val ry = v.y * cosP + rz * sinP
            val pz = -v.y * sinP + rz * cosP
            // Subtle perspective foreshortening
            val persp = 4.8f / (4.8f + pz)
            return Offset(cx + rx * scale * persp, cy - ry * scale * persp)
        }

        fun rotatedNormal(n: Vec3): Vec3 {
            val rx = n.x * cosY + n.z * sinY
            val rz = -n.x * sinY + n.z * cosY
            val ry = n.y * cosP + rz * sinP
            val pz = -n.y * sinP + rz * cosP
            return Vec3(rx, ry, pz)
        }

        val verts = arrayOf(
            Vec3(-1f, -1f, -1f), // 0
            Vec3(1f, -1f, -1f),  // 1
            Vec3(1f, 1f, -1f),   // 2
            Vec3(-1f, 1f, -1f),  // 3
            Vec3(-1f, -1f, 1f),  // 4
            Vec3(1f, -1f, 1f),   // 5
            Vec3(1f, 1f, 1f),    // 6
            Vec3(-1f, 1f, 1f)    // 7
        )

        data class Face(
            val idx: IntArray,
            val normal: Vec3,
            val topColor: Color,
            val bottomColor: Color,
            val hasPeg: Boolean = false,
            val hasPort: Boolean = false
        )

        val faces = listOf(
            Face(intArrayOf(3, 2, 6, 7), Vec3(0f, 1f, 0f), Color(0xFFFFE57F), Color(0xFFF59E0B)),                         // Top
            Face(intArrayOf(4, 5, 6, 7), Vec3(0f, 0f, 1f), Color(0xFFFB8C00), Color(0xFFD97706), hasPeg = true),          // Front
            Face(intArrayOf(1, 0, 3, 2), Vec3(0f, 0f, -1f), Color(0xFFEA580C), Color(0xFFC2410C), hasPort = true),        // Back
            Face(intArrayOf(5, 1, 2, 6), Vec3(1f, 0f, 0f), Color(0xFFF97316), Color(0xFFC2410C), hasPort = true),         // Right
            Face(intArrayOf(0, 4, 7, 3), Vec3(-1f, 0f, 0f), Color(0xFFFFA726), Color(0xFFE65100), hasPeg = true),         // Left
            Face(intArrayOf(0, 1, 5, 4), Vec3(0f, -1f, 0f), Color(0xFF9A3412), Color(0xFF7C2D12))                         // Bottom
        )

        // Normalized directional light from upper-left front
        val lightDir = Vec3(-0.42f, 0.78f, -0.46f)
        fun blendColor(a: Color, b: Color, t: Float): Color {
            val k = t.coerceIn(0f, 1f)
            return Color(
                red = a.red + (b.red - a.red) * k,
                green = a.green + (b.green - a.green) * k,
                blue = a.blue + (b.blue - a.blue) * k,
                alpha = 1f
            )
        }

        // Back-face cull and depth-sort visible faces (painter's algorithm)
        val visible = faces.mapNotNull { f ->
            val rn = rotatedNormal(f.normal)
            if (rn.z >= 0.02f) return@mapNotNull null // facing away
            Triple(f, rn, rn.z)
        }.sortedByDescending { it.third }

        visible.forEach { (face, rn, _) ->
            val pts = face.idx.map { project(verts[it]) }
            val path = Path().apply {
                moveTo(pts[0].x, pts[0].y)
                lineTo(pts[1].x, pts[1].y)
                lineTo(pts[2].x, pts[2].y)
                lineTo(pts[3].x, pts[3].y)
                close()
            }

            // Soft Lambertian lighting modulation
            val dot = (rn.x * lightDir.x + rn.y * lightDir.y + rn.z * lightDir.z).coerceIn(-1f, 1f)
            val shade = ((dot + 1f) * 0.5f)
            val litTop = blendColor(face.bottomColor, face.topColor, 0.45f + shade * 0.55f)
            val litBot = blendColor(Color(0xFF9A3412), face.bottomColor, 0.45f + shade * 0.55f)

            drawPath(
                path = path,
                brush = Brush.linearGradient(
                    colors = listOf(litTop, litBot),
                    start = pts[0],
                    end = pts[2]
                )
            )
            drawPath(
                path = path,
                color = Color(0xFFFFF8E1).copy(alpha = 0.42f),
                style = Stroke(width = w * 0.028f, join = StrokeJoin.Round)
            )

            // Face center for modular plugin pegs/ports
            val fCenter = Offset(
                (pts[0].x + pts[1].x + pts[2].x + pts[3].x) * 0.25f,
                (pts[0].y + pts[1].y + pts[2].y + pts[3].y) * 0.25f
            )
            val faceSize = (kotlin.math.hypot(pts[1].x - pts[0].x, pts[1].y - pts[0].y) +
                kotlin.math.hypot(pts[2].x - pts[1].x, pts[2].y - pts[1].y)) * 0.5f

            if (face.hasPeg && rn.z < -0.18f) {
                val pegR = (faceSize * 0.20f).coerceAtLeast(1f)
                val popOffset = Offset(rn.x * w * 0.026f, -rn.y * h * 0.026f)
                drawCircle(
                    color = Color(0xFF9A3412).copy(alpha = 0.48f),
                    radius = pegR * 1.05f,
                    center = fCenter
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFFFE0B2), Color(0xFFEA580C)),
                        center = fCenter + popOffset - Offset(pegR * 0.25f, pegR * 0.25f),
                        radius = pegR * 1.3f
                    ),
                    radius = pegR,
                    center = fCenter + popOffset
                )
            } else if (face.hasPort && rn.z < -0.18f) {
                val portR = (faceSize * 0.16f).coerceAtLeast(1f)
                val glowAlpha = 0.65f + studLift * 0.35f
                drawCircle(
                    color = Color(0xFFFFF8E1).copy(alpha = glowAlpha),
                    radius = portR * 1.08f,
                    center = fCenter
                )
                drawCircle(
                    color = Color(0xFF00BFA5),
                    radius = portR * 0.62f,
                    center = fCenter
                )
            }
        }

        // Floating 3D cylindrical interlocking stud snapping gently above top face
        val studHeightOffset = 0.08f + studLift * 0.24f
        val studShadowCenter = project(Vec3(0f, 1.01f, 0f))
        drawOval(
            color = Color(0xFFD97706).copy(alpha = (0.38f - studLift * 0.14f).coerceIn(0.16f, 0.42f)),
            topLeft = Offset(studShadowCenter.x - w * 0.11f, studShadowCenter.y - h * 0.055f),
            size = Size(w * 0.22f, h * 0.11f)
        )

        val studBasePts = Array(12) { i ->
            val a = (i / 12f) * (2.0 * PI).toFloat()
            project(Vec3(cos(a) * 0.44f, 1.0f + studHeightOffset, sin(a) * 0.44f))
        }
        val studTopPts = Array(12) { i ->
            val a = (i / 12f) * (2.0 * PI).toFloat()
            project(Vec3(cos(a) * 0.44f, 1.32f + studHeightOffset, sin(a) * 0.44f))
        }

        val studQuads = (0 until 12).map { i ->
            val midA = ((i + 0.5f) / 12f) * (2.0 * PI).toFloat()
            val sn = rotatedNormal(Vec3(cos(midA), 0f, sin(midA)))
            Pair(i, sn)
        }.filter { it.second.z < 0.12f }.sortedByDescending { it.second.z }

        studQuads.forEach { (i, sn) ->
            val j = (i + 1) % 12
            val side = Path().apply {
                moveTo(studBasePts[i].x, studBasePts[i].y)
                lineTo(studBasePts[j].x, studBasePts[j].y)
                lineTo(studTopPts[j].x, studTopPts[j].y)
                lineTo(studTopPts[i].x, studTopPts[i].y)
                close()
            }
            val shade = ((sn.x * -0.5f + sn.z * -0.5f) + 1f) * 0.5f
            drawPath(
                path = side,
                color = blendColor(Color(0xFFD97706), Color(0xFFFFD54F), shade)
            )
        }
        val studTopCap = Path().apply {
            moveTo(studTopPts[0].x, studTopPts[0].y)
            for (i in 1 until 12) lineTo(studTopPts[i].x, studTopPts[i].y)
            close()
        }
        val capCenter = project(Vec3(0f, 1.32f + studHeightOffset, 0f))
        drawPath(
            path = studTopCap,
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFFDE7), Color(0xFFFFCA28), Color(0xFFF59E0B)),
                center = Offset(capCenter.x - w * 0.03f, capCenter.y - h * 0.02f),
                radius = w * 0.16f
            )
        )
        drawPath(
            path = studTopCap,
            color = Color.White.copy(alpha = 0.65f),
            style = Stroke(width = w * 0.022f, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun DrawerGuideIcon(
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Hardcover crimson-rose book backing
        val cover = Path().apply {
            moveTo(w * 0.08f, h * 0.24f)
            quadraticTo(w * 0.30f, h * 0.16f, w * 0.50f, h * 0.28f)
            quadraticTo(w * 0.70f, h * 0.16f, w * 0.92f, h * 0.24f)
            lineTo(w * 0.92f, h * 0.80f)
            quadraticTo(w * 0.70f, h * 0.72f, w * 0.50f, h * 0.84f)
            quadraticTo(w * 0.30f, h * 0.72f, w * 0.08f, h * 0.80f)
            close()
        }
        drawPath(
            path = cover,
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFFF43F5E), Color(0xFFE11D48), Color(0xFF9F1239))
            )
        )

        // Left cream page
        val leftPage = Path().apply {
            moveTo(w * 0.14f, h * 0.21f)
            quadraticTo(w * 0.31f, h * 0.14f, w * 0.48f, h * 0.25f)
            lineTo(w * 0.48f, h * 0.73f)
            quadraticTo(w * 0.31f, h * 0.62f, w * 0.14f, h * 0.69f)
            close()
        }
        drawPath(
            path = leftPage,
            brush = Brush.horizontalGradient(
                colors = listOf(Color(0xFFFFFBEB), Color(0xFFFEF3C7))
            )
        )

        // Right cream page
        val rightPage = Path().apply {
            moveTo(w * 0.86f, h * 0.21f)
            quadraticTo(w * 0.69f, h * 0.14f, w * 0.52f, h * 0.25f)
            lineTo(w * 0.52f, h * 0.73f)
            quadraticTo(w * 0.69f, h * 0.62f, w * 0.86f, h * 0.69f)
            close()
        }
        drawPath(
            path = rightPage,
            brush = Brush.horizontalGradient(
                colors = listOf(Color(0xFFFDE68A), Color(0xFFFFFBEB))
            )
        )

        // Subtle text lines on pages
        val lineCol = Color(0xFFE11D48).copy(alpha = 0.42f)
        for (i in 0..2) {
            val y = h * (0.34f + i * 0.11f)
            drawLine(lineCol, Offset(w * 0.22f, y), Offset(w * 0.41f, y + h * 0.02f), strokeWidth = w * 0.036f, cap = StrokeCap.Round)
            drawLine(lineCol, Offset(w * 0.59f, y + h * 0.02f), Offset(w * 0.78f, y), strokeWidth = w * 0.036f, cap = StrokeCap.Round)
        }

        // Golden spine bookmark ribbon
        drawLine(
            color = Color(0xFFFBBF24),
            start = Offset(w * 0.50f, h * 0.24f),
            end = Offset(w * 0.50f, h * 0.88f),
            strokeWidth = w * 0.055f,
            cap = StrokeCap.Round
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStarBadge(
    cx: Float,
    cy: Float,
    outerR: Float,
    innerR: Float,
    color: Color
) {
    val path = Path()
    for (i in 0 until 10) {
        val angle = (-90.0 + i * 36.0) * PI / 180.0
        val r = if (i % 2 == 0) outerR else innerR
        val x = cx + cos(angle).toFloat() * r
        val y = cy + sin(angle).toFloat() * r
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path = path, color = color)
}
