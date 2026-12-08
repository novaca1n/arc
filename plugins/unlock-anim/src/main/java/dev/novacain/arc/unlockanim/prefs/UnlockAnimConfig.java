package dev.novacain.arc.unlockanim.prefs;

import com.novacain.arc.sdk.PluginPrefs;

/**
 * Immutable configuration for the iOS-style unlock animation backed by {@link PluginPrefs}.
 */
public final class UnlockAnimConfig {
    public static final float DEFAULT_DISTANCE = 0.22f;
    public static final float MIN_DISTANCE = 0.05f;
    public static final float MAX_DISTANCE = 0.50f;

    public final boolean enabled;
    public final float distance;

    public UnlockAnimConfig(boolean enabled, float distance) {
        this.enabled = enabled;
        this.distance = clamp(distance, MIN_DISTANCE, MAX_DISTANCE, DEFAULT_DISTANCE);
    }

    public static UnlockAnimConfig defaults() {
        return new UnlockAnimConfig(true, DEFAULT_DISTANCE);
    }

    public static UnlockAnimConfig fromPrefs(PluginPrefs prefs) {
        if (prefs == null) return defaults();
        boolean enabled = prefs.getBoolean("enabled", true);
        float distance = prefs.getFloat("distance", DEFAULT_DISTANCE);
        return new UnlockAnimConfig(enabled, distance);
    }

    private static float clamp(float value, float min, float max, float fallback) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return fallback;
        return Math.max(min, Math.min(max, value));
    }
}
