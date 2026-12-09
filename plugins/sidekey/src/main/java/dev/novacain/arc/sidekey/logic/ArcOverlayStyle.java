package dev.novacain.arc.sidekey.logic;

/** Shared monochrome styling, unified spring motion, and capture-safety helpers for SideKey. */
public final class ArcOverlayStyle {
    public static final int PURE_BLACK = 0xFF000000;
    public static final int PILL_BORDER = 0xFF242428;
    public static final int PLAYER_SURFACE = 0xFF0B0B0D;
    public static final int BATTERY_SURFACE = 0xFF0A0A0C;
    public static final int CARD_BORDER = 0xFF1F1F22;
    public static final int TRACK_BG = 0xFF242428;
    public static final int TEXT_PRIMARY = 0xFFFFFFFF;
    public static final int TEXT_SECONDARY = 0xFF9A9A9E;
    public static final int BUTTON_FILL = 0x17FFFFFF; // rgba(255,255,255,0.09)

    private ArcOverlayStyle() {}

    public static float stiffness(float elasticity) {
        float e = clamp01(elasticity);
        return 340f - 60f * e;
    }

    public static float damping(float elasticity, boolean exit) {
        float e = clamp01(elasticity);
        return exit ? 0.94f - 0.06f * e : 0.79f - 0.16f * e;
    }

    /**
     * Launcher return opacity curve synchronized with the shared damped spring parameters.
     */
    public static float returnOpacity(float progress, float elasticity) {
        float t = Math.max(0f, Math.min(1f, (progress - 0.62f) / 0.38f));
        if (t <= 0f) return 1f;
        if (t >= 1f) return 0f;
        double ratio = damping(elasticity, true);
        double omega = Math.sqrt(stiffness(elasticity));
        double oscillation = omega * Math.sqrt(Math.max(0.01, 1.0 - ratio * ratio));
        double seconds = t * 0.42;
        double envelope = Math.exp(-ratio * omega * seconds);
        double remainder = envelope * (Math.cos(oscillation * seconds)
                + ratio * omega / oscillation * Math.sin(oscillation * seconds));
        return (float) Math.max(0.0, Math.min(1.0, remainder * (1f - t * t)));
    }

    public static float depth(float scale, float spring, float hold) {
        return scale * (18f * Math.max(0f, Math.min(1.09f, spring)) + 5f * hold);
    }

    /** Four cubic segments, with vertical tangents at both bezel joins and at the apex. */
    public static float[] edgeCurve(float depth, float halfSpan) {
        return new float[] {
                0, -.77f * halfSpan, -.19f * depth, -.73f * halfSpan, -.38f * depth, -.54f * halfSpan,
                -.61f * depth, -.31f * halfSpan, -depth, -.35f * halfSpan, -depth, 0,
                -depth, .35f * halfSpan, -.61f * depth, .31f * halfSpan, -.38f * depth, .54f * halfSpan,
                -.19f * depth, .73f * halfSpan, 0, .77f * halfSpan, 0, halfSpan
        };
    }

    public static int captureExcludedFlags(int previous, int trusted, int exclusion) {
        if (exclusion == 0) throw new IllegalArgumentException("Capture exclusion flag is required");
        return previous | trusted | exclusion;
    }

    /**
     * Deep black card surface (#0B0B0D) with a very subtle muted artwork tint blended underneath
     * a dense dark layer. Passing {@code 0} returns pure {@link #PLAYER_SURFACE}.
     */
    public static int surface(int artworkTint) {
        if ((artworkTint & 0x00FFFFFF) == 0) return PLAYER_SURFACE;
        int baseR = (PLAYER_SURFACE >>> 16) & 0xFF;
        int baseG = (PLAYER_SURFACE >>> 8) & 0xFF;
        int baseB = PLAYER_SURFACE & 0xFF;
        int r = Math.min(255, baseR + (((artworkTint >>> 16) & 0xFF) * 8) / 100);
        int g = Math.min(255, baseG + (((artworkTint >>> 8) & 0xFF) * 8) / 100);
        int b = Math.min(255, baseB + ((artworkTint & 0xFF) * 8) / 100);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /** Strict monochrome white foreground for the battery pill (no acid colors). */
    public static int batteryTint(int accent, int percent, boolean charging) {
        return TEXT_PRIMARY;
    }

    private static float clamp01(float v) {
        return Float.isFinite(v) ? Math.max(0f, Math.min(1f, v)) : 0.65f;
    }
}
