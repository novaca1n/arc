package dev.novacain.arc.sidekey.logic;

import android.media.AudioManager;

/**
 * Pure-JVM ringer mode icon mapping.
 */
public final class SideKeyRinger {
    private SideKeyRinger() {}

    public static String ringerIcon(int mode) {
        return switch (mode) {
            case AudioManager.RINGER_MODE_NORMAL -> "ringer_sound";
            case AudioManager.RINGER_MODE_VIBRATE -> "ringer_vibrate";
            case AudioManager.RINGER_MODE_SILENT -> "ringer_silent";
            default -> "error";
        };
    }
}
