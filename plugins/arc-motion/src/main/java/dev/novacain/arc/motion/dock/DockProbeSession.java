package dev.novacain.arc.motion.dock;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.SurfaceControl;
import android.view.View;
import android.view.WindowManager;

import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;

import dev.novacain.arc.motion.logic.ArcReferenceMotion;
import dev.novacain.arc.motion.logic.OvershootMath;
import dev.novacain.arc.motion.logic.VideoMotion;
import dev.novacain.arc.motion.mirror.ArcLiveMirror;
import dev.novacain.arc.motion.pipeline.MotionFramePipeline;
import dev.novacain.arc.motion.symbols.MotionSymbols;

/**
 * Single open/close dock-or-workspace projection session owning the trusted overlay window
 * and watchdog expiration, delegating mirror management to {@link DockProbeMirrorController}.
 */
final class DockProbeSession {
    record RecentsFrame(
            int taskId,
            String sourcePackage,
            long time,
            float[] matrix,
            Rect crop,
            float radius,
            float scale,
            ArcLiveMirror projection
    ) {}

    private final DockProbeCoordinator coordinator;
    private final MotionFramePipeline pipeline;
    private final MotionSymbols symbols;
    private final ArcLogger logger;
    private final Handler mainHandler;
    private final WindowManager windows;
    final DockProbeOverlayView layer;
    private final DockProbeMirrorController mirrorController;
    final RectF frame = new RectF();
    private final StringBuilder trace = new StringBuilder();
    final Runnable expire = this::forceClose;

    final boolean dock;
    final boolean testLiveMirror;
    private final boolean verbose;
    final java.lang.ref.WeakReference<View> sourceView;
    final String sourcePackage;
    private final float sourceY;
    private final float axisX;
    final boolean focusedWidget;
    final boolean referenceMotion;

    volatile Object owner;
    volatile SurfaceControl live;
    volatile int taskId = -1;
    boolean liveReady;
    boolean ending;
    boolean handoff;
    private boolean explicitAbort;
    private volatile boolean restorePending;
    private volatile boolean hideQueued;
    private volatile float requestedAlpha = Float.NaN;
    final RectF appliedCrop = new RectF(0f, 0f, 1f, 1f);
    private float radius;
    private int submitted;
    private int committed;
    private boolean replacementCommitted;
    private boolean keepFallback;
    float taper;
    float sideBend;
    float edgeSkew;
    float returnOpacity = 1f;
    boolean iconHandoff;
    private SurfaceControl previousLive;
    private float previousAlpha;
    volatile boolean closeBound;
    private boolean freshClose;
    boolean awaitingClose;
    private double closeAt = -1;
    private float closeTaper;
    private float closeSideBend;
    private float closeSkew;
    double reopenAt = -1;
    private float reopenTaper;
    private float reopenSideBend;
    private float reopenSkew;
    private float closeCropWeight;
    private final RectF closeOffset = new RectF();
    private final float[] shapeTmp = new float[7];
    private int frames;

    DockProbeSession(
            DockProbeCoordinator coordinator, MotionFramePipeline pipeline, MotionSymbols symbols,
            ArcLogger logger, Handler mainHandler, Activity host, View icon,
            boolean dock, float sourceY, float axisX, String sourcePackage,
            boolean focusedWidget, boolean referenceMotion
    ) {
        this.coordinator = coordinator;
        this.pipeline = pipeline;
        this.symbols = symbols;
        this.logger = logger;
        this.mainHandler = mainHandler;
        this.dock = dock;
        this.sourceView = new java.lang.ref.WeakReference<>(icon);
        this.sourceY = sourceY;
        this.axisX = axisX;
        this.sourcePackage = sourcePackage;
        this.focusedWidget = focusedWidget;
        this.referenceMotion = referenceMotion;
        this.testLiveMirror = pipeline.config().workspaceMirror;
        this.verbose = pipeline.config().debug;
        this.mirrorController = new DockProbeMirrorController(this, pipeline, symbols, logger);
        DockProbeOverlayView[] outLayer = new DockProbeOverlayView[1];
        this.windows = DockProbeOverlayView.attachOverlayWindow(host, this, symbols, testLiveMirror, outLayer);
        this.layer = outLayer[0];
        mainHandler.postDelayed(expire, 1250L);
    }

