package com.example.p2p.mesh

import android.content.Context
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class MeshKeyPair(
    val publicKeyBase64: String,
    val privateKeyBase64: String
)

data class MeshEncryptedBox(
    val ivBase64: String,
    val cipherBase64: String
)

/**
 * End-to-end cryptography for Multi-Hop Mesh envelopes.
 * Uses EC P-256 (secp256r1) + ECDH + AES-256-GCM + SHA256withECDSA,
 * compatible with all Android API 24+ devices and plain JVM tests.
 */
object MeshCrypto {
    private const val CURVE_NAME = "secp256r1"
    private const val KEY_DERIVATION_DOMAIN = "peyk-mesh-aes-v1"
    private const val SIGNATURE_DOMAIN = "peyk-mesh-sig-v1"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12

    private val secureRandom = SecureRandom()

    fun generateKeyPair(): MeshKeyPair {
        val kpg = KeyPairGenerator.getInstance("EC")
        runCatching {
            kpg.initialize(ECGenParameterSpec(CURVE_NAME), secureRandom)
        }.onFailure {
            kpg.initialize(256, secureRandom)
        }
        val kp = kpg.generateKeyPair()
        return MeshKeyPair(
            publicKeyBase64 = encodeBase64(kp.public.encoded),
            privateKeyBase64 = encodeBase64(kp.private.encoded)
        )
    }

    fun isValidPublicKey(publicKeyBase64: String): Boolean {
        if (publicKeyBase64.isBlank()) return false
        return runCatching { decodePublicKey(publicKeyBase64) }.isSuccess
    }

    fun encryptForPeer(
        plaintext: ByteArray,
        senderPrivateKeyBase64: String,
        recipientPublicKeyBase64: String,
        packetId: String
    ): MeshEncryptedBox? {
        return runCatching {
            val aesKey = deriveSharedAesKey(senderPrivateKeyBase64, recipientPublicKeyBase64, packetId)
            val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(packetId.toByteArray(StandardCharsets.UTF_8))
            val encrypted = cipher.doFinal(plaintext)
            MeshEncryptedBox(
                ivBase64 = encodeBase64(iv),
                cipherBase64 = encodeBase64(encrypted)
            )
        }.getOrNull()
    }

    fun decryptFromPeer(
        ivBase64: String,
        cipherBase64: String,
        recipientPrivateKeyBase64: String,
        senderPublicKeyBase64: String,
        packetId: String
    ): ByteArray? {
        return runCatching {
            val aesKey = deriveSharedAesKey(recipientPrivateKeyBase64, senderPublicKeyBase64, packetId)
            val iv = decodeBase64(ivBase64)
            val cipherBytes = decodeBase64(cipherBase64)
            if (iv.size != GCM_IV_BYTES || cipherBytes.isEmpty()) return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(packetId.toByteArray(StandardCharsets.UTF_8))
            cipher.doFinal(cipherBytes)
        }.getOrNull()
    }

    fun signEnvelope(
        packetId: String,
        originPeerId: String,
        targetPeerId: String,
        chatId: String,
        payloadKind: String,
        isEncrypted: Boolean,
        ivBase64: String,
        payloadBase64: String,
        timestamp: Long,
        privateKeyBase64: String
    ): String {
        val canonical = canonicalPayload(
            packetId = packetId,
            originPeerId = originPeerId,
            targetPeerId = targetPeerId,
            chatId = chatId,
            payloadKind = payloadKind,
            isEncrypted = isEncrypted,
            ivBase64 = ivBase64,
            payloadBase64 = payloadBase64,
            timestamp = timestamp
        )
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initSign(decodePrivateKey(privateKeyBase64), secureRandom)
        sig.update(canonical)
        return encodeBase64(sig.sign())
    }

    fun verifyEnvelopeSignature(
        packetId: String,
        originPeerId: String,
        targetPeerId: String,
        chatId: String,
        payloadKind: String,
        isEncrypted: Boolean,
        ivBase64: String,
        payloadBase64: String,
        timestamp: Long,
        signatureBase64: String,
        publicKeyBase64: String
    ): Boolean {
        if (signatureBase64.isBlank() || publicKeyBase64.isBlank()) return false
        return runCatching {
            val canonical = canonicalPayload(
                packetId = packetId,
                originPeerId = originPeerId,
                targetPeerId = targetPeerId,
                chatId = chatId,
                payloadKind = payloadKind,
                isEncrypted = isEncrypted,
                ivBase64 = ivBase64,
                payloadBase64 = payloadBase64,
                timestamp = timestamp
            )
            val sig = Signature.getInstance("SHA256withECDSA")
            sig.initVerify(decodePublicKey(publicKeyBase64))
            sig.update(canonical)
            sig.verify(decodeBase64(signatureBase64))
        }.getOrDefault(false)
    }

    private fun canonicalPayload(
        packetId: String,
        originPeerId: String,
        targetPeerId: String,
        chatId: String,
        payloadKind: String,
        isEncrypted: Boolean,
        ivBase64: String,
        payloadBase64: String,
        timestamp: Long
    ): ByteArray {
        return buildString {
            append(SIGNATURE_DOMAIN).append('|')
            append(packetId).append('|')
            append(originPeerId).append('|')
            append(targetPeerId).append('|')
            append(chatId).append('|')
            append(payloadKind).append('|')
            append(isEncrypted).append('|')
            append(ivBase64).append('|')
            append(payloadBase64).append('|')
            append(timestamp)
        }.toByteArray(StandardCharsets.UTF_8)
    }

