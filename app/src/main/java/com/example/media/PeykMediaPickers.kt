package com.example.media

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.ext.SdkExtensions
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream

/**
 * Checks whether the platform provides the built-in OS Photo Picker (Android 13+ or
 * Android 11/12 with R Extension >= 2). Older Android devices (e.g., API 24-29 such as
 * ASUS X017DA) rely on GMS/Google Play backports for PickVisualMedia, which fail or show
 * a Google Play error when Play Services / Play Store are restricted or outdated.
 */
fun isNativeOsPhotoPickerAvailable(context: Context): Boolean {
    val hasSystemBackport = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        true
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        runCatching {
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.R) >= 2
        }.getOrDefault(false)
    } else {
        false
    }
    if (!hasSystemBackport) return false
    return runCatching {
        ActivityResultContracts.PickVisualMedia.isPhotoPickerAvailable(context)
    }.getOrDefault(false)
}

/**
 * Grants read/write URI permissions to camera packages capable of handling capture intents,
 * improving compatibility with older OEM camera apps on Android 7.0 (API 24-25).
 */
fun grantCameraUriPermissions(context: Context, uri: Uri, isVideo: Boolean) {
    val action = if (isVideo) MediaStore.ACTION_VIDEO_CAPTURE else MediaStore.ACTION_IMAGE_CAPTURE
    val intent = Intent(action)
    val resolved = runCatching {
        context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
    }.getOrDefault(emptyList())
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    for (info in resolved) {
        val pkg = info.activityInfo?.packageName ?: continue
        runCatching { context.grantUriPermission(pkg, uri, flags) }
    }
}

/**
 * Copies bytes from any content:// or file:// URI into [destFile] using a resilient chain:
 * ContentResolver.openInputStream -> openAssetFileDescriptor -> direct FileInputStream.
 */
fun copyUriContentToFile(context: Context, uri: Uri, destFile: File): Boolean {
    destFile.parentFile?.mkdirs()
    val resolver = context.contentResolver

    val streamCopied = runCatching {
        resolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output)
            }
            true
        } ?: false
    }.getOrDefault(false)
    if (streamCopied && destFile.exists() && destFile.length() > 0L) return true

    val afdCopied = runCatching {
        resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
            afd.createInputStream()?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
                true
            } ?: false
        } ?: false
    }.getOrDefault(false)
    if (afdCopied && destFile.exists() && destFile.length() > 0L) return true

    if (uri.scheme.equals("file", ignoreCase = true)) {
        val path = uri.path
        if (!path.isNullOrBlank()) {
            val fileCopied = runCatching {
                val src = File(path)
                if (!src.exists() || !src.canRead()) return@runCatching false
                FileInputStream(src).use { input ->
                    FileOutputStream(destFile).use { output ->
                        input.copyTo(output)
                    }
                }
                true
            }.getOrDefault(false)
            if (fileCopied && destFile.exists() && destFile.length() > 0L) return true
        }
    }

    runCatching { destFile.delete() }
    return false
}

/**
 * Opens an InputStream for a content:// or file:// URI with AssetFileDescriptor fallback.
 */
fun openUriInputStreamResilient(context: Context, uri: Uri): InputStream? {
    val resolver = context.contentResolver
    runCatching { resolver.openInputStream(uri) }.getOrNull()?.let { return it }
    runCatching { resolver.openAssetFileDescriptor(uri, "r")?.createInputStream() }
        .getOrNull()?.let { return it }
    if (uri.scheme.equals("file", ignoreCase = true)) {
        val path = uri.path
        if (!path.isNullOrBlank()) {
            return runCatching { FileInputStream(File(path)) }.getOrNull()
        }
    }
    return null
}