    static DockProbeSession prepare(
            DockProbeCoordinator coordinator,
            MotionFramePipeline pipeline,
            MotionSymbols symbols,
            ArcLogger logger,
            Handler mainHandler,
            DockTargetTracker tracker,
            Activity host,
            View icon,
            Object item
    ) {
        if (host == null || icon == null || item == null) return null;
        if (host.getResources().getConfiguration().orientation != Configuration.ORIENTATION_PORTRAIT) return null;
        if (!pipeline.config().workspaceMirror) return null;
        String pkg = DockTargetTracker.launchPackage(item);
        if (pkg == null) return null;
        boolean dock = Boolean.TRUE.equals(XposedHelpers.callMethod(item, "isInHotseat"));
        if (!dock && !DockTargetTracker.isWorkspace(item)) return null;
        int[] xy = new int[2];
        icon.getLocationOnScreen(xy);
        Rect bounds = host.getWindowManager().getMaximumWindowMetrics().getBounds();
        float sourceY = (xy[1] + icon.getHeight() * 0.5f - bounds.top) / Math.max(1, bounds.height());
        float axisX = VideoMotion.direction(xy[0] + icon.getWidth() * 0.5f - bounds.exactCenterX(), bounds.width());
        String rawPkg = DockTargetTracker.sourcePackage(item);
        boolean focusedWidget = DockTargetTracker.isClockWidget(item)
                || ("com.nothing.weather".equals(rawPkg)
                && XposedHelpers.getIntField(item, "spanX") == 2
                && XposedHelpers.getIntField(item, "spanY") == 2);
        boolean widget = tracker.isWidgetView(icon, host.getClassLoader());
        return new DockProbeSession(
                coordinator, pipeline, symbols, logger, mainHandler, host, icon,
                dock, sourceY, axisX, pkg, focusedWidget, focusedWidget || !widget
        );
    }

    DockProbeMirrorController mirrorController() { return mirrorController; }
    boolean testLiveMirror() { return testLiveMirror; }
    boolean restorePending() { return restorePending; }
    void setRestorePending(boolean value) { restorePending = value; }
    boolean frameIsEmpty() { return frame.isEmpty(); }
    boolean keepFallback() { return keepFallback; }
    void markKeepFallback() { keepFallback = true; }
    boolean hideQueued() { return hideQueued; }
    void clearHideQueued() { hideQueued = false; }
    float requestedAlpha() { return requestedAlpha; }
    boolean hasPreviousLive() { return previousLive != null; }
    boolean freshClose() { return freshClose; }
    void markEnding() { ending = true; }
    void incrementSubmitted() { submitted++; }
    void markReplacementCommitted() { committed++; replacementCommitted = true; }
    boolean isCurrentSession() { return coordinator.currentSession() == this; }
    boolean isBridgingOpening() { return handoff && !closeBound && liveReady && !explicitAbort; }
    boolean shouldFinishFrame() { return ending || (handoff && liveReady && requestedAlpha >= 0.98f && replacementCommitted); }
    void postMain(Runnable task) { mainHandler.post(task); }
    void postForceCloseIfCurrent() { if (isCurrentSession()) mainHandler.post(this::forceClose); }
    void drawGrid(ArcGridTexture texture, Canvas canvas) { texture.draw(canvas, frame, taper, radius, appliedCrop, returnOpacity, edgeSkew, sideBend); }
    boolean transactionOnDrawRequestedAlpha() { return transactionOnDraw(requestedAlpha); }
    boolean queueHideTransaction() { hideQueued = transactionOnDraw(0f); return hideQueued; }

    void fitDock(RectF out, RectF start, RectF target, double ms) {
        if (!dock || ending || awaitingClose || closeBound || target.isEmpty()) return;
        DockProbeShapeHelper.fitDock(out, start, target, ms);
    }

