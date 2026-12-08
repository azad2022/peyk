package com.example.data.prefs

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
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
    val darkMode: AppDarkMode = AppDarkMode.SYSTEM
)

class UserPreferencesRepository(private val context: Context) {
    private object Keys {
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val AVATAR_PATH = stringPreferencesKey("avatar_path")
        val VISUAL_STYLE = stringPreferencesKey("visual_style")
        val DARK_MODE = stringPreferencesKey("dark_mode")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val rawAvatar = prefs[Keys.AVATAR_PATH]
        val validAvatar = if (!rawAvatar.isNullOrBlank() && File(rawAvatar).exists()) rawAvatar else null
        UserSettings(
            displayName = prefs[Keys.DISPLAY_NAME] ?: Build.MODEL.ifBlank { "کاربر پیک" },
            avatarPath = validAvatar,
            chatVisualStyle = prefs[Keys.VISUAL_STYLE]?.let {
                runCatching { ChatVisualStyle.valueOf(it) }.getOrNull()
            } ?: ChatVisualStyle.TELEGRAM,
            darkMode = prefs[Keys.DARK_MODE]?.let {
                runCatching { AppDarkMode.valueOf(it) }.getOrNull()
            } ?: AppDarkMode.SYSTEM
        )
    }

    suspend fun setDisplayName(name: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DISPLAY_NAME] = name.trim().ifEmpty { Build.MODEL }
        }
    }

    suspend fun saveProfileAvatarFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        val savedPath = runCatching {
            val original = com.example.data.repository.ChatRepository.decodeSampledBitmapFromUri(context, uri, 512)
                ?: return@runCatching null
            val maxDim = 512
            val scale = minOf(maxDim.toFloat() / original.width, maxDim.toFloat() / original.height, 1f)
            val targetW = (original.width * scale).toInt().coerceAtLeast(1)
            val targetH = (original.height * scale).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(original, targetW, targetH, true)
            if (scaled != original) original.recycle()

            val dir = File(context.filesDir, "media").apply { mkdirs() }
            val outFile = File(dir, "my_profile_avatar_${System.currentTimeMillis()}.jpg")
            dir.listFiles()?.filter { it.name.startsWith("my_profile_avatar_") }?.forEach { it.delete() }

            FileOutputStream(outFile).use { fos ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 86, fos)
            }
            scaled.recycle()
            outFile.absolutePath
        }.getOrNull()

        if (savedPath != null) {
            context.dataStore.edit { prefs ->
                prefs[Keys.AVATAR_PATH] = savedPath
            }
        }
        savedPath
    }

    suspend fun saveProfileAvatarFromFile(sourceFile: File): String? = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) return@withContext null
        saveProfileAvatarFromUri(Uri.fromFile(sourceFile))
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
}
