package dev.novacain.arc.motion.dock;

import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Looper;
import android.os.SystemClock;
import android.view.AttachedSurfaceControl;
import android.view.SurfaceControl;
import android.view.View;

import com.novacain.arc.sdk.ArcLogger;

import dev.novacain.arc.motion.logic.VideoMotion;
import dev.novacain.arc.motion.mirror.ArcLiveMirror;
import dev.novacain.arc.motion.pipeline.MotionFramePipeline;
import dev.novacain.arc.motion.symbols.MotionSymbols;

/**
 * Manages opening/closing {@link ArcLiveMirror} instances, deferred native surface alpha,
 * and Recents snapshot handoff for a single {@link DockProbeSession}.
 */
final class DockProbeMirrorController {
    private final DockProbeSession session;
    private final MotionFramePipeline pipeline;
    private final MotionSymbols symbols;
    private final ArcLogger logger;

    volatile ArcLiveMirror mirror;
    private ArcLiveMirror closeMirror;
    private SurfaceControl closeMirrorSource;
    boolean retiringMirrorSource;
    SurfaceControl deferredSurface;
    private float deferredAlpha = 1f;
    int mirroredFrames;
    volatile DockProbeSession.RecentsFrame recentsFrame;

    DockProbeMirrorController(
            DockProbeSession session,
            MotionFramePipeline pipeline,
            MotionSymbols symbols,
            ArcLogger logger
    ) {
        this.session = session;
        this.pipeline = pipeline;
        this.symbols = symbols;
        this.logger = logger;
    }

    ArcLiveMirror mirror() { return mirror; }

    boolean hasShowingMirror() {
        return mirror != null && mirror.isShowing();
    }

    boolean isMirrorReadyAndShowingOrProjecting(boolean hasProjection) {
        return mirror != null && mirror.ready() && session.liveReady && !session.keepFallback()
                && (mirror.isShowing() || hasProjection);
    }

    void deferNative(SurfaceControl.Transaction tx, SurfaceControl surface, boolean waitsForCup, float requestedAlpha) {
        if (!waitsForCup) {
            revealDeferred(tx);
            return;
        }
        if (!symbols.sameSurface(surface, deferredSurface)) {
            revealDeferred(tx);
            deferredSurface = surface;
            deferredAlpha = Float.isFinite(requestedAlpha) ? requestedAlpha : 1f;
        }
        tx.setAlpha(surface, 0f);
    }

    void revealDeferred(SurfaceControl.Transaction tx) {
        if (deferredSurface == null) return;
        if (deferredSurface.isValid()) tx.setAlpha(deferredSurface, deferredAlpha);
        deferredSurface = null;
    }

    float resolveDeferredAlpha(SurfaceControl surface, float alpha) {
        if (symbols.sameSurface(surface, deferredSurface)) {
            deferredAlpha = alpha;
            return 0f;
        }
        return Float.NaN;
    }

    void project(
            SurfaceControl surface,
            SurfaceControl.Transaction tx,
            Matrix matrix,
            float[] values,
            Rect crop,
            Rect source,
            float radius,
            float scale,
            DockProbeOverlayView layer
    ) {
        if (!layer.isAttachedToWindow() || layer.getWindowVisibility() != View.VISIBLE) {
            deferNative(tx, surface, session.waitsForCup(), session.requestedAlpha());
            return;
        }
        boolean continued = false;
        if (retiringMirrorSource && mirror != null) {
            warmCloseMirror(surface);
            if (closeMirror != null && closeMirror.failed()) {
                discardCloseMirror();
                session.markKeepFallback();
            }
            if (closeMirror != null && !closeMirror.ready() && !session.ending) {
                mirror.park(tx);
                deferNative(tx, surface, session.waitsForCup(), session.requestedAlpha());
                return;
            }
            mirror.remove(tx);
            mirror.release();
            mirror = closeMirror;
            closeMirror = null;
            closeMirrorSource = null;
            retiringMirrorSource = false;
            continued = mirror != null;
        }
        if (!session.ending && !session.keepFallback() && session.hasProjection() && ArcLiveMirror.supports(crop)) {
            if (mirror == null) {
                mirror = createMirror(surface, layer);
                if (mirror == null) {
                    deferNative(tx, surface, session.waitsForCup(), session.requestedAlpha());
                    return;
                }
            }
            if (mirror.failed()) {
                session.markKeepFallback();
                revealDeferred(tx);
                removeMirror(tx);
                return;
            }
            if (!session.liveReady || !mirror.ready()) {
                deferNative(tx, surface, session.waitsForCup(), session.requestedAlpha());
                return;
            }
            if (mirror.isParked() && !session.closeBound && session.reopenAt < 0) {
                revealDeferred(tx);
                return;
            }
            revealDeferred(tx);
            matrix.getValues(values);
            mirror.stage(tx, session.frame, crop, session.taper, session.sideBend, session.edgeSkew,
                    values[Matrix.MTRANS_X], values[Matrix.MTRANS_Y],
                    session.iconHandoff ? session.returnOpacity : 1f, continued, session.referenceMotion,
                    session.referenceMotion ? pipeline.config().arcBands : 0);
            if (!session.closeBound && (!session.awaitingClose || recentsFrame == null)) {
                recentsFrame = new DockProbeSession.RecentsFrame(
                        session.taskId, session.sourcePackage, SystemClock.uptimeMillis(),
                        values.clone(), new Rect(crop), radius, Math.max(0.001f, scale), mirror);
                session.appliedCrop.set(
                        (crop.left - source.left) / (float) source.width(),
                        (crop.top - source.top) / (float) source.height(),
                        (crop.right - source.left) / (float) source.width(),
                        (crop.bottom - source.top) / (float) source.height()
                );
            }
            mirroredFrames++;
        } else {
            revealDeferred(tx);
            if (mirror != null && (session.ending || session.handoff || mirror.isShowing() || mirror.failed())) {
                removeMirror(tx);
            }
        }
    }

