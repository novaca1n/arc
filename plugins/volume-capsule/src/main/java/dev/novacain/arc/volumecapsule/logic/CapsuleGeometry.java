package dev.novacain.arc.volumecapsule.logic;

/**
 * Pure JVM geometry, rubber-band, and glyph wave calculations for the volume capsule.
 */
public final class CapsuleGeometry {
    private CapsuleGeometry() {}

    public static final class FrameRect {
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;
        public final float alpha;
        public final float radius;

        public FrameRect(float left, float top, float right, float bottom, float alpha, float radius) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.alpha = alpha;
            this.radius = radius;
        }

        public float width() {
            return right - left;
        }

        public float height() {
            return bottom - top;
        }
    }

    public static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    public static float computeRubberBand(float overPx, float limitPx) {
        if (overPx == 0f || limitPx <= 0f) return 0f;
        float abs = Math.abs(overPx);
        return Math.signum(overPx) * limitPx * (1f - 1f / (1f + 0.55f * abs / limitPx));
    }

    public static int waveCount(boolean muted, float levelFraction) {
        if (muted || levelFraction <= 0f) return 0;
        if (levelFraction <= 0.34f) return 1;
        if (levelFraction <= 0.67f) return 2;
        return 3;
    }

    public static FrameRect computeFrame(
            float expand,
            float presence,
            float pop,
            float stretchPx,
            float ax0,
            float ax1,
            float ay,
            float heightPx,
            float wThinPx,
            float wExpPx,
            float density,
            float viewWidthPx,
            boolean onRight
    ) {
        float w = (wThinPx + (wExpPx - wThinPx) * expand) * (1f + Math.max(-0.035f, Math.min(0.18f, pop)));
        float sa = Math.abs(stretchPx);
        w *= 1f - 0.16f * sa / (sa + 40f * density);
        float top = ay - heightPx / 2f - Math.max(stretchPx, 0f);
        float bottom = ay + heightPx / 2f + Math.max(-stretchPx, 0f);
        float inset = 3f * density * (1f - clamp01(expand));
        float left;
        float right;
        if (onRight) {
            right = ax1 + inset;
            left = right - w;
        } else {
            left = ax0 - inset;
            right = left + w;
        }
        float off = onRight
                ? (1f - presence) * (viewWidthPx - left + 24f * density)
                : -(1f - presence) * (right + 24f * density);
        left += off;
        right += off;
        float alpha = clamp01(presence * 2.2f);
        float rad = (right - left) / 2f;
        return new FrameRect(left, top, right, bottom, alpha, rad);
    }

    public static boolean isOutsideHitBox(
            float x,
            float y,
            float rectLeft,
            float rectTop,
            float rectRight,
            float rectBottom,
            float ax0,
            float wExpPx,
            float slopPx
    ) {
        return x < Math.min(rectLeft, ax0) - slopPx
                || x > Math.max(rectRight, ax0 + wExpPx) + slopPx
                || y < rectTop - slopPx
                || y > rectBottom + slopPx;
    }
}
