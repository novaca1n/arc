package dev.novacain.arc.volumecapsule.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.widget.FrameLayout;

import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;

import java.lang.ref.WeakReference;
import java.lang.reflect.Proxy;

import dev.novacain.arc.volumecapsule.hooks.VolumeCapsuleSymbols;
import dev.novacain.arc.volumecapsule.logic.CapsuleGeometry;
import dev.novacain.arc.volumecapsule.logic.CapsuleSpring;
import dev.novacain.arc.volumecapsule.prefs.VolumeCapsuleConfig;

/**
 * Spring-animated iOS-style volume capsule overlay view hosted inside SystemUI's volume window.
 */
@SuppressLint("ViewConstructor")
public final class VolumeCapsuleHud extends View implements Runnable {
    private static final int VIEW_TAG = 0x7e4e5406;
    private static WeakReference<VolumeCapsuleHud> currentRef = new WeakReference<>(null);

    private final Object dlg;
    private final View dialogView;
    private final VolumeCapsuleSymbols symbols;
    private final ArcLogger logger;
    private volatile VolumeCapsuleConfig config;

    private boolean onRight;
    private final float density;
    private final float wExp;
    private final float wThin;
    private float heightPx;

    private final CapsuleSpring presence = new CapsuleSpring(0.42f, 0.8f, 0.0005f);
    private final CapsuleSpring expand = new CapsuleSpring(0.38f, 0.82f, 0.0005f);
    private final CapsuleSpring fill = new CapsuleSpring(0.3f, 0.92f, 0.0003f);
    private final CapsuleSpring stretch;
    private final CapsuleSpring pop = new CapsuleSpring(0.32f, 0.5f, 0.0003f);
    private long lastFrameNs;
    private boolean ticking;

    private final boolean glassSupported;
    private boolean regionShown;
    private float frameAlpha;
    private float frameRadius;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final LinearGradient rimGradient = new LinearGradient(0, 0, 0, 1, 0x59FFFFFF, 0x14FFFFFF, Shader.TileMode.CLAMP);
    private final Matrix rimMatrix = new Matrix();
    private final RectF rect = new RectF();
    private final Path capsulePath = new Path();
    private final CapsuleGlyphPainter glyphPainter = new CapsuleGlyphPainter();
    private final int[] loc = new int[2];
    private final int[] own = new int[2];
    private float ax0;
    private float ax1;
    private float ay;
    private CapsuleGlyphPainter.GlyphKind glyphKind = CapsuleGlyphPainter.GlyphKind.SPEAKER;
    private float glyphLevel = 1f;
    private boolean muted;

    private boolean tracking;
    private boolean outside;
    private boolean atEdge;
    private float downY;
    private float downFill;
    private int lastSent = Integer.MIN_VALUE;

    private final ViewTreeObserver.OnPreDrawListener preDrawListener = () -> {
        pushBlur();
        return true;
    };

    private final Runnable collapseTask = () -> {
        expand.t = 0f;
        kick();
    };

    private VolumeCapsuleHud(
            Context ctx,
            Object dlg,
            View dialogView,
            VolumeCapsuleSymbols symbols,
            VolumeCapsuleConfig config,
            ArcLogger logger
    ) {
        super(ctx);
        this.dlg = dlg;
        this.dialogView = dialogView;
        this.symbols = symbols;
        this.config = config;
        this.logger = logger;
        this.density = ctx.getResources().getDisplayMetrics().density;
        this.wExp = 50f * density;
        this.wThin = 7f * density;
        this.heightPx = 176f * density;
        this.stretch = new CapsuleSpring(0.36f, 0.62f, 0.2f);
        this.fillPaint.setColor(0xFFFFFFFF);
        boolean cwBlur = false;
        try {
            WindowManager wm = ctx.getSystemService(WindowManager.class);
            cwBlur = wm != null && wm.isCrossWindowBlurEnabled() && symbols.supportsCrossWindowBlur();
        } catch (Throwable ignored) {
        }
        this.glassSupported = cwBlur;
        this.trackPaint.setColor(cwBlur ? 0x8C1C1C1E : 0xE61C1C1E);
        this.rimPaint.setStyle(Paint.Style.STROKE);
        this.rimPaint.setStrokeWidth(1f * density);
        this.rimPaint.setShader(rimGradient);
        this.presence.snap(0f);
        this.expand.snap(1f);
    }

    public static boolean show(Object dlg, VolumeCapsuleSymbols symbols, VolumeCapsuleConfig cfg, ArcLogger logger) {
        VolumeCapsuleHud hud = attach(dlg, symbols, cfg, logger);
        if (hud == null) {
            detach(dlg, symbols);
            return false;
        }
        hud.config = cfg;
        hud.showHud();
        return true;
    }

