package dev.novacain.arc.sidekey;

import org.junit.Test;

import dev.novacain.arc.sidekey.logic.ButtonMorph;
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

    @Test public void sidePivotAnchorsToPressedEdgeAndClampsButtonY() {
        ButtonMorph.Anchor rightAnchor = ButtonMorph.anchor(true, 0.56f, 0, 1080, 2400);
        SideKeyPlayerLayout.Bounds rb = SideKeyPlayerLayout.place(true, 0.56f, 0, 1080, 2400, 735, 441, 0, 120, 0, 60, 24);
        float[] rp = SideKeyPlayerLayout.sidePivot(rightAnchor, rb, 52f);
        assertEquals(rb.width, rp[0], 0.01f);
        assertEquals(rb.height / 2f, rp[1], 1.5f);

        ButtonMorph.Anchor leftTopAnchor = ButtonMorph.anchor(false, 0.04f, 0, 1080, 2400);
        SideKeyPlayerLayout.Bounds lb = SideKeyPlayerLayout.place(false, 0.04f, 0, 1080, 2400, 735, 441, 0, 120, 0, 60, 24);
        float[] lp = SideKeyPlayerLayout.sidePivot(leftTopAnchor, lb, 52f);
        assertEquals(0f, lp[0], 0.01f);
        assertEquals(52f, lp[1], 0.01f);
    }
}
