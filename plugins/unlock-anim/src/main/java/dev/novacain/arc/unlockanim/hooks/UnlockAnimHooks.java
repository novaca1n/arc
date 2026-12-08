package dev.novacain.arc.unlockanim.hooks;

import android.graphics.Matrix;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;

import java.lang.ref.WeakReference;

import dev.novacain.arc.unlockanim.logic.UnlockAnimEngine;
import dev.novacain.arc.unlockanim.prefs.UnlockAnimConfig;

/**
 * Hooks SystemUI keyguard transitions, shade expansion, and {@code NTWidgetContainer}
 * to drive the unlock animation via {@code setAnimationMatrix} and {@code setTransitionAlpha}.
 */
public final class UnlockAnimHooks {
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Matrix matrix = new Matrix();
    private final UnlockAnimEngine engine = new UnlockAnimEngine();
    private final ArcLogger logger;

    private volatile UnlockAnimConfig config;
    private WeakReference<View> clockRef = new WeakReference<>(null);
    private WeakReference<View> widgetsRef = new WeakReference<>(null);
    private boolean moved;

    public UnlockAnimHooks(UnlockAnimConfig initialConfig, ArcLogger logger) {
        this.config = initialConfig;
        this.logger = logger;
    }

    public void updateConfig(UnlockAnimConfig newConfig) {
        this.config = newConfig;
        mainHandler.post(this::render);
    }

    public void install(ClassLoader classLoader) {
        Class<?> repoClass = XposedHelpers.findClassIfExists(
                "com.android.systemui.keyguard.data.repository.KeyguardTransitionRepositoryImpl",
                classLoader
        );
        if (repoClass == null) {
            logger.w("KeyguardTransitionRepositoryImpl not found in SystemUI", null);
            return;
        }

        XposedBridge.hookAllMethods(repoClass, "emitTransition", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    Object step = param.args[0];
                    String from = String.valueOf(XposedHelpers.callMethod(step, "getFrom"));
                    String to = String.valueOf(XposedHelpers.callMethod(step, "getTo"));
                    float value = (Float) XposedHelpers.callMethod(step, "getValue");
                    String state = String.valueOf(XposedHelpers.callMethod(step, "getTransitionState"));
                    engine.onKeyguardTransition(from, to, value, state);
                    mainHandler.post(UnlockAnimHooks.this::render);
                } catch (Throwable t) {
                    logger.w("Unlock transition step failed", t);
                }
            }
        });

        Class<?> shadeMgrClass = XposedHelpers.findClassIfExists(
                "com.android.systemui.shade.ShadeExpansionStateManager",
                classLoader
        );
        if (shadeMgrClass != null) {
            XposedBridge.hookAllMethods(shadeMgrClass, "onPanelExpansionChanged", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    float fraction = (Float) param.args[0];
                    if (engine.onPanelExpansionChanged(fraction)) {
                        mainHandler.post(UnlockAnimHooks.this::render);
                    }
                }
            });
        }

        Class<?> widgetsClass = XposedHelpers.findClassIfExists(
                "com.nothing.systemui.widget.NTWidgetContainer",
                classLoader
        );
        if (widgetsClass != null) {
            XposedBridge.hookAllMethods(widgetsClass, "onAttachedToWindow", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    widgetsRef = new WeakReference<>((View) param.thisObject);
                    clockRef = new WeakReference<>(null);
                }
            });
        }

        logger.i("iOS-style unlock animation hooked");
    }

    private void render() {
        View clock = resolveClockView();
        View widgets = widgetsRef.get();
        View metricSource = clock != null ? clock : widgets;
        if (metricSource == null) return;

        float screenHeight = metricSource.getResources().getDisplayMetrics().heightPixels;
        UnlockAnimEngine.FrameTransform frame = engine.evaluate(config, screenHeight);
        if (!frame.active) {
            if (moved) {
                reset(clock);
                reset(widgets);
                moved = false;
            }
            return;
        }
        moved = true;
        applyTransform(clock, frame.clockScale, frame.clockTranslateYPx, frame.alpha);
        applyTransform(widgets, frame.widgetsScale, frame.widgetsTranslateYPx, frame.alpha);
    }

    private void applyTransform(View view, float scale, float translateYPx, float alpha) {
        if (view == null) return;
        matrix.reset();
        matrix.postScale(scale, scale, view.getWidth() / 2f, 0f);
        matrix.postTranslate(0f, translateYPx);
        view.setAnimationMatrix(matrix);
        view.setTransitionAlpha(alpha);
    }

    private static void reset(View view) {
        if (view == null) return;
        view.setAnimationMatrix(null);
        view.setTransitionAlpha(1f);
    }

    private View resolveClockView() {
        View cached = clockRef.get();
        if (cached != null && cached.isAttachedToWindow()) return cached;
        View widgets = widgetsRef.get();
        if (widgets == null) return null;
        View root = widgets.getRootView();
        if (root == null) return null;
        int id = root.getResources().getIdentifier("lockscreen_clock_view", "id", root.getContext().getPackageName());
        View found = id != 0 ? root.findViewById(id) : null;
        clockRef = new WeakReference<>(found);
        return found;
    }
}
