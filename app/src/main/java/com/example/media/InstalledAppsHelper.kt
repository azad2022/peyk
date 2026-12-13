package com.example.media

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object PeykFileFilters {
    val ALL_FILES_MIME_TYPES = arrayOf("*/*")
    val ZIP_MIME_TYPES = arrayOf(
        "application/zip",
        "application/x-zip-compressed",
        "application/x-rar-compressed",
        "application/vnd.rar",
        "application/x-7z-compressed",
        "application/gzip",
        "application/x-tar",
        "application/vnd.peyk.game+zip"
    )
    val APK_MIME_TYPES = arrayOf(
        "application/vnd.android.package-archive"
    )
}

data class InstalledAppItem(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val apkPath: String,
    val sizeBytes: Long,
    val isSystemApp: Boolean,
    val isSplitApk: Boolean,
    val iconBitmap: ImageBitmap?
)

object InstalledAppsHelper {

    fun buildSafeApkFileName(
        appName: String,
        versionName: String,
        packageName: String
    ): String {
        val cleanedName = appName
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ")
            .trim()
            .replace(Regex("\\s+"), "_")
            .trim('_')
            .ifBlank { packageName.substringAfterLast('.').ifBlank { "app" } }

        val cleanedVersion = versionName
            .replace(Regex("[^A-Za-z0-9._-]"), "")
            .trim('.')
            .take(24)

        val base = if (cleanedVersion.isNotEmpty()) {
            "${cleanedName}_v$cleanedVersion"
        } else {
            cleanedName
        }
        val trimmedBase = base.take(72).trimEnd('_', '.')
        return if (trimmedBase.endsWith(".apk", ignoreCase = true)) {
            trimmedBase
        } else {
            "$trimmedBase.apk"
        }
    }

    suspend fun loadInstalledApps(context: Context): List<InstalledAppItem> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, 0)
            }
        }.getOrDefault(emptyList())

        val seenPackages = HashSet<String>(resolved.size)
        val result = ArrayList<InstalledAppItem>(resolved.size)

        for (resolveInfo in resolved) {
            val activityInfo = resolveInfo.activityInfo ?: continue
            val appInfo = activityInfo.applicationInfo ?: continue
            val packageName = appInfo.packageName ?: continue
            if (!seenPackages.add(packageName)) continue

            val apkPath = appInfo.publicSourceDir?.takeIf { it.isNotBlank() }
                ?: appInfo.sourceDir?.takeIf { it.isNotBlank() }
                ?: continue
            val apkFile = File(apkPath)
            if (!apkFile.exists() || !apkFile.canRead()) continue
            val sizeBytes = apkFile.length()
            if (sizeBytes <= 0L) continue

            val appName = runCatching {
                resolveInfo.loadLabel(pm)?.toString()?.trim().orEmpty()
                    .ifBlank { pm.getApplicationLabel(appInfo).toString().trim() }
            }.getOrDefault("").ifBlank { packageName }

            val versionName = runCatching {
                val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(packageName, 0)
                }
                pkgInfo.versionName?.trim().orEmpty()
            }.getOrDefault("")

            val isSystemApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0

            val isSplitApk = !appInfo.splitPublicSourceDirs.isNullOrEmpty() ||
                !appInfo.splitSourceDirs.isNullOrEmpty()

            val iconBitmap = runCatching {
                val drawable = resolveInfo.loadIcon(pm) ?: pm.getApplicationIcon(appInfo)
                drawableToImageBitmap(drawable, maxSizePx = 96)
            }.getOrNull()

            result.add(
                InstalledAppItem(
                    packageName = packageName,
                    appName = appName,
                    versionName = versionName.ifBlank { "1.0" },
                    apkPath = apkPath,
                    sizeBytes = sizeBytes,
                    isSystemApp = isSystemApp,
                    isSplitApk = isSplitApk,
                    iconBitmap = iconBitmap
                )
            )
        }

        result.sortWith(
            compareBy<InstalledAppItem> { it.isSystemApp }
                .thenBy { it.appName.lowercase() }
        )
        result
    }

    private fun drawableToImageBitmap(drawable: Drawable, maxSizePx: Int): ImageBitmap? {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            val bmp = drawable.bitmap
            if (bmp.width <= maxSizePx && bmp.height <= maxSizePx) {
                return bmp.asImageBitmap()
            }
            val scale = maxSizePx.toFloat() / maxOf(bmp.width, bmp.height).toFloat()
            val w = (bmp.width * scale).toInt().coerceAtLeast(1)
            val h = (bmp.height * scale).toInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(bmp, w, h, true).asImageBitmap()
        }

        val intrinsicW = drawable.intrinsicWidth.takeIf { it > 0 } ?: maxSizePx
        val intrinsicH = drawable.intrinsicHeight.takeIf { it > 0 } ?: maxSizePx
        val scale = if (intrinsicW > maxSizePx || intrinsicH > maxSizePx) {
            maxSizePx.toFloat() / maxOf(intrinsicW, intrinsicH).toFloat()
        } else {
            1f
        }
        val targetW = (intrinsicW * scale).toInt().coerceAtLeast(1)
        val targetH = (intrinsicH * scale).toInt().coerceAtLeast(1)

        val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, targetW, targetH)
        drawable.draw(canvas)
        return bitmap.asImageBitmap()
    }
}
