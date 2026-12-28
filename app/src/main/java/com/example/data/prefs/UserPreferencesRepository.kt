package com.example.data.prefs

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.compose.runtime.Immutable
import com.example.ui.theme.AppDarkMode
import com.example.ui.theme.ChatVisualStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "peyk_settings")

enum class VideoCallQuality(
    val label: String,
    val description: String,
    val maxDim: Int,
    val jpegQuality: Int,
    val minIntervalMs: Long
) {
    DATA_SAVER(
        label = "کم‌مصرف (مناسب گوشی‌های قدیمی)",
        description = "۲۴۰p • ۱۱ فریم/ثانیه • کمترین مصرف پردازنده",
        maxDim = 240,
        jpegQuality = 48,
        minIntervalMs = 90L
    ),
    BALANCED(
        label = "متعادل (پیشنهادی)",
        description = "۳۲۰p • ۱۵ فریم/ثانیه • تعادل سرعت و وضوح",
        maxDim = 320,
        jpegQuality = 58,
        minIntervalMs = 66L
    ),
    HIGH(
        label = "کیفیت بالا",
        description = "۴۸۰p • ۲۰ فریم/ثانیه • وضوح بیشتر",
        maxDim = 480,
        jpegQuality = 68,
        minIntervalMs = 50L
    )
}

@Immutable
data class UserSettings(
    val displayName: String = Build.MODEL.ifBlank { "کاربر پیک" },
    val avatarPath: String? = null,
    val chatVisualStyle: ChatVisualStyle = ChatVisualStyle.TELEGRAM,
    val darkMode: AppDarkMode = AppDarkMode.SYSTEM,
    val fontScale: Float = UserPreferencesRepository.MIN_FONT_SCALE,
    val requireConnectionPassword: Boolean = false,
    val connectionPassword: String = "",
    val appLockEnabled: Boolean = false,
    val appLockPin: String = "",
    val confirmDownloadPrivate: Boolean = false,
    val confirmDownloadRooms: Boolean = false,
    val sendReadReceipts: Boolean = true,
    val shareTypingIndicator: Boolean = true,
    val videoCallQuality: VideoCallQuality = VideoCallQuality.BALANCED,
    val keepScreenOnInCalls: Boolean = true,
    val callRingtoneEnabled: Boolean = true,
    val soundEffectsEnabled: Boolean = true,
    val allowMeshRelay: Boolean = true,
    val hasCompletedSpotlightTour: Boolean = false,
    val completedSpotlightSections: Set<String> = emptySet(),
    val isPreferencesHydrated: Boolean = false,
    val ratingFirstLaunchAtMs: Long = 0L,
    val ratingLaunchCount: Int = 0,
    val ratingPromptCount: Int = 0,
    val ratingSnoozeUntilMs: Long = 0L,
    val ratingHasRated: Boolean = false,
    val ratingNeverShowAgain: Boolean = false
)

