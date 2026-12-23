package com.example.bots

import android.content.Context
import android.net.Uri
import com.example.data.local.GroupBotDao
import com.example.data.local.GroupBotEntity
import com.example.data.local.InstalledBotDao
import com.example.data.local.InstalledBotEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class PeykBotPackageManager(
    private val context: Context,
    private val installedBotDao: InstalledBotDao,
    private val groupBotDao: GroupBotDao
) {
    private val jsonCodec = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    fun observeAllBots(): Flow<List<InstalledBotEntity>> = installedBotDao.observeAllBots()
    fun observeGroupBots(chatId: String): Flow<List<GroupBotEntity>> = groupBotDao.observeGroupBots(chatId)

    suspend fun getAllBots(): List<InstalledBotEntity> = withContext(Dispatchers.IO) {
        installedBotDao.getAllBots()
    }

    suspend fun getBot(botId: String): InstalledBotEntity? = withContext(Dispatchers.IO) {
        installedBotDao.getBot(botId)
    }

    suspend fun getGroupBots(chatId: String): List<GroupBotEntity> = withContext(Dispatchers.IO) {
        groupBotDao.getGroupBots(chatId)
    }

    suspend fun getEnabledGroupBots(chatId: String): List<GroupBotEntity> = withContext(Dispatchers.IO) {
        groupBotDao.getEnabledGroupBots(chatId)
    }

    fun getArchiveFile(bot: InstalledBotEntity): File? {
        val file = File(bot.packagePath)
        return if (file.exists() && file.length() > 0L) file else null
    }

    fun readBotEntryScript(bot: InstalledBotEntity): String? {
        val root = File(bot.extractDir)
        val entry = PeykBotArchiveSecurity.resolveSafeChild(
            root,
            PeykBotArchiveSecurity.normalizeRelativePath(bot.entryPoint).ifBlank { "bot.js" }
        ) ?: return null
        if (!entry.exists() || !entry.isFile || entry.length() > PeykBotArchiveSecurity.MAX_BOT_SCRIPT_BYTES) {
            return null
        }
        return runCatching { entry.readText(Charsets.UTF_8).removePrefix("\uFEFF") }.getOrNull()
    }

    fun parseCommands(bot: InstalledBotEntity): List<BotCommandSpec> {
        if (bot.commandsJson.isBlank()) return emptyList()
        return runCatching { jsonCodec.decodeFromString<List<BotCommandSpec>>(bot.commandsJson) }
            .getOrDefault(emptyList())
    }

    fun parseTriggers(bot: InstalledBotEntity): BotTriggersSpec {
        if (bot.triggersJson.isBlank()) return BotTriggersSpec()
        return runCatching { jsonCodec.decodeFromString<BotTriggersSpec>(bot.triggersJson) }
            .getOrDefault(BotTriggersSpec())
    }

    fun parseRequestedPermissions(bot: InstalledBotEntity): List<BotPermission> {
        if (bot.requestedPermissionsCsv.isBlank()) return emptyList()
        return bot.requestedPermissionsCsv.split(',')
            .mapNotNull { BotPermission.fromId(it) }
            .distinct()
    }

    suspend fun attachBotToGroup(
        chatId: String,
        botId: String,
        grantedPermissions: Set<BotPermission>
    ) = withContext(Dispatchers.IO) {
        val bot = installedBotDao.getBot(botId) ?: return@withContext
        val allowedSubset = parseRequestedPermissions(bot).toSet().intersect(grantedPermissions)
        val existing = groupBotDao.getGroupBot(chatId, botId)
        val entity = GroupBotEntity(
            chatId = chatId,
            botId = botId,
            isEnabled = true,
            grantedPermissionsCsv = BotPermission.toCsv(allowedSubset),
            storageJson = existing?.storageJson ?: "{}",
            lastError = null,
            lastRunAt = existing?.lastRunAt ?: 0L,
            runCount = existing?.runCount ?: 0,
            addedAt = existing?.addedAt ?: System.currentTimeMillis()
        )
        groupBotDao.upsertGroupBot(entity)
    }

    suspend fun setGroupBotEnabled(chatId: String, botId: String, enabled: Boolean) =
        withContext(Dispatchers.IO) {
            groupBotDao.setEnabled(chatId, botId, enabled)
        }

    suspend fun updateGroupBotPermissions(
        chatId: String,
        botId: String,
        grantedPermissions: Set<BotPermission>
    ) = withContext(Dispatchers.IO) {
        val bot = installedBotDao.getBot(botId) ?: return@withContext
        val allowedSubset = parseRequestedPermissions(bot).toSet().intersect(grantedPermissions)
        groupBotDao.updatePermissions(chatId, botId, BotPermission.toCsv(allowedSubset))
    }

    suspend fun clearGroupBotStorage(chatId: String, botId: String) = withContext(Dispatchers.IO) {
        groupBotDao.clearStorage(chatId, botId)
    }

    suspend fun removeBotFromGroup(chatId: String, botId: String) = withContext(Dispatchers.IO) {
        groupBotDao.removeGroupBot(chatId, botId)
    }

    suspend fun uninstallBot(botId: String) = withContext(Dispatchers.IO) {
        val existing = installedBotDao.getBot(botId)
        groupBotDao.removeAllByBotId(botId)
        installedBotDao.deleteBot(botId)
        existing?.let {
            runCatching { File(it.extractDir).deleteRecursively() }
            runCatching { File(it.packagePath).delete() }
        }
    }

    suspend fun installFromUri(uri: Uri): Result<InstalledBotEntity> = withContext(Dispatchers.IO) {
        val tempDir = File(context.cacheDir, "bot_import_tmp")
        if (!tempDir.exists()) tempDir.mkdirs()
        val tempArchive = File(tempDir, "import_${UUID.randomUUID()}.$BOT_PACKAGE_EXTENSION")
        try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(
                    IllegalArgumentException("امکان خواندن فایل ربات انتخاب‌شده وجود ندارد.")
                )
            stream.use { input ->
                FileOutputStream(tempArchive).use { output ->
                    val buffer = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > PeykBotArchiveSecurity.MAX_UNCOMPRESSED_BYTES) {
                            return@withContext Result.failure(
                                IllegalArgumentException("حجم بسته ربات بیش از حد مجاز (۵ مگابایت) است.")
                            )
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }
            installFromArchiveFile(tempArchive)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { tempArchive.delete() }
        }
    }

    suspend fun installFromArchiveFile(
        archiveFile: File,
        expectedChecksum: String? = null,
        expectedBotId: String? = null
    ): Result<InstalledBotEntity> = withContext(Dispatchers.IO) {
        if (!archiveFile.exists() || archiveFile.length() == 0L) {
            return@withContext Result.failure(
                IllegalArgumentException("فایل بسته ربات یافت نشد یا خالی است.")
            )
        }
        if (archiveFile.length() > PeykBotArchiveSecurity.MAX_UNCOMPRESSED_BYTES) {
            return@withContext Result.failure(
                IllegalArgumentException("حجم فایل بسته ربات بیش از حد مجاز ۵ مگابایت است.")
            )
        }

        val stagingDir = File(context.cacheDir, "bot_staging_${UUID.randomUUID()}")
        try {
            stagingDir.mkdirs()
            PeykBotArchiveSecurity.extractZipSafely(archiveFile, stagingDir)

            val contentRoot = PeykBotArchiveSecurity.resolveContentRoot(stagingDir)
                ?: return@withContext Result.failure(
                    IllegalArgumentException("فایل manifest.json در ریشه بسته ربات پیدا نشد.")
                )

            val manifestFile = File(contentRoot, "manifest.json")
            if (manifestFile.length() > PeykBotArchiveSecurity.MAX_MANIFEST_BYTES) {
                return@withContext Result.failure(
                    IllegalArgumentException("حجم فایل manifest.json بیش از سقف مجاز ۶۴ کیلوبایت است.")
                )
            }
            val manifestRaw = manifestFile.readText(Charsets.UTF_8).removePrefix("\uFEFF")
            val manifest = runCatching {
                jsonCodec.decodeFromString<PeykBotManifest>(manifestRaw)
            }.getOrElse {
                return@withContext Result.failure(
                    IllegalArgumentException("ساختار manifest.json نامعتبر است: ${it.message}")
                )
            }

            PeykBotArchiveSecurity.validateManifest(manifest, contentRoot, expectedBotId)?.let { err ->
                return@withContext Result.failure(IllegalArgumentException(err))
            }

            // Pack and verify SHA-256 BEFORE overwriting any existing installation.
            val stagedArchive = File(stagingDir, "normalized.$BOT_PACKAGE_EXTENSION")
            PeykBotArchiveSecurity.packDirectoryToArchive(contentRoot, stagedArchive)
            val checksum = PeykBotArchiveSecurity.computeSha256(stagedArchive)
            if (!expectedChecksum.isNullOrBlank()) {
                val rawChecksum = PeykBotArchiveSecurity.computeSha256(archiveFile)
                if (!expectedChecksum.equals(checksum, ignoreCase = true) &&
                    !expectedChecksum.equals(rawChecksum, ignoreCase = true)
                ) {
                    return@withContext Result.failure(
                        SecurityException("کد امنیتی (SHA-256) بسته ربات مطابقت ندارد.")
                    )
                }
            }

            val safeId = manifest.botId.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val botsRoot = getBotsExtractRootDir()
            val finalExtractDir = File(botsRoot, safeId)
            if (!finalExtractDir.canonicalPath.startsWith(botsRoot.canonicalPath + File.separator)) {
                return@withContext Result.failure(SecurityException("مسیر نصب ربات نامعتبر است."))
            }
            val archiveRoot = getBotArchivesDir()
            val normalizedArchive = File(archiveRoot, "$safeId.$BOT_PACKAGE_EXTENSION")
            if (!normalizedArchive.canonicalPath.startsWith(archiveRoot.canonicalPath + File.separator)) {
                return@withContext Result.failure(SecurityException("مسیر آرشیو ربات نامعتبر است."))
            }

            // Swap directories and normalized archive atomically so a mid-copy failure preserves previous version.
            val nextExtractDir = File(botsRoot, "${safeId}.tmp_${UUID.randomUUID()}")
            val backupExtractDir = File(botsRoot, "${safeId}.bak_${UUID.randomUUID()}")
            val nextArchive = File(archiveRoot, "${safeId}.tmp_${UUID.randomUUID()}.$BOT_PACKAGE_EXTENSION")
            val backupArchive = File(archiveRoot, "${safeId}.bak_${UUID.randomUUID()}.$BOT_PACKAGE_EXTENSION")
            try {
                nextExtractDir.mkdirs()
                contentRoot.copyRecursively(nextExtractDir, overwrite = true)
                stagedArchive.copyTo(nextArchive, overwrite = true)

                val hadOldDir = finalExtractDir.exists()
                val hadOldArchive = normalizedArchive.exists()
                if (hadOldDir && !finalExtractDir.renameTo(backupExtractDir)) {
                    throw IllegalStateException("خطا در آماده‌سازی جایگزینی پوشه ربات.")
                }
                if (!nextExtractDir.renameTo(finalExtractDir)) {
                    if (hadOldDir) backupExtractDir.renameTo(finalExtractDir)
                    throw IllegalStateException("خطا در نصب نسخه جدید ربات.")
                }
                if (hadOldArchive && !normalizedArchive.renameTo(backupArchive)) {
                    finalExtractDir.deleteRecursively()
                    if (hadOldDir) backupExtractDir.renameTo(finalExtractDir)
                    throw IllegalStateException("خطا در آماده‌سازی جایگزینی آرشیو ربات.")
                }
                if (!nextArchive.renameTo(normalizedArchive)) {
                    if (hadOldArchive) backupArchive.renameTo(normalizedArchive)
                    finalExtractDir.deleteRecursively()
                    if (hadOldDir) backupExtractDir.renameTo(finalExtractDir)
                    throw IllegalStateException("خطا در ذخیره آرشیو جدید ربات.")
                }
                runCatching { backupExtractDir.deleteRecursively() }
                runCatching { backupArchive.delete() }
            } catch (swapErr: Exception) {
                runCatching { nextExtractDir.deleteRecursively() }
                runCatching { nextArchive.delete() }
                throw swapErr
            }

            val resolvedEntry = PeykBotArchiveSecurity.normalizeRelativePath(manifest.entryPoint)
                .substringBefore('?')
                .ifBlank { "bot.js" }
            val resolvedIcon = manifest.icon
                ?.let { PeykBotArchiveSecurity.normalizeRelativePath(it).substringBefore('?') }
                ?.takeIf { rel ->
                    val ext = rel.substringAfterLast('.', "").lowercase()
                    rel.isNotBlank() &&
                        ext in PeykBotArchiveSecurity.ALLOWED_ICON_EXTENSIONS &&
                        PeykBotArchiveSecurity.resolveSafeChild(finalExtractDir, rel)?.exists() == true
                }
                ?.let { File(finalExtractDir, it).absolutePath }

            val cleanPerms = manifest.permissions
                .mapNotNull { BotPermission.fromId(it) }
                .distinct()
            val cleanCommands = manifest.commands
                .map { cmd ->
                    BotCommandSpec(
                        name = cmd.name.trim().removePrefix("/").lowercase(),
                        description = cmd.description.trim().take(120)
                    )
                }
                .distinctBy { it.name }
                .take(25)

            val entity = InstalledBotEntity(
                botId = manifest.botId,
                name = manifest.name.trim(),
                description = manifest.description.trim(),
                author = manifest.author.trim().ifBlank { "کاربر پیک" },
                version = manifest.version.trim().ifBlank { "1.0.0" },
                category = BotCategory.fromId(manifest.category).id,
                entryPoint = resolvedEntry,
                iconPath = resolvedIcon,
                extractDir = finalExtractDir.absolutePath,
                packagePath = normalizedArchive.absolutePath,
                checksumSha256 = checksum,
                requestedPermissionsCsv = BotPermission.toCsv(cleanPerms),
                commandsJson = jsonCodec.encodeToString(cleanCommands),
                triggersJson = jsonCodec.encodeToString(manifest.triggers),
                installedAt = System.currentTimeMillis()
            )
            installedBotDao.upsertBot(entity)
            Result.success(entity)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { stagingDir.deleteRecursively() }
        }
    }

    suspend fun installStarterSampleBot(): Result<InstalledBotEntity> = withContext(Dispatchers.IO) {
        val tempFile = createStarterSampleArchiveFile()
        try {
            installFromArchiveFile(tempFile)
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    suspend fun exportStarterSamplePackage(): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val exportDir = File(context.cacheDir, "exported_bots")
            if (!exportDir.exists()) exportDir.mkdirs()
            val outFile = File(exportDir, "Peyk_GroupHelper_Sample.$BOT_PACKAGE_EXTENSION")
            val created = createStarterSampleArchiveFile()
            created.copyTo(outFile, overwrite = true)
            created.delete()
            outFile
        }
    }

    private fun createStarterSampleArchiveFile(): File {
        val buildDir = File(context.cacheDir, "bot_starter_build_${UUID.randomUUID()}")
        buildDir.mkdirs()
        val archiveFile = File(context.cacheDir, "bot_starter_${UUID.randomUUID()}.$BOT_PACKAGE_EXTENSION")
        try {
            File(buildDir, "manifest.json").writeText(SAMPLE_GROUP_BOT_MANIFEST_JSON, Charsets.UTF_8)
            File(buildDir, "bot.js").writeText(SAMPLE_GROUP_BOT_JS, Charsets.UTF_8)
            PeykBotArchiveSecurity.packDirectoryToArchive(buildDir, archiveFile)
            return archiveFile
        } finally {
            runCatching { buildDir.deleteRecursively() }
        }
    }

    private fun getBotsExtractRootDir(): File {
        val dir = File(context.filesDir, "peyk_bots")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun getBotArchivesDir(): File {
        val dir = File(context.filesDir, "peyk_bot_archives")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }
}
