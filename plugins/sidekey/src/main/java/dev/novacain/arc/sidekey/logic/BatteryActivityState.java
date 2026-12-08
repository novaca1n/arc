package dev.novacain.arc.sidekey.logic;

/**
 * Pure-JVM battery percentage helper using real BatteryManager values only.
 */
public final class BatteryActivityState {
    private BatteryActivityState() {}

    public static int percent(int level, int scale) {
        if (level < 0 || scale <= 0 || level > scale) return -1;
        return (int) Math.round(level * 100d / scale);
    }
}
