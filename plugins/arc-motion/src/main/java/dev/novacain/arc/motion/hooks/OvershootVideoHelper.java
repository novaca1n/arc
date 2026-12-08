package dev.novacain.arc.motion.hooks;

import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;

import com.novacain.arc.bridge.XposedHelpers;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import dev.novacain.arc.motion.symbols.MotionSymbols;

import dev.novacain.arc.motion.logic.ArcReferenceMotion;
import dev.novacain.arc.motion.logic.VideoMotion;
import dev.novacain.arc.motion.pipeline.MotionFramePipeline;

/**
 * Video-reference matrix/crop/stretch and reverse-join helpers for {@link OvershootListener}.
 */
final class OvershootVideoHelper {
    private OvershootVideoHelper() {}

    static boolean computeVideoMatrix(
            Object anim,
            RectF cur,
            Rect original,
            float sx,
            float sy,
            boolean opening,
            boolean probeFrame,
            boolean widgetOpen,
            float bend,
            float workspaceTaper,
            float axisX,
            float axisY,
            MotionFramePipeline.DockProbeSink sink,
            Matrix outMatrix,
            float[] outValues,
            Rect outCrop,
            Rect outStretchBounds,
            float[] outStretchXYAndScaleRadius
    ) {
        float effectiveBend = probeFrame ? 0f : bend;
        if (!opening && effectiveBend <= 0.001f && !probeFrame) return false;
        float windowScale = Math.min(1f, Math.min(sx, sy));
        if (opening) {
            float contentX = VideoMotion.openingContentScale(sx, sy);
            float contentY = VideoMotion.openingContentScale(sy, sx);
            int width = Math.min(original.width(), Math.max(1, Math.round(cur.width() / contentX)));
            int height = Math.min(original.height(), Math.max(1, Math.round(cur.height() / contentY)));
            int left = original.left + (original.width() - width) / 2;
            int top = original.top + (original.height() - height) / 2;
            outCrop.set(left, top, left + width, top + height);
            sx = cur.width() / width;
            sy = cur.height() / height;
        } else if (sink != null && sink.closingCrop(anim, original, outCrop)) {
            sx = cur.width() / outCrop.width();
            sy = cur.height() / outCrop.height();
        } else {
            outCrop.set(original);
        }
        float taper = probeFrame ? 0f : workspaceTaper;
        float skewX = -axisX * (effectiveBend * 0.33f + Math.abs(taper) * 0.30f) * cur.width() / original.height();
        float skewY = -axisY * effectiveBend * 0.082f * cur.height() / original.width();
        float squeeze = 1f - effectiveBend * 0.07f;
        sx *= squeeze;
        sy *= 1f - effectiveBend * 0.035f;
        float probeScale = (float) Math.sqrt(sx * sy);
        outValues[0] = sx;
        outValues[1] = skewX;
        outValues[2] = cur.centerX() - sx * outCrop.exactCenterX() - skewX * outCrop.exactCenterY();
        outValues[3] = skewY;
        outValues[4] = sy;
        outValues[5] = cur.centerY() - skewY * outCrop.exactCenterX() - sy * outCrop.exactCenterY();
        outValues[6] = 0f;
        outValues[7] = 0f;
        outValues[8] = 1f;
        outMatrix.setValues(outValues);
        float roll = VideoMotion.roll(effectiveBend, axisX, widgetOpen);
        outMatrix.postRotate(roll, cur.centerX(), cur.centerY());
        outStretchBounds.set(original);
        outStretchXYAndScaleRadius[0] = axisX * effectiveBend * 0.18f;
        outStretchXYAndScaleRadius[1] = axisY * effectiveBend * 0.27f + taper * 0.65f;
        outStretchXYAndScaleRadius[2] = probeScale;
        outStretchXYAndScaleRadius[3] = (opening ? windowScale : Math.min(1f, Math.min(sx, sy)))
                / probeScale * (1f + 0.65f * effectiveBend);
        return true;
    }