    private fun deriveSharedAesKey(
        localPrivateKeyBase64: String,
        remotePublicKeyBase64: String,
        packetId: String
    ): SecretKeySpec {
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(decodePrivateKey(localPrivateKeyBase64))
        agreement.doPhase(decodePublicKey(remotePublicKeyBase64), true)
        val sharedSecret = agreement.generateSecret()

        val md = MessageDigest.getInstance("SHA-256")
        md.update(KEY_DERIVATION_DOMAIN.toByteArray(StandardCharsets.UTF_8))
        md.update('|'.code.toByte())
        md.update(sharedSecret)
        md.update('|'.code.toByte())
        md.update(packetId.toByteArray(StandardCharsets.UTF_8))
        val keyBytes = md.digest()
        return SecretKeySpec(keyBytes, "AES")
    }

    private fun decodePublicKey(base64: String): PublicKey {
        val bytes = decodeBase64(base64)
        return KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes))
    }

    private fun decodePrivateKey(base64: String): PrivateKey {
        val bytes = decodeBase64(base64)
        return KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(bytes))
    }

    private const val B64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val B64_INV = IntArray(256) { -1 }.apply {
        for (i in B64_ALPHABET.indices) {
            this[B64_ALPHABET[i].code] = i
        }
    }

    fun encodeBase64(input: ByteArray): String {
        if (input.isEmpty()) return ""
        val out = StringBuilder(((input.size + 2) / 3) * 4)
        var i = 0
        while (i < input.size) {
            val b0 = input[i++].toInt() and 0xFF
            val has1 = i < input.size
            val b1 = if (has1) input[i++].toInt() and 0xFF else 0
            val has2 = i < input.size
            val b2 = if (has2) input[i++].toInt() and 0xFF else 0

            val triple = (b0 shl 16) or (b1 shl 8) or b2
            out.append(B64_ALPHABET[(triple ushr 18) and 0x3F])
            out.append(B64_ALPHABET[(triple ushr 12) and 0x3F])
            out.append(if (has1) B64_ALPHABET[(triple ushr 6) and 0x3F] else '=')
            out.append(if (has2) B64_ALPHABET[triple and 0x3F] else '=')
        }
        return out.toString()
    }

    fun decodeBase64(raw: String): ByteArray {
        val clean = raw.trim().filterNot { it == '\n' || it == '\r' || it == ' ' }
        if (clean.isEmpty()) return ByteArray(0)
        require(clean.length % 4 == 0) { "Invalid Base64 length" }
        var padding = 0
        if (clean.endsWith("==")) padding = 2 else if (clean.endsWith("=")) padding = 1
        val out = ByteArray((clean.length / 4) * 3 - padding)
        var inIdx = 0
        var outIdx = 0
        while (inIdx < clean.length) {
            val c0 = clean[inIdx++].code
            val c1 = clean[inIdx++].code
            val c2 = clean[inIdx++].code
            val c3 = clean[inIdx++].code
            val v0 = if (c0 < 256) B64_INV[c0] else -1
            val v1 = if (c1 < 256) B64_INV[c1] else -1
            val v2 = if (c2 == '='.code) 0 else if (c2 < 256) B64_INV[c2] else -1
            val v3 = if (c3 == '='.code) 0 else if (c3 < 256) B64_INV[c3] else -1
            require(v0 >= 0 && v1 >= 0 && v2 >= 0 && v3 >= 0) { "Invalid Base64 character" }
            val triple = (v0 shl 18) or (v1 shl 12) or (v2 shl 6) or v3
            if (outIdx < out.size) out[outIdx++] = ((triple ushr 16) and 0xFF).toByte()
            if (outIdx < out.size) out[outIdx++] = ((triple ushr 8) and 0xFF).toByte()
            if (outIdx < out.size) out[outIdx++] = (triple and 0xFF).toByte()
        }
        return out
    }
}

class MeshIdentityStore(private val context: Context) {
    private val prefs by lazy {
        context.getSharedPreferences("peyk_mesh_identity", Context.MODE_PRIVATE)
    }

    @Volatile
    private var cached: MeshKeyPair? = null

    @Synchronized
    fun getOrCreateKeyPair(): MeshKeyPair {
        cached?.let { return it }
        val pub = prefs.getString("pub_b64", null)
        val priv = prefs.getString("priv_b64", null)
        if (!pub.isNullOrBlank() && !priv.isNullOrBlank() && MeshCrypto.isValidPublicKey(pub)) {
            return MeshKeyPair(pub, priv).also { cached = it }
        }
        val generated = MeshCrypto.generateKeyPair()
        prefs.edit()
            .putString("pub_b64", generated.publicKeyBase64)
            .putString("priv_b64", generated.privateKeyBase64)
            .apply()
        cached = generated
        return generated
    }

    @Synchronized
    fun clearIdentity() {
        cached = null
        prefs.edit().clear().apply()
    }
}
