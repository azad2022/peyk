package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.media.PROFILE_AVATAR_OUTPUT_SIZE
import com.example.media.computeAvatarCropTransform
import com.example.media.copyUriContentToFile
import com.example.media.cropTransformToSquareBitmap
import com.example.media.decodeBitmapForAvatarCrop
import com.example.ui.theme.LocalChatPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

sealed interface AvatarCropInput {
    data class FromUri(val uri: Uri) : AvatarCropInput
    data class FromFile(val file: File, val deleteSourceAfter: Boolean = true) : AvatarCropInput
}

/**
 * Interactive Telegram-style Circular Profile Cropper & High-Quality Exporter.
 * Supports pinch-to-zoom, slider zoom, drag panning, and 90-degree rotation,
 * exporting an 800x800 lossless PNG temp file for single-pass high-quality JPEG storage.
 */
@Composable
fun AvatarCropDialog(
    input: AvatarCropInput,
    onDismiss: () -> Unit,
    onCroppedFileReady: (File) -> Unit,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalChatPalette.current
    val scope = rememberCoroutineScope()

    var sourceBitmap by remember(input) { mutableStateOf<Bitmap?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    var zoom by remember(input) { mutableFloatStateOf(1f) }
    var panFracX by remember(input) { mutableFloatStateOf(0f) }
    var panFracY by remember(input) { mutableFloatStateOf(0f) }
    var rotationDegrees by remember(input) { mutableIntStateOf(0) }

    LaunchedEffect(input) {
        val loaded = withContext(Dispatchers.IO) {
            when (input) {
                is AvatarCropInput.FromUri -> {
                    val tmp = File(context.cacheDir, "tmp_crop_src_${System.currentTimeMillis()}")
                    try {
                        if (copyUriContentToFile(context, input.uri, tmp)) {
                            decodeBitmapForAvatarCrop(tmp)
                        } else {
                            null
                        }
                    } finally {
                        runCatching { tmp.delete() }
                    }
                }
                is AvatarCropInput.FromFile -> {
                    val bmp = decodeBitmapForAvatarCrop(input.file)
                    if (input.deleteSourceAfter) {
                        runCatching { input.file.delete() }
                    }
                    bmp
                }
            }
        }
        if (loaded == null) {
            onError("امکان باز کردن تصویر انتخاب‌شده وجود نداشت؛ فایل دیگری امتحان کنید.")
            onDismiss()
        } else {
            sourceBitmap = loaded
        }
    }

    DisposableEffect(sourceBitmap) {
        val bmpToClean = sourceBitmap
        onDispose {
            if (bmpToClean != null && !bmpToClean.isRecycled) {
                bmpToClean.recycle()
            }
        }
    }

    Dialog(
        onDismissRequest = {
            if (!isSaving) onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            color = Color(0xFF070B14),
            contentColor = Color.White,
            modifier = Modifier
                .fillMaxSize()
                .testTag("avatar_crop_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = { if (!isSaving) onDismiss() },
                        modifier = Modifier.testTag("avatar_crop_cancel")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "بستن",
                            tint = Color.White
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "تنظیم تصویر پروفایل",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = "بکشید یا زوم کنید • خروجی ۸۰۰×۸۰۰ با کیفیت بالا",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(
                            enabled = !isSaving && sourceBitmap != null,
                            onClick = {
                                rotationDegrees = (rotationDegrees + 90) % 360
                                panFracX = 0f
                                panFracY = 0f
                            },
                            modifier = Modifier.testTag("avatar_crop_rotate")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.RotateRight,
                                contentDescription = "چرخش ۹۰ درجه",
                                tint = Color.White
                            )
                        }
                        IconButton(
                            enabled = !isSaving && sourceBitmap != null,
                            onClick = {
                                zoom = 1f
                                panFracX = 0f
                                panFracY = 0f
                                rotationDegrees = 0
                            },
                            modifier = Modifier.testTag("avatar_crop_reset")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "بازنشانی کادر",
                                tint = Color.White
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                val bmp = sourceBitmap
                if (bmp == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = palette.accent)
                    }
                } else {
                    val paint = remember {
                        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
                    }
                    val drawMatrix = remember { Matrix() }
                    val cutoutPath = remember { Path() }
                    val ringStroke = with(LocalDensity.current) { Stroke(width = 2.dp.toPx()) }

                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF0F172A))
                            .clipToBounds()
                    ) {
                        val viewportPx = with(LocalDensity.current) { maxWidth.toPx() }
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(bmp, rotationDegrees, viewportPx) {
                                    detectTransformGestures { _, pan, gestureZoom, _ ->
                                        if (isSaving) return@detectTransformGestures
                                        val nextZoom = (zoom * gestureZoom).coerceIn(1f, 5f)
                                        val nextT = computeAvatarCropTransform(
                                            sourceWidth = bmp.width,
                                            sourceHeight = bmp.height,
                                            rotationDegrees = rotationDegrees,
                                            viewportSize = viewportPx,
                                            zoom = nextZoom,
                                            panFractionX = panFracX,
                                            panFractionY = panFracY
                                        )
                                        panFracX = if (nextT.maxShiftX > 0.5f) {
                                            ((nextT.clampedShiftX + pan.x) / nextT.maxShiftX).coerceIn(-1f, 1f)
                                        } else {
                                            0f
                                        }
                                        panFracY = if (nextT.maxShiftY > 0.5f) {
                                            ((nextT.clampedShiftY + pan.y) / nextT.maxShiftY).coerceIn(-1f, 1f)
                                        } else {
                                            0f
                                        }
                                        zoom = nextZoom
                                    }
                                }
                        ) {
                            if (bmp.isRecycled) return@Canvas
                            val side = minOf(size.width, size.height)
                            val transform = computeAvatarCropTransform(
                                sourceWidth = bmp.width,
                                sourceHeight = bmp.height,
                                rotationDegrees = rotationDegrees,
                                viewportSize = side,
                                zoom = zoom,
                                panFractionX = panFracX,
                                panFractionY = panFracY
                            )

                            drawMatrix.reset()
                            drawMatrix.postTranslate(-bmp.width * 0.5f, -bmp.height * 0.5f)
                            if (rotationDegrees != 0) {
                                drawMatrix.postRotate(rotationDegrees.toFloat())
                            }
                            drawMatrix.postScale(transform.scale, transform.scale)
                            drawMatrix.postTranslate(
                                size.width * 0.5f + transform.clampedShiftX,
                                size.height * 0.5f + transform.clampedShiftY
                            )

                            drawContext.canvas.nativeCanvas.drawBitmap(bmp, drawMatrix, paint)

                            // Circular viewfinder mask + rule-of-thirds guides
                            val radius = side * 0.485f
                            val center = Offset(size.width * 0.5f, size.height * 0.5f)
                            cutoutPath.reset()
                            cutoutPath.fillType = PathFillType.EvenOdd
                            cutoutPath.addRect(Rect(0f, 0f, size.width, size.height))
                            cutoutPath.addOval(
                                Rect(
                                    center.x - radius,
                                    center.y - radius,
                                    center.x + radius,
                                    center.y + radius
                                )
                            )
                            drawPath(
                                path = cutoutPath,
                                color = Color.Black.copy(alpha = 0.62f)
                            )

                            drawCircle(
                                color = Color.White.copy(alpha = 0.92f),
                                radius = radius,
                                center = center,
                                style = ringStroke
                            )
                            // Subtle 3x3 framing grid inside circle
                            val third = (radius * 2f) / 3f
                            val left = center.x - radius
                            val top = center.y - radius
                            val guideColor = Color.White.copy(alpha = 0.18f)
                            for (step in 1..2) {
                                val x = left + third * step
                                val y = top + third * step
                                drawLine(guideColor, Offset(x, top + radius * 0.14f), Offset(x, top + radius * 1.86f), strokeWidth = 1f)
                                drawLine(guideColor, Offset(left + radius * 0.14f, y), Offset(left + radius * 1.86f, y), strokeWidth = 1f)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                // Zoom precision slider
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ZoomIn,
                        contentDescription = "بزرگ‌نمایی",
                        tint = Color(0xFF94A3B8),
                        modifier = Modifier.size(20.dp)
                    )
                    Slider(
                        value = zoom,
                        onValueChange = { zoom = it.coerceIn(1f, 5f) },
                        valueRange = 1f..5f,
                        enabled = !isSaving && sourceBitmap != null,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accent,
                            activeTrackColor = palette.accent,
                            inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${"%.1f".format(zoom)}×",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(38.dp),
                        textAlign = TextAlign.End
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    enabled = !isSaving && bmp != null,
                    onClick = {
                        val activeBmp = bmp ?: return@Button
                        isSaving = true
                        scope.launch {
                            val outFile = withContext(Dispatchers.IO) {
                                runCatching {
                                    val cropped = cropTransformToSquareBitmap(
                                        source = activeBmp,
                                        panFractionX = panFracX,
                                        panFractionY = panFracY,
                                        zoom = zoom,
                                        rotationDegrees = rotationDegrees,
                                        outputSize = PROFILE_AVATAR_OUTPUT_SIZE
                                    )
                                    val dest = File(
                                        context.cacheDir,
                                        "avatar_cropped_${System.currentTimeMillis()}.png"
                                    )
                                    FileOutputStream(dest).use { fos ->
                                        if (!cropped.compress(Bitmap.CompressFormat.PNG, 100, fos)) {
                                            cropped.recycle()
                                            return@runCatching null
                                        }
                                    }
                                    cropped.recycle()
                                    dest.takeIf { it.exists() && it.length() > 0L }
                                }.getOrNull()
                            }
                            isSaving = false
                            if (outFile != null) {
                                onCroppedFileReady(outFile)
                            } else {
                                onError("خطا در برش و آماده‌سازی تصویر پروفایل.")
                            }
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("avatar_crop_confirm")
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            color = palette.onAccent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("در حال ذخیره با کیفیت بالا...", fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("تأیید و ذخیره تصویر پروفایل", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
