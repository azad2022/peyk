package com.example.games

import com.example.p2p.mesh.MeshCrypto
import kotlinx.serialization.Serializable
import java.io.File
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Locale

@Serializable
enum class GameTrustTier {
    OFFICIAL,
    SIGNED,
    UNVERIFIED
}

@Serializable
data class GamePublisherInfo(
    val id: String,
    val name: String,
    val publicKeyBase64: String
)

@Serializable
data class GameSignatureInfo(
    val algorithm: String = GameTrustVerifier.SUPPORTED_ALGORITHM,
    val valueBase64: String
)

data class GameTrustEvaluation(
    val tier: GameTrustTier,
    val isOfficial: Boolean,
    val isSignatureValid: Boolean,
    val isTrusted: Boolean,
    val reason: String
)

object GameEngineConstants {
    const val GAME_API_VERSION = 2
    const val VIRTUAL_HOST_SUFFIX = "peykgame.local"

    const val MAX_ZIP_ENTRIES = 500
    const val MAX_UNCOMPRESSED_BYTES = 60L * 1024L * 1024L

    const val MAX_ACTION_BYTES = 16_384
    const val MAX_FAST_ACTION_BYTES = 4_096
    const val MAX_STATE_BYTES = 131_072
    const val MAX_PRIVATE_STATE_BYTES = 65_536
    const val MAX_PATCH_BYTES = 32_768
    const val MAX_BRIDGE_MESSAGE_BYTES = 262_144

    const val MAX_STORAGE_KEY_LEN = 128
    const val MAX_STORAGE_VALUE_BYTES = 65_536
    const val MAX_STORAGE_TOTAL_BYTES = 2L * 1024L * 1024L
    const val MAX_STORAGE_KEYS = 256

    const val MAX_ACTIONS_PER_SEC_PER_PEER = 30
    const val MAX_STATE_BROADCASTS_PER_SEC = 25
    const val MAX_PENDING_ACTIONS = 128
    const val MAX_SEEN_ACTION_IDS = 1_024
    const val MAX_CONSOLE_LOGS = 120

    const val RECONNECT_GRACE_MS = 30_000L
    const val PING_INTERVAL_MS = 4_000L

    val SUPPORTED_RENDERERS = setOf("canvas2d", "webgl", "webgl2", "wasm", "dom")
    val SUPPORTED_ORIENTATIONS = setOf("portrait", "landscape", "any")
    val SUPPORTED_CATEGORIES = setOf("arcade", "strategy", "card", "party", "action3d", "puzzle", "sports", "trivia")
}

object GameUtf8 {
    fun byteLength(text: String): Int = text.toByteArray(Charsets.UTF_8).size
    fun exceedsLimit(text: String, maxBytes: Int): Boolean = byteLength(text) > maxBytes
}

/**
 * Full MIME type registry for professional 2D and 3D WebGL/WebGL2/WASM game packages.
 */
object GameAssetRegistry {
    private val MIME_MAP = mapOf(
        // Web core
        "html" to "text/html",
        "htm" to "text/html",
        "js" to "application/javascript",
        "mjs" to "application/javascript",
        "css" to "text/css",
        "json" to "application/json",
        "xml" to "application/xml",
        "txt" to "text/plain",
        "map" to "application/json",
        // WebAssembly (physics, engines, Rust/C++/Godot/Ammo/Box2D)
        "wasm" to "application/wasm",
        // 3D models, scenes, shaders & binary buffers
        "glb" to "model/gltf-binary",
        "gltf" to "model/gltf+json",
        "obj" to "text/plain",
        "mtl" to "text/plain",
        "fbx" to "application/octet-stream",
        "bin" to "application/octet-stream",
        "hdr" to "application/octet-stream",
        "exr" to "application/octet-stream",
        "glsl" to "text/plain",
        "vert" to "text/plain",
        "frag" to "text/plain",
        "wgsl" to "text/plain",
        // 2D & GPU textures
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "webp" to "image/webp",
        "gif" to "image/gif",
        "svg" to "image/svg+xml",
        "ico" to "image/x-icon",
        "ktx2" to "image/ktx2",
        "ktx" to "image/ktx",
        "dds" to "application/octet-stream",
        "bmp" to "image/bmp",
        // Audio
        "wav" to "audio/wav",
        "mp3" to "audio/mpeg",
        "ogg" to "audio/ogg",
        "m4a" to "audio/mp4",
        "aac" to "audio/aac",
        "flac" to "audio/flac",
        "opus" to "audio/ogg",
        // Video (cutscenes, animated backgrounds)
        "mp4" to "video/mp4",
        "webm" to "video/webm",
        // Fonts
        "ttf" to "font/ttf",
        "otf" to "font/otf",
        "woff" to "font/woff",
        "woff2" to "font/woff2"
    )

