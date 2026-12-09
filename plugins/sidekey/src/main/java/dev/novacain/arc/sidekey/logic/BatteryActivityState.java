package dev.novacain.arc.sidekey.logic;

import android.os.BatteryManager;

/**
 * Pure-JVM battery percentage and charging status helpers using real BatteryManager values.
 */
public final class BatteryActivityState {
    private static final long FAST_CHARGE_MICROWATTS_THRESHOLD = 15_000_000L; // 15 W

    private BatteryActivityState() {}

    public static int percent(int level, int scale) {
        if (level < 0 || scale <= 0 || level > scale) return -1;
        return (int) Math.round(level * 100d / scale);
    }

    public static boolean isFastCharging(int status, int maxChargingCurrentUa, int maxChargingVoltageUv) {
        if (status != BatteryManager.BATTERY_STATUS_CHARGING) return false;
        if (maxChargingCurrentUa <= 0 || maxChargingVoltageUv <= 0) return false;
        long wattsMicro = ((long) maxChargingCurrentUa * (long) maxChargingVoltageUv) / 1_000_000L;
        return wattsMicro >= FAST_CHARGE_MICROWATTS_THRESHOLD;
    }

    public static String statusLabel(int status, boolean fastCharging) {
        if (status == BatteryManager.BATTERY_STATUS_FULL) {
            return SideKeyStrings.t("Fully charged", "Заряжено");
        }
        if (status == BatteryManager.BATTERY_STATUS_CHARGING) {
            return fastCharging
                    ? SideKeyStrings.t("Fast charging", "Быстрая зарядка")
                    : SideKeyStrings.t("Charging", "Зарядка");
        }
        if (status == BatteryManager.BATTERY_STATUS_DISCHARGING
                || status == BatteryManager.BATTERY_STATUS_NOT_CHARGING) {
            return SideKeyStrings.t("Discharging", "Разрядка");
        }
        return SideKeyStrings.t("Battery", "Батарея");
    }
}
