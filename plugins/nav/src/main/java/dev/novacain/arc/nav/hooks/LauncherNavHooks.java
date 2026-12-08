package dev.novacain.arc.nav.hooks;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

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
 * Hooks Launcher3 {@code StashedHandleViewController.init} (taskbar draws the gesture bar on Galaga).
 */
public final class LauncherNavHooks {
    private static final String TAG_ORIG_W = "arcNavOrigW";
    private static final String TAG_ORIG_H = "arcNavOrigH";
    private static final String TAG_ORIG_LIGHT = "arcNavOrigLight";
    private static final String TAG_ORIG_DARK = "arcNavOrigDark";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<WeakReference<Object>> controllers = new ArrayList<>();
    private final ArcLogger logger;
    private volatile NavConfig config;

    public LauncherNavHooks(NavConfig initialConfig, ArcLogger logger) {
        this.config = initialConfig;
        this.logger = logger;
    }

    public void install(ClassLoader classLoader) {
        Class<?> controllerClass = XposedHelpers.findClassIfExists(
                "com.android.launcher3.taskbar.StashedHandleViewController",
                classLoader
        );
        if (controllerClass == null) {
            logger.w("StashedHandleViewController not found in Launcher", null);
            return;
        }

        XposedBridge.hookAllMethods(controllerClass, "init", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Object controller = param.thisObject;
                View handleView = (View) XposedHelpers.getObjectField(controller, "mStashedHandleView");
                XposedHelpers.setAdditionalInstanceField(
                        controller, TAG_ORIG_W, XposedHelpers.getIntField(controller, "mStashedHandleWidth"));
                XposedHelpers.setAdditionalInstanceField(
                        controller, TAG_ORIG_H, XposedHelpers.getIntField(controller, "mStashedHandleHeight"));
                XposedHelpers.setAdditionalInstanceField(
                        handleView, TAG_ORIG_LIGHT, XposedHelpers.getIntField(handleView, "mStashedHandleLightColor"));
                XposedHelpers.setAdditionalInstanceField(
                        handleView, TAG_ORIG_DARK, XposedHelpers.getIntField(handleView, "mStashedHandleDarkColor"));
                synchronized (controllers) {
                    controllers.add(new WeakReference<>(controller));
                }
                apply(controller);
            }
        });

        logger.i("Launcher StashedHandleViewController hooked");
    }

    public void updateConfig(NavConfig newConfig) {
        this.config = newConfig;
        synchronized (controllers) {
            Iterator<WeakReference<Object>> it = controllers.iterator();
            while (it.hasNext()) {
                Object controller = it.next().get();
                if (controller == null) {
                    it.remove();
                } else {
                    mainHandler.post(() -> apply(controller));
                }
            }
        }
    }

    private void apply(Object controller) {
        try {
            NavConfig cfg = config;
            View handleView = (View) XposedHelpers.getObjectField(controller, "mStashedHandleView");
            Context ctx = handleView.getContext();
            float density = ctx.getResources().getDisplayMetrics().density;

            int origW = (Integer) XposedHelpers.getAdditionalInstanceField(controller, TAG_ORIG_W);
            int origH = (Integer) XposedHelpers.getAdditionalInstanceField(controller, TAG_ORIG_H);
            XposedHelpers.setIntField(
                    controller, "mStashedHandleWidth", NavStyleMath.resolveLauncherWidthPx(cfg, density, origW));
            XposedHelpers.setIntField(
                    controller, "mStashedHandleHeight", NavStyleMath.resolveLauncherHeightPx(cfg, density, origH));

            int origLight = (Integer) XposedHelpers.getAdditionalInstanceField(handleView, TAG_ORIG_LIGHT);
            int origDark = (Integer) XposedHelpers.getAdditionalInstanceField(handleView, TAG_ORIG_DARK);
            int customLight = cfg.usesCustomColor()
                    ? SystemUiNavHooks.paletteColor(ctx, cfg.color, 0f)
                    : origLight;
            int customDark = cfg.usesCustomColor()
                    ? SystemUiNavHooks.paletteColor(ctx, cfg.color, 1f)
                    : origDark;

            int finalLight = NavStyleMath.resolveLauncherHandleColor(cfg, origLight, customLight);
            int finalDark = NavStyleMath.resolveLauncherHandleColor(cfg, origDark, customDark);
            XposedHelpers.setIntField(handleView, "mStashedHandleLightColor", finalLight);
            XposedHelpers.setIntField(handleView, "mStashedHandleDarkColor", finalDark);

            Object isRegionDark = XposedHelpers.getObjectField(handleView, "mIsRegionDark");
            if (isRegionDark instanceof Boolean) {
                handleView.setBackgroundColor((Boolean) isRegionDark ? finalLight : finalDark);
            }
            handleView.invalidateOutline();
            handleView.invalidate();
        } catch (Throwable t) {
            logger.w("Launcher gesture bar apply failed", t);
        }
    }
}
