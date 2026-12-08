package com.novacain.arc.core.store

import com.novacain.arc.runtime.pkg.OfficialSigningKey

object OfficialRepository {
    const val NAME = "novaca1n/arc-repo"
    const val INDEX_URL = "https://novaca1n.github.io/arc-repo/repo.json"

    fun isOfficialUrl(indexUrl: String): Boolean =
        runCatching { RepoIndexParser.normalizeIndexUrl(indexUrl) }.getOrNull() == INDEX_URL

    fun isOfficialVerified(indexUrl: String, index: RepoIndex?): Boolean =
        isOfficialUrl(indexUrl) && OfficialSigningKey.matches(index?.signingPublicKey)

    fun requirePinnedKey(indexUrl: String, index: RepoIndex) {
        require(!isOfficialUrl(indexUrl) || isOfficialVerified(indexUrl, index)) {
            "The official repository signing key does not match the release key"
        }
    }

    fun sourceKey(indexUrl: String, index: RepoIndex, entry: RepoPluginEntry): String? {
        requirePinnedKey(indexUrl, index)
        if (!isOfficialUrl(indexUrl)) return entry.signingPublicKey ?: index.signingPublicKey
        require(entry.signingPublicKey == null || OfficialSigningKey.matches(entry.signingPublicKey)) {
            "The plugin signing key does not match the official repository release key"
        }
        return OfficialSigningKey.SPKI_BASE64
    }
}
