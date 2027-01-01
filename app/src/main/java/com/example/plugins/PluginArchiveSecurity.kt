package com.example.plugins

import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Independent archive security validator and safe extractor for `.peykplugin` packages.
 * Zero dependency on games/ or bots/ packages.
 */
object PluginArchiveSecurity {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = false
        coerceInputValues = true
    }

    private val pluginIdRegex = Regex("^[a-zA-Z0-9][a-zA-Z0-9._-]{2,63}$")
    private val safeVersionRegex = Regex("^[a-zA-Z0-9._+-]{1,32}$")

    private val blockedExtensions = setOf(
        "apk", "aab", "dex", "jar", "aar", "so", "dll", "exe", "bat", "cmd", "sh", "elf",
        "msi", "ps1", "vbs", "py", "php", "rb", "pl", "class", "bin", "sys", "com", "scr",
        "pif", "lnk", "deb", "rpm", "dmg", "pkg", "wasm"
    )

    private val allowedIconExtensions = setOf("png", "jpg", "jpeg", "webp")

    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(bytes)
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Safely validates a relative archive entry path against Zip Slip, traversal,
     * absolute paths, drive letters, backslashes, null bytes, and hidden system files.
     */
    fun sanitizeRelativePath(rawName: String): String {
        val cleaned = rawName.trim()
        if (cleaned.isEmpty()) throw PluginSecurityException("مسیر فایل داخل بسته خالی است.")
        if (cleaned.contains('\u0000')) throw PluginSecurityException("نام فایل حاوی کاراکتر غیرمجاز است.")
        if (cleaned.startsWith("/") || cleaned.startsWith("\\")) {
            throw PluginSecurityException("مسیر مطلق در بسته افزونه مجاز نیست: $rawName")
        }
        if (cleaned.length >= 2 && cleaned[1] == ':' && cleaned[0].isLetter()) {
            throw PluginSecurityException("مسیر درایو در بسته افزونه مجاز نیست: $rawName")
        }
        val normalized = cleaned.replace('\\', '/').removePrefix("./")
        val segments = normalized.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) {
            throw PluginSecurityException("مسیر ناامن (Zip Slip) در بسته شناسایی شد: $rawName")
        }
        if (segments.any { it.equals("__MACOSX", ignoreCase = true) }) {
            throw PluginSecurityException("پوشه سیستمی غیرضروری در بسته مجاز نیست.")
        }
        val joined = segments.joinToString("/")
        if (joined.startsWith("../") || joined.contains("/../") || joined.length > 220) {
            throw PluginSecurityException("مسیر فایل بیش از حد طولانی یا ناامن است.")
        }
        return joined
    }

    fun validateFileExtension(relativePath: String) {
        val fileName = relativePath.substringAfterLast('/')
        // Strip trailing dots/spaces to defeat bypasses like "evil.dex." or "bad.apk "
        val trimmed = fileName.trimEnd('.', ' ').lowercase(Locale.ROOT)
        if (trimmed.isEmpty()) {
            throw PluginSecurityException("نام فایل نامعتبر است: $relativePath")
        }
        val dotIndex = trimmed.lastIndexOf('.')
        if (dotIndex >= 0 && dotIndex < trimmed.length - 1) {
            val ext = trimmed.substring(dotIndex + 1)
            if (ext in blockedExtensions) {
                throw PluginSecurityException("فایل اجرایی یا غیرمجاز در بسته یافت شد: $fileName")
            }
        }
        // Double-extension protection (e.g. photo.apk.png is fine only if not ending executable; reject .dex. in middle)
        if (Regex("\\.(apk|dex|jar|so|exe|sh)(\\.|$)", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)) {
            throw PluginSecurityException("الگوی نام فایل ناامن در بسته شناسایی شد: $fileName")
        }
    }

    fun validateManifest(rawJson: String): PeykPluginManifest {
        val cleaned = rawJson.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) {
            throw PluginSecurityException("فایل manifest.json خالی است.")
        }
        if (cleaned.toByteArray(Charsets.UTF_8).size > PeykPluginConstants.MAX_MANIFEST_BYTES) {
            throw PluginSecurityException("حجم manifest.json بیش از حد مجاز است.")
        }
        val manifest = try {
            json.decodeFromString(PeykPluginManifest.serializer(), cleaned)
        } catch (e: Exception) {
            throw PluginSecurityException("ساختار manifest.json نامعتبر است: ${e.message ?: "خطای JSON"}")
        }

        if (manifest.schemaVersion !in PeykPluginConstants.SUPPORTED_SCHEMA_VERSIONS) {
            throw PluginSecurityException(
                "نسخه اسکیمای افزونه (${manifest.schemaVersion}) پشتیبانی نمی‌شود. نسخه‌های مجاز: ${
                    PeykPluginConstants.SUPPORTED_SCHEMA_VERSIONS.sorted().joinToString(", ")
                }"
            )
        }
        if (!pluginIdRegex.matches(manifest.pluginId)) {
            throw PluginSecurityException(
                "شناسه افزونه (pluginId) نامعتبر است. فقط حروف انگلیسی، عدد، نقطه، خط تیره و زیرخط (۳ تا ۶۴ کاراکتر) مجاز است."
            )
        }
        if (manifest.name.trim().isEmpty() || manifest.name.length > 64) {
            throw PluginSecurityException("نام افزونه باید بین ۱ تا ۶۴ کاراکتر باشد.")
        }
        if (manifest.description.length > 400) {
            throw PluginSecurityException("توضیحات افزونه نباید بیش از ۴۰۰ کاراکتر باشد.")
        }
        if (!safeVersionRegex.matches(manifest.version.trim())) {
            throw PluginSecurityException("فرمت نسخه (version) افزونه نامعتبر است.")
        }
        if (manifest.author.length > 64) {
            throw PluginSecurityException("نام نویسنده نباید بیش از ۶۴ کاراکتر باشد.")
        }
        if (manifest.minPeykApiVersion < 1) {
            throw PluginSecurityException("مقدار minPeykApiVersion نامعتبر است.")
        }
        if (manifest.minPeykApiVersion > PeykPluginConstants.PEYK_PLUGIN_API_VERSION) {
            throw PluginSecurityException(
                "این افزونه به نسخه API ${manifest.minPeykApiVersion} پیک نیاز دارد، اما نسخه فعلی ${PeykPluginConstants.PEYK_PLUGIN_API_VERSION} است."
            )
        }
        if (!manifest.runtime.trim().equals(PeykPluginConstants.RUNTIME_WEB, ignoreCase = true)) {
            throw PluginSecurityException("محیط اجرای افزونه (${manifest.runtime}) پشتیبانی نمی‌شود. فقط runtime=\"web\" مجاز است.")
        }
        val entry = sanitizeRelativePath(manifest.entryPoint)
        val entryExt = entry.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (entryExt != "html" && entryExt != "htm") {
            throw PluginSecurityException("نقطه ورود (entryPoint) باید یک فایل HTML باشد.")
        }
        if (manifest.icon != null && manifest.icon.isNotBlank()) {
            val iconPath = sanitizeRelativePath(manifest.icon)
            val iconExt = iconPath.substringAfterLast('.', "").lowercase(Locale.ROOT)
            if (iconExt !in allowedIconExtensions) {
                throw PluginSecurityException("فرمت آیکون افزونه باید یکی از png, jpg, jpeg یا webp باشد.")
            }
        }
        // Strictly validate capabilities against allowlist — reject unknown capabilities
        PluginPermissionManager.parseAndValidateCapabilities(manifest.capabilities)

        // Validate optional v2 event subscriptions
        val invalidEvents = manifest.events.map { it.trim() }.filter { it.isNotEmpty() && it !in PluginStandardEventTypes.all }
        if (invalidEvents.isNotEmpty()) {
            throw PluginSecurityException("رویداد ناشناخته در manifest.json: ${invalidEvents.joinToString(", ")}")
        }
        // Validate optional v2 session bounds
        manifest.session?.let { s ->
            if (s.minParticipants < 1 || s.maxParticipants < s.minParticipants || s.maxParticipants > 200) {
                throw PluginSecurityException("تنظیمات تعداد شرکت‌کنندگان جلسه نامعتبر است.")
            }
        }
        // Validate optional v2 intent kinds
        manifest.contributions?.intentKinds?.let { kinds ->
            val bad = kinds.map { it.trim() }.filter { it.isNotEmpty() && it !in PluginStandardIntentKinds.all }
            if (bad.isNotEmpty()) {
                throw PluginSecurityException("نوع داده (Intent) ناشناخته: ${bad.joinToString(", ")}")
            }
        }

        return manifest.copy(
            name = manifest.name.trim(),
            description = manifest.description.trim(),
            version = manifest.version.trim(),
            author = manifest.author.trim().ifEmpty { "توسعه‌دهنده مستقل" },
            sdkVersion = manifest.sdkVersion.coerceIn(1, PeykPluginConstants.PEYK_PLUGIN_API_VERSION),
            runtime = PeykPluginConstants.RUNTIME_WEB,
            entryPoint = entry,
            icon = manifest.icon?.takeIf { it.isNotBlank() }?.let { sanitizeRelativePath(it) },
            events = manifest.events.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        )
    }

    /**
     * Extracts and fully validates a `.peykplugin` ZIP archive into [targetDir].
     * Caller should pass a fresh staging directory and clean it up on failure.
     */
    fun extractAndValidateArchive(
        archiveFile: File,
        targetDir: File
    ): ValidatedPluginPackage {
        if (!archiveFile.exists() || !archiveFile.isFile) {
            throw PluginSecurityException("فایل بسته افزونه یافت نشد.")
        }
        val archiveSize = archiveFile.length()
        if (archiveSize <= 0L) {
            throw PluginSecurityException("فایل بسته افزونه خالی است.")
        }
        if (archiveSize > PeykPluginConstants.MAX_ARCHIVE_BYTES) {
            throw PluginSecurityException("حجم بسته فشرده بیش از سقف مجاز (۱۰ مگابایت) است.")
        }
        if (targetDir.exists()) {
            targetDir.deleteRecursively()
        }
        if (!targetDir.mkdirs()) {
            throw PluginSecurityException("ایجاد پوشه استخراج افزونه ممکن نشد.")
        }

        val checksum = sha256Hex(archiveFile)
        val canonicalTarget = targetDir.canonicalPath
        var entryCount = 0
        var rawEntryCount = 0
        val maxRawEntries = PeykPluginConstants.MAX_ENTRY_COUNT * 4
        var totalUncompressed = 0L
        var manifestJson: String? = null
        val extractedPaths = mutableSetOf<String>()

        FileInputStream(archiveFile).use { fis ->
            ZipInputStream(BufferedInputStream(fis)).use { zis ->
                val buffer = ByteArray(8192)
                while (true) {
                    val entry: ZipEntry = zis.nextEntry ?: break
                    rawEntryCount++
                    if (rawEntryCount > maxRawEntries) {
                        throw PluginSecurityException("تعداد کل ورودی‌های داخل فایل ZIP بیش از حد مجاز است.")
                    }
                    val rawName = entry.name
                    if (entry.isDirectory) {
                        zis.closeEntry()
                        continue
                    }
                    // Ignore macOS metadata entries silently instead of failing valid desktop zips
                    if (rawName.contains("__MACOSX/", ignoreCase = true) ||
                        rawName.endsWith(".DS_Store", ignoreCase = true)
                    ) {
                        zis.closeEntry()
                        continue
                    }

                    entryCount++
                    if (entryCount > PeykPluginConstants.MAX_ENTRY_COUNT) {
                        throw PluginSecurityException(
                            "تعداد فایل‌های داخل بسته بیش از سقف مجاز (${PeykPluginConstants.MAX_ENTRY_COUNT}) است."
                        )
                    }

                    val relPath = sanitizeRelativePath(rawName)
                    validateFileExtension(relPath)

                    if (!extractedPaths.add(relPath.lowercase(Locale.ROOT))) {
                        throw PluginSecurityException("فایل تکراری در بسته شناسایی شد: $relPath")
                    }

                    val outFile = File(targetDir, relPath)
                    val canonicalOut = outFile.canonicalPath
                    if (!canonicalOut.startsWith(canonicalTarget + File.separator)) {
                        throw PluginSecurityException("تلاش برای خروج از پوشه استخراج (Zip Slip): $relPath")
                    }
                    outFile.parentFile?.let { parent ->
                        if (!parent.exists() && !parent.mkdirs()) {
                            throw PluginSecurityException("ایجاد زیرپوشه ناموفق بود: ${parent.name}")
                        }
                    }

                    val isManifest = relPath == "manifest.json"
                    val manifestOut = if (isManifest) ByteArrayOutputStream() else null
                    FileOutputStream(outFile).use { fos ->
                        var entryBytes = 0L
                        while (true) {
                            val read = zis.read(buffer)
                            if (read <= 0) break
                            entryBytes += read
                            totalUncompressed += read
                            if (totalUncompressed > PeykPluginConstants.MAX_UNCOMPRESSED_BYTES) {
                                throw PluginSecurityException("حجم استخراج‌شده بسته بیش از سقف مجاز (۲۰ مگابایت) است.")
                            }
                            if (isManifest && entryBytes > PeykPluginConstants.MAX_MANIFEST_BYTES) {
                                throw PluginSecurityException("حجم manifest.json بیش از حد مجاز است.")
                            }
                            fos.write(buffer, 0, read)
                            manifestOut?.write(buffer, 0, read)
                        }
                    }
                    if (isManifest && manifestOut != null) {
                        manifestJson = manifestOut.toString(Charsets.UTF_8.name())
                    }
                    zis.closeEntry()
                }
            }
        }

        val rawManifest = manifestJson
            ?: throw PluginSecurityException("فایل manifest.json در ریشه بسته افزونه پیدا نشد.")
        val manifest = validateManifest(rawManifest)

        val entryFile = File(targetDir, manifest.entryPoint)
        if (!entryFile.exists() || !entryFile.isFile) {
            throw PluginSecurityException("فایل نقطه ورود (${manifest.entryPoint}) داخل بسته وجود ندارد.")
        }

        val normalizedIcon = manifest.icon?.let { iconRel ->
            val iconFile = File(targetDir, iconRel)
            if (!iconFile.exists() || !iconFile.isFile) {
                throw PluginSecurityException("فایل آیکون ($iconRel) داخل بسته پیدا نشد.")
            }
            if (iconFile.length() > PeykPluginConstants.MAX_ICON_BYTES) {
                throw PluginSecurityException("حجم آیکون افزونه بیش از سقف مجاز (۵۱۲ کیلوبایت) است.")
            }
            iconRel
        }

        val grantedCaps = PluginPermissionManager.parseAndValidateCapabilities(manifest.capabilities)
        val signingDigest = PluginTrustVerifier.computeCanonicalPackageDigest(targetDir, manifest)
        val sigValid = PluginTrustVerifier.verifyManifestSignature(manifest, signingDigest)

        return ValidatedPluginPackage(
            manifest = manifest,
            grantedCapabilities = grantedCaps,
            normalizedEntryPoint = manifest.entryPoint,
            normalizedIconPath = normalizedIcon,
            checksumSha256 = checksum,
            entryCount = entryCount,
            totalUncompressedBytes = totalUncompressed,
            isSignatureValid = sigValid,
            signingDigestSha256 = signingDigest
        )
    }

    /**
     * Deterministically packs a plugin directory into a `.peykplugin` ZIP archive.
     */
    fun packDirectoryToArchive(sourceDir: File, outputZip: File) {
        if (!sourceDir.exists() || !sourceDir.isDirectory) {
            throw PluginSecurityException("پوشه مبدا برای ساخت بسته پیدا نشد.")
        }
        outputZip.parentFile?.mkdirs()
        val files = sourceDir.walkTopDown()
            .filter { it.isFile }
            .sortedBy { it.relativeTo(sourceDir).invariantSeparatorsPath }
            .toList()
        ZipOutputStream(FileOutputStream(outputZip)).use { zos ->
            val buf = ByteArray(8192)
            for (file in files) {
                val rel = file.relativeTo(sourceDir).invariantSeparatorsPath
                val entry = ZipEntry(rel)
                entry.time = 0L // deterministic checksum
                zos.putNextEntry(entry)
                FileInputStream(file).use { input ->
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        zos.write(buf, 0, read)
                    }
                }
                zos.closeEntry()
            }
        }
    }

    /**
     * Reads bytes from an InputStream into a temporary archive file with hard size cap.
     */
    fun copyStreamWithLimit(input: InputStream, destFile: File, maxBytes: Long = PeykPluginConstants.MAX_ARCHIVE_BYTES) {
        destFile.parentFile?.mkdirs()
        FileOutputStream(destFile).use { out ->
            val buf = ByteArray(8192)
            var total = 0L
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    throw PluginSecurityException("حجم فایل افزونه بیش از سقف مجاز است.")
                }
                out.write(buf, 0, read)
            }
        }
    }

    /**
     * Resolves a requested virtual asset path strictly inside [pluginExtractDir].
     * Returns null if path traversal is attempted or the file does not exist.
     */
    fun resolveSafeAssetFile(pluginExtractDir: File, requestedRelPath: String): File? {
        val safeRel = runCatching { sanitizeRelativePath(requestedRelPath) }.getOrNull() ?: return null
        val canonicalBase = runCatching { pluginExtractDir.canonicalPath }.getOrNull() ?: return null
        val candidate = File(pluginExtractDir, safeRel)
        val canonicalCandidate = runCatching { candidate.canonicalPath }.getOrNull() ?: return null
        if (!canonicalCandidate.startsWith(canonicalBase + File.separator)) return null
        if (!candidate.exists() || !candidate.isFile) return null
        return candidate
    }
}
