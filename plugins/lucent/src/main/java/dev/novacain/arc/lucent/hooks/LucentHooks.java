package dev.novacain.arc.lucent.hooks;

import android.app.Activity;
import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.PluginPrefs;
import com.novacain.arc.sdk.services.BlurService;
import com.novacain.arc.sdk.services.DrawHookBus;
import com.novacain.arc.sdk.services.LiquidState;
import com.novacain.arc.sdk.services.SymbolResolver;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import dev.novacain.arc.lucent.logic.LucentPolicy;
import dev.novacain.arc.lucent.prefs.LucentConfig;

/**
 * Independent Launcher hooks for Lucent folders & widgets.
 * Uses only `:arc-sdk` services (`BlurService`, `DrawHookBus`, `LiquidState`, `SymbolResolver`, `PluginPrefs`).
 */
public final class LucentHooks {
    private static final String PLUGIN_ID = "dev.novacain.arc.lucent";

    private final PluginPrefs prefs;
    private final BlurService blurService;
    private final DrawHookBus drawHookBus;
    private final LiquidState liquidState;
    private final SymbolResolver symbolResolver;
    private final ArcLogger logger;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final RectF folderRect = new RectF();

    private volatile LucentConfig config;
    private WeakReference<Activity> launcherRef = new WeakReference<>(null);
    private Class<?>[] hostViewClasses = new Class<?>[0];
    private String lastHomeItemsJson = "";
    private AutoCloseable drawHookSub;

    public LucentHooks(
            PluginPrefs prefs,
            BlurService blurService,
            DrawHookBus drawHookBus,
            LiquidState liquidState,
            SymbolResolver symbolResolver,
            ArcLogger logger,
            LucentConfig initialConfig
    ) {
        this.prefs = prefs;
        this.blurService = blurService;
        this.drawHookBus = drawHookBus;
        this.liquidState = liquidState;
        this.symbolResolver = symbolResolver;
        this.logger = logger;
        this.config = initialConfig;
    }

    public void install(ClassLoader cl) {
        hookPreviewBackground(cl);
        hookFolderPanel(cl);
        resolveWidgetHostClasses(cl);
        subscribeDrawHookBus();
        hookLauncherResume(cl);
        logger.i("lucent: hooked launcher folders & widgets (hosts=" + hostViewClasses.length + ")");
    }

    public void updateConfig(LucentConfig updated) {
        this.config = updated;
        mainHandler.post(() -> {
            Activity activity = launcherRef.get();
            if (activity != null && activity.getWindow() != null) {
                invalidateAll(activity.getWindow().getDecorView());
            }
        });
    }

