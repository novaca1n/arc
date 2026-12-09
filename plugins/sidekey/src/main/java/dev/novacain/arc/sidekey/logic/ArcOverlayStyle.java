package dev.novacain.arc.sidekey.logic;

/** Shared motion, surface colors, and edge geometry for SideKey. */
public final class ArcOverlayStyle {
    private ArcOverlayStyle() {}

    public static float stiffness(float elasticity) {
        return 270f - 45f * elasticity;
    }

    public static float damping(float elasticity, boolean exit) {
        return exit ? 0.91f - 0.06f * elasticity : 0.79f - 0.14f * elasticity;
    }

    public static float returnOpacity(float progress, float elasticity) {
        float t = Math.max(0f, Math.min(1f, (progress - .64f) / .36f));
        if (t <= 0f) return 1f;
        if (t >= 1f) return 0f;
        double ratio = damping(elasticity, true);
        double omega = Math.sqrt(stiffness(elasticity));
        double oscillation = omega * Math.sqrt(1 - ratio * ratio);
        double seconds = t * .46;
        double envelope = Math.exp(-ratio * omega * seconds);
        double remainder = envelope * (Math.cos(oscillation * seconds)
                + ratio * omega / oscillation * Math.sin(oscillation * seconds));
        return (float) Math.max(0, Math.min(1, remainder * (1f - t * t)));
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

    public static int surface(int tint) {
        int r = 22 + ((tint >>> 16) & 255) * 14 / 100;
        int g = 24 + ((tint >>> 8) & 255) * 14 / 100;
        int b = 30 + (tint & 255) * 14 / 100;
        return 0xEB000000 | (r << 16) | (g << 8) | b;
    }

    public static int batteryTint(int accent, int percent, boolean charging) {
        if (charging) return 0xFF96E4B3;
        if (percent >= 0 && percent <= 10) return 0xFFFFAA98;
        if (percent >= 0 && percent <= 20) return 0xFFF9CF89;
        return accent;
    }
}