    boolean onFrame(Object callOwner, RectF rect, double elapsedMs, boolean opening, boolean widget,
                    RectF icon, RectF target, boolean terminal) {
        if (live == null || owner != callOwner) return false;
        if (Looper.myLooper() != Looper.getMainLooper()) {
            if (!opening) {
                RectF snapshot = new RectF(rect);
                RectF destination = icon == null ? null : new RectF(icon);
                RectF full = target == null ? null : new RectF(target);
                mainHandler.post(() -> {
                    if (isCurrentSession()) onFrame(callOwner, snapshot, elapsedMs, false, widget, destination, full, terminal);
                });
            }
            return hideQueued && !restorePending;
        }
        if (opening && closeBound && testLiveMirror) {
            reopenAt = elapsedMs;
            ArcLiveMirror m = mirrorController.mirror();
            reopenTaper = m != null && m.isShowing() ? m.shownTaper() : taper;
            reopenSideBend = m != null && m.isShowing() ? m.shownSideBend() : sideBend;
            reopenSkew = m != null && m.isShowing() ? m.shownSkew() : edgeSkew;
            closeBound = ending = handoff = awaitingClose = false;
            iconHandoff = false;
            returnOpacity = 1f;
        }
        if (ending) return false;
        if (!opening && !closeBound) {
            if (!canContinue()) {
                end(true);
                return false;
            }
            bindClose(callOwner);
        }
        if (awaitingClose || (opening && closeBound)) return false;
        if (closeBound) {
            if (!stepClosingFrame(rect, elapsedMs, icon, target, terminal)) return false;
        } else {
            stepOpeningFrame(rect, elapsedMs, widget, icon, target);
        }
        if (terminal && referenceMotion) {
            taper = sideBend = edgeSkew = 0f;
            handoff = true;
        }
        frame.set(rect);
        if (!testLiveMirror) layer.invalidate();
        mainHandler.removeCallbacks(expire);
        mainHandler.postDelayed(expire, handoff ? 250L : 120L);
        if (frames++ < 16 && verbose) {
            trace.append('\n').append(elapsedMs).append("ms taper=").append(taper)
                    .append(" hidden=").append(hideQueued).append(' ').append(rect.toShortString());
        }
        return (hideQueued && !restorePending) || waitsForCup()
                || (testLiveMirror && mirrorController.isMirrorReadyAndShowingOrProjecting(hasProjection()));
    }

    private boolean stepClosingFrame(RectF rect, double elapsedMs, RectF icon, RectF target, boolean terminal) {
        if (closeAt < 0) {
            closeAt = elapsedMs;
            if (!frame.isEmpty()) {
                closeOffset.set(frame.left - rect.left, frame.top - rect.top,
                        frame.right - rect.right, frame.bottom - rect.bottom);
            }
        }
        boolean keepGoing = DockProbeShapeHelper.stepClosingFrame(
                rect, closeOffset, icon, target, elapsedMs, closeAt,
                referenceMotion, freshClose, focusedWidget, dock, testLiveMirror, terminal,
                sourceY, axisX, pipeline.config().arcStrength, closeTaper, closeSideBend, closeSkew,
                returnOpacity, shapeTmp);
        taper = shapeTmp[0];
        sideBend = shapeTmp[1];
        edgeSkew = shapeTmp[2];
        closeCropWeight = shapeTmp[3];
        iconHandoff = shapeTmp[4] > 0.5f;
        returnOpacity = shapeTmp[5];
        if (shapeTmp[6] > 0.5f) handoff = true;
        if (!keepGoing) {
            end(true);
            return false;
        }
        return true;
    }

    private void stepOpeningFrame(RectF rect, double elapsedMs, boolean widget, RectF icon, RectF target) {
        double openMs = reopenAt >= 0 ? elapsedMs - reopenAt : elapsedMs;
        if (referenceMotion) {
            DockProbeShapeHelper.referenceShape(rect, icon, target, openMs, reopenAt >= 0, pipeline.config().arcStrength,
                    reopenTaper, reopenSideBend, reopenSkew, shapeTmp);
            DockProbeShapeHelper.applyOpeningEdgeSettle(rect, target, shapeTmp);
        } else {
            DockProbeShapeHelper.openingShape(rect, target, openMs, reopenAt >= 0, widget, dock,
                    sourceY, axisX, reopenTaper, reopenSideBend, shapeTmp);
        }
        taper = shapeTmp[0];
        sideBend = shapeTmp[1];
        edgeSkew = shapeTmp[2];
        int duration = referenceMotion ? ArcReferenceMotion.duration(true, focusedWidget) : VideoMotion.openingDurationMs(widget);
        if (!handoff && openMs >= duration) handoff = true;
    }

