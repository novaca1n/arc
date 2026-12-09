package dev.novacain.arc.sidekey.overlay;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Display;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.WindowManager;

import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.PluginPrefs;
import com.novacain.arc.sdk.services.SymbolResolver;

import dev.novacain.arc.sidekey.launcher.SideKeyAppReturnHooks;
import dev.novacain.arc.sidekey.logic.SideKeyStrings;
import dev.novacain.arc.sidekey.logic.SideKeySymbols;
import dev.novacain.arc.sidekey.player.SideKeyPlayerController;
import dev.novacain.arc.sidekey.policy.SideKeyPolicyHooks;
import dev.novacain.arc.sidekey.prefs.SideKeyConfig;

/**
 * Main-process SystemUI overlay controller (`com.android.systemui` only).
 * Manages the non-touchable trusted pulse overlay (`TYPE_STATUS_BAR_SUB_PANEL` + `PRIVATE_FLAG_TRUSTED_OVERLAY`)
 * and delegates mini-player / battery activity rendering to [SideKeyPlayerController].
 */
public final class SideKeyOverlayController {
    private final ArcContext arcContext;
    private final Context context;
    private final ArcLogger logger;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile SideKeyConfig config;
    private SideKeyActions actions;
    private SideKeyPlayerController player;
    private WindowManager windows;
    private SideKeyPulseView view;
    private int overlayType;
    private boolean attached;
    private long latestPreview;

    public SideKeyOverlayController(ArcContext arcContext) {
        this.arcContext = arcContext;
        this.context = arcContext.getHostContext();
        this.logger = arcContext.getLogger();
        this.config = SideKeyConfig.fromPrefs(arcContext.getPrefs());
    }

