package dev.novacain.arc.qssliders.logic;

/**
 * Pure JVM-testable math for brightness gamma scaling, volume steps, drag clamping, and 1x2 tile specs.
 */
public final class SliderMath {
    public static final int GAMMA_MAX = 65535;
    public static final int SPAN_X = 1;
    public static final int SPAN_Y = 2;

    public static final String SPEC_BRIGHT = "custom(com.novacain.arc/.proxy.PluginTileSlot0)";
    public static final String SPEC_VOLUME = "custom(com.novacain.arc/.proxy.PluginTileSlot1)";

    private SliderMath() {
    }

    public static boolean isOurSpec(String spec) {
        return SPEC_BRIGHT.equals(spec) || SPEC_VOLUME.equals(spec);
    }

    public static boolean isBrightnessSpec(String spec) {
        return SPEC_BRIGHT.equals(spec);
    }

    public static float clampUnit(float value) {
        if (Float.isNaN(value)) return 0f;
        return Math.max(0f, Math.min(1f, value));
    }

    public static float dragValue(float downValue, float downY, float currentY, int height) {
        int safeHeight = Math.max(1, height);
        return clampUnit(downValue + (downY - currentY) / safeHeight);
    }

    public static float gammaToNormalized(int gamma) {
        return clampUnit(gamma / (float) GAMMA_MAX);
    }

    public static int normalizedToGamma(float normalized) {
        return Math.round(clampUnit(normalized) * GAMMA_MAX);
    }

    public static float volumeToNormalized(int volume, int maxVolume) {
        if (maxVolume <= 0) return 0f;
        return clampUnit(volume / (float) maxVolume);
    }

    public static int normalizedToVolume(float normalized, int maxVolume) {
        return Math.round(clampUnit(normalized) * Math.max(1, maxVolume));
    }

    public static int brightnessHapticStep(float normalized) {
        return Math.round(clampUnit(normalized) * 20f);
    }

    public static boolean shouldHideNativeBrightness(boolean enabled, boolean hideSetting, String sysuiQsTiles) {
        return enabled && hideSetting && sysuiQsTiles != null && sysuiQsTiles.contains(SPEC_BRIGHT);
    }
}
