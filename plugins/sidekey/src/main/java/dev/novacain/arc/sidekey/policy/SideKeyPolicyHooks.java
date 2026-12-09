package dev.novacain.arc.sidekey.policy;

import android.content.Context;
import android.content.Intent;
import android.hardware.input.InputManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyEvent;
import android.view.ViewConfiguration;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.PluginPrefs;
import com.novacain.arc.sdk.services.SymbolResolver;

import java.lang.reflect.Method;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dev.novacain.arc.sidekey.logic.LiquidPillGeometry;
import dev.novacain.arc.sidekey.logic.SideKeyGesture;
import dev.novacain.arc.sidekey.logic.SideKeySymbols;
import dev.novacain.arc.sidekey.prefs.SideKeyBinding;
import dev.novacain.arc.sidekey.prefs.SideKeyConfig;

/**
 * `system_server` policy hooks (`PhoneWindowManager.interceptKeyBeforeQueueing` + `init`).
 * All IPC / pref writes run off the key-intercept thread; all hook exceptions are caught and logged.
 */
public final class SideKeyPolicyHooks {
    // WindowManagerPolicyConstants.FLAG_INJECTED in the Galaga policy callback.
    private static final int POLICY_FLAG_INJECTED = 0x01000000;
    public static final String EVENT_ACTION = "dev.novacain.arc.SIDE_KEY_EVENT";
    public static final String SENDER_PERMISSION = "android.permission.INTERNAL_SYSTEM_WINDOW";
    public static final String EXTRA_PROTOCOL = "protocol";

