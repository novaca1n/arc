package dev.novacain.arc.qssliders.prefs;

import com.novacain.arc.sdk.PluginPrefs;

/**
 * Typed preferences for the Vertical QS Sliders plugin.
 */
public final class QsSlidersConfig {
    public final boolean enabled;
    public final boolean hideNativeBrightness;

    public QsSlidersConfig(boolean enabled, boolean hideNativeBrightness) {
        this.enabled = enabled;
        this.hideNativeBrightness = hideNativeBrightness;
    }

    public static QsSlidersConfig fromPrefs(PluginPrefs prefs) {
        if (prefs == null) return new QsSlidersConfig(true, true);
        boolean enabled = prefs.getBoolean("enabled", true);
        boolean hideNative = prefs.getBoolean("hide_native_brightness", true);
        return new QsSlidersConfig(enabled, hideNative);
    }
}
