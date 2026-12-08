package dev.novacain.arc.motion.surfaces;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.PathInterpolator;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.services.BlurService;
import com.novacain.arc.sdk.services.BlurSpec;
import com.novacain.arc.sdk.services.LiquidState;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;

import dev.novacain.arc.motion.pipeline.MotionFramePipeline;
import dev.novacain.arc.motion.prefs.MotionConfig;
import dev.novacain.arc.motion.symbols.MotionSymbols;

/**
 * Launcher home-blur proxy (4x workspace downscale against 1.1s GPU stall) and
 * ColorOS icon press feedback. Integrates with {@link BlurService} and {@link LiquidState}.
 */
public final class MotionSurfaces {
    private static final int PRESS_TAG = 0x7e4e5402;

    private final MotionFramePipeline pipeline;
    private final MotionSymbols symbols;
    private final BlurService blurService;
    private final LiquidState liquidState;
    private final ArcLogger logger;

    private WeakReference<Activity> launcher = new WeakReference<>(null);
    private WeakReference<View> wsRef = new WeakReference<>(null);
    private WeakReference<View> hsRef = new WeakReference<>(null);
    private WeakReference<Object> allRef = new WeakReference<>(null);
    private Field progressField;
    private Field iconField;
    private boolean iconFieldResolved;

    public MotionSurfaces(
            MotionFramePipeline pipeline,
            MotionSymbols symbols,
            BlurService blurService,
            LiquidState liquidState,
            ArcLogger logger
    ) {
        this.pipeline = pipeline;
        this.symbols = symbols;
        this.blurService = blurService;
        this.liquidState = liquidState;
        this.logger = logger;
    }

