package com.novacain.arc;

import java.util.function.BooleanSupplier;

/**
 * Cold-start retry schedule for loading `"android"` (`system_server`) plugins.
 * `PrefsProvider` may take longer than 8s to come up on a cold boot, so we probe
 * across `0s, 3s, 8s, 15s, 30s, 60s` and exit immediately once loaded or if the
 * `system_server` kill-switch trips.
 */
public final class SystemServerRetryRunner {
    public static final long[] COLD_START_DELAYS_MS = {
            0L, 3_000L, 8_000L, 15_000L, 30_000L, 60_000L
    };

    @FunctionalInterface
    public interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    private SystemServerRetryRunner() {}

    public static boolean run(
            long[] delaysMs,
            BooleanSupplier isAllowed,
            BooleanSupplier attemptLoad,
            Sleeper sleeper,
            Runnable onKillSwitch
    ) {
        if (delaysMs == null || delaysMs.length == 0) return false;
        for (long delayMs : delaysMs) {
            if (!isAllowed.getAsBoolean()) {
                if (onKillSwitch != null) onKillSwitch.run();
                return false;
            }
            if (delayMs > 0L) {
                try {
                    sleeper.sleep(delayMs);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return false;
                }
                if (!isAllowed.getAsBoolean()) {
                    if (onKillSwitch != null) onKillSwitch.run();
                    return false;
                }
            }
            if (attemptLoad.getAsBoolean()) {
                return true;
            }
        }
        return false;
    }
}