    boolean hasProjection() {
        if (handoff) return false;
        if (iconHandoff && mirrorController.hasShowingMirror()) return true;
        if (referenceMotion || mirrorController.hasShowingMirror()) {
            return frame.width() * (Math.abs(taper) * 0.5f + Math.abs(sideBend) + Math.abs(edgeSkew) * 0.5f) > 0.5f;
        }
        return Math.abs(taper) > 0.015f || Math.abs(sideBend) > 0.008f || Math.abs(edgeSkew) > 0.012f;
    }

    boolean waitsForCup() {
        return referenceMotion && testLiveMirror && liveReady && !ending && !keepFallback
                && !handoff && pipeline.config().arcStrength > 0f && hasProjection();
    }

    static float iconArrival(RectF window, RectF icon, boolean reference) {
        if (icon == null || window == null) return 0f;
        return OvershootMath.iconArrivalFit(
                window.width(), window.height(), window.centerX(), window.centerY(),
                icon.width(), icon.height(), icon.centerX(), icon.centerY(), reference
        );
    }

    float returnHandoff(Object callOwner, RectF window, RectF icon) {
        if (owner == callOwner && iconHandoff) return 1f - returnOpacity;
        return iconArrival(window, icon, false);
    }

    void fillFloatingShape(Object callOwner, float fallbackTaper, MotionFramePipeline.FloatingShape out) {
        out.taper = fallbackTaper;
        out.skew = 0f;
        out.bow = 0f;
        if (Looper.myLooper() != Looper.getMainLooper() || owner != callOwner || ending || frame.isEmpty()) return;
        out.taper = taper;
        if (referenceMotion) {
            out.skew = edgeSkew;
            out.bow = sideBend;
        }
    }

    float resolveAlpha(Object callOwner, SurfaceControl surface, float alpha) {
        if (owner != callOwner || !sameLive(surface)) return alpha;
        requestedAlpha = alpha;
        float deferred = mirrorController.resolveDeferredAlpha(surface, alpha);
        if (!Float.isNaN(deferred)) return deferred;
        return hideQueued && !restorePending ? 0f : alpha;
    }

    void onMetrics(Object callOwner, SurfaceControl surface, Rect crop, Rect source, float r) {
        if (owner != callOwner || !sameLive(surface) || Looper.myLooper() != Looper.getMainLooper()) return;
        appliedCrop.set(
                (float) (crop.left - source.left) / source.width(),
                (float) (crop.top - source.top) / source.height(),
                (float) (crop.right - source.left) / source.width(),
                (float) (crop.bottom - source.top) / source.height()
        );
        this.radius = r;
    }

    void project(Object callOwner, SurfaceControl surface, SurfaceControl.Transaction tx,
                 Matrix matrix, float[] values, Rect crop, Rect source, float r, float scale) {
        if (!testLiveMirror || owner != callOwner || !sameLive(surface) || tx == null
                || Looper.myLooper() != Looper.getMainLooper()) return;
        try {
            mirrorController.project(surface, tx, matrix, values, crop, source, r, scale, layer);
        } catch (RuntimeException failure) {
            keepFallback = true;
            mirrorController.revealDeferred(tx);
            mirrorController.clearMirror();
            if (logger != null) logger.w("arc-motion: live mirror projection failed", failure);
        }
    }

    boolean closingCrop(Object callOwner, Rect source, Rect crop) {
        if (owner != callOwner || !closeBound || freshClose || mirrorController.recentsFrame == null
                || Looper.myLooper() != Looper.getMainLooper()) return false;
        float weight = closeCropWeight;
        if (weight <= 0f) return false;
        crop.set(
                source.left + Math.round(source.width() * appliedCrop.left * weight),
                source.top + Math.round(source.height() * appliedCrop.top * weight),
                source.right - Math.round(source.width() * (1f - appliedCrop.right) * weight),
                source.bottom - Math.round(source.height() * (1f - appliedCrop.bottom) * weight)
        );
        return !crop.isEmpty();
    }

    RecentsFrame recentFrame() {
        if (!testLiveMirror) return null;
        RecentsFrame rf = mirrorController.recentsFrame;
        return rf != null && SystemClock.uptimeMillis() - rf.time() <= 100L && coordinator.isEligible() ? rf : null;
    }

    boolean sameLive(SurfaceControl surface) { return symbols.sameSurface(surface, live); }
    void prepareOpeningMirror() { mirrorController.prepareOpeningMirror(sourceY, axisX); }

