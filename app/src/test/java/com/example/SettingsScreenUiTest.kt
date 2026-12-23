package com.example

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
import com.example.data.prefs.UserSettings
import com.example.data.prefs.VideoCallQuality
import com.example.data.repository.PeykStorageStats
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.AppDarkMode
import com.example.ui.theme.ChatVisualStyle
import com.example.ui.theme.PeykTheme
import com.example.ui.viewmodel.SettingsUiState
import com.example.ui.viewmodel.SettingsViewModel
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
class SettingsScreenUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: android.app.Application
    private lateinit var container: AppContainer
    private lateinit var viewModel: SettingsViewModel

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        container = AppContainer(context)
        viewModel = SettingsViewModel(container)
    }

    @Test
    fun `settings screen renders clean grouped cards under RTL and large font scale without bounds overflow`() {
        val uiState = SettingsUiState(
            settings = UserSettings(
                displayName = "آزاد",
                chatVisualStyle = ChatVisualStyle.TELEGRAM,
                darkMode = AppDarkMode.DARK,
                fontScale = 1.30f,
                requireConnectionPassword = true,
                connectionPassword = "123",
                appLockEnabled = true,
                appLockPin = "1234",
                videoCallQuality = VideoCallQuality.BALANCED
            ),
            localDeviceId = "dev_abcd1234",
            localWifiDeviceName = "Galaxy A12",
            storageStats = PeykStorageStats(
                mediaBytes = 12_500_000L,
                gamesBytes = 2_400_000L,
                cacheBytes = 420_000L,
                databaseBytes = 180_000L,
                chatCount = 5,
                messageCount = 120,
                callLogCount = 3
            )
        )

        composeRule.setContent {
            PeykTheme(
                visualStyle = uiState.settings.chatVisualStyle,
                darkMode = uiState.settings.darkMode,
                fontScale = uiState.settings.fontScale
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    SettingsScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onBack = {},
                        onOpenUserGuide = {}
                    )
                }
            }
        }

        val list = composeRule.onNodeWithTag("settings_list")
        val listBounds = list.fetchSemanticsNode().boundsInRoot

        val editBtnBounds = composeRule.onNodeWithTag("settings_edit_profile_button")
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue("Edit button should fit inside viewport", editBtnBounds.left >= listBounds.left)
        assertTrue("Edit button should fit inside viewport", editBtnBounds.right <= listBounds.right)

        composeRule.onNodeWithTag("settings_skin_telegram").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_theme_dark").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("settings_read_receipts_switch"))
        composeRule.onNodeWithTag("settings_read_receipts_switch").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("settings_confirm_dl_private_switch"))
        composeRule.onNodeWithTag("settings_confirm_dl_private_switch").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("settings_video_quality_HIGH"))
        val highQualityBounds = composeRule.onNodeWithTag("settings_video_quality_HIGH")
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue("Video quality pill should stay inside viewport", highQualityBounds.left >= listBounds.left)
        assertTrue("Video quality pill should stay inside viewport", highQualityBounds.right <= listBounds.right)

        list.performScrollToNode(hasTestTag("settings_sound_effects_switch"))
        composeRule.onNodeWithTag("settings_sound_effects_switch").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("settings_bots_hub_button"))
        composeRule.onNodeWithTag("settings_bots_hub_button").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("settings_clear_cache_button"))
        composeRule.onNodeWithTag("settings_clear_cache_button").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("settings_privacy_policy_button"))
        composeRule.onNodeWithTag("settings_privacy_policy_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("سیاست حریم خصوصی پیک").assertIsDisplayed()
    }
}
