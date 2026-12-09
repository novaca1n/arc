package com.novacain.arc;

import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import com.novacain.arc.bridge.XposedBridgeBackend;
import com.novacain.arc.core.ipc.ArcUris;
import com.novacain.arc.core.ipc.PrefsAccess;
import com.novacain.arc.core.ipc.RemotePluginPrefs;
import com.novacain.arc.runtime.blur.RuntimeBlurService;
import com.novacain.arc.runtime.guard.Guard;
import com.novacain.arc.runtime.loader.ArcPluginLoader;
import com.novacain.arc.runtime.loader.PluginLoadOutcome;
import com.novacain.arc.runtime.pkg.ArcPackage;
import com.novacain.arc.runtime.pkg.ArcPackageReader;
import com.novacain.arc.runtime.services.RuntimeDrawHookBus;
import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.services.DefaultArcServices;
import com.novacain.arc.sdk.services.DefaultSymbolResolver;
import com.novacain.arc.sdk.services.DefaultTransitionCoordinator;
import com.novacain.arc.sdk.services.LiquidState;
import com.novacain.arc.sdk.services.ProcessLiquidState;
import com.novacain.arc.sdk.services.TransitionCoordinator;

import java.io.InputStream;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.IXposedHookZygoteInit;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Thin Xposed entry point for `arc` (`com.novacain.arc`).
 * Contains zero hardcoded feature hooks: delegates everything to `.arc` plugins via [ArcPluginLoader].
 */
public final class XposedEntry implements IXposedHookZygoteInit, IXposedHookLoadPackage {
    private static boolean sysuiHooked;
    private static final ArcLogger XPOSED_LOGGER = new ArcLogger() {
        @Override public void d(String message) { XposedBridge.log("arc: " + message); }
        @Override public void i(String message) { XposedBridge.log("arc: " + message); }
        @Override public void w(String message, Throwable error) {
            XposedBridge.log("arc: WARN " + message + (error != null ? " — " + error : ""));
        }
        @Override public void e(String message, Throwable error) {
            XposedBridge.log("arc: ERROR " + message + (error != null ? " — " + error : ""));
        }
    };

    private static final LiquidState SHARED_LIQUID_STATE = ProcessLiquidState.shared();
    private static final RuntimeDrawHookBus SHARED_DRAW_HOOK_BUS = new RuntimeDrawHookBus(XPOSED_LOGGER);
    private static final RuntimeBlurService SHARED_BLUR_SERVICE = new RuntimeBlurService(SHARED_LIQUID_STATE, XPOSED_LOGGER);
    private static final TransitionCoordinator SHARED_TRANSITION_COORDINATOR = new DefaultTransitionCoordinator();
    private static final DefaultArcServices SHARED_SERVICES = new DefaultArcServices(
            SHARED_DRAW_HOOK_BUS,
            SHARED_BLUR_SERVICE,
            SHARED_LIQUID_STATE,
            new DefaultSymbolResolver(),
            SHARED_TRANSITION_COORDINATOR
    );

