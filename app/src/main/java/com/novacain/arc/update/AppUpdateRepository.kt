package com.novacain.arc.update

sealed interface UpdateCheckResult {
    data class Available(val release: AppRelease) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class Skipped(val cached: AppRelease?) : UpdateCheckResult
    data class Failed(val kind: UpdateErrorKind, val message: String) : UpdateCheckResult
}

class AppUpdateRepository(
    private val source: ReleaseSource,
    private val store: UpdateStore,
    private val currentVersion: String,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    fun check(force: Boolean): UpdateCheckResult {
        val now = clock()
        if (!force && (!store.autoCheckEnabled || (store.lastCheckMs > 0L && now - store.lastCheckMs < CHECK_INTERVAL_MS))) {
            return UpdateCheckResult.Skipped(cachedAvailable())
        }

        val rawJson = try {
            source.fetchReleasesJson()
        } catch (e: UpdateCheckException) {
            return UpdateCheckResult.Failed(e.kind, e.message ?: "Update check failed")
        } catch (e: Exception) {
            return UpdateCheckResult.Failed(UpdateErrorKind.NETWORK, e.message ?: "Update check failed")
        }

        val releases = try {
            GitHubReleaseParser.parseReleases(rawJson)
        } catch (e: Exception) {
            return UpdateCheckResult.Failed(UpdateErrorKind.PARSE, e.message ?: "Failed to parse releases")
        }

        val latest = GitHubReleaseParser.pickLatestNewer(releases, currentVersion)
        store.lastCheckMs = now
        store.cachedReleaseJson = latest?.let { GitHubReleaseParser.toJson(it) }

        return if (latest != null) {
            UpdateCheckResult.Available(latest)
        } else {
            UpdateCheckResult.UpToDate
        }
    }

    fun cachedAvailable(): AppRelease? {
        val raw = store.cachedReleaseJson ?: return null
        val release = GitHubReleaseParser.fromJson(raw) ?: return null
        val current = SemVer.parse(currentVersion) ?: return null
        return release.takeIf { it.version > current }
    }

    fun dismiss(tag: String) {
        store.dismissedTag = tag
    }

    fun isDismissed(release: AppRelease): Boolean = store.dismissedTag == release.tag

    companion object {
        const val CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L
    }
}
