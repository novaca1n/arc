package dev.novacain.arc.nav.hooks;

import android.animation.ArgbEvaluator;
import android.content.Context;
import android.graphics.Paint;
import android.view.View;
import android.view.ViewGroup;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import dev.novacain.arc.nav.logic.NavStyleMath;
import dev.novacain.arc.nav.prefs.NavConfig;

/**
 * Hooks SystemUI's {@code NavigationHandle} to apply gesture bar width, thickness, opacity, and palette.
 * Reuses a single {@link ArgbEvaluator} instance across all frames without allocations.
 */
public final class SystemUiNavHooks {
    private static final String TAG_ORIG_RADIUS = "arcNavOrigRadius";
    private static final String TAG_ORIG_WIDTH = "arcNavOrigWidth";
    private static final String TAG_DARK_INTENSITY = "arcNavDark";

    private static final ArgbEvaluator EVAL = new ArgbEvaluator();
    private final List<WeakReference<View>> handles = new ArrayList<>();
    private final ArcLogger logger;
    private volatile NavConfig config;

    public SystemUiNavHooks(NavConfig initialConfig, ArcLogger logger) {
        this.config = initialConfig;
        this.logger = logger;
    }

    public void install(ClassLoader classLoader) {
        Class<?> handleClass = XposedHelpers.findClassIfExists(
                "com.android.systemui.navigationbar.gestural.NavigationHandle",
                classLoader
        );
        if (handleClass == null) {
            logger.w("NavigationHandle not found in SystemUI", null);
            return;
        }

        XposedBridge.hookAllConstructors(handleClass, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                View view = (View) param.thisObject;
                synchronized (handles) {
                    handles.add(new WeakReference<>(view));
                }
                XposedHelpers.setAdditionalInstanceField(
                        view, TAG_ORIG_RADIUS, XposedHelpers.getFloatField(view, "mRadius"));
                ViewGroup.LayoutParams lp = view.getLayoutParams();
                if (lp != null) {
                    XposedHelpers.setAdditionalInstanceField(view, TAG_ORIG_WIDTH, lp.width);
                }
                view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override
                    public void onViewAttachedToWindow(View attached) {
                        refresh(attached);
                    }

                    @Override
                    public void onViewDetachedFromWindow(View detached) {}
                });
            }
        });

        XposedBridge.hookAllMethods(handleClass, "setDarkIntensity", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                View view = (View) param.thisObject;
                float dark = (Float) param.args[0];
                XposedHelpers.setAdditionalInstanceField(view, TAG_DARK_INTENSITY, dark);
                NavConfig cfg = config;
                if (!cfg.usesCustomColor()) return;

                Paint paint = (Paint) XposedHelpers.getObjectField(view, "mPaint");
                int targetColor = paletteColor(view.getContext(), cfg.color, dark);
                if (paint.getColor() != targetColor) {
                    paint.setColor(targetColor);
                    view.invalidate();
                }
                param.setResult(null);
            }
        });

        logger.i("SystemUI NavigationHandle hooked");
    }

    public void updateConfig(NavConfig newConfig) {
        this.config = newConfig;
        synchronized (handles) {
            Iterator<WeakReference<View>> it = handles.iterator();
            while (it.hasNext()) {
                View view = it.next().get();
                if (view == null) {
                    it.remove();
                } else {
                    view.post(() -> refresh(view));
                }
            }
        }
    }

    private void refresh(View view) {
        try {
            NavConfig cfg = config;
            Context ctx = view.getContext();
            float density = ctx.getResources().getDisplayMetrics().density;

            Float origRadius = (Float) XposedHelpers.getAdditionalInstanceField(view, TAG_ORIG_RADIUS);
            float targetRadius = NavStyleMath.resolveSystemUiRadiusPx(cfg, density, origRadius);
            XposedHelpers.setFloatField(view, "mRadius", targetRadius);

            ViewGroup.LayoutParams lp = view.getLayoutParams();
            if (lp != null) {
                Integer origWidth = (Integer) XposedHelpers.getAdditionalInstanceField(view, TAG_ORIG_WIDTH);
                if (origWidth == null) {
                    origWidth = lp.width;
                    XposedHelpers.setAdditionalInstanceField(view, TAG_ORIG_WIDTH, origWidth);
                }
                int targetWidth = NavStyleMath.resolveSystemUiWidthPx(cfg, density, origWidth);
                if (lp.width != targetWidth) {
                    lp.width = targetWidth;
                    view.setLayoutParams(lp);
                }
            }

            view.setAlpha(NavStyleMath.resolveSystemUiAlpha(cfg));

            Float dark = (Float) XposedHelpers.getAdditionalInstanceField(view, TAG_DARK_INTENSITY);
            if (dark != null) {
                Paint paint = (Paint) XposedHelpers.getObjectField(view, "mPaint");
                if (cfg.usesCustomColor()) {
                    paint.setColor(paletteColor(ctx, cfg.color, dark));
                } else {
                    int light = XposedHelpers.getIntField(view, "mLightColor");
                    int deep = XposedHelpers.getIntField(view, "mDarkColor");
                    paint.setColor((Integer) EVAL.evaluate(NavStyleMath.clampUnit(dark), light, deep));
                }
            }
            view.invalidate();
        } catch (Throwable t) {
            logger.w("NavigationHandle refresh failed", t);
        }
    }

    static int paletteColor(Context ctx, String palette, float darkIntensity) {
        int light;
        int deep;
        if (NavConfig.PALETTE_A2.equals(palette)) {
            light = ctx.getColor(android.R.color.system_accent2_200);
            deep = ctx.getColor(android.R.color.system_accent2_700);
        } else if (NavConfig.PALETTE_A3.equals(palette)) {
            light = ctx.getColor(android.R.color.system_accent3_200);
            deep = ctx.getColor(android.R.color.system_accent3_700);
        } else {
            light = ctx.getColor(android.R.color.system_accent1_200);
            deep = ctx.getColor(android.R.color.system_accent1_700);
        }
        return (Integer) EVAL.evaluate(NavStyleMath.clampUnit(darkIntensity), light, deep);
    }
}
