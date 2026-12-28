package com.example.plugins

import android.content.Context
import android.content.res.AssetManager
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.local.ChatPluginConfigDao
import com.example.data.local.ChatPluginConfigEntity
import com.example.data.local.InstalledPluginDao
import com.example.data.local.InstalledPluginEntity
import com.example.data.local.PluginSessionDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class PendingPluginPreview(
    val archiveFile: File,
    val validated: ValidatedPluginPackage,
    val isUpdate: Boolean,
    val existingVersion: String?,
    val isOfficialVerified: Boolean,
    val sourceDisplayName: String,
    val trustEvaluation: PluginTrustEvaluation = PluginTrustEvaluation(
        tier = if (isOfficialVerified) PluginTrustTier.OFFICIAL else PluginTrustTier.UNVERIFIED,
        isOfficial = isOfficialVerified,
        isTrusted = isOfficialVerified,
        isSignatureValid = isOfficialVerified,
        publisherId = null,
        publisherName = null,
        reasonFa = ""
    ),
    val isPublisherKeyChanged: Boolean = false
)

data class PluginInstallResult(
    val plugin: InstalledPluginEntity,
    val isUpdate: Boolean,
    val preservedStorageRecords: Int
)

/**
 * Manages installation, inspection, upgrade (preserving private storage),
 * uninstallation, export/sharing, per-chat activation, and official bundled plugin provisioning
 * for `.peykplugin` archives.
 */
