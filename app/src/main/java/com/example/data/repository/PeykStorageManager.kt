package com.example.data.repository

import android.content.Context
import androidx.compose.runtime.Immutable
import com.example.data.local.FileDownloadState
import com.example.data.local.PeykDatabase
import com.example.data.prefs.UserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Immutable
data class PeykStorageStats(
    val cacheBytes: Long = 0L,
    val mediaBytes: Long = 0L,
    val gamesBytes: Long = 0L,
    val botsBytes: Long = 0L,
    val pluginsBytes: Long = 0L,
    val databaseBytes: Long = 0L,
    val chatCount: Int = 0,
    val messageCount: Int = 0,
    val callLogCount: Int = 0
) {
    val totalBytes: Long
        get() = cacheBytes + mediaBytes + gamesBytes + botsBytes + pluginsBytes + databaseBytes
}

class PeykStorageManager(
    private val context: Context,
    private val database: PeykDatabase,
    private val chatRepository: ChatRepository,
    private val prefsRepository: UserPreferencesRepository
) {
    suspend fun inspectStorage(): PeykStorageStats = withContext(Dispatchers.IO) {
        val cacheBytes = directorySize(context.cacheDir)
        val mediaDir = File(context.filesDir, "media")
        val mediaBytes = if (mediaDir.exists()) {
            mediaDir.listFiles()?.sumOf { file ->
                if (file.name.startsWith("my_profile_avatar_")) 0L else directorySize(file)
            } ?: 0L
        } else 0L

        val gamesBytes = directorySize(File(context.filesDir, "peyk_games")) +
            directorySize(File(context.filesDir, "peyk_game_archives"))
        val botsBytes = directorySize(File(context.filesDir, "peyk_bots")) +
            directorySize(File(context.filesDir, "peyk_bot_archives"))
        val pluginsBytes = directorySize(File(context.filesDir, "peyk_plugins")) +
            directorySize(File(context.filesDir, "peyk_plugin_archives"))

        val dbFile = context.getDatabasePath("peyk_offline_db")
        val dbBytes = listOf(
            dbFile,
            File("${dbFile.absolutePath}-wal"),
            File("${dbFile.absolutePath}-shm")
        ).sumOf { if (it.exists()) it.length() else 0L }

        val chats = runCatching { database.chatDao().countChats() }.getOrDefault(0)
        val messages = runCatching { database.messageDao().countMessages() }.getOrDefault(0)
        val calls = runCatching { database.callLogDao().countCallLogs() }.getOrDefault(0)

        PeykStorageStats(
            cacheBytes = cacheBytes,
            mediaBytes = mediaBytes,
            gamesBytes = gamesBytes,
            botsBytes = botsBytes,
            pluginsBytes = pluginsBytes,
            databaseBytes = dbBytes,
            chatCount = chats,
            messageCount = messages,
            callLogCount = calls
        )
    }

    suspend fun clearTempCache(): Long = withContext(Dispatchers.IO) {
        val before = directorySize(context.cacheDir)
        context.cacheDir.listFiles()?.forEach { child ->
            runCatching { child.deleteRecursively() }
        }
        val after = directorySize(context.cacheDir)
        (before - after).coerceAtLeast(0L)
    }

    suspend fun clearChatMediaFiles(): Long = withContext(Dispatchers.IO) {
        val mediaDir = File(context.filesDir, "media")
        var freed = 0L
        if (mediaDir.exists()) {
            mediaDir.listFiles()?.forEach { file ->
                if (!file.name.startsWith("my_profile_avatar_")) {
                    val len = directorySize(file)
                    if (runCatching { file.deleteRecursively() }.getOrDefault(false)) {
                        freed += len
                    }
                }
            }
        }
        database.messageDao().clearAllMediaFilePaths(FileDownloadState.NONE)
        freed
    }

    suspend fun clearCallLogs() = withContext(Dispatchers.IO) {
        database.callLogDao().clearAll()
    }

    suspend fun clearAllAppData(resetPreferences: Boolean) = withContext(Dispatchers.IO) {
        database.messageDao().clearAllMessages()
        database.groupMemberDao().clearAllMembers()
        database.chatDao().clearAllChats()
        database.callLogDao().clearAll()
        database.installedGameDao().clearAllGames()
        database.groupBotDao().clearAllGroupBots()
        database.installedBotDao().clearAllBots()
        database.pluginStorageDao().clearAllStorage()
        database.installedPluginDao().clearAllPlugins()
        database.meshDao().clearAllQueuedPackets()
        database.meshDao().clearAllSeenPackets()
        database.meshDao().clearAllKnownPeers()

        runCatching { File(context.filesDir, "peyk_games").deleteRecursively() }
        runCatching { File(context.filesDir, "peyk_game_archives").deleteRecursively() }
        runCatching { File(context.filesDir, "peyk_bots").deleteRecursively() }
        runCatching { File(context.filesDir, "peyk_bot_archives").deleteRecursively() }
        runCatching { File(context.filesDir, "peyk_plugins").deleteRecursively() }
        runCatching { File(context.filesDir, "peyk_plugin_archives").deleteRecursively() }

        val mediaDir = File(context.filesDir, "media")
        if (mediaDir.exists()) {
            mediaDir.listFiles()?.forEach { file ->
                if (resetPreferences || !file.name.startsWith("my_profile_avatar_")) {
                    runCatching { file.deleteRecursively() }
                }
            }
        }
        context.cacheDir.listFiles()?.forEach { child ->
            runCatching { child.deleteRecursively() }
        }
        runCatching {
            context.getSharedPreferences("peyk_viewed_channel_msgs", Context.MODE_PRIVATE)
                .edit().clear().apply()
        }

        if (resetPreferences) {
            runCatching {
                context.getSharedPreferences("peyk_mesh_identity", Context.MODE_PRIVATE)
                    .edit().clear().apply()
            }
            prefsRepository.resetAllPreferences()
        }

        chatRepository.ensureSavedMessagesExists()
    }

    companion object {
        fun directorySize(file: File): Long {
            if (!file.exists()) return 0L
            if (file.isFile) return file.length()
            var total = 0L
            file.listFiles()?.forEach { child ->
                total += directorySize(child)
            }
            return total
        }
    }
}