    void prepareOpeningMirror(float sourceY, float axisX) {
        if (!session.testLiveMirror || session.closeBound || session.ending || session.keepFallback() || mirror != null
                || (!session.referenceMotion && !session.dock
                && Math.abs(VideoMotion.workspaceTaper(33, sourceY)) <= 0.015f
                && Math.abs(VideoMotion.openingSideBend(33, axisX, false)) <= 0.008f)) return;
        prepareMirror();
    }

    void prepareMirror() {
        try {
            mirror = createMirror(session.live, session.layer);
        } catch (RuntimeException failure) {
            session.markKeepFallback();
            if (logger != null) logger.w("arc-motion: unable to prepare mirror", failure);
        }
    }

    private ArcLiveMirror createMirror(SurfaceControl surface, DockProbeOverlayView layer) {
        if (surface == null || !surface.isValid() || layer.getWidth() == 0
                || !layer.isAttachedToWindow() || layer.getWindowVisibility() != View.VISIBLE) return null;
        AttachedSurfaceControl root = layer.getRootSurfaceControl();
        return root == null ? null : new ArcLiveMirror(surface, root, layer.getWidth(), symbols, logger);
    }

    void removeMirror(SurfaceControl.Transaction tx) {
        if (mirror == null) return;
        mirror.remove(tx);
        mirror.release();
        mirror = null;
        retiringMirrorSource = false;
    }

    void restoreWhenUnwarped(SurfaceControl.Transaction tx) {
        if (Looper.myLooper() != Looper.getMainLooper()) return;
        try {
            revealDeferred(tx);
            if (mirror != null && mirror.isShowing()) removeMirror(tx);
        } catch (RuntimeException failure) {
            clearMirror();
        }
    }

    void clearMirror() {
        discardCloseMirror();
        if (mirror == null) return;
        try {
            mirror.close();
        } catch (RuntimeException failure) {
            if (logger != null) logger.w("arc-motion: unable to restore live mirror", failure);
        } finally {
            mirror = null;
            retiringMirrorSource = false;
        }
    }

    void warmCloseMirror(SurfaceControl surface) {
        DockProbeOverlayView layer = session.layer;
        if (!session.testLiveMirror || surface == null || !surface.isValid() || layer.getWidth() == 0) return;
        if (closeMirror != null && symbols.sameSurface(surface, closeMirrorSource)) return;
        discardCloseMirror();
        AttachedSurfaceControl root = layer.getRootSurfaceControl();
        if (root == null) return;
        try {
            closeMirror = new ArcLiveMirror(surface, root, layer.getWidth(), symbols, logger);
            closeMirrorSource = surface;
        } catch (RuntimeException failure) {
            if (logger != null) logger.w("arc-motion: unable to warm closing mirror", failure);
        }
    }

    private void discardCloseMirror() {
        if (closeMirror == null) return;
        try {
            closeMirror.close();
        } catch (RuntimeException ignored) {
        } finally {
            closeMirror = null;
            closeMirrorSource = null;
        }
    }

    boolean transactionOnDraw(
            DockProbeOverlayView layer,
            SurfaceControl live,
            SurfaceControl previousLive,
            float previousAlpha,
            float alpha
    ) {
        AttachedSurfaceControl root = layer.getRootSurfaceControl();
        if (root == null || live == null || !live.isValid()) return false;
        try (SurfaceControl.Transaction tx = new SurfaceControl.Transaction()) {
            tx.setAlpha(live, alpha);
            restorePrevious(tx, previousLive, previousAlpha);
            return root.applyTransactionOnDraw(tx);
        } catch (RuntimeException failure) {
            return false;
        }
    }

    static void restorePrevious(SurfaceControl.Transaction tx, SurfaceControl previousLive, float previousAlpha) {
        if (previousLive != null && previousLive.isValid() && Float.isFinite(previousAlpha)) {
            tx.setAlpha(previousLive, previousAlpha);
        }
    }
}
