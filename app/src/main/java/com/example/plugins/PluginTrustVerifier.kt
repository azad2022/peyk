package com.example.plugins

import com.example.p2p.mesh.MeshCrypto
import java.io.File
import java.io.FileInputStream
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec

data class PluginTrustEvaluation(
    val tier: PluginTrustTier,
    val isOfficial: Boolean,
    val isTrusted: Boolean,
    val isSignatureValid: Boolean,
    val publisherId: String?,
    val publisherName: String?,
    val reasonFa: String
)

/**
 * 3-tier offline trust model for `.peykplugin` packages:
 * 1. OFFICIAL: Verified by host bundled checksum registry (`isTrusted = true`).
 * 2. SIGNED: Valid ECDSA P-256 (`SHA256withECDSA`) signature over the canonical non-circular package digest
 *    (`isSignatureValid = true`, `isOfficial = false`, `isTrusted = false` — signature proves integrity and
 *    publisher key consistency, NOT automatic Peyk endorsement).
 * 3. UNVERIFIED: No valid signature; user receives explicit warning before installation/execution.
 */
object PluginTrustVerifier {
    const val SUPPORTED_ALGORITHM = "SHA256withECDSA"
    private const val SIGNING_DOMAIN_V2 = "PEYK-PLUGIN-SIGN-V2"

    /**
     * Deterministic canonical representation of manifest fields EXCLUDING `signature`,
     * eliminating circular hashing dependency between manifest signature and archive checksum.
     */
    fun canonicalManifestBytes(manifest: PeykPluginManifest): ByteArray {
        val canonical = buildString {
            append("schemaVersion=").append(manifest.schemaVersion).append('\n')
            append("pluginId=").append(manifest.pluginId.trim()).append('\n')
            append("name=").append(manifest.name.trim()).append('\n')
            append("description=").append(manifest.description.trim()).append('\n')
            append("version=").append(manifest.version.trim()).append('\n')
            append("author=").append(manifest.author.trim()).append('\n')
            append("minPeykApiVersion=").append(manifest.minPeykApiVersion).append('\n')
            append("sdkVersion=").append(manifest.sdkVersion).append('\n')
            append("runtime=").append(manifest.runtime.trim().lowercase()).append('\n')
            append("entryPoint=").append(manifest.entryPoint.trim()).append('\n')
            append("icon=").append(manifest.icon?.trim().orEmpty()).append('\n')
            append("capabilities=").append(manifest.capabilities.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct().sorted().joinToString(",")).append('\n')
            append("events=").append(manifest.events.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted().joinToString(",")).append('\n')
            val pub = manifest.publisher
            append("publisher.id=").append(pub?.id?.trim().orEmpty()).append('\n')
            append("publisher.name=").append(pub?.name?.trim().orEmpty()).append('\n')
            append("publisher.publicKey=").append(pub?.publicKeyBase64?.trim().orEmpty()).append('\n')
            val c = manifest.contributions
            append("contrib.groupTools=").append(c?.groupTools.orEmpty().sorted().joinToString(",")).append('\n')
            append("contrib.channelTools=").append(c?.channelTools.orEmpty().sorted().joinToString(",")).append('\n')
            append("contrib.cardTypes=").append(c?.cardTypes.orEmpty().sorted().joinToString(",")).append('\n')
            append("contrib.intentKinds=").append(c?.intentKinds.orEmpty().sorted().joinToString(",")).append('\n')
            val s = manifest.session
            append("session=").append(s?.supported ?: false).append(':')
                .append(s?.minParticipants ?: 1).append(':')
                .append(s?.maxParticipants ?: 32).append(':')
                .append(s?.hostAuthoritative ?: true).append('\n')
            val r = manifest.resourceLimits
            append("limits=").append(r?.maxStorageBytes ?: 0L).append(':')
                .append(r?.maxRecords ?: 0).append(':')
                .append(r?.maxBridgeCallsPerMinute ?: 0).append(':')
                .append(r?.maxPendingTasks ?: 0)
        }
        return canonical.toByteArray(Charsets.UTF_8)
    }

    /**
     * Computes a reproducible, non-circular SHA-256 package digest over:
     * 1. Sorted relative paths, byte lengths, and contents of ALL extracted files EXCEPT `manifest.json`.
     * 2. Canonical manifest fields EXCLUDING `signature`.
     */
    fun computeCanonicalPackageDigest(extractDir: File, manifest: PeykPluginManifest): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(SIGNING_DOMAIN_V2.toByteArray(Charsets.UTF_8))
        md.update('\n'.code.toByte())
        val manifestBytes = canonicalManifestBytes(manifest)
        md.update("MANIFEST:${manifestBytes.size}\n".toByteArray(Charsets.UTF_8))
        md.update(manifestBytes)
        md.update('\n'.code.toByte())

