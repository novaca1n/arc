package dev.novacain.arc.sidekey.launcher;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.hardware.display.DisplayManager;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;
import android.view.WindowManager;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.PluginPrefs;
import com.novacain.arc.sdk.services.SymbolResolver;
import com.novacain.arc.sdk.services.TransitionCoordinator;
import com.novacain.arc.sdk.services.TransitionRect;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import dev.novacain.arc.sidekey.logic.ButtonMorph;
import dev.novacain.arc.sidekey.logic.SideKeyReturnTarget;
import dev.novacain.arc.sidekey.logic.SideKeySymbols;
import dev.novacain.arc.sidekey.logic.ArcOverlayStyle;
import dev.novacain.arc.sidekey.policy.SideKeyPolicyHooks;
import dev.novacain.arc.sidekey.prefs.SideKeyConfig;

/**
 * Launcher (`com.nothing.launcher`) return-to-button transition hooks.
 * Coordinates with sibling plugins (such as `arc-motion`) via [TransitionCoordinator].
 */
public final class SideKeyAppReturnHooks {
    public static final String OWNER_ID = "dev.novacain.arc.sidekey";
    public static final String QUERY_ACTION = "dev.novacain.arc.MEDIA_RETURN_QUERY";
    private static final String TARGET_ACTION = "dev.novacain.arc.MEDIA_RETURN_TARGET";
    private static final String FIELD_TAG = "arcSideKeyReturn";

    private final ArcContext arcContext;
    private final ArcLogger logger;
    private final TransitionCoordinator coordinator;
    private final ThreadLocal<RectF> closingTarget = new ThreadLocal<>();
    private final ThreadLocal<AutoCloseable> closingClaim = new ThreadLocal<>();
    private final Set<Method> alphaHooks = ConcurrentHashMap.newKeySet();

    private volatile SideKeyConfig config;
    private volatile SideKeyReturnTarget origin;

    public SideKeyAppReturnHooks(ArcContext arcContext) {
        this.arcContext = arcContext;
        this.logger = arcContext.getLogger();
        this.coordinator = arcContext.getServices().getTransitionCoordinator();
        this.config = SideKeyConfig.fromPrefs(arcContext.getPrefs());
    }

    public static void publish(Context c, MediaController controller, int kind, ArcLogger logger) {
        if (controller == null || c == null) return;
        try {
            PendingIntent activity = controller.getSessionActivity();
            if (activity == null) return;
            int userId = ((Number) XposedHelpers.callMethod(activity.getCreatorUserHandle(), "getIdentifier")).intValue();
            c.sendBroadcast(
                    new Intent(TARGET_ACTION)
                            .setPackage("com.nothing.launcher")
                            .putExtra("package", controller.getPackageName())
                            .putExtra("kind", kind)
                            .putExtra("user", userId),
                    SideKeyPolicyHooks.SENDER_PERMISSION
            );
        } catch (Throwable t) {
            if (logger != null) logger.e("sidekey: publish media return failed", t);
        }
    }

    public static void publishActive(Context c, SideKeyConfig p, ArcLogger logger) {
        try {
            if (p == null || !p.enabled || !p.remap || !p.launcherReturn || !p.miniPlayer
                    || !SideKeyReturnTarget.hasPlayerBinding(p)) return;
            MediaSessionManager mgr = c.getSystemService(MediaSessionManager.class);
            if (mgr == null) return;
            MediaController selected = null;
            for (MediaController item : mgr.getActiveSessions(null)) {
                PlaybackState state = item.getPlaybackState();
                if (state != null && state.getState() == PlaybackState.STATE_PLAYING) {
                    selected = item;
                    break;
                }
                if (selected == null && item.getMetadata() != null) selected = item;
            }
            publish(c, selected, SideKeyConfig.ESSENTIAL, logger);
        } catch (Throwable t) {
            if (logger != null) logger.e("sidekey: publishActive failed", t);
        }
    }

