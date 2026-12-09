package dev.novacain.arc.sidekey;

import android.view.KeyEvent;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import dev.novacain.arc.sidekey.logic.SideKeyGesture;
import dev.novacain.arc.sidekey.policy.SideKeyPolicyEngine;
import dev.novacain.arc.sidekey.prefs.SideKeyBinding;
import dev.novacain.arc.sidekey.prefs.SideKeyConfig;

import static org.junit.Assert.*;

public class SideKeyPolicyInvariantsTest {
    private static final class RecordingCallbacks implements SideKeyPolicyEngine.Callbacks {
        final List<String> emitted = new ArrayList<>();
        final List<SideKeyGesture.Gesture> performed = new ArrayList<>();
        final List<SideKeyBinding> learned = new ArrayList<>();
        long lastWatchdogDelay = -1;
        int watchdogCancels;

        @Override public void emit(int kind, String phase, String action, String app) {
            emitted.add(kind + ":" + phase + ":" + action);
        }
        @Override public void scheduleTimer(long delayMs) {}
        @Override public void cancelTimer() {}
        @Override public void scheduleWatchdog(long delayMs) { lastWatchdogDelay = delayMs; }
        @Override public void cancelWatchdog() { watchdogCancels++; }
        @Override public void onLearned(SideKeyBinding binding) { learned.add(binding); }
        @Override public void performAction(SideKeyGesture.Gesture gesture, SideKeyConfig snapshot) {
            performed.add(gesture);
        }
    }

    private SideKeyConfig activeCustomConfig() {
        SideKeyConfig cfg = new SideKeyConfig();
        cfg.enabled = true;
        cfg.remap = true;
        cfg.feedback = true;
        cfg.keyCode = KeyEvent.KEYCODE_F12;
        cfg.scanCode = 88;
        cfg.actions[0] = "torch";
        return cfg;
    }

    @Test public void powerAndVolumeKeysAreNeverConsumedEvenWhenConfigured() {
        RecordingCallbacks cb = new RecordingCallbacks();
        SideKeyConfig cfg = activeCustomConfig();
        SideKeyPolicyEngine engine = new SideKeyPolicyEngine(cfg, 300, 500, true, cb);

        int[] reserved = {KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN};
        for (int code : reserved) {
            assertFalse("Reserved key " + code + " must never be consumed on DOWN",
                    engine.handleKey(KeyEvent.ACTION_DOWN, code, 88, 1, 0, 0, 100L, 100L, 100L, 1, false));
            assertFalse("Reserved key " + code + " must never be consumed on UP",
                    engine.handleKey(KeyEvent.ACTION_UP, code, 88, 1, 0, 0, 100L, 150L, 150L, 1, false));
        }
        assertFalse(engine.isConsumed());
        assertEquals(6, cb.emitted.size());
    }

    @Test public void fallbackFlaggedEventsAreAlwaysPassedThrough() {
        RecordingCallbacks cb = new RecordingCallbacks();
        SideKeyPolicyEngine engine = new SideKeyPolicyEngine(activeCustomConfig(), 300, 500, true, cb);

        boolean consumed = engine.handleKey(
                KeyEvent.ACTION_DOWN,
                KeyEvent.KEYCODE_F12,
                88,
                1,
                0,
                KeyEvent.FLAG_FALLBACK,
                100L,
                100L,
                100L,
                1,
                false
        );
        assertFalse(consumed);
        assertTrue(cb.emitted.isEmpty());
        assertFalse(engine.isConsumed());
    }

    @Test public void essentialKeyArmsThreeSecondWatchdogAndResetsOnTimeout() {
        RecordingCallbacks cb = new RecordingCallbacks();
        SideKeyPolicyEngine engine = new SideKeyPolicyEngine(activeCustomConfig(), 300, 500, true, cb);

        boolean consumed = engine.handleKey(
                KeyEvent.ACTION_DOWN,
                KeyEvent.KEYCODE_F12,
                88,
                1,
                0,
                0,
                1000L,
                1000L,
                1000L,
                1,
                false
        );
        assertTrue(consumed);
        assertTrue(engine.isConsumed());
        assertEquals(SideKeyPolicyEngine.WATCHDOG_TIMEOUT_MS, cb.lastWatchdogDelay);

        engine.onWatchdogTimeout();
        assertFalse(engine.isConsumed());
    }

    @Test public void learningOnlyAcceptsPhysicalEssentialKeyInTheCurrentBootWindow() {
        RecordingCallbacks callbacks = new RecordingCallbacks();
        SideKeyConfig prefs = new SideKeyConfig();
        prefs.enabled = true;
        prefs.learnUntil = 13_000L;
        prefs.learnBoot = 4;
        SideKeyPolicyEngine engine = new SideKeyPolicyEngine(prefs, 300, 500, true, callbacks);
        int code = KeyEvent.KEYCODE_UNKNOWN;
        int scan = SideKeyBinding.GALAGA_SCAN_CODE;

        assertFalse(engine.handleKey(KeyEvent.ACTION_DOWN, code, scan, 4, 0, 0, 1000, 1000, 1000, 3, false));
        assertFalse(engine.handleKey(KeyEvent.ACTION_DOWN, code, scan, 4, 0, 0, 1000, 1000, 13000, 4, false));
        assertFalse(engine.handleKey(KeyEvent.ACTION_DOWN, code, scan, -1, 0, 0, 1000, 1000, 1000, 4, false));
        assertFalse(engine.handleKey(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F12, 88, 4, 0, 0, 1000, 1000, 1000, 4, false));

        assertTrue(engine.handleKey(KeyEvent.ACTION_DOWN, code, scan, 4, 0, 0, 1000, 1000, 1000, 4, false));
        assertEquals(List.of(new SideKeyBinding(4, 13_000L, code, scan)), callbacks.learned);

        // A refresh may still contain the request while the background write is in flight.
        engine.updateConfig(prefs);
        assertFalse(engine.handleKey(KeyEvent.ACTION_UP, code, scan, 5, 0, 0, 1000, 1050, 1050, 4, false));
        assertTrue(engine.handleKey(KeyEvent.ACTION_UP, code, scan, 4, 0, 0, 1000, 1050, 1050, 4, false));
        assertFalse(engine.handleKey(KeyEvent.ACTION_DOWN, code, scan, 4, 0, 0, 1200, 1200, 1200, 4, false));
        assertEquals(1, callbacks.learned.size());
        assertTrue(callbacks.performed.isEmpty());
    }
}
