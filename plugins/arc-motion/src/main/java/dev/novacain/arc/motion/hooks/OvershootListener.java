package dev.novacain.arc.motion.hooks;

import android.graphics.Matrix;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;

import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Locale;

import dev.novacain.arc.motion.logic.ArcReferenceMotion;
import dev.novacain.arc.motion.logic.FrameDeduplicator;
import dev.novacain.arc.motion.logic.OvershootMath;
import dev.novacain.arc.motion.logic.VideoMotion;
import dev.novacain.arc.motion.pipeline.MotionFramePipeline;
import dev.novacain.arc.motion.prefs.MotionConfig;
import dev.novacain.arc.motion.symbols.MotionSymbols;

/**
 * Dynamic proxy wrapper for {@code RectFSpringAnim$OnUpdateListener}.
 * Enforces nanosecond frame timing, 3-per-frame deduplication, zero hot-path allocations/reflection,
 * animation-scoped swipe velocity, and open-to-close settle pull.
 */
final class OvershootListener implements InvocationHandler, MotionFramePipeline.WarpHandler {
    private static final Object[] NONE = {};
    private static final float MAX_OVERSHOOT = 1.25f;
    private static final String ARC_START_TIME = "ntArcStartNanos";

    private final Object anim;
    private final Object target;
    private final MotionFramePipeline pipeline;
    private final MotionSymbols symbols;
    private final ArcLogger logger;

    private final Field fDir;
    private final Field fStart;
    private final Field fTarget;
    private final Field fCur;
    private final Field fOrig;
    private final Field fGestureCur;
    private final Field fGestureCrop;
    private final Method mReverse;
    private final boolean fromWidget;

    private final FrameDeduplicator deduplicator = new FrameDeduplicator();
    private final OvershootMath.JellyState jellyState = new OvershootMath.JellyState();
    private final Matrix matrix = new Matrix();
    private final Rect crop = new Rect();
    private final Rect stretchBounds = new Rect();
    private final float[] v = new float[9];
    private final float[] edgeDeltas = new float[4];
    private final float[] gestureTmp = new float[2];
    private final float[] videoTmp = new float[4];
    private final MotionFramePipeline.FloatingShape floatingShape = new MotionFramePipeline.FloatingShape();
    private final RectF outRect = new RectF();
    private final RectF overshootRect = new RectF();
    private final RectF lastArcFrame = new RectF();
    private final RectF reverseOffset = new RectF();
    private final RectF reverseVelocity = new RectF();
    private final RectF arcOffset = new RectF();
    private final RectF arcVelocity = new RectF();
    private final RectF reverseFrame = new RectF();

    private int dir = -1;
    private long t0 = -1L;
    private float momX;
    private float momY;
    private OvershootMath.EdgeSpring[] edges;
    private boolean warped;
    private boolean videoFrame;
    private boolean videoDiagnostics;
    private boolean reportedVideoFrame;
    private float bend;
    private float axisX;
    private float axisY;
    private float stretchX;
    private float stretchY;
    private float glideLimit;
    private boolean widgetOpen;
    private boolean focusedWidget;
    private boolean referenceMotion;
    private float workspaceSourceY = Float.NaN;
    private float workspaceTaper;
    private float reverseTaper;
    private RectF returnIcon;
    private RectF arcScreen;
    private boolean reversing;
    private boolean probeFrame;
    private Rect probeSource;
    private float probeScale;
    private long reverseAt = -1L;
    private float reverseBend;
    private long lastArcAt = -1L;
    private float widgetHandoff;
    private float warpRadius = 1f;

