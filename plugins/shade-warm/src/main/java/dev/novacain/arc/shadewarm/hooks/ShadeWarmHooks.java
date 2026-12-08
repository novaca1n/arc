package dev.novacain.arc.shadewarm.hooks;

import android.view.MotionEvent;
import android.view.View;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;

import java.lang.ref.WeakReference;

import dev.novacain.arc.shadewarm.logic.ShadeWarmStateMachine;
import dev.novacain.arc.shadewarm.prefs.ShadeWarmConfig;

/**
 * Hooks {@code NotificationShadeWindowControllerImpl.attach} and {@code PhoneStatusBarView.onTouchEvent}
 * to pre-warm {@code mWindowRootView} visibility on {@code ACTION_DOWN}.
 */
public final class ShadeWarmHooks {
    private final ShadeWarmStateMachine stateMachine = new ShadeWarmStateMachine();
    private final ArcLogger logger;
    private volatile ShadeWarmConfig config;
    private WeakReference<Object> controllerRef = new WeakReference<>(null);

    public ShadeWarmHooks(ShadeWarmConfig initialConfig, ArcLogger logger) {
        this.config = initialConfig;
        this.logger = logger;
    }

    public void updateConfig(ShadeWarmConfig newConfig) {
        this.config = newConfig;
    }

    public void install(ClassLoader classLoader) {
        Class<?> controllerClass = XposedHelpers.findClassIfExists(
                "com.android.systemui.shade.NotificationShadeWindowControllerImpl",
                classLoader
        );
        Class<?> statusBarClass = XposedHelpers.findClassIfExists(
                "com.android.systemui.statusbar.phone.PhoneStatusBarView",
                classLoader
        );
        if (controllerClass == null || statusBarClass == null) {
            logger.w("Shade warm-up targets not found in SystemUI", null);
            return;
        }

        XposedBridge.hookAllMethods(controllerClass, "attach", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                controllerRef = new WeakReference<>(param.thisObject);
            }
        });

        XposedBridge.hookAllMethods(statusBarClass, "onTouchEvent", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args.length == 0 || !(param.args[0] instanceof MotionEvent event)) return;
                int action = event.getActionMasked();
                try {
                    if (action == MotionEvent.ACTION_DOWN) {
                        warm();
                    } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        cool((View) param.thisObject);
                    }
                } catch (Throwable t) {
                    logger.w("Shade warm-up touch failed", t);
                }
            }
        });

        logger.i("Shade warm-up hooked");
    }

    private View windowRootView() {
        Object controller = controllerRef.get();
        return controller != null ? (View) XposedHelpers.getObjectField(controller, "mWindowRootView") : null;
    }

    private void warm() {
        View root = windowRootView();
        boolean rootPresent = root != null;
        boolean alreadyVisible = rootPresent && root.getVisibility() == View.VISIBLE;
        if (stateMachine.onTouchDown(config.enabled, rootPresent, alreadyVisible)) {
            root.setVisibility(View.VISIBLE);
        }
    }

    private void cool(View statusBarView) {
        if (!stateMachine.onTouchUpOrCancel()) return;
        statusBarView.postDelayed(() -> {
            Object controller = controllerRef.get();
            if (controller == null) return;
            try {
                Object state = XposedHelpers.getObjectField(controller, "mCurrentState");
                boolean panelVisible = XposedHelpers.getBooleanField(state, "panelVisible");
                if (ShadeWarmStateMachine.shouldApplyCoolReset(true, panelVisible)) {
                    XposedHelpers.callMethod(controller, "apply", state);
                }
            } catch (Throwable t) {
                logger.w("Shade warm-up reset failed", t);
            }
        }, ShadeWarmStateMachine.COOL_DELAY_MS);
    }
}
