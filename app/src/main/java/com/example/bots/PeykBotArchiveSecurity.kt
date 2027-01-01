package com.example.bots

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
 * and manifest validation for `.peykbot` packages.
 */
internal object PeykBotArchiveSecurity {
    private val VALID_BOT_ID_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{2,63}$")
    private val VALID_COMMAND_REGEX = Regex("^[a-zA-Z0-9_]{1,24}$")
    private val BLOCKED_EXTENSIONS = setOf(
        "dex", "jar", "so", "apk", "aab", "exe", "bat", "cmd", "sh", "elf", "dll", "dylib", "class",
        "py", "php", "wasm", "vbs", "ps1"
    )
    val ALLOWED_ICON_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp")

    const val MAX_ZIP_ENTRIES = 50
    const val MAX_UNCOMPRESSED_BYTES = 5L * 1024L * 1024L // 5 MB
    const val MAX_BOT_SCRIPT_BYTES = 512 * 1024 // 512 KB
    const val MAX_MANIFEST_BYTES = 64 * 1024 // 64 KB
    const val MAX_ICON_BYTES = 512 * 1024 // 512 KB

    fun extractZipSafely(
        archiveFile: File,
        destDir: File,
        maxEntries: Int = MAX_ZIP_ENTRIES,
        maxUncompressedBytes: Long = MAX_UNCOMPRESSED_BYTES
    ) {
        val destCanonical = destDir.canonicalPath + File.separator
        var entryCount = 0
        var totalBytes = 0L
        ZipInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryCount++
                if (entryCount > maxEntries) {
                    throw IllegalArgumentException("تعداد فایل‌های داخل بسته ربات بیش از حد مجاز ($maxEntries) است.")
                }
                val entryName = entry.name.replace('\\', '/')
                if (entryName.startsWith("__MACOSX/") || entryName.endsWith("/.DS_Store") || entryName == ".DS_Store") {
                    zis.closeEntry()
                    entry = zis.nextEntry
                    continue
                }
                if (entryName.isBlank() || entryName.startsWith("/") || entryName.contains("..") || entryName.contains(":")) {
                    throw SecurityException("مسیر ناامن در بسته ربات شناسایی شد: $entryName")
                }
                val targetFile = File(destDir, entryName)
                val targetCanonical = targetFile.canonicalPath
                if (targetCanonical != destDir.canonicalPath && !targetCanonical.startsWith(destCanonical)) {
                    throw SecurityException("تلاش برای خروج از مسیر مجاز استخراج: $entryName")
                }

                if (entry.isDirectory) {
                    targetFile.mkdirs()
                } else {
                    val cleanName = targetFile.name.trim().trimEnd('.')
                    val ext = cleanName.substringAfterLast('.', "").lowercase()
                    if (ext in BLOCKED_EXTENSIONS) {
                        throw SecurityException("فایل غیرمجاز با پسوند .$ext در بسته ربات وجود دارد.")
                    }
                    targetFile.parentFile?.mkdirs()
                    FileOutputStream(targetFile).use { fos ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val read = zis.read(buffer)
                            if (read <= 0) break
                            totalBytes += read
                            if (totalBytes > maxUncompressedBytes) {
                                throw IllegalArgumentException("حجم کل استخراج‌شده بسته ربات از ۵ مگابایت بیشتر است.")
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
        val children = stagingDir.listFiles()
            ?.filter { !it.name.startsWith("__MACOSX") && it.name != ".DS_Store" }
            .orEmpty()
        if (children.size == 1 && children.first().isDirectory) {
            val nestedManifest = File(children.first(), "manifest.json")
            if (nestedManifest.exists() && nestedManifest.isFile) {
                return children.first()
            }
        }
        return null
    }

    fun validateManifest(
        manifest: PeykBotManifest,
        contentRoot: File,
        expectedBotId: String? = null
    ): String? {
        if (manifest.schemaVersion != 1) {
            return "نسخه ساختار manifest.json (${manifest.schemaVersion}) پشتیبانی نمی‌شود؛ فقط schemaVersion برابر 1 مجاز است."
        }
        if (!VALID_BOT_ID_REGEX.matches(manifest.botId) || manifest.botId.contains("..")) {
            return "شناسه botId باید ۳ تا ۶۴ کاراکتر انگلیسی (حروف، عدد، نقطه، _ یا -) باشد."
        }
        if (!expectedBotId.isNullOrBlank() && manifest.botId != expectedBotId) {
            return "شناسه بسته ربات با شناسه مورد انتظار مطابقت ندارد."
        }
        if (manifest.name.isBlank()) {
            return "فیلد name در manifest.json نباید خالی باشد."
        }
        if (manifest.name.length > 60) {
            return "نام ربات نباید بیشتر از ۶۰ کاراکتر باشد."
        }
        if (manifest.description.length > 600) {
            return "توضیحات ربات نباید بیشتر از ۶۰۰ کاراکتر باشد."
        }
        if (manifest.author.length > 64) {
            return "نام سازنده ربات نباید بیشتر از ۶۴ کاراکتر باشد."
        }
        if (manifest.version.length > 32) {
            return "نسخه ربات نباید بیشتر از ۳۲ کاراکتر باشد."
        }
        val entryRel = normalizeRelativePath(manifest.entryPoint).substringBefore('?').ifBlank { "bot.js" }
        val entryExt = entryRel.substringAfterLast('.', "").lowercase()
        if (entryExt != "js" && entryExt != "mjs") {
            return "فایل نقطه ورود ربات ($entryRel) باید یک فایل جاوااسکریپت (.js) باشد."
        }
        val entryFile = resolveSafeChild(contentRoot, entryRel)
        if (entryFile == null || !entryFile.exists() || !entryFile.isFile) {
            return "فایل کد ربات ($entryRel) در بسته یافت نشد."
        }
        if (entryFile.length() > MAX_BOT_SCRIPT_BYTES) {
            return "حجم فایل کد ربات ($entryRel) بیش از سقف مجاز ۵۱۲ کیلوبایت است."
        }
        val rawIcon = manifest.icon?.trim()
        if (!rawIcon.isNullOrBlank()) {
            val iconRel = normalizeRelativePath(rawIcon).substringBefore('?')
            val iconExt = iconRel.substringAfterLast('.', "").lowercase()
            if (iconExt !in ALLOWED_ICON_EXTENSIONS) {
                return "فرمت آیکن ربات ($iconRel) باید png، jpg یا webp باشد."
            }
            val iconFile = resolveSafeChild(contentRoot, iconRel)
                ?: return "مسیر آیکن ربات ($iconRel) ناامن است."
            if (iconFile.exists() && iconFile.length() > MAX_ICON_BYTES) {
                return "حجم آیکن ربات نباید بیشتر از ۵۱۲ کیلوبایت باشد."
            }
        }
        val invalidCmd = manifest.commands.firstOrNull { cmd ->
            val clean = cmd.name.trim().removePrefix("/")
            !VALID_COMMAND_REGEX.matches(clean)
        }
        if (invalidCmd != null) {
            return "نام دستور «${invalidCmd.name}» نامعتبر است؛ فقط حروف انگلیسی، عدد و زیرخط مجاز است."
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
            val buffer = ByteArray(8192)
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
        val buffer = ByteArray(8192)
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