    private void hookPreviewBackground(ClassLoader cl) {
        Class<?> preview = symbolResolver.resolveClass(LucentSymbols.PREVIEW_BACKGROUND, cl, null);
        if (preview == null) return;
        XposedBridge.hookAllMethods(preview, "drawBackground", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                LucentConfig cfg = config;
                Object bg = p.thisObject;
                Object ownerObj = XposedHelpers.getObjectField(bg, "mInvalidateDelegate");
                View owner = ownerObj instanceof View ? (View) ownerObj : null;
                boolean active = owner != null && LucentPolicy.shouldApplyToItem(cfg, itemId(owner), liquidState.isActive(LiquidState.DEFAULT_SCOPE));
                if (active) {
                    int orig = XposedHelpers.getIntField(bg, "mBgColor");
                    XposedHelpers.setAdditionalInstanceField(bg, "arcLucentColor", orig);
                    XposedHelpers.setIntField(bg, "mBgColor", LucentPolicy.computeBackgroundColor(orig, cfg.opacity));
                }
                if (!active || !cfg.blur) {
                    blurService.clear(bg);
                    return;
                }
                try {
                    float x = (Integer) XposedHelpers.callMethod(bg, "getOffsetX");
                    float y = (Integer) XposedHelpers.callMethod(bg, "getOffsetY");
                    float size = 2f * (Integer) XposedHelpers.callMethod(bg, "getScaledRadius");
                    float corner = (Float) XposedHelpers.callMethod(bg, "getCornerRadius")
                            * XposedHelpers.getFloatField(bg, "mScale");
                    folderRect.set(x, y, x + size, y + size);
                    int radiusPx = LucentPolicy.computeBlurRadiusPx(
                            cfg.blurRadiusDp,
                            owner.getResources().getDisplayMetrics().density
                    );
                    blurService.drawSurfaceBlur(
                            (Canvas) p.args[0],
                            bg,
                            owner,
                            owner,
                            folderRect,
                            corner,
                            radiusPx,
                            cfg.grain
                    );
                } catch (Throwable t) {
                    logger.w("lucent: folder blur failed", t);
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                Object orig = XposedHelpers.removeAdditionalInstanceField(p.thisObject, "arcLucentColor");
                if (orig instanceof Integer) {
                    XposedHelpers.setIntField(p.thisObject, "mBgColor", (Integer) orig);
                }
            }
        });
    }

    private void hookFolderPanel(ClassLoader cl) {
        Class<?> anim = symbolResolver.resolveClass(LucentSymbols.FOLDER_ANIMATION_MANAGER, cl, null);
        Class<?> folder = symbolResolver.resolveClass(LucentSymbols.FOLDER, cl, null);
        if (anim == null || folder == null) return;

        XposedBridge.hookAllMethods(anim, "initFolderBackgroundAnimator", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                Object f = XposedHelpers.getObjectField(p.thisObject, "folder");
                LucentConfig cfg = config;
                if (!isLucentFolder(f, cfg)) return;
                Object bg = XposedHelpers.callMethod(XposedHelpers.getObjectField(p.thisObject, "folderIcon"), "getFolderBackground");
                int orig = XposedHelpers.getIntField(bg, "mBgColor");
                XposedHelpers.setAdditionalInstanceField(p.thisObject, "arcLucentColor", orig);
                XposedHelpers.setIntField(bg, "mBgColor", LucentPolicy.computeBackgroundColor(orig, cfg.opacity));
            }

            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                Object orig = XposedHelpers.removeAdditionalInstanceField(p.thisObject, "arcLucentColor");
                if (!(orig instanceof Integer)) return;
                Object bg = XposedHelpers.callMethod(XposedHelpers.getObjectField(p.thisObject, "folderIcon"), "getFolderBackground");
                XposedHelpers.setIntField(bg, "mBgColor", (Integer) orig);
            }
        });

        Field bgField = XposedHelpers.findFieldIfExists(folder, "mBackground");
        if (bgField == null) return;
        Class<?> panelClass = bgField.getType();
        Field paintField = null;
        for (Field f : panelClass.getDeclaredFields()) {
            if (f.getType() == Paint.class) {
                paintField = f;
                break;
            }
        }
        if (paintField == null) return;
        paintField.setAccessible(true);
        final Field pf = paintField;
        XposedBridge.hookAllMethods(panelClass, "draw", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) throws Throwable {
                Drawable d = (Drawable) p.thisObject;
                if (!(d.getCallback() instanceof View owner)) return;
                LucentConfig cfg = config;
                int id = folderItemId(owner);
                Paint paint = (Paint) pf.get(d);
                if (paint == null) return;
                if (!LucentPolicy.shouldBlurFolderPanel(cfg, id, paint.getAlpha(), liquidState.isActive(LiquidState.DEFAULT_SCOPE))) return;
                int radiusPx = LucentPolicy.computeBlurRadiusPx(
                        cfg.blurRadiusDp,
                        owner.getResources().getDisplayMetrics().density
                );
                Shader sh = blurService.getWallpaperBlurShader(owner, radiusPx);
                if (sh == null) return;
                int origColor = paint.getColor();
                paint.setShader(sh);
                paint.setColor(0xFFFFFFFF);
                try {
                    XposedBridge.invokeOriginalMethod(p.method, d, p.args);
                } finally {
                    paint.setShader(null);
                    paint.setColor(origColor);
                }
            }
        });
    }

    private void resolveWidgetHostClasses(ClassLoader cl) {
        List<Class<?>> list = new ArrayList<>(2);
        Class<?> aospHost = symbolResolver.resolveClass(LucentSymbols.APP_WIDGET_HOST_VIEW, cl, null);
        if (aospHost != null) list.add(aospHost);
        Class<?> cardHost = symbolResolver.resolveClass(LucentSymbols.CARD_HOST_VIEW, cl, null);
        if (cardHost != null) list.add(cardHost);
        hostViewClasses = list.toArray(new Class<?>[0]);
    }

    private void subscribeDrawHookBus() {
        drawHookSub = drawHookBus.register(PLUGIN_ID, 10, new DrawHookBus.Listener() {
            @Override
            public boolean onBeforeDispatchDraw(ViewGroup viewGroup, Canvas canvas) {
                if (!isHostView(viewGroup)) return false;
                LucentConfig cfg = config;
                int id = itemId(viewGroup);
                int alpha = LucentPolicy.computeWidgetAlpha(cfg, id, liquidState.isActive(LiquidState.DEFAULT_SCOPE));
                Object last = XposedHelpers.getAdditionalInstanceField(viewGroup, "arcLucentAlpha");
                if (alpha == 255 && last == null) return false;
                XposedHelpers.setAdditionalInstanceField(viewGroup, "arcLucentAlpha", alpha);
                fadeChildren(viewGroup, alpha, 0);
                WidgetBlurRenderer.draw(viewGroup, canvas, cfg.blur && alpha != 255, cfg, blurService);
                return false;
            }

            @Override
            public void onAfterDispatchDraw(ViewGroup viewGroup, Canvas canvas) {
            }
        });
    }

    private void hookLauncherResume(ClassLoader cl) {
        Class<?> launcher = symbolResolver.resolveClass(LucentSymbols.LAUNCHER, cl, null);
        if (launcher == null) return;
        XposedBridge.hookAllMethods(launcher, "onResume", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                Activity activity = (Activity) p.thisObject;
                launcherRef = new WeakReference<>(activity);
                mainHandler.postDelayed(() -> publishHomeItems(activity), 600L);
            }
        });
    }

    private boolean isHostView(View v) {
        for (Class<?> c : hostViewClasses) {
            if (c.isInstance(v)) return true;
        }
        return false;
    }

    private boolean isLucentFolder(Object folder, LucentConfig cfg) {
        return LucentPolicy.shouldApplyToItem(cfg, folderItemId(folder), liquidState.isActive(LiquidState.DEFAULT_SCOPE));
    }

    private static int folderItemId(Object folder) {
        if (folder == null) return -1;
        try {
            Object icon = XposedHelpers.getObjectField(folder, "mFolderIcon");
            return icon instanceof View ? itemId((View) icon) : -1;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private static int itemId(View v) {
        Object tag = v != null ? v.getTag() : null;
        if (tag == null) return -1;
        try {
            return XposedHelpers.getIntField(tag, "id");
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private static void fadeChildren(ViewGroup group, int alpha, int depth) {
        if (depth > 3) return;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            Drawable bg = child.getBackground();
            if (bg != null && bg.getAlpha() != alpha) {
                if (XposedHelpers.getAdditionalInstanceField(bg, "arcMutated") == null) {
                    bg = bg.mutate();
                    XposedHelpers.setAdditionalInstanceField(bg, "arcMutated", Boolean.TRUE);
                }
                bg.setAlpha(alpha);
            }
            if (child instanceof ViewGroup) {
                fadeChildren((ViewGroup) child, alpha, depth + 1);
            }
        }
    }

    private static void invalidateAll(View v) {
        if (v == null) return;
        v.invalidate();
        if (v instanceof ViewGroup g) {
            for (int i = 0; i < g.getChildCount(); i++) {
                invalidateAll(g.getChildAt(i));
            }
        }
    }

    private void publishHomeItems(Activity activity) {
        try {
            ViewGroup pages = (ViewGroup) XposedHelpers.callMethod(activity, "getWorkspace");
            if (pages == null) return;
            List<LucentPolicy.HomeItem> itemsList = new ArrayList<>();
            PackageManager pm = activity.getPackageManager();
            for (int i = 0; i < pages.getChildCount(); i++) {
                ViewGroup items = (ViewGroup) XposedHelpers.callMethod(pages.getChildAt(i), "getShortcutsAndWidgets");
                if (items == null) continue;
                for (int j = 0; j < items.getChildCount(); j++) {
                    View v = items.getChildAt(j);
                    Object info = v.getTag();
                    if (info == null) continue;
                    boolean folder = info.getClass().getSimpleName().contains("Folder");
                    boolean widget = isHostView(v);
                    if (!folder && !widget) continue;
                    String title = null;
                    if (folder) {
                        Object t = XposedHelpers.getObjectField(info, "title");
                        title = t != null && t.toString().length() > 0 ? t.toString() : "Folder";
                    } else {
                        try {
                            ComponentName cn = (ComponentName) XposedHelpers.callMethod(info, "getTargetComponent");
                            if (cn != null) {
                                title = pm.getApplicationLabel(pm.getApplicationInfo(cn.getPackageName(), 0)).toString();
                            }
                        } catch (Throwable ignored) {
                        }
                        if (title == null) title = "Widget";
                    }
                    itemsList.add(new LucentPolicy.HomeItem(itemId(v), folder ? "folder" : "widget", title, i + 1));
                }
            }
            String json = LucentPolicy.serializeHomeItems(itemsList);
            if (json.equals(lastHomeItemsJson)) return;
            lastHomeItemsJson = json;
            prefs.putString(LucentConfig.KEY_HOME_ITEMS, json);
        } catch (Throwable t) {
            logger.w("lucent: home items publish failed", t);
        }
    }
}