    void restoreWhenUnwarped(Object callOwner, SurfaceControl surface, SurfaceControl.Transaction tx) {
        if (owner != callOwner || tx == null || !sameLive(surface) || (!ending && hasProjection())) return;
        mirrorController.restoreWhenUnwarped(tx);
    }

    void cancel(Object callOwner, boolean closing) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(() -> { if (isCurrentSession()) cancel(callOwner, closing); });
            return;
        }
        if (closeBound && closing && owner == callOwner) return;
        if (owner != callOwner) return;
        if (!closeBound && canContinue()) {
            if (!awaitingClose) {
                awaitingClose = true;
                mainHandler.removeCallbacks(expire);
                mainHandler.postDelayed(expire, 80L);
            }
        } else {
            end(true);
        }
    }

    boolean canContinue() {
        boolean hasReplacement = testLiveMirror
                ? mirrorController.hasShowingMirror()
                : replacementCommitted && hideQueued;
        return !ending && !closeBound && hasReplacement && live != null;
    }

    void bindClose(Object closeOwner) {
        owner = closeOwner;
        if (referenceMotion) XposedHelpers.setAdditionalInstanceField(owner, MotionFramePipeline.TAG_REFERENCE_MOTION, true);
        if (focusedWidget) XposedHelpers.setAdditionalInstanceField(owner, MotionFramePipeline.TAG_FOCUSED_WIDGET, true);
        closeAt = reopenAt = -1;
        closeBound = true;
        freshClose = frame.isEmpty();
        awaitingClose = false;
        handoff = false;
        iconHandoff = false;
        returnOpacity = 1f;
        ArcLiveMirror m = mirrorController.mirror();
        closeTaper = m != null && m.isShowing() ? m.shownTaper() : taper;
        closeSideBend = m != null && m.isShowing() ? m.shownSideBend() : sideBend;
        closeSkew = m != null && m.isShowing() ? m.shownSkew() : edgeSkew;
    }

    void bindClose(Object closeOwner, SurfaceControl surface) {
        if (!sameLive(surface)) {
            if (testLiveMirror) mirrorController.retiringMirrorSource = true;
            else {
                previousLive = live;
                previousAlpha = requestedAlpha;
            }
            hideQueued = false;
            requestedAlpha = Float.NaN;
            live = surface;
        }
        bindClose(closeOwner);
        if (referenceMotion && !focusedWidget && testLiveMirror && !keepFallback) {
            if (mirrorController.retiringMirrorSource) mirrorController.warmCloseMirror(surface);
            else if (mirrorController.mirror() == null) mirrorController.prepareMirror();
        }
    }

    private boolean transactionOnDraw(float alpha) {
        boolean ok = mirrorController.transactionOnDraw(layer, live, previousLive, previousAlpha, alpha);
        if (ok) previousLive = null;
        return ok;
    }

    void end(boolean aborted) {
        if (ending) return;
        ending = true;
        explicitAbort = aborted;
        if (!hideQueued && mirrorController.mirror() == null) { forceClose(); return; }
        mainHandler.removeCallbacks(expire);
        mainHandler.postDelayed(expire, 100L);
        if (!testLiveMirror) layer.invalidate();
    }

    void forceClose() {
        if (!coordinator.isSessionKnown(this)) return;
        mirrorController.clearMirror();
        try (SurfaceControl.Transaction tx = new SurfaceControl.Transaction()) {
            boolean reveal = mirrorController.deferredSurface != null;
            mirrorController.revealDeferred(tx);
            DockProbeMirrorController.restorePrevious(tx, previousLive, previousAlpha);
            if (hideQueued && live != null && live.isValid() && Float.isFinite(requestedAlpha)) {
                tx.setAlpha(live, requestedAlpha).apply();
            } else if (previousLive != null || reveal) {
                tx.apply();
            }
        } catch (RuntimeException failure) {
            if (logger != null) logger.w("arc-motion: unable to restore surface on close", failure);
        }
        detach();
    }

    void detach() {
        if (!coordinator.unregisterSession(this)) return;
        mainHandler.removeCallbacks(expire);
        try { windows.removeViewImmediate(layer); } catch (RuntimeException ignored) {}
        if (verbose && logger != null) {
            logger.d("arc-motion: handoff dock=" + dock + " frames=" + frames
                    + " mirrored=" + mirrorController.mirroredFrames + " aborted=" + explicitAbort + trace);
        }
    }
}
