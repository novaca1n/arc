package dev.novacain.arc.colorengine.hooks;

import android.content.Context;
import android.content.om.FabricatedOverlay;
import android.os.SystemClock;
import android.util.TypedValue;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.PluginPrefs;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import dev.novacain.arc.colorengine.logic.ColorMapParser;
import dev.novacain.arc.colorengine.logic.ColorMath;
import dev.novacain.arc.colorengine.logic.DebounceScheduler;
import dev.novacain.arc.colorengine.prefs.ColorConfig;

/**
 * Hooks `ThemeOverlayController.createOverlays` in SystemUI and applies/removes FabricatedOverlays.
 */
public final class SystemUiColorHooks {
    private static final String PREFIX = "arc_color_";
    private static final long DEBOUNCE_MS = 150L;

    private final Context hostContext;
    private final PluginPrefs prefs;
    private final ArcLogger logger;
    private final List<ColorMapParser.ColorRow> rows;
    private final List<String> targetPackages;
    private final DebounceScheduler scheduler;

    private volatile ColorConfig config;
    private volatile Object controller;
    private volatile String lastStamp;

    public SystemUiColorHooks(
            Context hostContext,
            PluginPrefs prefs,
            ArcLogger logger,
            List<ColorMapParser.ColorRow> rows,
            ColorConfig initialConfig
    ) {
        this.hostContext = hostContext;
        this.prefs = prefs;
        this.logger = logger;
        this.rows = rows;
        this.targetPackages = ColorMapParser.targetPackages(rows);
        this.config = initialConfig;
        this.scheduler = new DebounceScheduler(
                DebounceScheduler.newHandlerThreadBackend("arc-color-engine"),
                DEBOUNCE_MS,
                this::apply
        );
    }