    private OvershootListener(
            Object anim,
            Object target,
            MotionFramePipeline pipeline,
            MotionSymbols symbols,
            ArcLogger logger
    ) {
        this.anim = anim;
        this.target = target;
        this.pipeline = pipeline;
        this.symbols = symbols;
        this.logger = logger;
        Class<?> animClass = anim.getClass();
        this.fDir = MotionSymbols.findFieldInHierarchy(animClass, "mAnimDirection");
        this.fStart = MotionSymbols.findFieldInHierarchy(animClass, "mStartRect");
        this.fTarget = MotionSymbols.findFieldInHierarchy(animClass, "mTargetRect");
        this.mReverse = MotionSymbols.findZeroArgMethod(animClass, "isReverse");

        Class<?> targetClass = target.getClass();
        Field cur = MotionSymbols.findFieldInHierarchy(targetClass, "mCurrentRectF", "currentAnimTargetRectF");
        Field orig = MotionSymbols.findFieldInHierarchy(targetClass, "mWindowOriginalBounds", "windowOriginalBounds");
        this.fCur = (cur != null && orig != null) ? cur : null;
        this.fOrig = this.fCur != null ? orig : null;

        Field gestureCur = MotionSymbols.findFieldInHierarchy(targetClass, "mWindowCurrentRect");
        Field gestureCrop = MotionSymbols.findFieldInHierarchy(targetClass, "mOriginalCropRect");
        this.fGestureCur = (gestureCur != null && gestureCur.getType() == RectF.class
                && gestureCrop != null && gestureCrop.getType() == Rect.class) ? gestureCur : null;
        this.fGestureCrop = this.fGestureCur != null ? gestureCrop : null;
        this.fromWidget = OvershootVideoHelper.isWidgetRunner(targetClass, target);
    }

    static Object wrap(
            Object anim,
            Object listener,
            Class<?> listenerInterface,
            MotionFramePipeline pipeline,
            MotionSymbols symbols,
            ArcLogger logger
    ) {
        return Proxy.newProxyInstance(
                listenerInterface.getClassLoader(),
                new Class<?>[]{listenerInterface},
                new OvershootListener(anim, listener, pipeline, symbols, logger)
        );
    }

    @Override public Object anim() { return anim; }
    @Override public boolean isVideoFrame() { return videoFrame; }
    @Override public boolean isProbeFrame() { return probeFrame; }
    @Override public boolean isWarped() { return warped; }
    @Override public void clearWarped() { warped = false; }
    @Override public Matrix matrix() { return matrix; }
    @Override public float[] matrixValues() { return v; }
    @Override public Rect crop() { return crop; }
    @Override public Rect stretchBounds() { return stretchBounds; }
    @Override public float stretchX() { return stretchX; }
    @Override public float stretchY() { return stretchY; }
    @Override public Rect probeSource() { return probeSource; }
    @Override public float probeScale() { return probeScale; }
    @Override public float radius(float baseRadius) { return baseRadius * warpRadius; }

