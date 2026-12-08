package dev.novacain.arc.volumecapsule.hooks;

import android.view.View;
import android.view.ViewPropertyAnimator;
import android.widget.SeekBar;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.services.SymbolResolver;

import java.util.WeakHashMap;

import dev.novacain.arc.volumecapsule.prefs.VolumeCapsuleConfig;
import dev.novacain.arc.volumecapsule.ui.VolumeCapsuleHud;

/**
 * Hooks SystemUI's `VolumeDialogImpl` and filters global `ViewPropertyAnimator.start` via `ThreadLocal<View>`.
 */
public final class VolumeCapsuleHooks {
    private final ThreadLocal<View> volShow = new ThreadLocal<>();
    private final ThreadLocal<View> volHide = new ThreadLocal<>();
    private final ThreadLocal<Boolean> wasShowing = new ThreadLocal<>();
    private final WeakHashMap<Object, Integer> lastLevel = new WeakHashMap<>();

    private final SymbolResolver symbolResolver;
    private final ArcLogger logger;
    private volatile VolumeCapsuleConfig config;
    private VolumeCapsuleSymbols symbols;

    public VolumeCapsuleHooks(
            SymbolResolver symbolResolver,
            ArcLogger logger,
            VolumeCapsuleConfig initialConfig
    ) {
        this.symbolResolver = symbolResolver;
        this.logger = logger;
        this.config = initialConfig;
    }

    public void updateConfig(VolumeCapsuleConfig updated) {
        this.config = updated;
        if (!updated.enabled && symbols != null) {
            VolumeCapsuleSymbols s = symbols;
            android.os.Looper mainLooper = android.os.Looper.getMainLooper();
            if (mainLooper != null && mainLooper != android.os.Looper.myLooper()) {
                new android.os.Handler(mainLooper).post(() -> VolumeCapsuleHud.detachActive(s));
            } else {
                VolumeCapsuleHud.detachActive(s);
            }
        }
    }

    public void install(ClassLoader classLoader) {
        symbols = VolumeCapsuleSymbols.resolve(symbolResolver, classLoader);
        if (!symbols.canHookDialog()) {
            logger.w("volume-capsule: missing VolumeDialogImpl symbols (" + symbolResolver.missingSymbols() + "), skipping", null);
            return;
        }

        if (XposedBridge.hookAllMethods(symbols.volumeDialogClass, "lambda$initDialog$4", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                VolumeCapsuleConfig cfg = config;
                if (!cfg.enabled) {
                    VolumeCapsuleHud.detach(p.thisObject, symbols);
                    return;
                }
                try {
                    View v = (View) symbols.dialogViewField.get(p.thisObject);
                    if (v == null) return;
                    if (VolumeCapsuleHud.show(p.thisObject, symbols, cfg, logger)) {
                        volShow.set(v);
                    }
                } catch (Throwable t) {
                    logger.w("volume-capsule: show listener failed", t);
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                volShow.remove();
            }
        }).isEmpty()) {
            logger.w("volume-capsule: lambda$initDialog$4 not found, degrading gracefully", null);
            return;
        }

        XposedBridge.hookAllMethods(symbols.volumeDialogClass, "dismissH", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                if (!config.enabled) return;
                try {
                    volHide.set((View) symbols.dialogViewField.get(p.thisObject));
                    VolumeCapsuleHud.hide();
                } catch (Throwable ignored) {
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                volHide.remove();
            }
        });

        XposedBridge.hookAllMethods(ViewPropertyAnimator.class, "start", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                View show = volShow.get();
                View hide = volHide.get();
                if (show == null && hide == null) return;
                if (!config.enabled) return;
                try {
                    ViewPropertyAnimator a = (ViewPropertyAnimator) p.thisObject;
                    Object v = symbols.animatorViewField.get(a);
                    if (v != null && v == show) {
                        View sv = (View) v;
                        sv.setTranslationX(0f);
                        sv.setAlpha(1f);
                        sv.setScaleX(1f);
                        sv.setScaleY(1f);
                        a.translationX(0f).alpha(1f).setDuration(1);
                    } else if (v != null && v == hide) {
                        View sv = (View) v;
                        a.translationX(sv.getTranslationX()).alpha(sv.getAlpha()).setDuration(420);
                    }
                } catch (Throwable ignored) {
                }
            }
        });

        XposedBridge.hookAllMethods(symbols.volumeDialogClass, "showH", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                if (!config.enabled) return;
                try {
                    if (symbols.showingField != null) {
                        wasShowing.set(symbols.showingField.getBoolean(p.thisObject));
                    }
                    Object dv = symbols.dialogViewField.get(p.thisObject);
                    if (dv instanceof View view) {
                        view.setTransitionAlpha(0f);
                    }
                } catch (Throwable ignored) {
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                boolean was = Boolean.TRUE.equals(wasShowing.get());
                wasShowing.remove();
                if (!config.enabled || p.args.length == 0 || !(p.args[0] instanceof Integer reason) || reason != 1) {
                    return;
                }
                try {
                    Object row = XposedHelpers.callMethod(p.thisObject, "getActiveRow");
                    SeekBar sb = (SeekBar) XposedHelpers.getObjectField(row, "slider");
                    if (sb == null) return;
                    Object ss = XposedHelpers.getObjectField(row, "ss");
                    int level = XposedHelpers.getIntField(ss, "level");
                    Integer prev = lastLevel.put(row, level);
                    boolean stuck = prev != null && prev == level;
                    boolean max = level >= XposedHelpers.getIntField(ss, "levelMax");
                    boolean min = level <= XposedHelpers.getIntField(ss, "levelMin");
                    if (was) {
                        VolumeCapsuleHud.press(p.thisObject, stuck && max, stuck && min);
                    }
                } catch (Throwable t) {
                    logger.w("volume-capsule: stretch handling failed", t);
                }
            }
        });

        XposedBridge.hookAllMethods(symbols.volumeDialogClass, "onStateChangedH", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                if (config.enabled) {
                    VolumeCapsuleHud.sync(p.thisObject);
                }
            }
        });

        logger.i("volume-capsule: SystemUI volume dialog hooked");
    }
}
