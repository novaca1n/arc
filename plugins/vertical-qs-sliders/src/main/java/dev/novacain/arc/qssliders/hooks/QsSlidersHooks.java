package dev.novacain.arc.qssliders.hooks;

import android.content.Context;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.services.LiquidState;
import com.novacain.arc.sdk.services.SymbolResolver;

import java.lang.ref.WeakReference;

import dev.novacain.arc.qssliders.logic.QsSymbols;
import dev.novacain.arc.qssliders.logic.SliderMath;
import dev.novacain.arc.qssliders.prefs.QsSlidersConfig;
import dev.novacain.arc.qssliders.ui.VerticalSliderView;

/**
 * SystemUI hooks for 1x2 vertical QS sliders and native brightness bar hiding.
 */
public final class QsSlidersHooks {
    private final SymbolResolver symbols;
    private final LiquidState liquidState;
    private final ArcLogger logger;
    private final Handler main = new Handler(Looper.getMainLooper());

    private volatile QsSlidersConfig config;
    private WeakReference<View> brightnessView = new WeakReference<>(null);
    private volatile boolean hideNative;
    private boolean observing;

    public QsSlidersHooks(
            SymbolResolver symbols,
            LiquidState liquidState,
            ArcLogger logger,
            QsSlidersConfig initialConfig
    ) {
        this.symbols = symbols;
        this.liquidState = liquidState;
        this.logger = logger;
        this.config = initialConfig;
    }

    public void install(ClassLoader cl) {
        hookTileView(cl);
        hookBottomSheet(cl);
        hookWorkspace(cl);
        hookQsPanel(cl);
        logger.i("vertical-qs-sliders hooks installed");
    }

    public void updateConfig(QsSlidersConfig updated) {
        this.config = updated;
        main.post(this::applyBrightnessVisibility);
    }

    private void hookTileView(ClassLoader cl) {
        Class<?> ex = symbols.resolveClass(QsSymbols.QS_PANEL_EX, cl, null);
        if (ex == null) return;
        XposedBridge.hookAllMethods(ex, "createTileView", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                if (!config.enabled) return;
                String spec = null;
                for (Object a : p.args) if (a instanceof String) spec = (String) a;
                if (!SliderMath.isOurSpec(spec) || !(p.getResult() instanceof ViewGroup)) return;
                try {
                    ViewGroup tile = (ViewGroup) p.getResult();
                    boolean bright = SliderMath.isBrightnessSpec(spec);
                    tile.removeAllViews();
                    tile.setBackground(null);
                    tile.setPadding(0, 0, 0, 0);
                    VerticalSliderView slider = new VerticalSliderView(
                            tile.getContext(), bright, cl, symbols, liquidState, logger
                    );
                    tile.addView(slider, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                    ));
                } catch (Throwable t) {
                    logger.e("vertical-qs-sliders createTileView failed", t);
                }
            }
        });
    }

    private void hookBottomSheet(ClassLoader cl) {
        Class<?> sheet = symbols.resolveClass(QsSymbols.QS_BOTTOM_SHEET, cl, null);
        if (sheet == null) return;
        XposedBridge.hookAllMethods(sheet, "generateInfo", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                if (!config.enabled) return;
                if (p.args.length == 4 && p.args[0] instanceof View &&
                        p.args[3] instanceof String && SliderMath.isOurSpec((String) p.args[3])) {
                    p.args[1] = SliderMath.SPAN_X;
                    p.args[2] = SliderMath.SPAN_Y;
                }
            }
        });
    }

    private void hookWorkspace(ClassLoader cl) {
        Class<?> workspace = symbols.resolveClass(QsSymbols.WORKSPACE, cl, null);
        Class<?> item = symbols.resolveClass(QsSymbols.QS_TILE_ITEM_INFO, cl, null);
        if (workspace == null || item == null) return;
        XposedHelpers.findAndHookMethod(workspace, "addTile",
                View.class, item, boolean.class, boolean.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                if (!config.enabled) return;
                View view = (View) p.args[0];
                Object info = p.args[1];
                if (view == null || info == null) return;
                String spec = (String) XposedHelpers.callMethod(info, "getTileSpec");
                if (!SliderMath.isOurSpec(spec) || !Boolean.TRUE.equals(XposedHelpers.callMethod(info, "isInvalid"))) {
                    return;
                }
                XposedHelpers.setIntField(info, "spanX", SliderMath.SPAN_X);
                XposedHelpers.setIntField(info, "spanY", SliderMath.SPAN_Y);
                XposedHelpers.setIntField(info, "minSpanX", SliderMath.SPAN_X);
                XposedHelpers.setIntField(info, "minSpanY", SliderMath.SPAN_Y);
            }
        });
    }

    private void hookQsPanel(ClassLoader cl) {
        Class<?> qs = symbols.resolveClass(QsSymbols.QS_PANEL, cl, null);
        if (qs == null) return;
        XposedBridge.hookAllMethods(qs, "setBrightnessView", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                View bv = (View) p.args[0];
                brightnessView = new WeakReference<>(bv);
                bv.getViewTreeObserver().addOnPreDrawListener(() -> {
                    if (hideNative && bv.getVisibility() != View.GONE) bv.setVisibility(View.GONE);
                    return true;
                });
                main.post(QsSlidersHooks.this::applyBrightnessVisibility);
            }
        });
        XposedBridge.hookAllMethods(qs, "onTuningChanged", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                main.post(QsSlidersHooks.this::applyBrightnessVisibility);
            }
        });
    }

    private void applyBrightnessVisibility() {
        View b = brightnessView.get();
        if (b == null) return;
        Context c = b.getContext();
        if (!observing) {
            observing = true;
            c.getContentResolver().registerContentObserver(
                    Settings.Secure.getUriFor("sysui_qs_tiles"), false,
                    new ContentObserver(main) {
                        @Override
                        public void onChange(boolean selfChange) {
                            applyBrightnessVisibility();
                        }
                    }
            );
        }
        String tiles = Settings.Secure.getString(c.getContentResolver(), "sysui_qs_tiles");
        boolean hide = SliderMath.shouldHideNativeBrightness(config.enabled, config.hideNativeBrightness, tiles);
        if (hide != hideNative) {
            hideNative = hide;
            b.setVisibility(hide ? View.GONE : View.VISIBLE);
        }
    }
}
