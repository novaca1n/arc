package dev.novacain.arc.sidekey.policy;

import android.view.KeyEvent;

import dev.novacain.arc.sidekey.logic.SideKeyGesture;
import dev.novacain.arc.sidekey.prefs.SideKeyBinding;
import dev.novacain.arc.sidekey.prefs.SideKeyConfig;

/**
 * Pure-JVM key policy state machine for `system_server`.
 * Safety invariants:
 * 1) `FLAG_FALLBACK` events are always passed through (never re-consumed).
 * 2) Power and Volume keys are NEVER consumed.
 * 3) Reads only volatile in-memory config snapshots (zero Binder/disk I/O on key-intercept thread).
 * 4) Retained key state is guarded by a 3000ms watchdog.
 */
public final class SideKeyPolicyEngine {
    public static final long WATCHDOG_TIMEOUT_MS = 3000L;

    public interface Callbacks {
        void emit(int kind, String phase, String action, String app);
        void scheduleTimer(long delayMs);
        void cancelTimer();
        void scheduleWatchdog(long delayMs);
        void cancelWatchdog();
        void onLearned(SideKeyBinding binding);
        void performAction(SideKeyGesture.Gesture gesture, SideKeyConfig snapshot);
    }

    private final Callbacks callbacks;
    private final SideKeyGesture gesture;
    private final Object lock = new Object();
    private volatile SideKeyConfig config;
    private volatile boolean replayReady;
    private SideKeyConfig sequenceConfig;
    private long consumedDown = -1L;
    private int consumedCode;
    private int consumedScan;
    private int consumedDevice;
    private SideKeyBinding claimedBinding;

    public SideKeyPolicyEngine(
            SideKeyConfig initialConfig,
            long doubleTapTimeoutMs,
            long longPressTimeoutMs,
            boolean replayReady,
            Callbacks callbacks
    ) {
        this.config = initialConfig != null ? initialConfig : new SideKeyConfig();
        this.replayReady = replayReady;
        this.callbacks = callbacks;
        this.gesture = new SideKeyGesture(doubleTapTimeoutMs, longPressTimeoutMs, this::onGesture);
    }

    public void updateConfig(SideKeyConfig next) {
        SideKeyConfig safe = next != null ? next : new SideKeyConfig();
        synchronized (lock) {
            gesture.cancel();
            callbacks.cancelTimer();
            config = safe;
        }
    }

    public void setReplayReady(boolean ready) {
        this.replayReady = ready;
    }

    public SideKeyConfig currentConfig() {
        return config;
    }

    public boolean isConsumed() {
        synchronized (lock) {
            return consumedDown >= 0L;
        }
    }

    public void onTimerTick(long uptimeMs) {
        synchronized (lock) {
            gesture.advance(uptimeMs);
            scheduleNextTimer(uptimeMs);
        }
    }

    public void onWatchdogTimeout() {
        synchronized (lock) {
            gesture.cancel();
            consumedDown = -1L;
            callbacks.cancelTimer();
        }
    }

    public boolean handleKey(
            int action,
            int keyCode,
            int scanCode,
            int deviceId,
            int repeatCount,
            int flags,
            long downTime,
            long uptimeMs,
            long elapsedRealtimeMs,
            int currentBoot,
            boolean canceled
    ) {
        // Synthetic replays carry FLAG_FALLBACK; never re-intercept them.
        if ((flags & KeyEvent.FLAG_FALLBACK) != 0) return false;

        boolean down = action == KeyEvent.ACTION_DOWN;
        boolean up = action == KeyEvent.ACTION_UP;
        if (!down && !up) return false;

        SideKeyConfig p = config;
        int reservedKind = reservedKind(keyCode);
        if (reservedKind >= 0) {
            if (p.enabled && p.feedback && (up || repeatCount == 0)) {
                callbacks.emit(reservedKind, down ? "down" : "up", "", "");
            }
            // Power and Volume keys are NEVER consumed.
            return false;
        }

        synchronized (lock) {
            boolean retained = consumedDown == downTime
                    && consumedCode == keyCode
                    && consumedScan == scanCode
                    && consumedDevice == deviceId;
            if (up && retained) {
                consumedDown = -1L;
                callbacks.cancelWatchdog();
                if (p.enabled && p.matches(keyCode, scanCode)) {
                    gesture.up(uptimeMs, canceled);
                    scheduleNextTimer(uptimeMs);
                    if (p.feedback) {
                        callbacks.emit(SideKeyConfig.ESSENTIAL, "up", "", "");
                    }
                }
                return true;
            }
            if (down && retained) return true;
            p = config;
            if (!p.enabled) return false;

            if (elapsedRealtimeMs < p.learnUntil
                    && (p.learnUntil - elapsedRealtimeMs) <= 15_000L
                    && currentBoot >= 0 && p.learnBoot == currentBoot
                    && (claimedBinding == null || !claimedBinding.fulfills(currentBoot, p.learnUntil))
                    && down
                    && repeatCount == 0
                    && scanCode == SideKeyBinding.GALAGA_SCAN_CODE
                    && SideKeyConfig.bindable(keyCode, scanCode, deviceId)) {
                claimedBinding = new SideKeyBinding(currentBoot, p.learnUntil, keyCode, scanCode);
                SideKeyConfig learned = p.copy();
                learned.keyCode = keyCode;
                learned.scanCode = scanCode;
                learned.learnUntil = 0L;
                config = learned;
                gesture.cancel();
                retain(downTime, keyCode, scanCode, deviceId);
                callbacks.onLearned(claimedBinding);
                return true;
            }

            if (deviceId < 0 || !p.matches(keyCode, scanCode)) return false;

            if (p.feedback && (up || repeatCount == 0)) {
                callbacks.emit(SideKeyConfig.ESSENTIAL, down ? "down" : "up", "", "");
            }
            if (!p.custom() || (p.needsReplay() && !replayReady)) return false;

            if (down && repeatCount == 0) {
                gesture.advance(uptimeMs);
                if (gesture.idle()) {
                    sequenceConfig = p;
                    gesture.combinations(
                            p.combinationEnabled(SideKeyConfig.TRIPLE_SLOT),
                            p.combinationEnabled(SideKeyConfig.TAP_HOLD_SLOT)
                    );
                }
                gesture.down(uptimeMs);
                retain(downTime, keyCode, scanCode, deviceId);
                scheduleNextTimer(uptimeMs);
                return true;
            }
            return false;
        }
    }

    private void retain(long downTime, int keyCode, int scanCode, int deviceId) {
        consumedDown = downTime;
        consumedCode = keyCode;
        consumedScan = scanCode;
        consumedDevice = deviceId;
        callbacks.cancelWatchdog();
        callbacks.scheduleWatchdog(WATCHDOG_TIMEOUT_MS);
    }

    private void scheduleNextTimer(long uptimeMs) {
        callbacks.cancelTimer();
        long deadline = gesture.deadline();
        if (deadline >= 0L) {
            callbacks.scheduleTimer(Math.max(0L, deadline - uptimeMs));
        }
    }

    private void onGesture(SideKeyGesture.Gesture kind) {
        SideKeyConfig snapshot = sequenceConfig;
        if (snapshot != null) {
            callbacks.performAction(kind, snapshot);
        }
    }

    private static int reservedKind(int keyCode) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) return SideKeyConfig.VOLUME_UP;
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) return SideKeyConfig.VOLUME_DOWN;
        if (keyCode == KeyEvent.KEYCODE_POWER) return SideKeyConfig.POWER;
        return -1;
    }
}
