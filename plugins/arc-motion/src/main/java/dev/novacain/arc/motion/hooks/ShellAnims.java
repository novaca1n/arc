package dev.novacain.arc.motion.hooks;

import android.graphics.Color;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.view.animation.AnimationSet;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.view.animation.ScaleAnimation;
import android.view.animation.TranslateAnimation;

import dev.novacain.arc.motion.prefs.MotionConfig;
import dev.novacain.arc.motion.symbols.MotionSymbols;

/**
 * WM Shell window transitions for the ColorOS Fast preset.
 */
public final class ShellAnims {
    private ShellAnims() {}

    public static final class Spring implements Interpolator {
        private final double w;
        private final double z;
        private final double settle;

        public Spring(double response, double damping) {
            this.w = 2 * Math.PI / Math.max(0.05, response);
            this.z = Math.max(0.3, Math.min(1.0, damping));
            this.settle = settleTime(w, z);
        }

        private static double settleTime(double w, double z) {
            double eps = 0.004;
            if (z < 1) return Math.log(1 / (eps * Math.sqrt(1 - z * z))) / (z * w);
            double t = 1 / w;
            for (int i = 0; i < 30; i++) {
                double f = (1 + w * t) * Math.exp(-w * t) - eps;
                double df = -w * w * t * Math.exp(-w * t);
                t -= f / df;
            }
            return t;
        }

        public double at(double s) {
            if (z < 1) {
                double wd = w * Math.sqrt(1 - z * z);
                return 1 - Math.exp(-z * w * s) * (Math.cos(wd * s) + z * w / wd * Math.sin(wd * s));
            }
            return 1 - Math.exp(-w * s) * (1 + w * s);
        }

        public long durationMs() {
            return Math.round(settle * 1000);
        }

        @Override
        public float getInterpolation(float t) {
            return t >= 1f ? 1f : (float) at(t * settle);
        }
    }

    public static Spring spring(String style, boolean task) {
        if (MotionConfig.COLOROS.equals(style)) return task ? new Spring(0.40, 0.96) : new Spring(0.36, 1.0);
        return null;
    }

    public static Animation create(String style, int attr, float speed, MotionSymbols symbols) {
        return MotionConfig.COLOROS.equals(style) ? coloros(attr, speed, symbols) : null;
    }

    private static Animation coloros(int attr, float speed, MotionSymbols symbols) {
        Interpolator alphaI = new PathInterpolator(0.33f, 0f, 0.67f, 1f);
        return switch (attr) {
            case 4 -> co(true, speed, symbols, tr(1f, 0f, 350, new PathInterpolator(0.3f, 0.1f, 0.3f, 1f)));
            case 5 -> co(false, speed, symbols, tr(0f, -0.3f, 350, new PathInterpolator(0.3f, 0.15f, 0.3f, 1f)), al(1f, 0.5f, 350, alphaI));
            case 6 -> co(false, speed, symbols, tr(-0.3f, 0f, 350, new PathInterpolator(0.3f, 0.26f, 0.4f, 1f)), al(0.5f, 1f, 350, alphaI));
            case 7 -> co(true, speed, symbols, tr(0f, 1f, 350, new PathInterpolator(0.25f, 0.1f, 0.3f, 1f)));
            case 8, 12 -> coTask(speed, 1.099976f, 0f, symbols);
            case 9, 13 -> coTask(speed, 0f, -1.099976f, symbols);
            case 10 -> coTask(speed, -1.099976f, 0f, symbols);
            case 11 -> coTask(speed, 0f, 1.099976f, symbols);
            default -> null;
        };
    }

    private static Animation coTask(float speed, float from, float to, MotionSymbols symbols) {
        Animation shrink = sc(1f, 0.95f, 150, new PathInterpolator(0.33f, 0f, 0.67f, 1f));
        Animation zoom = sc(1f, 1.052582f, 270, new PathInterpolator(0.15f, 0f, 0.5f, 1f));
        zoom.setStartOffset(150);
        return co(true, speed, symbols, tr(from, to, 420, new PathInterpolator(0.4f, 0.4f, 0.08f, 1f)), shrink, zoom);
    }

    private static Animation co(boolean top, float k, MotionSymbols symbols, Animation... parts) {
        AnimationSet s = new AnimationSet(false);
        for (Animation a : parts) {
            a.setDuration(Math.round(a.getDuration() * k));
            a.setStartOffset(Math.round(a.getStartOffset() * k));
            a.setFillEnabled(true);
            a.setFillBefore(false);
            a.setFillAfter(true);
            s.addAnimation(a);
        }
        s.setFillAfter(true);
        if (top) s.setZAdjustment(Animation.ZORDER_TOP);
        if (symbols != null) symbols.configureShellAnimation(s, Color.BLACK);
        return s;
    }

    private static Animation tr(float from, float to, long ms, Interpolator i) {
        Animation a = new TranslateAnimation(
                Animation.RELATIVE_TO_SELF, from, Animation.RELATIVE_TO_SELF, to,
                Animation.RELATIVE_TO_SELF, 0f, Animation.RELATIVE_TO_SELF, 0f);
        a.setInterpolator(i);
        a.setDuration(ms);
        return a;
    }

    private static Animation sc(float from, float to, long ms, Interpolator i) {
        Animation a = new ScaleAnimation(from, to, from, to,
                Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f);
        a.setInterpolator(i);
        a.setDuration(ms);
        return a;
    }

    private static Animation al(float from, float to, long ms, Interpolator i) {
        Animation a = new AlphaAnimation(from, to);
        a.setInterpolator(i);
        a.setDuration(ms);
        return a;
    }
}
