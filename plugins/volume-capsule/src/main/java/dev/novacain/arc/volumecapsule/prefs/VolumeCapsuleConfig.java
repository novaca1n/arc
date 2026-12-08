package dev.novacain.arc.volumecapsule.prefs;

import com.novacain.arc.sdk.PluginPrefs;

/**
 * Immutable hot-reloadable configuration for `dev.novacain.arc.volume-capsule`.
 */
public final class VolumeCapsuleConfig {
    public final boolean enabled;
    public final int collapseDelayMs;
    public final int blurRadiusDp;

    public VolumeCapsuleConfig(boolean enabled, int collapseDelayMs, int blurRadiusDp) {
        this.enabled = enabled;
        this.collapseDelayMs = Math.max(600, Math.min(3000, collapseDelayMs));
        this.blurRadiusDp = Math.max(0, Math.min(48, blurRadiusDp));
    }

    public static VolumeCapsuleConfig fromPrefs(PluginPrefs prefs) {
        return new VolumeCapsuleConfig(
                prefs.getBoolean("enabled", true),
                prefs.getInt("collapse_delay_ms", 1400),
                prefs.getInt("blur_radius_dp", 30)
        );
    }
}
