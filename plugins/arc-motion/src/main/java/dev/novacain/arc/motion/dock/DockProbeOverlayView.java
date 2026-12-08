package dev.novacain.arc.motion.dock;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

import dev.novacain.arc.motion.symbols.MotionSymbols;

/**
 * Overlay view attached as a trusted system dialog window to anchor live mirror bands
 * (or draw the fallback AGSL texture when live mirror is disabled).
 */
final class DockProbeOverlayView extends View {
    private final DockProbeSession session;
    private final ArcGridTexture texture;
    private boolean drawGrid;
    private boolean prewarming;
    private boolean prewarmed;
    private boolean bridgingOpening;

    DockProbeOverlayView(Context context, DockProbeSession session, boolean testLiveMirror) {
        super(context);
        this.session = session;
        this.texture = testLiveMirror ? null : new ArcGridTexture();
    }

    static WindowManager attachOverlayWindow(
            Activity host,
            DockProbeSession session,
            MotionSymbols symbols,
            boolean testLiveMirror,
            DockProbeOverlayView[] outLayer
    ) {
        int type = WindowManager.LayoutParams.TYPE_SYSTEM_DIALOG;
        Context window = host.createWindowContext(type, null);
        WindowManager windows = window.getSystemService(WindowManager.class);
        DockProbeOverlayView layer = new DockProbeOverlayView(window, session, testLiveMirror);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                -1, -1, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        symbols.applyTrustedOverlay(params);
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        params.setFitInsetsTypes(0);
        params.setTitle("arc-motion workspace");
        windows.addView(layer, params);
        layer.getViewTreeObserver().addOnPreDrawListener(layer::prepareFrame);
        outLayer[0] = layer;
        return windows;
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility != VISIBLE) {
            session.postForceCloseIfCurrent();
        }
    }

    boolean prepareFrame() {
        drawGrid = false;
        if (session.testLiveMirror()) return true;
        if (session.restorePending()) {
            drawGrid = bridgingOpening;
            return true;
        }
        if (session.frameIsEmpty() || session.keepFallback() || !isHardwareAccelerated()) return true;
        if (session.shouldFinishFrame()) {
            session.markEnding();
            if (session.hideQueued() && session.transactionOnDrawRequestedAlpha()) {
                session.setRestorePending(true);
                bridgingOpening = session.isBridgingOpening();
                drawGrid = bridgingOpening;
                getViewTreeObserver().registerFrameCommitCallback(() -> session.postMain(() -> {
                    if (!session.isCurrentSession()) return;
                    session.clearHideQueued();
                    if (bridgingOpening) finishReveal(3);
                    else session.detach();
                }));
                return true;
            }
            session.postForceCloseIfCurrent();
            return true;
        }
        if (!session.hideQueued()) {
            if (session.freshClose() && !prewarmed) {
                if (!prewarming) {
                    prewarming = true;
                    getViewTreeObserver().registerFrameCommitCallback(() -> session.postMain(() -> {
                        if (!session.isCurrentSession()) return;
                        prewarmed = true;
                        invalidate();
                    }));
                }
                return true;
            }
            if (!Float.isFinite(session.requestedAlpha())) {
                drawGrid = session.hasPreviousLive();
                return true;
            }
            if (!session.queueHideTransaction()) {
                session.markKeepFallback();
                return true;
            }
        }
        drawGrid = true;
        session.incrementSubmitted();
        getViewTreeObserver().registerFrameCommitCallback(() -> session.postMain(session::markReplacementCommitted));
        return true;
    }

    private void finishReveal(int frames) {
        if (!session.isCurrentSession()) return;
        if (frames == 0) session.detach();
        else postOnAnimation(() -> finishReveal(frames - 1));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (drawGrid && texture != null) {
            session.drawGrid(texture, canvas);
        }
    }
}
