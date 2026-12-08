package com.example

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches Peyk Persian title`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("پیک", appName)
    }

    @Test
    fun `manifest declares required P2P media permissions without broad storage access`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS or PackageManager.GET_PROVIDERS
        )
        val perms = pkgInfo.requestedPermissions?.toSet().orEmpty()

        assertTrue(perms.contains(Manifest.permission.NEARBY_WIFI_DEVICES))
        assertTrue(perms.contains(Manifest.permission.RECORD_AUDIO))
        assertTrue(perms.contains(Manifest.permission.CAMERA))
        assertTrue(perms.contains(Manifest.permission.ACCESS_WIFI_STATE))
        assertTrue(perms.contains(Manifest.permission.CHANGE_WIFI_STATE))

        // Play policy compliance: must use Photo Picker / SAF rather than broad media storage permissions
        assertFalse(perms.contains("android.permission.READ_MEDIA_IMAGES"))
        assertFalse(perms.contains("android.permission.READ_MEDIA_VIDEO"))

        val fileProvider = pkgInfo.providers?.firstOrNull {
            it.authority == "${context.packageName}.fileprovider"
        }
        assertNotNull("FileProvider must be registered for APK/ZIP/Media sharing", fileProvider)
    }
}
