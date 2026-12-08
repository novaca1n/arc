package dev.novacain.arc.gravity.prefs;

import com.novacain.arc.sdk.PluginPrefs;

/**
 * Immutable configuration for Home Screen Gravity backed by {@link PluginPrefs}.
 */
public final class GravityConfig {
    public static final float DEFAULT_GRAVITY_SCALE = 1.7f;
    public static final float DEFAULT_SHAKE_THRESHOLD = 11.0f;

    public final boolean enabled;
    public final float gravityScale;
    public final float shakeThreshold;

    public GravityConfig(boolean enabled, float gravityScale, float shakeThreshold) {
        this.enabled = enabled;
        this.gravityScale = clamp(gravityScale, 0.8f, 3.0f, DEFAULT_GRAVITY_SCALE);
        this.shakeThreshold = clamp(shakeThreshold, 8.0f, 18.0f, DEFAULT_SHAKE_THRESHOLD);
    }

    public static GravityConfig defaults() {
        return new GravityConfig(false, DEFAULT_GRAVITY_SCALE, DEFAULT_SHAKE_THRESHOLD);
    }

    public static GravityConfig fromPrefs(PluginPrefs prefs) {
        if (prefs == null) return defaults();
        boolean enabled = prefs.getBoolean("enabled", false);
        float gravityScale = prefs.getFloat("gravityScale", DEFAULT_GRAVITY_SCALE);
        float shakeThreshold = prefs.getFloat("shakeThreshold", DEFAULT_SHAKE_THRESHOLD);
        return new GravityConfig(enabled, gravityScale, shakeThreshold);
    }

    private static float clamp(float value, float min, float max, float fallback) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return fallback;
        return Math.max(min, Math.min(max, value));
    }
}
