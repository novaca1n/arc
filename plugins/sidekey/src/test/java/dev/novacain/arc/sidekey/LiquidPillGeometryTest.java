package dev.novacain.arc.sidekey;

import android.os.BatteryManager;
import android.view.InputEvent;

import org.junit.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import dev.novacain.arc.sidekey.logic.BatteryActivityState;
import dev.novacain.arc.sidekey.logic.LiquidPillGeometry;
import dev.novacain.arc.sidekey.logic.SideKeyPlayerLayout;
import dev.novacain.arc.sidekey.logic.SideKeySymbols;

import static org.junit.Assert.*;

public class LiquidPillGeometryTest {
    public static final class FakeInputManager {
        public boolean injectInputEvent(InputEvent event, int mode) {
            return true;
        }
    }

    @Test
    public void restingPillHasStadiumGeometryAndFloatingGapFromBezel() {
        LiquidPillGeometry.State st = new LiquidPillGeometry.State();
        LiquidPillGeometry.evaluate(1.0f, 0f, 0f, 3.0f, 1.0f, st);
        assertTrue(st.visible);
        assertFalse(st.bridgeActive);
        assertEquals(0f, st.neckStrength, 0.001f);
        assertEquals(46f * 3f, st.width, 0.01f);
        assertEquals(64f * 3f, st.height, 0.01f);
        assertEquals(st.width * 0.5f, st.cornerRadius, 0.01f);
        assertEquals(9f * 3f, st.gap, 0.01f);
        assertEquals(-9f * 3f, st.outerX, 0.01f);
        assertEquals(-(9f + 46f) * 3f, st.innerX, 0.01f);
        assertEquals(1f, st.iconAlpha, 0.01f);
    }

    @Test
    public void liquidBridgeConnectsDuringEmergeAndSnapsOffBeforeRest() {
        LiquidPillGeometry.State early = new LiquidPillGeometry.State();
        LiquidPillGeometry.State mid = new LiquidPillGeometry.State();
        LiquidPillGeometry.State late = new LiquidPillGeometry.State();
        LiquidPillGeometry.State detached = new LiquidPillGeometry.State();

        LiquidPillGeometry.evaluate(0.30f, 0f, 0f, 1f, 1f, early);
        LiquidPillGeometry.evaluate(0.50f, 0f, 0f, 1f, 1f, mid);
        LiquidPillGeometry.evaluate(0.68f, 0f, 0f, 1f, 1f, late);
        LiquidPillGeometry.evaluate(0.76f, 0f, 0f, 1f, 1f, detached);

        assertTrue(early.bridgeActive);
        assertTrue(mid.bridgeActive);
        assertTrue(late.bridgeActive);
        assertFalse(detached.bridgeActive);

        // Waist pinches monotonically as pill pulls away from bezel
        assertTrue(early.neckStrength > mid.neckStrength);
        assertTrue(mid.neckStrength > late.neckStrength);
        assertTrue(early.waistHalfY > mid.waistHalfY);
        assertTrue(mid.waistHalfY > late.waistHalfY);
    }

    @Test
    public void holdScalesUpAndOvershootAndImpulseShiftInward() {
        LiquidPillGeometry.State rest = new LiquidPillGeometry.State();
        LiquidPillGeometry.State held = new LiquidPillGeometry.State();
        LiquidPillGeometry.State overshoot = new LiquidPillGeometry.State();
        LiquidPillGeometry.State pulsed = new LiquidPillGeometry.State();

        LiquidPillGeometry.evaluate(1.0f, 0f, 0f, 1f, 1f, rest);
        LiquidPillGeometry.evaluate(1.0f, 1.0f, 0f, 1f, 1f, held);
        LiquidPillGeometry.evaluate(1.06f, 0f, 0f, 1f, 1f, overshoot);
        LiquidPillGeometry.evaluate(1.0f, 0f, 1.0f, 1f, 1f, pulsed);

        assertEquals(1.06f, held.width / rest.width, 0.01f);
        assertTrue(held.gap > rest.gap);
        // Overshoot of 0.06 produces ~2.6dp inward elastic travel
        float overshootDelta = overshoot.gap - rest.gap;
        assertTrue("overshoot delta " + overshootDelta, overshootDelta >= 2.0f && overshootDelta <= 3.5f);
        // Rapid press impulse shifts ~2.8dp inward
        float impulseDelta = pulsed.gap - rest.gap;
        assertTrue("impulse delta " + impulseDelta, impulseDelta >= 2.0f && impulseDelta <= 3.5f);
    }

