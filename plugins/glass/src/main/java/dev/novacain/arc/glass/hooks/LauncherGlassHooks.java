package dev.novacain.arc.glass.hooks;

import android.app.Activity;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.services.BlurService;
import com.novacain.arc.sdk.services.DeviceTargetInfo;
import com.novacain.arc.sdk.services.DrawHookBus;
import com.novacain.arc.sdk.services.LiquidState;
import com.novacain.arc.sdk.services.SymbolResolver;

import java.lang.reflect.Method;
import java.util.WeakHashMap;

import dev.novacain.arc.glass.logic.GlassMath;
import dev.novacain.arc.glass.logic.GlassSymbols;
import dev.novacain.arc.glass.prefs.GlassConfig;

/**
 * Independent Launcher hooks for Glass (AllApps, Scrim, ArrowPopup, SmartFullSheet, Compose search bar, Depth).
 * Subscribes to [DrawHookBus] directly — zero dependency on `plugins/lucent` and no `watchWidgetColors`.
 */
public final class LauncherGlassHooks {
    private static final String LAUNCHER_PKG = "com.nothing.launcher";

    private final Context hostContext;
    private final BlurService blurService;
    private final DrawHookBus drawHookBus;
    private final LiquidState liquidState;
    private final SymbolResolver symbolResolver;
    private final ArcLogger logger;
    private final PanelGlassRenderer panelRenderer;

    private final ThreadLocal<Boolean> inSearchStrip = new ThreadLocal<>();
    private final WeakHashMap<View, Float> searchGrain = new WeakHashMap<>();
    private final Outline outline = new Outline();
    private final Rect outlineRect = new Rect();
    private final RectF grainRect = new RectF();

    private volatile GlassConfig config;
    private volatile int[] searchColorIds;
    private Class<?> sheetCls;
    private Class<?> cardCls;
    private Class<?> rowCls;

    public LauncherGlassHooks(
            Context hostContext,
            BlurService blurService,
            DrawHookBus drawHookBus,
            LiquidState liquidState,
            SymbolResolver symbolResolver,
            ArcLogger logger,
            GlassConfig initialConfig
    ) {
        this.hostContext = hostContext;
        this.blurService = blurService;
        this.drawHookBus = drawHookBus;
        this.liquidState = liquidState;
        this.symbolResolver = symbolResolver;
        this.logger = logger;
        this.config = initialConfig;
        this.panelRenderer = new PanelGlassRenderer(
                "dev.novacain.arc.glass",
                blurService,
                drawHookBus,
                liquidState,
                logger
        );
    }

    public void updateConfig(GlassConfig updated) {
        this.config = updated;
    }

    public void install(ClassLoader cl) {
        DeviceTargetInfo target = GlassSymbols.buildTargetInfo(hostContext, LAUNCHER_PKG);
        hookAllAppsScrim(cl, target);
        hookArrowPopup(cl, target);
        hookSmartFullSheet(cl, target);
        hookComposeSearchBar(cl, target);
        hookSearchContainer(cl, target);
        hookDepthController(cl, target);
        subscribeDrawHookBus();
        logger.i("glass: Launcher hooks installed");
    }

