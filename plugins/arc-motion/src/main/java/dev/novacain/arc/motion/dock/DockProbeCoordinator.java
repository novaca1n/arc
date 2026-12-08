package dev.novacain.arc.motion.dock;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.SurfaceControl;
import android.view.View;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.services.TransitionCoordinator;

import dev.novacain.arc.motion.mirror.ArcLiveMirror;
import dev.novacain.arc.motion.pipeline.MotionFramePipeline;
import dev.novacain.arc.motion.prefs.MotionConfig;
import dev.novacain.arc.motion.symbols.MotionSymbols;

/**
 * Coordinates Launcher dock/workspace transition hooks and implements
 * {@link MotionFramePipeline.DockProbeSink}.
 * Respects {@link TransitionCoordinator} so `plugins/sidekey` claims always win cleanly.
 */
public final class DockProbeCoordinator implements MotionFramePipeline.DockProbeSink {
    public static final String OWNER_ID = "dev.novacain.arc.motion";

    private final MotionFramePipeline pipeline;
    private final MotionSymbols symbols;
    private final TransitionCoordinator transitionCoordinator;
    private final ArcLogger logger;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final DockTargetTracker tracker;

    private volatile DockProbeSession current;
    private DockProbeSession pendingOpening;

    private record ClosingContext(DockProbeSession session, SurfaceControl surface) {}

    private final ThreadLocal<DockProbeSession> openingToken = new ThreadLocal<>();
    private final ThreadLocal<Boolean> openingWorkspace = new ThreadLocal<>();
    private final ThreadLocal<ClosingContext> closingContext = new ThreadLocal<>();

    public DockProbeCoordinator(
            MotionFramePipeline pipeline,
            MotionSymbols symbols,
            TransitionCoordinator transitionCoordinator,
            ArcLogger logger
    ) {
        this.pipeline = pipeline;
        this.symbols = symbols;
        this.transitionCoordinator = transitionCoordinator;
        this.logger = logger;
        this.tracker = new DockTargetTracker(symbols);
    }

    /**
     * Returns {@code true} when `arc-motion` must yield {@code getClosingWindowAnimators}
     * to a sibling plugin (e.g. `sidekey` claiming the return target or nulling {@code args[2]}).
     */
    public static boolean shouldYieldToCoordinator(
            TransitionCoordinator coordinator,
            Object iconArg,
            boolean hasActiveContinuingProbe
    ) {
        if (coordinator != null && coordinator.isReturnTargetClaimed() && !coordinator.isClaimedBy(OWNER_ID)) {
            return true;
        }
        return iconArg == null && !hasActiveContinuingProbe;
    }

    DockProbeSession currentSession() { return current; }

    boolean isSessionKnown(DockProbeSession s) { return current == s || pendingOpening == s; }

    boolean unregisterSession(DockProbeSession s) {
        if (pendingOpening == s) { pendingOpening = null; return true; }
        if (current == s) { current = null; return true; }
        return false;
    }

    boolean isEligible() {
        MotionConfig prefs = pipeline.config();
        return ValueAnimator.areAnimatorsEnabled() && prefs.warp && prefs.stretch
                && MotionConfig.VIDEO_REFERENCE.equals(prefs.style);
    }

    public void install(ClassLoader loader) {
        Class<?> manager = symbols.resolveClass(MotionSymbols.NT_QUICKSTEP_TRANSITION_MGR, loader);
        if (manager == null) return;

        hookAppLaunchRunner(manager);
        hookOpeningSpringAnim(manager);
        hookClosingAnimators(manager);
        hookClockFindLauncherView(loader);
        hookSwipeHandlerV2(loader);
        new RecentsSmoothHooks(this, symbols, logger, mainHandler).install(loader);
        if (logger != null) logger.i("arc-motion: dock probe coordinator installed");
    }