    @Override
    public boolean warpMatrix(Matrix in, boolean keepProjection) {
        try {
            in.getValues(v);
            if (!keepProjection && v[Matrix.MSCALE_X] == 1f && v[Matrix.MSCALE_Y] == 1f) return false;
            boolean gesture = videoFrame && fCur == null;
            Field curField = gesture ? fGestureCur : fCur;
            Field origField = gesture ? fGestureCrop : fOrig;
            if (curField == null || origField == null) return false;
            RectF cur = (RectF) curField.get(target);
            Rect orig = (Rect) origField.get(target);
            if (cur == null || orig == null) return false;
            int w = orig.width();
            int h = orig.height();
            if (w <= 0 || h <= 0 || cur.width() <= 0 || cur.height() <= 0) return false;
            float a = cur.width() / w;
            float b = cur.height() / h;
            if (videoFrame) return videoMatrix(cur, orig, a, b);

            double je = Math.max(jellyState.effective(), Math.log(b / a));
            float sx = (float) Math.max(a, b * Math.exp(-je));
            float sy = (float) (sx * Math.exp(je));
            float cw = cur.width() / sx;
            float ch = Math.min(h, cur.height() / sy);
            float cx = (w - cw) / 2f;
            matrix.setScale(sx, sy);
            matrix.postTranslate(cur.left - cx * sx, cur.top);
            crop.set(Math.round(cx), 0, Math.round(cx + cw), Math.round(ch));
            float u = Math.min(1f, h >= w ? a : b);
            warpRadius = (float) (u / Math.sqrt(sx * sy));
            warped = true;
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean videoMatrix(RectF cur, Rect original, float sx, float sy) {
        boolean applied = OvershootVideoHelper.computeVideoMatrix(
                anim, cur, original, sx, sy, dir == 1, probeFrame, widgetOpen,
                bend, workspaceTaper, axisX, axisY, pipeline.dockSink(),
                matrix, v, crop, stretchBounds, videoTmp
        );
        if (!applied) return false;
        probeSource = original;
        stretchX = videoTmp[0];
        stretchY = videoTmp[1];
        probeScale = videoTmp[2];
        warpRadius = videoTmp[3];
        if (videoDiagnostics && !reportedVideoFrame && bend > 0.5f && logger != null) {
            reportedVideoFrame = true;
            logger.d("arc-motion: video warp " + (dir == 1 ? "open" : "close"));
        }
        warped = true;
        return true;
    }

    private RectF stretched(RectF original, float p, MotionConfig pr, long now) {
        reversing = false;
        if (!pr.stretch || fStart == null || fTarget == null) return null;
        try {
            if (dir < 0) dir = fDir != null ? fDir.getInt(anim) : 1;
            boolean open = dir == 1;
            boolean video = MotionConfig.VIDEO_REFERENCE.equals(pr.style);
            if (!open && !pr.stretchBottom) return null;
            RectF s = (RectF) fStart.get(anim);
            RectF t = (RectF) fTarget.get(anim);
            if (mReverse != null && Boolean.TRUE.equals(mReverse.invoke(anim, NONE))) {
                return handleReverse(original, pr, now, video);
            }
            if (t0 < 0L) {
                initTransition(s, t, open, video, pr, now);
            }
            if (p >= 0.999f && now - t0 > 2_000_000_000L) return null;
            double sec = (now - t0) / 1e9;
            double pull = OvershootMath.computePull(p, video);
            float l, tp, r, b;
            if (video) {
                double ms = sec * 1000.0 * (referenceMotion ? pr.arcSpeed : 1f);
                workspaceTaper = 0f;
                if (!referenceMotion && p < 1f && Float.isFinite(workspaceSourceY)) {
                    workspaceTaper = open ? (widgetOpen ? VideoMotion.widgetTaper(ms, workspaceSourceY)
                            : VideoMotion.workspaceTaper(ms, workspaceSourceY))
                            : VideoMotion.closingTaper(ms, 0f, workspaceSourceY >= 0.88f, workspaceSourceY);
                }
                if (referenceMotion) {
                    l = r = OvershootMath.settle(ArcReferenceMotion.width(ms, open, focusedWidget, pr.arcBounce), pull);
                    tp = OvershootMath.settle(ArcReferenceMotion.vertical(ms, open, focusedWidget, true, pr.arcStrength, pr.arcBounce), pull);
                    b = OvershootMath.settle(ArcReferenceMotion.vertical(ms, open, focusedWidget, false, pr.arcStrength, pr.arcBounce), pull);
                    if (widgetOpen) widgetHandoff = 1f;
                } else if (widgetOpen) {
                    l = OvershootMath.settle(VideoMotion.sideProgress(ms, true, true, axisX, false), pull);
                    r = OvershootMath.settle(VideoMotion.sideProgress(ms, true, true, axisX, true), pull);
                    tp = OvershootMath.settle(VideoMotion.widgetProgress(ms, VideoMotion.Edge.TOP), pull);
                    b = OvershootMath.settle(VideoMotion.widgetProgress(ms, VideoMotion.Edge.BOTTOM), pull);
                    widgetHandoff = OvershootMath.settle(VideoMotion.widgetHandoff(ms), pull);
                } else {
                    l = OvershootMath.settle(VideoMotion.sideProgress(ms, open, false, axisX, false), pull);
                    r = OvershootMath.settle(VideoMotion.sideProgress(ms, open, false, axisX, true), pull);
                    tp = OvershootMath.settle(VideoMotion.progress(ms, open, VideoMotion.Edge.TOP), pull);
                    b = OvershootMath.settle(VideoMotion.progress(ms, open, VideoMotion.Edge.BOTTOM), pull);
                }
                bend = VideoMotion.strain(tp, (l + r) * 0.5f, b) * (widgetOpen ? 0.66f : 1f);
            } else {
                if (edges == null) return null;
                l = OvershootMath.settle(edges[0].at(sec), pull);
                tp = OvershootMath.settle(edges[1].at(sec), pull);
                r = OvershootMath.settle(edges[2].at(sec), pull);
                b = OvershootMath.settle(edges[3].at(sec), pull);
            }
            float ox = OvershootMath.computeMomentum(momX, sec, pull, video, referenceMotion, glideLimit);
            float oy = OvershootMath.computeMomentum(momY, sec, pull, video, referenceMotion, glideLimit);
            outRect.set(
                    s.left + (t.left - s.left) * l + ox,
                    s.top + (t.top - s.top) * tp + oy,
                    s.right + (t.right - s.right) * r + ox,
                    s.bottom + (t.bottom - s.bottom) * b + oy
            );
            if (video) {
                finalizeVideoOutRect(s, t, p, sec);
            }
            RectF full = open ? t : s;
            if (!video && full.width() > 0 && full.height() > 0 && outRect.width() > 0 && outRect.height() > 0) {
                double eps = Math.log((outRect.height() / full.height()) / (outRect.width() / full.width()));
                jellyState.updateEffective(eps, now, pull);
            }
            if (pr.debug && logger != null) {
                logger.d(String.format(Locale.ROOT, "%s %.2f p %.4f l %.4f t %.4f r %.4f b %.4f",
                        open ? "open" : "close", sec * 1000.0, p, l, tp, r, b));
            }
            return outRect;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private RectF handleReverse(RectF original, MotionConfig pr, long now, boolean video) {
        if (!video || original == null) return null;
        if (reverseAt < 0L) {
            reverseAt = now;
            reverseBend = bend;
            reverseTaper = workspaceTaper;
            reverseVelocity.set(arcVelocity);
            videoDiagnostics = pr.debug;
            if (lastArcAt >= 0L && now - lastArcAt <= 96_000_000L && !lastArcFrame.isEmpty()) {
                reverseOffset.set(lastArcFrame.left - original.left, lastArcFrame.top - original.top,
                        lastArcFrame.right - original.right, lastArcFrame.bottom - original.bottom);
            }
        }
        double elapsed = (now - reverseAt) / 1_000_000.0;
        workspaceTaper = Float.isFinite(workspaceSourceY)
                ? VideoMotion.closingTaper(elapsed, reverseTaper, workspaceSourceY >= 0.88f, workspaceSourceY)
                : 0f;
        double phase = Math.max(0.0, Math.min(1.0, elapsed / 185.0));
        bend = Math.min(1f, (float) (reverseBend * (1.0 - phase) * (1.0 - phase)) + 0.50f * VideoMotion.bend((float) phase));
        reversing = true;
        return OvershootVideoHelper.computeReverseFrame(
                original, elapsed, referenceMotion, reverseOffset, reverseVelocity, reverseFrame);
    }

    private void initTransition(RectF s, RectF t, boolean open, boolean video, MotionConfig pr, long now) {
        t0 = video ? OvershootVideoHelper.arcStart(anim, ARC_START_TIME, now) : now;
        edgeDeltas[0] = Math.abs(t.left - s.left);
        edgeDeltas[1] = Math.abs(t.top - s.top);
        edgeDeltas[2] = Math.abs(t.right - s.right);
        edgeDeltas[3] = Math.abs(t.bottom - s.bottom);
        float max = Math.max(Math.max(edgeDeltas[0], edgeDeltas[1]), Math.max(edgeDeltas[2], edgeDeltas[3]));
        float base = open ? pr.openStiffness : pr.closeStiffness;
        float damp = Math.min(1f, open ? pr.openDamping : pr.closeDamping);

        Object vo = XposedHelpers.getAdditionalInstanceField(anim, "ntVel");
        float vx = 0f;
        float vy = 0f;
        if (vo instanceof PointF pt) {
            vx = pt.x * 1000f;
            vy = pt.y * 1000f;
        }
        if (!open && vx == 0f && vy == 0f) {
            Object g = XposedHelpers.getAdditionalInstanceField(anim, "ntGest");
            if (!(g instanceof PointF)) {
                PointF attached = new PointF();
                if (pipeline.consumeGestureVelocity(SystemClock.uptimeMillis(), gestureTmp)) {
                    attached.set(gestureTmp[0], gestureTmp[1]);
                }
                XposedHelpers.setAdditionalInstanceField(anim, "ntGest", attached);
                g = attached;
            }
            PointF gp = (PointF) g;
            vx = gp.x * 1000f;
            vy = gp.y * 1000f;
        }
        boolean flung = Math.abs(vx) + Math.abs(vy) > 50f;
        momX = flung ? Math.max(-12000f, Math.min(12000f, vx)) : 0f;
        momY = flung ? Math.max(-12000f, Math.min(12000f, vy)) : 0f;

        RectF icon = open ? s : t;
        RectF screen = open ? t : s;
        if (video) {
            returnIcon = icon;
            arcScreen = screen;
            axisX = VideoMotion.direction(icon.centerX() - screen.centerX(), screen.width());
            axisY = VideoMotion.direction(icon.centerY() - screen.centerY(), screen.height());
            glideLimit = 0.16f * Math.min(screen.width(), screen.height());
            focusedWidget = Boolean.TRUE.equals(XposedHelpers.getAdditionalInstanceField(anim, MotionFramePipeline.TAG_FOCUSED_WIDGET));
            widgetOpen = open && (fromWidget || focusedWidget);
            referenceMotion = Boolean.TRUE.equals(XposedHelpers.getAdditionalInstanceField(anim, MotionFramePipeline.TAG_REFERENCE_MOTION));
            if (screen.height() > 0f && (fromWidget || (!open && icon.width() < screen.width() * 0.75f)
                    || Boolean.TRUE.equals(XposedHelpers.getAdditionalInstanceField(anim, MotionFramePipeline.TAG_WORKSPACE)))) {
                workspaceSourceY = (icon.centerY() - screen.top) / screen.height();
            }
            videoDiagnostics = pr.debug;
        }
        double f = Math.max(-1.0, Math.min(1.0, (icon.centerY() - screen.centerY()) / (0.3 * Math.max(1f, screen.height()))));
        edges = video ? null : new OvershootMath.EdgeSpring[4];
        for (int i = 0; edges != null && i < 4; i++) {
            double k = OvershootMath.computeEdgeStiffness(i, base, edgeDeltas, max, f, open, pr.stretchBottom);
            double kl = k * OvershootMath.LAUNCH;
            edges[i] = new OvershootMath.EdgeSpring(kl, damp, flung ? 0.0 : OvershootMath.EdgeSpring.KICK * Math.sqrt(kl));
        }
    }

    private void finalizeVideoOutRect(RectF s, RectF t, float p, double sec) {
        MotionFramePipeline.DockProbeSink sink = pipeline.dockSink();
        if (referenceMotion) {
            if (p < 1f && returnIcon != null && arcScreen != null && outRect.width() > 0f) {
                workspaceTaper = ArcReferenceMotion.taper(outRect.width(), returnIcon.width(), arcScreen.width(), pipeline.config().arcStrength);
                bend *= focusedWidget ? 0.35f : 0.62f;
            }
        } else if (sink != null && dir == 1 && !widgetOpen && p < 1f) {
            sink.fitDock(anim, outRect, s, t, sec * 1000.0);
        }
        float widthFloor = 0.60f * Math.min(s.width(), t.width());
        float heightFloor = 0.60f * Math.min(s.height(), t.height());
        outRect.inset(Math.min(0f, (outRect.width() - widthFloor) * 0.5f),
                Math.min(0f, (outRect.height() - heightFloor) * 0.5f));
        if (focusedWidget && dir == 1 && p < 1f) {
            widgetHandoff = VideoMotion.widgetGeometryHandoff(
                    (outRect.width() - s.width()) / Math.max(1f, t.width() - s.width()),
                    (outRect.height() - s.height()) / Math.max(1f, t.height() - s.height())
            );
        }
    }

    private Object call(Method m, Object[] args) throws Throwable {
        try {
            return m.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw e.getCause() != null ? e.getCause() : e;
        }
    }

    @Override
    public Object invoke(Object proxy, Method m, Object[] args) throws Throwable {
        if (args != null && args.length == 2 && args[1] instanceof Float && "onUpdate".equals(m.getName())) {
            float p = (Float) args[1];
            MotionConfig pr = pipeline.config();
            if (pr.overridesLauncher()) {
                long now = symbols.frameNanos();
                boolean video = MotionConfig.VIDEO_REFERENCE.equals(pr.style);
                if (deduplicator.shouldSkip(now, p, video)) return null;
                RectF original = (RectF) args[0];
                RectF st = stretched(original, p, pr, now);
                if (st != null) {
                    deduplicator.markSent(now, p);
                    MotionFramePipeline.DockProbeSink sink = pipeline.dockSink();
                    probeFrame = video && pr.warp && (fCur != null || fGestureCur != null) && sink != null
                            && sink.onFrame(anim, st, (now - t0) / 1_000_000.0 * (referenceMotion ? pr.arcSpeed : 1f),
                            (dir == 1) != reversing, widgetOpen, returnIcon, arcScreen, p >= 1f && !reversing);
                    if (video && !reversing) {
                        lastArcAt = OvershootVideoHelper.updateArcVelocity(
                                st, original, now, lastArcAt, arcOffset, arcVelocity, lastArcFrame, referenceMotion);
                        reverseAt = -1L;
                        reverseOffset.setEmpty();
                    }
                    args[0] = st;
                    if (widgetOpen && video && !reversing) args[1] = widgetHandoff;
                    else if (video && dir != 1 && !reversing && Float.isFinite(workspaceSourceY) && p < 1f && sink != null) {
                        args[1] = sink.returnHandoff(anim, st, returnIcon);
                    } else if (p > 1f) {
                        args[1] = 1f;
                    }
                    if (pr.warp && (fCur != null || (video && fGestureCur != null))) {
                        warped = false;
                        videoFrame = video;
                        pipeline.enterWarp(this);
                        try {
                            return callWithPerspective(m, args, video);
                        } finally {
                            pipeline.exitWarp();
                        }
                    }
                    return callWithPerspective(m, args, video && pr.warp);
                } else if (p > 1f) {
                    OvershootVideoHelper.applySimpleOvershoot(
                            anim, mReverse, fStart, fTarget, NONE, overshootRect, MAX_OVERSHOOT, args, p);
                }
            }
        }
        return call(m, args);
    }

    private Object callWithPerspective(Method method, Object[] args, boolean enabled) throws Throwable {
        if (!enabled) return call(method, args);
        MotionFramePipeline.DockProbeSink sink = pipeline.dockSink();
        if (sink != null) {
            sink.fillFloatingShape(anim, workspaceTaper, floatingShape);
        } else {
            floatingShape.reset();
            floatingShape.taper = workspaceTaper;
        }
        pipeline.enterFloatingShape(floatingShape);
        try {
            return call(method, args);
        } finally {
            pipeline.exitFloatingShape();
        }
    }
}
