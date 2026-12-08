package dev.novacain.arc.motion.hooks;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Matrix;
import android.graphics.PointF;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.FloatProperty;
import android.util.TypedValue;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import dev.novacain.arc.motion.mirror.VideoWindowStretch;
import dev.novacain.arc.motion.pipeline.MotionFramePipeline;
import dev.novacain.arc.motion.prefs.MotionConfig;
import dev.novacain.arc.motion.symbols.MotionSymbols;

/**
 * Launcher (`com.nothing.launcher`) spring, warp, resource, home-zoom, and depth-gate hooks.
 */
public final class LauncherAnimHooks {
    private static final String LAUNCHER_PKG = "com.nothing.launcher";
    private static final float MAX_OVERSHOOT = 1.25f;

    private enum Kind { STIFF_X, STIFF_Y, SCALE_STIFF, DAMP, SCALE_DAMP, HOME_SCALE }

    private final Context hostContext;
    private final MotionFramePipeline pipeline;
    private final MotionSymbols symbols;
    private final ArcLogger logger;
    private final Set<Class<?>> hookedSprings = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private volatile Map<Integer, Kind> floatIds;
    private int blurDimenId;
    private int blurIntId;
    private Class<?> updateListenerInterface;

    public LauncherAnimHooks(
            Context hostContext,
            MotionFramePipeline pipeline,
            MotionSymbols symbols,
            ArcLogger logger
    ) {
        this.hostContext = hostContext;
        this.pipeline = pipeline;
        this.symbols = symbols;
        this.logger = logger;
    }

    public void install(ClassLoader loader) {
        this.updateListenerInterface = symbols.resolveClass(MotionSymbols.RECTF_SPRING_LISTENER, loader);
        hookWarp(loader);
        hookSwipeVelocity(loader);
        hookSprings(loader);
        hookDefaultSpringConfig(loader);
        hookResources();
        hookHomeContent(loader);
        hookDepthGate(loader);
        if (logger != null) logger.i("arc-motion: launcher animation hooks installed");
    }