    private val STREAMABLE_EXTENSIONS = setOf("mp3", "wav", "ogg", "m4a", "aac", "flac", "mp4", "webm", "bin", "glb", "wasm")

    fun resolveMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return MIME_MAP[ext] ?: "application/octet-stream"
    }

    fun isStreamable(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in STREAMABLE_EXTENSIONS
    }
}

/**
 * Non-circular ECDSA SHA-256 package verifier for `.peykgame` packages.
 * Computes the canonical SHA-256 digest over all package assets (excluding `manifest.json`)
 * plus canonical manifest metadata (excluding `signature`), avoiding self-referential hashes.
 */
object GameTrustVerifier {
    const val SUPPORTED_ALGORITHM = "SHA256withECDSA"
    private const val SIGNING_DOMAIN_V2 = "PEYK_GAME_SIGN_V2"

    fun buildCanonicalSigningPayload(
        gameId: String,
        version: String,
        canonicalDigestHex: String
    ): ByteArray = "$SIGNING_DOMAIN_V2\n$gameId\n$version\n${canonicalDigestHex.lowercase(Locale.ROOT)}"
        .toByteArray(Charsets.UTF_8)

    fun computeCanonicalPackageDigest(contentRoot: File, manifest: PeykGameManifest): String {
        val rootPath = contentRoot.canonicalPath + File.separator
        val md = MessageDigest.getInstance("SHA-256")
        md.update("$SIGNING_DOMAIN_V2\n".toByteArray(Charsets.UTF_8))
        md.update("id:${manifest.gameId}\n".toByteArray(Charsets.UTF_8))
        md.update("ver:${manifest.version}\n".toByteArray(Charsets.UTF_8))
        md.update("title:${manifest.title}\n".toByteArray(Charsets.UTF_8))
        md.update("entry:${manifest.entryPoint}\n".toByteArray(Charsets.UTF_8))
        md.update("renderer:${manifest.renderer}\n".toByteArray(Charsets.UTF_8))
        md.update("orientation:${manifest.orientation}\n".toByteArray(Charsets.UTF_8))
        md.update("minP:${manifest.minPlayers}|maxP:${manifest.maxPlayers}\n".toByteArray(Charsets.UTF_8))
        md.update("sync:${manifest.syncMode}\n".toByteArray(Charsets.UTF_8))
        md.update("pub:${manifest.publisher?.id.orEmpty()}|${manifest.publisher?.publicKeyBase64.orEmpty()}\n".toByteArray(Charsets.UTF_8))

        val files = contentRoot.walkTopDown()
            .filter { it.isFile }
            .map { it to it.canonicalPath.removePrefix(rootPath).replace('\\', '/') }
            .filter { (_, rel) -> !rel.equals("manifest.json", ignoreCase = true) }
            .sortedBy { it.second }
            .toList()

        val buf = ByteArray(16_384)
        files.forEach { (file, rel) ->
            md.update("F:$rel:${file.length()}\n".toByteArray(Charsets.UTF_8))
            file.inputStream().use { input ->
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                }
            }
            md.update("\n".toByteArray(Charsets.UTF_8))
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun signCanonicalDigest(
        gameId: String,
        version: String,
        canonicalDigestHex: String,
        privateKeyBase64: String
    ): String {
        val privBytes = MeshCrypto.decodeBase64(privateKeyBase64)
        val keySpec = PKCS8EncodedKeySpec(privBytes)
        val privateKey = KeyFactory.getInstance("EC").generatePrivate(keySpec)
        val signer = Signature.getInstance(SUPPORTED_ALGORITHM)
        signer.initSign(privateKey)
        signer.update(buildCanonicalSigningPayload(gameId, version, canonicalDigestHex))
        return MeshCrypto.encodeBase64(signer.sign())
    }

    fun evaluate(
        manifest: PeykGameManifest,
        canonicalDigestHex: String,
        isOfficialVerified: Boolean = false
    ): GameTrustEvaluation {
        val publisher = manifest.publisher
        val signature = manifest.signature
        if (publisher == null || signature == null || publisher.publicKeyBase64.isBlank() || signature.valueBase64.isBlank()) {
            return GameTrustEvaluation(
                tier = GameTrustTier.UNVERIFIED,
                isOfficial = false,
                isSignatureValid = false,
                isTrusted = false,
                reason = "بسته بازی فاقد امضای دیجیتال ناشر است."
            )
        }
        if (!signature.algorithm.equals(SUPPORTED_ALGORITHM, ignoreCase = true)) {
            return GameTrustEvaluation(
                tier = GameTrustTier.UNVERIFIED,
                isOfficial = false,
                isSignatureValid = false,
                isTrusted = false,
                reason = "الگوریتم امضای دیجیتال پشتیبانی نمی‌شود."
            )
        }
        val valid = runCatching {
            val pubBytes = MeshCrypto.decodeBase64(publisher.publicKeyBase64)
            val sigBytes = MeshCrypto.decodeBase64(signature.valueBase64)
            val publicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(pubBytes))
            val verifier = Signature.getInstance(SUPPORTED_ALGORITHM)
            verifier.initVerify(publicKey)
            verifier.update(buildCanonicalSigningPayload(manifest.gameId, manifest.version, canonicalDigestHex))
            verifier.verify(sigBytes)
        }.getOrDefault(false)

        if (!valid) {
            return GameTrustEvaluation(
                tier = GameTrustTier.UNVERIFIED,
                isOfficial = false,
                isSignatureValid = false,
                isTrusted = false,
                reason = "امضای دیجیتال بازی نامعتبر است یا فایل‌ها دست‌کاری شده‌اند."
            )
        }

        return if (isOfficialVerified) {
            GameTrustEvaluation(
                tier = GameTrustTier.OFFICIAL,
                isOfficial = true,
                isSignatureValid = true,
                isTrusted = true,
                reason = "تأیید‌شده با کلید رسمی پیک."
            )
        } else {
            GameTrustEvaluation(
                tier = GameTrustTier.SIGNED,
                isOfficial = false,
                isSignatureValid = true,
                isTrusted = false,
                reason = "امضای ناشر معتبر است، اما جزو بازی‌های رسمی پیک نیست."
            )
        }
    }
}

