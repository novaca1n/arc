package dev.novacain.arc.deskmode.prefs;

import com.novacain.arc.sdk.PluginPrefs;

/**
 * Typed preferences for the Desk Mode plugin.
 */
public final class DeskConfig {
    public static final long DEFAULT_DEBOUNCE_MS = 750L;

    public final boolean enabled;
    public final long debounceMs;

    public DeskConfig(boolean enabled, long debounceMs) {
        this.enabled = enabled;
        this.debounceMs = Math.max(250L, Math.min(2000L, debounceMs));
    }

    public static DeskConfig fromPrefs(PluginPrefs prefs) {
        if (prefs == null) return new DeskConfig(true, DEFAULT_DEBOUNCE_MS);
        boolean enabled = prefs.getBoolean("enabled", true);
        int debounce = prefs.getInt("debounce_ms", (int) DEFAULT_DEBOUNCE_MS);
        return new DeskConfig(enabled, debounce);
    }
}
