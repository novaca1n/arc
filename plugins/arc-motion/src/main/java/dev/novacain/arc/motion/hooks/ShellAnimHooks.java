package dev.novacain.arc.motion.hooks;

import android.view.View;
import android.view.animation.Animation;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;

import dev.novacain.arc.motion.prefs.MotionConfig;
import dev.novacain.arc.motion.surfaces.ColorShadeController;
import dev.novacain.arc.motion.symbols.MotionSymbols;

/**
 * SystemUI (`com.android.systemui`) hooks for WM Shell window transitions,
 * notification shade motion, and read-only keyguard transition state tracking.
 */
public final class ShellAnimHooks {
    private final MotionSymbols symbols;
    private final ColorShadeController shadeController;
    private final ArcLogger logger;
    private volatile MotionConfig config;

    public ShellAnimHooks(
            MotionConfig initialConfig,
            MotionSymbols symbols,
            ColorShadeController shadeController,
            ArcLogger logger
    ) {
        this.config = initialConfig;
        this.symbols = symbols;
        this.shadeController = shadeController;
        this.logger = logger;
    }

    public void updateConfig(MotionConfig updated) {
        this.config = updated;
        shadeController.updateConfig(updated);
    }

    public void install(ClassLoader loader) {
        hookTransitionAnimation();
        hookShadePanel(loader);
        hookKeyguardState(loader);
        if (logger != null) logger.i("arc-motion: SystemUI shell & shade hooks installed");
    }

    private void hookTransitionAnimation() {
        Class<?> ta = symbols.resolveClass(MotionSymbols.TRANSITION_ANIMATION, ShellAnimHooks.class.getClassLoader());
        if (ta == null) return;
        XposedHelpers.findAndHookMethod(ta, "loadDefaultAnimationAttr", int.class, boolean.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                try {
                    MotionConfig cfg = config;
                    if (MotionConfig.IN_NATIVE.equals(cfg.inApp)) return;
                    Animation an = ShellAnims.create(cfg.inApp, (Integer) p.args[0], cfg.inAppSpeed, symbols);
                    if (an != null) p.setResult(an);
                } catch (Throwable t) {
                    if (logger != null) logger.w("arc-motion: WM Shell transition hook failed", t);
                }
            }
        });
    }

    private void hookShadePanel(ClassLoader loader) {
        Class<?> pv = symbols.resolveClass(MotionSymbols.NOTIFICATION_PANEL_VIEW, loader);
        if (pv != null) {
            XposedBridge.hookAllConstructors(pv, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    if (p.thisObject instanceof View panel) {
                        shadeController.setPanel(panel);
                    }
                }
            });
        }
        Class<?> sm = symbols.resolveClass(MotionSymbols.SHADE_EXPANSION_MGR, loader);
        if (sm != null) {
            XposedBridge.hookAllMethods(sm, "onPanelExpansionChanged", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    if (p.args.length > 0 && p.args[0] instanceof Float fraction) {
                        shadeController.onPanelExpansionChanged(fraction);
                    }
                }
            });
        }
    }

    private void hookKeyguardState(ClassLoader loader) {
        Class<?> repo = symbols.resolveClass(MotionSymbols.KEYGUARD_TRANSITION_REPO, loader);
        if (repo != null) {
            XposedBridge.hookAllMethods(repo, "emitTransition", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    if (p.args.length == 0 || p.args[0] == null) return;
                    try {
                        String to = String.valueOf(XposedHelpers.callMethod(p.args[0], "getTo"));
                        String state = String.valueOf(XposedHelpers.callMethod(p.args[0], "getTransitionState"));
                        shadeController.onKeyguardTransition(to, state);
                    } catch (Throwable ignored) {
                    }
                }
            });
        }
        Class<?> widgets = symbols.resolveClass(MotionSymbols.NT_WIDGET_CONTAINER, loader);
        if (widgets != null) {
            XposedBridge.hookAllMethods(widgets, "onAttachedToWindow", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    if (p.thisObject instanceof View view) {
                        shadeController.onWidgetContainerAttached(view);
                    }
                }
            });
        }
    }
}
