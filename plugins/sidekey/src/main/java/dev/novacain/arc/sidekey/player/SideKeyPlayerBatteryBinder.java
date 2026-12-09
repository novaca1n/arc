package dev.novacain.arc.sidekey.player;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.os.BatteryManager;
import android.provider.Settings;
import android.view.View;

import dev.novacain.arc.sidekey.logic.ArcOverlayStyle;
import dev.novacain.arc.sidekey.logic.BatteryActivityState;
import dev.novacain.arc.sidekey.logic.SideKeyStrings;

/**
 * Binds real BatteryManager data to the minimalist monochrome Battery Pill.
 */
public final class SideKeyPlayerBatteryBinder {
    private SideKeyPlayerBatteryBinder() {}

    public static void bind(SideKeyPlayerViewBuilder ui, Intent state, boolean pinned) {
        int level = state == null ? -1 : state.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = state == null ? -1 : state.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        int percent = BatteryActivityState.percent(level, scale);
        int status = state == null ? -1 : state.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        int maxCurrent = state == null ? -1 : state.getIntExtra("max_charging_current", -1);
        int maxVoltage = state == null ? -1 : state.getIntExtra("max_charging_voltage", -1);

        boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING;
        boolean fast = BatteryActivityState.isFastCharging(status, maxCurrent, maxVoltage);
        String statusText = BatteryActivityState.statusLabel(status, fast);
        if (pinned) {
            statusText = statusText + SideKeyStrings.t(" · Pinned", " · Закреплено");
        }

        ui.host.setSurfaceColor(ArcOverlayStyle.BATTERY_SURFACE);
        ui.title.setText(percent < 0 ? "—" : percent + "%");
        ui.artist.setText(statusText);
        ui.progressBar.setProgress(percent < 0 ? 0 : percent * 10);
        if (ui.bolt != null) {
            ui.bolt.setVisibility(charging ? View.VISIBLE : View.GONE);
        }
    }

    public static void openSettings(Context context) {
        KeyguardManager km = context.getSystemService(KeyguardManager.class);
        if (km != null && km.isKeyguardLocked()) return;
        context.startActivity(new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
