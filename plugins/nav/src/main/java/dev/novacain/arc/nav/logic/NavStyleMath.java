package dev.novacain.arc.nav.logic;

import dev.novacain.arc.nav.prefs.NavConfig;

/**
 * Pure JVM calculations for gesture bar geometry, opacity, and restore-on-disable behavior.
 */
public final class NavStyleMath {
    private NavStyleMath() {}

    public static float clampUnit(float value) {
        if (Float.isNaN(value)) return 0f;
        return Math.max(0f, Math.min(1f, value));
    }

    public static int withOpacity(int argb, float opacity) {
        float clamped = clampUnit(opacity);
        int baseAlpha = (argb >>> 24) & 0xFF;
        int alpha = Math.round(baseAlpha * clamped);
        return (alpha << 24) | (argb & 0x00FFFFFF);
    }

    public static int interpolateArgb(float fraction, int startArgb, int endArgb) {
        float t = clampUnit(fraction);
        int a0 = (startArgb >>> 24) & 0xFF;
        int r0 = (startArgb >>> 16) & 0xFF;
        int g0 = (startArgb >>> 8) & 0xFF;
        int b0 = startArgb & 0xFF;

        int a1 = (endArgb >>> 24) & 0xFF;
        int r1 = (endArgb >>> 16) & 0xFF;
        int g1 = (endArgb >>> 8) & 0xFF;
        int b1 = endArgb & 0xFF;

        int a = Math.round(a0 + (a1 - a0) * t);
        int r = Math.round(r0 + (r1 - r0) * t);
        int g = Math.round(g0 + (g1 - g0) * t);
        int b = Math.round(b0 + (b1 - b0) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static float resolveSystemUiRadiusPx(NavConfig cfg, float density, Float originalRadiusPx) {
        if (cfg.enabled) {
            return (cfg.thicknessDp * density) / 2f;
        }
        return originalRadiusPx != null ? originalRadiusPx : 2f * density;
    }

    public static int resolveSystemUiWidthPx(NavConfig cfg, float density, Integer originalWidthPx) {
        if (cfg.enabled) {
            return Math.round(cfg.widthDp * density);
        }
        return originalWidthPx != null ? originalWidthPx : Math.round(NavConfig.DEFAULT_WIDTH_DP * density);
    }

    public static float resolveSystemUiAlpha(NavConfig cfg) {
        return cfg.enabled ? cfg.opacity : 1f;
    }

    public static int resolveLauncherWidthPx(NavConfig cfg, float density, int originalWidthPx) {
        return cfg.enabled ? Math.round(cfg.widthDp * density) : originalWidthPx;
    }

    public static int resolveLauncherHeightPx(NavConfig cfg, float density, int originalHeightPx) {
        return cfg.enabled ? Math.round(cfg.thicknessDp * density) : originalHeightPx;
    }

    public static int resolveLauncherHandleColor(NavConfig cfg, int originalColor, int customPaletteColor) {
        if (!cfg.enabled) return originalColor;
        int base = cfg.usesCustomColor() ? customPaletteColor : originalColor;
        return withOpacity(base, cfg.opacity);
    }
}
