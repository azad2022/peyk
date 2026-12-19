package com.example.rating

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.example.data.prefs.UserSettings

/**
 * Handles CafeBazaar-compliant in-app rating & review navigation and
 * non-intrusive automatic prompt eligibility checks.
 *
 * Notice: [PEYK_BAZAAR_APP_ID] represents the published CafeBazaar package ID
 * (`peyk.azerakhsh.ir`). The Gradle `applicationId` is intentionally left intact.
 */
object CafeBazaarRatingHelper {
    const val CAFE_BAZAAR_PACKAGE_NAME = "com.farsitel.bazaar"
    const val PEYK_BAZAAR_APP_ID = "peyk.azerakhsh.ir"
    const val PEYK_BAZAAR_DETAILS_URI = "bazaar://details?id=$PEYK_BAZAAR_APP_ID"
    const val PEYK_BAZAAR_WEB_URL = "https://cafebazaar.ir/app/?id=$PEYK_BAZAAR_APP_ID&ref=share"

    const val MIN_LAUNCHES_FOR_PROMPT = 3
    const val MIN_DAYS_SINCE_FIRST_LAUNCH = 3
    const val SNOOZE_DAYS = 14
    const val MAX_AUTO_PROMPTS = 3
    const val AUTO_PROMPT_DELAY_MS = 4_000L
    const val DAY_MS = 86_400_000L

    enum class RatingOpenResult {
        OPENED_BAZAAR_RATE_DIALOG,
        OPENED_BAZAAR_APP_PAGE,
        OPENED_WEB_FALLBACK,
        FAILED
    }

    /**
     * Pure eligibility check for showing the gentle automatic CafeBazaar rating prompt.
     * Never forces or gates reviews; respects user opt-out, snooze window, and max prompt cap.
     */
    fun shouldShowAutoPrompt(
        settings: UserSettings,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!settings.isPreferencesHydrated) return false
        if (settings.ratingHasRated || settings.ratingNeverShowAgain) return false
        if (settings.ratingPromptCount >= MAX_AUTO_PROMPTS) return false
        if (settings.ratingLaunchCount < MIN_LAUNCHES_FOR_PROMPT) return false
        if (settings.ratingFirstLaunchAtMs <= 0L) return false
        val minElapsedMs = MIN_DAYS_SINCE_FIRST_LAUNCH * DAY_MS
        if (nowMs - settings.ratingFirstLaunchAtMs < minElapsedMs) return false
        if (nowMs < settings.ratingSnoozeUntilMs) return false
        return true
    }

    fun createRateDialogIntent(appId: String = PEYK_BAZAAR_APP_ID): Intent =
        Intent(Intent.ACTION_EDIT, Uri.parse("bazaar://details?id=$appId")).apply {
            setPackage(CAFE_BAZAAR_PACKAGE_NAME)
        }

    fun createAppPageIntent(appId: String = PEYK_BAZAAR_APP_ID): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("bazaar://details?id=$appId")).apply {
            setPackage(CAFE_BAZAAR_PACKAGE_NAME)
        }

    fun createWebFallbackIntent(webUrl: String = PEYK_BAZAAR_WEB_URL): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(webUrl))

    @Suppress("DEPRECATION")
    fun isCafeBazaarInstalled(context: Context): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    CAFE_BAZAAR_PACKAGE_NAME,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                context.packageManager.getPackageInfo(CAFE_BAZAAR_PACKAGE_NAME, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Opens the CafeBazaar rating page following the official intent hierarchy:
     * 1. Direct CafeBazaar comment/rating screen (`ACTION_EDIT` + `bazaar://details?id=...`).
     * 2. CafeBazaar app details page (`ACTION_VIEW` + `bazaar://details?id=...`).
     * 3. Browser fallback (`https://cafebazaar.ir/app/?id=...&ref=share`).
     */
    fun openCafeBazaarRatingPage(
        context: Context,
        appId: String = PEYK_BAZAAR_APP_ID,
        webUrl: String = PEYK_BAZAAR_WEB_URL
    ): RatingOpenResult {
        val targetContext = context.findActivity() ?: context
        val needsNewTask = targetContext !is Activity
        val pm = targetContext.packageManager

        val candidates = listOf(
            createRateDialogIntent(appId) to RatingOpenResult.OPENED_BAZAAR_RATE_DIALOG,
            createAppPageIntent(appId) to RatingOpenResult.OPENED_BAZAAR_APP_PAGE,
            createWebFallbackIntent(webUrl) to RatingOpenResult.OPENED_WEB_FALLBACK
        )

        for ((intent, result) in candidates) {
            if (needsNewTask) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (canResolveIntent(pm, intent)) {
                val started = try {
                    targetContext.startActivity(intent)
                    true
                } catch (_: ActivityNotFoundException) {
                    false
                } catch (_: SecurityException) {
                    false
                }
                if (started) {
                    return result
                }
            }
        }
        return RatingOpenResult.FAILED
    }

    @Suppress("DEPRECATION")
    private fun canResolveIntent(pm: PackageManager, intent: Intent): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(0)) != null
            } else {
                pm.resolveActivity(intent, 0) != null
            }
        } catch (_: Exception) {
            false
        }
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
