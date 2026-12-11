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
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.AppDarkMode
import com.example.ui.theme.ChatVisualStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "peyk_settings")

data class UserSettings(
    val displayName: String = Build.MODEL.ifBlank { "کاربر پیک" },
    val avatarPath: String? = null,
    val chatVisualStyle: ChatVisualStyle = ChatVisualStyle.TELEGRAM,
    val darkMode: AppDarkMode = AppDarkMode.SYSTEM,
    val hasCompletedSpotlightTour: Boolean = false,
    val completedSpotlightSections: Set<String> = emptySet(),
    val isPreferencesHydrated: Boolean = false
)

class UserPreferencesRepository(private val context: Context) {
    private object Keys {
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val AVATAR_PATH = stringPreferencesKey("avatar_path")
        val VISUAL_STYLE = stringPreferencesKey("visual_style")
        val DARK_MODE = stringPreferencesKey("dark_mode")
        val SPOTLIGHT_TOUR_COMPLETED = booleanPreferencesKey("spotlight_tour_completed")
        val SPOTLIGHT_COMPLETED_SECTIONS = stringSetPreferencesKey("spotlight_completed_sections")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val rawAvatar = prefs[Keys.AVATAR_PATH]
        val validAvatar = if (!rawAvatar.isNullOrBlank() && File(rawAvatar).exists()) rawAvatar else null
        val legacyCompleted = prefs[Keys.SPOTLIGHT_TOUR_COMPLETED] ?: false
        val savedSections = prefs[Keys.SPOTLIGHT_COMPLETED_SECTIONS] ?: emptySet()
        val effectiveSections = if (legacyCompleted) savedSections + "home_chats" else savedSections
        UserSettings(
            displayName = prefs[Keys.DISPLAY_NAME] ?: Build.MODEL.ifBlank { "کاربر پیک" },
            avatarPath = validAvatar,
            chatVisualStyle = prefs[Keys.VISUAL_STYLE]?.let {
                runCatching { ChatVisualStyle.valueOf(it) }.getOrNull()
            } ?: ChatVisualStyle.TELEGRAM,
            darkMode = prefs[Keys.DARK_MODE]?.let {
                runCatching { AppDarkMode.valueOf(it) }.getOrNull()
            } ?: AppDarkMode.SYSTEM,
            hasCompletedSpotlightTour = legacyCompleted || "home_chats" in effectiveSections,
            completedSpotlightSections = effectiveSections,
            isPreferencesHydrated = true
        )
    }

    suspend fun setDisplayName(name: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DISPLAY_NAME] = name.trim().ifEmpty { Build.MODEL.ifBlank { "کاربر پیک" } }
        }
    }

    suspend fun saveProfileAvatarFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        val tempFile = File(context.cacheDir, "tmp_avatar_src_${System.currentTimeMillis()}")
        try {
            val copied = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        input.copyTo(output) > 0L
                    }
                } ?: false
            }.getOrDefault(false)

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
            val decoded = decodeOrientedBitmap(sourceFile, maxDim = 512) ?: return@runCatching null
            val scale = minOf(512f / decoded.width, 512f / decoded.height, 1f)
            val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
            val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
            val scaled = if (targetW != decoded.width || targetH != decoded.height) {
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                    if (it != decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            val dir = File(context.filesDir, "media").apply { mkdirs() }
            val outFile = File(dir, "my_profile_avatar_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { fos ->
                if (!scaled.compress(Bitmap.CompressFormat.JPEG, 88, fos)) {
                    scaled.recycle()
                    return@runCatching null
                }
            }
            scaled.recycle()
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

    private fun decodeOrientedBitmap(file: File, maxDim: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val imageDecoderBitmap = runCatching {
                val source = ImageDecoder.createSource(file)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    if (w > 0 && h > 0 && (w > maxDim * 2 || h > maxDim * 2)) {
                        val ratio = maxOf(w.toFloat() / (maxDim * 2f), h.toFloat() / (maxDim * 2f))
                        val sample = ratio.toInt().coerceAtLeast(1)
                        decoder.setTargetSampleSize(sample)
                    }
                }
            }.getOrNull()
            if (imageDecoderBitmap != null) return imageDecoderBitmap
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var inSampleSize = 1
        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            while ((bounds.outWidth / inSampleSize) > maxDim * 2 ||
                (bounds.outHeight / inSampleSize) > maxDim * 2
            ) {
                inSampleSize *= 2
            }
        }
        val opts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            this.inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        val exifOrientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val degrees = when (exifOrientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return raw
        val matrix = Matrix().apply { postRotate(degrees) }
        return runCatching {
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
                if (it != raw) raw.recycle()
            }
        }.getOrDefault(raw)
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
}
