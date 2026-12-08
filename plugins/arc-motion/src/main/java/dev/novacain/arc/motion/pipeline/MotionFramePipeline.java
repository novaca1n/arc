package dev.novacain.arc.motion.pipeline;

import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.SurfaceControl;

import dev.novacain.arc.motion.prefs.MotionConfig;

/**
 * Instance-scoped frame pipeline inside `arc-motion` replacing the legacy static
 * `AnimHooks <-> ArcDockProbe` coupling and global `ThreadLocal` state.
 */
public final class MotionFramePipeline {
    public static final String TAG_FOCUSED_WIDGET = "dev.novacain.arc.motion.focusedWidget";
    public static final String TAG_REFERENCE_MOTION = "dev.novacain.arc.motion.referenceMotion";
    public static final String TAG_WORKSPACE = "dev.novacain.arc.motion.workspace";

    public static final class FloatingShape {
        public float taper;
        public float skew;
        public float bow;

        public void reset() {
            taper = 0f;
            skew = 0f;
            bow = 0f;
        }
    }

    public interface WarpHandler {
        Object anim();
        boolean isVideoFrame();
        boolean isProbeFrame();
        boolean isWarped();
        void clearWarped();
        boolean warpMatrix(Matrix in, boolean keepProjection);
        Matrix matrix();
        float[] matrixValues();
        Rect crop();
        Rect stretchBounds();
        float stretchX();
        float stretchY();
        Rect probeSource();
        float probeScale();
        float radius(float baseRadius);
    }

    public interface DockProbeSink {
        boolean isActive();
        boolean isTestingLiveMirror();
        boolean ownsProjectionSurface(Object owner, SurfaceControl surface);
        void beforeNativeMatrix(Object owner, SurfaceControl surface, SurfaceControl.Transaction tx);
        float resolveAlpha(Object owner, SurfaceControl surface, float alpha);
        void onMetrics(Object owner, SurfaceControl surface, Rect crop, Rect source, float radius);
        void project(Object owner, SurfaceControl surface, SurfaceControl.Transaction tx,
                     Matrix matrix, float[] values, Rect crop, Rect source, float radius, float scale);
        void restoreWhenUnwarped(Object owner, SurfaceControl surface, SurfaceControl.Transaction tx);
        boolean closingCrop(Object owner, Rect source, Rect crop);
        void fitDock(Object owner, RectF frame, RectF start, RectF target, double ms);
        boolean onFrame(Object owner, RectF rect, double elapsedMs, boolean opening, boolean widget,
                        RectF icon, RectF target, boolean terminal);
        float returnHandoff(Object owner, RectF window, RectF icon);
        void fillFloatingShape(Object owner, float fallbackTaper, FloatingShape outShape);
        void onSpringCancel(Object owner, boolean closing);
    }

    private final ThreadLocal<WarpHandler> activeWarp = new ThreadLocal<>();
    private final ThreadLocal<FloatingShape> activeShape = new ThreadLocal<>();
    private final ThreadLocal<Integer> activeDirection = new ThreadLocal<>();

    private volatile MotionConfig config;
    private volatile DockProbeSink dockSink;
    private volatile float gestureVx;
    private volatile float gestureVy;
    private volatile long gestureAtUptimeMs;
    private volatile boolean hasGestureVel;

    public MotionFramePipeline(MotionConfig initialConfig) {
        this.config = initialConfig != null ? initialConfig : new MotionConfig();
    }

    public MotionConfig config() {
        return config;
    }

    public void updateConfig(MotionConfig updated) {
        if (updated != null) {
            this.config = updated;
        }
    }

    public void attachDockSink(DockProbeSink sink) {
        this.dockSink = sink;
    }

    public DockProbeSink dockSink() {
        return dockSink;
    }

    public void enterWarp(WarpHandler handler) {
        activeWarp.set(handler);
    }

    public void exitWarp() {
        activeWarp.remove();
    }

    public WarpHandler currentWarp() {
        return activeWarp.get();
    }

    public void enterFloatingShape(FloatingShape shape) {
        activeShape.set(shape);
    }

    public void exitFloatingShape() {
        activeShape.remove();
    }

    public FloatingShape currentFloatingShape() {
        return activeShape.get();
    }

    public void enterDirection(int direction) {
        activeDirection.set(direction);
    }

    public void exitDirection() {
        activeDirection.remove();
    }

    public Integer currentDirection() {
        return activeDirection.get();
    }

    public void recordGestureVelocity(float vx, float vy, long uptimeMs) {
        gestureVx = vx;
        gestureVy = vy;
        gestureAtUptimeMs = uptimeMs;
        hasGestureVel = true;
    }

    public boolean consumeGestureVelocity(long nowUptimeMs, float[] outXY) {
        if (!hasGestureVel) return false;
        hasGestureVel = false;
        if (nowUptimeMs - gestureAtUptimeMs < 400L) {
            outXY[0] = gestureVx;
            outXY[1] = gestureVy;
            return true;
        }
        return false;
    }
}
