package dev.novacain.arc.gravity.hooks;

import android.app.Activity;
import android.view.MotionEvent;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;

/**
 * Installs Xposed hooks in Launcher3 for Home Screen Gravity.
 */
public final class GravityHooks {
    private final GravityController controller;
    private final ArcLogger logger;

    public GravityHooks(GravityController controller, ArcLogger logger) {
        this.controller = controller;
        this.logger = logger;
    }

    public void install(ClassLoader classLoader) {
        Class<?> launcherClass = XposedHelpers.findClassIfExists("com.android.launcher3.Launcher", classLoader);
        Class<?> dragLayerClass = XposedHelpers.findClassIfExists("com.android.launcher3.dragndrop.DragLayer", classLoader);
        Class<?> stateClass = XposedHelpers.findClassIfExists("com.android.launcher3.LauncherState", classLoader);
        if (launcherClass == null || dragLayerClass == null) {
            logger.w("Home screen gravity targets not found in Launcher", null);
            return;
        }
        if (stateClass != null) {
            controller.setNormalState(XposedHelpers.getStaticObjectField(stateClass, "NORMAL"));
        }

        XposedBridge.hookAllMethods(launcherClass, "onResume", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                controller.onLauncherResume((Activity) param.thisObject);
            }
        });

        XposedBridge.hookAllMethods(launcherClass, "onPause", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                controller.onLauncherPause();
            }
        });

        XposedBridge.hookAllMethods(launcherClass, "onNewIntent", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                controller.onLauncherNewIntent();
            }
        });

        XposedBridge.hookAllMethods(dragLayerClass, "dispatchTouchEvent", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!controller.isActive() || param.args.length == 0 || !(param.args[0] instanceof MotionEvent event)) {
                    return;
                }
                try {
                    controller.onTouchEvent(event);
                } catch (Throwable t) {
                    logger.w("Home screen gravity touch failed", t);
                }
                param.setResult(true);
            }
        });

        logger.i("Home screen gravity hooked");
    }
}
