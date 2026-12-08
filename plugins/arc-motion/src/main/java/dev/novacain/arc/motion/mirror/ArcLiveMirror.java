package dev.novacain.arc.motion.mirror;

import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.Trace;
import android.view.AttachedSurfaceControl;
import android.view.SurfaceControl;

import com.novacain.arc.sdk.ArcLogger;

import java.lang.invoke.MethodHandle;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dev.novacain.arc.motion.logic.ArcReferenceMotion;
import dev.novacain.arc.motion.logic.MirrorWatchdog;
import dev.novacain.arc.motion.logic.VideoMotion;
import dev.novacain.arc.motion.symbols.MotionSymbols;

/**
 * Live window surface projection using mirrored {@link SurfaceControl} bands.
 * Moves the source leash offscreen in the same transaction that shows the mirror bands
 * and guarantees leash restoration on cancel, error, or watchdog timeout.
 */
public final class ArcLiveMirror {
    private static final int BAND_COUNT = 16;
    private static final int SMALL_BAND_COUNT = 8;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService PREPARE = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "Arc mirrors");
        thread.setDaemon(true);
        return thread;
    });

    private final SurfaceControl source;
    private final SurfaceControl group;
    private final float offset;
    private final MotionSymbols symbols;
    private final ArcLogger logger;
    private final MirrorWatchdog watchdog = new MirrorWatchdog();

    private SurfaceControl.Transaction attach;
    private SurfaceControl[] bands;
    private float shownTaper;
    private float shownSideBend;
    private float shownOpacity = 1f;
    private float shownSkew;
    private long firstFrameNs;
    private volatile boolean moved;
    private volatile boolean parked;
    private volatile boolean ready;
    private volatile boolean released;
    private boolean failed;
    private final Rect clip = new Rect();
    private final Rect previousCrop = new Rect();
    private int activeBands;
    private int availableBands;
    private int attachedBands;

    public ArcLiveMirror(
            SurfaceControl source,
            AttachedSurfaceControl root,
            float screenWidth,
            MotionSymbols symbols,
            ArcLogger logger
    ) {
        this.source = source;
        this.offset = 2f * screenWidth;
        this.symbols = symbols;
        this.logger = logger;
        SurfaceControl.Builder builder = new SurfaceControl.Builder().setName("Arc mirror bands");
        symbols.setContainerLayer(builder);
        this.group = builder.build();
        try {
            this.attach = root.buildReparentTransaction(group);
            if (attach == null) throw new IllegalStateException("No mirror parent");
        } catch (RuntimeException failure) {
            group.release();
            throw failure;
        }
        watchdog.arm(SystemClock.uptimeMillis(), 1250L);
        PREPARE.execute(this::createBands);
    }

    private void transformBand(SurfaceControl.Transaction tx, SurfaceControl band, float sx, float sy, float shear) {
        if (shear == 0f) {
            tx.setScale(band, sx, sy);
            return;
        }
        MethodHandle setMatrix5 = symbols.setMatrix5Handle();
        if (setMatrix5 == null) {
            tx.setScale(band, sx, sy);
            return;
        }
        try {
            setMatrix5.invokeExact(tx, band, sx, 0f, shear, sy);
        } catch (Throwable failure) {
            throw new IllegalStateException("Unable to shear mirror band", failure);
        }
    }

    public boolean ready() { return ready; }
    public boolean failed() { return failed; }
    public boolean isShowing() { return moved; }
    public boolean isParked() { return parked; }
    public SurfaceControl source() { return source; }
    public float shownTaper() { return shownTaper; }
    public float shownSideBend() { return shownSideBend; }
    public float shownSkew() { return shownSkew; }

    public void park(SurfaceControl.Transaction tx) {
        if (!moved || released || !group.isValid()) return;
        tx.setVisibility(group, false);
        parked = true;
        watchdog.onPark();
    }

    private void createBands() {
        Trace.beginSection("Arc create bands");
        try {
            if (released) return;
            if (!source.isValid()) throw new IllegalStateException("Mirror source was removed");
            SurfaceControl retained = symbols.retainSurface(source, "Arc mirror source");
            if (retained == null) throw new IllegalStateException("Unable to retain mirror source");
            try {
                if (createBatch(retained, 0)) createBatch(retained, SMALL_BAND_COUNT);
            } finally {
                retained.release();
            }
        } catch (Throwable failure) {
            MAIN.post(() -> preparationFailed(failure));
        } finally {
            Trace.endSection();
        }
    }

    private boolean createBatch(SurfaceControl retained, int start) {
        SurfaceControl[] prepared = new SurfaceControl[SMALL_BAND_COUNT];
        boolean delivered = false;
        try {
            for (int i = 0; i < prepared.length; i++) {
                if (released) return false;
                prepared[i] = symbols.mirrorSurface(retained);
                if (prepared[i] == null || !prepared[i].isValid()) {
                    throw new IllegalStateException("Invalid mirror layer");
                }
            }
            delivered = MAIN.post(() -> finishPreparation(prepared, start));
            return delivered;
        } finally {
            if (!delivered) releaseBands(prepared);
        }
    }

    private void finishPreparation(SurfaceControl[] prepared, int start) {
        if (released) {
            releaseBands(prepared);
            return;
        }
        if (bands == null) bands = new SurfaceControl[BAND_COUNT];
        System.arraycopy(prepared, 0, bands, start, prepared.length);
        availableBands = start + prepared.length;
        ready = true;
    }

    private void preparationFailed(Throwable failure) {
        if (released) return;
        failed = !ready;
        if (logger != null) logger.w("arc-motion: unable to prepare mirror bands", failure);
    }

    public void stage(
            SurfaceControl.Transaction tx,
            RectF frame,
            Rect crop,
            float taper,
            float sideBend,
            float edgeSkew,
            float x,
            float y,
            float opacity,
            boolean continued,
            boolean cup,
            int requestedBands
    ) {
        if (attach != null) {
            Trace.beginSection("Arc attach bands");
            try {
                tx.merge(attach);
                attach.close();
                attach = null;
            } finally {
                Trace.endSection();
            }
        }
        long now = SystemClock.elapsedRealtimeNanos();
        if (!moved) firstFrameNs = continued ? now - 20_000_000L : now;
        float blend = cup ? 1f : VideoMotion.projectionBlend((now - firstFrameNs) / 1_000_000.0);
        taper *= blend;
        boolean hasMatrix5 = symbols.setMatrix5Handle() != null;
        sideBend = hasMatrix5 ? sideBend * blend : 0f;
        edgeSkew = hasMatrix5 ? edgeSkew * blend : 0f;
        shownTaper = taper;
        shownSideBend = sideBend;
        shownSkew = edgeSkew;

        float edgeTravel = frame.width() * Math.max(Math.abs(taper), 2f * Math.abs(sideBend) + Math.abs(edgeSkew));
        int count = availableBands == BAND_COUNT && (requestedBands == BAND_COUNT
                || requestedBands == 0 && edgeTravel >= (activeBands == BAND_COUNT ? 68f : 84f))
                ? BAND_COUNT : SMALL_BAND_COUNT;
        while (attachedBands < count) {
            SurfaceControl band = bands[attachedBands++];
            tx.reparent(band, group).setVisibility(band, false);
        }
        boolean cropChanged = count != activeBands || !previousCrop.equals(crop);
        for (int i = Math.min(count, activeBands); i < Math.max(count, activeBands); i++) {
            tx.setVisibility(bands[i], i < count);
        }
        activeBands = count;
        int cropHeight = crop.height();
        float frameHeight = frame.height();
        float scaleX = frame.width() / crop.width();
        float windowCenter = frame.centerX();
        float cropCenter = crop.exactCenterX();
        float bow = frame.width() * 4f * sideBend;
        float skew = frame.width() * edgeSkew;
        float shiftTop = 0.5f * skew;
        int sourceTop = crop.top;
        float rowTop = 0f;
        for (int i = 0; i < count; i++) {
            int sourceBottom = crop.top + cropHeight * (i + 1) / count;
            float input = (sourceBottom - crop.top) / (float) cropHeight;
            float rowBottom = cup ? input : input * (1f + taper) / (1f - taper + 2f * taper * input);
            float shapeTop = cup ? ArcReferenceMotion.row(rowTop) : rowTop;
            float shapeBottom = cup ? ArcReferenceMotion.row(rowBottom) : rowBottom;
            float sx = scaleX * (1f + taper * (1f - shapeTop - shapeBottom));
            float sy = frameHeight * (rowBottom - rowTop) / (sourceBottom - sourceTop);
            float shiftBottom = bow * rowBottom * (1f - rowBottom) + skew * (0.5f - shapeBottom);
            float shear = (shiftBottom - shiftTop) / (sourceBottom - sourceTop);
            if (cropChanged) {
                clip.set(crop.left, sourceTop, crop.right, sourceBottom);
                tx.setCrop(bands[i], clip);
            }
            transformBand(tx, bands[i], sx, sy, shear);
            tx.setPosition(bands[i],
                    windowCenter - cropCenter * sx + shiftTop - sourceTop * shear,
                    frame.top + rowTop * frameHeight - sourceTop * sy);
            sourceTop = sourceBottom;
            rowTop = rowBottom;
            shiftTop = shiftBottom;
        }
        if (cropChanged) previousCrop.set(crop);
        if (!moved || parked) tx.setVisibility(group, true);
        if (opacity != shownOpacity) {
            tx.setAlpha(group, opacity);
            shownOpacity = opacity;
        }
        // Move source leash offscreen in the same transaction that shows the mirror bands.
        tx.setPosition(source, x + offset, y);
        watchdog.onStage(x, y, SystemClock.uptimeMillis(), 1250L);
        parked = false;
        moved = true;
    }

    public static boolean supports(Rect crop) {
        return crop != null && crop.width() > 0 && crop.height() >= BAND_COUNT;
    }

    public void remove(SurfaceControl.Transaction tx) {
        moved = false;
        if (attach == null && group.isValid()) tx.reparent(group, null);
    }

    public void restoreSource(SurfaceControl.Transaction tx) {
        if (watchdog.consumeRestoreNeeded() && source.isValid()) {
            tx.setPosition(source, watchdog.originalX(), watchdog.originalY());
        }
        remove(tx);
    }

    public void release() {
        if (released) return;
        released = true;
        ready = false;
        watchdog.markReleased();
        if (attach != null) {
            attach.close();
            attach = null;
        }
        group.release();
        releaseBands(bands);
        bands = null;
    }

    private static void releaseBands(SurfaceControl[] bands) {
        if (bands == null) return;
        for (SurfaceControl band : bands) {
            if (band != null) band.release();
        }
    }

    public void close() {
        if (attach != null && !watchdog.isSourceMoved()) {
            release();
            return;
        }
        try (SurfaceControl.Transaction tx = new SurfaceControl.Transaction()) {
            restoreSource(tx);
            tx.apply();
        } catch (Throwable t) {
            if (logger != null) logger.w("arc-motion: restore source on close failed", t);
        } finally {
            release();
        }
    }
}