    private final ArcContext arcContext;
    private final ArcLogger logger;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "arc-sidekey-policy-bg");
        t.setDaemon(true);
        return t;
    });

    private volatile SideKeyPolicyEngine engine;
    private volatile Context policyContext;
    private volatile int bootCount = -1;
    private volatile KeyEvent lastTemplate;
    private volatile Object inputManager;
    private volatile Method injectMethod;

    public SideKeyPolicyHooks(ArcContext arcContext) {
        this.arcContext = arcContext;
        this.logger = arcContext.getLogger();
    }

    public void install() {
        try {
            SymbolResolver resolver = arcContext.getServices().getSymbolResolver();
            Class<?> policyClass = resolver.resolveClass(
                    SideKeySymbols.PHONE_WINDOW_MANAGER,
                    arcContext.getHostClassLoader(),
                    null
            );
            if (policyClass == null) {
                logger.w("sidekey: PhoneWindowManager absent in system_server", null);
                return;
            }

            boolean attached = false;
            for (Method method : policyClass.getDeclaredMethods()) {
                Class<?>[] params = method.getParameterTypes();
                if (!"interceptKeyBeforeQueueing".equals(method.getName())
                        || method.getReturnType() != int.class
                        || params.length != 2
                        || params[0] != KeyEvent.class
                        || params[1] != int.class) {
                    continue;
                }
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            SideKeyPolicyEngine current = engine;
                            if (current == null || !(param.args[0] instanceof KeyEvent event)
                                    || ((int) param.args[1] & POLICY_FLAG_INJECTED) != 0) return;
                            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0
                                    && current.currentConfig().matches(event.getKeyCode(), event.getScanCode())) {
                                lastTemplate = new KeyEvent(event);
                            }
                            boolean consumed = current.handleKey(
                                    event.getAction(),
                                    event.getKeyCode(),
                                    event.getScanCode(),
                                    event.getDeviceId(),
                                    event.getRepeatCount(),
                                    event.getFlags(),
                                    event.getDownTime(),
                                    SystemClock.uptimeMillis(),
                                    SystemClock.elapsedRealtime(),
                                    bootCount,
                                    event.isCanceled()
                            );
                            if (consumed) {
                                param.setResult(0);
                            }
                        } catch (Throwable t) {
                            logger.e("sidekey: interceptKeyBeforeQueueing error", t);
                        }
                    }
                });
                attached = true;
                logger.i("sidekey: hooked " + method.toGenericString());
            }

            if (!attached) {
                logger.w("sidekey: no interceptKeyBeforeQueueing method matched", null);
                return;
            }

            if (arcContext.getHostContext() != null) {
                main.post(() -> initEngine(arcContext.getHostContext()));
            }

            XposedBridge.hookAllMethods(policyClass, "init", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        for (Object arg : param.args) {
                            if (arg instanceof Context ctx) {
                                main.post(() -> initEngine(ctx));
                                return;
                            }
                        }
                    } catch (Throwable t) {
                        logger.e("sidekey: PhoneWindowManager.init hook error", t);
                    }
                }
            });
        } catch (Throwable t) {
            logger.e("sidekey: failed to install policy hooks", t);
        }
    }

    public synchronized void onPrefsChanged(PluginPrefs prefs) {
        SideKeyConfig next = SideKeyConfig.fromPrefs(prefs);
        SideKeyPolicyEngine current = engine;
        if (current != null) {
            current.updateConfig(next);
        }
    }

    private synchronized void initEngine(Context ctx) {
        if (engine != null || ctx == null) return;
        try {
            policyContext = ctx;
            bootCount = readBootCount(ctx);
            resolveInputInjection(ctx);
            final Runnable[] timerRef = new Runnable[1];
            final Runnable[] watchdogRef = new Runnable[1];
            SideKeyConfig initial = SideKeyConfig.fromPrefs(arcContext.getPrefs());
            SideKeyPolicyEngine created = new SideKeyPolicyEngine(
                    initial,
                    ViewConfiguration.getDoubleTapTimeout(),
                    ViewConfiguration.getLongPressTimeout(),
                    injectMethod != null,
                    new SideKeyPolicyEngine.Callbacks() {
                        @Override
                        public void emit(int kind, String phase, String action, String app) {
                            SideKeyPolicyHooks.this.emit(kind, phase, action, app);
                        }

                        @Override
                        public void scheduleTimer(long delayMs) {
                            main.postDelayed(timerRef[0], delayMs);
                        }

                        @Override
                        public void cancelTimer() {
                            main.removeCallbacks(timerRef[0]);
                        }

                        @Override
                        public void scheduleWatchdog(long delayMs) {
                            main.postDelayed(watchdogRef[0], delayMs);
                        }

                        @Override
                        public void cancelWatchdog() {
                            main.removeCallbacks(watchdogRef[0]);
                        }

                        @Override
                        public void onLearned(SideKeyBinding binding) {
                            bgExecutor.execute(() -> {
                                try {
                                    if (arcContext.getPrefs().putString(SideKeyBinding.PREF_KEY, binding.encode())) {
                                        SideKeyPolicyHooks.this.emit(SideKeyConfig.ESSENTIAL, "learned", "", "");
                                    } else {
                                        logger.w("sidekey: provider rejected learned key", null);
                                    }
                                } catch (Throwable t) {
                                    logger.e("sidekey: failed to persist learned key", t);
                                }
                            });
                        }

                        @Override
                        public void performAction(SideKeyGesture.Gesture gesture, SideKeyConfig snapshot) {
                            dispatchAction(gesture, snapshot);
                        }
                    }
            );
            timerRef[0] = () -> {
                try {
                    created.onTimerTick(SystemClock.uptimeMillis());
                } catch (Throwable t) {
                    created.onWatchdogTimeout();
                    logger.e("sidekey: gesture timer error", t);
                }
            };
            watchdogRef[0] = created::onWatchdogTimeout;
            engine = created;
            if (bootCount >= 0) {
                bgExecutor.execute(() -> {
                    if (!arcContext.getPrefs().putString(SideKeyBinding.POLICY_BOOT_KEY, Integer.toString(bootCount))) {
                        logger.w("sidekey: could not report policy readiness", null);
                    }
                });
            }
            logger.i("sidekey: policy engine initialized (replayReady=" + (injectMethod != null) + ")");
        } catch (Throwable t) {
            logger.e("sidekey: policy init failed", t);
        }
    }

    private void resolveInputInjection(Context ctx) {
        try {
            Object im = ctx.getSystemService(InputManager.class);
            Method m = SideKeySymbols.resolveInjectMethod(im != null ? im.getClass() : null);
            if (m != null) {
                inputManager = im;
                injectMethod = m;
                return;
            }
        } catch (Throwable ignored) {
        }
        try {
            Class<?> globalCls = arcContext.getServices().getSymbolResolver().resolveClass(
                    SideKeySymbols.INPUT_MANAGER_GLOBAL,
                    arcContext.getHostClassLoader(),
                    null
            );
            if (globalCls != null) {
                Object im = XposedHelpers.callStaticMethod(globalCls, "getInstance");
                Method m = SideKeySymbols.resolveInjectMethod(im != null ? im.getClass() : null);
                if (m != null) {
                    inputManager = im;
                    injectMethod = m;
                }
            }
        } catch (Throwable t) {
            logger.w("sidekey: input injection unavailable", t);
        }
    }

    private void dispatchAction(SideKeyGesture.Gesture kind, SideKeyConfig snapshot) {
        int slot = kind.ordinal();
        String action = snapshot.actions[slot];
        String app = snapshot.apps[slot];
        if ("none".equals(action)) return;
        KeyEvent physical = lastTemplate;
        main.post(() -> {
            SideKeyPolicyEngine current = engine;
            SideKeyConfig live = current != null ? current.currentConfig() : snapshot;
            if (!live.enabled || !live.remap) return;
            try {
                if ("stock".equals(action)) {
                    if (physical == null) return;
                    replay(physical, kind);
                    emit(SideKeyConfig.ESSENTIAL, "result", action, "");
                } else if ("screenshot".equals(action)) {
                    LiquidPillGeometry.runScreenshotSequence(
                            () -> emit(SideKeyConfig.ESSENTIAL, "prepare", "screenshot", ""),
                            () -> {
                                try {
                                    injectPair(KeyEvent.KEYCODE_SYSRQ, 0, -1, 0, 0, 30L);
                                    return true;
                                } catch (Throwable t) {
                                    logger.e("sidekey: screenshot inject failed", t);
                                    return false;
                                }
                            },
                            () -> emit(SideKeyConfig.ESSENTIAL, "result", "screenshot", ""),
                            () -> emit(SideKeyConfig.ESSENTIAL, "error", "screenshot", ""),
                            main::postDelayed
                    );
                } else {
                    emit(SideKeyConfig.ESSENTIAL, "action", action, app);
                }
            } catch (Throwable t) {
                logger.e("sidekey: action dispatch failed", t);
                emit(SideKeyConfig.ESSENTIAL, "error", action, "");
            }
        });
    }

    private void replay(KeyEvent original, SideKeyGesture.Gesture gesture) throws Exception {
        long hold = gesture == SideKeyGesture.Gesture.HOLD
                ? ViewConfiguration.getLongPressTimeout() + 80L
                : 30L;
        injectPair(
                original.getKeyCode(),
                original.getScanCode(),
                original.getDeviceId(),
                original.getMetaState(),
                original.getSource(),
                hold
        );
        if (gesture == SideKeyGesture.Gesture.DOUBLE) {
            main.postDelayed(() -> {
                try {
                    injectPair(
                            original.getKeyCode(),
                            original.getScanCode(),
                            original.getDeviceId(),
                            original.getMetaState(),
                            original.getSource(),
                            30L
                    );
                } catch (Throwable t) {
                    logger.e("sidekey: double replay failed", t);
                }
            }, 100L);
        }
    }

    private void injectPair(int code, int scan, int device, int meta, int source, long duration) throws Exception {
        Method m = injectMethod;
        Object im = inputManager;
        if (m == null || im == null) throw new IllegalStateException("Input injection unavailable");
        long now = SystemClock.uptimeMillis();
        int flags = KeyEvent.FLAG_FROM_SYSTEM | KeyEvent.FLAG_FALLBACK;
        int inputSource = source == 0 ? InputDevice.SOURCE_KEYBOARD : source;
        KeyEvent down = new KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, meta, device, scan, flags, inputSource);
        if (!Boolean.TRUE.equals(m.invoke(im, down, 0))) {
            throw new IllegalStateException("Input rejected");
        }
        if (duration > ViewConfiguration.getLongPressTimeout()) {
            main.postDelayed(() -> {
                try {
                    KeyEvent repeat = new KeyEvent(
                            now, SystemClock.uptimeMillis(), KeyEvent.ACTION_DOWN, code, 1,
                            meta, device, scan, flags | KeyEvent.FLAG_LONG_PRESS, inputSource
                    );
                    m.invoke(im, repeat, 0);
                } catch (Throwable t) {
                    logger.e("sidekey: long press repeat failed", t);
                }
            }, ViewConfiguration.getLongPressTimeout());
        }
        main.postDelayed(() -> {
            try {
                KeyEvent up = new KeyEvent(
                        now, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0,
                        meta, device, scan, flags, inputSource
                );
                m.invoke(im, up, 0);
            } catch (Throwable t) {
                logger.e("sidekey: up replay failed", t);
            }
        }, duration);
    }

    private void emit(int kind, String phase, String action, String app) {
        Context ctx = policyContext;
        if (ctx == null) return;
        main.post(() -> {
            try {
                ctx.sendBroadcast(
                        new Intent(EVENT_ACTION)
                                .setPackage("com.android.systemui")
                                .putExtra(EXTRA_PROTOCOL, SideKeyConfig.GESTURE_PROTOCOL)
                                .putExtra("kind", kind)
                                .putExtra("phase", phase)
                                .putExtra("action", action)
                                .putExtra("app", app),
                        SENDER_PERMISSION
                );
            } catch (Throwable t) {
                logger.e("sidekey: broadcast emit failed", t);
            }
        });
    }

    private static int readBootCount(Context ctx) {
        if (ctx == null) return -1;
        try {
            return Settings.Global.getInt(ctx.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        } catch (Throwable ignored) {
            return -1;
        }
    }
}
