package com.example.games

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Security-hardened ZIP extraction, deterministic repacking, SHA-256 verification,
 * and manifest validation helpers for `.peykgame` packages.
 */
internal object PeykGameArchiveSecurity {
    private val VALID_GAME_ID_REGEX = Regex("^[A-Za-z0-9._-]{3,64}$")
    private val BLOCKED_EXTENSIONS = setOf("dex", "jar", "so", "apk", "exe", "bat", "sh", "elf")

    fun extractZipSafely(
        archiveFile: File,
        destDir: File,
        maxEntries: Int = PeykGamePackageManager.MAX_ZIP_ENTRIES,
        maxUncompressedBytes: Long = PeykGamePackageManager.MAX_UNCOMPRESSED_BYTES
    ) {
        val destCanonical = destDir.canonicalPath + File.separator
        var entryCount = 0
        var totalBytes = 0L
        ZipInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryCount++
                if (entryCount > maxEntries) {
                    throw IllegalArgumentException("تعداد فایل‌های درون بسته بیش از حد مجاز ($maxEntries) است.")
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
                            if (totalBytes > maxUncompressedBytes) {
                                throw IllegalArgumentException("حجم کل استخراج‌شده بسته از ۶۰ مگابایت بیشتر است.")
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

    fun resolveContentRoot(stagingDir: File): File? {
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

    fun validateManifest(
        manifest: PeykGameManifest,
        contentRoot: File,
        expectedGameId: String?
    ): String? {
        if (!VALID_GAME_ID_REGEX.matches(manifest.gameId) || manifest.gameId.contains("..")) {
            return "شناسه gameId باید ۳ تا ۶۴ کاراکتر انگلیسی (a-z، عدد، نقطه، _ یا -) باشد."
        }
        if (manifest.gameId == BUILT_IN_TICTACTOE_ID ||
            manifest.gameId == BUILT_IN_CHESS_ID ||
            manifest.gameId == BUILT_IN_CHUZAN_ID ||
            manifest.gameId == BUILT_IN_LIGHT_WARS_AR_ID ||
            manifest.gameId == BUILT_IN_LASERTAG_AR_ID
        ) {
            return "شناسه ${manifest.gameId} رزرو شده است."
        }
        if (!expectedGameId.isNullOrBlank() && manifest.gameId != expectedGameId) {
            return "شناسه بسته دریافت‌شده با بازی میزبان مطابقت ندارد."
        }
        if (manifest.title.isBlank()) {
            return "فیلد title در manifest.json نباید خالی باشد."
        }
        if (manifest.schemaVersion !in 1..2) {
            return "نسخه ساختار مانیفست بازی (schemaVersion) پشتیبانی نمی‌شود."
        }
        if (manifest.minPlayers < 1 || manifest.maxPlayers < manifest.minPlayers || manifest.maxPlayers > 16) {
            return "بازه تعداد بازیکنان (minPlayers/maxPlayers) باید بین ۱ تا ۱۶ باشد."
        }
        if (manifest.renderer.lowercase() !in GameEngineConstants.SUPPORTED_RENDERERS) {
            return "موتور رندر (${manifest.renderer}) معتبر نیست. مقادیر مجاز: canvas2d, webgl, webgl2, wasm, dom"
        }
        if (manifest.orientation.lowercase() !in GameEngineConstants.SUPPORTED_ORIENTATIONS) {
            return "جهت صفحه (${manifest.orientation}) معتبر نیست. مقادیر مجاز: portrait, landscape, any"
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

    fun normalizeRelativePath(raw: String): String {
        return raw.replace('\\', '/')
            .trim()
            .removePrefix("./")
            .trimStart('/')
    }

    fun resolveSafeChild(root: File, relativePath: String): File? {
        if (relativePath.isBlank() || relativePath.contains("..")) return null
        val target = File(root, relativePath)
        val rootCanonical = root.canonicalPath + File.separator
        return if (target.canonicalPath.startsWith(rootCanonical)) target else null
    }

    fun packDirectoryToArchive(sourceDir: File, outZip: File) {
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

    fun computeSha256(file: File): String {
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
}