    static RectF computeReverseFrame(
            RectF original,
            double elapsedMs,
            boolean referenceMotion,
            RectF reverseOffset,
            RectF reverseVelocity,
            RectF outReverseFrame
    ) {
        if (referenceMotion) {
            outReverseFrame.set(
                    original.left + ArcReferenceMotion.reverse(reverseOffset.left, reverseVelocity.left, elapsedMs),
                    original.top + ArcReferenceMotion.reverse(reverseOffset.top, reverseVelocity.top, elapsedMs),
                    original.right + ArcReferenceMotion.reverse(reverseOffset.right, reverseVelocity.right, elapsedMs),
                    original.bottom + ArcReferenceMotion.reverse(reverseOffset.bottom, reverseVelocity.bottom, elapsedMs)
            );
            return outReverseFrame.isEmpty() ? original : outReverseFrame;
        }
        float weight = VideoMotion.reverseOffsetWeight(elapsedMs);
        if (weight == 0f) return original;
        outReverseFrame.set(
                original.left + reverseOffset.left * weight,
                original.top + reverseOffset.top * weight,
                original.right + reverseOffset.right * weight,
                original.bottom + reverseOffset.bottom * weight
        );
        return outReverseFrame.isEmpty() ? original : outReverseFrame;
    }

    static long updateArcVelocity(
            RectF st,
            RectF original,
            long now,
            long lastArcAt,
            RectF arcOffset,
            RectF arcVelocity,
            RectF lastArcFrame,
            boolean referenceMotion
    ) {
        if (referenceMotion) {
            float left = st.left - original.left;
            float top = st.top - original.top;
            float right = st.right - original.right;
            float bottom = st.bottom - original.bottom;
            long dt = now - lastArcAt;
            if (lastArcAt >= 0L && dt > 0L && dt < 60_000_000L) {
                float rate = 1_000_000_000f / dt;
                arcVelocity.set((left - arcOffset.left) * rate, (top - arcOffset.top) * rate,
                        (right - arcOffset.right) * rate, (bottom - arcOffset.bottom) * rate);
            } else {
                arcVelocity.setEmpty();
            }
            arcOffset.set(left, top, right, bottom);
        }
        lastArcFrame.set(st);
        return now;
    }

    static void applySimpleOvershoot(
            Object anim,
            Method mReverse,
            Field fStart,
            Field fTarget,
            Object[] NONE,
            RectF overshootRect,
            float maxOvershoot,
            Object[] args,
            float p
    ) {
        try {
            if (mReverse == null || !Boolean.TRUE.equals(mReverse.invoke(anim, NONE))) {
                RectF s = (RectF) fStart.get(anim);
                RectF t = (RectF) fTarget.get(anim);
                overshootRect.set((RectF) args[0]);
                float k = Math.min(p, maxOvershoot) - 1f;
                overshootRect.inset(-(t.width() - s.width()) * k / 2f, -(t.height() - s.height()) * k / 2f);
                args[0] = overshootRect;
                args[1] = 1f;
            }
        } catch (Throwable ignored) {
        }
    }

    static boolean isWidgetRunner(Class<?> c, Object listener) {
        if (MotionSymbols.findFieldInHierarchy(c, "$floatingWidget") != null) return true;
        Field flag = MotionSymbols.findFieldInHierarchy(c, "$isWidget");
        try {
            return flag != null && flag.getType() == boolean.class && flag.getBoolean(listener);
        } catch (IllegalAccessException ignored) {
            return false;
        }
    }

    static long arcStart(Object anim, String key, long now) {
        synchronized (anim) {
            Object mark = XposedHelpers.getAdditionalInstanceField(anim, key);
            if (mark instanceof Long value) return value;
            XposedHelpers.setAdditionalInstanceField(anim, key, now);
            return now;
        }
    }
}
