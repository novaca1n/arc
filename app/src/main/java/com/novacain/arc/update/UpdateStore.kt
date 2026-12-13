package com.novacain.arc.update

import android.content.SharedPreferences

interface UpdateStore {
    var autoCheckEnabled: Boolean
    var lastCheckMs: Long
    var cachedReleaseJson: String?
    var dismissedTag: String?
}

class SharedPrefsUpdateStore(
    private val prefs: SharedPreferences,
) : UpdateStore {

    override var autoCheckEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_CHECK, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_CHECK, value).apply()
        }

    override var lastCheckMs: Long
        get() = prefs.getLong(KEY_LAST_CHECK_MS, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_CHECK_MS, value).apply()
        }

    override var cachedReleaseJson: String?
        get() = prefs.getString(KEY_CACHED_RELEASE_JSON, null)
        set(value) {
            prefs.edit().putString(KEY_CACHED_RELEASE_JSON, value).apply()
        }

    override var dismissedTag: String?
        get() = prefs.getString(KEY_DISMISSED_TAG, null)
        set(value) {
            prefs.edit().putString(KEY_DISMISSED_TAG, value).apply()
        }

    companion object {
        const val PREFS_NAME = "arc_updater"
        private const val KEY_AUTO_CHECK = "auto_check_enabled"
        private const val KEY_LAST_CHECK_MS = "last_check_ms"
        private const val KEY_CACHED_RELEASE_JSON = "cached_release_json"
        private const val KEY_DISMISSED_TAG = "dismissed_tag"
    }
}
