package com.example.media

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.util.Locale

sealed class FileOpenResult {
    data object Opened : FileOpenResult()
    data object NeedsInstallPermission : FileOpenResult()
    data object FileMissingOrInvalid : FileOpenResult()
    data object CorruptOrUnreadableApk : FileOpenResult()
    data class InstallerUnavailable(val isApk: Boolean) : FileOpenResult()
}

/**
 * Reliable cross-OEM APK installation helper supporting Android 7.0–16 (API 24–36).
 *
 * Addresses the real-world reasons the system package installer fails to appear:
 * 1. Missing `REQUEST_INSTALL_PACKAGES` / disabled "Install unknown apps" toggle on API 26+.
 * 2. Android 11+ `<queries>` filtering causing `resolveActivity()` to return null prematurely.
 * 3. OEM installers (MIUI/HyperOS, One UI, EMUI, ColorOS) rejecting `Intent.createChooser`
 *    wrappers or losing `FLAG_GRANT_READ_URI_PERMISSION` without explicit `ClipData`.
 * 4. Wrong MIME types (`application/zip` / `octet-stream`) or mangled `.apk` disk extensions.
 */
object ApkInstallerHelper {

    const val APK_MIME_TYPE = "application/vnd.android.package-archive"

    private val APK_MIME_ALIASES = setOf(
        APK_MIME_TYPE,
        "application/vnd.android.package",
        "application/x-android-package-archive",
        "application/package-archive",
        "application/x-apk"
    )

    private const val MIN_VALID_ZIP_BYTES = 22L

    fun isApkMimeAlias(mimeType: String?): Boolean {
        val normalized = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return normalized in APK_MIME_ALIASES
    }

    fun isApkFile(
        fileName: String?,
        filePath: String? = null,
        mimeType: String? = null
    ): Boolean {
        if (isApkMimeAlias(mimeType)) return true
        val cleanedDisplay = fileName?.trim()?.trimEnd('_').orEmpty()
        if (cleanedDisplay.endsWith(".apk", ignoreCase = true)) return true
        val cleanedDisk = filePath?.substringAfterLast(File.separatorChar)?.trim()?.trimEnd('_').orEmpty()
        return cleanedDisk.endsWith(".apk", ignoreCase = true)
    }

    fun normalizeApkDiskFileName(rawName: String, mimeType: String?): String {
        val sanitized = rawName
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('_')
            .ifBlank { "file" }
        val looksLikeApk = isApkFile(fileName = rawName, mimeType = mimeType) ||
            sanitized.endsWith(".apk", ignoreCase = true)
        if (!looksLikeApk) return sanitized
        val stem = if (sanitized.endsWith(".apk", ignoreCase = true)) {
            sanitized.dropLast(4)
        } else {
            sanitized
        }.trimEnd('_', '.').ifBlank { "app" }
        return "$stem.apk"
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        return runCatching {
            context.packageManager.canRequestPackageInstalls()
        }.getOrDefault(false)
    }

    fun isValidApkArchive(file: File): Boolean {
        if (!file.exists() || !file.canRead() || file.length() < MIN_VALID_ZIP_BYTES) return false
        return runCatching {
            val header = ByteArray(4)
            val read = FileInputStream(file).use { it.read(header) }
            read == 4 &&
                header[0] == 0x50.toByte() && // 'P'
                header[1] == 0x4B.toByte() && // 'K'
                header[2] == 0x03.toByte() &&
                header[3] == 0x04.toByte()
        }.getOrDefault(false)
    }

    fun findActivity(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }

    fun createUnknownSourcesSettingsIntent(context: Context): Intent? {
        val launchContext = findActivity(context) ?: context
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                add(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")
                    )
                )
                add(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))
            }
            add(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}")
                )
            )
        }
        for (intent in candidates) {
            if (launchContext !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val resolvable = runCatching {
                intent.resolveActivity(context.packageManager) != null
            }.getOrDefault(false)
            if (resolvable) return intent
        }
        return candidates.firstOrNull()
    }

    fun openUnknownSourcesSettings(context: Context): Boolean {
        val launchContext = findActivity(context) ?: context
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                add(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")
                    )
                )
                add(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))
            }
            add(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}")
                )
            )
        }
        for (intent in candidates) {
            if (launchContext !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val started = runCatching {
                launchContext.startActivity(intent)
                true
            }.getOrDefault(false)
            if (started) return true
        }
        return false
    }

    fun installApk(context: Context, file: File): FileOpenResult {
        if (!file.exists() || !file.canRead() || file.length() <= 0L) {
            return FileOpenResult.FileMissingOrInvalid
        }
        if (!isValidApkArchive(file)) {
            return FileOpenResult.CorruptOrUnreadableApk
        }
        if (!canRequestPackageInstalls(context)) {
            return FileOpenResult.NeedsInstallPermission
        }

        val launchContext = findActivity(context) ?: context
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull() ?: return FileOpenResult.FileMissingOrInvalid

        val baseFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
            if (launchContext !is Activity) Intent.FLAG_ACTIVITY_NEW_TASK else 0

        // 1. Primary path: direct ACTION_VIEW with exact APK MIME type (no chooser wrapper).
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            clipData = ClipData.newUri(launchContext.contentResolver, file.name, uri)
            addFlags(baseFlags)
        }
        grantReadUriToResolvers(context, viewIntent, uri)
        if (tryStartActivity(launchContext, viewIntent)) {
            return FileOpenResult.Opened
        }

        // 2. Fallback for older Android (API 24-28) & OEM installers matching ACTION_INSTALL_PACKAGE.
        @Suppress("DEPRECATION")
        val legacyInstallByData = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            data = uri
            clipData = ClipData.newUri(launchContext.contentResolver, file.name, uri)
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            putExtra(Intent.EXTRA_INSTALLER_PACKAGE_NAME, context.packageName)
            addFlags(baseFlags)
        }
        grantReadUriToResolvers(context, legacyInstallByData, uri)
        if (tryStartActivity(launchContext, legacyInstallByData)) {
            return FileOpenResult.Opened
        }

        @Suppress("DEPRECATION")
        val legacyInstallByType = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            clipData = ClipData.newUri(launchContext.contentResolver, file.name, uri)
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            putExtra(Intent.EXTRA_INSTALLER_PACKAGE_NAME, context.packageName)
            addFlags(baseFlags)
        }
        grantReadUriToResolvers(context, legacyInstallByType, uri)
        if (tryStartActivity(launchContext, legacyInstallByType)) {
            return FileOpenResult.Opened
        }

        // 3. Final fallback: chooser wrapper in case OEM requires explicit picker disambiguation.
        val chooser = Intent.createChooser(viewIntent, "نصب برنامه").apply {
            clipData = ClipData.newUri(launchContext.contentResolver, file.name, uri)
            addFlags(baseFlags)
        }
        if (tryStartActivity(launchContext, chooser)) {
            return FileOpenResult.Opened
        }

        return FileOpenResult.InstallerUnavailable(isApk = true)
    }

    private fun grantReadUriToResolvers(context: Context, intent: Intent, uri: Uri) {
        runCatching {
            val pm = context.packageManager
            val targets = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
            for (info in targets) {
                val pkg = info.activityInfo?.packageName ?: continue
                runCatching {
                    context.grantUriPermission(pkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
        }
    }

    private fun tryStartActivity(context: Context, intent: Intent): Boolean {
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }
}
