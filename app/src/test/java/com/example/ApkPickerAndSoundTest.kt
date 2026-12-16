package com.example

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import com.example.data.prefs.UserPreferencesRepository
import com.example.media.InstalledAppItem
import com.example.media.PeykSoundEngine
import com.example.ui.components.ApkPickerBottomSheet
import com.example.ui.theme.PeykTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h880dp-xhdpi")
class ApkPickerAndSoundTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `ApkPickerBottomSheet renders long titles and scrolls smoothly to 50th item`() {
        var selectedPackage: String? = null
        val apps = (1..50).map { i ->
            InstalledAppItem(
                packageName = "com.example.very.long.package.name.app$i",
                appName = if (i == 1) {
                    "برنامه بسیار طولانی و پیشرفته برای آزمایش نمایش چندخطی عنوان در کارت"
                } else {
                    "برنامه شماره $i"
                },
                versionName = if (i == 1) "124.0.6367.219-universal-release" else "1.$i.0",
                apkPath = "/data/app/app$i.apk",
                sizeBytes = i * 1_048_576L,
                isSystemApp = false,
                isSplitApk = i % 3 == 1,
                iconBitmap = null
            )
        }

        composeRule.setContent {
            PeykTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ApkPickerBottomSheet(
                        apps = apps,
                        isLoading = false,
                        onDismiss = {},
                        onRefreshApps = {},
                        onPickApkFromStorage = {},
                        onSelectInstalledApp = { selectedPackage = it.packageName }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("installed_app_item_com.example.very.long.package.name.app1").assertIsDisplayed()
        composeRule.onNodeWithText("1.0 MB").assertIsDisplayed()

        val list = composeRule.onNodeWithTag("installed_apps_list")
        list.performScrollToNode(hasTestTag("installed_app_item_com.example.very.long.package.name.app50"))
        composeRule.onNodeWithTag("installed_app_item_com.example.very.long.package.name.app50")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        assertEquals("com.example.very.long.package.name.app50", selectedPackage)
    }

    @Test
    fun `PeykSoundEngine updates live from UserPreferencesRepository sound toggles`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesRepository(context)
        val soundEngine = PeykSoundEngine(context, prefs)
        try {
            prefs.setCallRingtoneEnabled(false)
            prefs.setSoundEffectsEnabled(false)

            // Wait briefly for coroutine collector to apply DataStore emission
            val deadline = System.currentTimeMillis() + 3000L
            while ((soundEngine.isCallSoundEnabled() || soundEngine.isSoundEffectsEnabled()) &&
                System.currentTimeMillis() < deadline
            ) {
                kotlinx.coroutines.delay(25L)
            }
            assertFalse(soundEngine.isCallSoundEnabled())
            assertFalse(soundEngine.isSoundEffectsEnabled())

            // Re-enable both and confirm live reactivation
            prefs.setCallRingtoneEnabled(true)
            prefs.setSoundEffectsEnabled(true)
            val deadline2 = System.currentTimeMillis() + 3000L
            while ((!soundEngine.isCallSoundEnabled() || !soundEngine.isSoundEffectsEnabled()) &&
                System.currentTimeMillis() < deadline2
            ) {
                kotlinx.coroutines.delay(25L)
            }
            assertTrue(soundEngine.isCallSoundEnabled())
            assertTrue(soundEngine.isSoundEffectsEnabled())

            // Exercise tone APIs safely without exceptions
            soundEngine.startIncomingRingtone(isVideo = true)
            soundEngine.startOutgoingRingback(speakerOn = true)
            soundEngine.stopCallTone()
            soundEngine.playCallConnected()
            soundEngine.playCallEnded()
            soundEngine.playPeerConnected()
            soundEngine.playGameInvite()
            soundEngine.playGameConnected()
            soundEngine.playGameMove()
            soundEngine.playGameWin()
        } finally {
            soundEngine.release()
        }
    }
}