    @Test
    public void actionMicroMotionsAndAutoHideTimingsMatchActionSemantics() {
        assertNotEquals(0f, LiquidPillGeometry.iconRotationDegrees("ringer_sound", 0.04f), 0.1f);
        assertNotEquals(0f, LiquidPillGeometry.iconRotationDegrees("ringer_silent", 0.04f), 0.1f);
        assertEquals(0f, LiquidPillGeometry.iconRotationDegrees("camera", 0.04f), 0.001f);

        assertNotEquals(0f, LiquidPillGeometry.iconShakeDp("ringer_vibrate", 0.03f), 0.05f);
        assertEquals(0f, LiquidPillGeometry.iconShakeDp("ringer_sound", 0.03f), 0.001f);

        assertTrue(LiquidPillGeometry.iconPopScale("torch_on", 0.05f) > 1.02f);
        assertTrue(LiquidPillGeometry.iconPopScale("media_play", 0.05f) > 1.02f);
        assertTrue(LiquidPillGeometry.autoHideDelayMs("camera") < LiquidPillGeometry.autoHideDelayMs("torch_on"));
    }

    @Test
    public void screenshotSequenceStrictlyHidesOverlayBeforeCaptureAndConfirmsAfter() {
        List<String> events = new ArrayList<>();
        List<Runnable> tasks = new ArrayList<>();
        List<Long> delays = new ArrayList<>();

        LiquidPillGeometry.runScreenshotSequence(
                () -> events.add("hide"),
                () -> { events.add("capture"); return true; },
                () -> events.add("confirm"),
                () -> events.add("error"),
                (r, delay) -> { tasks.add(r); delays.add(delay); }
        );

        assertEquals(List.of("hide"), events);
        assertEquals(List.of(LiquidPillGeometry.SCREENSHOT_HIDE_DELAY_MS), delays);
        assertTrue(LiquidPillGeometry.SCREENSHOT_HIDE_DELAY_MS >= 80L);

        tasks.get(0).run();
        assertEquals(List.of("hide", "capture"), events);
        assertEquals(2, tasks.size());
        assertEquals(LiquidPillGeometry.SCREENSHOT_CONFIRM_DELAY_MS, delays.get(1).longValue());
        assertTrue(LiquidPillGeometry.SCREENSHOT_CONFIRM_DELAY_MS >= 300L);

        tasks.get(1).run();
        assertEquals(List.of("hide", "capture", "confirm"), events);
    }

    @Test
    public void screenshotSequenceReportsErrorWithoutConfirmWhenCaptureFails() {
        List<String> events = new ArrayList<>();
        List<Runnable> tasks = new ArrayList<>();

        LiquidPillGeometry.runScreenshotSequence(
                () -> events.add("hide"),
                () -> { events.add("capture"); return false; },
                () -> events.add("confirm"),
                () -> events.add("error"),
                (r, delay) -> tasks.add(r)
        );

        tasks.get(0).run();
        assertEquals(List.of("hide", "capture", "error"), events);
        assertEquals(1, tasks.size());
    }

    @Test
    public void resolveInjectMethodFindsMethodOnInputManagerClass() {
        Method m = SideKeySymbols.resolveInjectMethod(FakeInputManager.class);
        assertNotNull(m);
        assertEquals("injectInputEvent", m.getName());
    }

    @Test
    public void batteryFastChargingDetectionAndTopPlacement() {
        assertTrue(BatteryActivityState.isFastCharging(BatteryManager.BATTERY_STATUS_CHARGING, 3_000_000, 9_000_000));
        assertFalse(BatteryActivityState.isFastCharging(BatteryManager.BATTERY_STATUS_CHARGING, 1_000_000, 5_000_000));
        assertFalse(BatteryActivityState.isFastCharging(BatteryManager.BATTERY_STATUS_DISCHARGING, 3_000_000, 9_000_000));

        SideKeyPlayerLayout.Bounds b = SideKeyPlayerLayout.placeTop(1080, 2400, 900, 480, 0, 120, 0, 60, 40, 24);
        assertEquals(90, b.x);
        assertEquals(144, b.y);
        assertEquals(900, b.width);
        assertEquals(480, b.height);
    }
}