class UserPreferencesRepository(private val context: Context) {
    private object Keys {
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val AVATAR_PATH = stringPreferencesKey("avatar_path")
        val VISUAL_STYLE = stringPreferencesKey("visual_style")
        val DARK_MODE = stringPreferencesKey("dark_mode")
        val FONT_SCALE = floatPreferencesKey("font_scale")
        val REQUIRE_CONNECTION_PASSWORD = booleanPreferencesKey("require_connection_password")
        val CONNECTION_PASSWORD = stringPreferencesKey("connection_password")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val APP_LOCK_PIN = stringPreferencesKey("app_lock_pin")
        val CONFIRM_DOWNLOAD_PRIVATE = booleanPreferencesKey("confirm_download_private")
        val CONFIRM_DOWNLOAD_ROOMS = booleanPreferencesKey("confirm_download_rooms")
        val SEND_READ_RECEIPTS = booleanPreferencesKey("send_read_receipts")
        val SHARE_TYPING_INDICATOR = booleanPreferencesKey("share_typing_indicator")
        val VIDEO_CALL_QUALITY = stringPreferencesKey("video_call_quality")
        val KEEP_SCREEN_ON_CALLS = booleanPreferencesKey("keep_screen_on_calls")
        val CALL_RINGTONE_ENABLED = booleanPreferencesKey("call_ringtone_enabled")
        val SOUND_EFFECTS_ENABLED = booleanPreferencesKey("sound_effects_enabled")
        val ALLOW_MESH_RELAY = booleanPreferencesKey("allow_mesh_relay")
        val SPOTLIGHT_TOUR_COMPLETED = booleanPreferencesKey("spotlight_tour_completed")
        val SPOTLIGHT_COMPLETED_SECTIONS = stringSetPreferencesKey("spotlight_completed_sections")
        val RATING_FIRST_LAUNCH_AT_MS = longPreferencesKey("rating_first_launch_at_ms")
        val RATING_LAUNCH_COUNT = intPreferencesKey("rating_launch_count")
        val RATING_PROMPT_COUNT = intPreferencesKey("rating_prompt_count")
        val RATING_SNOOZE_UNTIL_MS = longPreferencesKey("rating_snooze_until_ms")
        val RATING_HAS_RATED = booleanPreferencesKey("rating_has_rated")
        val RATING_NEVER_SHOW_AGAIN = booleanPreferencesKey("rating_never_show_again")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val rawAvatar = prefs[Keys.AVATAR_PATH]
        val validAvatar = if (!rawAvatar.isNullOrBlank() && File(rawAvatar).exists()) rawAvatar else null
        val legacyCompleted = prefs[Keys.SPOTLIGHT_TOUR_COMPLETED] ?: false
        val savedSections = prefs[Keys.SPOTLIGHT_COMPLETED_SECTIONS] ?: emptySet()
        val effectiveSections = if (legacyCompleted) savedSections + "home_chats" else savedSections
        val connPass = prefs[Keys.CONNECTION_PASSWORD] ?: ""
        val appPin = prefs[Keys.APP_LOCK_PIN] ?: ""
        UserSettings(
            displayName = prefs[Keys.DISPLAY_NAME] ?: Build.MODEL.ifBlank { "کاربر پیک" },
            avatarPath = validAvatar,
            chatVisualStyle = prefs[Keys.VISUAL_STYLE]?.let {
                runCatching { ChatVisualStyle.valueOf(it) }.getOrNull()
            } ?: ChatVisualStyle.TELEGRAM,
            darkMode = prefs[Keys.DARK_MODE]?.let {
                runCatching { AppDarkMode.valueOf(it) }.getOrNull()
            } ?: AppDarkMode.SYSTEM,
            fontScale = clampFontScale(prefs[Keys.FONT_SCALE] ?: MIN_FONT_SCALE),
            requireConnectionPassword = (prefs[Keys.REQUIRE_CONNECTION_PASSWORD] ?: false) && connPass.isNotBlank(),
            connectionPassword = connPass,
            appLockEnabled = (prefs[Keys.APP_LOCK_ENABLED] ?: false) && appPin.length >= 4,
            appLockPin = appPin,
            confirmDownloadPrivate = prefs[Keys.CONFIRM_DOWNLOAD_PRIVATE] ?: false,
            confirmDownloadRooms = prefs[Keys.CONFIRM_DOWNLOAD_ROOMS] ?: false,
            sendReadReceipts = prefs[Keys.SEND_READ_RECEIPTS] ?: true,
            shareTypingIndicator = prefs[Keys.SHARE_TYPING_INDICATOR] ?: true,
            videoCallQuality = prefs[Keys.VIDEO_CALL_QUALITY]?.let {
                runCatching { VideoCallQuality.valueOf(it) }.getOrNull()
            } ?: VideoCallQuality.BALANCED,
            keepScreenOnInCalls = prefs[Keys.KEEP_SCREEN_ON_CALLS] ?: true,
            callRingtoneEnabled = prefs[Keys.CALL_RINGTONE_ENABLED] ?: true,
            soundEffectsEnabled = prefs[Keys.SOUND_EFFECTS_ENABLED] ?: true,
            allowMeshRelay = prefs[Keys.ALLOW_MESH_RELAY] ?: true,
            hasCompletedSpotlightTour = legacyCompleted || "home_chats" in effectiveSections,
            completedSpotlightSections = effectiveSections,
            isPreferencesHydrated = true,
            ratingFirstLaunchAtMs = prefs[Keys.RATING_FIRST_LAUNCH_AT_MS] ?: 0L,
            ratingLaunchCount = prefs[Keys.RATING_LAUNCH_COUNT] ?: 0,
            ratingPromptCount = prefs[Keys.RATING_PROMPT_COUNT] ?: 0,
            ratingSnoozeUntilMs = prefs[Keys.RATING_SNOOZE_UNTIL_MS] ?: 0L,
            ratingHasRated = prefs[Keys.RATING_HAS_RATED] ?: false,
            ratingNeverShowAgain = prefs[Keys.RATING_NEVER_SHOW_AGAIN] ?: false
        )
    }.flowOn(Dispatchers.IO)