class PeykMediaLauncher(
    private val context: Context,
    private val nativePhotoPicker: ActivityResultLauncher<PickVisualMediaRequest>,
    private val openDocumentPicker: ActivityResultLauncher<Array<String>>,
    private val getContentPicker: ActivityResultLauncher<Intent>,
    private val mediaStorePickLauncher: ActivityResultLauncher<Intent>,
    private val onPickerUnavailable: (String) -> Unit
) {
    /**
     * Launches the safest zero-permission image picker for both modern Android 13+
     * and legacy Android 7-10 devices (bypassing Play-dependent backports on old phones).
     */
    fun launchImagePicker() {
        if (isNativeOsPhotoPickerAvailable(context)) {
            val launched = runCatching {
                nativePhotoPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
                true
            }.getOrDefault(false)
            if (launched) return
        }
        launchLegacyMediaChain(
            primaryMime = "image/*",
            extraMimes = null,
            mediaStoreUri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            unavailableMessage = "انتخابگر تصویر روی این گوشی در دسترس نیست"
        )
    }

    /**
     * Launches a combined image & video gallery picker with zero storage permissions.
     */
    fun launchImageAndVideoPicker() {
        if (isNativeOsPhotoPickerAvailable(context)) {
            val launched = runCatching {
                nativePhotoPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                )
                true
            }.getOrDefault(false)
            if (launched) return
        }
        launchLegacyMediaChain(
            primaryMime = "image/*",
            extraMimes = arrayOf("image/*", "video/*"),
            mediaStoreUri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            unavailableMessage = "گالری یا انتخابگر رسانه روی این گوشی در دسترس نیست"
        )
    }

    /**
     * Launches a document/file picker (with GetContent fallback when DocumentsUI is restricted).
     */
    fun launchDocumentPicker(
        mimeTypes: Array<String> = arrayOf("*/*"),
        fallbackMime: String = "*/*",
        unavailableMessage: String = "مدیریت فایل روی این گوشی یافت نشد"
    ) {
        val openDocAvailable = runCatching {
            val probe = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = fallbackMime
            }
            probe.resolveActivity(context.packageManager) != null
        }.getOrDefault(false)

        if (openDocAvailable) {
            val opened = runCatching {
                openDocumentPicker.launch(mimeTypes)
                true
            }.getOrDefault(false)
            if (opened) return
        }

        val gotContent = runCatching {
            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = if (mimeTypes.size == 1) mimeTypes[0] else fallbackMime
                if (mimeTypes.size > 1) {
                    putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes)
                }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            getContentPicker.launch(Intent.createChooser(intent, "انتخاب فایل"))
            true
        }.getOrDefault(false)
        if (!gotContent) {
            onPickerUnavailable(unavailableMessage)
        }
    }

    private fun launchLegacyMediaChain(
        primaryMime: String,
        extraMimes: Array<String>?,
        mediaStoreUri: Uri,
        unavailableMessage: String
    ) {
        val launchedGetContent = runCatching {
            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = primaryMime
                if (extraMimes != null) {
                    putExtra(Intent.EXTRA_MIME_TYPES, extraMimes)
                }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            getContentPicker.launch(Intent.createChooser(intent, "انتخاب از گالری"))
            true
        }.getOrDefault(false)
        if (launchedGetContent) return

        val launchedPick = runCatching {
            val intent = Intent(Intent.ACTION_PICK, mediaStoreUri).apply {
                type = primaryMime
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            mediaStorePickLauncher.launch(intent)
            true
        }.getOrDefault(false)
        if (launchedPick) return

        val launchedOpenDoc = runCatching {
            openDocumentPicker.launch(extraMimes ?: arrayOf(primaryMime))
            true
        }.getOrDefault(false)
        if (!launchedOpenDoc) {
            onPickerUnavailable(unavailableMessage)
        }
    }
}

/**
 * Decodes an image file with Exif rotation/flip and downsampling, with automatic
 * RGB_565 fallback to prevent OutOfMemoryError on older low-RAM devices (e.g., API 24-26).
 */
fun decodeOrientedBitmapSafely(file: File, maxDim: Int): android.graphics.Bitmap? {
    if (!file.exists() || file.length() == 0L) return null

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val decoded = runCatching {
            val source = android.graphics.ImageDecoder.createSource(file)
            android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                if (w > 0 && h > 0 && (w > maxDim * 2 || h > maxDim * 2)) {
                    val ratio = maxOf(w.toFloat() / (maxDim * 2f), h.toFloat() / (maxDim * 2f))
                    decoder.setTargetSampleSize(ratio.toInt().coerceAtLeast(1))
                }
            }
        }.getOrNull()
        if (decoded != null) return decoded
    }

    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    runCatching { android.graphics.BitmapFactory.decodeFile(file.absolutePath, bounds) }
    var inSampleSize = 1
    if (bounds.outWidth > 0 && bounds.outHeight > 0) {
        while ((bounds.outWidth / inSampleSize) > maxDim * 2 ||
            (bounds.outHeight / inSampleSize) > maxDim * 2
        ) {
            inSampleSize *= 2
        }
    }

    val raw = try {
        val opts = android.graphics.BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            this.inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
        }
        android.graphics.BitmapFactory.decodeFile(file.absolutePath, opts)
    } catch (_: OutOfMemoryError) {
        runCatching {
            val retryOpts = android.graphics.BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize * 2
                this.inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
            }
            android.graphics.BitmapFactory.decodeFile(file.absolutePath, retryOpts)
        }.getOrNull()
    } ?: return null

    val exifOrientation = runCatching {
        android.media.ExifInterface(file.absolutePath).getAttributeInt(
            android.media.ExifInterface.TAG_ORIENTATION,
            android.media.ExifInterface.ORIENTATION_NORMAL
        )
    }.getOrDefault(android.media.ExifInterface.ORIENTATION_NORMAL)

    val matrix = android.graphics.Matrix()
    when (exifOrientation) {
        android.media.ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        android.media.ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        android.media.ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        android.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        android.media.ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        android.media.ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        android.media.ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f)
            matrix.postScale(-1f, 1f)
        }
        else -> return raw
    }

    return try {
        android.graphics.Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
            if (it != raw) raw.recycle()
        }
    } catch (_: Throwable) {
        raw
    }
}

@Composable
fun rememberPeykMediaLauncher(
    onUriSelected: (Uri) -> Unit,
    onPickerUnavailable: (String) -> Unit = {}
): PeykMediaLauncher {
    val context = LocalContext.current
    val currentOnSelected by rememberUpdatedState(onUriSelected)
    val currentOnUnavailable by rememberUpdatedState(onPickerUnavailable)

    val nativePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let(currentOnSelected)
    }

    val openDocumentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let(currentOnSelected)
    }

    val getContentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data ?: result.data?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            uri?.let(currentOnSelected)
        }
    }

    val mediaStorePickLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data
            uri?.let(currentOnSelected)
        }
    }

    return remember(context) {
        PeykMediaLauncher(
            context = context,
            nativePhotoPicker = nativePhotoPicker,
            openDocumentPicker = openDocumentPicker,
            getContentPicker = getContentPicker,
            mediaStorePickLauncher = mediaStorePickLauncher,
            onPickerUnavailable = { msg -> currentOnUnavailable(msg) }
        )
    }
}
