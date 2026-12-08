package dev.novacain.arc.glass.hooks;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.view.View;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.services.BlurService;
import com.novacain.arc.sdk.services.DeviceTargetInfo;
import com.novacain.arc.sdk.services.DrawHookBus;
import com.novacain.arc.sdk.services.LiquidState;
import com.novacain.arc.sdk.services.SymbolResolver;

import dev.novacain.arc.glass.logic.GlassMath;
import dev.novacain.arc.glass.logic.GlassSymbols;
import dev.novacain.arc.glass.prefs.GlassConfig;

/**
 * SystemUI hooks for Glass: ScrimController, BlurUtils, ScrimView grain, VolumeDialogImpl, and notification radii.
 */
public final class SystemUiGlassHooks {
    private static final String SYSUI_PKG = "com.android.systemui";

    private final Context hostContext;
    private final BlurService blurService;
    private final LiquidState liquidState;
    private final SymbolResolver symbolResolver;
    private final ArcLogger logger;
    private final PanelGlassRenderer panelRenderer;

    private volatile GlassConfig config;
    private int scrimBehindId;
    private volatile int[] notifIds;

    public SystemUiGlassHooks(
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
        DeviceTargetInfo target = GlassSymbols.buildTargetInfo(hostContext, SYSUI_PKG);
        hookScrimController(cl, target);
        hookBlurUtils(cl, target);
        hookScrimView(cl, target);
        hookVolumeDialog(cl, target);
        hookNotificationDimens();
        logger.i("glass: SystemUI hooks installed");
    }

    private void hookScrimController(ClassLoader cl, DeviceTargetInfo target) {
        Class<?> scrim = symbolResolver.resolveClass(GlassSymbols.SYSUI_SCRIM_CONTROLLER, cl, target);
        if (scrim == null) return;
        XposedBridge.hookAllMethods(scrim, "getDefaultScrimAlpha", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                GlassConfig g = config;
                if (!g.enabled || !(p.getResult() instanceof Float alpha)) return;
                p.setResult(GlassMath.resolveScrimAlpha(alpha, g.shadeAlpha));
            }
        });
        XposedBridge.hookAllMethods(scrim, "applyState", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                GlassConfig g = config;
                if (!g.enabled) return;
                try {
                    String st = String.valueOf(XposedHelpers.getObjectField(p.thisObject, "mState"));
                    float behind = XposedHelpers.getFloatField(p.thisObject, "mBehindAlpha");
                    float clamped = GlassMath.clampBehindAlpha(behind, g.shadeAlpha, st);
                    if (clamped != behind) {
                        XposedHelpers.setFloatField(p.thisObject, "mBehindAlpha", clamped);
                    }
                } catch (Throwable t) {
                    logger.w("glass: ScrimController.applyState failed", t);
                }
            }
        });
    }

    private void hookBlurUtils(ClassLoader cl, DeviceTargetInfo target) {
        Class<?> blur = symbolResolver.resolveClass(GlassSymbols.SYSUI_BLUR_UTILS, cl, target);
        if (blur == null) return;
        XposedBridge.hookAllMethods(blur, "applyBlur", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                GlassConfig g = config;
                if (!g.enabled || p.args.length < 3 || !(p.args[1] instanceof Integer reqPx)) return;
                try {
                    float max = (Float) XposedHelpers.callMethod(p.thisObject, "getMaxBlurRadius");
                    float density = hostContext.getResources().getDisplayMetrics().density;
                    if (max > 0f && density > 0f) {
                        p.args[1] = GlassMath.computeShadeBlurRadius(reqPx, max, g.shadeBlurDp, density);
                    }
                    if (GlassMath.shouldClearOpaqueForShade(g.shadeAlpha)) {
                        p.args[2] = Boolean.FALSE;
                    }
                } catch (Throwable t) {
                    logger.w("glass: BlurUtils.applyBlur failed", t);
                }
            }
        });
    }

    private void hookScrimView(ClassLoader cl, DeviceTargetInfo target) {
        Class<?> scrimView = symbolResolver.resolveClass(GlassSymbols.SYSUI_SCRIM_VIEW, cl, target);
        if (scrimView == null) return;
        XposedBridge.hookAllMethods(scrimView, "onDraw", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                GlassConfig g = config;
                if (!g.enabled || g.shadeGrain <= 0f) return;
                View v = (View) p.thisObject;
                if (scrimBehindId == 0) {
                    int id = v.getResources().getIdentifier("scrim_behind", "id", v.getContext().getPackageName());
                    scrimBehindId = id != 0 ? id : -1;
                }
                if (v.getId() != scrimBehindId) return;
                float viewAlpha = XposedHelpers.getFloatField(v, "mViewAlpha");
                float strength = GlassMath.computeScrimGrainStrength(g.shadeGrain, viewAlpha, g.shadeAlpha);
                if (strength > 0f) {
                    blurService.drawGrain((Canvas) p.args[0], strength);
                }
            }
        });
    }

    private void hookVolumeDialog(ClassLoader cl, DeviceTargetInfo target) {
        Class<?> vol = symbolResolver.resolveClass(GlassSymbols.SYSUI_VOLUME_DIALOG, cl, target);
        if (vol == null) return;
        XposedBridge.hookAllMethods(vol, "showH", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                Object dialogObj = XposedHelpers.getObjectField(p.thisObject, "mDialogView");
                if (!(dialogObj instanceof View root)) return;
                Runnable apply = () -> {
                    GlassConfig g = config;
                    boolean on = GlassMath.shouldApplyPanelGlass(g.enabled, liquidState.isActive(LiquidState.DEFAULT_SCOPE));
                    panelRenderer.glassify(root, on, g.panelAlpha, GlassMath.computePanelBlurDp(g.shadeBlurDp), g.shadeGrain);
                };
                root.post(apply);
                root.postDelayed(apply, 250L);
            }
        });
    }

    private void hookNotificationDimens() {
        XC_MethodHook hook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                GlassConfig g = config;
                if (!g.notifRound) return;
                Resources r = (Resources) p.thisObject;
                int id = (Integer) p.args[0];
                if (notifIds == null) {
                    int[] ids = {
                            r.getIdentifier("notification_corner_radius", "dimen", SYSUI_PKG),
                            r.getIdentifier("notification_corner_radius_small", "dimen", SYSUI_PKG),
                            r.getIdentifier("notification_divider_height", "dimen", SYSUI_PKG)
                    };
                    if (ids[0] == 0) return;
                    notifIds = ids;
                }
                float dp = GlassMath.resolveNotificationDimenDp(
                        id, notifIds[0], notifIds[1], notifIds[2], g.notifRadiusDp, g.notifGapDp
                );
                if (dp < 0f) return;
                float px = dp * r.getDisplayMetrics().density;
                p.setResult(p.getResult() instanceof Float ? (Object) px : (Object) Math.round(px));
            }
        };
        for (String name : new String[]{"getDimension", "getDimensionPixelSize", "getDimensionPixelOffset"}) {
            XposedHelpers.findAndHookMethod(Resources.class, name, int.class, hook);
        }
    }
}
