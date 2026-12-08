package dev.novacain.arc.nav.prefs;

import com.novacain.arc.sdk.PluginPrefs;

/**
 * Immutable configuration for the gesture bar plugin backed by {@link PluginPrefs}.
 */
public final class NavConfig {
    public static final String PALETTE_SYSTEM = "system";
    public static final String PALETTE_A1 = "a1";
    public static final String PALETTE_A2 = "a2";
    public static final String PALETTE_A3 = "a3";

    public static final float DEFAULT_WIDTH_DP = 132f;
    public static final float DEFAULT_THICKNESS_DP = 4f;
    public static final float DEFAULT_OPACITY = 1f;

    public final boolean enabled;
    public final String color;
    public final float widthDp;
    public final float thicknessDp;
    public final float opacity;

    public NavConfig(boolean enabled, String color, float widthDp, float thicknessDp, float opacity) {
        this.enabled = enabled;
        this.color = normalizePalette(color);
        this.widthDp = clamp(widthDp, 40f, 300f, DEFAULT_WIDTH_DP);
        this.thicknessDp = clamp(thicknessDp, 2f, 10f, DEFAULT_THICKNESS_DP);
        this.opacity = clamp(opacity, 0f, 1f, DEFAULT_OPACITY);
    }

    public static NavConfig defaults() {
        return new NavConfig(false, PALETTE_SYSTEM, DEFAULT_WIDTH_DP, DEFAULT_THICKNESS_DP, DEFAULT_OPACITY);
    }

    public static NavConfig fromPrefs(PluginPrefs prefs) {
        if (prefs == null) return defaults();
        boolean enabled = prefs.getBoolean("enabled", false);
        String color = prefs.getString("color", PALETTE_SYSTEM);
        float width = prefs.getFloat("width", DEFAULT_WIDTH_DP);
        float thickness = prefs.getFloat("thickness", DEFAULT_THICKNESS_DP);
        float opacity = prefs.getFloat("opacity", DEFAULT_OPACITY);
        return new NavConfig(enabled, color, width, thickness, opacity);
    }

    public boolean usesCustomColor() {
        return enabled && !PALETTE_SYSTEM.equals(color);
    }

    private static String normalizePalette(String raw) {
        if (PALETTE_A1.equals(raw) || PALETTE_A2.equals(raw) || PALETTE_A3.equals(raw)) {
            return raw;
        }
        return PALETTE_SYSTEM;
    }

    private static float clamp(float value, float min, float max, float fallback) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return fallback;
        return Math.max(min, Math.min(max, value));
    }
}
