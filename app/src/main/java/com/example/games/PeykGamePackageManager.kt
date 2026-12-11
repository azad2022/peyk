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
                  "gameId": "com.peyk.sample.mathduel",
                  "title": "دوئل سریع محاسبه",
                  "description": "بازی نمونه استاندارد .peykgame: مسابقه چندنفره سرعت و محاسبه ریاضی کاملاً آفلاین",
                  "author": "تیم پیک",
                  "version": "1.0.0",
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
        if (manifest.gameId == BUILT_IN_TICTACTOE_ID || manifest.gameId == BUILT_IN_NEON_CITY_ID) {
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

private const val STARTER_EXAMPLE_GAME_HTML = """<!DOCTYPE html>
<html lang="fa" dir="rtl">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
<title>دوئل سریع محاسبه</title>
<style>
  * { box-sizing: border-box; font-family: sans-serif; user-select: none; }
  body {
    margin: 0; padding: 16px; min-height: 100vh;
    background: linear-gradient(155deg, #0f172a, #1e293b);
    color: #f8fafc; display: flex; flex-direction: column; gap: 14px;
  }
  .card {
    background: rgba(255,255,255,0.10); border: 1px solid rgba(255,255,255,0.16);
    border-radius: 18px; padding: 14px;
  }
  .top { display: flex; justify-content: space-between; align-items: center; }
  .badge {
    background: #38bdf8; color: #082f49; font-weight: bold;
    padding: 4px 10px; border-radius: 999px; font-size: 12px;
  }
  .players { display: flex; flex-wrap: wrap; gap: 8px; }
  .pchip {
    background: rgba(56,189,248,0.15); border: 1px solid rgba(56,189,248,0.35);
    border-radius: 12px; padding: 6px 10px; font-size: 13px;
  }
  .question {
    font-size: 36px; font-weight: 800; text-align: center;
    padding: 20px 8px; letter-spacing: 1px; color: #fde047;
  }
  .options { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; }
  button.opt {
    min-height: 60px; font-size: 22px; font-weight: 700;
    border: none; border-radius: 14px; color: white;
    background: linear-gradient(135deg, #0284c7, #2563eb);
    box-shadow: 0 6px 16px rgba(2,132,199,0.35);
  }
  button.opt:active { transform: scale(0.97); }
  button.opt:disabled { opacity: 0.45; }
  .status { text-align: center; font-size: 14px; color: #cbd5e1; min-height: 20px; }
  .restart {
    min-height: 48px; width: 100%; border-radius: 14px; border: none;
    background: #10b981; color: #022c22; font-weight: bold; font-size: 16px;
  }
</style>
</head>
<body>
  <div class="card top">
    <div><strong>دوئل سریع محاسبه</strong><div id="roleText" style="font-size:12px;color:#94a3b8;">در حال آماده‌سازی...</div></div>
    <span class="badge" id="roundBadge">راند ۱ / ۵</span>
  </div>
  <div class="card players" id="playersBar"></div>
  <div class="card">
    <div class="question" id="questionText">...</div>
    <div class="options" id="optionsBox"></div>
    <p class="status" id="statusText">اولین نفری که پاسخ درست را بزند امتیاز می‌گیرد!</p>
  </div>
  <button class="restart" id="nextBtn" style="display:none;" onclick="startNewMatch()">شروع مجدد مسابقه</button>

<script>
  const TOTAL_ROUNDS = 5;
  let ctx = window.PeykGame ? window.PeykGame.getContext() : { myPeerId: 'local', myName: 'شما', isHost: true, players: [] };
  let gameState = {
    round: 1,
    question: '',
    answer: 0,
    options: [],
    scores: {},
    lockedRound: false,
    winnerText: '',
    statusMsg: 'اولین نفری که پاسخ درست را بزند امتیاز می‌گیرد!'
  };

  function makeQuestion() {
    const ops = ['+', '-', '×'];
    const op = ops[Math.floor(Math.random() * ops.length)];
    let a = Math.floor(Math.random() * 14) + 3;
    let b = Math.floor(Math.random() * 12) + 2;
    let ans = 0;
    if (op === '+') ans = a + b;
    else if (op === '-') { if (a < b) [a, b] = [b, a]; ans = a - b; }
    else ans = a * b;
    const set = new Set([ans]);
    while (set.size < 4) {
      const delta = (Math.floor(Math.random() * 7) + 1) * (Math.random() > 0.5 ? 1 : -1);
      if (ans + delta >= 0) set.add(ans + delta);
    }
    const opts = Array.from(set).sort(() => Math.random() - 0.5);
    return { question: a + ' ' + op + ' ' + b + ' = ؟', answer: ans, options: opts };
  }

  function initHostRound(roundNum, existingScores) {
    const q = makeQuestion();
    const scores = Object.assign({}, existingScores || {});
    (ctx.players || []).forEach(p => { if (scores[p.peerId] === undefined) scores[p.peerId] = 0; });
    gameState = {
      round: roundNum,
      question: q.question,
      answer: q.answer,
      options: q.options,
      scores: scores,
      lockedRound: false,
      winnerText: '',
      statusMsg: 'اولین نفری که پاسخ درست را بزند امتیاز می‌گیرد!'
    };
    if (window.PeykGame) window.PeykGame.broadcastState(gameState);
    render();
  }

  function startNewMatch() {
    if (ctx.isHost) {
      initHostRound(1, {});
    } else if (window.PeykGame) {
      window.PeykGame.sendAction({ type: 'REQUEST_RESTART' });
    }
  }

  function submitChoice(val) {
    if (gameState.lockedRound || gameState.winnerText) return;
    if (window.PeykGame) {
      window.PeykGame.sendAction({ type: 'ANSWER', value: val });
    }
  }

  function render() {
    document.getElementById('roleText').textContent = ctx.isHost ? 'شما میزبان هستید' : 'متصل به میزبان';
    document.getElementById('roundBadge').textContent = 'راند ' + gameState.round + ' از ' + TOTAL_ROUNDS;
    const pBar = document.getElementById('playersBar');
    pBar.innerHTML = '';
    (ctx.players || []).forEach(p => {
      const el = document.createElement('div');
      el.className = 'pchip';
      el.textContent = p.name + ': ' + (gameState.scores[p.peerId] || 0) + ' امتیاز';
      pBar.appendChild(el);
    });
    document.getElementById('questionText').textContent = gameState.winnerText || gameState.question || 'در حال همگام‌سازی...';
    if (gameState.statusMsg) {
      document.getElementById('statusText').textContent = gameState.statusMsg;
    }
    const box = document.getElementById('optionsBox');
    box.innerHTML = '';
    if (!gameState.winnerText) {
      (gameState.options || []).forEach(opt => {
        const b = document.createElement('button');
        b.className = 'opt';
        b.textContent = opt;
        b.disabled = gameState.lockedRound;
        b.onclick = () => submitChoice(opt);
        box.appendChild(b);
      });
    }
    document.getElementById('nextBtn').style.display = (gameState.winnerText && ctx.isHost) ? 'block' : 'none';
  }

  if (window.PeykGame) {
    window.PeykGame.onEvent(ev => {
      if (ev.type === 'INIT' || ev.type === 'PLAYER_JOINED') {
        ctx = window.PeykGame.getContext();
        (ctx.players || []).forEach(p => { if (gameState.scores[p.peerId] === undefined) gameState.scores[p.peerId] = 0; });
        if (ctx.isHost && !gameState.question) initHostRound(1, {});
        else if (ctx.isHost && gameState.question) window.PeykGame.broadcastState(gameState);
        render();
      } else if (ev.type === 'STATE' && ev.state) {
        gameState = ev.state;
        render();
      } else if (ev.type === 'ACTION' && ctx.isHost) {
        const p = ev.payload || {};
        if (p.type === 'REQUEST_RESTART') {
          initHostRound(1, {});
          return;
        }
        if (p.type === 'ANSWER' && !gameState.lockedRound && !gameState.winnerText) {
          if (Number(p.value) === Number(gameState.answer)) {
            gameState.lockedRound = true;
            gameState.scores[ev.senderPeerId] = (gameState.scores[ev.senderPeerId] || 0) + 1;
            gameState.statusMsg = 'آفرین ' + ev.senderName + '! پاسخ درست ثبت شد.';
            if (gameState.round >= TOTAL_ROUNDS) {
              let bestId = ev.senderPeerId;
              let bestScore = -1;
              Object.keys(gameState.scores).forEach(k => {
                if (gameState.scores[k] > bestScore) { bestScore = gameState.scores[k]; bestId = k; }
              });
              const winnerObj = (ctx.players || []).find(x => x.peerId === bestId);
              const wName = winnerObj ? winnerObj.name : ev.senderName;
              gameState.winnerText = '🏆 برنده: ' + wName + ' (' + bestScore + ' امتیاز)';
              window.PeykGame.broadcastState(gameState);
              window.PeykGame.finishGame(bestId, gameState.winnerText, gameState.scores);
            } else {
              window.PeykGame.broadcastState(gameState);
              setTimeout(() => initHostRound(gameState.round + 1, gameState.scores), 1100);
            }
            render();
          } else {
            gameState.statusMsg = ev.senderName + ' گزینه اشتباه زد!';
            window.PeykGame.broadcastState(gameState);
            render();
          }
        }
      }
    });
  }
  if (ctx.isHost) initHostRound(1, {}); else render();
</script>
</body>
</html>
"""