    @Override
    public void initZygote(StartupParam startupParam) {
        XposedBridgeBackend.install();
        XposedBridge.log("arc: zygote initialized; pid=" + android.os.Process.myPid());
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        XposedBridgeBackend.install();
        if (!lpparam.isFirstApplication && !"android".equals(lpparam.packageName)) return;

        final String hostPkg = lpparam.packageName;
        final String hostProc = lpparam.processName;
        if ("com.android.systemui".equals(hostPkg)) {
            if (sysuiHooked || XposedHelpers.findClassIfExists("com.android.systemui.SystemUIApplication", lpparam.classLoader) == null) {
                return;
            }
            sysuiHooked = true;
        }
        final Guard guard = "android".equals(hostPkg)
                ? Guard.Companion.forSystemServer()
                : Guard.Companion.forHostPackage(hostPkg);

        if ("android".equals(hostPkg)) {
            if (!guard.isSystemServerAllowed()) {
                XposedBridge.log("arc: system_server kill-switch active, skipping android scope");
                return;
            }
            installSystemServerCrashSafeguard(guard);
            hookSystemServerStartup(hostProc, lpparam.classLoader, guard);
            return;
        }
        boolean allowed = guard.enterHost(
                hostPkg,
                hostProc,
                (delayMs, task) -> new Handler(Looper.getMainLooper()).postDelayed(task, delayMs),
                event -> notifySafeMode(hostPkg, event)
        );
        if (!allowed) {
            XposedBridge.log("arc: safe mode active for " + hostPkg + ", hooks disabled");
            return;
        }

        final AtomicBoolean attached = new AtomicBoolean(false);
        final AtomicReference<XC_MethodHook.Unhook> attachUnhook = new AtomicReference<>();
        attachUnhook.set(XposedHelpers.findAndHookMethod(Application.class, "attach", Context.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.hasThrowable()) return;
                Context context = (Context) param.thisObject;
                if (!hostPkg.equals(context.getPackageName())) return;
                if (!attached.compareAndSet(false, true)) return;
                XC_MethodHook.Unhook handle = attachUnhook.getAndSet(null);
                if (handle != null) handle.unhook();
                scheduleAliveReport(context);
                loadHostPlugins(context, hostPkg, hostProc, lpparam.classLoader, guard);
            }
        }));
    }

    private static void hookSystemServerStartup(String hostProc, ClassLoader hostClassLoader, Guard guard) {
        try {
            Class<?> systemServer = XposedHelpers.findClass("com.android.server.SystemServer", hostClassLoader);
            AtomicBoolean started = new AtomicBoolean(false);
            var hooks = XposedBridge.hookAllMethods(systemServer, "startOtherServices", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable()) return;
                    try {
                        Object context = XposedHelpers.getObjectField(param.thisObject, "mSystemContext");
                        if (context instanceof Context ctx && started.compareAndSet(false, true)) {
                            scheduleAliveReport(ctx);
                            loadSystemServerPluginsAsync(ctx, "android", hostProc, hostClassLoader, guard);
                        }
                    } catch (Throwable t) {
                        XPOSED_LOGGER.e("system_server bootstrap failed", t);
                    }
                }
            });
            if (hooks.isEmpty()) XPOSED_LOGGER.w("system_server startup hook missing", null);
        } catch (Throwable t) {
            XPOSED_LOGGER.e("system_server startup hook failed", t);
        }
    }

    private static void loadSystemServerPluginsAsync(
            Context hostContext,
            String hostPkg,
            String hostProc,
            ClassLoader hostClassLoader,
            Guard guard
    ) {
        Thread loaderThread = new Thread(() -> SystemServerRetryRunner.run(
                SystemServerRetryRunner.COLD_START_DELAYS_MS,
                guard::isSystemServerAllowed,
                () -> loadHostPlugins(hostContext, hostPkg, hostProc, hostClassLoader, guard),
                Thread::sleep,
                () -> XposedBridge.log("arc: system_server kill-switch active, aborting android plugin load")
        ), "arc-sys-plugins");
        loaderThread.setDaemon(true);
        loaderThread.start();
    }

    private static boolean loadHostPlugins(
            Context hostContext,
            String hostPkg,
            String hostProc,
            ClassLoader hostClassLoader,
            Guard guard
    ) {
        try {
            Bundle bundle = hostContext.getContentResolver().call(
                    ArcUris.INSTANCE.getBASE_URI(),
                    PrefsAccess.METHOD_PLUGINS_FOR_HOST,
                    hostPkg,
                    null
            );
            if (bundle == null) return false;
            List<String> pluginIds = bundle.getStringArrayList("pluginIds");
            if (pluginIds == null || pluginIds.isEmpty()) return true;

            ArcPluginLoader loader = new ArcPluginLoader();
            for (String pluginId : pluginIds) {
                try (InputStream stream = hostContext.getContentResolver().openInputStream(
                        ArcUris.INSTANCE.pluginPackageUri(pluginId))) {
                    if (stream == null) continue;
                    byte[] bytes = stream.readNBytes(ArcPackageReader.MAX_ARCHIVE_BYTES + 1);
                    String expectedSha = bundle.getString("sha256:" + pluginId);
                    ArcPackage pkg = ArcPackageReader.INSTANCE.readInstalled(bytes);
                    if (expectedSha == null || !expectedSha.equals(pkg.getArchiveSha256())) {
                        throw new SecurityException("SHA-256 mismatch for plugin " + pluginId);
                    }
                    RemotePluginPrefs prefs = new RemotePluginPrefs(hostContext, pluginId, hostPkg);
                    PluginLoadOutcome outcome = loader.loadForHost(pkg, hostPkg, hostProc, hostContext, hostClassLoader, prefs, XPOSED_LOGGER, guard, SHARED_SERVICES);
                    if (outcome instanceof PluginLoadOutcome.Loaded) {
                        XposedBridge.log("arc: loaded plugin '" + pluginId + "' v" + pkg.getManifest().getVersion() + " into " + hostPkg);
                    } else if (outcome instanceof PluginLoadOutcome.Skipped) {
                        prefs.close();
                        XposedBridge.log("arc: skipped plugin '" + pluginId + "' in " + hostPkg + ": " + ((PluginLoadOutcome.Skipped) outcome).getReason());
                    } else if (outcome instanceof PluginLoadOutcome.Failed) {
                        prefs.close();
                        XposedBridge.log("arc: failed plugin '" + pluginId + "' in " + hostPkg + ": " + ((PluginLoadOutcome.Failed) outcome).getError());
                    }
                } catch (Throwable t) {
                    XposedBridge.log("arc: failed to load plugin '" + pluginId + "': " + t);
                }
            }
            return true;
        } catch (Throwable t) {
            XposedBridge.log("arc: plugin discovery failed in " + hostPkg + ": " + t);
            return false;
        }
    }

    private static void scheduleAliveReport(Context context) {
        try {
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                try {
                    context.getContentResolver().call(ArcUris.INSTANCE.getBASE_URI(), PrefsAccess.METHOD_ALIVE, null, null);
                } catch (Throwable t) {
                    XposedBridge.log("arc: alive report failed — " + t);
                }
            }, 6000L);
        } catch (Throwable ignored) {
        }
    }

    private static void installSystemServerCrashSafeguard(Guard guard) {
        try {
            Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
                try {
                    String summary = throwable.getClass().getSimpleName() + ": " + throwable.getMessage();
                    guard.tripSystemServerKillSwitch(summary.length() > 160 ? summary.substring(0, 160) : summary);
                } catch (Throwable ignored) {
                }
                if (previous != null) {
                    previous.uncaughtException(thread, throwable);
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static void notifySafeMode(String pkg, String event) {
        try {
            final AtomicBoolean sent = new AtomicBoolean(false);
            final AtomicReference<XC_MethodHook.Unhook> unhookRef = new AtomicReference<>();
            unhookRef.set(XposedHelpers.findAndHookMethod(Application.class, "onCreate", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Application app = (Application) param.thisObject;
                    if (!pkg.equals(app.getPackageName())) return;
                    if (!sent.compareAndSet(false, true)) return;
                    XC_MethodHook.Unhook handle = unhookRef.getAndSet(null);
                    if (handle != null) handle.unhook();
                    new Thread(() -> {
                        try {
                            app.getContentResolver().call(
                                    ArcUris.INSTANCE.getBASE_URI(),
                                    PrefsAccess.METHOD_GUARD_SAFE_MODE,
                                    event,
                                    null
                            );
                        } catch (Throwable t) {
                            XposedBridge.log("arc: safe mode notice failed — " + t);
                        }
                    }, "arc-safe-mode").start();
                }
            }));
        } catch (Throwable ignored) {
        }
    }
}