        val files = extractDir.walkTopDown()
            .filter { it.isFile }
            .map { file -> file.relativeTo(extractDir).invariantSeparatorsPath to file }
            .filterNot { (rel, _) -> rel.equals("manifest.json", ignoreCase = true) }
            .sortedBy { (rel, _) -> rel }
            .toList()

        val buf = ByteArray(8192)
        for ((rel, file) in files) {
            md.update("FILE:$rel:${file.length()}\n".toByteArray(Charsets.UTF_8))
            FileInputStream(file).use { input ->
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                }
            }
            md.update('\n'.code.toByte())
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun buildCanonicalSigningPayload(
        pluginId: String,
        version: String,
        canonicalPackageDigestSha256: String
    ): ByteArray {
        val canonical = "$SIGNING_DOMAIN_V2\n$pluginId\n$version\n${canonicalPackageDigestSha256.lowercase()}"
        return canonical.toByteArray(Charsets.UTF_8)
    }

    /**
     * Signs a canonical package digest using an EC P-256 PKCS#8 private key (Base64).
     */
    fun signCanonicalDigest(
        pluginId: String,
        version: String,
        canonicalPackageDigestSha256: String,
        privateKeyBase64: String
    ): String {
        val keyBytes = MeshCrypto.decodeBase64(privateKeyBase64.trim())
        val privateKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(keyBytes))
        val signer = Signature.getInstance(SUPPORTED_ALGORITHM)
        signer.initSign(privateKey)
        signer.update(buildCanonicalSigningPayload(pluginId, version, canonicalPackageDigestSha256))
        return MeshCrypto.encodeBase64(signer.sign())
    }

    fun verifyManifestSignature(
        manifest: PeykPluginManifest,
        canonicalPackageDigestSha256: String
    ): Boolean {
        val publisher = manifest.publisher ?: return false
        val signatureInfo = manifest.signature ?: return false
        if (!signatureInfo.algorithm.equals(SUPPORTED_ALGORITHM, ignoreCase = true)) return false
        val pubKeyB64 = publisher.publicKeyBase64?.trim().orEmpty()
        val sigB64 = signatureInfo.valueBase64.trim()
        if (pubKeyB64.isEmpty() || sigB64.isEmpty()) return false

        return runCatching {
            val keyBytes = MeshCrypto.decodeBase64(pubKeyB64)
            val sigBytes = MeshCrypto.decodeBase64(sigB64)
            val publicKey: PublicKey = KeyFactory.getInstance("EC")
                .generatePublic(X509EncodedKeySpec(keyBytes))
            val verifier = Signature.getInstance(SUPPORTED_ALGORITHM)
            verifier.initVerify(publicKey)
            verifier.update(
                buildCanonicalSigningPayload(
                    pluginId = manifest.pluginId,
                    version = manifest.version,
                    canonicalPackageDigestSha256 = canonicalPackageDigestSha256
                )
            )
            verifier.verify(sigBytes)
        }.getOrDefault(false)
    }

    fun evaluate(
        manifest: PeykPluginManifest,
        canonicalPackageDigestSha256: String,
        isOfficialVerified: Boolean
    ): PluginTrustEvaluation {
        if (isOfficialVerified) {
            return PluginTrustEvaluation(
                tier = PluginTrustTier.OFFICIAL,
                isOfficial = true,
                isTrusted = true,
                isSignatureValid = true,
                publisherId = manifest.publisher?.id?.ifBlank { "peyk.official" } ?: "peyk.official",
                publisherName = manifest.publisher?.name?.ifBlank { "تیم رسمی پیک" } ?: "تیم رسمی پیک",
                reasonFa = "بسته رسمی با چک‌سام SHA-256 تأیید شده است."
            )
        }
        val sigValid = verifyManifestSignature(manifest, canonicalPackageDigestSha256)
        if (sigValid) {
            return PluginTrustEvaluation(
                tier = PluginTrustTier.SIGNED,
                isOfficial = false,
                isTrusted = false, // Valid crypto signature does NOT automatically imply Peyk trust
                isSignatureValid = true,
                publisherId = manifest.publisher?.id?.ifBlank { null },
                publisherName = manifest.publisher?.name?.ifBlank { manifest.author },
                reasonFa = "امضای دیجیتال معتبر است (SHA256withECDSA)، اما ناشر توسط پیک به‌طور مستقل تأیید نشده است؛ مجوزها را بررسی کنید."
            )
        }
        return PluginTrustEvaluation(
            tier = PluginTrustTier.UNVERIFIED,
            isOfficial = false,
            isTrusted = false,
            isSignatureValid = false,
            publisherId = manifest.publisher?.id?.ifBlank { null },
            publisherName = manifest.publisher?.name?.ifBlank { manifest.author },
            reasonFa = "این بسته بدون امضای دیجیتال معتبر است."
        )
    }
}