    public void install() {
        try {
            context.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent intent) {
                    try {
                        handleEvent(intent);
                    } catch (Throwable t) {
                        logger.e("sidekey: overlay event error", t);
                    }
                }
            }, new IntentFilter(SideKeyPolicyHooks.EVENT_ACTION), SideKeyPolicyHooks.SENDER_PERMISSION, main, Context.RECEIVER_EXPORTED);

            context.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent intent) {
                    SideKeyAppReturnHooks.publishActive(context, config, logger);
                }
            }, new IntentFilter(SideKeyAppReturnHooks.QUERY_ACTION), SideKeyPolicyHooks.SENDER_PERMISSION, main, Context.RECEIVER_EXPORTED);

            context.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent intent) {
                    clearAll();
                }
            }, new IntentFilter(Intent.ACTION_SCREEN_OFF), null, main, Context.RECEIVER_NOT_EXPORTED);

            IntentFilter power = new IntentFilter(Intent.ACTION_POWER_CONNECTED);
            power.addAction(Intent.ACTION_POWER_DISCONNECTED);
            context.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent intent) {
                    try {
                        SideKeyConfig current = config;
                        PowerManager pm = context.getSystemService(PowerManager.class);
                        if (pm != null && !pm.isInteractive()) return;
                        if (!current.enabled || !current.batteryPill || !current.batteryActivity) return;
                        if (player != null && player.isShowing()) return;
                        ensurePlayer().showBattery(SideKeyConfig.ESSENTIAL, current);
                    } catch (Throwable t) {
                        logger.e("sidekey: power receiver error", t);
                    }
                }
            }, power, null, main, Context.RECEIVER_NOT_EXPORTED);

            logger.i("sidekey: SystemUI overlay controller installed");
        } catch (Throwable t) {
            logger.e("sidekey: failed to install overlay controller", t);
        }
    }

    public void onPrefsChanged(PluginPrefs prefs) {
        SideKeyConfig next = SideKeyConfig.fromPrefs(prefs);
        config = next;
        main.post(() -> {
            SideKeyConfig current = config;
            if (actions != null && (!current.enabled || !current.remap)) {
                actions.cancelPendingTorch();
            }
            if (!current.enabled) clearAll();
            if (current.preview <= latestPreview) return;
            long age = SystemClock.elapsedRealtime() - current.preview;
            if (age < 0 || age > 1500L) return;
            latestPreview = current.preview;
            try {
                if ("battery".equals(current.previewAction) && current.batteryPill) {
                    ensurePlayer().showBattery(current.previewKind, current);
                } else if ("player".equals(current.previewAction) && current.miniPlayer) {
                    ensurePlayer().show(current.previewKind, current);
                } else {
                    previewEdge(current.previewKind, current);
                }
            } catch (Throwable t) {
                logger.e("sidekey: calibration preview failed", t);
            }
        });
    }

    private void handleEvent(Intent intent) {
        int protocol = intent.getIntExtra(SideKeyPolicyHooks.EXTRA_PROTOCOL, SideKeyConfig.GESTURE_PROTOCOL);
        if (protocol != SideKeyConfig.GESTURE_PROTOCOL) return;
        int kind = intent.getIntExtra("kind", -1);
        if (kind < 0 || kind > 3) return;
        String phase = intent.getStringExtra("phase");
        String action = intent.getStringExtra("action");
        SideKeyConfig prefs = config;
        if (!prefs.enabled) {
            clearAll();
            return;
        }
        if ("action".equals(phase)) {
            if (!prefs.remap || !SideKeyConfig.validAction(action)) return;
            if ("player".equals(action) || "battery".equals(action)) {
                boolean battery = "battery".equals(action);
                if (battery ? !prefs.batteryPill : !prefs.miniPlayer) return;
                boolean shown = battery ? ensurePlayer().showBattery(kind, prefs) : ensurePlayer().show(kind, prefs);
                if (!shown) {
                    showMessage(kind, SideKeyStrings.t("Player unavailable", "Плеер недоступен"), "error", prefs);
                }
                return;
            }
            SideKeyActions.Feedback result;
            try {
                if (actions == null) actions = new SideKeyActions(context, main);
                if ("torch".equals(action)) {
                    actions.toggleTorch(feedback -> {
                        try {
                            if (config.enabled && config.remap) {
                                showMessage(kind, feedback.message, feedback.icon, config);
                            }
                        } catch (Throwable t) {
                            logger.e("sidekey: flashlight feedback failed", t);
                        }
                    });
                    return;
                }
                result = actions.perform(action, intent.getStringExtra("app"));
            } catch (Exception e) {
                logger.e("sidekey: action failed", e);
                result = new SideKeyActions.Feedback(SideKeyStrings.t("Action unavailable", "Действие недоступно"), "error");
            }
            if (!result.message.isEmpty()) {
                showMessage(kind, result.message, result.icon, prefs);
            }
        } else if ("preview".equals(phase)) {
            previewEdge(kind, prefs);
        } else if ("learned".equals(phase)) {
            showMessage(kind, SideKeyStrings.t("Essential Key learned", "Essential Key определена"), "stock", prefs);
        } else if ("error".equals(phase)) {
            showMessage(kind, SideKeyStrings.t("Action unavailable", "Действие недоступно"), "error", prefs);
        } else if ("result".equals(phase)) {
            if ("screenshot".equals(action)) {
                showMessage(kind, SideKeyStrings.t("Screenshot", "Скриншот"), action, prefs);
            }
        } else if (prefs.feedback && ("down".equals(phase) || "up".equals(phase))) {
            SideKeyPulseView pulse = ensurePulse();
            pulse.prefs = prefs;
            pulse.press(kind, "down".equals(phase));
        }
    }

    private void previewEdge(int kind, SideKeyConfig prefs) {
        SideKeyPulseView pulse = ensurePulse();
        pulse.prefs = prefs;
        pulse.preview(kind);
    }

    private SideKeyPlayerController ensurePlayer() {
        if (player == null) {
            player = new SideKeyPlayerController(context, main, arcContext.getServices().getSymbolResolver(), logger);
        }
        return player;
    }

    private void showMessage(int kind, String message, String action, SideKeyConfig prefs) {
        try {
            SideKeyPulseView pulse = ensurePulse();
            pulse.prefs = prefs;
            pulse.showMessage(kind, message, action);
            if (kind == SideKeyConfig.ESSENTIAL && prefs.haptics) {
                pulse.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
        } catch (Throwable t) {
            logger.e("sidekey: showMessage error", t);
        }
    }

    private SideKeyPulseView ensurePulse() {
        SymbolResolver resolver = arcContext.getServices().getSymbolResolver();
        if (windows == null) {
            overlayType = SideKeySymbols.resolveStatusBarSubPanelType(resolver);
            Display display = context.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
            Context windowContext = context.createDisplayContext(display).createWindowContext(overlayType, null);
            windows = windowContext.getSystemService(WindowManager.class);
            view = new SideKeyPulseView(windowContext, this::clearPulse);
        }
        if (!attached) {
            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    -1, -1, overlayType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT
            );
            SideKeySymbols.configureOverlay(resolver, params);
            params.gravity = Gravity.TOP | Gravity.LEFT;
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            params.setFitInsetsTypes(0);
            params.setTitle("arc side keys");
            windows.addView(view, params);
            attached = true;
        }
        return view;
    }

    private void clearAll() {
        clearPulse();
        if (player != null) player.closeImmediately();
    }

    private void clearPulse() {
        if (view != null) {
            view.resetAll();
        }
        if (attached && windows != null && view != null) {
            try {
                windows.removeViewImmediate(view);
            } catch (Exception ignored) {
            }
            attached = false;
        }
    }
}
