package dev.novacain.arc.sidekey;

import org.junit.Test;

import dev.novacain.arc.sidekey.logic.SideKeyPlayerLayout;

import static org.junit.Assert.*;

public class SideKeyPlayerLayoutTest {
    @Test public void portraitAnchorsToSelectedSide() {
        SideKeyPlayerLayout.Bounds right = SideKeyPlayerLayout.place(true, .6f, 0, 400, 900, 230, 64, 0, 30, 0, 24, 8);
        SideKeyPlayerLayout.Bounds left = SideKeyPlayerLayout.place(false, .6f, 0, 400, 900, 230, 64, 0, 30, 0, 24, 8);
        assertEquals(162, right.x); assertEquals(8, left.x); assertEquals(508, right.y);
    }

    @Test public void rotationKeepsThePhysicalEdge() {
        SideKeyPlayerLayout.Bounds top = SideKeyPlayerLayout.place(true, .6f, 1, 900, 400, 230, 64, 0, 24, 0, 20, 8);
        SideKeyPlayerLayout.Bounds bottom = SideKeyPlayerLayout.place(true, .6f, 3, 900, 400, 230, 64, 0, 24, 0, 20, 8);
        assertEquals(32, top.y); assertEquals(425, top.x);
        assertEquals(308, bottom.y); assertEquals(245, bottom.x);
    }

    @Test public void expandedPlayerStaysInsideInsetsAtBothExtremes() {
        for (int rotation = 0; rotation < 4; rotation++) for (float y : new float[]{.04f, .96f}) {
            SideKeyPlayerLayout.Bounds b = SideKeyPlayerLayout.place(true, y, rotation, 400, 900, 344, 242, 12, 40, 16, 28, 8);
            assertTrue(b.x >= 20); assertTrue(b.y >= 48);
            assertTrue(b.x + b.width <= 376); assertTrue(b.y + b.height <= 864);
        }
    }

    @Test public void smallDisplayConstrainsWindowAndInvalidPositionIsFinite() {
        SideKeyPlayerLayout.Bounds b = SideKeyPlayerLayout.place(false, Float.NaN, 0, 200, 240, 344, 242, 0, 20, 0, 20, 8);
        assertEquals(184, b.width); assertEquals(184, b.height);
        assertEquals(8, b.x); assertEquals(28, b.y);
    }
}
