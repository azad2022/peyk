package com.example.games

import android.content.Context
import android.net.Uri
import com.example.data.local.InstalledGameDao
import com.example.data.local.InstalledGameEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

const val STARTER_SAMPLE_GAME_ID = "com.peyk.sample.mathduel"
const val STARTER_SAMPLE_GAME_VERSION = "2.0.0"

class PeykGamePackageManager(
    private val context: Context,
    private val installedGameDao: InstalledGameDao
) {
    companion object {
        const val MAX_ZIP_ENTRIES = 250
        const val MAX_UNCOMPRESSED_BYTES = 30L * 1024L * 1024L
        private val VALID_GAME_ID_REGEX = Regex("^[A-Za-z0-9._-]{3,64}$")
        private val BLOCKED_EXTENSIONS = setOf("dex", "jar", "so", "apk", "exe", "bat", "sh", "elf")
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
                                IllegalArgumentException("حجم بسته بازی بیش از حد مجاز (۳۰ مگابایت) است.")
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
            return@withContext Result.failure(IllegalArgumentException("حجم فایل بسته از حد مجاز ۳۰ مگابایت بیشتر است."))
        }

        val stagingDir = File(context.cacheDir, "game_staging_${UUID.randomUUID()}")
        try {
            stagingDir.mkdirs()
            extractZipSafely(archiveFile, stagingDir)

            val contentRoot = resolveContentRoot(stagingDir)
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

            validateManifest(manifest, contentRoot, expectedGameId)?.let { err ->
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
            packDirectoryToArchive(finalExtractDir, normalizedArchive)

            val checksum = computeSha256(normalizedArchive)
            if (!expectedChecksum.isNullOrBlank()) {
                val rawChecksum = computeSha256(archiveFile)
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
            val finalChecksum = computeSha256(normalizedArchive)

            val resolvedEntry = normalizeRelativePath(manifest.entryPoint).ifBlank { "index.html" }
            val resolvedIcon = manifest.icon
                ?.let { normalizeRelativePath(it) }
                ?.takeIf { rel ->
                    rel.isNotBlank() && resolveSafeChild(finalExtractDir, rel)?.exists() == true
                }
                ?.let { File(finalExtractDir, it).absolutePath }

            val normalizedSyncMode = if (manifest.syncMode == "realtime_state") {
                "realtime_state"
            } else {
                "turn_based"
            }
            val minP = manifest.minPlayers.coerceIn(1, 16)
            val maxP = manifest.maxPlayers.coerceIn(minP, 16)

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
                installedAt = System.currentTimeMillis()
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
            packDirectoryToArchive(buildDir, archiveFile)
            return archiveFile
        } finally {
            runCatching { buildDir.deleteRecursively() }
        }
    }

    private fun extractZipSafely(archiveFile: File, destDir: File) {
        val destCanonical = destDir.canonicalPath + File.separator
        var entryCount = 0
        var totalBytes = 0L
        ZipInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryCount++
                if (entryCount > MAX_ZIP_ENTRIES) {
                    throw IllegalArgumentException("تعداد فایل‌های درون بسته بیش از حد مجاز ($MAX_ZIP_ENTRIES) است.")
                }
                val entryName = entry.name.replace('\\', '/')
                if (entryName.startsWith("__MACOSX/") || entryName.endsWith("/.DS_Store") || entryName == ".DS_Store") {
                    zis.closeEntry()
                    entry = zis.nextEntry
                    continue
                }
                if (entryName.isBlank() || entryName.startsWith("/") || entryName.contains("..") || entryName.contains(":")) {
                    throw SecurityException("مسیر ناامن در بسته بازی شناسایی شد: $entryName")
                }
                val targetFile = File(destDir, entryName)
                val targetCanonical = targetFile.canonicalPath
                if (targetCanonical != destDir.canonicalPath && !targetCanonical.startsWith(destCanonical)) {
                    throw SecurityException("تلاش برای خروج از مسیر مجاز استخراج: $entryName")
                }

                if (entry.isDirectory) {
                    targetFile.mkdirs()
                } else {
                    val ext = targetFile.extension.lowercase()
                    if (ext in BLOCKED_EXTENSIONS) {
                        throw SecurityException("فایل غیرمجاز با پسوند .$ext در بسته بازی وجود دارد.")
                    }
                    targetFile.parentFile?.mkdirs()
                    FileOutputStream(targetFile).use { fos ->
                        val buffer = ByteArray(16384)
                        while (true) {
                            val read = zis.read(buffer)
                            if (read <= 0) break
                            totalBytes += read
                            if (totalBytes > MAX_UNCOMPRESSED_BYTES) {
                                throw IllegalArgumentException("حجم کل استخراج‌شده بسته از ۳۰ مگابایت بیشتر است.")
                            }
                            fos.write(buffer, 0, read)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    private fun resolveContentRoot(stagingDir: File): File? {
        val directManifest = File(stagingDir, "manifest.json")
        if (directManifest.exists() && directManifest.isFile) {
            return stagingDir
        }
        // Support ZIPs compressed with one wrapper folder (e.g. my-game/manifest.json)
        val children = stagingDir.listFiles()?.filter { !it.name.startsWith("__MACOSX") && it.name != ".DS_Store" }.orEmpty()
        if (children.size == 1 && children.first().isDirectory) {
            val nestedManifest = File(children.first(), "manifest.json")
            if (nestedManifest.exists() && nestedManifest.isFile) {
                return children.first()
            }
        }
        return null
    }

    private fun validateManifest(
        manifest: PeykGameManifest,
        contentRoot: File,
        expectedGameId: String?
    ): String? {
        if (!VALID_GAME_ID_REGEX.matches(manifest.gameId) || manifest.gameId.contains("..")) {
            return "شناسه gameId باید ۳ تا ۶۴ کاراکتر انگلیسی (a-z، عدد، نقطه، _ یا -) باشد."
        }
        if (manifest.gameId == BUILT_IN_TICTACTOE_ID ||
            manifest.gameId == BUILT_IN_BACKGAMMON_ID ||
            manifest.gameId == BUILT_IN_CHESS_ID
        ) {
            return "شناسه ${manifest.gameId} رزرو شده است."
        }
        if (!expectedGameId.isNullOrBlank() && manifest.gameId != expectedGameId) {
            return "شناسه بسته دریافت‌شده با بازی میزبان مطابقت ندارد."
        }
        if (manifest.title.isBlank()) {
            return "فیلد title در manifest.json نباید خالی باشد."
        }
        val entryRel = normalizeRelativePath(manifest.entryPoint).substringBefore('?').ifBlank { "index.html" }
        val entryExt = entryRel.substringAfterLast('.', "").lowercase()
        if (entryExt != "html" && entryExt != "htm") {
            return "فایل نقطه ورود ($entryRel) باید یک صفحه HTML (.html یا .htm) باشد."
        }
        val entryFile = resolveSafeChild(contentRoot, entryRel)
        if (entryFile == null || !entryFile.exists() || !entryFile.isFile) {
            return "فایل نقطه ورود ($entryRel) در بسته بازی وجود ندارد."
        }
        return null
    }

    private fun normalizeRelativePath(raw: String): String {
        return raw.replace('\\', '/')
            .trim()
            .removePrefix("./")
            .trimStart('/')
    }

    private fun resolveSafeChild(root: File, relativePath: String): File? {
        if (relativePath.isBlank() || relativePath.contains("..")) return null
        val target = File(root, relativePath)
        val rootCanonical = root.canonicalPath + File.separator
        return if (target.canonicalPath.startsWith(rootCanonical)) target else null
    }

    private fun packDirectoryToArchive(sourceDir: File, outZip: File) {
        val rootPath = sourceDir.canonicalPath + File.separator
        val allFiles = sourceDir.walkTopDown()
            .filter { it.isFile }
            .sortedBy { it.canonicalPath }
            .toList()
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outZip))).use { zos ->
            val buffer = ByteArray(16384)
            allFiles.forEach { file ->
                val rel = file.canonicalPath.removePrefix(rootPath).replace('\\', '/')
                val entry = ZipEntry(rel).apply { time = 0L }
                zos.putNextEntry(entry)
                FileInputStream(file).use { fis ->
                    while (true) {
                        val read = fis.read(buffer)
                        if (read <= 0) break
                        zos.write(buffer, 0, read)
                    }
                }
                zos.closeEntry()
            }
        }
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16384)
        FileInputStream(file).use { fis ->
            while (true) {
                val read = fis.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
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

internal const val STARTER_EXAMPLE_GAME_HTML = """<!DOCTYPE html>
<html lang="fa" dir="rtl">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
<title>دوئل سریع محاسبه</title>
<style>
  :root {
    --bg1: #070d1f;
    --bg2: #111c3a;
    --card: rgba(255, 255, 255, 0.08);
    --border: rgba(148, 163, 184, 0.22);
    --accent: #38bdf8;
    --accent2: #6366f1;
    --gold: #facc15;
    --green: #22c55e;
    --red: #ef4444;
    --text: #f8fafc;
    --muted: #94a3b8;
  }
  * {
    box-sizing: border-box;
    font-family: system-ui, -apple-system, BlinkMacSystemFont, sans-serif;
    user-select: none;
    -webkit-tap-highlight-color: transparent;
    touch-action: manipulation;
  }
  html, body {
    margin: 0;
    padding: 0;
    min-height: 100%;
    background:
      radial-gradient(circle at 15% 15%, rgba(56, 189, 248, 0.16), transparent 45%),
      radial-gradient(circle at 85% 85%, rgba(99, 102, 241, 0.18), transparent 45%),
      linear-gradient(160deg, var(--bg1), var(--bg2));
    color: var(--text);
  }
  body {
    padding: 12px;
    display: flex;
    flex-direction: column;
    gap: 10px;
  }
  .card {
    background: var(--card);
    border: 1px solid var(--border);
    border-radius: 18px;
    padding: 12px;
    backdrop-filter: blur(8px);
  }
  .topbar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
  }
  .title-wrap {
    display: flex;
    flex-direction: column;
    gap: 2px;
    min-width: 0;
  }
  .game-title {
    font-size: 15px;
    font-weight: 800;
    display: flex;
    align-items: center;
    gap: 6px;
  }
  .role-sub {
    font-size: 11px;
    color: var(--muted);
  }
  .top-actions {
    display: flex;
    align-items: center;
    gap: 6px;
    flex-shrink: 0;
  }
  .pill {
    background: rgba(56, 189, 248, 0.18);
    border: 1px solid rgba(56, 189, 248, 0.42);
    color: #bae6fd;
    font-weight: 700;
    padding: 5px 10px;
    border-radius: 999px;
    font-size: 12px;
    white-space: nowrap;
  }
  .pill.golden {
    background: rgba(250, 204, 21, 0.22);
    border-color: rgba(250, 204, 21, 0.65);
    color: #fef08a;
    animation: pulseGlow 1s infinite alternate;
  }
  .icon-btn {
    min-width: 40px;
    min-height: 40px;
    border-radius: 12px;
    border: 1px solid var(--border);
    background: rgba(255, 255, 255, 0.08);
    color: var(--text);
    font-size: 16px;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    cursor: pointer;
    padding: 0 8px;
  }
  .icon-btn:active { transform: scale(0.95); }

  .players-strip {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
  }
  .pchip {
    flex: 1 1 130px;
    background: rgba(15, 23, 42, 0.55);
    border: 1px solid rgba(148, 163, 184, 0.25);
    border-radius: 14px;
    padding: 8px 10px;
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 6px;
    transition: border-color 0.2s, transform 0.15s;
  }
  .pchip.me { border-color: rgba(56, 189, 248, 0.55); }
  .pchip.winner {
    border-color: rgba(34, 197, 94, 0.8);
    background: rgba(34, 197, 94, 0.16);
  }
  .pchip.wrong {
    border-color: rgba(239, 68, 68, 0.65);
    opacity: 0.78;
  }
  .pname {
    font-size: 12px;
    font-weight: 700;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    max-width: 110px;
  }
  .pmeta {
    display: flex;
    align-items: center;
    gap: 5px;
    font-variant-numeric: tabular-nums;
  }
  .pscore {
    font-size: 14px;
    font-weight: 800;
    color: var(--gold);
  }
  .streak-tag {
    font-size: 10px;
    font-weight: 800;
    padding: 2px 6px;
    border-radius: 999px;
    background: rgba(249, 115, 22, 0.25);
    color: #fdba74;
  }

  .timer-wrap {
    display: flex;
    align-items: center;
    gap: 10px;
  }
  .timer-track {
    flex: 1;
    height: 10px;
    border-radius: 999px;
    background: rgba(255, 255, 255, 0.1);
    overflow: hidden;
  }
  .timer-fill {
    height: 100%;
    width: 100%;
    border-radius: 999px;
    background: linear-gradient(90deg, #38bdf8, #22c55e);
    transition: width 0.12s linear;
  }
  .timer-fill.warn { background: linear-gradient(90deg, #f59e0b, #ef4444); }
  .timer-text {
    min-width: 46px;
    text-align: center;
    font-size: 13px;
    font-weight: 800;
    font-variant-numeric: tabular-nums;
    color: #e2e8f0;
  }

  .question-card {
    display: flex;
    flex-direction: column;
    gap: 12px;
  }
  .hint-row {
    display: flex;
    align-items: center;
    justify-content: space-between;
    font-size: 12px;
    color: var(--muted);
  }
  .question-box {
    background: rgba(15, 23, 42, 0.65);
    border: 1px solid rgba(56, 189, 248, 0.28);
    border-radius: 16px;
    padding: 18px 12px;
    text-align: center;
    font-size: 32px;
    font-weight: 900;
    color: var(--gold);
    letter-spacing: 0.5px;
    font-variant-numeric: tabular-nums;
    direction: ltr;
    unicode-bidi: isolate;
  }
  .options {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 10px;
  }
  button.opt {
    min-height: 58px;
    font-size: 22px;
    font-weight: 800;
    font-variant-numeric: tabular-nums;
    border: 1px solid rgba(255, 255, 255, 0.14);
    border-radius: 14px;
    color: #ffffff;
    background: linear-gradient(145deg, #0284c7, #1d4ed8);
    box-shadow: 0 6px 16px rgba(2, 132, 199, 0.28);
    cursor: pointer;
    transition: transform 0.1s, opacity 0.15s, background 0.15s;
  }
  button.opt:active:not(:disabled) { transform: scale(0.96); }
  button.opt:disabled { opacity: 0.52; cursor: default; }
  button.opt.correct {
    background: linear-gradient(145deg, #16a34a, #15803d);
    border-color: #86efac;
    opacity: 1 !important;
    box-shadow: 0 0 18px rgba(34, 197, 94, 0.45);
  }
  button.opt.wrong-pick {
    background: linear-gradient(145deg, #dc2626, #991b1b);
    border-color: #fca5a5;
    animation: shake 0.3s ease;
  }

  .status-banner {
    text-align: center;
    font-size: 13px;
    font-weight: 600;
    color: #e2e8f0;
    min-height: 20px;
  }
  .delta-banner {
    text-align: center;
    font-size: 12px;
    font-weight: 800;
    color: var(--gold);
    min-height: 16px;
  }

  .lobby-section-title {
    font-size: 13px;
    font-weight: 800;
    color: #cbd5e1;
    margin: 2px 0 8px 0;
  }
  .seg-grid {
    display: grid;
    grid-template-columns: repeat(3, 1fr);
    gap: 8px;
  }
  .seg-btn {
    min-height: 48px;
    border-radius: 13px;
    border: 1px solid var(--border);
    background: rgba(15, 23, 42, 0.55);
    color: #cbd5e1;
    font-size: 12px;
    font-weight: 700;
    cursor: pointer;
    padding: 6px;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    gap: 2px;
  }
  .seg-btn.active {
    background: rgba(56, 189, 248, 0.22);
    border-color: var(--accent);
    color: #ffffff;
    box-shadow: 0 0 12px rgba(56, 189, 248, 0.22);
  }
  .primary-btn {
    min-height: 52px;
    width: 100%;
    border-radius: 15px;
    border: none;
    background: linear-gradient(135deg, #10b981, #059669);
    color: #022c22;
    font-size: 15px;
    font-weight: 900;
    cursor: pointer;
    box-shadow: 0 8px 20px rgba(16, 185, 129, 0.28);
  }
  .primary-btn:active { transform: scale(0.98); }
  .secondary-btn {
    min-height: 48px;
    width: 100%;
    border-radius: 14px;
    border: 1px solid var(--border);
    background: rgba(255, 255, 255, 0.08);
    color: var(--text);
    font-size: 14px;
    font-weight: 700;
    cursor: pointer;
  }

  /* Split-screen 2-Player Local Mode */
  .split-arena {
    display: flex;
    flex-direction: column;
    gap: 8px;
  }
  .split-half {
    background: rgba(15, 23, 42, 0.65);
    border: 1px solid var(--border);
    border-radius: 16px;
    padding: 10px;
    display: flex;
    flex-direction: column;
    gap: 8px;
  }
  .split-half.p2 { border-color: rgba(168, 85, 247, 0.45); }
  .split-half.p1 { border-color: rgba(56, 189, 248, 0.45); }
  .split-half.rotated { transform: rotate(180deg); }
  .split-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
    font-size: 12px;
    font-weight: 800;
  }
  .split-q {
    text-align: center;
    font-size: 23px;
    font-weight: 900;
    color: var(--gold);
    direction: ltr;
    unicode-bidi: isolate;
    padding: 4px 0;
  }
  .split-opts {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 7px;
  }
  .split-opts button.opt {
    min-height: 48px;
    font-size: 18px;
  }
  .split-opts.p2-opts button.opt:not(.correct):not(.wrong-pick) {
    background: linear-gradient(145deg, #7c3aed, #6d28d9);
    box-shadow: 0 4px 12px rgba(124, 58, 237, 0.25);
  }
  .split-divider {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 2px 4px;
  }

  /* Finished Podium */
  .podium-card {
    text-align: center;
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 8px;
  }
  .rank-list {
    width: 100%;
    display: flex;
    flex-direction: column;
    gap: 8px;
    margin-top: 4px;
  }
  .rank-row {
    display: flex;
    align-items: center;
    justify-content: space-between;
    background: rgba(15, 23, 42, 0.6);
    border: 1px solid var(--border);
    border-radius: 14px;
    padding: 10px 12px;
    font-size: 13px;
  }
  .rank-row.first {
    border-color: rgba(250, 204, 21, 0.65);
    background: rgba(250, 204, 21, 0.11);
  }
  .rank-sub {
    font-size: 11px;
    color: var(--muted);
    margin-top: 2px;
    text-align: right;
  }
  .btn-row {
    width: 100%;
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 8px;
    margin-top: 6px;
  }

  @keyframes pulseGlow {
    from { box-shadow: 0 0 6px rgba(250, 204, 21, 0.25); }
    to { box-shadow: 0 0 16px rgba(250, 204, 21, 0.6); }
  }
  @keyframes shake {
    0%, 100% { transform: translateX(0); }
    25% { transform: translateX(-5px); }
    75% { transform: translateX(5px); }
  }
</style>
</head>
<body>
  <div class="card topbar">
    <div class="title-wrap">
      <div class="game-title">⚡ دوئل سریع محاسبه</div>
      <div class="role-sub" id="roleText">در حال همگام‌سازی...</div>
    </div>
    <div class="top-actions">
      <span class="pill" id="roundBadge">آماده</span>
      <button class="icon-btn" id="soundBtn" onclick="toggleMute()" title="صدا">🔊</button>
      <button class="icon-btn" id="lobbyBtn" onclick="backToLobby()" title="تنظیمات" style="display:none;">⚙️</button>
    </div>
  </div>

  <div id="rootContent"></div>

<script>
(function() {
  const ROUND_DURATION_MS = 12000;
  let ctx = readContext();
  let muted = false;
  let audioCtx = null;
  let splitTopRotated = true;

  let roundTickTimer = null;
  let nextRoundTimer = null;
  let botActionTimer = null;
  let clientRenderRaf = null;
  let clientSyncAtMs = performance.now();
  let clientSyncedTimeLeft = ROUND_DURATION_MS;
  let lastCountdownBeepSec = -1;
  let lastRenderSignature = '';
  let lastRenderedPhase = '';
  let pendingByActor = {};

  let gameState = createInitialLobbyState();

  function readContext() {
    if (window.PeykGame && typeof window.PeykGame.getContext === 'function') {
      try { return window.PeykGame.getContext() || {}; } catch (e) {}
    }
    return { myPeerId: 'local_p1', myName: 'شما', isHost: true, isLocalOnly: true, players: [] };
  }

  function createInitialLobbyState() {
    const localDefaultMode = (ctx.isLocalOnly === false) ? 'MULTI' : 'BOT';
    return {
      phase: 'LOBBY',
      localMode: localDefaultMode,
      difficulty: 'MEDIUM',
      botSpeed: 'NORMAL',
      totalRounds: 7,
      round: 0,
      questionId: 0,
      promptHint: '',
      questionLtr: '',
      answer: 0,
      options: [],
      isGolden: false,
      roundDurationMs: ROUND_DURATION_MS,
      timeLeftMs: ROUND_DURATION_MS,
      roundLocked: false,
      winningActorId: '',
      chosenCorrect: null,
      wrongPlayers: {},
      wrongChoices: {},
      stats: {},
      playerOrder: [],
      statusMsg: 'حالت و سطح مسابقه را انتخاب کنید',
      lastDeltaMsg: '',
      winnerPeerId: '',
      winnerTitle: ''
    };
  }

  function ensureAudio() {
    if (muted) return null;
    try {
      const AC = window.AudioContext || window.webkitAudioContext;
      if (!AC) return null;
      if (!audioCtx) audioCtx = new AC();
      if (audioCtx.state === 'suspended') audioCtx.resume();
      return audioCtx;
    } catch (e) { return null; }
  }

  function playTone(freq, durationMs, type, vol) {
    const ac = ensureAudio();
    if (!ac) return;
    try {
      const osc = ac.createOscillator();
      const gain = ac.createGain();
      osc.type = type || 'sine';
      osc.frequency.setValueAtTime(freq, ac.currentTime);
      gain.gain.setValueAtTime(vol || 0.08, ac.currentTime);
      gain.gain.exponentialRampToValueAtTime(0.001, ac.currentTime + (durationMs / 1000));
      osc.connect(gain);
      gain.connect(ac.destination);
      osc.start();
      osc.stop(ac.currentTime + (durationMs / 1000));
    } catch (e) {}
  }

  function sfxCorrect() {
    playTone(587.33, 90, 'triangle', 0.10);
    setTimeout(() => playTone(880, 140, 'triangle', 0.11), 75);
  }
  function sfxWrong() {
    playTone(210, 140, 'sawtooth', 0.07);
    setTimeout(() => playTone(165, 160, 'sawtooth', 0.06), 90);
  }
  function sfxTick() {
    playTone(720, 45, 'sine', 0.04);
  }
  function sfxWin() {
    [523.25, 659.25, 783.99, 1046.5].forEach((f, idx) => {
      setTimeout(() => playTone(f, 180, 'triangle', 0.10), idx * 100);
    });
  }

  window.toggleMute = function() {
    muted = !muted;
    document.getElementById('soundBtn').textContent = muted ? '🔇' : '🔊';
  };

  window.toggleSplitFlip = function() {
    splitTopRotated = !splitTopRotated;
    render();
  };

  window.backToLobby = function() {
    if (!ctx.isHost) return;
    clearAllHostTimers();
    gameState.phase = 'LOBBY';
    gameState.round = 0;
    gameState.winnerPeerId = '';
    gameState.winnerTitle = '';
    syncAndBroadcast();
  };

  function clearAllHostTimers() {
    if (roundTickTimer) { clearInterval(roundTickTimer); roundTickTimer = null; }
    if (nextRoundTimer) { clearTimeout(nextRoundTimer); nextRoundTimer = null; }
    if (botActionTimer) { clearTimeout(botActionTimer); botActionTimer = null; }
  }

  function syncPlayersIntoState() {
    ctx = readContext();
    const order = [];
    const stats = Object.assign({}, gameState.stats || {});
    if (ctx.isLocalOnly) {
      const p1Id = ctx.myPeerId || 'local_p1';
      const p1Name = ctx.myName || 'شما';
      order.push(p1Id);
      if (!stats[p1Id]) {
        stats[p1Id] = createEmptyStat(p1Id, p1Name, false);
      } else {
        stats[p1Id].name = p1Name;
      }
      if (gameState.localMode === 'BOT') {
        const botId = 'bot_peyk';
        order.push(botId);
        if (!stats[botId]) stats[botId] = createEmptyStat(botId, 'ربات هوشمند پیک', true);
      } else if (gameState.localMode === 'SPLIT') {
        const p2Id = 'local_p2';
        order.push(p2Id);
        if (!stats[p2Id]) stats[p2Id] = createEmptyStat(p2Id, 'بازیکن ۲', false);
      }
    } else {
      const plist = (ctx.players && ctx.players.length > 0)
        ? ctx.players
        : [{ peerId: ctx.myPeerId, name: ctx.myName || 'شما' }];
      plist.forEach(p => {
        if (!p || !p.peerId) return;
        order.push(p.peerId);
        if (!stats[p.peerId]) {
          stats[p.peerId] = createEmptyStat(p.peerId, p.name || 'بازیکن', false);
        } else if (p.name) {
          stats[p.peerId].name = p.name;
        }
      });
    }
    gameState.playerOrder = order;
    gameState.stats = stats;
  }

  function createEmptyStat(peerId, name, isBot) {
    return {
      peerId: peerId,
      name: name,
      score: 0,
      correct: 0,
      wrong: 0,
      streak: 0,
      bestStreak: 0,
      fastestMs: 0,
      isBot: !!isBot
    };
  }

  function randInt(min, max) {
    return Math.floor(Math.random() * (max - min + 1)) + min;
  }

  function generateQuestion(diff, roundNum, totalRounds) {
    const progressFactor = Math.floor((roundNum - 1) / 2);
    let hint = 'حاصل عبارت را محاسبه کنید';
    let expr = '';
    let ans = 0;

    if (diff === 'EASY') {
      const op = ['+', '-', '×'][randInt(0, 2)];
      let a = randInt(2, 12 + progressFactor * 2);
      let b = randInt(2, 10 + progressFactor);
      if (op === '+') ans = a + b;
      else if (op === '-') { if (a < b) [a, b] = [b, a]; ans = a - b; }
      else { a = randInt(2, 9); b = randInt(2, 9); ans = a * b; }
      expr = a + ' ' + op + ' ' + b + ' = ?';
    } else if (diff === 'HARD') {
      const mode = randInt(0, 3);
      if (mode === 0) {
        // Missing operand addition/subtraction
        hint = 'عدد جای خالی (?) را پیدا کنید';
        const missing = randInt(4, 19 + progressFactor * 2);
        const other = randInt(5, 18);
        const total = missing + other;
        if (Math.random() > 0.5) expr = '? + ' + other + ' = ' + total;
        else expr = total + ' - ? = ' + other;
        ans = missing;
      } else if (mode === 1) {
        // Missing factor multiplication
        hint = 'عدد جای خالی (?) را پیدا کنید';
        const missing = randInt(3, 12);
        const factor = randInt(3, 12);
        expr = factor + ' × ? = ' + (factor * missing);
        ans = missing;
      } else if (mode === 2) {
        // Two-step arithmetic
        hint = 'ابتدا ضرب را انجام دهید';
        const a = randInt(2, 9);
        const b = randInt(2, 9);
        const c = randInt(3, 15);
        if (Math.random() > 0.4) {
          expr = '(' + a + ' × ' + b + ') + ' + c + ' = ?';
          ans = (a * b) + c;
        } else {
          const prod = a * b;
          const sub = randInt(1, Math.max(2, prod - 1));
          expr = '(' + a + ' × ' + b + ') - ' + sub + ' = ?';
          ans = prod - sub;
        }
      } else {
        // Clean division
        const divisor = randInt(3, 12);
        const quotient = randInt(3, 14);
        expr = (divisor * quotient) + ' ÷ ' + divisor + ' = ?';
        ans = quotient;
      }
    } else {
      // MEDIUM
      const op = ['+', '-', '×', '÷'][randInt(0, 3)];
      if (op === '+') {
        const a = randInt(8, 28 + progressFactor * 4);
        const b = randInt(6, 24 + progressFactor * 3);
        ans = a + b;
        expr = a + ' + ' + b + ' = ?';
      } else if (op === '-') {
        let a = randInt(12, 42 + progressFactor * 4);
        let b = randInt(4, 24);
        if (a < b) [a, b] = [b, a];
        ans = a - b;
        expr = a + ' - ' + b + ' = ?';
      } else if (op === '×') {
        const a = randInt(3, 12 + Math.min(4, progressFactor));
        const b = randInt(3, 11);
        ans = a * b;
        expr = a + ' × ' + b + ' = ?';
      } else {
        const divisor = randInt(2, 11);
        const quotient = randInt(2, 12);
        ans = quotient;
        expr = (divisor * quotient) + ' ÷ ' + divisor + ' = ?';
      }
    }

    // Generate smart distractors
    const set = new Set([ans]);
    const candidates = [ans + 1, ans - 1, ans + 2, ans - 2, ans + 10, ans - 10, ans + 3, ans - 3, ans + 4];
    for (let i = candidates.length - 1; i > 0; i--) {
      const j = randInt(0, i);
      [candidates[i], candidates[j]] = [candidates[j], candidates[i]];
    }
    for (let c of candidates) {
      if (set.size >= 4) break;
      if (c >= 0 && c !== ans) set.add(c);
    }
    while (set.size < 4) {
      const cand = ans + randInt(1, 14);
      if (cand >= 0) set.add(cand);
    }
    const opts = Array.from(set);
    for (let i = opts.length - 1; i > 0; i--) {
      const j = randInt(0, i);
      [opts[i], opts[j]] = [opts[j], opts[i]];
    }
    return { promptHint: hint, questionLtr: expr, answer: ans, options: opts };
  }

  function resetAllStats() {
    gameState.stats = {};
    syncPlayersIntoState();
  }

  window.setLobbyOption = function(key, val) {
    if (!ctx.isHost || gameState.phase !== 'LOBBY') return;
    gameState[key] = val;
    if (key === 'localMode') resetAllStats();
    syncAndBroadcast();
  };

  window.startMatch = function() {
    if (!ctx.isHost) return;
    clearAllHostTimers();
    resetAllStats();
    gameState.questionId = 0;
    startHostRound(1);
  };

  window.requestRematch = function() {
    if (ctx.isHost) {
      window.startMatch();
    } else if (window.PeykGame) {
      window.PeykGame.sendAction({ type: 'REQUEST_RESTART' });
      gameState.statusMsg = 'درخواست مسابقه مجدد برای میزبان ارسال شد...';
      render();
    }
  };

  let hostRoundStartedAt = 0;

  function startHostRound(roundNum) {
    clearAllHostTimers();
    syncPlayersIntoState();
    const total = Number(gameState.totalRounds) || 7;
    const q = generateQuestion(gameState.difficulty, roundNum, total);
    const isGolden = (roundNum === total);
    gameState.phase = 'PLAYING';
    gameState.round = roundNum;
    gameState.questionId = (gameState.questionId || 0) + 1;
    gameState.promptHint = q.promptHint;
    gameState.questionLtr = q.questionLtr;
    gameState.answer = q.answer;
    gameState.options = q.options;
    gameState.isGolden = isGolden;
    gameState.roundDurationMs = ROUND_DURATION_MS;
    gameState.timeLeftMs = ROUND_DURATION_MS;
    gameState.roundLocked = false;
    gameState.winningActorId = '';
    gameState.chosenCorrect = null;
    gameState.wrongPlayers = {};
    gameState.wrongChoices = {};
    gameState.lastDeltaMsg = '';
    gameState.winnerPeerId = '';
    gameState.winnerTitle = '';
    gameState.statusMsg = isGolden ? '✨ راند پایانی: امتیاز دوبرابر!' : 'سریع‌ترین پاسخ درست امتیاز بیشتری می‌گیرد!';
    pendingByActor = {};

    hostRoundStartedAt = Date.now();
    lastCountdownBeepSec = -1;
    syncAndBroadcast();

    // Host timer tick every 500ms (low network overhead, client smoothly animates bar between ticks)
    roundTickTimer = setInterval(() => {
      if (!ctx.isHost || gameState.phase !== 'PLAYING' || gameState.roundLocked) return;
      const elapsed = Date.now() - hostRoundStartedAt;
      const left = Math.max(0, ROUND_DURATION_MS - elapsed);
      gameState.timeLeftMs = left;
      if (left <= 0) {
        handleHostRoundTimeout();
      } else {
        syncAndBroadcast();
      }
    }, 500);

    // Local Bot rival timer
    if (ctx.isLocalOnly && gameState.localMode === 'BOT') {
      scheduleBotMove(gameState.round, gameState.questionId);
    }
  }

  function scheduleBotMove(roundNum, qId) {
    let minMs = 2500, maxMs = 4600, acc = 0.82;
    if (gameState.botSpeed === 'CHILL') { minMs = 4600; maxMs = 7800; acc = 0.68; }
    else if (gameState.botSpeed === 'TURBO') { minMs = 1350; maxMs = 2850; acc = 0.93; }
    const delay = randInt(minMs, maxMs);
    botActionTimer = setTimeout(() => {
      if (!ctx.isHost || gameState.phase !== 'PLAYING' || gameState.roundLocked) return;
      if (gameState.round !== roundNum || gameState.questionId !== qId) return;
      const willSolveRight = Math.random() < acc;
      let chosen = gameState.answer;
      if (!willSolveRight) {
        const wrongs = (gameState.options || []).filter(o => Number(o) !== Number(gameState.answer));
        chosen = wrongs.length ? wrongs[randInt(0, wrongs.length - 1)] : gameState.answer;
      }
      handleHostAnswer('bot_peyk', 'ربات هوشمند پیک', chosen, roundNum, qId);
    }, delay);
  }

  function handleHostRoundTimeout() {
    if (gameState.phase !== 'PLAYING' || gameState.roundLocked) return;
    clearAllHostTimers();
    gameState.roundLocked = true;
    gameState.timeLeftMs = 0;
    gameState.phase = 'ROUND_RESULT';
    gameState.chosenCorrect = gameState.answer;
    gameState.statusMsg = '⏱ زمان تمام شد! پاسخ صحیح: ' + gameState.answer;
    gameState.lastDeltaMsg = '';
    // Break streaks for players who failed to answer
    (gameState.playerOrder || []).forEach(pid => {
      if (gameState.stats[pid]) gameState.stats[pid].streak = 0;
    });
    syncAndBroadcast();
    scheduleAdvanceAfterRound();
  }

  function handleHostAnswer(actorId, actorName, rawVal, actionRound, actionQId) {
    if (!ctx.isHost || gameState.phase !== 'PLAYING' || gameState.roundLocked) return;
    if (Number(actionRound) !== gameState.round || Number(actionQId) !== gameState.questionId) return;
    if (!actorId || (gameState.wrongPlayers && gameState.wrongPlayers[actorId])) return;

    syncPlayersIntoState();
    const stat = gameState.stats[actorId] || createEmptyStat(actorId, actorName || 'بازیکن', false);
    gameState.stats[actorId] = stat;
    const chosen = Number(rawVal);

    if (chosen === Number(gameState.answer)) {
      clearAllHostTimers();
      const elapsedMs = Math.max(150, Date.now() - hostRoundStartedAt);
      gameState.roundLocked = true;
      gameState.phase = 'ROUND_RESULT';
      gameState.winningActorId = actorId;
      gameState.chosenCorrect = gameState.answer;

      stat.correct += 1;
      stat.streak += 1;
      if (stat.streak > stat.bestStreak) stat.bestStreak = stat.streak;
      if (stat.fastestMs === 0 || elapsedMs < stat.fastestMs) stat.fastestMs = elapsedMs;

      // Reset other players' streaks
      (gameState.playerOrder || []).forEach(pid => {
        if (pid !== actorId && gameState.stats[pid]) gameState.stats[pid].streak = 0;
      });

      const speedBonus = elapsedMs < 2500 ? 50 : (elapsedMs < 4500 ? 30 : (elapsedMs < 7500 ? 15 : 5));
      const streakBonus = stat.streak > 1 ? Math.min(75, (stat.streak - 1) * 25) : 0;
      const multiplier = gameState.isGolden ? 2 : 1;
      const gained = (100 + speedBonus + streakBonus) * multiplier;
      stat.score += gained;

      const secLabel = (elapsedMs / 1000).toFixed(1);
      gameState.statusMsg = 'آفرین ' + stat.name + '! (' + secLabel + ' ثانیه)';
      gameState.lastDeltaMsg = '+' + gained + ' امتیاز' +
        (streakBonus > 0 ? ' • زنجیره ' + stat.streak + '×' : '') +
        (multiplier > 1 ? ' • راند طلایی ۲×' : '');

      syncAndBroadcast();
      scheduleAdvanceAfterRound();
    } else {
      stat.wrong += 1;
      stat.streak = 0;
      stat.score = Math.max(0, stat.score - 15);
      gameState.wrongPlayers[actorId] = true;
      gameState.wrongChoices[actorId] = chosen;
      gameState.statusMsg = stat.name + ' پاسخ اشتباه زد (-۱۵ امتیاز)';
      gameState.lastDeltaMsg = '';

      const order = gameState.playerOrder || [];
      const everyoneMissed = order.length > 0 && order.every(pid => !!gameState.wrongPlayers[pid]);
      if (everyoneMissed) {
        clearAllHostTimers();
        gameState.roundLocked = true;
        gameState.phase = 'ROUND_RESULT';
        gameState.chosenCorrect = gameState.answer;
        gameState.statusMsg = 'همه اشتباه زدند! پاسخ صحیح: ' + gameState.answer;
        syncAndBroadcast();
        scheduleAdvanceAfterRound();
      } else {
        syncAndBroadcast();
      }
    }
  }

  function scheduleAdvanceAfterRound() {
    if (nextRoundTimer) clearTimeout(nextRoundTimer);
    nextRoundTimer = setTimeout(() => {
      nextRoundTimer = null;
      if (!ctx.isHost) return;
      const total = Number(gameState.totalRounds) || 7;
      if (gameState.round >= total) {
        finalizeHostMatch();
      } else {
        startHostRound(gameState.round + 1);
      }
    }, 1450);
  }

  function finalizeHostMatch() {
    clearAllHostTimers();
    gameState.phase = 'FINISHED';
    const entries = Object.values(gameState.stats || {});
    entries.sort((a, b) => (b.score - a.score) || (b.correct - a.correct) || ((a.fastestMs || 99999) - (b.fastestMs || 99999)));
    const top = entries[0];
    const second = entries[1];
    const isTie = !!(top && second && top.score === second.score);
    const scoresMap = {};
    entries.forEach(s => { scoresMap[s.peerId] = s.score; });

    if (isTie) {
      gameState.winnerPeerId = top.peerId;
      gameState.winnerTitle = '🤝 مساوی هیجان‌انگیز با ' + top.score + ' امتیاز!';
    } else if (top) {
      gameState.winnerPeerId = top.peerId;
      gameState.winnerTitle = '🏆 برنده: ' + top.name + ' (' + top.score + ' امتیاز)';
    } else {
      gameState.winnerPeerId = ctx.myPeerId || '';
      gameState.winnerTitle = 'پایان مسابقه!';
    }
    gameState.statusMsg = gameState.winnerTitle;
    syncAndBroadcast();
    if (window.PeykGame) {
      window.PeykGame.finishGame(gameState.winnerPeerId, gameState.winnerTitle, scoresMap);
    }
  }

  function syncAndBroadcast() {
    clientSyncAtMs = performance.now();
    clientSyncedTimeLeft = Number(gameState.timeLeftMs || 0);
    if (ctx.isHost && window.PeykGame) {
      window.PeykGame.broadcastState(gameState, '');
    }
    render();
  }

  window.submitChoice = function(val, actorOverride) {
    if (gameState.phase !== 'PLAYING' || gameState.roundLocked) return;
    const actorId = actorOverride || ctx.myPeerId || 'local_p1';
    if (gameState.wrongPlayers && gameState.wrongPlayers[actorId]) return;
    if (pendingByActor[actorId] === gameState.questionId) return;
    pendingByActor[actorId] = gameState.questionId;
    if (Number(val) === Number(gameState.answer)) sfxCorrect(); else sfxWrong();

    if (window.PeykGame) {
      window.PeykGame.sendAction({
        type: 'ANSWER',
        round: gameState.round,
        questionId: gameState.questionId,
        value: val,
        actorId: actorId
      });
    } else {
      handleHostAnswer(actorId, ctx.myName || 'شما', val, gameState.round, gameState.questionId);
    }
  };

  function updateLocalTimerLoop() {
    if (clientRenderRaf) cancelAnimationFrame(clientRenderRaf);
    if (gameState.phase !== 'PLAYING' || gameState.roundLocked) return;

    function tick() {
      if (gameState.phase !== 'PLAYING' || gameState.roundLocked) return;
      const elapsedSinceSync = performance.now() - clientSyncAtMs;
      const left = Math.max(0, clientSyncedTimeLeft - elapsedSinceSync);
      const fill = document.getElementById('timerFill');
      const txt = document.getElementById('timerText');
      if (fill && txt) {
        const pct = Math.max(0, Math.min(100, (left / (gameState.roundDurationMs || ROUND_DURATION_MS)) * 100));
        fill.style.width = pct.toFixed(1) + '%';
        if (left <= 3500) fill.classList.add('warn'); else fill.classList.remove('warn');
        const secCeil = Math.ceil(left / 1000);
        txt.textContent = (left / 1000).toFixed(1) + 's';
        if (secCeil > 0 && secCeil <= 3 && secCeil !== lastCountdownBeepSec) {
          lastCountdownBeepSec = secCeil;
          sfxTick();
        }
      }
      clientRenderRaf = requestAnimationFrame(tick);
    }
    clientRenderRaf = requestAnimationFrame(tick);
  }

  function buildRenderSignature() {
    const statsSig = (gameState.playerOrder || []).map(pid => {
      const st = gameState.stats && gameState.stats[pid];
      return pid + ':' + (st ? (st.name + ':' + st.score + ':' + st.streak + ':' + st.correct + ':' + st.wrong) : '');
    }).join(',');
    const wrongSig = Object.keys(gameState.wrongPlayers || {}).sort().join(',');
    return [
      gameState.phase,
      ctx.isHost ? 'H' : 'G',
      ctx.isLocalOnly ? 'L' : 'N',
      gameState.localMode,
      gameState.difficulty,
      gameState.botSpeed,
      String(gameState.totalRounds),
      String(gameState.round),
      String(gameState.questionId),
      gameState.roundLocked ? '1' : '0',
      gameState.isGolden ? '1' : '0',
      gameState.winningActorId || '',
      String(gameState.chosenCorrect),
      splitTopRotated ? '1' : '0',
      statsSig,
      wrongSig,
      gameState.statusMsg || '',
      gameState.lastDeltaMsg || '',
      gameState.winnerTitle || ''
    ].join('|');
  }

  function render() {
    ctx = readContext();
    const roleEl = document.getElementById('roleText');
    const badgeEl = document.getElementById('roundBadge');
    const lobbyBtn = document.getElementById('lobbyBtn');
    const root = document.getElementById('rootContent');

    if (ctx.isLocalOnly) {
      const mLabel = gameState.localMode === 'SPLIT' ? 'دونفره روی یک گوشی' : (gameState.localMode === 'SOLO' ? 'تمرین سرعتی' : 'حریف هوشمند');
      roleEl.textContent = 'حالت محلی • ' + mLabel;
    } else {
      roleEl.textContent = ctx.isHost ? ('میزبان آنلاین • ' + (gameState.playerOrder || []).length + ' بازیکن') : 'متصل به میزبان';
    }

    if (gameState.phase === 'LOBBY') {
      syncPlayersIntoState();
      badgeEl.className = 'pill';
      badgeEl.textContent = 'لابی تنظیمات';
      lobbyBtn.style.display = 'none';
    } else if (gameState.phase === 'FINISHED') {
      badgeEl.className = 'pill golden';
      badgeEl.textContent = 'پایان مسابقه';
      lobbyBtn.style.display = ctx.isHost ? 'inline-flex' : 'none';
    } else {
      badgeEl.className = gameState.isGolden ? 'pill golden' : 'pill';
      badgeEl.textContent = gameState.isGolden ? ('✨ راند آخر ' + gameState.round + '/' + gameState.totalRounds) : ('راند ' + gameState.round + ' از ' + gameState.totalRounds);
      lobbyBtn.style.display = ctx.isHost ? 'inline-flex' : 'none';
    }

    if (lastRenderedPhase !== 'FINISHED' && gameState.phase === 'FINISHED') {
      sfxWin();
    }
    lastRenderedPhase = gameState.phase;

    const sig = buildRenderSignature();
    if (sig !== lastRenderSignature) {
      lastRenderSignature = sig;
      if (gameState.phase === 'LOBBY') {
        renderLobby(root);
      } else if (gameState.phase === 'FINISHED') {
        renderFinished(root);
      } else if (ctx.isLocalOnly && gameState.localMode === 'SPLIT') {
        renderSplitArena(root);
      } else {
        renderStandardArena(root);
      }
    }
    updateLocalTimerLoop();
  }

  function renderLobby(root) {
    syncPlayersIntoState();
    const playersHtml = (gameState.playerOrder || []).map(pid => {
      const st = gameState.stats[pid];
      return '<div class="pchip ' + (pid === ctx.myPeerId ? 'me' : '') + '"><span class="pname">' + escapeHtml(st ? st.name : pid) + '</span><span class="pscore" style="color:#22c55e;font-size:12px;">✓ آماده</span></div>';
    }).join('');

    if (!ctx.isHost) {
      root.innerHTML =
        '<div class="card" style="text-align:center;display:flex;flex-direction:column;gap:12px;">' +
          '<div style="font-size:36px;">⏳</div>' +
          '<div style="font-size:16px;font-weight:800;">منتظر شروع مسابقه توسط میزبان...</div>' +
          '<div class="role-sub">میزبان در حال تنظیم تعداد راند و سطح سوالات است.</div>' +
          '<div class="players-strip">' + playersHtml + '</div>' +
        '</div>';
      return;
    }

    let localModeSection = '';
    if (ctx.isLocalOnly) {
      localModeSection =
        '<div><div class="lobby-section-title">حالت بازی روی گوشی</div><div class="seg-grid">' +
          segBtn('BOT', gameState.localMode === 'BOT', '🤖 ربات هوشمند', "setLobbyOption('localMode','BOT')") +
          segBtn('SPLIT', gameState.localMode === 'SPLIT', '👥 دونفره روبه‌رو', "setLobbyOption('localMode','SPLIT')") +
          segBtn('SOLO', gameState.localMode === 'SOLO', '⚡ رکورد تکی', "setLobbyOption('localMode','SOLO')") +
        '</div></div>';
    }

    let botSpeedSection = '';
    if (ctx.isLocalOnly && gameState.localMode === 'BOT') {
      botSpeedSection =
        '<div><div class="lobby-section-title">سرعت حریف هوشمند</div><div class="seg-grid">' +
          segBtn('CHILL', gameState.botSpeed === 'CHILL', 'آرام', "setLobbyOption('botSpeed','CHILL')") +
          segBtn('NORMAL', gameState.botSpeed === 'NORMAL', 'رقابتی', "setLobbyOption('botSpeed','NORMAL')") +
          segBtn('TURBO', gameState.botSpeed === 'TURBO', 'برق‌آسا ⚡', "setLobbyOption('botSpeed','TURBO')") +
        '</div></div>';
    }

    const waitHint = (!ctx.isLocalOnly && (gameState.playerOrder || []).length < 2)
      ? '<div class="role-sub" style="text-align:center;color:#fde047;">⏳ در انتظار پیوستن حریف... (می‌توانید همین الان شروع کنید یا صبر کنید)</div>'
      : '';

    root.innerHTML =
      '<div class="card" style="display:flex;flex-direction:column;gap:14px;">' +
        '<div class="players-strip">' + playersHtml + '</div>' +
        waitHint +
        localModeSection +
        botSpeedSection +
        '<div><div class="lobby-section-title">سطح سوالات</div><div class="seg-grid">' +
          segBtn('EASY', gameState.difficulty === 'EASY', 'آسان (+ − ×)', "setLobbyOption('difficulty','EASY')") +
          segBtn('MEDIUM', gameState.difficulty === 'MEDIUM', 'متوسط (+ − × ÷)', "setLobbyOption('difficulty','MEDIUM')") +
          segBtn('HARD', gameState.difficulty === 'HARD', 'حرفه‌ای (جای خالی)', "setLobbyOption('difficulty','HARD')") +
        '</div></div>' +
        '<div><div class="lobby-section-title">تعداد راند</div><div class="seg-grid">' +
          segBtn(5, Number(gameState.totalRounds) === 5, '۵ راند (سریع)', "setLobbyOption('totalRounds',5)") +
          segBtn(7, Number(gameState.totalRounds) === 7, '۷ راند (استاندارد)', "setLobbyOption('totalRounds',7)") +
          segBtn(10, Number(gameState.totalRounds) === 10, '۱۰ راند (حرفه‌ای)', "setLobbyOption('totalRounds',10)") +
        '</div></div>' +
        '<button class="primary-btn" onclick="startMatch()">🚀 شروع دوئل!</button>' +
      '</div>';
  }

  function segBtn(val, isActive, label, handler) {
    return '<button class="seg-btn ' + (isActive ? 'active' : '') + '" onclick="' + handler + '">' + label + '</button>';
  }

  function renderStandardArena(root) {
    const myId = ctx.myPeerId || 'local_p1';
    const myWrong = !!(gameState.wrongPlayers && gameState.wrongPlayers[myId]);
    const myWrongVal = myWrong && gameState.wrongChoices ? gameState.wrongChoices[myId] : null;
    const isThinkingBot = ctx.isLocalOnly && gameState.localMode === 'BOT' && gameState.phase === 'PLAYING' && !gameState.roundLocked && !(gameState.wrongPlayers && gameState.wrongPlayers['bot_peyk']);

    const playersHtml = (gameState.playerOrder || []).map(pid => {
      const st = gameState.stats[pid] || { name: pid, score: 0, streak: 0 };
      const isWin = gameState.winningActorId === pid;
      const isErr = !!(gameState.wrongPlayers && gameState.wrongPlayers[pid]);
      const cls = 'pchip' + (pid === myId ? ' me' : '') + (isWin ? ' winner' : (isErr ? ' wrong' : ''));
      const streakHtml = st.streak >= 2 ? '<span class="streak-tag">🔥 ' + st.streak + '×</span>' : '';
      const botNote = (pid === 'bot_peyk' && isThinkingBot) ? ' 💭' : '';
      return '<div class="' + cls + '"><span class="pname">' + escapeHtml(st.name) + botNote + '</span><div class="pmeta">' + streakHtml + '<span class="pscore">' + st.score + '</span></div></div>';
    }).join('');

    const optsHtml = (gameState.options || []).map(opt => {
      const isCorrectReveal = gameState.chosenCorrect !== null && Number(opt) === Number(gameState.answer);
      const isMyWrongPick = myWrong && Number(opt) === Number(myWrongVal);
      const disabled = gameState.roundLocked || myWrong || gameState.phase !== 'PLAYING';
      const cls = 'opt' + (isCorrectReveal ? ' correct' : '') + (isMyWrongPick ? ' wrong-pick' : '');
      return '<button class="' + cls + '" ' + (disabled ? 'disabled' : '') + ' onclick="submitChoice(' + opt + ')">' + opt + '</button>';
    }).join('');

    root.innerHTML =
      '<div class="card players-strip" style="margin-bottom:10px;">' + playersHtml + '</div>' +
      '<div class="card question-card">' +
        '<div class="timer-wrap">' +
          '<div class="timer-track"><div class="timer-fill" id="timerFill"></div></div>' +
          '<div class="timer-text" id="timerText">12.0s</div>' +
        '</div>' +
        '<div class="hint-row"><span>' + escapeHtml(gameState.promptHint || '') + '</span><span>' + (gameState.isGolden ? 'امتیاز ۲× فعال' : 'پاسخ سریع = امتیاز بیشتر') + '</span></div>' +
        '<div class="question-box">' + escapeHtml(gameState.questionLtr || '...') + '</div>' +
        '<div class="options">' + optsHtml + '</div>' +
        '<div class="status-banner">' + escapeHtml(gameState.statusMsg || '') + '</div>' +
        '<div class="delta-banner">' + escapeHtml(gameState.lastDeltaMsg || '') + '</div>' +
      '</div>';
  }

  function renderSplitArena(root) {
    const p1Id = ctx.myPeerId || 'local_p1';
    const p2Id = 'local_p2';
    const s1 = gameState.stats[p1Id] || { name: 'بازیکن ۱', score: 0, streak: 0 };
    const s2 = gameState.stats[p2Id] || { name: 'بازیکن ۲', score: 0, streak: 0 };

    function buildHalf(pid, stat, halfCls) {
      const missed = !!(gameState.wrongPlayers && gameState.wrongPlayers[pid]);
      const missedVal = missed && gameState.wrongChoices ? gameState.wrongChoices[pid] : null;
      const won = gameState.winningActorId === pid;
      const opts = (gameState.options || []).map(opt => {
        const isCorrectReveal = gameState.chosenCorrect !== null && Number(opt) === Number(gameState.answer);
        const isWrongPick = missed && Number(opt) === Number(missedVal);
        const disabled = gameState.roundLocked || missed || gameState.phase !== 'PLAYING';
        const cls = 'opt' + (isCorrectReveal ? ' correct' : '') + (isWrongPick ? ' wrong-pick' : '');
        return '<button class="' + cls + '" ' + (disabled ? 'disabled' : '') + ' onclick="submitChoice(' + opt + ',\'' + pid + '\')">' + opt + '</button>';
      }).join('');
      const badge = won ? '✅ +' : (missed ? '❌ قفل' : (stat.streak >= 2 ? '🔥 ' + stat.streak + '×' : ''));
      return '<div class="split-half ' + halfCls + '">' +
        '<div class="split-header"><span>' + escapeHtml(stat.name) + ' ' + badge + '</span><span class="pscore">' + stat.score + ' امتیاز</span></div>' +
        '<div class="split-q">' + escapeHtml(gameState.questionLtr || '...') + '</div>' +
        '<div class="split-opts ' + (pid === p2Id ? 'p2-opts' : '') + '">' + opts + '</div>' +
      '</div>';
    }

    root.innerHTML =
      '<div class="split-arena">' +
        buildHalf(p2Id, s2, 'p2' + (splitTopRotated ? ' rotated' : '')) +
        '<div class="split-divider">' +
          '<button class="icon-btn" style="min-height:36px;min-width:36px;font-size:13px;" onclick="toggleSplitFlip()" title="چرخش نیمه بالا">🔄</button>' +
          '<div class="timer-track"><div class="timer-fill" id="timerFill"></div></div>' +
          '<div class="timer-text" id="timerText">12.0s</div>' +
        '</div>' +
        buildHalf(p1Id, s1, 'p1') +
        '<div class="status-banner">' + escapeHtml(gameState.statusMsg || '') + '</div>' +
      '</div>';
  }

  function renderFinished(root) {
    const entries = Object.values(gameState.stats || {}).slice();
    entries.sort((a, b) => (b.score - a.score) || (b.correct - a.correct));
    const rankRows = entries.map((st, idx) => {
      const totalAns = st.correct + st.wrong;
      const acc = totalAns > 0 ? Math.round((st.correct / totalAns) * 100) : 0;
      const fastText = st.fastestMs > 0 ? ((st.fastestMs / 1000).toFixed(1) + ' ثانیه') : '—';
      const medal = idx === 0 ? '🥇' : (idx === 1 ? '🥈' : (idx === 2 ? '🥉' : ('#' + (idx + 1))));
      return '<div class="rank-row ' + (idx === 0 ? 'first' : '') + '">' +
        '<div><div style="font-weight:800;">' + medal + ' ' + escapeHtml(st.name) + '</div>' +
        '<div class="rank-sub">درست: ' + st.correct + ' • دقت: ' + acc + '% • سریع‌ترین: ' + fastText + ' • بهترین زنجیره: ' + st.bestStreak + '×</div></div>' +
        '<div class="pscore" style="font-size:17px;">' + st.score + '</div>' +
      '</div>';
    }).join('');

    const actionsHtml = ctx.isHost
      ? '<div class="btn-row">' +
          '<button class="primary-btn" onclick="startMatch()">🔁 مسابقه مجدد</button>' +
          '<button class="secondary-btn" onclick="backToLobby()">⚙️ تغییر حالت</button>' +
        '</div>'
      : '<button class="primary-btn" onclick="requestRematch()">🔁 درخواست مسابقه مجدد</button>';

    root.innerHTML =
      '<div class="card podium-card">' +
        '<div style="font-size:44px;">🏆</div>' +
        '<div style="font-size:18px;font-weight:900;color:#fde047;">' + escapeHtml(gameState.winnerTitle || 'پایان مسابقه') + '</div>' +
        '<div class="rank-list">' + rankRows + '</div>' +
        actionsHtml +
      '</div>';
  }

  function escapeHtml(str) {
    return String(str || '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  if (window.PeykGame && typeof window.PeykGame.onEvent === 'function') {
    window.PeykGame.onEvent(ev => {
      if (!ev || !ev.type) return;
      ctx = readContext();
      if (ev.type === 'INIT') {
        if (gameState.phase === 'LOBBY') {
          if (ctx.isLocalOnly === false) gameState.localMode = 'MULTI';
          else if (gameState.localMode === 'MULTI') gameState.localMode = 'BOT';
        }
        syncPlayersIntoState();
        if (ctx.isHost) syncAndBroadcast(); else render();
      } else if (ev.type === 'PLAYER_JOINED') {
        syncPlayersIntoState();
        if (ctx.isHost) syncAndBroadcast(); else render();
      } else if (ev.type === 'PLAYER_LEFT') {
        syncPlayersIntoState();
        if (ctx.isHost && gameState.phase === 'PLAYING' && !gameState.roundLocked) {
          const order = gameState.playerOrder || [];
          if (order.length > 0 && order.every(pid => !!(gameState.wrongPlayers && gameState.wrongPlayers[pid]))) {
            clearAllHostTimers();
            gameState.roundLocked = true;
            gameState.phase = 'ROUND_RESULT';
            gameState.chosenCorrect = gameState.answer;
            gameState.statusMsg = 'بازیکن مقابل خارج شد! پاسخ صحیح: ' + gameState.answer;
            scheduleAdvanceAfterRound();
          }
          syncAndBroadcast();
        } else {
          render();
        }
      } else if (ev.type === 'STATE' && ev.state) {
        if (!ctx.isHost) {
          const prevQ = gameState.questionId;
          gameState = ev.state;
          if (gameState.questionId !== prevQ) pendingByActor = {};
          clientSyncAtMs = performance.now();
          clientSyncedTimeLeft = Number(gameState.timeLeftMs || 0);
          render();
        }
      } else if (ev.type === 'GAME_END') {
        if (lastRenderedPhase !== 'FINISHED') {
          sfxWin();
        }
      } else if (ev.type === 'ACTION' && ctx.isHost) {
        const p = ev.payload || {};
        if (p.type === 'REQUEST_RESTART') {
          window.startMatch();
          return;
        }
        if (p.type === 'ANSWER') {
          const actorId = (ctx.isLocalOnly && gameState.localMode === 'SPLIT' && p.actorId) ? p.actorId : ev.senderPeerId;
          const actorName = (actorId === 'local_p2') ? 'بازیکن ۲' : (ev.senderName || 'بازیکن');
          handleHostAnswer(actorId, actorName, p.value, p.round, p.questionId);
        }
      }
    });
  }

  syncPlayersIntoState();
  render();
})();
</script>
</body>
</html>
"""