    public void installLauncher(ClassLoader loader) {
        Class<?> l = symbols.resolveClass(MotionSymbols.LAUNCHER, loader);
        if (l != null) {
            XposedBridge.hookAllMethods(l, "onResume", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    Activity a = (Activity) p.thisObject;
                    if (launcher.get() == a) return;
                    launcher = new WeakReference<>(a);
                    wsRef = new WeakReference<>(null);
                    View root = a.getWindow().getDecorView();
                    root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                        @Override
                        public boolean onPreDraw() {
                            try {
                                homeBlur(a);
                            } catch (Throwable t) {
                                if (logger != null) logger.w("arc-motion: home blur failed", t);
                                root.getViewTreeObserver().removeOnPreDrawListener(this);
                            }
                            return true;
                        }
                    });
                }
            });
        }
        Class<?> bubble = symbols.resolveClass(MotionSymbols.BUBBLE_TEXT_VIEW, loader);
        if (bubble != null) {
            XposedBridge.hookAllMethods(bubble, "onTouchEvent", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    View v = (View) p.thisObject;
                    int action = ((MotionEvent) p.args[0]).getActionMasked();
                    if (action == MotionEvent.ACTION_DOWN) press(v, true);
                    else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) press(v, false);
                }
            });
        }
        if (logger != null) logger.i("arc-motion: launcher blur & icon press hooks installed");
    }

    private void press(View v, boolean down) {
        MotionConfig pr = pipeline.config();
        Object prev = v.getTag(PRESS_TAG);
        if (prev instanceof ValueAnimator va) va.cancel();
        if (!pr.iconPress && !down && v.getScaleX() == 1f) return;
        if (!pr.iconPress && down) return;
        float from = (1f - v.getScaleX()) / 0.15f;
        float to = down ? 1f : 0f;
        ValueAnimator va = ValueAnimator.ofFloat(Math.max(0f, Math.min(1f, from)), to);
        va.setDuration(Math.round(200 * Math.abs(to - from)) + 1L);
        va.setInterpolator(new PathInterpolator(0.4f, 0f, 0.2f, 1f));
        Object icon = resolveIconDrawable(v);
        va.addUpdateListener(an -> {
            float k = (Float) an.getAnimatedValue();
            float s = 1f - 0.15f * k;
            v.setPivotX(v.getWidth() / 2f);
            v.setPivotY(v.getHeight() / 2f);
            v.setScaleX(s);
            v.setScaleY(s);
            if (icon instanceof Drawable drawable) {
                drawable.setColorFilter(k <= 0.001f ? null
                        : new PorterDuffColorFilter(Color.argb(Math.round(0.4f * 255 * k), 0, 0, 0),
                        PorterDuff.Mode.SRC_ATOP));
            }
        });
        v.setTag(PRESS_TAG, va);
        va.start();
    }

    private Object resolveIconDrawable(View v) {
        if (!iconFieldResolved) {
            iconFieldResolved = true;
            iconField = MotionSymbols.findFieldInHierarchy(v.getClass(), "mIcon");
        }
        if (iconField == null) return null;
        try {
            return iconField.get(v);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void homeBlur(Activity a) throws Exception {
        MotionConfig pr = pipeline.config();
        View ws = wsRef.get();
        if (ws == null) {
            ws = (View) XposedHelpers.callMethod(a, "getWorkspace");
            wsRef = new WeakReference<>(ws);
            hsRef = new WeakReference<>((View) XposedHelpers.callMethod(a, "getHotseat"));
            Object all = XposedHelpers.callMethod(a, "getAllAppsController");
            allRef = new WeakReference<>(all);
            if (all != null) {
                progressField = MotionSymbols.findFieldInHierarchy(all.getClass(), "mProgress");
            }
        }
        if (ws == null) return;
        View hs = hsRef.get();
        float k = 0f;
        boolean liquidActive = liquidState != null && liquidState.isActive(LiquidState.DEFAULT_SCOPE);
        if (pr.homeBlur > 0f && !liquidActive) {
            float home = Math.max(0.7f, Math.min(0.99f, pr.homeScale));
            k = Math.max(k, (1f - ws.getScaleX()) / (1f - home));
            Object all = allRef.get();
            if (all != null && progressField != null) {
                k = Math.max(k, 1f - progressField.getFloat(all));
            }
        }
        k = Math.max(0f, Math.min(1f, k));
        BlurProxy proxy = BlurProxy.of(ws, hs, blurService);
        if (proxy == null) return;
        if (k < 0.01f) {
            if (proxy.getVisibility() != View.GONE) {
                proxy.setVisibility(View.GONE);
                ws.setTransitionAlpha(1f);
                if (hs != null) hs.setTransitionAlpha(1f);
            }
            return;
        }
        int radius = Math.round(pr.homeBlur * a.getResources().getDisplayMetrics().density);
        if (proxy.getVisibility() != View.VISIBLE) {
            proxy.setRadius(radius);
            proxy.setVisibility(View.VISIBLE);
            proxy.invalidate();
        } else if (proxy.radius != radius) {
            proxy.setRadius(radius);
        }
        proxy.follow(ws);
        float x = Math.min(1f, k * 1.6f);
        float blurA = x * x * (3f - 2f * x);
        proxy.setAlpha(blurA);
        ws.setTransitionAlpha(1f - blurA);
        if (hs != null) hs.setTransitionAlpha(1f - blurA);
    }

    /**
     * 4x downscaled workspace + hotseat copy for {@link RenderEffect} blur (avoids 1.1s GPU stall).
     */
    public static final class BlurProxy extends View {
        public static final int Q = 4;
        private static WeakReference<BlurProxy> current = new WeakReference<>(null);
        private final WeakReference<View> ws;
        private final WeakReference<View> hs;
        private final BlurService blurService;
        int radius = -1;

        private BlurProxy(View ws, View hs, BlurService blurService) {
            super(ws.getContext());
            this.ws = new WeakReference<>(ws);
            this.hs = new WeakReference<>(hs);
            this.blurService = blurService;
            setVisibility(GONE);
            setWillNotDraw(false);
            setPivotX(0f);
            setPivotY(0f);
        }

        static BlurProxy of(View ws, View hs, BlurService blurService) {
            BlurProxy p = current.get();
            if (p != null && p.ws.get() == ws && p.getParent() != null) return p;
            if (!(ws.getParent() instanceof ViewGroup layer)) return null;
            p = new BlurProxy(ws, hs, blurService);
            int at = Math.max(layer.indexOfChild(ws),
                    hs != null && hs.getParent() == layer ? layer.indexOfChild(hs) : -1) + 1;
            layer.addView(p, at, new ViewGroup.LayoutParams(ws.getWidth(), ws.getHeight()));
            current = new WeakReference<>(p);
            return p;
        }

        void setRadius(int r) {
            radius = r;
            float q = Math.max(1f, r / (float) Q);
            if (blurService == null || !blurService.applyViewBlur(this, new BlurSpec(q, 0f, 0, 0f))) {
                setRenderEffect(RenderEffect.createBlurEffect(q, q, Shader.TileMode.CLAMP));
            }
        }

        void follow(View w) {
            if (getLeft() != 0 || getTop() != 0 || getWidth() != w.getWidth() || getHeight() != w.getHeight()) {
                layout(0, 0, w.getWidth(), w.getHeight());
            }
            float s = w.getScaleX();
            setScaleX(Q * s);
            setScaleY(Q * w.getScaleY());
            setTranslationX(w.getLeft() + w.getTranslationX() + w.getPivotX() * (1f - s) - getLeft());
            setTranslationY(w.getTop() + w.getTranslationY() + w.getPivotY() * (1f - w.getScaleY()) - getTop());
        }

        @Override
        protected void onDraw(Canvas c) {
            View w = ws.get();
            if (w == null) return;
            c.save();
            c.scale(1f / Q, 1f / Q);
            int sc = c.save();
            c.translate(-w.getScrollX(), -w.getScrollY());
            w.draw(c);
            c.restoreToCount(sc);
            View h = hs.get();
            if (h != null && h.getVisibility() == VISIBLE) {
                c.translate(h.getLeft() - w.getLeft() + h.getTranslationX() - w.getTranslationX(),
                        h.getTop() - w.getTop() + h.getTranslationY() - w.getTranslationY());
                c.translate(-h.getScrollX(), -h.getScrollY());
                h.draw(c);
            }
            c.restore();
        }
    }
}