    private void hookAllAppsScrim(ClassLoader cl, DeviceTargetInfo target) {
        Class<?> allApps = symbolResolver.resolveClass(GlassSymbols.LAUNCHER_ALL_APPS_STATE, cl, target);
        if (allApps != null) {
            XposedBridge.hookAllMethods(allApps, "getWorkspaceScrimColor", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    GlassConfig g = config;
                    if (!g.enabled || !(p.getResult() instanceof Integer orig)) return;
                    p.setResult(GlassMath.scaleColorAlpha(orig, g.drawerAlpha));
                }
            });
        }
        Class<?> lScrim = symbolResolver.resolveClass(GlassSymbols.LAUNCHER_SCRIM_VIEW, cl, target);
        if (lScrim != null) {
            XposedBridge.hookAllMethods(lScrim, "onDraw", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    GlassConfig g = config;
                    if (!g.enabled || g.drawerGrain <= 0f) return;
                    int bgColor = XposedHelpers.getIntField(p.thisObject, "mBackgroundColor");
                    float viewAlpha = Color.alpha(bgColor) / 255f;
                    float strength = GlassMath.computeScrimGrainStrength(g.drawerGrain, viewAlpha, g.drawerAlpha);
                    if (strength > 0f) {
                        blurService.drawGrain((Canvas) p.args[0], strength);
                    }
                }
            });
        }
    }

    private void hookArrowPopup(ClassLoader cl, DeviceTargetInfo target) {
        Class<?> popup = symbolResolver.resolveClass(GlassSymbols.LAUNCHER_ARROW_POPUP, cl, target);
        if (popup == null) return;
        XposedBridge.hookAllMethods(popup, "show", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                View v = (View) p.thisObject;
                Runnable apply = () -> {
                    GlassConfig g = config;
                    boolean on = GlassMath.shouldApplyPanelGlass(g.enabled, liquidState.isActive(LiquidState.DEFAULT_SCOPE));
                    panelRenderer.glassify(v, on, g.panelAlpha, GlassMath.computePanelBlurDp(g.drawerBlurDp), g.drawerGrain);
                };
                if (v.isAttachedToWindow()) {
                    v.post(apply);
                    v.postDelayed(apply, 200L);
                } else {
                    v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                        @Override
                        public void onViewAttachedToWindow(View view) {
                            view.removeOnAttachStateChangeListener(this);
                            view.post(apply);
                            view.postDelayed(apply, 200L);
                        }

                        @Override
                        public void onViewDetachedFromWindow(View view) {}
                    });
                }
            }
        });
    }

    private void hookSmartFullSheet(ClassLoader cl, DeviceTargetInfo target) {
        sheetCls = symbolResolver.resolveClass(GlassSymbols.LAUNCHER_SMART_FULL_SHEET, cl, target);
        cardCls = symbolResolver.resolveClass(GlassSymbols.LAUNCHER_SMART_FOLDER_ICON, cl, target);
        rowCls = symbolResolver.resolveClass(GlassSymbols.LAUNCHER_PREDICTION_ROW, cl, target);
        if (sheetCls == null) return;

        XposedBridge.hookAllMethods(sheetCls, "getScrimColor", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                GlassConfig g = config;
                if (!g.enabled || !(p.getResult() instanceof Integer orig)) return;
                p.setResult(GlassMath.scaleColorAlpha(orig, g.drawerAlpha));
            }
        });
        Class<?> slide = symbolResolver.resolveClass(GlassSymbols.LAUNCHER_SLIDE_IN_VIEW, cl, target);
        if (slide != null) {
            XposedBridge.hookAllMethods(slide, "onCloseComplete", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    if (sheetCls.isInstance(p.thisObject)) {
                        applySheetBlur((View) p.thisObject, 0f);
                    }
                }
            });
        }
    }

    private void hookComposeSearchBar(ClassLoader cl, DeviceTargetInfo target) {
        Method stripMethod = GlassSymbols.resolveComposeSearchStripMethod(symbolResolver, cl, target);
        if (stripMethod != null) {
            XposedBridge.hookMethod(stripMethod, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    inSearchStrip.set(Boolean.TRUE);
                }

                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    inSearchStrip.set(Boolean.FALSE);
                }
            });
        }
        XposedHelpers.findAndHookMethod(Resources.class, "getColor", int.class, Resources.Theme.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                GlassConfig g = config;
                if (!g.enabled) return;
                Resources r = (Resources) p.thisObject;
                int id = (Integer) p.args[0];
                if (searchColorIds == null) {
                    int[] ids = {
                            r.getIdentifier("cl_universal_search_bar_fill_color", "color", LAUNCHER_PKG),
                            r.getIdentifier("nt_universal_search_bar_fill_color", "color", LAUNCHER_PKG),
                            r.getIdentifier("nt_all_apps_scrim_color_nt_mono", "color", LAUNCHER_PKG)
                    };
                    if (ids[0] == 0 && ids[1] == 0) return;
                    searchColorIds = ids;
                }
                if (id == 0) return;
                int orig = (Integer) p.getResult();
                if (id == searchColorIds[0] || id == searchColorIds[1]) {
                    p.setResult(GlassMath.computeSearchBarFillColor(orig, g.searchAlpha));
                } else if (id == searchColorIds[2] && Boolean.TRUE.equals(inSearchStrip.get())) {
                    p.setResult(Color.TRANSPARENT);
                }
            }
        });
    }

    private void hookSearchContainer(ClassLoader cl, DeviceTargetInfo target) {
        Class<?> search = symbolResolver.resolveClass(GlassSymbols.LAUNCHER_SEARCH_CONTAINER, cl, target);
        if (search == null) return;
        XC_MethodHook fix = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                updateSearchBg((View) p.thisObject);
            }
        };
        XposedBridge.hookAllMethods(search, "updateSearchBg", fix);
        XposedBridge.hookAllMethods(search, "onFinishInflate", fix);
        XposedBridge.hookAllMethods(search, "onAttachedToWindow", fix);
    }

    private void hookDepthController(ClassLoader cl, DeviceTargetInfo target) {
        Class<?> depth = symbolResolver.resolveClass(GlassSymbols.LAUNCHER_DEPTH_CONTROLLER, cl, target);
        Class<?> state = symbolResolver.resolveClass(GlassSymbols.LAUNCHER_STATE, cl, target);
        if (depth == null || state == null) return;
        XposedBridge.hookAllMethods(depth, "applyDepthAndBlur", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                GlassConfig g = config;
                try {
                    Activity l = (Activity) XposedHelpers.getObjectField(p.thisObject, "mLauncher");
                    int radius = 0;
                    if (g.enabled && g.drawerBlurDp > 0f) {
                        float d = XposedHelpers.getFloatField(p.thisObject, "mDepth");
                        Object all = XposedHelpers.getStaticObjectField(state, "ALL_APPS");
                        float full = (Float) XposedHelpers.callMethod(all, "getDepth", l);
                        radius = GlassMath.computeDrawerDepthBlurRadius(
                                d, full, g.drawerBlurDp, l.getResources().getDisplayMetrics().density
                        );
                    }
                    Integer last = (Integer) XposedHelpers.getAdditionalInstanceField(p.thisObject, "arcGlassBlur");
                    if (last != null && last == radius) return;
                    if (last == null && radius == 0) return;
                    XposedHelpers.setAdditionalInstanceField(p.thisObject, "arcGlassBlur", radius);
                    l.getWindow().setBackgroundBlurRadius(radius);
                } catch (Throwable t) {
                    logger.w("glass: BaseDepthController.applyDepthAndBlur failed", t);
                }
            }
        });
    }

    private void subscribeDrawHookBus() {
        drawHookBus.register("dev.novacain.arc.glass", 20, new DrawHookBus.Listener() {
            @Override
            public boolean onBeforeDispatchDraw(ViewGroup v, Canvas canvas) {
                float sg = computeSheetFrame(v);
                if (sg >= 0f) {
                    if (sg > 0f) blurService.drawGrain(canvas, sg);
                    return false;
                }
                Float grain = searchGrain.isEmpty() ? null : searchGrain.get(v);
                if (grain == null) {
                    float dg = applyDrawerCardGlass(v);
                    if (dg > 0f) grain = dg;
                }
                if (grain != null && grain > 0f && v.getBackground() != null) {
                    outline.setEmpty();
                    v.getBackground().getOutline(outline);
                    if (outline.getRect(outlineRect)) {
                        grainRect.set(outlineRect);
                        float r = outline.getRadius();
                        blurService.drawGrainShape(canvas, grainRect, new float[]{r, r, r, r}, grain);
                    }
                }
                return false;
            }

            @Override
            public void onAfterDispatchDraw(ViewGroup viewGroup, Canvas canvas) {}
        });
    }

    private float computeSheetFrame(View v) {
        if (sheetCls == null || !sheetCls.isInstance(v)) return -1f;
        GlassConfig g = config;
        View scrim = (View) XposedHelpers.getObjectField(v, "mColorScrim");
        float k = g.enabled && scrim != null && scrim.isAttachedToWindow() && scrim.isShown() ? scrim.getAlpha() : 0f;
        applySheetBlur(v, k);
        return g.enabled ? g.drawerGrain * k : 0f;
    }

    private void applySheetBlur(View sheet, float scrimAlpha) {
        try {
            Object act = XposedHelpers.getObjectField(sheet, "mActivityContext");
            View apps = (View) XposedHelpers.callMethod(act, "getAppsView");
            int barId = sheet.getResources().getIdentifier("drawer_search_bar", "id", LAUNCHER_PKG);
            View bar = barId != 0 && act instanceof Activity a ? a.findViewById(barId) : null;
            int r = GlassMath.computeSheetBlurRadius(
                    config.drawerBlurDp, sheet.getResources().getDisplayMetrics().density, scrimAlpha
            );
            Object last = XposedHelpers.getAdditionalInstanceField(apps, "arcSheetBlur");
            if (last instanceof Integer prev && prev == r) return;
            XposedHelpers.setAdditionalInstanceField(apps, "arcSheetBlur", r);
            RenderEffect effect = r > 0 ? RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP) : null;
            apps.setRenderEffect(effect);
            if (bar != null) bar.setRenderEffect(effect);
        } catch (Throwable t) {
            logger.w("glass: SmartFullSheet blur failed", t);
        }
    }

    private float applyDrawerCardGlass(View v) {
        boolean isRow = rowCls != null && rowCls.isInstance(v);
        if (!isRow && (cardCls == null || !cardCls.isInstance(v))) return 0f;
        GlassConfig g = config;
        Drawable bg = v.getBackground();
        if (bg == null && isRow) {
            try {
                Paint paint = (Paint) XposedHelpers.getObjectField(v, "mDefaultDrawerBGPaint");
                Object last = XposedHelpers.getAdditionalInstanceField(paint, "arcSet");
                Object baseObj = XposedHelpers.getAdditionalInstanceField(paint, "arcBase");
                int base = baseObj instanceof Integer b && last instanceof Integer l && paint.getAlpha() == l
                        ? b : paint.getAlpha();
                int a = g.enabled ? Math.round(base * g.searchAlpha) : base;
                XposedHelpers.setAdditionalInstanceField(paint, "arcBase", base);
                XposedHelpers.setAdditionalInstanceField(paint, "arcSet", a);
                if (paint.getAlpha() != a) {
                    paint.setAlpha(a);
                    v.invalidate();
                }
            } catch (Throwable ignored) {
            }
            return 0f;
        }
        if (bg == null) return 0f;
        Object baseObj = XposedHelpers.getAdditionalInstanceField(bg, "arcBase");
        int base = baseObj instanceof Integer b ? b : bg.getAlpha();
        XposedHelpers.setAdditionalInstanceField(bg, "arcBase", base);
        int a = g.enabled ? Math.round(base * g.searchAlpha) : base;
        if (bg.getAlpha() != a) bg.setAlpha(a);
        return g.enabled ? g.drawerGrain : 0f;
    }

    private void updateSearchBg(View container) {
        try {
            View rl = (View) XposedHelpers.getObjectField(container, "searchRelativeLayout");
            if (rl == null || rl.getBackground() == null) return;
            GlassConfig g = config;
            Drawable bg = rl.getBackground();
            if (XposedHelpers.getAdditionalInstanceField(bg, "arcMutated") == null) {
                bg = bg.mutate();
                XposedHelpers.setAdditionalInstanceField(bg, "arcMutated", Boolean.TRUE);
            }
            bg.setAlpha(g.enabled ? Math.round(255f * g.searchAlpha) : 255);
            searchGrain.put(rl, g.enabled ? g.drawerGrain : 0f);
            rl.invalidate();
        } catch (Throwable t) {
            logger.w("glass: updateSearchBg failed", t);
        }
    }
}
