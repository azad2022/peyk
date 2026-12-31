package com.example.games

import android.content.Context
import android.net.Uri
import com.example.data.local.InstalledGameDao
import com.example.data.local.InstalledGameEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class PeykGamePackageManager(
    private val context: Context,
    private val installedGameDao: InstalledGameDao
) {
    companion object {
        const val MAX_ZIP_ENTRIES = GameEngineConstants.MAX_ZIP_ENTRIES
        const val MAX_UNCOMPRESSED_BYTES = GameEngineConstants.MAX_UNCOMPRESSED_BYTES
    }

    private val jsonCodec = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun observeAllGames(): Flow<List<InstalledGameEntity>> = installedGameDao.observeAllGames()

    suspend fun getAllGames(): List<InstalledGameEntity> = withContext(Dispatchers.IO) {
        installedGameDao.getAllGames()
    }

    suspend fun getGame(gameId: String): InstalledGameEntity? = withContext(Dispatchers.IO) {
        installedGameDao.getGame(gameId)
    }

    fun getArchiveFile(game: InstalledGameEntity): File? {
        val file = File(game.packagePath)
        return if (file.exists() && file.length() > 0L) file else null
    }

    suspend fun uninstallGame(gameId: String) = withContext(Dispatchers.IO) {
        val existing = installedGameDao.getGame(gameId)
        installedGameDao.deleteGame(gameId)
        existing?.let {
            runCatching { File(it.extractDir).deleteRecursively() }
            runCatching { File(it.packagePath).delete() }
        }
    }

    suspend fun installFromUri(uri: Uri): Result<InstalledGameEntity> = withContext(Dispatchers.IO) {
        val tempDir = File(context.cacheDir, "game_import_tmp")
        if (!tempDir.exists()) tempDir.mkdirs()
        val tempArchive = File(tempDir, "import_${UUID.randomUUID()}.peykgame")
        try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(IllegalArgumentException("امکان خواندن فایل بازی انتخاب‌شده وجود ندارد."))
            stream.use { input ->
                FileOutputStream(tempArchive).use { output ->
                    val buffer = ByteArray(16384)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_UNCOMPRESSED_BYTES) {
                            return@withContext Result.failure(
                                IllegalArgumentException("حجم بسته بازی بیش از حد مجاز (۶۰ مگابایت) است.")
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
        expectedGameId: String? = null
    ): Result<InstalledGameEntity> = withContext(Dispatchers.IO) {
        if (!archiveFile.exists() || archiveFile.length() == 0L) {
            return@withContext Result.failure(IllegalArgumentException("فایل بسته بازی یافت نشد یا خالی است."))
        }
        if (archiveFile.length() > MAX_UNCOMPRESSED_BYTES) {
            return@withContext Result.failure(IllegalArgumentException("حجم فایل بسته از حد مجاز ۶۰ مگابایت بیشتر است."))
        }

        val stagingDir = File(context.cacheDir, "game_staging_${UUID.randomUUID()}")
        try {
            stagingDir.mkdirs()
            PeykGameArchiveSecurity.extractZipSafely(archiveFile, stagingDir)

            val contentRoot = PeykGameArchiveSecurity.resolveContentRoot(stagingDir)
                ?: return@withContext Result.failure(
                    IllegalArgumentException("فایل manifest.json در ریشه بسته بازی پیدا نشد.")
                )

            val manifestFile = File(contentRoot, "manifest.json")
            val manifestRaw = manifestFile.readText(Charsets.UTF_8)
            val manifest = runCatching {
                jsonCodec.decodeFromString<PeykGameManifest>(manifestRaw)
            }.getOrElse {
                return@withContext Result.failure(
                    IllegalArgumentException("ساختار manifest.json نامعتبر است: ${it.message}")
                )
            }

            PeykGameArchiveSecurity.validateManifest(manifest, contentRoot, expectedGameId)?.let { err ->
                return@withContext Result.failure(IllegalArgumentException(err))
            }

            val safeId = manifest.gameId.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val gamesRoot = getGamesExtractRootDir()
            val finalExtractDir = File(gamesRoot, safeId)
            if (!finalExtractDir.canonicalPath.startsWith(gamesRoot.canonicalPath + File.separator)) {
                return@withContext Result.failure(SecurityException("مسیر نصب بازی نامعتبر است."))
            }
            if (finalExtractDir.exists()) {
                finalExtractDir.deleteRecursively()
            }
            finalExtractDir.mkdirs()
            contentRoot.copyRecursively(finalExtractDir, overwrite = true)

            val archiveRoot = getGameArchivesDir()
            val normalizedArchive = File(archiveRoot, "$safeId.$GAME_PACKAGE_EXTENSION")
            if (!normalizedArchive.canonicalPath.startsWith(archiveRoot.canonicalPath + File.separator)) {
                return@withContext Result.failure(SecurityException("مسیر آرشیو بازی نامعتبر است."))
            }
            // Repack from validated contentRoot so all peers receive identical root-normalized .peykgame bytes
            PeykGameArchiveSecurity.packDirectoryToArchive(finalExtractDir, normalizedArchive)

            val checksum = PeykGameArchiveSecurity.computeSha256(normalizedArchive)
            if (!expectedChecksum.isNullOrBlank()) {
                val rawChecksum = PeykGameArchiveSecurity.computeSha256(archiveFile)
                val normalizedMatch = expectedChecksum.equals(checksum, ignoreCase = true)
                val rawMatch = expectedChecksum.equals(rawChecksum, ignoreCase = true)
                if (!normalizedMatch && !rawMatch) {
                    runCatching { finalExtractDir.deleteRecursively() }
                    runCatching { normalizedArchive.delete() }
                    return@withContext Result.failure(
                        SecurityException("کد امنیتی (SHA-256) بسته بازی دریافت‌شده با نسخه میزبان مطابقت ندارد.")
                    )
                }
                if (!normalizedMatch && rawMatch) {
                    archiveFile.copyTo(normalizedArchive, overwrite = true)
                }
            }
            val finalChecksum = PeykGameArchiveSecurity.computeSha256(normalizedArchive)

            val resolvedEntry = PeykGameArchiveSecurity.normalizeRelativePath(manifest.entryPoint).ifBlank { "index.html" }
            val resolvedIcon = manifest.icon
                ?.let { PeykGameArchiveSecurity.normalizeRelativePath(it) }
                ?.takeIf { rel ->
                    rel.isNotBlank() && PeykGameArchiveSecurity.resolveSafeChild(finalExtractDir, rel)?.exists() == true
                }
                ?.let { File(finalExtractDir, it).absolutePath }

            val normalizedSyncMode = if (manifest.syncMode == "realtime_state") {
                "realtime_state"
            } else {
                "turn_based"
            }
            val minP = manifest.minPlayers.coerceIn(1, 16)
            val maxP = manifest.maxPlayers.coerceIn(minP, 16)

            val canonicalDigest = GameTrustVerifier.computeCanonicalPackageDigest(finalExtractDir, manifest)
            val trustEval = GameTrustVerifier.evaluate(
                manifest = manifest,
                canonicalDigestHex = canonicalDigest,
                isOfficialVerified = false
            )
            val normalizedRenderer = manifest.renderer.lowercase().takeIf { it in GameEngineConstants.SUPPORTED_RENDERERS } ?: "canvas2d"
            val normalizedOrientation = manifest.orientation.lowercase().takeIf { it in GameEngineConstants.SUPPORTED_ORIENTATIONS } ?: "any"
            val safeTargetFps = manifest.targetFps.coerceIn(24, 120)

            val entity = InstalledGameEntity(
                gameId = manifest.gameId,
                title = manifest.title.trim(),
                description = manifest.description.trim(),
                author = manifest.author.trim().ifBlank { "کاربر پیک" },
                version = manifest.version.trim().ifBlank { "1.0.0" },
                minPlayers = minP,
                maxPlayers = maxP,
                syncMode = normalizedSyncMode,
                entryPoint = resolvedEntry,
                iconPath = resolvedIcon,
                extractDir = finalExtractDir.absolutePath,
                packagePath = normalizedArchive.absolutePath,
                checksumSha256 = finalChecksum,
                installedAt = System.currentTimeMillis(),
                renderer = normalizedRenderer,
                orientation = normalizedOrientation,
                fullscreen = manifest.fullscreen,
                keepScreenOn = manifest.keepScreenOn,
                supportsPrivateState = manifest.supportsPrivateState,
                targetFps = safeTargetFps,
                trustTier = trustEval.tier.name,
                publisherId = manifest.publisher?.id,
                publicKeyBase64 = manifest.publisher?.publicKeyBase64,
                signatureBase64 = manifest.signature?.valueBase64,
                capabilitiesCsv = manifest.capabilities
                    .map { it.trim() }
                    .filter { it.isNotBlank() && it.length <= 32 }
                    .distinct()
                    .joinToString(",")
            )
            installedGameDao.upsertGame(entity)
            Result.success(entity)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { stagingDir.deleteRecursively() }
        }
    }

    suspend fun installStarterExampleGame(): Result<InstalledGameEntity> = withContext(Dispatchers.IO) {
        val tempFile = createStarterExampleArchiveFile()
        try {
            installFromArchiveFile(tempFile)
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    suspend fun installBundledPeykRacingGame(): Result<InstalledGameEntity> =
        installBundledAssetGame(
            assetPath = BUNDLED_PEYK_RACING_ASSET_PATH,
            tempPrefix = "PeykRacing",
            expectedGameId = BUNDLED_PEYK_RACING_ID
        )

    suspend fun installBundledPeykMenschGame(): Result<InstalledGameEntity> =
        installBundledAssetGame(
            assetPath = BUNDLED_PEYK_MENSCH_ASSET_PATH,
            tempPrefix = "PeykMensch",
            expectedGameId = BUNDLED_PEYK_MENSCH_ID
        )

    private suspend fun installBundledAssetGame(
        assetPath: String,
        tempPrefix: String,
        expectedGameId: String
    ): Result<InstalledGameEntity> = withContext(Dispatchers.IO) {
        val tempDir = File(context.cacheDir, "game_bundled_tmp")
        if (!tempDir.exists()) tempDir.mkdirs()
        val tempArchive = File(tempDir, "${tempPrefix}_${UUID.randomUUID()}.$GAME_PACKAGE_EXTENSION")
        try {
            context.assets.open(assetPath).use { input ->
                FileOutputStream(tempArchive).use { output ->
                    input.copyTo(output, bufferSize = 16384)
                }
            }
            installFromArchiveFile(tempArchive, expectedGameId = expectedGameId)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { tempArchive.delete() }
        }
    }

    suspend fun exportStarterExamplePackage(): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val exportDir = File(context.cacheDir, "exported_games")
            if (!exportDir.exists()) exportDir.mkdirs()
            val outFile = File(exportDir, "Peyk_MathReflexDuel_Example.$GAME_PACKAGE_EXTENSION")
            val created = createStarterExampleArchiveFile()
            created.copyTo(outFile, overwrite = true)
            created.delete()
            outFile
        }
    }

    private fun createStarterExampleArchiveFile(): File {
        val buildDir = File(context.cacheDir, "starter_build_${UUID.randomUUID()}")
        buildDir.mkdirs()
        val archiveFile = File(context.cacheDir, "starter_${UUID.randomUUID()}.$GAME_PACKAGE_EXTENSION")
        try {
            val manifest = """
                {
                  "schemaVersion": 1,
                  "gameId": "$STARTER_SAMPLE_GAME_ID",
                  "title": "دوئل سریع محاسبه",
                  "description": "مسابقه سرعت، رفلکس و محاسبه ریاضی (چندنفره آنلاین، دونفره روی یک گوشی و حریف هوشمند) • نسخه ۲",
                  "author": "تیم پیک",
                  "version": "$STARTER_SAMPLE_GAME_VERSION",
                  "minPlayers": 2,
                  "maxPlayers": 4,
                  "syncMode": "realtime_state",
                  "entryPoint": "index.html"
                }
            """.trimIndent()
            File(buildDir, "manifest.json").writeText(manifest, Charsets.UTF_8)
            File(buildDir, "index.html").writeText(STARTER_EXAMPLE_GAME_HTML, Charsets.UTF_8)
            PeykGameArchiveSecurity.packDirectoryToArchive(buildDir, archiveFile)
            return archiveFile
        } finally {
            runCatching { buildDir.deleteRecursively() }
        }
    }

    private fun getGamesExtractRootDir(): File {
        val dir = File(context.filesDir, "peyk_games")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun getGameArchivesDir(): File {
        val dir = File(context.filesDir, "peyk_game_archives")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }
}
