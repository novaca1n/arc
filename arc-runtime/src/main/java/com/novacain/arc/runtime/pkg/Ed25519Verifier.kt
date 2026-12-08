package com.novacain.arc.runtime.pkg

import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

enum class TrustLevel {
    OFFICIAL,
    TOFU,
    UNVERIFIED_DEV,
}

data class TrustPolicy @JvmOverloads constructor(
    val trustedPublicKeys: List<PublicKey> = emptyList(),
    val devMode: Boolean = false,
    val devPublicKeys: List<PublicKey> = emptyList(),
    val thirdPartyPublicKeys: List<PublicKey> = emptyList(),
    val allowTofu: Boolean = false,
)

sealed interface VerificationResult {
    data class Verified(val devKey: Boolean) : VerificationResult
    data class TofuVerified(val keyFingerprint: String) : VerificationResult
    data object UnsignedAllowedByDevMode : VerificationResult
    data class Rejected(val reason: String) : VerificationResult
}

fun VerificationResult.trustLevel(): TrustLevel? = when (this) {
    is VerificationResult.Verified -> TrustLevel.OFFICIAL
    is VerificationResult.TofuVerified -> TrustLevel.TOFU
    VerificationResult.UnsignedAllowedByDevMode -> TrustLevel.UNVERIFIED_DEV
    is VerificationResult.Rejected -> null
}

object Ed25519Verifier {
    const val SIGNATURE_SIZE = 64
    private const val DOMAIN_PREFIX = "arc-sig-v2\n"

    // ASN.1 DER prefix for Ed25519 SubjectPublicKeyInfo (OID 1.3.101.112 + 32-byte BIT STRING)
    private val ED25519_SPKI_PREFIX = byteArrayOf(
        0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00,
    )

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val hex = StringBuilder(digest.size * 2)
        for (b in digest) {
            hex.append(Character.forDigit((b.toInt() ushr 4) and 0xF, 16))
            hex.append(Character.forDigit(b.toInt() and 0xF, 16))
        }
        return hex.toString()
    }

    fun buildCanonicalPayload(fileDigests: Map<String, String>): ByteArray {
        val builder = StringBuilder(DOMAIN_PREFIX)
        for (path in fileDigests.keys.sorted()) {
            builder.append(fileDigests.getValue(path)).append("  ").append(path).append('\n')
        }
        return builder.toString().toByteArray(StandardCharsets.UTF_8)
    }

    fun publicKeyFromRaw(raw32: ByteArray): PublicKey {
        require(raw32.size == 32) { "Ed25519 raw public key must be 32 bytes, got ${raw32.size}" }
        val spki = ByteArray(ED25519_SPKI_PREFIX.size + 32)
        System.arraycopy(ED25519_SPKI_PREFIX, 0, spki, 0, ED25519_SPKI_PREFIX.size)
        System.arraycopy(raw32, 0, spki, ED25519_SPKI_PREFIX.size, 32)
        return KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(spki))
    }

    fun publicKeyFromHex(hex: String): PublicKey {
        val clean = hex.trim().lowercase()
        require(clean.length == 64 && clean.all { it in '0'..'9' || it in 'a'..'f' }) {
            "Expected 64-char hex Ed25519 public key"
        }
        val raw = ByteArray(32) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return publicKeyFromRaw(raw)
    }

    fun publicKeyFromPem(pem: String): PublicKey {
        val base64 = pem.lineSequence()
            .map(String::trim)
            .filter { it.isNotEmpty() && !it.startsWith("-----") }
            .joinToString("")
        val der = Base64.getDecoder().decode(base64)
        return KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(der))
    }

    fun publicKeyFromBase64(base64: String): PublicKey {
        val clean = base64.trim().replace("\n", "").replace("\r", "")
        require(clean.isNotEmpty()) { "Base64 Ed25519 public key must not be empty" }
        val bytes = Base64.getDecoder().decode(clean)
        return when (bytes.size) {
            32 -> publicKeyFromRaw(bytes)
            ED25519_SPKI_PREFIX.size + 32 -> {
                val prefixMatches = ED25519_SPKI_PREFIX.indices.all { i -> bytes[i] == ED25519_SPKI_PREFIX[i] }
                require(prefixMatches) { "Invalid Ed25519 SPKI DER prefix" }
                KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(bytes))
            }
            else -> throw IllegalArgumentException(
                "Expected 32-byte raw or 44-byte SPKI Ed25519 public key, got ${bytes.size} bytes",
            )
        }
    }

    fun publicKeyFromString(encoded: String): PublicKey {
        val trimmed = encoded.trim()
        require(trimmed.isNotEmpty()) { "Encoded Ed25519 public key must not be empty" }
        return when {
            trimmed.startsWith("-----BEGIN") -> publicKeyFromPem(trimmed)
            trimmed.length == 64 && trimmed.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' } ->
                publicKeyFromHex(trimmed)
            else -> publicKeyFromBase64(trimmed)
        }
    }

    fun rawPublicKeyBytes(publicKey: PublicKey): ByteArray {
        val encoded = publicKey.encoded
        require(
            encoded.size == ED25519_SPKI_PREFIX.size + 32 &&
                ED25519_SPKI_PREFIX.indices.all { i -> encoded[i] == ED25519_SPKI_PREFIX[i] },
        ) {
            "Expected standard Ed25519 X.509 SPKI public key"
        }
        return encoded.copyOfRange(ED25519_SPKI_PREFIX.size, encoded.size)
    }

    fun fingerprint(publicKey: PublicKey): String = sha256Hex(rawPublicKeyBytes(publicKey))

    fun verifySignature(publicKey: PublicKey, payload: ByteArray, signatureBytes: ByteArray): Boolean {
        if (signatureBytes.size != SIGNATURE_SIZE) return false
        return runCatching {
            val sig = Signature.getInstance("Ed25519")
            sig.initVerify(publicKey)
            sig.update(payload)
            sig.verify(signatureBytes)
        }.getOrDefault(false)
    }

    fun verify(
        fileDigests: Map<String, String>,
        signatureBytes: ByteArray?,
        policy: TrustPolicy,
    ): VerificationResult {
        if (signatureBytes == null) {
            return if (policy.devMode) {
                VerificationResult.UnsignedAllowedByDevMode
            } else {
                VerificationResult.Rejected("Missing signature.ed25519")
            }
        }
        if (signatureBytes.size != SIGNATURE_SIZE) {
            return VerificationResult.Rejected("Invalid signature length: ${signatureBytes.size} (expected $SIGNATURE_SIZE)")
        }

        val payload = buildCanonicalPayload(fileDigests)
        for (key in policy.trustedPublicKeys) {
            if (verifySignature(key, payload, signatureBytes)) {
                return VerificationResult.Verified(devKey = false)
            }
        }
        if (policy.devMode) {
            for (key in policy.devPublicKeys) {
                if (verifySignature(key, payload, signatureBytes)) {
                    return VerificationResult.Verified(devKey = true)
                }
            }
        }
        if (policy.allowTofu) {
            for (key in policy.thirdPartyPublicKeys) {
                if (verifySignature(key, payload, signatureBytes)) {
                    return VerificationResult.TofuVerified(fingerprint(key))
                }
            }
        }
        return VerificationResult.Rejected("Signature did not verify against any trusted key")
    }
}