    suspend fun setDisplayName(name: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DISPLAY_NAME] = name.trim().ifEmpty { Build.MODEL.ifBlank { "کاربر پیک" } }
        }
    }

    suspend fun saveProfileAvatarFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        val tempFile = File(context.cacheDir, "tmp_avatar_src_${System.currentTimeMillis()}")
        try {
            val copied = com.example.media.copyUriContentToFile(context, uri, tempFile)
            if (!copied || !tempFile.exists() || tempFile.length() == 0L) {
                return@withContext null
            }
            saveAvatarBitmapFromLocalFile(tempFile)
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    suspend fun saveProfileAvatarFromFile(sourceFile: File): String? = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) return@withContext null
        saveAvatarBitmapFromLocalFile(sourceFile)
    }

    private suspend fun saveAvatarBitmapFromLocalFile(sourceFile: File): String? {
        val savedPath = runCatching {
            val decoded = com.example.media.decodeBitmapForAvatarCrop(sourceFile)
                ?: return@runCatching null
            val square = if (decoded.width == com.example.media.PROFILE_AVATAR_OUTPUT_SIZE &&
                decoded.height == com.example.media.PROFILE_AVATAR_OUTPUT_SIZE &&
                !decoded.hasAlpha()
            ) {
                decoded
            } else {
                com.example.media.cropTransformToSquareBitmap(
                    source = decoded,
                    outputSize = com.example.media.PROFILE_AVATAR_OUTPUT_SIZE
                ).also {
                    if (it !== decoded) decoded.recycle()
                }
            }

            val dir = File(context.filesDir, "media").apply { mkdirs() }
            val outFile = File(dir, "my_profile_avatar_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { fos ->
                if (!square.compress(Bitmap.CompressFormat.JPEG, com.example.media.PROFILE_AVATAR_JPEG_QUALITY, fos)) {
                    square.recycle()
                    return@runCatching null
                }
            }
            square.recycle()
            if (!outFile.exists() || outFile.length() == 0L) return@runCatching null

            dir.listFiles()?.filter {
                it.name.startsWith("my_profile_avatar_") && it.absolutePath != outFile.absolutePath
            }?.forEach { it.delete() }

            outFile.absolutePath
        }.getOrNull()

        if (savedPath != null) {
            context.dataStore.edit { prefs ->
                prefs[Keys.AVATAR_PATH] = savedPath
            }
        }
        return savedPath
    }

    suspend fun clearProfileAvatar() {
        withContext(Dispatchers.IO) {
            val dir = File(context.filesDir, "media")
            dir.listFiles()?.filter { it.name.startsWith("my_profile_avatar_") }?.forEach { it.delete() }
        }
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.AVATAR_PATH)
        }
    }

    suspend fun setVisualStyle(style: ChatVisualStyle) {
        context.dataStore.edit { prefs ->
            prefs[Keys.VISUAL_STYLE] = style.name
        }
    }

    suspend fun setDarkMode(mode: AppDarkMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DARK_MODE] = mode.name
        }
    }

    suspend fun setFontScale(scale: Float) {
        context.dataStore.edit { prefs ->
            prefs[Keys.FONT_SCALE] = clampFontScale(scale)
        }
    }

    suspend fun setConnectionPasswordConfig(enabled: Boolean, password: String) {
        val clean = password.trim()
        context.dataStore.edit { prefs ->
            if (!enabled || clean.isEmpty()) {
                prefs[Keys.REQUIRE_CONNECTION_PASSWORD] = false
                if (!enabled && clean.isEmpty()) {
                    prefs.remove(Keys.CONNECTION_PASSWORD)
                } else if (clean.isNotEmpty()) {
                    prefs[Keys.CONNECTION_PASSWORD] = clean
                }
            } else {
                prefs[Keys.REQUIRE_CONNECTION_PASSWORD] = true
                prefs[Keys.CONNECTION_PASSWORD] = clean
            }
        }
    }

    suspend fun setAppLockConfig(enabled: Boolean, pin: String) {
        val clean = pin.trim()
        context.dataStore.edit { prefs ->
            if (!enabled || clean.length < 4) {
                prefs[Keys.APP_LOCK_ENABLED] = false
                if (!enabled && clean.isEmpty()) {
                    prefs.remove(Keys.APP_LOCK_PIN)
                } else if (clean.length >= 4) {
                    prefs[Keys.APP_LOCK_PIN] = clean
                }
            } else {
                prefs[Keys.APP_LOCK_ENABLED] = true
                prefs[Keys.APP_LOCK_PIN] = clean
            }
        }
    }

    suspend fun setConfirmDownloadPrivate(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.CONFIRM_DOWNLOAD_PRIVATE] = enabled
        }
    }

    suspend fun setConfirmDownloadRooms(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.CONFIRM_DOWNLOAD_ROOMS] = enabled
        }
    }

    suspend fun setSendReadReceipts(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SEND_READ_RECEIPTS] = enabled
        }
    }

    suspend fun setShareTypingIndicator(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SHARE_TYPING_INDICATOR] = enabled
        }
    }

    suspend fun setVideoCallQuality(quality: VideoCallQuality) {
        context.dataStore.edit { prefs ->
            prefs[Keys.VIDEO_CALL_QUALITY] = quality.name
        }
    }

    suspend fun setKeepScreenOnInCalls(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.KEEP_SCREEN_ON_CALLS] = enabled
        }
    }

    suspend fun setCallRingtoneEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.CALL_RINGTONE_ENABLED] = enabled
        }
    }

    suspend fun setSoundEffectsEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SOUND_EFFECTS_ENABLED] = enabled
        }
    }

    suspend fun setAllowMeshRelay(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ALLOW_MESH_RELAY] = enabled
        }
    }

    suspend fun setSpotlightTourCompleted(completed: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SPOTLIGHT_TOUR_COMPLETED] = completed
            val current = prefs[Keys.SPOTLIGHT_COMPLETED_SECTIONS] ?: emptySet()
            prefs[Keys.SPOTLIGHT_COMPLETED_SECTIONS] = if (completed) {
                current + "home_chats"
            } else {
                current - "home_chats"
            }
        }
    }

    suspend fun markSpotlightSectionCompleted(sectionId: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.SPOTLIGHT_COMPLETED_SECTIONS] ?: emptySet()
            prefs[Keys.SPOTLIGHT_COMPLETED_SECTIONS] = current + sectionId
            if (sectionId == "home_chats") {
                prefs[Keys.SPOTLIGHT_TOUR_COMPLETED] = true
            }
        }
    }

    suspend fun resetAllSpotlightTours() {
        context.dataStore.edit { prefs ->
            prefs[Keys.SPOTLIGHT_TOUR_COMPLETED] = false
            prefs.remove(Keys.SPOTLIGHT_COMPLETED_SECTIONS)
        }
    }

    suspend fun recordAppLaunchForRating(nowMs: Long = System.currentTimeMillis()) {
        context.dataStore.edit { prefs ->
            val firstLaunch = prefs[Keys.RATING_FIRST_LAUNCH_AT_MS] ?: 0L
            if (firstLaunch <= 0L) {
                prefs[Keys.RATING_FIRST_LAUNCH_AT_MS] = nowMs
            }
            val currentLaunches = prefs[Keys.RATING_LAUNCH_COUNT] ?: 0
            prefs[Keys.RATING_LAUNCH_COUNT] = currentLaunches + 1
        }
    }

    suspend fun markRatingPromptShown() {
        context.dataStore.edit { prefs ->
            val currentCount = prefs[Keys.RATING_PROMPT_COUNT] ?: 0
            prefs[Keys.RATING_PROMPT_COUNT] = currentCount + 1
        }
    }

    suspend fun snoozeRatingPrompt(
        days: Int = com.example.rating.CafeBazaarRatingHelper.SNOOZE_DAYS,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val snoozeMs = days.coerceAtLeast(1).toLong() * com.example.rating.CafeBazaarRatingHelper.DAY_MS
        context.dataStore.edit { prefs ->
            prefs[Keys.RATING_SNOOZE_UNTIL_MS] = nowMs + snoozeMs
        }
    }

    suspend fun markAppRated() {
        context.dataStore.edit { prefs ->
            prefs[Keys.RATING_HAS_RATED] = true
        }
    }

    suspend fun setRatingNeverShowAgain(neverShow: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.RATING_NEVER_SHOW_AGAIN] = neverShow
        }
    }

    suspend fun resetAllPreferences() {
        context.dataStore.edit { prefs ->
            prefs.clear()
        }
    }

    companion object {
        const val MIN_FONT_SCALE = 0.85f
        const val MAX_FONT_SCALE = 1.35f

        fun clampFontScale(scale: Float): Float = scale.coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE)
    }
}
