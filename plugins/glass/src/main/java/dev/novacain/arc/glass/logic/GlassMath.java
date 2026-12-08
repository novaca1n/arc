package dev.novacain.arc.glass.logic;

import java.util.Arrays;

/**
 * Pure-JVM alpha, blur, grain, and corner-geometry math for Glass.
 */
public final class GlassMath {
    private GlassMath() {}

    public static int scaleColorAlpha(int argb, float factor) {
        float clamped = Float.isNaN(factor) ? 0f : Math.max(0f, Math.min(1f, factor));
        int origAlpha = (argb >>> 24) & 0xFF;
        int newAlpha = Math.round(origAlpha * clamped) & 0xFF;
        return (newAlpha << 24) | (argb & 0x00FFFFFF);
    }

    public static int computeSearchBarFillColor(int argb, float searchAlpha) {
        float clamped = Float.isNaN(searchAlpha) ? 0f : Math.max(0f, Math.min(1f, searchAlpha));
        return scaleColorAlpha(argb, 0.6f + 0.4f * clamped);
    }

    public static int computeShadeBlurRadius(
            int requestedRadiusPx,
            float maxSystemRadiusPx,
            float shadeBlurDp,
            float density
    ) {
        if (maxSystemRadiusPx <= 0f || density <= 0f || shadeBlurDp <= 0f) return 0;
        float targetPx = shadeBlurDp * density;
        return Math.max(0, Math.round((requestedRadiusPx / maxSystemRadiusPx) * targetPx));
    }

    public static boolean shouldClearOpaqueForShade(float shadeAlpha) {
        return shadeAlpha < 0.99f;
    }

    public static float resolveScrimAlpha(float originalAlpha, float shadeAlpha) {
        return originalAlpha >= 0.99f ? shadeAlpha : originalAlpha;
    }

    public static float clampBehindAlpha(float behindAlpha, float shadeAlpha, String scrimState) {
        if (!"UNLOCKED".equals(scrimState) && !"SHADE_LOCKED".equals(scrimState)) {
            return behindAlpha;
        }
        return Math.min(behindAlpha, shadeAlpha);
    }

    public static float computeScrimGrainStrength(float grain, float viewAlpha, float targetAlpha) {
        if (grain <= 0f || viewAlpha <= 0.01f) return 0f;
        float norm = viewAlpha / Math.max(0.05f, targetAlpha);
        return grain * Math.min(1f, norm);
    }

    public static int computeDrawerDepthBlurRadius(
            float currentDepth,
            float fullAllAppsDepth,
            float drawerBlurDp,
            float density
    ) {
        if (drawerBlurDp <= 0f || fullAllAppsDepth <= 0f || density <= 0f) return 0;
        float k = Math.max(0f, Math.min(1f, currentDepth / fullAllAppsDepth));
        return Math.round(drawerBlurDp * density * k);
    }

    public static int computeSheetBlurRadius(float drawerBlurDp, float density, float scrimAlpha) {
        if (drawerBlurDp <= 0f || density <= 0f || scrimAlpha <= 0f) return 0;
        return Math.round(drawerBlurDp * density * 0.5f * Math.min(1f, scrimAlpha));
    }

    public static float computePanelBlurDp(float baseBlurDp) {
        return Math.max(0f, baseBlurDp * 0.6f);
    }

    public static boolean shouldApplyPanelGlass(boolean enabled, boolean liquidActive) {
        return enabled && !liquidActive;
    }

    public static float resolveNotificationDimenDp(
            int resId,
            int cornerId,
            int smallCornerId,
            int dividerId,
            float notifRadiusDp,
            float notifGapDp
    ) {
        if (resId == 0) return -1f;
        if (resId == cornerId || resId == smallCornerId) return notifRadiusDp;
        if (resId == dividerId) return notifGapDp;
        return -1f;
    }

    /**
     * Converts Android GradientDrawable radii (`tl, tr, br, bl` pairs) or oval/uniform radius
     * into `(tl, tr, bl, br)` clamped to half the smaller dimension.
     */
    public static float[] computeCornerRadii(
            boolean isOval,
            float[] rawCornerRadii8,
            float uniformRadius,
            int width,
            int height
    ) {
        float half = Math.max(0f, Math.min(width, height) / 2f);
        float[] out = new float[4];
        if (isOval) {
            Arrays.fill(out, half);
            return out;
        }
        if (rawCornerRadii8 != null && rawCornerRadii8.length >= 8) {
            out[0] = rawCornerRadii8[0];
            out[1] = rawCornerRadii8[2];
            out[2] = rawCornerRadii8[6];
            out[3] = rawCornerRadii8[4];
        } else {
            Arrays.fill(out, Math.max(0f, uniformRadius));
        }
        for (int i = 0; i < 4; i++) {
            out[i] = Math.max(0f, Math.min(out[i], half));
        }
        return out;
    }
}
