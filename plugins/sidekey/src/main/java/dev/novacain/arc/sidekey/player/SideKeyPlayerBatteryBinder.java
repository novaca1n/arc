package dev.novacain.arc.sidekey.player;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.os.BatteryManager;
import android.provider.Settings;
import android.view.View;

import java.util.Locale;

import dev.novacain.arc.sidekey.logic.ArcOverlayStyle;
import dev.novacain.arc.sidekey.logic.BatteryActivityState;
import dev.novacain.arc.sidekey.logic.SideKeyStrings;

/**
 * Binds real BatteryManager data to the bounded SystemUI mini player UI.
 */
public final class SideKeyPlayerBatteryBinder {
    private SideKeyPlayerBatteryBinder() {}

    public static void bind(Context context, SideKeyPlayerViewBuilder ui, Intent state, int accent, boolean pinned) {
        int level = state == null ? -1 : state.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = state == null ? -1 : state.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        int percent = BatteryActivityState.percent(level, scale);
        int status = state == null ? -1 : state.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING;
        boolean full = status == BatteryManager.BATTERY_STATUS_FULL;
        String stateText = full ? SideKeyStrings.t("Fully charged", "Полностью заряжено")
                : charging ? SideKeyStrings.t("Charging", "Заряжается")
                : status == BatteryManager.BATTERY_STATUS_DISCHARGING ? SideKeyStrings.t("On battery", "От батареи")
                : status == BatteryManager.BATTERY_STATUS_NOT_CHARGING ? SideKeyStrings.t("Not charging", "Не заряжается")
                : SideKeyStrings.t("Battery status", "Состояние батареи");
        String value = percent < 0 ? "—" : percent + "%";
        ui.title.setText(value);
        ui.artist.setText(pinned ? SideKeyStrings.t("Pinned", "Закреплён") : stateText);
        int tint = ArcOverlayStyle.batteryTint(accent, percent, charging || full);
        ui.host.setTint(tint);
        ui.art.setImageDrawable(new SideKeyPlayerDrawables.BatteryGlyphDrawable(tint, percent));
        ui.seek.setProgressTintList(android.content.res.ColorStateList.valueOf(tint));
        ui.seek.setEnabled(false);
        ui.seek.setProgress(percent < 0 ? 0 : percent * 10);
        ui.elapsed.setText(stateText);
        ui.total.setText(value);
        ui.transport.setVisibility(View.GONE);
        ui.sourceButton.setText(SideKeyStrings.t("Power saving settings", "Энергосбережение"));
        ui.batteryInfo.setVisibility(View.VISIBLE);
        int temp = state == null ? Integer.MIN_VALUE : state.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
        String text = temp == Integer.MIN_VALUE ? "" : SideKeyStrings.t("Temperature: ", "Температура: ")
                + String.format(Locale.getDefault(), "%.1f °C", temp / 10f);
        long remaining = -1L;
        try {
            remaining = context.getSystemService(BatteryManager.class).computeChargeTimeRemaining();
        } catch (Throwable ignored) {
        }
        if (charging && remaining > 0L) {
            text += "\n" + SideKeyStrings.t("System estimate: ", "Оценка системы: ")
                    + (remaining / 60000L) + SideKeyStrings.t(" min", " мин");
        }
        ui.batteryInfo.setText(text);
    }

    public static void openSettings(Context context) {
        KeyguardManager km = context.getSystemService(KeyguardManager.class);
        if (km != null && km.isKeyguardLocked()) return;
        context.startActivity(new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
