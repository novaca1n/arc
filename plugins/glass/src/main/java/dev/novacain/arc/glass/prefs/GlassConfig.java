package dev.novacain.arc.glass.prefs;

import com.novacain.arc.sdk.PluginPrefs;

/**
 * Typed preferences for `dev.novacain.arc.glass`, backed by [PluginPrefs].
 */
public final class GlassConfig {
    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_SHADE_ALPHA = "shade_alpha";
    public static final String KEY_SHADE_BLUR = "shade_blur";
    public static final String KEY_SHADE_GRAIN = "shade_grain";
    public static final String KEY_DRAWER_ALPHA = "drawer_alpha";
    public static final String KEY_DRAWER_BLUR = "drawer_blur";
    public static final String KEY_DRAWER_GRAIN = "drawer_grain";
    public static final String KEY_SEARCH_ALPHA = "search_alpha";
    public static final String KEY_PANEL_ALPHA = "panel_alpha";
    public static final String KEY_NOTIF_ROUND = "notif_round";
    public static final String KEY_NOTIF_RADIUS = "notif_radius";
    public static final String KEY_NOTIF_GAP = "notif_gap";

    public final boolean enabled;
    public final float shadeAlpha;
    public final float shadeBlurDp;
    public final float shadeGrain;
    public final float drawerAlpha;
    public final float drawerBlurDp;
    public final float drawerGrain;
    public final float searchAlpha;
    public final float panelAlpha;
    public final boolean notifRound;
    public final float notifRadiusDp;
    public final float notifGapDp;

    public GlassConfig(
            boolean enabled,
            float shadeAlpha,
            float shadeBlurDp,
            float shadeGrain,
            float drawerAlpha,
            float drawerBlurDp,
            float drawerGrain,
            float searchAlpha,
            float panelAlpha,
            boolean notifRound,
            float notifRadiusDp,
            float notifGapDp
    ) {
        this.enabled = enabled;
        this.shadeAlpha = clamp(shadeAlpha, 0f, 1f);
        this.shadeBlurDp = clamp(shadeBlurDp, 0f, 120f);
        this.shadeGrain = clamp(shadeGrain, 0f, 1f);
        this.drawerAlpha = clamp(drawerAlpha, 0f, 1f);
        this.drawerBlurDp = clamp(drawerBlurDp, 0f, 120f);
        this.drawerGrain = clamp(drawerGrain, 0f, 1f);
        this.searchAlpha = clamp(searchAlpha, 0f, 1f);
        this.panelAlpha = clamp(panelAlpha, 0f, 1f);
        this.notifRound = notifRound;
        this.notifRadiusDp = clamp(notifRadiusDp, 8f, 40f);
        this.notifGapDp = clamp(notifGapDp, 0f, 24f);
    }

    public static GlassConfig defaults() {
        return new GlassConfig(false, 0.7f, 40f, 0.15f, 0.6f, 40f, 0.15f, 0.3f, 0.45f, false, 26f, 8f);
    }

    public static GlassConfig fromPrefs(PluginPrefs prefs) {
        if (prefs == null) return defaults();
        return new GlassConfig(
                prefs.getBoolean(KEY_ENABLED, false),
                prefs.getFloat(KEY_SHADE_ALPHA, 0.7f),
                prefs.getFloat(KEY_SHADE_BLUR, 40f),
                prefs.getFloat(KEY_SHADE_GRAIN, 0.15f),
                prefs.getFloat(KEY_DRAWER_ALPHA, 0.6f),
                prefs.getFloat(KEY_DRAWER_BLUR, 40f),
                prefs.getFloat(KEY_DRAWER_GRAIN, 0.15f),
                prefs.getFloat(KEY_SEARCH_ALPHA, 0.3f),
                prefs.getFloat(KEY_PANEL_ALPHA, 0.45f),
                prefs.getBoolean(KEY_NOTIF_ROUND, false),
                prefs.getFloat(KEY_NOTIF_RADIUS, 26f),
                prefs.getFloat(KEY_NOTIF_GAP, 8f)
        );
    }

    private static float clamp(float value, float min, float max) {
        if (Float.isNaN(value)) return min;
        return Math.max(min, Math.min(max, value));
    }
}
