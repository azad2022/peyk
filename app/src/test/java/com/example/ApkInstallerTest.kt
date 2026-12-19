package com.example

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.example.data.repository.ChatRepository
import com.example.media.ApkInstallerHelper
import com.example.media.FileOpenResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ApkInstallerTest {

    @Test
    fun `resolveMimeType always normalizes apk files even when OEM reports zip or octet-stream`() {
        assertEquals(
            ApkInstallerHelper.APK_MIME_TYPE,
            ChatRepository.resolveMimeType("apk", "application/zip")
        )
        assertEquals(
            ApkInstallerHelper.APK_MIME_TYPE,
            ChatRepository.resolveMimeType("APK", "application/octet-stream")
        )
        assertEquals(
            ApkInstallerHelper.APK_MIME_TYPE,
            ChatRepository.resolveMimeType("", "application/x-android-package-archive")
        )
        assertEquals(
            "application/pdf",
            ChatRepository.resolveMimeType("pdf", "application/pdf")
        )
    }

    @Test
    fun `normalizeApkDiskFileName preserves clean apk extension`() {
        assertEquals(
            "My_App_1.0.apk",
            ApkInstallerHelper.normalizeApkDiskFileName("My App 1.0.APK", null)
        )
        assertEquals(
            "SharedApp.apk",
            ApkInstallerHelper.normalizeApkDiskFileName("SharedApp", ApkInstallerHelper.APK_MIME_TYPE)
        )
        assertEquals(
            "MyApp.apk",
            ApkInstallerHelper.normalizeApkDiskFileName("MyApp.apk_", null)
        )
        assertEquals(
            "notes.pdf",
            ApkInstallerHelper.normalizeApkDiskFileName("notes.pdf", "application/pdf")
        )
    }

    @Test
    fun `isValidApkArchive rejects empty or corrupt files and accepts zip header`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val mediaDir = File(context.filesDir, "media").apply { mkdirs() }
        val corrupt = File(mediaDir, "bad_app.apk").apply {
            writeText("not a real apk archive content")
        }
        val valid = File(mediaDir, "good_app.apk").apply {
            val bytes = ByteArray(64)
            bytes[0] = 0x50
            bytes[1] = 0x4B
            bytes[2] = 0x03
            bytes[3] = 0x04
            writeBytes(bytes)
        }
        try {
            assertFalse(ApkInstallerHelper.isValidApkArchive(corrupt))
            assertTrue(ApkInstallerHelper.isValidApkArchive(valid))
            assertEquals(
                FileOpenResult.CorruptOrUnreadableApk,
                ApkInstallerHelper.installApk(context, corrupt)
            )
        } finally {
            corrupt.delete()
            valid.delete()
        }
    }

    @Test
    fun `installApk checks unknown sources permission and launches direct ACTION_VIEW when granted`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager
        val shadowPm = shadowOf(pm)
        val mediaDir = File(context.filesDir, "media").apply { mkdirs() }
        val apkFile = File(mediaDir, "sample_app.apk").apply {
            val bytes = ByteArray(64)
            bytes[0] = 0x50
            bytes[1] = 0x4B
            bytes[2] = 0x03
            bytes[3] = 0x04
            writeBytes(bytes)
        }
        try {
            // Permission denied -> must report NeedsInstallPermission instead of failing silently
            shadowPm.setCanRequestPackageInstalls(false)
            assertEquals(
                FileOpenResult.NeedsInstallPermission,
                ApkInstallerHelper.installApk(context, apkFile)
            )

            // Permission granted -> must launch direct ACTION_VIEW with exact APK MIME type
            shadowPm.setCanRequestPackageInstalls(true)
            val result = ApkInstallerHelper.installApk(context, apkFile)
            assertEquals(FileOpenResult.Opened, result)

            val started = shadowOf(context as android.app.Application).nextStartedActivity
            assertNotNull(started)
            assertEquals(Intent.ACTION_VIEW, started.action)
            assertEquals(ApkInstallerHelper.APK_MIME_TYPE, started.type)
            assertEquals("content", started.data?.scheme)
            assertTrue(
                "FLAG_GRANT_READ_URI_PERMISSION must be set",
                (started.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0
            )
            assertNotNull("ClipData must carry URI for strict OEM installers", started.clipData)
        } finally {
            apkFile.delete()
        }
    }

    @Test
    fun `manifest declares REQUEST_INSTALL_PACKAGES`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val info = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val perms = info.requestedPermissions?.toSet().orEmpty()
        assertTrue(
            "AndroidManifest must declare REQUEST_INSTALL_PACKAGES",
            perms.contains(android.Manifest.permission.REQUEST_INSTALL_PACKAGES)
        )
    }
}
