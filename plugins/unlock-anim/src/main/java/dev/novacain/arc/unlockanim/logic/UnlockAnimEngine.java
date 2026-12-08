package dev.novacain.arc.unlockanim.logic;

import dev.novacain.arc.unlockanim.prefs.UnlockAnimConfig;

/**
 * Pure JVM state machine and interpolation math for lockscreen unlock animation.
 */
public final class UnlockAnimEngine {
    public static final float WIDGET_PARALLAX_LAG = 0.85f;
    public static final float SCALE_DROP = 0.07f;
    public static final float ALPHA_RATE = 1.35f;
    public static final float PANEL_SWIPE_RANGE = 0.22f;

    public static final class FrameTransform {
        public final boolean active;
        public final float alpha;
        public final float clockScale;
        public final float clockTranslateYPx;
        public final float widgetsScale;
        public final float widgetsTranslateYPx;

        public FrameTransform(
                boolean active,
                float alpha,
                float clockScale,
                float clockTranslateYPx,
                float widgetsScale,
                float widgetsTranslateYPx
        ) {
            this.active = active;
            this.alpha = alpha;
            this.clockScale = clockScale;
            this.clockTranslateYPx = clockTranslateYPx;
            this.widgetsScale = widgetsScale;
            this.widgetsTranslateYPx = widgetsTranslateYPx;
        }
    }

    private volatile boolean onLockscreen;
    private volatile float panelProgress;
    private volatile float transitionProgress;

    public void onKeyguardTransition(String from, String to, float value, String state) {
        if ("LOCKSCREEN".equals(to) && (from == null || !from.endsWith("BOUNCER"))) {
            onLockscreen = true;
            panelProgress = 0f;
            transitionProgress = 0f;
        } else if ("LOCKSCREEN".equals(from) && "GONE".equals(to)) {
            transitionProgress = "CANCELED".equals(state) ? 0f : clampUnit(value);
            if ("FINISHED".equals(state)) {
                onLockscreen = false;
            }
        } else if ("LOCKSCREEN".equals(from)
                && ("AOD".equals(to) || "DOZING".equals(to) || "OCCLUDED".equals(to))) {
            onLockscreen = false;
            panelProgress = 0f;
            transitionProgress = 0f;
        } else if ("GONE".equals(to)) {
            onLockscreen = false;
        }
    }

    public boolean onPanelExpansionChanged(float fraction) {
        if (!onLockscreen) return false;
        panelProgress = clampUnit((1f - fraction) / PANEL_SWIPE_RANGE);
        return true;
    }

    public boolean isOnLockscreen() {
        return onLockscreen;
    }

    public float currentProgress() {
        return Math.max(panelProgress, transitionProgress);
    }

    public FrameTransform evaluate(UnlockAnimConfig config, float screenHeightPx) {
        float f = currentProgress();
        if (f <= 0f || !config.enabled) {
            return new FrameTransform(false, 1f, 1f, 0f, 1f, 0f);
        }
        float clampedF = Math.min(1f, f);
        float eased = easeOutCubic(clampedF);
        float alpha = Math.max(0f, 1f - clampedF * ALPHA_RATE);
        float scale = 1f - SCALE_DROP * eased;
        float baseShift = -screenHeightPx * config.distance * eased;
        return new FrameTransform(
                true,
                alpha,
                scale,
                baseShift,
                scale,
                baseShift * WIDGET_PARALLAX_LAG
        );
    }

    public static float easeOutCubic(float t) {
        float clamped = clampUnit(t);
        float inv = 1f - clamped;
        return 1f - inv * inv * inv;
    }

    private static float clampUnit(float v) {
        if (Float.isNaN(v)) return 0f;
        return Math.max(0f, Math.min(1f, v));
    }
}