class PluginPackageManager(
    private val context: Context,
    private val installedPluginDao: InstalledPluginDao,
    private val storageRepository: PluginStorageRepository,
    private val permissionManager: PluginPermissionManager,
    private val chatPluginConfigDao: ChatPluginConfigDao? = null,
    private val errorLogRepository: PluginErrorLogRepository? = null,
    private val taskScheduler: PluginTaskScheduler? = null,
    private val eventBus: PluginEventBus? = null,
    private val sessionDao: PluginSessionDao? = null,
    private val sessionManager: PluginSessionManager? = null,
    private val intentBus: PluginIntentBus? = null
) {
    private val packageMutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val pluginsRootDir: File get() = File(context.filesDir, "peyk_plugins")
    private val archivesRootDir: File get() = File(context.filesDir, "peyk_plugin_archives")
    private val tempImportDir: File get() = File(context.cacheDir, "plugin_import_staging")
    private val exportCacheDir: File get() = File(context.cacheDir, "exported_plugins")

    val installedPluginsFlow: Flow<List<InstalledPluginEntity>> =
        installedPluginDao.observeInstalledPlugins()

    suspend fun getAllPlugins(): List<InstalledPluginEntity> = withContext(Dispatchers.IO) {
        installedPluginDao.getAllPlugins()
    }

    suspend fun getPluginById(pluginId: String): InstalledPluginEntity? = withContext(Dispatchers.IO) {
        installedPluginDao.getPluginById(pluginId)
    }

    /**
     * Copies a user-selected `.peykplugin` Uri into a private cache staging file,
     * validates its archive & manifest without installing yet, so the UI can show
     * permissions, update notice, or untrusted package warning before committing.
     */
    suspend fun inspectArchiveFromUri(uri: Uri): Result<PendingPluginPreview> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = resolveDisplayName(uri) ?: "plugin.${PeykPluginConstants.PLUGIN_PACKAGE_EXTENSION}"
            tempImportDir.mkdirs()
            val stagedZip = File(tempImportDir, "pending_${UUID.randomUUID()}.${PeykPluginConstants.PLUGIN_PACKAGE_EXTENSION}")
            val stagedExtract = File(tempImportDir, "extract_${UUID.randomUUID()}")
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    PluginArchiveSecurity.copyStreamWithLimit(input, stagedZip)
                } ?: throw PluginSecurityException("امکان خواندن فایل انتخاب‌شده وجود ندارد.")

                val validated = PluginArchiveSecurity.extractAndValidateArchive(stagedZip, stagedExtract)
                val existing = installedPluginDao.getPluginById(validated.manifest.pluginId)
                val trustEval = permissionManager.resolveTrustEvaluation(
                    manifest = validated.manifest,
                    archiveChecksumSha256 = validated.checksumSha256,
                    canonicalSigningDigestSha256 = validated.signingDigestSha256,
                    installedFromBundledOfficial = false
                )
                val oldKey = existing?.publicKeyBase64?.trim().orEmpty()
                val newKey = validated.manifest.publisher?.publicKeyBase64?.trim().orEmpty()
                val keyChanged = oldKey.isNotEmpty() && newKey.isNotEmpty() && oldKey != newKey
                PendingPluginPreview(
                    archiveFile = stagedZip,
                    validated = validated,
                    isUpdate = existing != null,
                    existingVersion = existing?.version,
                    isOfficialVerified = trustEval.isOfficial,
                    sourceDisplayName = displayName,
                    trustEvaluation = trustEval,
                    isPublisherKeyChanged = keyChanged
                )
            } catch (e: Exception) {
                runCatching { stagedZip.delete() }
                throw e
            } finally {
                runCatching { stagedExtract.deleteRecursively() }
            }
        }
    }

    fun discardPendingPreview(preview: PendingPluginPreview) {
        runCatching { preview.archiveFile.delete() }
    }

    suspend fun installFromArchiveFile(
        archiveFile: File,
        installedFromBundledOfficial: Boolean = false,
        selectedCapabilities: Set<PluginCapability>? = null
    ): Result<PluginInstallResult> = withContext(Dispatchers.IO) {
        packageMutex.withLock {
        runCatching {
            pluginsRootDir.mkdirs()
            archivesRootDir.mkdirs()
            tempImportDir.mkdirs()

            val stagingDir = File(tempImportDir, "commit_${UUID.randomUUID()}")
            val backupDir = File(tempImportDir, "backup_${UUID.randomUUID()}")
            val archiveBackupFile = File(tempImportDir, "archive_backup_${UUID.randomUUID()}")
            var movedOldToBackup = false
            var movedArchiveToBackup = false
            var targetDirRef: File? = null
            var targetArchiveRef: File? = null
            var tempArchiveCopyRef: File? = null

            try {
                val validated = PluginArchiveSecurity.extractAndValidateArchive(archiveFile, stagingDir)
                val pluginId = validated.manifest.pluginId
                val existing = installedPluginDao.getPluginById(pluginId)
                val existingRecords = if (existing != null) {
                    storageRepository.countRecords(pluginId)
                } else 0

                val safeFolderName = sanitizeFolderName(pluginId)
                val finalExtractDir = File(pluginsRootDir, safeFolderName)
                targetDirRef = finalExtractDir
                val finalArchiveFile = File(
                    archivesRootDir,
                    "$safeFolderName.${PeykPluginConstants.PLUGIN_PACKAGE_EXTENSION}"
                )
                targetArchiveRef = finalArchiveFile
                val tempArchiveCopy = File(
                    archivesRootDir,
                    "$safeFolderName.tmp.${PeykPluginConstants.PLUGIN_PACKAGE_EXTENSION}"
                )
                tempArchiveCopyRef = tempArchiveCopy

                // Copy archive atomically before touching live directory
                archiveFile.copyTo(tempArchiveCopy, overwrite = true)

                // Atomic swap of extracted directory so failed installs never corrupt existing plugin
                if (finalExtractDir.exists()) {
                    if (backupDir.exists()) backupDir.deleteRecursively()
                    if (!finalExtractDir.renameTo(backupDir)) {
                        finalExtractDir.copyRecursively(backupDir, overwrite = true)
                        finalExtractDir.deleteRecursively()
                    }
                    movedOldToBackup = true
                }

                if (!stagingDir.renameTo(finalExtractDir)) {
                    stagingDir.copyRecursively(finalExtractDir, overwrite = true)
                    stagingDir.deleteRecursively()
                }

                if (finalArchiveFile.exists()) {
                    if (archiveBackupFile.exists()) archiveBackupFile.delete()
                    if (!finalArchiveFile.renameTo(archiveBackupFile)) {
                        finalArchiveFile.copyTo(archiveBackupFile, overwrite = true)
                        finalArchiveFile.delete()
                    }
                    movedArchiveToBackup = true
                }
                if (!tempArchiveCopy.renameTo(finalArchiveFile)) {
                    tempArchiveCopy.copyTo(finalArchiveFile, overwrite = true)
                    tempArchiveCopy.delete()
                }

                val trustEval = permissionManager.resolveTrustEvaluation(
                    manifest = validated.manifest,
                    archiveChecksumSha256 = validated.checksumSha256,
                    canonicalSigningDigestSha256 = validated.signingDigestSha256,
                    installedFromBundledOfficial = installedFromBundledOfficial
                )

                val iconAbsPath = validated.normalizedIconPath?.let { rel ->
                    PluginArchiveSecurity.resolveSafeAssetFile(finalExtractDir, rel)?.absolutePath
                }

                val now = System.currentTimeMillis()
                val entity = InstalledPluginEntity(
                    pluginId = pluginId,
                    name = validated.manifest.name,
                    description = validated.manifest.description,
                    version = validated.manifest.version,
                    author = validated.manifest.author,
                    minPeykApiVersion = validated.manifest.minPeykApiVersion,
                    schemaVersion = validated.manifest.schemaVersion,
                    runtime = validated.manifest.runtime,
                    entryPoint = validated.normalizedEntryPoint,
                    iconPath = iconAbsPath,
                    extractDir = finalExtractDir.absolutePath,
                    packagePath = finalArchiveFile.absolutePath,
                    checksumSha256 = validated.checksumSha256,
                    capabilitiesCsv = PluginPermissionManager.toCsv(validated.grantedCapabilities),
                    isOfficial = trustEval.isOfficial,
                    isTrusted = trustEval.isTrusted,
                    trustTier = trustEval.tier.id,
                    publisherId = trustEval.publisherId,
                    publisherName = trustEval.publisherName,
                    publicKeyBase64 = validated.manifest.publisher?.publicKeyBase64,
                    signatureBase64 = validated.manifest.signature?.valueBase64,
                    isEnabled = existing?.isEnabled ?: true,
                    sdkVersion = validated.manifest.sdkVersion,
                    contributionsJson = validated.manifest.contributions?.let { json.encodeToString(it) } ?: "{}",
                    eventSubscriptionsJson = json.encodeToString(validated.manifest.events),
                    sessionConfigJson = validated.manifest.session?.let { json.encodeToString(it) } ?: "{}",
                    resourceLimitsJson = validated.manifest.resourceLimits?.let { json.encodeToString(it) } ?: "{}",
                    installedAt = existing?.installedAt ?: now,
                    updatedAt = now
                )
                // Existing plugin_storage records are strictly preserved across upgrades!
                installedPluginDao.upsertPlugin(entity)
                permissionManager.recordInstallOrUpgradeGrants(
                    pluginId = pluginId,
                    requestedCapabilities = validated.grantedCapabilities,
                    isUpdate = existing != null,
                    selectedCapabilities = selectedCapabilities,
                    grantAllForBundledOfficial = installedFromBundledOfficial
                )

                if (movedOldToBackup) {
                    runCatching { backupDir.deleteRecursively() }
                }
                if (movedArchiveToBackup) {
                    runCatching { archiveBackupFile.delete() }
                }

                PluginInstallResult(
                    plugin = entity,
                    isUpdate = existing != null,
                    preservedStorageRecords = existingRecords
                )
            } catch (e: Exception) {
                if (movedOldToBackup && backupDir.exists() && targetDirRef != null) {
                    runCatching {
                        if (targetDirRef.exists()) targetDirRef.deleteRecursively()
                        if (!backupDir.renameTo(targetDirRef)) {
                            backupDir.copyRecursively(targetDirRef, overwrite = true)
                        }
                    }
                }
                if (movedArchiveToBackup && archiveBackupFile.exists() && targetArchiveRef != null) {
                    runCatching {
                        if (targetArchiveRef.exists()) targetArchiveRef.delete()
                        if (!archiveBackupFile.renameTo(targetArchiveRef)) {
                            archiveBackupFile.copyTo(targetArchiveRef, overwrite = true)
                        }
                    }
                }
                throw e
            } finally {
                runCatching { stagingDir.deleteRecursively() }
                runCatching { backupDir.deleteRecursively() }
                runCatching { archiveBackupFile.delete() }
                tempArchiveCopyRef?.let { runCatching { it.delete() } }
            }
        }
        }
    }

    suspend fun installFromUri(uri: Uri): Result<PluginInstallResult> = withContext(Dispatchers.IO) {
        val previewResult = inspectArchiveFromUri(uri)
        val preview = previewResult.getOrElse { return@withContext Result.failure(it) }
        try {
            installFromArchiveFile(preview.archiveFile, installedFromBundledOfficial = false)
        } finally {
            discardPendingPreview(preview)
        }
    }

    suspend fun uninstallPlugin(
        pluginId: String,
        deletePrivateData: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        packageMutex.withLock {
        runCatching {
            val entity = installedPluginDao.getPluginById(pluginId)
                ?: throw PluginSecurityException("افزونه موردنظر پیدا نشد.")
            installedPluginDao.deletePluginById(pluginId)
            permissionManager.clearGrantsForPlugin(pluginId)
            chatPluginConfigDao?.clearForPlugin(pluginId)
            sessionDao?.clearForPlugin(pluginId)
            sessionManager?.clearForPlugin(pluginId)
            intentBus?.clearForPlugin(pluginId)
            errorLogRepository?.clearForPlugin(pluginId)
            taskScheduler?.clearForPlugin(pluginId)
            eventBus?.clearPlugin(pluginId)
            if (deletePrivateData) {
                storageRepository.clearPluginData(pluginId)
            }
            runCatching { File(entity.extractDir).deleteRecursively() }
            runCatching { File(entity.packagePath).delete() }
            Unit
        }
        }
    }

    suspend fun setPluginEnabled(pluginId: String, enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val entity = installedPluginDao.getPluginById(pluginId)
                ?: throw PluginSecurityException("افزونه موردنظر پیدا نشد.")
            installedPluginDao.upsertPlugin(
                entity.copy(isEnabled = enabled, updatedAt = System.currentTimeMillis())
            )
        }
    }

    fun observeChatPluginConfigs(chatId: String): Flow<List<ChatPluginConfigEntity>> =
        chatPluginConfigDao?.observeConfigsForChat(chatId) ?: flowOf(emptyList())

    fun observeAllChatPluginConfigs(): Flow<List<ChatPluginConfigEntity>> =
        chatPluginConfigDao?.observeAllConfigs() ?: flowOf(emptyList())

    suspend fun getEnabledPluginIdsForChat(chatId: String): Set<String> = withContext(Dispatchers.IO) {
        chatPluginConfigDao?.getEnabledForChat(chatId)?.map { it.pluginId }?.toSet().orEmpty()
    }

    suspend fun getChatConfigsForChat(chatId: String): List<ChatPluginConfigEntity> =
        withContext(Dispatchers.IO) {
            chatPluginConfigDao?.getConfigsForChat(chatId).orEmpty()
        }

    suspend fun isPluginEnabledInChat(chatId: String, pluginId: String): Boolean =
        withContext(Dispatchers.IO) {
            chatPluginConfigDao?.getConfig(chatId, pluginId)?.isEnabled == true
        }

    suspend fun setPluginEnabledForChat(
        chatId: String,
        pluginId: String,
        enabled: Boolean,
        enabledByPeerId: String = "me"
    ): ChatPluginConfigEntity? = withContext(Dispatchers.IO) {
        val dao = chatPluginConfigDao ?: return@withContext null
        val existing = dao.getConfig(chatId, pluginId)
        val nextVersion = (existing?.configVersion ?: 0) + 1
        val entity = ChatPluginConfigEntity(
            chatId = chatId,
            pluginId = pluginId,
            isEnabled = enabled,
            configVersion = nextVersion,
            enabledByPeerId = enabledByPeerId,
            updatedAt = System.currentTimeMillis()
        )
        dao.upsertConfig(entity)
        entity
    }

    suspend fun applyRemoteChatPluginConfig(
        chatId: String,
        pluginId: String,
        isEnabled: Boolean,
        configVersion: Int,
        updatedByPeerId: String,
        updatedAt: Long
    ): Boolean = withContext(Dispatchers.IO) {
        val dao = chatPluginConfigDao ?: return@withContext false
        if (chatId.isBlank() || pluginId.isBlank() || configVersion <= 0) return@withContext false
        val existing = dao.getConfig(chatId, pluginId)
        if (existing != null && configVersion <= existing.configVersion) {
            return@withContext false
        }
        dao.upsertConfig(
            ChatPluginConfigEntity(
                chatId = chatId,
                pluginId = pluginId,
                isEnabled = isEnabled,
                configVersion = configVersion,
                enabledByPeerId = updatedByPeerId,
                updatedAt = if (updatedAt > 0L) updatedAt else System.currentTimeMillis()
            )
        )
        true
    }

    suspend fun getChatConfigsForPlugin(pluginId: String): List<ChatPluginConfigEntity> =
        withContext(Dispatchers.IO) {
            chatPluginConfigDao?.getConfigsForPlugin(pluginId).orEmpty()
        }

    /**
     * Returns a shareable copy of an installed plugin's `.peykplugin` archive in `cache/exported_plugins`.
     */
    suspend fun prepareShareableArchive(pluginId: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val entity = installedPluginDao.getPluginById(pluginId)
                ?: throw PluginSecurityException("افزونه موردنظر پیدا نشد.")
            exportCacheDir.mkdirs()
            val target = File(
                exportCacheDir,
                "${sanitizeFolderName(entity.pluginId)}_${sanitizeFolderName(entity.version)}.${PeykPluginConstants.PLUGIN_PACKAGE_EXTENSION}"
            )
            val savedArchive = File(entity.packagePath)
            if (savedArchive.exists() && savedArchive.isFile) {
                savedArchive.copyTo(target, overwrite = true)
            } else {
                val extractDir = File(entity.extractDir)
                PluginArchiveSecurity.packDirectoryToArchive(extractDir, target)
            }
            target
        }
    }

    /**
     * Packs an asset folder (e.g., official Building Manager or Starter Template) into a real
     * `.peykplugin` ZIP archive file.
     */
    suspend fun packAssetDirectoryToArchive(
        assetDirPath: String,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            tempImportDir.mkdirs()
            val copyDir = File(tempImportDir, "asset_${UUID.randomUUID()}")
            try {
                copyAssetFolderRecursively(context.assets, assetDirPath, copyDir)
                if (!copyDir.exists() || (copyDir.listFiles()?.isEmpty() != false)) {
                    throw PluginSecurityException("فایل‌های منبع افزونه در assets/$assetDirPath پیدا نشد.")
                }
                PluginArchiveSecurity.packDirectoryToArchive(copyDir, outputFile)
                outputFile
            } finally {
                runCatching { copyDir.deleteRecursively() }
            }
        }
    }

    /**
     * Packs and installs a bundled official plugin through the exact same public `.peykplugin`
     * package manager pipeline used for third-party plugins.
     * Skips reinstall when the bundled checksum matches the already-installed version.
     */
    private suspend fun ensureOfficialBundledPluginInstalled(
        pluginId: String,
        assetDir: String,
        tempPrefix: String
    ): Result<PluginInstallResult?> =
        withContext(Dispatchers.IO) {
            runCatching {
                tempImportDir.mkdirs()
                val packed = File(
                    tempImportDir,
                    "${tempPrefix}_${UUID.randomUUID()}.${PeykPluginConstants.PLUGIN_PACKAGE_EXTENSION}"
                )
                try {
                    packAssetDirectoryToArchive(
                        assetDir,
                        packed
                    ).getOrThrow()
                    val checksum = PluginArchiveSecurity.sha256Hex(packed)
                    // Register authentic bundled checksum so unmodified exports re-import as verified official
                    permissionManager.registerOfficialChecksum(
                        pluginId,
                        checksum
                    )
                    val existing = installedPluginDao.getPluginById(pluginId)
                    if (existing != null &&
                        existing.checksumSha256.equals(checksum, ignoreCase = true) &&
                        File(existing.extractDir).exists()
                    ) {
                        return@runCatching null
                    }
                    installFromArchiveFile(packed, installedFromBundledOfficial = true).getOrThrow()
                } finally {
                    runCatching { packed.delete() }
                }
            }
        }

    suspend fun ensureOfficialBuildingPluginInstalled(): Result<PluginInstallResult?> =
        ensureOfficialBundledPluginInstalled(
            pluginId = PeykPluginConstants.OFFICIAL_BUILDING_PLUGIN_ID,
            assetDir = PeykPluginConstants.OFFICIAL_BUILDING_ASSET_DIR,
            tempPrefix = "official_building"
        )

    suspend fun ensureOfficialAutoPluginInstalled(): Result<PluginInstallResult?> =
        ensureOfficialBundledPluginInstalled(
            pluginId = PeykPluginConstants.OFFICIAL_AUTO_PLUGIN_ID,
            assetDir = PeykPluginConstants.OFFICIAL_AUTO_ASSET_DIR,
            tempPrefix = "official_auto"
        )

    suspend fun ensureAllOfficialPluginsInstalled(): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val buildingErr = ensureOfficialBuildingPluginInstalled().exceptionOrNull()
                val autoErr = ensureOfficialAutoPluginInstalled().exceptionOrNull()
                if (buildingErr != null) throw buildingErr
                if (autoErr != null) throw autoErr
                Unit
            }
        }

    suspend fun prepareStarterTemplateArchive(): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            exportCacheDir.mkdirs()
            val out = File(
                exportCacheDir,
                "peyk_starter_template.${PeykPluginConstants.PLUGIN_PACKAGE_EXTENSION}"
            )
            packAssetDirectoryToArchive(
                PeykPluginConstants.STARTER_TEMPLATE_ASSET_DIR,
                out
            ).getOrThrow()
            out
        }
    }

    private fun copyAssetFolderRecursively(
        assets: AssetManager,
        assetPath: String,
        targetDir: File
    ) {
        val children = assets.list(assetPath) ?: emptyArray()
        if (children.isEmpty()) {
            // Leaf file
            targetDir.parentFile?.mkdirs()
            assets.open(assetPath).use { input ->
                FileOutputStream(targetDir).use { output ->
                    input.copyTo(output)
                }
            }
        } else {
            targetDir.mkdirs()
            for (child in children) {
                val childAssetPath = "$assetPath/$child"
                val childTarget = File(targetDir, child)
                copyAssetFolderRecursively(assets, childAssetPath, childTarget)
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    companion object {
        fun sanitizeFolderName(raw: String): String {
            return raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(64).ifEmpty { "plugin" }
        }
    }
}
