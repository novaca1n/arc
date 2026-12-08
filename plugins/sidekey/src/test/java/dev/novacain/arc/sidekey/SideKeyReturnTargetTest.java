package dev.novacain.arc.sidekey;

import org.junit.Test;

import dev.novacain.arc.sidekey.logic.ButtonMorph;
import dev.novacain.arc.sidekey.logic.SideKeyReturnTarget;
import dev.novacain.arc.sidekey.prefs.SideKeyConfig;

import static org.junit.Assert.*;

public class SideKeyReturnTargetTest {
    private SideKeyConfig enabled() {
        SideKeyConfig p = new SideKeyConfig();
        p.enabled = p.remap = true;
        p.actions[0] = "player";
        return p;
    }

    @Test public void onlySelectedAppAndUserMatch() {
        SideKeyReturnTarget t = new SideKeyReturnTarget("example.music", 3, 0, 100);
        assertTrue(t.matches("example.music", 0, 200, enabled(), 1));
        assertFalse(t.matches("example.other", 0, 200, enabled(), 1));
        assertFalse(t.matches("example.music", 10, 200, enabled(), 1));
    }

    @Test public void disabledInactiveOrRemovedBindingPreservesNative() {
        SideKeyReturnTarget t = new SideKeyReturnTarget("example.music", 3, 0, 100);
        SideKeyConfig p = enabled(); p.enabled = false; assertFalse(t.matches("example.music", 0, 200, p, 1));
        p = enabled(); p.remap = false; assertFalse(t.matches("example.music", 0, 200, p, 1));
        assertFalse(t.matches("example.music", 0, 200, enabled(), 0));
        p = enabled(); p.actions[0] = "stock"; assertFalse(t.matches("example.music", 0, 200, p, 1));
    }

    @Test public void staleFutureAndMalformedOriginsDoNotMatch() {
        SideKeyReturnTarget t = new SideKeyReturnTarget("example.music", 3, 0, 100);
        assertFalse(t.matches("example.music", 0, 99, enabled(), 1));
        assertFalse(t.matches("example.music", 0, 101 + SideKeyReturnTarget.MAX_AGE, enabled(), 1));
        for (int kind : new int[]{-1, 4, 99}) {
            assertFalse(new SideKeyReturnTarget("example.music", kind, 0, 100).matches("example.music", 0, 200, enabled(), 1));
        }
        assertFalse(new SideKeyReturnTarget(null, 3, 0, 100).matches(null, 0, 200, enabled(), 1));
    }

    @Test public void surfaceEndsOutsideAtTheSamePhysicalButtonForBothSidesAndAllRotations() {
        for (boolean right : new boolean[]{true, false}) for (int rotation = 0; rotation < 4; rotation++) {
            ButtonMorph.Anchor a = ButtonMorph.anchor(right, .54f, rotation, 400, 900);
            float[] b = SideKeyReturnTarget.bounds(a, 2);
            assertEquals(48, b[2] - b[0], 0); assertEquals(48, b[3] - b[1], 0);
            if (a.edge == 0) { assertEquals(400, b[0], 0); assertEquals(a.y, (b[1] + b[3]) / 2, .001f); }
            if (a.edge == 1) { assertEquals(900, b[1], 0); assertEquals(a.x, (b[0] + b[2]) / 2, .001f); }
            if (a.edge == 2) { assertEquals(0, b[2], 0); assertEquals(a.y, (b[1] + b[3]) / 2, .001f); }
            if (a.edge == 3) { assertEquals(0, b[3], 0); assertEquals(a.x, (b[0] + b[2]) / 2, .001f); }
        }
    }
}
