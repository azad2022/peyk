package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.prefs.UserSettings
import com.example.rating.CafeBazaarRatingHelper
import com.example.ui.components.CafeBazaarRateDialog
import com.example.ui.theme.PeykTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CafeBazaarRatingTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val day = CafeBazaarRatingHelper.DAY_MS

    @Test
    fun `shouldShowAutoPrompt respects hydration, launches, days, snooze, cap, and opt-out`() {
        val now = 10_000L * day
        val eligible = UserSettings(
            isPreferencesHydrated = true,
            ratingFirstLaunchAtMs = now - (3 * day),
            ratingLaunchCount = 3,
            ratingPromptCount = 0,
            ratingSnoozeUntilMs = 0L,
            ratingHasRated = false,
            ratingNeverShowAgain = false
        )

        assertTrue(CafeBazaarRatingHelper.shouldShowAutoPrompt(eligible, now))

        // Not hydrated
        assertFalse(CafeBazaarRatingHelper.shouldShowAutoPrompt(eligible.copy(isPreferencesHydrated = false), now))
        // Less than 3 launches
        assertFalse(CafeBazaarRatingHelper.shouldShowAutoPrompt(eligible.copy(ratingLaunchCount = 2), now))
        // Less than 3 days elapsed
        assertFalse(CafeBazaarRatingHelper.shouldShowAutoPrompt(eligible.copy(ratingFirstLaunchAtMs = now - (2 * day)), now))
        // Missing firstLaunch timestamp
        assertFalse(CafeBazaarRatingHelper.shouldShowAutoPrompt(eligible.copy(ratingFirstLaunchAtMs = 0L), now))
        // Snoozed
        assertFalse(CafeBazaarRatingHelper.shouldShowAutoPrompt(eligible.copy(ratingSnoozeUntilMs = now + day), now))
        // Snooze expired
        assertTrue(CafeBazaarRatingHelper.shouldShowAutoPrompt(eligible.copy(ratingSnoozeUntilMs = now - 1L), now))
        // Prompt cap reached (3)
        assertFalse(CafeBazaarRatingHelper.shouldShowAutoPrompt(eligible.copy(ratingPromptCount = 3), now))
        // Already rated
        assertFalse(CafeBazaarRatingHelper.shouldShowAutoPrompt(eligible.copy(ratingHasRated = true), now))
        // User opted out permanently
        assertFalse(CafeBazaarRatingHelper.shouldShowAutoPrompt(eligible.copy(ratingNeverShowAgain = true), now))
    }

    @Test
    fun `intent builders target exact CafeBazaar package id and fallback url`() {
        val rateIntent = CafeBazaarRatingHelper.createRateDialogIntent()
        assertEquals(Intent.ACTION_EDIT, rateIntent.action)
        assertEquals(CafeBazaarRatingHelper.CAFE_BAZAAR_PACKAGE_NAME, rateIntent.`package`)
        assertEquals("bazaar://details?id=peyk.azerakhsh.ir", rateIntent.dataString)

        val detailsIntent = CafeBazaarRatingHelper.createAppPageIntent()
        assertEquals(Intent.ACTION_VIEW, detailsIntent.action)
        assertEquals(CafeBazaarRatingHelper.CAFE_BAZAAR_PACKAGE_NAME, detailsIntent.`package`)
        assertEquals("bazaar://details?id=peyk.azerakhsh.ir", detailsIntent.dataString)

        val webIntent = CafeBazaarRatingHelper.createWebFallbackIntent()
        assertEquals(Intent.ACTION_VIEW, webIntent.action)
        assertEquals(
            "https://cafebazaar.ir/app/?id=peyk.azerakhsh.ir&ref=share",
            webIntent.dataString
        )
    }

    @Test
    fun `openCafeBazaarRatingPage prefers ACTION_EDIT then ACTION_VIEW then web fallback`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowPm = shadowOf(app.packageManager)

        // No handlers registered -> FAILED
        assertEquals(
            CafeBazaarRatingHelper.RatingOpenResult.FAILED,
            CafeBazaarRatingHelper.openCafeBazaarRatingPage(app)
        )

        // Register browser fallback only
        val browserFilter = IntentFilter(Intent.ACTION_VIEW).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addDataScheme("https")
        }
        val browserInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = "com.android.chrome"
                name = "com.android.chrome.Main"
            }
        }
        shadowPm.addResolveInfoForIntent(CafeBazaarRatingHelper.createWebFallbackIntent(), browserInfo)
        shadowPm.addActivityIfNotPresent(android.content.ComponentName("com.android.chrome", "com.android.chrome.Main"))

        val webResult = CafeBazaarRatingHelper.openCafeBazaarRatingPage(app)
        assertEquals(CafeBazaarRatingHelper.RatingOpenResult.OPENED_WEB_FALLBACK, webResult)
        val startedWeb = shadowOf(app).nextStartedActivity
        assertNotNull(startedWeb)
        assertEquals("https://cafebazaar.ir/app/?id=peyk.azerakhsh.ir&ref=share", startedWeb.dataString)

        // Register CafeBazaar app page (ACTION_VIEW bazaar://)
        val bazaarDetailsInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = CafeBazaarRatingHelper.CAFE_BAZAAR_PACKAGE_NAME
                name = "com.farsitel.bazaar.DetailsActivity"
            }
        }
        shadowPm.addResolveInfoForIntent(CafeBazaarRatingHelper.createAppPageIntent(), bazaarDetailsInfo)
        shadowPm.addActivityIfNotPresent(
            android.content.ComponentName(
                CafeBazaarRatingHelper.CAFE_BAZAAR_PACKAGE_NAME,
                "com.farsitel.bazaar.DetailsActivity"
            )
        )
        val detailsResult = CafeBazaarRatingHelper.openCafeBazaarRatingPage(app)
        assertEquals(CafeBazaarRatingHelper.RatingOpenResult.OPENED_BAZAAR_APP_PAGE, detailsResult)
        val startedDetails = shadowOf(app).nextStartedActivity
        assertNotNull(startedDetails)
        assertEquals(Intent.ACTION_VIEW, startedDetails.action)
        assertEquals("bazaar://details?id=peyk.azerakhsh.ir", startedDetails.dataString)
        assertEquals(CafeBazaarRatingHelper.CAFE_BAZAAR_PACKAGE_NAME, startedDetails.`package`)

        // Register direct rating dialog (ACTION_EDIT bazaar://)
        val bazaarEditInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = CafeBazaarRatingHelper.CAFE_BAZAAR_PACKAGE_NAME
                name = "com.farsitel.bazaar.RateActivity"
            }
        }
        shadowPm.addResolveInfoForIntent(CafeBazaarRatingHelper.createRateDialogIntent(), bazaarEditInfo)
        shadowPm.addActivityIfNotPresent(
            android.content.ComponentName(
                CafeBazaarRatingHelper.CAFE_BAZAAR_PACKAGE_NAME,
                "com.farsitel.bazaar.RateActivity"
            )
        )
        val editResult = CafeBazaarRatingHelper.openCafeBazaarRatingPage(app)
        assertEquals(CafeBazaarRatingHelper.RatingOpenResult.OPENED_BAZAAR_RATE_DIALOG, editResult)
        val startedEdit = shadowOf(app).nextStartedActivity
        assertNotNull(startedEdit)
        assertEquals(Intent.ACTION_EDIT, startedEdit.action)
        assertEquals("bazaar://details?id=peyk.azerakhsh.ir", startedEdit.dataString)
        assertEquals(CafeBazaarRatingHelper.CAFE_BAZAAR_PACKAGE_NAME, startedEdit.`package`)
        assertNotNull(browserFilter)
    }

    @Test
    fun `UserPreferencesRepository persists CafeBazaar rating state accurately`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = UserPreferencesRepository(context)
        repo.resetAllPreferences()

        val t0 = 1_700_000_000_000L
        repo.recordAppLaunchForRating(nowMs = t0)
        repo.recordAppLaunchForRating(nowMs = t0 + day)
        repo.recordAppLaunchForRating(nowMs = t0 + (2 * day))

        val afterLaunches = repo.settingsFlow.first()
        assertEquals(t0, afterLaunches.ratingFirstLaunchAtMs)
        assertEquals(3, afterLaunches.ratingLaunchCount)
        assertEquals(0, afterLaunches.ratingPromptCount)

        repo.markRatingPromptShown()
        assertEquals(1, repo.settingsFlow.first().ratingPromptCount)

        repo.snoozeRatingPrompt(days = 14, nowMs = t0 + (3 * day))
        assertEquals(t0 + (17 * day), repo.settingsFlow.first().ratingSnoozeUntilMs)

        repo.markAppRated()
        assertTrue(repo.settingsFlow.first().ratingHasRated)

        repo.setRatingNeverShowAgain(true)
        assertTrue(repo.settingsFlow.first().ratingNeverShowAgain)

        repo.resetAllPreferences()
        val reset = repo.settingsFlow.first()
        assertEquals(0, reset.ratingLaunchCount)
        assertFalse(reset.ratingHasRated)
        assertFalse(reset.ratingNeverShowAgain)
    }

    @Test
    fun `CafeBazaarRateDialog triggers all three user actions cleanly`() {
        var ratedCount = 0
        var laterCount = 0
        var neverCount = 0

        composeRule.setContent {
            PeykTheme {
                CafeBazaarRateDialog(
                    onRateNow = { ratedCount++ },
                    onRemindLater = { laterCount++ },
                    onNeverShowAgain = { neverCount++ }
                )
            }
        }

        composeRule.onNodeWithTag("rate_bazaar_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("rate_bazaar_confirm_button").assertIsDisplayed().performClick()
        assertEquals(1, ratedCount)

        composeRule.onNodeWithTag("rate_bazaar_snooze_button").assertIsDisplayed().performClick()
        assertEquals(1, laterCount)

        composeRule.onNodeWithTag("rate_bazaar_never_button").assertIsDisplayed().performClick()
        assertEquals(1, neverCount)
    }
}
