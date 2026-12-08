/*
 * Copyright 2026 HyperSpring contributors
 * Licensed under the Apache License, Version 2.0.
 *
 * Modified for arc-motion. Cup geometry from Genie.java and GlRenderer.java and damped motion from Spring.java
 * at fb846644333b0741a4464f051d94555637b867f1 is mapped onto Nothing Launcher
 * frames and live SurfaceControl bands.
 */
package dev.novacain.arc.motion.logic;

/**
 * HyperSpring Cup geometry for the Nothing Launcher motion adapter. Pure JVM.
 */
public final class ArcReferenceMotion {
    private static final float CUP_FADE = 0.12f;

    private ArcReferenceMotion() {}

    public static int duration(boolean opening, boolean widget) {
        return widget ? 295 : opening ? 350 : 370;
    }

    public static float width(double ms, boolean opening, boolean widget, float bounce) {
        return travel(ms, opening, widget, bounce, 1);
    }

    public static float vertical(
            double ms,
            boolean opening,
            boolean widget,
            boolean top,
            float strength,
            float bounce
    ) {
        double rate = top == opening ? 1 + 0.07 * strength : 1 - 0.035 * strength;
        return travel(ms, opening, widget, bounce, rate);
    }

    private static float travel(double ms, boolean opening, boolean widget, float bounce, double rate) {
        int duration = duration(opening, widget);
        if (ms <= 0) return 0f;
        if (ms >= duration) return 1f;
        double seconds = ms / 1000;
        double omega = 10500.0 / duration * rate;
        double damping = 0.98 - 0.95 * bounce;
        float value = 1f + spring(-1f, 0f, seconds, omega, damping);
        float settle = smooth(clamp((float) ((ms / duration - 0.85) / 0.15)));
        return mix(value, 1f, settle);
    }

    public static float spring(float offset, float velocity, double seconds, double omega, double damping) {
        double decay = damping * omega;
        double frequency = omega * Math.sqrt(1 - damping * damping);
        double sine = (velocity + decay * offset) / frequency;
        return (float) (Math.exp(-decay * seconds)
                * (offset * Math.cos(frequency * seconds) + sine * Math.sin(frequency * seconds)));
    }

    public static float gesture(float velocity, double seconds, float limit) {
        float offset = spring(0f, velocity, seconds, 29, 0.89);
        return Math.max(-limit, Math.min(limit, offset));
    }

    public static float reverse(float offset, float velocity, double ms) {
        if (ms >= 200) return 0f;
        return spring(offset, velocity, ms / 1000, 40, 0.87)
                * (1f - smooth(clamp((float) ((ms - 150) / 50))));
    }

    public static float taper(float windowWidth, float iconWidth, float fullWidth, float strength) {
        if (strength == 0f || fullWidth <= iconWidth) return 0f;
        float q = progress(windowWidth, iconWidth, fullWidth);
        return Math.min(0.95f, (fullWidth - iconWidth) * (far(q, strength) - near(q, strength))
                * envelope(q) / (2f * windowWidth));
    }

    public static float skew(
            float windowWidth,
            float iconWidth,
            float fullWidth,
            float windowCenter,
            float iconCenter,
            float fullCenter,
            float strength
    ) {
        if (strength == 0f || fullWidth <= iconWidth) return 0f;
        float q = progress(windowWidth, iconWidth, fullWidth);
        float offset = windowCenter - mix(iconCenter, fullCenter, q);
        return ((fullCenter - iconCenter) * (far(q, strength) - near(q, strength)) * envelope(q)
                + 0.5f * offset * envelope(q) * (1f - q)) / windowWidth;
    }

    public static float row(float y) {
        return mix(y, smooth(y), 0.5f);
    }

    public static float join(double ms, float shown, float next) {
        return next + reverse(shown - next, 0f, ms);
    }

    public static float iconArrival(float fit) {
        return (float) VideoMotion.smoother((fit - 0.24) / 0.72);
    }

    private static float progress(float width, float iconWidth, float fullWidth) {
        return clamp((width - iconWidth) / Math.max(1f, fullWidth - iconWidth));
    }

    private static float envelope(float q) {
        return smooth(clamp(q / CUP_FADE));
    }

    private static float far(float q, float strength) {
        return 1f - power(1f - q, 1f + 0.9f * strength);
    }

    private static float near(float q, float strength) {
        return power(q, 1f + 0.5f * strength);
    }

    private static float power(float x, float exponent) {
        return (float) Math.pow(x, exponent);
    }

    private static float smooth(float x) {
        return x * x * (3f - 2f * x);
    }

    private static float clamp(float x) {
        return Math.max(0f, Math.min(1f, x));
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