    private void hookWarp(ClassLoader loader) {
        Class<?> sp = symbols.resolveClass(MotionSymbols.SURFACE_PROPERTIES, loader);
        if (sp == null) return;
        VideoWindowStretch videoStretch = VideoWindowStretch.find(sp, symbols, logger);
        XposedHelpers.findAndHookMethod(sp, "setMatrix", Matrix.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                MotionFramePipeline.WarpHandler warp = pipeline.currentWarp();
                MotionFramePipeline.DockProbeSink sink = pipeline.dockSink();
                if (videoStretch != null && sink != null && sink.isActive()) {
                    sink.beforeNativeMatrix(warp == null ? null : warp.anim(),
                            videoStretch.surface(p.thisObject), videoStretch.transaction(p.thisObject));
                }
                if (warp == null) return;
                if (warp.isVideoFrame()) warp.clearWarped();
                boolean keepProjection = warp.isVideoFrame() && warp.isProbeFrame() && videoStretch != null
                        && sink != null && sink.ownsProjectionSurface(warp.anim(), videoStretch.surface(p.thisObject));
                if (warp.warpMatrix((Matrix) p.args[0], keepProjection)) {
                    p.args[0] = warp.matrix();
                    if (warp.isVideoFrame() && videoStretch != null) {
                        videoStretch.apply(p.thisObject, warp.stretchBounds(), warp.stretchX(), warp.stretchY());
                    }
                } else if (warp.isVideoFrame() && videoStretch != null) {
                    videoStretch.clear(p.thisObject);
                    if (sink != null && sink.isTestingLiveMirror()) {
                        sink.restoreWhenUnwarped(warp.anim(), videoStretch.surface(p.thisObject),
                                videoStretch.transaction(p.thisObject));
                    }
                }
            }
        });
        if (videoStretch != null) {
            XposedHelpers.findAndHookMethod(sp, "setAlpha", float.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    MotionFramePipeline.WarpHandler warp = pipeline.currentWarp();
                    MotionFramePipeline.DockProbeSink sink = pipeline.dockSink();
                    if (warp != null && warp.isVideoFrame() && sink != null && sink.isActive()) {
                        p.args[0] = sink.resolveAlpha(warp.anim(), videoStretch.surface(p.thisObject), (Float) p.args[0]);
                    }
                }
            });
        }
        XposedHelpers.findAndHookMethod(sp, "setWindowCrop", Rect.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                MotionFramePipeline.WarpHandler warp = pipeline.currentWarp();
                if (warp != null && warp.isWarped()) p.args[0] = warp.crop();
            }
        });
        XposedHelpers.findAndHookMethod(sp, "setCornerRadius", float.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                MotionFramePipeline.WarpHandler warp = pipeline.currentWarp();
                if (warp == null || !warp.isWarped()) return;
                float radius = warp.radius((Float) p.args[0]);
                p.args[0] = radius;
                MotionFramePipeline.DockProbeSink sink = pipeline.dockSink();
                if (warp.isVideoFrame() && videoStretch != null && warp.probeSource() != null
                        && sink != null && sink.isActive()) {
                    var surface = videoStretch.surface(p.thisObject);
                    if (sink.isTestingLiveMirror()) {
                        sink.project(warp.anim(), surface, videoStretch.transaction(p.thisObject),
                                warp.matrix(), warp.matrixValues(), warp.crop(), warp.probeSource(),
                                radius, warp.probeScale());
                    } else {
                        sink.onMetrics(warp.anim(), surface, warp.crop(), warp.probeSource(),
                                radius * warp.probeScale());
                    }
                }
            }
        });
    }

    private void hookSwipeVelocity(ClassLoader loader) {
        Class<?> swipe = symbols.resolveClass(MotionSymbols.ABS_SWIPE_UP_HANDLER, loader);
        if (swipe == null) return;
        XposedBridge.hookAllMethods(swipe, "handleNormalGestureEnd", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                for (Object a : p.args) {
                    if (a instanceof PointF v) {
                        pipeline.recordGestureVelocity(v.x, v.y, SystemClock.uptimeMillis());
                    }
                }
            }
        });
    }

    private void hookSprings(ClassLoader loader) {
        Class<?> spring = symbols.resolveClass(MotionSymbols.RECTF_SPRING_ANIM, loader);
        if (spring == null) return;
        hookSpringClass(spring);
        XposedBridge.hookAllConstructors(spring, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                Class<?> c = p.thisObject.getClass();
                if (c != spring && hookedSprings.add(c)) {
                    hookSpringClass(c);
                }
            }
        });
    }

    private void hookSpringClass(Class<?> c) {
        XposedBridge.hookAllMethods(c, "start", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    int direction = XposedHelpers.getIntField(p.thisObject, "mAnimDirection");
                    pipeline.enterDirection(direction);
                    MotionFramePipeline.DockProbeSink sink = pipeline.dockSink();
                    if (direction != 1 && sink != null) {
                        sink.onSpringCancel(p.thisObject, true);
                    }
                } catch (Throwable ignored) {
                }
                for (Object a : p.args) {
                    if (a instanceof PointF) {
                        XposedHelpers.setAdditionalInstanceField(p.thisObject, "ntVel", a);
                    }
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                pipeline.exitDirection();
                if (pipeline.config().overridesLauncher()) {
                    raiseCeiling(p.thisObject);
                }
            }
        });
        XposedBridge.hookAllMethods(c, "addOnUpdateListener", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                Object l = p.args[0];
                if (l == null || Proxy.isProxyClass(l.getClass()) || updateListenerInterface == null) return;
                try {
                    p.args[0] = OvershootListener.wrap(
                            p.thisObject, l, updateListenerInterface, pipeline, symbols, logger);
                } catch (Throwable t) {
                    if (logger != null) logger.w("arc-motion: spring wrapper failed", t);
                }
            }
        });
        XposedBridge.hookAllMethods(c, "cancel", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                MotionFramePipeline.DockProbeSink sink = pipeline.dockSink();
                if (sink != null) sink.onSpringCancel(p.thisObject, false);
            }
        });
    }

    private void hookDefaultSpringConfig(ClassLoader loader) {
        Class<?> config = symbols.resolveClass(MotionSymbols.DEFAULT_SPRING_CONFIG, loader);
        if (config == null) return;
        XposedBridge.hookAllConstructors(config, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                if (p.args.length == 5 && p.args[4] instanceof Integer dir) {
                    pipeline.enterDirection(dir);
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                if (p.args.length == 5) {
                    pipeline.exitDirection();
                }
            }
        });
    }

    private void raiseCeiling(Object anim) {
        try {
            Object scale = XposedHelpers.getObjectField(anim, "mRectScaleAnim");
            if (scale != null) {
                XposedHelpers.callMethod(scale, "setMaxValue", MAX_OVERSHOOT);
                return;
            }
        } catch (Throwable ignored) {
        }
        try {
            for (Field f : anim.getClass().getDeclaredFields()) {
                if (f.getType().isPrimitive()) continue;
                f.setAccessible(true);
                Object h = f.get(anim);
                if (h == null || !hasKey(h, "rect_scale")) continue;
                Field ceiling = null;
                int found = 0;
                for (Field g : h.getClass().getDeclaredFields()) {
                    if (g.getType() != float.class || Modifier.isStatic(g.getModifiers())) continue;
                    g.setAccessible(true);
                    if (g.getFloat(h) == 1f) {
                        ceiling = g;
                        found++;
                    }
                }
                if (found == 1 && ceiling != null) ceiling.setFloat(h, MAX_OVERSHOOT);
                return;
            }
        } catch (Throwable t) {
            if (logger != null) logger.w("arc-motion: spring cap raise failed", t);
        }
    }

    private static boolean hasKey(Object holder, String key) throws IllegalAccessException {
        for (Field g : holder.getClass().getDeclaredFields()) {
            if (g.getType() != String.class || Modifier.isStatic(g.getModifiers())) continue;
            g.setAccessible(true);
            if (key.equals(g.get(holder))) return true;
        }
        return false;
    }

    private synchronized Map<Integer, Kind> resolveResourceIds() {
        if (floatIds != null) return floatIds;
        if (hostContext == null) return Collections.emptyMap();
        Resources r = hostContext.getResources();
        Map<Integer, Kind> m = new HashMap<>();
        String[][] names = {
                {"swipe_up_rect_xy_stiffness", "STIFF_X"}, {"swipe_up_rect_x_stiffness", "STIFF_X"},
                {"swipe_up_rect_y_stiffness", "STIFF_Y"}, {"swipe_up_rect_x_stiffness_v3", "STIFF_X"},
                {"swipe_up_rect_y_stiffness_v3", "STIFF_Y"},
                {"swipe_up_rect_xy_damping_ratio", "DAMP"}, {"swipe_up_rect_x_damping_ratio", "DAMP"},
                {"swipe_up_rect_y_damping_ratio", "DAMP"}, {"swipe_up_rect_x_damping_ratio_v3", "DAMP"},
                {"swipe_up_rect_y_damping_ratio_v3", "DAMP"},
                {"swipe_up_rect_scale_stiffness", "SCALE_STIFF"}, {"swipe_up_rect_scale_higher_stiffness", "SCALE_STIFF"},
                {"swipe_up_rect_scale_stiffness_v3", "SCALE_STIFF"},
                {"swipe_up_rect_scale_damping_ratio", "SCALE_DAMP"}, {"swipe_up_rect_scale_damping_ratio_v3", "SCALE_DAMP"},
                {"workspace_content_scale", "HOME_SCALE"}
        };
        for (String[] n : names) {
            int id = r.getIdentifier(n[0], "dimen", LAUNCHER_PKG);
            if (id != 0) m.put(id, Kind.valueOf(n[1]));
        }
        blurDimenId = r.getIdentifier("max_depth_blur_radius_enhanced", "dimen", LAUNCHER_PKG);
        blurIntId = r.getIdentifier("max_depth_blur_radius", "integer", LAUNCHER_PKG);
        floatIds = m;
        return m;
    }

    private static boolean isLauncherResource(Resources r, int id) {
        try {
            return LAUNCHER_PKG.equals(r.getResourcePackageName(id));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void hookResources() {
        XposedHelpers.findAndHookMethod(Resources.class, "getFloat", int.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                MotionConfig a = pipeline.config();
                if (!a.overridesLauncher()) return;
                Resources r = (Resources) p.thisObject;
                int id = (Integer) p.args[0];
                Kind k = resolveResourceIds().get(id);
                if (k == null || !isLauncherResource(r, id)) return;
                Integer dir = pipeline.currentDirection();
                boolean open = dir != null && dir == 1;
                float stiff = open ? a.openStiffness : a.closeStiffness;
                float damp = open ? a.openDamping : a.closeDamping;
                switch (k) {
                    case STIFF_X -> p.setResult(stiff);
                    case STIFF_Y -> p.setResult(a.colorOs() ? stiff : stiff * 0.92f);
                    case SCALE_STIFF -> p.setResult(a.colorOs() ? stiff : stiff * 1.11f);
                    case DAMP, SCALE_DAMP -> p.setResult(damp);
                    case HOME_SCALE -> p.setResult(a.homeScale);
                }
            }
        });
        XposedHelpers.findAndHookMethod(Resources.class, "getDimensionPixelSize", int.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                Resources r = (Resources) p.thisObject;
                int id = (Integer) p.args[0];
                if (floatIds == null) resolveResourceIds();
                if (id != blurDimenId || blurDimenId == 0) return;
                MotionConfig a = pipeline.config();
                if (!a.overridesLauncher() || !isLauncherResource(r, id)) return;
                p.setResult(Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, a.blur, r.getDisplayMetrics())));
            }
        });
        XposedHelpers.findAndHookMethod(Resources.class, "getInteger", int.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                Resources r = (Resources) p.thisObject;
                int id = (Integer) p.args[0];
                if (floatIds == null) resolveResourceIds();
                if (id != blurIntId || blurIntId == 0) return;
                MotionConfig a = pipeline.config();
                if (!a.overridesLauncher() || !isLauncherResource(r, id)) return;
                p.setResult(Math.round(a.blur * 23f / 34f));
            }
        });
    }

    private void hookHomeContent(ClassLoader loader) {
        try {
            Class<?> launcher = symbols.resolveClass(MotionSymbols.NT_LAUNCHER, loader);
            if (launcher == null) return;
            Class<?> manager = launcher.getMethod("getLauncherContentAnimManager").getReturnType();
            Set<Class<?>> animators = new HashSet<>();
            for (Field f : manager.getDeclaredFields()) {
                for (Method m : f.getType().getDeclaredMethods()) {
                    Class<?>[] t = m.getParameterTypes();
                    if (t.length == 3 && t[0] == float.class && t[1] == float.class && t[2] == FloatProperty.class) {
                        animators.add(f.getType());
                    }
                }
            }
            for (Class<?> c : animators) {
                for (Method m : c.getDeclaredMethods()) {
                    Class<?>[] t = m.getParameterTypes();
                    if (t.length != 3 || t[0] != float.class || t[1] != float.class || t[2] != FloatProperty.class) continue;
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam p) {
                            MotionConfig a = pipeline.config();
                            if (!a.overridesLauncher()) return;
                            String name = ((FloatProperty<?>) p.args[2]).getName();
                            if (name == null || !(name.startsWith("workspace_scale") || name.startsWith("hotseat_scale"))) return;
                            for (int i = 0; i < 2; i++) {
                                if (Math.abs((Float) p.args[i] - 0.95f) < 0.0001f) p.args[i] = a.homeScale;
                            }
                        }
                    });
                }
            }
        } catch (Throwable t) {
            if (logger != null) logger.w("arc-motion: home zoom hook unavailable", t);
        }
    }

    private void hookDepthGate(ClassLoader loader) {
        Method b = symbols.resolveDepthGate(loader);
        if (b == null) return;
        XposedBridge.hookMethod(b, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                MotionConfig a = pipeline.config();
                if (a.overridesLauncher() && a.depth) p.setResult(true);
            }
        });
    }
}