    public void install(ClassLoader cl) {
        Class<?> cls = XposedHelpers.findClassIfExists("com.android.systemui.theme.ThemeOverlayController", cl);
        if (cls == null) {
            logger.w("ThemeOverlayController not found — adaptive colors disabled", null);
            return;
        }
        XposedBridge.hookAllMethods(cls, "createOverlays", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                controller = param.thisObject;
                scheduler.schedule();
            }
        });
        logger.i("color-engine hooked ThemeOverlayController (" + rows.size() + " map rows)");
    }

    public void updateConfig(ColorConfig updated) {
        this.config = updated;
        scheduler.schedule();
    }

    private void apply() {
        Object ctl = controller;
        if (ctl == null) return;
        ColorConfig cfg = this.config;
        long t0 = SystemClock.elapsedRealtime();
        try {
            Object dark = XposedHelpers.getObjectField(ctl, "mDarkColorScheme");
            Object light = XposedHelpers.getObjectField(ctl, "mLightColorScheme");
            Map<String, FabricatedOverlay> overlays = new LinkedHashMap<>();
            Map<String, Integer> counts = new LinkedHashMap<>();
            StringBuilder stamp = new StringBuilder();

            if (cfg.enabled && dark != null && light != null) {
                ColorMath.ShadeLookup lightLookup = (pal, sh) -> schemeColor(light, pal, sh);
                ColorMath.ShadeLookup darkLookup = (pal, sh) -> schemeColor(dark, pal, sh);
                List<ColorMath.ColorEntry> entries = buildEntries(cfg, lightLookup, darkLookup);
                ColorMath.separate(entries, lightLookup, false);
                ColorMath.separate(entries, darkLookup, true);
                buildOverlays(entries, overlays, counts, stamp);
            }

            commitOverlays(overlays);
            String hash = Integer.toHexString(stamp.toString().hashCode());
            if (!hash.equals(lastStamp)) {
                lastStamp = hash;
                prefs.putString(ColorConfig.WIDGETS_STAMP_KEY, hash);
            }
            logger.d("colors " + (overlays.isEmpty() ? "removed" : "applied " + counts)
                    + " in " + (SystemClock.elapsedRealtime() - t0) + " ms");
        } catch (Throwable t) {
            logger.e("color-engine apply failed", t);
        }
    }

    private List<ColorMath.ColorEntry> buildEntries(
            ColorConfig cfg,
            ColorMath.ShadeLookup lightLookup,
            ColorMath.ShadeLookup darkLookup
    ) {
        List<ColorMath.ColorEntry> list = new ArrayList<>(rows.size());
        for (ColorMapParser.ColorRow r : rows) {
            boolean widget = r.isWidget();
            ColorConfig.Area ar = cfg.area(ColorMath.area(r.role, widget));
            if (ar == null || !ar.on) continue;
            ColorConfig.Area tint = (ColorMath.isForeground(r.role) || "WON".equals(r.role))
                    ? cfg.area("active")
                    : ("WBG".equals(r.role) && cfg.area("icons").on ? cfg.area("icons") : ar);
            ColorMath.ColorEntry e = new ColorMath.ColorEntry(
                    r.pkg, r.name, r.role, widget,
                    ColorMath.paletteMethod(tint.palette), tint.strength, r.day, r.night
            );
            if (e.day >= 0) {
                e.dayShade = ColorMath.shade(r.role, e.day, cfg.vivid, tint.tone);
                e.cd = ColorMath.mixRgb(lightLookup, e.paletteMethod, e.dayShade, e.day, e.strength);
            }
            if (e.night >= 0) {
                e.nightShade = ColorMath.shade(r.role, e.night, cfg.vivid, tint.tone);
                e.cn = ColorMath.mixRgb(darkLookup, e.paletteMethod, e.nightShade, e.night, e.strength);
            }
            list.add(e);
        }
        return list;
    }

    private void buildOverlays(
            List<ColorMath.ColorEntry> entries,
            Map<String, FabricatedOverlay> overlays,
            Map<String, Integer> counts,
            StringBuilder stamp
    ) throws Exception {
        String owner = hostContext.getPackageName();
        Class<?> builderCls = Class.forName("android.content.om.FabricatedOverlay$Builder");
        for (ColorMath.ColorEntry e : entries) {
            FabricatedOverlay fo = overlays.get(e.pkg);
            if (fo == null) {
                Object fb = builderCls.getConstructor(String.class, String.class, String.class)
                        .newInstance(owner, PREFIX + e.pkg.replace('.', '_'), e.pkg);
                fo = (FabricatedOverlay) builderCls.getMethod("build").invoke(fb);
                overlays.put(e.pkg, fo);
            }
            String res = e.pkg + ":color/" + e.name;
            if (e.day >= 0) fo.setResourceValue(res, TypedValue.TYPE_INT_COLOR_ARGB8, e.cd, "");
            if (e.night >= 0) fo.setResourceValue(res, TypedValue.TYPE_INT_COLOR_ARGB8, e.cn, "night");
            if (e.widget || "com.nothing.launcher".equals(e.pkg)) {
                stamp.append(e.name).append(e.cd).append(e.cn);
            }
            counts.merge(e.pkg, 1, Integer::sum);
        }
    }

    private void commitOverlays(Map<String, FabricatedOverlay> overlays) throws Exception {
        Object om = hostContext.getSystemService("overlay");
        if (om == null) return;
        Class<?> txb = Class.forName("android.content.om.OverlayManagerTransaction$Builder");
        Class<?> oid = Class.forName("android.content.om.OverlayIdentifier");
        Method commit = om.getClass().getMethod("commit", Class.forName("android.content.om.OverlayManagerTransaction"));
        int user = (Integer) XposedHelpers.callStaticMethod(Class.forName("android.app.ActivityManager"), "getCurrentUser");
        String owner = hostContext.getPackageName();

        for (String pkg : targetPackages) {
            Object b = txb.getConstructor().newInstance();
            FabricatedOverlay fo = overlays.get(pkg);
            try {
                if (fo != null) {
                    txb.getMethod("registerFabricatedOverlay", FabricatedOverlay.class).invoke(b, fo);
                    txb.getMethod("setEnabled", oid, boolean.class, int.class).invoke(b, fo.getIdentifier(), true, user);
                } else {
                    Object id = oid.getConstructor(String.class, String.class)
                            .newInstance(owner, PREFIX + pkg.replace('.', '_'));
                    txb.getMethod("unregisterFabricatedOverlay", oid).invoke(b, id);
                }
                commit.invoke(om, txb.getMethod("build").invoke(b));
            } catch (InvocationTargetException e) {
                if (fo != null) logger.w("color overlay failed for " + pkg, e.getCause());
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static int schemeColor(Object scheme, String paletteMethod, int shade) {
        Object pal = XposedHelpers.callMethod(scheme, paletteMethod);
        Map<Integer, Integer> map = (Map<Integer, Integer>) XposedHelpers.getObjectField(pal, "allShadesMapped");
        Integer c = map.get(shade);
        return c != null ? (0xFF000000 | c) : 0;
    }
}