    public void install() {
        try {
            ClassLoader loader = arcContext.getHostClassLoader();
            SymbolResolver resolver = arcContext.getServices().getSymbolResolver();
            Class<?> handler = resolver.resolveClass(SideKeySymbols.LAUNCHER_SWIPE_HANDLER, loader, null);
            Class<?> factory = resolver.resolveClass(SideKeySymbols.LAUNCHER_HOME_FACTORY, loader, null);
            Class<?> base = resolver.resolveClass(SideKeySymbols.BASE_HOME_FACTORY, loader, null);
            if (handler == null || factory == null || base == null) {
                logger.w("sidekey: launcher swipe classes absent, skipping return hooks", null);
                return;
            }

            Constructor<?> ctor = factory.getDeclaredConstructor(handler);
            ctor.setAccessible(true);

            XposedHelpers.findAndHookMethod(base, "getWindowTargetRect", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    Object target = XposedHelpers.getAdditionalInstanceField(p.thisObject, FIELD_TAG);
                    if (target instanceof RectF rect) {
                        p.setResult(new RectF(rect));
                    }
                }
            });
            hookAlpha(base);

            XposedBridge.hookAllMethods(handler, "createHomeAnimationFactory", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    try {
                        if (p.args.length != 8 || p.args[5] == null) return;
                        if (coordinator.isReturnTargetClaimed() && !coordinator.isClaimedBy(OWNER_ID)) {
                            return;
                        }
                        if (XposedHelpers.getObjectField(p.thisObject, "mContainer") == null
                                || XposedHelpers.getBooleanField(p.thisObject, "mIsSwipingPipToHome")
                                || Array.getLength(XposedHelpers.getObjectField(p.thisObject, "mRemoteTargetHandles")) != 1) {
                            return;
                        }
                        Context c = (Context) XposedHelpers.getObjectField(p.thisObject, "mContext");
                        RectF target = computeTarget(c, p.args[5]);
                        if (target == null) return;
                        try (AutoCloseable ignored = coordinator.claimReturnTarget(
                                OWNER_ID,
                                new TransitionRect(target.left, target.top, target.right, target.bottom),
                                true
                        )) {
                            Object replacement = ctor.newInstance(p.thisObject);
                            XposedHelpers.setAdditionalInstanceField(replacement, FIELD_TAG, target);
                            p.setResult(replacement);
                        }
                    } catch (Throwable t) {
                        logger.e("sidekey: createHomeAnimationFactory hook error", t);
                    }
                }
            });

            hookHomeButton(loader, resolver);
            registerLauncherReceivers(arcContext.getHostContext());
            logger.i("sidekey: launcher app-return hooks installed");
        } catch (Throwable t) {
            logger.e("sidekey: launcher install error", t);
        }
    }

    public void onPrefsChanged(PluginPrefs prefs) {
        config = SideKeyConfig.fromPrefs(prefs);
    }

    private void registerLauncherReceivers(Context c) {
        if (c == null) return;
        c.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context unused, Intent intent) {
                origin = new SideKeyReturnTarget(
                        intent.getStringExtra("package"),
                        intent.getIntExtra("kind", -1),
                        intent.getIntExtra("user", -1),
                        SystemClock.elapsedRealtime()
                );
            }
        }, new IntentFilter(TARGET_ACTION), SideKeyPolicyHooks.SENDER_PERMISSION,
                new Handler(Looper.getMainLooper()), Context.RECEIVER_EXPORTED);
        c.sendBroadcast(new Intent(QUERY_ACTION).setPackage("com.android.systemui"), SideKeyPolicyHooks.SENDER_PERMISSION);
    }

    private RectF computeTarget(Context c, Object remote) throws Throwable {
        SideKeyReturnTarget current = origin;
        SideKeyConfig prefs = config;
        if (c == null || current == null || remote == null) return null;
        Object task = XposedHelpers.getObjectField(remote, "taskInfo");
        if (task == null || XposedHelpers.getIntField(task, "displayId") != Display.DEFAULT_DISPLAY
                || ((Number) XposedHelpers.callMethod(task, "getActivityType")).intValue() != 1) {
            return null;
        }
        if (((Number) XposedHelpers.callMethod(task, "getWindowingMode")).intValue() != 1) return null;
        ComponentName top = (ComponentName) XposedHelpers.getObjectField(task, "topActivity");
        if (top == null || !current.matches(
                top.getPackageName(),
                XposedHelpers.getIntField(task, "userId"),
                SystemClock.elapsedRealtime(),
                prefs,
                prefs.enabled ? 1 : 0
        )) {
            return null;
        }
        WindowManager wm = c.getSystemService(WindowManager.class);
        Rect screen = wm.getMaximumWindowMetrics().getBounds();
        Display display = c.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        ButtonMorph.Anchor anchor = ButtonMorph.anchor(
                prefs.right[current.kind], prefs.y[current.kind],
                display.getRotation(), screen.width(), screen.height()
        );
        float[] b = SideKeyReturnTarget.bounds(anchor, c.getResources().getDisplayMetrics().density);
        return new RectF(b[0], b[1], b[2], b[3]);
    }

    private void hookHomeButton(ClassLoader loader, SymbolResolver resolver) {
        Class<?> manager = resolver.resolveClass(SideKeySymbols.QUICKSTEP_TRANSITION_MGR, loader, null);
        if (manager == null) return;
        XposedBridge.hookAllMethods(manager, "getClosingWindowAnimators", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    if (p.args.length != 6) return;
                    if (coordinator.isReturnTargetClaimed() && !coordinator.isClaimedBy(OWNER_ID)) {
                        return;
                    }
                    Object array = p.args[1];
                    Object closing = null;
                    for (int i = 0; i < Array.getLength(array); i++) {
                        Object item = Array.get(array, i);
                        Object task = XposedHelpers.getObjectField(item, "taskInfo");
                        if (XposedHelpers.getIntField(item, "mode") == 1
                                && task != null
                                && ((Number) XposedHelpers.callMethod(task, "getActivityType")).intValue() == 1) {
                            if (closing != null) return;
                            closing = item;
                        }
                    }
                    RectF destination = computeTarget((Context) XposedHelpers.getObjectField(p.thisObject, "mLauncher"), closing);
                    if (destination == null) return;
                    AutoCloseable claim = coordinator.claimReturnTarget(
                            OWNER_ID,
                            new TransitionRect(destination.left, destination.top, destination.right, destination.bottom),
                            true
                    );
                    closingClaim.set(claim);
                    closingTarget.set(destination);
                    p.args[2] = null;
                } catch (Throwable t) {
                    logger.e("sidekey: getClosingWindowAnimators error", t);
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                closingTarget.remove();
                AutoCloseable claim = closingClaim.get();
                closingClaim.remove();
                if (claim != null) {
                    try {
                        claim.close();
                    } catch (Throwable ignored) {
                    }
                }
            }
        });

        XposedBridge.hookAllMethods(manager, "getDefaultWindowTargetRect", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                RectF target = closingTarget.get();
                if (target != null) p.setResult(new RectF(target));
            }
        });

        Class<?> runner = resolver.resolveClass(SideKeySymbols.SPRING_ANIM_RUNNER, loader, null);
        if (runner != null) {
            XposedBridge.hookAllConstructors(runner, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    RectF target = closingTarget.get();
                    if (target == null) return;
                    try {
                        XposedHelpers.setAdditionalInstanceField(p.thisObject, FIELD_TAG, target);
                        hookAlpha(p.thisObject.getClass());
                    } catch (Throwable t) {
                        logger.e("sidekey: SpringAnimRunner ctor hook error", t);
                    }
                }
            });
        }
    }

    private void hookAlpha(Class<?> type) {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (!"getWindowAlpha".equals(m.getName())
                        || m.getReturnType() != float.class
                        || m.getParameterCount() != 1
                        || m.getParameterTypes()[0] != float.class
                        || !alphaHooks.add(m)) {
                    continue;
                }
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        if (XposedHelpers.getAdditionalInstanceField(p.thisObject, FIELD_TAG) != null) {
                            p.setResult(ArcOverlayStyle.returnOpacity((float) p.args[0], config.elasticity));
                        }
                    }
                });
            }
        }
    }
}
