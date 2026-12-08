package dev.novacain.arc.settingsentry.prefs;

import com.novacain.arc.sdk.PluginPrefs;

import java.util.Map;

/**
 * Resolved styling configuration for the Arc entry row in Android Settings.
 * Combines manual [PluginPrefs] with active `settings.arc-entry` / `settings.arc-entry-ripple` ArcScript options.
 */
public final class SettingsEntryStyle {
    public static final String TARGET_ENTRY = "settings.arc-entry";
    public static final String TARGET_RIPPLE = "settings.arc-entry-ripple";

    public static final String PALETTE_PRIMARY = "primary";
    public static final String PALETTE_SECONDARY = "secondary";
    public static final String PALETTE_TERTIARY = "tertiary";

    public final boolean enabled;
    public final boolean allowArcScript;
    public final String palette;
    public final int radiusDp;
    public final int rippleOpacityPercent;

    public SettingsEntryStyle(
            boolean enabled,
            boolean allowArcScript,
            String palette,
            int radiusDp,
            int rippleOpacityPercent
    ) {
        this.enabled = enabled;
        this.allowArcScript = allowArcScript;
        this.palette = normalizePalette(palette);
        this.radiusDp = clamp(radiusDp, 8, 32);
        this.rippleOpacityPercent = clamp(rippleOpacityPercent, 0, 100);
    }

    public static SettingsEntryStyle resolve(PluginPrefs prefs, Map<String, Map<String, String>> arcOptions) {
        boolean enabled = prefs.getBoolean("enabled", true);
        boolean allowScript = prefs.getBoolean("allow_arc_script", true);
        String palette = normalizePalette(prefs.getString("palette", PALETTE_SECONDARY));
        int radius = clamp(prefs.getInt("radius", 24), 8, 32);
        int rippleOpacity = clamp(prefs.getInt("ripple_opacity", 20), 0, 100);

        if (allowScript && arcOptions != null) {
            Map<String, String> entry = arcOptions.get(TARGET_ENTRY);
            if (entry != null) {
                String scriptPalette = entry.get("palette");
                if (isKnownPalette(scriptPalette)) {
                    palette = scriptPalette;
                }
                Integer scriptRadius = parseIntOrNull(entry.get("radius"));
                if (scriptRadius != null) {
                    radius = clamp(scriptRadius, 8, 32);
                }
            }
            Map<String, String> ripple = arcOptions.get(TARGET_RIPPLE);
            if (ripple != null) {
                Integer scriptOpacity = parseIntOrNull(ripple.get("opacity"));
                if (scriptOpacity != null) {
                    rippleOpacity = clamp(scriptOpacity, 0, 100);
                }
            }
        }
        return new SettingsEntryStyle(enabled, allowScript, palette, radius, rippleOpacity);
    }

    public int resolveAccentColorRes(boolean dark) {
        return switch (palette) {
            case PALETTE_PRIMARY -> dark ? android.R.color.system_accent1_700 : android.R.color.system_accent1_100;
            case PALETTE_TERTIARY -> dark ? android.R.color.system_accent3_700 : android.R.color.system_accent3_100;
            default -> dark ? android.R.color.system_accent2_700 : android.R.color.system_accent2_100;
        };
    }

    public int resolveRippleColor(boolean dark) {
        int base = dark ? 0x00FFFFFF : 0x00000000;
        int alpha = Math.round(rippleOpacityPercent * 255f / 100f);
        return base | (alpha << 24);
    }

    private static boolean isKnownPalette(String value) {
        return PALETTE_PRIMARY.equals(value)
                || PALETTE_SECONDARY.equals(value)
                || PALETTE_TERTIARY.equals(value);
    }

    private static String normalizePalette(String value) {
        return isKnownPalette(value) ? value : PALETTE_SECONDARY;
    }

    private static Integer parseIntOrNull(String value) {
        if (value == null) return null;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
