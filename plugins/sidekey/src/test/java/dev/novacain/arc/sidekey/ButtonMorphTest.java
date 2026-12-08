package dev.novacain.arc.sidekey;

import org.junit.Test;

import dev.novacain.arc.sidekey.logic.ButtonMorph;
import dev.novacain.arc.sidekey.logic.SideKeyPlayerLayout;
import dev.novacain.arc.sidekey.logic.StickyMotion;

import static org.junit.Assert.*;

public class ButtonMorphTest {
    @Test public void anchorsFollowPhysicalButtonInAllRotations() {
        int[] right = {0, 3, 2, 1}, left = {2, 1, 0, 3};
        for (int r = 0; r < 4; r++) {
            assertEquals(right[r], ButtonMorph.anchor(true, .6f, r, 400, 900).edge);
            assertEquals(left[r], ButtonMorph.anchor(false, .6f, r, 400, 900).edge);
        }
        assertEquals(360, ButtonMorph.anchor(true, .6f, 2, 400, 900).y, .001f);
        assertEquals(160, ButtonMorph.anchor(true, .6f, 3, 400, 900).x, .001f);
    }

    @Test public void endpointsAreButtonAndExactCardWithoutFadeOrResidualNeck() {
        ButtonMorph.Anchor a = ButtonMorph.anchor(true, .6f, 0, 400, 900);
        ButtonMorph.Frame f = new ButtonMorph.Frame();
        f.set(a, 160, 510, 232, 60, 0, 1, 24);
        assertEquals(2, f.width, 0); assertEquals(24, f.height, 0);
        assertEquals(a.x, f.left + f.width / 2, 0); assertEquals(a.y, f.top + f.height / 2, 0);
        f.set(a, 160, 510, 232, 60, 1, 1, 24);
        assertEquals(160, f.left, 0); assertEquals(510, f.top, 0);
        assertEquals(232, f.width, 0); assertEquals(60, f.height, 0); assertEquals(0, f.neck, 0);
    }

    @Test public void intermediateShapeIsNotUniformScaling() {
        ButtonMorph.Frame f = new ButtonMorph.Frame();
        f.set(ButtonMorph.anchor(true, .5f, 0, 400, 900), 160, 420, 232, 60, .4f, 1, 24);
        assertTrue(f.width / 232 > f.height / 60);
        assertTrue(f.neck > 0); assertTrue(f.radius <= Math.min(f.width, f.height) / 2);
    }

    @Test public void dockedPlayerGrowsInwardFromTheButtonInEveryRotation() {
        for (int rotation = 0; rotation < 4; rotation++) {
            ButtonMorph.Anchor a = ButtonMorph.anchor(true, .6f, rotation, 400, 900);
            SideKeyPlayerLayout.Bounds b = SideKeyPlayerLayout.place(true, .6f, rotation, 400, 900, 156, 278, 0, 0, 0, 0, 0);
            ButtonMorph.Frame f = new ButtonMorph.Frame();
            for (float progress : new float[]{0, .25f, .5f, .75f, 1}) {
                f.setDocked(a, b.x, b.y, b.width, b.height, progress, 1, 18);
                float edge = a.edge == 0 ? f.left + f.width : a.edge == 2 ? f.left
                        : a.edge == 1 ? f.top + f.height : f.top;
                assertEquals((a.edge & 1) == 0 ? a.x : a.y, edge, .001f);
                assertEquals(0, f.neck, 0);
                float half = ((a.edge & 1) == 0 ? f.height : f.width) / 2;
                assertTrue(f.mouth > 0 && f.mouth <= half);
                if (progress < 1) assertTrue(f.mouth < half);
                else assertEquals(half, f.mouth, .001f);
            }
            assertEquals(b.x, f.left, .001f);
            assertEquals(b.y, f.top, .001f);
            assertEquals(b.width, f.width, .001f);
            assertEquals(b.height, f.height, .001f);
        }
    }

    @Test public void reversalKeepsPositionAndVelocity() {
        StickyMotion spring = new StickyMotion(); spring.snap(0); spring.target = 1;
        for (int i = 0; i < 10; i++) spring.step(.008f, 1);
        float position = spring.value, velocity = spring.velocity;
        spring.target = 0;
        assertEquals(position, spring.value, 0); assertEquals(velocity, spring.velocity, 0);
        for (int i = 0; i < 500; i++) spring.step(.008f, 1);
        assertEquals(0, spring.value, 0); assertEquals(0, spring.velocity, 0);
    }

    @Test public void panelSpringOvershootsAndReturnsWithoutMovingTheEdge() {
        StickyMotion spring = new StickyMotion();
        spring.target = 1;
        float peak = 0;
        for (int i = 0; i < 250; i++) {
            spring.stepPanel(.008f, 1);
            peak = Math.max(peak, spring.value);
        }
        assertTrue(peak > 1.06f && peak < 1.12f);
        assertEquals(1, spring.value, 0);
        assertEquals(0, spring.velocity, 0);

        ButtonMorph.Anchor anchor = ButtonMorph.anchor(true, .6f, 0, 400, 900);
        ButtonMorph.Frame frame = new ButtonMorph.Frame();
        frame.setDocked(anchor, 304, 480, 96, 118, peak, 1, 22);
        assertTrue(frame.width > 100 && frame.width < 106);
        assertTrue(frame.height > 118);
        assertEquals(400, frame.left + frame.width, .001f);

        frame.setDocked(anchor, 304, 480, 96, 118, spring.value, 1, 22);
        assertEquals(96, frame.width, 0);
        assertEquals(118, frame.height, 0);

        frame.setDocked(anchor, 304, 480, 96, 118, 1.001f, 1, 22);
        assertEquals(96, frame.width, .001f);
    }

    @Test public void invalidProgressAndExtremePositionsStayFinite() {
        for (float p : new float[]{Float.NaN, Float.POSITIVE_INFINITY, -1, 0, .5f, 1, 2}) {
            ButtonMorph.Frame f = new ButtonMorph.Frame();
            f.set(ButtonMorph.anchor(false, Float.NaN, 1, 900, 400), 20, 30, 344, 282, p, 3, 72);
            assertTrue(Float.isFinite(f.left)); assertTrue(Float.isFinite(f.top));
            assertTrue(f.width > 0 && f.height > 0);
        }
    }
}