    private void hookAppLaunchRunner(Class<?> manager) {
        XposedBridge.hookAllMethods(manager, "createAppLaunchAnimationRunner", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                if (Looper.myLooper() != Looper.getMainLooper() || p.args.length == 0
                        || !(p.args[0] instanceof View icon) || !isEligible()) return;
                try {
                    if (pendingOpening != null) pendingOpening.forceClose();
                    Object item = icon.getTag();
                    Object launcher = XposedHelpers.getObjectField(p.thisObject, "mLauncher");
                    if (item != null && launcher instanceof Activity host) {
                        pendingOpening = DockProbeSession.prepare(
                                DockProbeCoordinator.this, pipeline, symbols, logger,
                                mainHandler, tracker, host, icon, item
                        );
                    }
                } catch (Throwable failure) {
                    if (logger != null) logger.w("arc-motion: prepare opening layer failed", failure);
                }
            }
        });
    }

    private void hookOpeningSpringAnim(Class<?> manager) {
        XposedBridge.hookAllMethods(manager, "getOpeningWindowSpringAnim", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                openingToken.remove();
                openingWorkspace.remove();
                if (Looper.myLooper() != Looper.getMainLooper() || !isEligible()) return;
                try {
                    if (p.args.length < 3 || !(p.args[1] instanceof View icon)
                            || !(p.args[2] instanceof Object[] targets)) return;
                    Object item = icon.getTag();
                    if (DockTargetTracker.isHomeItem(item)) openingWorkspace.set(Boolean.TRUE);
                    Object target = DockTargetTracker.probeTarget(targets, 0, DockTargetTracker.launchPackage(item));
                    SurfaceControl surface = DockTargetTracker.leash(target);
                    if (surface == null || !surface.isValid()) return;
                    DockProbeSession prepared = pendingOpening;
                    if (prepared != null && prepared.sourceView.get() == icon) {
                        pendingOpening = null;
                    } else if (XposedHelpers.getObjectField(p.thisObject, "mLauncher") instanceof Activity host) {
                        prepared = DockProbeSession.prepare(
                                DockProbeCoordinator.this, pipeline, symbols, logger,
                                mainHandler, tracker, host, icon, item
                        );
                    }
                    if (prepared == null) return;
                    if (current != null) current.forceClose();
                    current = prepared;
                    if (surface.isValid() && current.sourcePackage.equals(DockTargetTracker.probeTargetPackage(target))) {
                        current.live = surface;
                        current.liveReady = true;
                        current.taskId = XposedHelpers.getIntField(target, "taskId");
                        if (DockTargetTracker.isClockWidget(item)) {
                            tracker.rememberClockWidget(icon, current.taskId);
                        }
                        openingToken.set(current);
                    }
                } catch (Throwable failure) {
                    if (logger != null) logger.w("arc-motion: arm opening launch failed", failure);
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                DockProbeSession probe = openingToken.get();
                Boolean ws = openingWorkspace.get();
                openingToken.remove();
                openingWorkspace.remove();
                if (!p.hasThrowable() && p.getResult() != null && Boolean.TRUE.equals(ws)) {
                    XposedHelpers.setAdditionalInstanceField(p.getResult(), MotionFramePipeline.TAG_WORKSPACE, true);
                }
                if (probe == null || current != probe) return;
                if (p.hasThrowable() || p.getResult() == null) {
                    probe.forceClose();
                } else {
                    probe.owner = p.getResult();
                    if (probe.focusedWidget) {
                        XposedHelpers.setAdditionalInstanceField(probe.owner, MotionFramePipeline.TAG_FOCUSED_WIDGET, true);
                    }
                    if (probe.referenceMotion) {
                        XposedHelpers.setAdditionalInstanceField(probe.owner, MotionFramePipeline.TAG_REFERENCE_MOTION, true);
                    }
                    probe.prepareOpeningMirror();
                }
            }
        });
    }

    private void hookClosingAnimators(Class<?> manager) {
        XposedBridge.hookAllMethods(manager, "getClosingWindowAnimators", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                closingContext.remove();
                DockProbeSession probe = current;
                Object iconArg = p.args.length > 2 ? p.args[2] : null;
                boolean canContinue = probe != null && probe.canContinue();
                if (shouldYieldToCoordinator(transitionCoordinator, iconArg, canContinue)) {
                    if (probe != null) probe.forceClose();
                    return;
                }
                if (Looper.myLooper() != Looper.getMainLooper() || !isEligible()
                        || !pipeline.config().stretchBottom || p.args.length < 3
                        || !(p.args[1] instanceof Object[] targets)) return;
                try {
                    View icon = iconArg instanceof View view ? view : null;
                    String expected = probe != null ? probe.sourcePackage
                            : DockTargetTracker.launchPackage(icon == null ? null : icon.getTag());
                    Object target = DockTargetTracker.probeTarget(targets, 1, expected);
                    SurfaceControl surface = DockTargetTracker.leash(target);
                    if (surface == null || !surface.isValid()) return;
                    if (probe == null && icon != null
                            && XposedHelpers.getObjectField(p.thisObject, "mLauncher") instanceof Activity host) {
                        probe = prepareClose(host, icon, target);
                    }
                    if (probe == null || (!probe.frameIsEmpty() && !probe.canContinue())
                            || XposedHelpers.getIntField(target, "taskId") != probe.taskId) return;
                    closingContext.set(new ClosingContext(probe, surface));
                } catch (Throwable failure) {
                    if (logger != null) logger.w("arc-motion: identify close target failed", failure);
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                ClosingContext ctx = closingContext.get();
                closingContext.remove();
                if (ctx == null || current != ctx.session() || p.hasThrowable() || p.getResult() == null) return;
                if (ctx.surface().isValid()) {
                    ctx.session().bindClose(p.getResult(), ctx.surface());
                }
            }
        });
    }

    private DockProbeSession prepareClose(Activity host, View icon, Object target) {
        SurfaceControl surface = DockTargetTracker.leash(target);
        if (surface == null || !surface.isValid()) return null;
        Object item = icon.getTag();
        String targetPackage = DockTargetTracker.probeTargetPackage(target);
        if (targetPackage == null || !targetPackage.equals(DockTargetTracker.launchPackage(item))) return null;
        int task = XposedHelpers.getIntField(target, "taskId");
        DockProbeSession probe = DockProbeSession.prepare(
                this, pipeline, symbols, logger, mainHandler, tracker, host, icon, item
        );
        if (probe != null) {
            probe.live = surface;
            probe.taskId = task;
            probe.liveReady = true;
            current = probe;
        }
        return probe;
    }

    private void hookClockFindLauncherView(ClassLoader loader) {
        Class<?> baseManager = symbols.resolveClass(MotionSymbols.QUICKSTEP_TRANSITION_MGR, loader);
        if (baseManager == null) return;
        XposedBridge.hookAllMethods(baseManager, "findLauncherView", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                if (p.hasThrowable() || p.args.length != 1 || Looper.myLooper() != Looper.getMainLooper()
                        || !isEligible() || !pipeline.config().stretchBottom) return;
                if (transitionCoordinator != null && transitionCoordinator.isReturnTargetClaimed()
                        && !transitionCoordinator.isClaimedBy(OWNER_ID)) return;
                View view = tracker.clockWidget();
                if (view == null || !view.isShown() || !view.isAttachedToWindow()) return;
                try {
                    Object arg = p.args[0];
                    Object target = arg instanceof Object[] targets
                            ? DockTargetTracker.probeTarget(targets, 1, DockTargetTracker.CLOCK_APP) : arg;
                    if (target != null
                            && DockTargetTracker.CLOCK_APP.equals(DockTargetTracker.probeTargetPackage(target))
                            && XposedHelpers.getIntField(target, "mode") == 1
                            && XposedHelpers.getIntField(target, "taskId") == tracker.clockTask()
                            && DockTargetTracker.isClockWidget(view.getTag())) {
                        p.setResult(view);
                    }
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private void hookSwipeHandlerV2(ClassLoader loader) {
        Class<?> swipe = symbols.resolveClass(MotionSymbols.NT_SWIPE_HANDLER_V2, loader);
        if (swipe == null) return;
        XposedBridge.hookAllMethods(swipe, "createCustomHomeAnimationFactory", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                if (transitionCoordinator != null && transitionCoordinator.isReturnTargetClaimed()
                        && !transitionCoordinator.isClaimedBy(OWNER_ID)) return;
                if (current != null || Looper.myLooper() != Looper.getMainLooper() || !isEligible()
                        || !pipeline.config().stretchBottom || p.args.length != 5
                        || !(p.args[0] instanceof View icon)) return;
                try {
                    Object target = p.args[2];
                    if (target != null && XposedHelpers.getObjectField(p.thisObject, "mContainer") instanceof Activity host) {
                        prepareClose(host, icon, target);
                    }
                } catch (Throwable failure) {
                    if (logger != null) logger.w("arc-motion: prepare swipe return failed", failure);
                }
            }
        });
        XposedBridge.hookAllMethods(swipe, "createSpringAnimationRunner", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                if (transitionCoordinator != null && transitionCoordinator.isReturnTargetClaimed()
                        && !transitionCoordinator.isClaimedBy(OWNER_ID)) return;
                DockProbeSession probe = current;
                if (Looper.myLooper() != Looper.getMainLooper() || probe == null
                        || (!probe.frameIsEmpty() && !probe.canContinue())
                        || p.args.length != 7 || p.hasThrowable() || p.getResult() == null || probe.taskId < 0) return;
                try {
                    Object targets = XposedHelpers.getObjectField(p.thisObject, "mRecentsAnimationTargets");
                    Object target = targets == null ? null : XposedHelpers.callMethod(targets, "findTask", probe.taskId);
                    SurfaceControl grid = probe.sourcePackage.equals(DockTargetTracker.probeTargetPackage(target))
                            ? DockTargetTracker.leash(target) : null;
                    if (grid != null && grid.isValid()) {
                        probe.bindClose(p.args[6], grid);
                        mainHandler.removeCallbacks(probe.expire);
                        mainHandler.postDelayed(probe.expire, 120L);
                    }
                } catch (Throwable failure) {
                    if (logger != null) logger.w("arc-motion: bind swipe runner failed", failure);
                }
            }
        });
    }

    @Override public boolean isActive() { return current != null; }

    @Override
    public boolean isTestingLiveMirror() {
        DockProbeSession probe = current;
        return probe != null && probe.testLiveMirror;
    }

    @Override
    public boolean ownsProjectionSurface(Object owner, SurfaceControl surface) {
        DockProbeSession probe = current;
        return probe != null && probe.owner == owner && probe.testLiveMirror && probe.sameLive(surface);
    }

    @Override
    public void beforeNativeMatrix(Object owner, SurfaceControl surface, SurfaceControl.Transaction tx) {
        DockProbeSession probe = current;
        if (probe == null || tx == null || surface == null || !probe.testLiveMirror) return;
        ArcLiveMirror outgoing = probe.mirrorController().mirror();
        if (outgoing == null || !outgoing.isShowing() || !symbols.sameSurface(surface, outgoing.source())) return;
        if (owner != null && probe.owner == owner) return;
        try {
            outgoing.park(tx);
        } catch (RuntimeException ignored) {
        }
    }

    @Override
    public float resolveAlpha(Object owner, SurfaceControl surface, float alpha) {
        DockProbeSession probe = current;
        return probe == null ? alpha : probe.resolveAlpha(owner, surface, alpha);
    }

    @Override
    public void onMetrics(Object owner, SurfaceControl surface, Rect crop, Rect source, float radius) {
        DockProbeSession probe = current;
        if (probe != null) probe.onMetrics(owner, surface, crop, source, radius);
    }

    @Override
    public void project(Object owner, SurfaceControl surface, SurfaceControl.Transaction tx,
                        Matrix matrix, float[] values, Rect crop, Rect source, float radius, float scale) {
        DockProbeSession probe = current;
        if (probe != null) probe.project(owner, surface, tx, matrix, values, crop, source, radius, scale);
    }

    @Override
    public void restoreWhenUnwarped(Object owner, SurfaceControl surface, SurfaceControl.Transaction tx) {
        DockProbeSession probe = current;
        if (probe != null) probe.restoreWhenUnwarped(owner, surface, tx);
    }

    @Override
    public boolean closingCrop(Object owner, Rect source, Rect crop) {
        DockProbeSession probe = current;
        return probe != null && probe.closingCrop(owner, source, crop);
    }

    @Override
    public void fitDock(Object owner, RectF frame, RectF start, RectF target, double ms) {
        DockProbeSession probe = current;
        if (probe != null && probe.owner == owner) probe.fitDock(frame, start, target, ms);
    }

    @Override
    public boolean onFrame(Object owner, RectF rect, double elapsedMs, boolean opening, boolean widget,
                           RectF icon, RectF target, boolean terminal) {
        DockProbeSession probe = current;
        return probe != null && probe.onFrame(owner, rect, elapsedMs, opening, widget, icon, target, terminal);
    }

    @Override
    public float returnHandoff(Object owner, RectF window, RectF icon) {
        DockProbeSession probe = current;
        return probe != null ? probe.returnHandoff(owner, window, icon) : DockProbeSession.iconArrival(window, icon, false);
    }

    @Override
    public void fillFloatingShape(Object owner, float fallbackTaper, MotionFramePipeline.FloatingShape outShape) {
        DockProbeSession probe = current;
        if (probe != null) {
            probe.fillFloatingShape(owner, fallbackTaper, outShape);
        } else {
            outShape.taper = fallbackTaper;
            outShape.skew = 0f;
            outShape.bow = 0f;
        }
    }

    @Override
    public void onSpringCancel(Object owner, boolean closing) {
        DockProbeSession probe = current;
        if (probe != null) probe.cancel(owner, closing);
    }
}
