package dev.novacain.arc.shadewarm.prefs;

import com.novacain.arc.sdk.PluginPrefs;

/**
 * Configuration for the Shade Warm-Up plugin backed by {@link PluginPrefs}.
 */
public final class ShadeWarmConfig {
    public final boolean enabled;

    public ShadeWarmConfig(boolean enabled) {
        this.enabled = enabled;
    }

    public static ShadeWarmConfig fromPrefs(PluginPrefs prefs) {
        if (prefs == null) return new ShadeWarmConfig(true);
        return new ShadeWarmConfig(prefs.getBoolean("enabled", true));
    }
}