    public static void detach(Object dlg, VolumeCapsuleSymbols symbols) {
        try {
            View dv = (View) symbols.dialogViewField.get(dlg);
            if (dv == null) return;
            dv.setTransitionAlpha(1f);
            if (dv.getParent() instanceof ViewGroup root) {
                View h = root.findViewWithTag(VIEW_TAG);
                if (h != null) root.removeView(h);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void detachActive(VolumeCapsuleSymbols symbols) {
        VolumeCapsuleHud hud = currentRef.get();
        if (hud != null) {
            detach(hud.dlg, symbols);
            currentRef = new WeakReference<>(null);
        }
    }

    public static void hide() {
        VolumeCapsuleHud hud = currentRef.get();
        if (hud != null) hud.hideHud();
    }

    public static void sync(Object dlg) {
        VolumeCapsuleHud hud = currentRef.get();
        if (hud != null && hud.dlg == dlg) hud.syncLevel(true);
    }

    public static void press(Object dlg, boolean stuckMax, boolean stuckMin) {
        VolumeCapsuleHud hud = currentRef.get();
        if (hud != null && hud.dlg == dlg) hud.onVolumePress(stuckMax, stuckMin);
    }

    private static VolumeCapsuleHud attach(
            Object dlg,
            VolumeCapsuleSymbols symbols,
            VolumeCapsuleConfig cfg,
            ArcLogger logger
    ) {
        try {
            View dv = (View) symbols.dialogViewField.get(dlg);
            if (dv == null || !(dv.getParent() instanceof ViewGroup root)) return null;
            VolumeCapsuleHud hud = (VolumeCapsuleHud) root.findViewWithTag(VIEW_TAG);
            if (hud == null) {
                hud = new VolumeCapsuleHud(root.getContext(), dlg, dv, symbols, cfg, logger);
                hud.setTag(VIEW_TAG);
                root.addView(hud, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                VolumeCapsuleHud target = hud;
                root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> target.layout(0, 0, r - l, b - t));
            }
            if (symbols.volumeKeyOnRightField != null) {
                hud.onRight = symbols.volumeKeyOnRightField.getBoolean(dlg);
            }
            dv.setTransitionAlpha(0f);
            currentRef = new WeakReference<>(hud);
            return hud;
        } catch (Throwable t) {
            logger.w("volume-capsule: failed to attach HUD", t);
            detach(dlg, symbols);
            return null;
        }
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(
                MeasureSpec.getMode(w) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(w) : 0,
                MeasureSpec.getMode(h) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(h) : 0
        );
    }

    private void showHud() {
        removeCallbacks(collapseTask);
        presence.set(0.42f, 0.78f);
        presence.t = 1f;
        if (presence.x <= 0.001f) {
            expand.snap(1f);
            stretch.snap(0f);
            pop.snap(0f);
            syncLevel(false);
        } else {
            expand.t = 1f;
            syncLevel(true);
        }
        postDelayed(collapseTask, config.collapseDelayMs);
        kick();
    }

    private void hideHud() {
        removeCallbacks(collapseTask);
        tracking = false;
        presence.set(0.3f, 1f);
        presence.t = 0f;
        kick();
    }

    private void onVolumePress(boolean stuckMax, boolean stuckMin) {
        syncLevel(true);
        removeCallbacks(collapseTask);
        expand.t = 1f;
        pop.v = Math.min(7f, Math.max(0f, pop.v) + 5.2f);
        if (stuckMax || stuckMin) {
            float w = (float) (2.0 * Math.PI / 0.36);
            float impulse = (stuckMax ? 1f : -1f) * 20f * density * w / 0.55f;
            stretch.v = Math.max(-32f * density * w, Math.min(32f * density * w, stretch.v + impulse));
        }
        postDelayed(collapseTask, config.collapseDelayMs);
        kick();
    }

    private void syncLevel(boolean animate) {
        try {
            Object row = XposedHelpers.callMethod(dlg, "getActiveRow");
            Object ss = XposedHelpers.getObjectField(row, "ss");
            if (ss == null) return;
            int level = XposedHelpers.getIntField(ss, "level");
            int min = XposedHelpers.getIntField(ss, "levelMin");
            int max = XposedHelpers.getIntField(ss, "levelMax");
            muted = XposedHelpers.getBooleanField(ss, "muted");
            int stream = XposedHelpers.getIntField(row, "stream");
            boolean bt = XposedHelpers.getBooleanField(ss, "routedToBluetooth");
            glyphKind = stream == 2 || stream == 5
                    ? CapsuleGlyphPainter.GlyphKind.BELL
                    : stream == 4
                    ? CapsuleGlyphPainter.GlyphKind.ALARM
                    : bt
                    ? CapsuleGlyphPainter.GlyphKind.HEADPHONES
                    : CapsuleGlyphPainter.GlyphKind.SPEAKER;
            float f = muted || max <= min ? 0f : (level - min) / (float) (max - min);
            glyphLevel = f;
            if (tracking) return;
            lastSent = level;
            if (animate) fill.t = f;
            else fill.snap(f);
            kick();
        } catch (Throwable t) {
            logger.w("volume-capsule: failed to sync level", t);
        }
    }

    private void kick() {
        if (!ticking) {
            ticking = true;
            lastFrameNs = System.nanoTime();
            postOnAnimation(this);
        }
        invalidate();
    }

    @Override
    public void run() {
        long now = System.nanoTime();
        float dt = Math.min((now - lastFrameNs) / 1e9f, 1f / 30f);
        lastFrameNs = now;
        if (!isShown() || !anchor()) {
            if (presence.t == 0f && presence.x == 0f) ticking = false;
            else postOnAnimation(this);
            return;
        }
        boolean busy = presence.step(dt);
        busy |= expand.step(dt);
        busy |= fill.step(dt);
        busy |= stretch.step(dt);
        busy |= pop.step(dt);
        invalidate();
        if (busy || tracking) postOnAnimation(this);
        else ticking = false;
    }

    private boolean anchor() {
        try {
            if (symbols.dialogRowsViewField == null) return false;
            View rows = (View) symbols.dialogRowsViewField.get(dlg);
            View col = rows != null && rows.getParent() instanceof View ? (View) rows.getParent() : rows;
            if (col == null || col.getWidth() == 0 || col.getHeight() == 0) return false;
            col.getLocationInWindow(loc);
            getLocationInWindow(own);
            float x = loc[0] - dialogView.getTranslationX() - own[0];
            ax0 = x;
            ax1 = x + col.getWidth();
            heightPx = Math.min(176f * density, Math.max(1f, Math.min(getHeight() - 24f * density, col.getHeight())));
            ay = Math.max(
                    heightPx / 2f + 8f * density,
                    Math.min(getHeight() - heightPx / 2f - 8f * density, loc[1] - own[1] + col.getHeight() / 2f)
            );
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean computeFrame() {
        if ((presence.x <= 0.0005f && presence.t == 0f) || !anchor()) return false;
        CapsuleGeometry.FrameRect frame = CapsuleGeometry.computeFrame(
                expand.x, presence.x, pop.x, stretch.x,
                ax0, ax1, ay, heightPx, wThin, wExp, density, getWidth(), onRight
        );
        rect.set(frame.left, frame.top, frame.right, frame.bottom);
        frameAlpha = frame.alpha;
        frameRadius = frame.radius;
        return true;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(preDrawListener);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(preDrawListener);
        regionShown = false;
        super.onDetachedFromWindow();
    }

    private void pushBlur() {
        int blurRadiusDp = config.blurRadiusDp;
        if (!glassSupported || blurRadiusDp <= 0) return;
        float[][] regions;
        if (computeFrame()) {
            getLocationInWindow(own);
            regions = new float[][]{{
                    (int) (blurRadiusDp * density),
                    frameAlpha,
                    rect.left + own[0],
                    rect.top + own[1],
                    rect.right + own[0],
                    rect.bottom + own[1],
                    frameRadius, frameRadius, frameRadius, frameRadius
            }};
            regionShown = true;
        } else if (regionShown) {
            regions = new float[0][];
            regionShown = false;
        } else {
            return;
        }
        try {
            Object vri = XposedHelpers.callMethod(this, "getViewRootImpl");
            if (vri == null) return;
            Class<?> cbClass = symbols.frameCallbackClass;
            Object cb = Proxy.newProxyInstance(
                    cbClass.getClassLoader(),
                    new Class<?>[]{cbClass},
                    (proxy, method, args) -> {
                        if ("onFrameDraw".equals(method.getName()) && args != null && args[args.length - 1] instanceof Long) {
                            try {
                                symbols.dispatchBlurRegionsMethod.invoke(vri, regions, args[args.length - 1]);
                            } catch (Throwable ignored) {
                            }
                            return null;
                        }
                        if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
                        if ("equals".equals(method.getName())) return proxy == args[0];
                        if ("toString".equals(method.getName())) return "arc-volume-blur";
                        return null;
                    }
            );
            symbols.registerRtFrameCallbackMethod.invoke(vri, cb);
        } catch (Throwable t) {
            logger.w("volume-capsule: cross-window blur failed", t);
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        if (!computeFrame()) return;
        float a = frameAlpha;
        boolean useGlass = glassSupported && config.blurRadiusDp > 0;
        trackPaint.setColor(useGlass ? 0x8C1C1C1E : 0xE61C1C1E);
        trackPaint.setAlpha((int) ((useGlass ? 0x8C : 0xE6) * a));
        c.drawRoundRect(rect, frameRadius, frameRadius, trackPaint);

        capsulePath.reset();
        capsulePath.addRoundRect(rect, frameRadius, frameRadius, Path.Direction.CW);
        float f = CapsuleGeometry.clamp01(fill.x);
        float fillTop = rect.bottom - rect.height() * f;
        c.save();
        c.clipPath(capsulePath);
        fillPaint.setAlpha((int) (255 * a));
        c.drawRect(rect.left, fillTop, rect.right, rect.bottom, fillPaint);

        float ia = CapsuleGeometry.clamp01((expand.x - 0.45f) / 0.55f) * a;
        if (ia > 0.01f) {
            float size = 19f * density * (0.8f + 0.2f * CapsuleGeometry.clamp01(expand.x));
            float cx = rect.centerX();
            float cy = rect.bottom - 24f * density;
            glyphPainter.build(glyphKind, cx, cy, size);
            c.save();
            c.clipRect(rect.left, rect.top, rect.right, fillTop);
            glyphPainter.draw(c, glyphKind, cx, cy, size, 0xB3FFFFFF, ia, muted, glyphLevel);
            c.restore();
            c.save();
            c.clipRect(rect.left, fillTop, rect.right, rect.bottom);
            glyphPainter.draw(c, glyphKind, cx, cy, size, 0xFF8A8A8E, ia, muted, glyphLevel);
            c.restore();
        }
        c.restore();

        rimMatrix.setScale(1f, rect.height());
        rimMatrix.postTranslate(0f, rect.top);
        rimGradient.setLocalMatrix(rimMatrix);
        rimPaint.setAlpha((int) (255 * a));
        float halfStroke = rimPaint.getStrokeWidth() / 2f;
        c.drawRoundRect(
                rect.left + halfStroke, rect.top + halfStroke,
                rect.right - halfStroke, rect.bottom - halfStroke,
                frameRadius - halfStroke, frameRadius - halfStroke,
                rimPaint
        );
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                if (presence.t == 0f || !anchor()) return false;
                CapsuleGeometry.FrameRect frame = CapsuleGeometry.computeFrame(
                        expand.x, 1f, pop.x, stretch.x,
                        ax0, ax1, ay, heightPx, wThin, wExp, density, getWidth(), onRight
                );
                outside = CapsuleGeometry.isOutsideHitBox(
                        e.getX(), e.getY(),
                        frame.left, frame.top, frame.right, frame.bottom,
                        ax0, wExp, 16f * density
                );
                if (outside) return true;
                tracking = true;
                removeCallbacks(collapseTask);
                expand.t = 1f;
                downY = e.getY();
                downFill = CapsuleGeometry.clamp01(fill.x);
                fill.snap(downFill);
                atEdge = downFill <= 0f || downFill >= 1f;
                reschedule();
                kick();
                return true;
            }
            case MotionEvent.ACTION_MOVE -> {
                if (outside || !tracking) return true;
                float f = downFill + (downY - e.getY()) / heightPx;
                float over = 0f;
                if (f > 1f) {
                    over = (f - 1f) * heightPx;
                    f = 1f;
                } else if (f < 0f) {
                    over = f * heightPx;
                    f = 0f;
                }
                fill.snap(f);
                stretch.snap(CapsuleGeometry.computeRubberBand(over, 30f * density));
                boolean edge = f <= 0f || f >= 1f;
                if (edge && !atEdge) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                atEdge = edge;
                sendLevel(f);
                reschedule();
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (outside) {
                    outside = false;
                    if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                        try {
                            XposedHelpers.callMethod(dlg, "dismissH", 1);
                        } catch (Throwable ignored) {
                        }
                    }
                    return true;
                }
                tracking = false;
                stretch.t = 0f;
                syncLevel(true);
                postDelayed(collapseTask, config.collapseDelayMs);
                reschedule();
                kick();
                return true;
            }
            default -> {
                return true;
            }
        }
    }

    private void sendLevel(float f) {
        try {
            Object row = XposedHelpers.callMethod(dlg, "getActiveRow");
            Object ss = XposedHelpers.getObjectField(row, "ss");
            int min = XposedHelpers.getIntField(ss, "levelMin");
            int max = XposedHelpers.getIntField(ss, "levelMax");
            int level = min + Math.round(f * (max - min));
            if (level == lastSent) return;
            lastSent = level;
            glyphLevel = (level - min) / (float) Math.max(1, max - min);
            muted = false;
            if (symbols.controllerField == null) return;
            Object ctl = symbols.controllerField.get(dlg);
            if (ctl != null) {
                XposedHelpers.callMethod(ctl, "setStreamVolume", XposedHelpers.getIntField(row, "stream"), level);
            }
        } catch (Throwable t) {
            logger.w("volume-capsule: failed to set stream volume", t);
        }
    }

    private void reschedule() {
        try {
            XposedHelpers.callMethod(dlg, "rescheduleTimeoutH");
        } catch (Throwable ignored) {
        }
    }
}
