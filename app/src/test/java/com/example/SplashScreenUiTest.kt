package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import com.example.ui.components.PeykRocketSplashScreen
import com.example.ui.components.SPLASH_DURATION_MS
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h880dp-xhdpi")
class SplashScreenUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `splash screen renders smoothly across 6s timeline and warms main shell before finishing`() {
        var finishedCount = 0
        var warmedCount = 0
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                PeykRocketSplashScreen(
                    onFinished = { finishedCount++ },
                    onWarmUpMainContent = { warmedCount++ }
                )
            }
        }

        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag("peyk_splash_screen").assertIsDisplayed()
        composeRule.onNodeWithText("پیک").assertExists()

        // Step smoothly through initial warm-up + active flight frames without premature completion
        repeat(20) {
            composeRule.mainClock.advanceTimeBy(16L)
        }
        assertFalse(finishedCount > 0)
        assertFalse(warmedCount > 0)

        // Advance past mid-flight (~55%) and verify main content pre-warms behind splash
        var advanced = 20 * 16
        while (advanced < (SPLASH_DURATION_MS * 0.65).toInt()) {
            composeRule.mainClock.advanceTimeBy(16L)
            advanced += 16
        }
        assertTrue(warmedCount == 1)
        assertFalse(finishedCount > 0)

        // Advance near end (95%) and verify brand wordmark has NOT disappeared onto a white screen
        while (advanced < (SPLASH_DURATION_MS * 0.96).toInt()) {
            composeRule.mainClock.advanceTimeBy(16L)
            advanced += 16
        }
        composeRule.onNodeWithText("پیک").assertIsDisplayed()

        // Advance past full 6-second timeline (in <=32ms frame increments matching Choreographer)
        while (advanced < SPLASH_DURATION_MS + 400 && finishedCount == 0) {
            composeRule.mainClock.advanceTimeBy(16L)
            advanced += 16
        }
        assertTrue(finishedCount >= 1)
    }

    @Test
    fun `tapping splash screen completes immediately`() {
        var finished = false
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                PeykRocketSplashScreen(
                    onFinished = { finished = true }
                )
            }
        }

        composeRule.onNodeWithTag("peyk_splash_screen").performClick()
        composeRule.waitForIdle()
        assertTrue(finished)
    }
}
