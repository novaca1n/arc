package com.novacain.arc.runtime.pkg

/** Ed25519 SubjectPublicKeyInfo from the release public key, encoded as base64. */
object OfficialSigningKey {
    const val SPKI_BASE64 = "MCowBQYDK2VwAyEAWfjS5NEhY2IWaAJQ4Bq4twjerEPRQyk18lWi0ZSJVPA="
    val publicKey by lazy { Ed25519Verifier.publicKeyFromBase64(SPKI_BASE64) }

    fun matches(encoded: String?): Boolean = encoded != null && runCatching {
        Ed25519Verifier.publicKeyFromString(encoded).encoded.contentEquals(publicKey.encoded)
    }.getOrDefault(false)
}