data class GameConsoleEntry(
    val id: Long,
    val level: String, // "LOG", "WARN", "ERROR", "SYS"
    val source: String,
    val message: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class GameTelemetrySnapshot(
    val fps: Int = 0,
    val rendererBackend: String = "",
    val webglContextLost: Boolean = false,
    val statePacketsPerSec: Int = 0,
    val actionPacketsPerSec: Int = 0,
    val lastStateBytes: Int = 0
)

/**
 * Per-peer sliding-window rate limiter for game actions and broadcasts.
 */
class GameRateLimiter(
    private val maxEventsPerWindow: Int,
    private val windowMs: Long = 1_000L
) {
    private val buckets = mutableMapOf<String, ArrayDeque<Long>>()

    @Synchronized
    fun allow(key: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val queue = buckets.getOrPut(key) { ArrayDeque() }
        val cutoff = nowMs - windowMs
        while (queue.isNotEmpty() && queue.first() < cutoff) {
            queue.removeFirst()
        }
        if (queue.size >= maxEventsPerWindow) {
            return false
        }
        queue.addLast(nowMs)
        return true
    }

    @Synchronized
    fun countInWindow(key: String, nowMs: Long = System.currentTimeMillis()): Int {
        val queue = buckets[key] ?: return 0
        val cutoff = nowMs - windowMs
        while (queue.isNotEmpty() && queue.first() < cutoff) {
            queue.removeFirst()
        }
        return queue.size
    }

    @Synchronized
    fun clear() {
        buckets.clear()
    }
}
