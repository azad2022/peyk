package com.example.plugins

import com.example.p2p.mesh.MeshCrypto
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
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
 * 1. OFFICIAL: Verified by host bundled checksum registry.
 * 2. SIGNED: Valid ECDSA P-256 (`SHA256withECDSA`) signature over canonical plugin metadata + package checksum.
 * 3. UNVERIFIED: No valid signature; user receives explicit warning before installation/execution.
 */
object PluginTrustVerifier {
    const val SUPPORTED_ALGORITHM = "SHA256withECDSA"

    fun buildCanonicalSigningPayload(
        pluginId: String,
        version: String,
        checksumSha256: String
    ): ByteArray {
        val canonical = "PEYK-PLUGIN-SIGN-V1\n$pluginId\n$version\n${checksumSha256.lowercase()}"
        return canonical.toByteArray(Charsets.UTF_8)
    }

    fun verifyManifestSignature(
        manifest: PeykPluginManifest,
        checksumSha256: String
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
                    checksumSha256 = checksumSha256
                )
            )
            verifier.verify(sigBytes)
        }.getOrDefault(false)
    }

    fun evaluate(
        manifest: PeykPluginManifest,
        checksumSha256: String,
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
        val sigValid = verifyManifestSignature(manifest, checksumSha256)
        if (sigValid) {
            return PluginTrustEvaluation(
                tier = PluginTrustTier.SIGNED,
                isOfficial = false,
                isTrusted = true,
                isSignatureValid = true,
                publisherId = manifest.publisher?.id?.ifBlank { null },
                publisherName = manifest.publisher?.name?.ifBlank { manifest.author },
                reasonFa = "امضای دیجیتال توسعه‌دهنده با الگوریتم SHA256withECDSA معتبر است."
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
