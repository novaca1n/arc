package dev.novacain.arc.depth.prefs;

import com.novacain.arc.sdk.PluginPrefs;

/**
 * Preferences and blob/pref IPC keys for the Depth plugin.
 */
public final class DepthConfig {
    public static final String BLOB_DEPTH_CUTOUT = "depth_cutout";
    public static final String BLOB_CLOCK_SHOT = "clock_shot";
    public static final String KEY_CUT_REQUEST = "cut_request";
    public static final String KEY_CUT_DONE = "cut_done";
    public static final String KEY_CLOCK_SHOT_RECT = "clock_shot_rect";

    public final boolean enabled;
    public final float cover;

    public DepthConfig(boolean enabled, float cover) {
        this.enabled = enabled;
        this.cover = Math.max(0f, Math.min(1f, cover));
    }

    public static DepthConfig fromPrefs(PluginPrefs prefs) {
        if (prefs == null) return new DepthConfig(false, 0.35f);
        boolean enabled = prefs.getBoolean("enabled", false);
        float cover = prefs.getFloat("cover", 0.35f);
        return new DepthConfig(enabled, cover);
    }
}
