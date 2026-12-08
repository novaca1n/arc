package dev.novacain.arc.deskmode.hooks;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.OrientationEventListener;

import com.novacain.arc.sdk.ArcLogger;

import dev.novacain.arc.deskmode.logic.DeskTrigger;
import dev.novacain.arc.deskmode.logic.DeskTriggerController;
import dev.novacain.arc.deskmode.prefs.DeskConfig;

/**
 * Monitors charging, screen, keyguard, and orientation in SystemUI and launches
 * {@code DeskActivityDelegate} via {@code com.novacain.arc/.proxy.PluginActivityProxy}.
 */
public final class DeskMonitorHooks {
    public static final String PLUGIN_ID = "dev.novacain.arc.desk-mode";
    public static final String DELEGATE_CLASS = "dev.novacain.arc.deskmode.ui.DeskActivityDelegate";
    public static final String EXTRA_AUTO = "dev.novacain.arc.deskmode.automatic";

    private static final String ARC_PACKAGE = "com.novacain.arc";
    private static final String PROXY_ACTIVITY = "com.novacain.arc.proxy.PluginActivityProxy";
    private static final String EXTRA_PLUGIN_ID = "com.novacain.arc.extra.PLUGIN_ID";
    private static final String EXTRA_COMPONENT_CLASS = "com.novacain.arc.extra.COMPONENT_CLASS";

    private final Context context;
    private final ArcLogger logger;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final PowerManager power;
    private final KeyguardManager keyguard;
    private final OrientationEventListener sensor;
    private final DeskTriggerController controller;

    private volatile DeskConfig config;
    private DeskTrigger.Posture posture = DeskTrigger.Posture.UNKNOWN;
    private boolean plugged;
    private boolean listening;

    public DeskMonitorHooks(Context context, ArcLogger logger, DeskConfig initialConfig) {
        this.context = context;
        this.logger = logger;
        this.config = initialConfig;
        this.power = context.getSystemService(PowerManager.class);
        this.keyguard = context.getSystemService(KeyguardManager.class);
        this.controller = new DeskTriggerController(
                new DeskTriggerController.Scheduler() {
                    @Override
                    public void cancel(Runnable task) {
                        main.removeCallbacks(task);
                    }

                    @Override
                    public void postDelayed(Runnable task, long delayMs) {
                        main.postDelayed(task, delayMs);
                    }
                },
                this::launch,
                initialConfig.enabled,
                initialConfig.debounceMs
        );
        this.sensor = new OrientationEventListener(context) {
            @Override
            public void onOrientationChanged(int angle) {
                DeskTrigger.Posture next = DeskTrigger.posture(angle);
                if (posture == next) return;
                posture = next;
                controller.setPosture(next);
            }
        };
    }

    public void start() {
        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        Intent battery = context.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context ignored, Intent intent) {
                update(intent);
            }
        }, filter, Context.RECEIVER_NOT_EXPORTED);
        update(battery);
        logger.i("desk-mode monitor started in SystemUI");
    }

    public void updateConfig(DeskConfig updated) {
        this.config = updated;
        controller.setConfig(updated.enabled, updated.debounceMs);
        main.post(this::updateSensorState);
    }

    private void update(Intent intent) {
        if (intent != null && Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
            plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        }
        updateSensorState();
        boolean interactive = power != null && power.isInteractive();
        boolean unlocked = keyguard != null && !keyguard.isKeyguardLocked();
        controller.updateEnvironment(plugged, interactive, unlocked, posture);
    }

    private void updateSensorState() {
        boolean interactive = power != null && power.isInteractive();
        boolean watch = config.enabled && plugged && interactive && sensor.canDetectOrientation();
        if (watch != listening) {
            listening = watch;
            posture = DeskTrigger.Posture.UNKNOWN;
            if (watch) sensor.enable();
            else sensor.disable();
        }
    }

    private void launch() {
        try {
            Intent intent = new Intent()
                    .setComponent(new ComponentName(ARC_PACKAGE, PROXY_ACTIVITY))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(EXTRA_PLUGIN_ID, PLUGIN_ID)
                    .putExtra(EXTRA_COMPONENT_CLASS, DELEGATE_CLASS)
                    .putExtra(EXTRA_AUTO, true);
            context.startActivity(intent);
            logger.i("desk-mode: landscape charging session opened via PluginActivityProxy");
        } catch (RuntimeException failure) {
            logger.e("desk-mode launch failed", failure);
        }
    }
}
