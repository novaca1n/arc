package dev.novacain.arc.deskmode.logic;

/**
 * Posture classification and single-launch-per-session guard for Desk Mode.
 */
public final class DeskTrigger {
    public enum Posture {
        UNKNOWN,
        PORTRAIT,
        LANDSCAPE
    }

    private boolean launched;

    public static Posture posture(int degrees) {
        if (degrees < 0 || degrees >= 360) return Posture.UNKNOWN;
        int distance = Math.abs(degrees % 180 - 90);
        if (distance <= 28) return Posture.LANDSCAPE;
        if (distance >= 62) return Posture.PORTRAIT;
        return Posture.UNKNOWN;
    }

    public boolean ready(Posture posture, boolean plugged, boolean unlocked) {
        if (!plugged || posture == Posture.PORTRAIT) launched = false;
        return !launched && plugged && unlocked && posture == Posture.LANDSCAPE;
    }

    public void launched() {
        launched = true;
    }

    public void reset() {
        launched = false;
    }
}
