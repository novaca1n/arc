package dev.novacain.arc.shadewarm.logic;

/**
 * Pure JVM state machine for pre-warming NotificationShadeWindowRootView on status bar touch.
 */
public final class ShadeWarmStateMachine {
    public static final long COOL_DELAY_MS = 80L;

    private boolean warmed;

    /**
     * Evaluates whether ACTION_DOWN should transition the shade root to VISIBLE.
     */
    public boolean onTouchDown(boolean enabled, boolean rootPresent, boolean rootAlreadyVisible) {
        if (!enabled || !rootPresent || rootAlreadyVisible) {
            return false;
        }
        warmed = true;
        return true;
    }

    /**
     * Evaluates whether ACTION_UP / ACTION_CANCEL should schedule a delayed cool-down check.
     */
    public boolean onTouchUpOrCancel() {
        if (!warmed) {
            return false;
        }
        warmed = false;
        return true;
    }

    /**
     * Only re-apply controller state if the user did not actually pull down the shade.
     */
    public static boolean shouldApplyCoolReset(boolean controllerPresent, boolean panelVisible) {
        return controllerPresent && !panelVisible;
    }

    public boolean isWarmed() {
        return warmed;
    }
}
