package com.example.media

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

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

@Immutable
data class InstalledAppItem(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val apkPath: String,
    val sizeBytes: Long,
    val isSystemApp: Boolean,
    val isSplitApk: Boolean,
    val iconBitmap: ImageBitmap? = null,
    val formattedSize: String = formatApkSize(sizeBytes),
    val searchKey: String = "${appName.lowercase(Locale.ROOT)}\n${packageName.lowercase(Locale.ROOT)}"
)

private fun formatApkSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}

object InstalledAppsHelper {

    private const val ICON_CACHE_CAPACITY = 160
    private const val PREWARM_ICON_COUNT = 12
    private const val TARGET_ICON_PX = 88

    private val iconCache = object : LruCache<String, ImageBitmap>(ICON_CACHE_CAPACITY) {}

    fun getCachedIcon(packageName: String): ImageBitmap? = synchronized(iconCache) {
        iconCache.get(packageName)
    }

    suspend fun loadAppIcon(
        context: Context,
        packageName: String,
        maxSizePx: Int = TARGET_ICON_PX
    ): ImageBitmap? {
        getCachedIcon(packageName)?.let { return it }
        return withContext(Dispatchers.IO) {
            getCachedIcon(packageName)?.let { return@withContext it }
            val pm = context.packageManager
            val bmp = runCatching {
                val drawable = pm.getApplicationIcon(packageName)
                drawableToRoundedImageBitmap(drawable, maxSizePx = maxSizePx)
            }.getOrNull()
            if (bmp != null) {
                synchronized(iconCache) {
                    iconCache.put(packageName, bmp)
                }
            }
            bmp
        }
    }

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
                resolveInfo.loadLabel(pm).toString().trim()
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

            result.add(
                InstalledAppItem(
                    packageName = packageName,
                    appName = appName,
                    versionName = versionName.ifBlank { "1.0" },
                    apkPath = apkPath,
                    sizeBytes = sizeBytes,
                    isSystemApp = isSystemApp,
                    isSplitApk = isSplitApk,
                    iconBitmap = getCachedIcon(packageName)
                )
            )
        }

        result.sortWith(
            compareBy<InstalledAppItem> { it.isSystemApp }
                .thenBy { it.appName.lowercase(Locale.ROOT) }
        )

        // Pre-warm only the first visible batch of icons so the sheet opens with crisp icons
        // immediately while avoiding decoding 100+ unused drawables up front.
        val prewarmTargets = result.take(PREWARM_ICON_COUNT)
        if (prewarmTargets.isNotEmpty()) {
            coroutineScope {
                prewarmTargets.map { item ->
                    async(Dispatchers.IO) {
                        val icon = item.iconBitmap ?: loadAppIcon(context, item.packageName, TARGET_ICON_PX)
                        item.packageName to icon
                    }
                }.awaitAll().toMap()
            }.let { warmedMap ->
                for (i in result.indices) {
                    val item = result[i]
                    val warmed = warmedMap[item.packageName]
                    if (warmed != null && item.iconBitmap == null) {
                        result[i] = item.copy(iconBitmap = warmed)
                    }
                }
            }
        }
        result
    }

    private fun drawableToRoundedImageBitmap(drawable: Drawable, maxSizePx: Int): ImageBitmap? {
        val rawBitmap = if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            val bmp = drawable.bitmap
            if (bmp.width == maxSizePx && bmp.height == maxSizePx && bmp.config == Bitmap.Config.ARGB_8888) {
                bmp
            } else {
                Bitmap.createScaledBitmap(bmp, maxSizePx, maxSizePx, true)
            }
        } else {
            val canvasBmp = Bitmap.createBitmap(maxSizePx, maxSizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(canvasBmp)
            drawable.setBounds(0, 0, maxSizePx, maxSizePx)
            drawable.draw(canvas)
            canvasBmp
        }

        // Bake rounded corners directly into the cached bitmap so LazyColumn needs zero runtime clip layers.
        val out = Bitmap.createBitmap(maxSizePx, maxSizePx, Bitmap.Config.ARGB_8888)
        val outCanvas = Canvas(out)
        val radius = maxSizePx * 0.24f
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = RectF(0f, 0f, maxSizePx.toFloat(), maxSizePx.toFloat())
        outCanvas.drawRoundRect(rect, radius, radius, maskPaint)
        maskPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        outCanvas.drawBitmap(rawBitmap, 0f, 0f, maskPaint)
        if (rawBitmap !== (drawable as? BitmapDrawable)?.bitmap && !rawBitmap.isRecycled) {
            rawBitmap.recycle()
        }
        return out.asImageBitmap()
    }
}
