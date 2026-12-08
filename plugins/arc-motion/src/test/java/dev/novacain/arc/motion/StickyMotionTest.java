package dev.novacain.arc.motion;

import org.junit.Test;

import dev.novacain.arc.motion.logic.StickyMotion;

import static org.junit.Assert.*;

public class StickyMotionTest {
    @Test
    public void rubberIsBoundedSymmetricAndContinuous() {
        assertEquals(0f, StickyMotion.rubber(0f, 48f), 0f);
        assertEquals(-StickyMotion.rubber(80f, 48f), StickyMotion.rubber(-80f, 48f), 0.0001f);
        assertTrue(StickyMotion.rubber(10000f, 48f) < 48f);
        assertTrue(StickyMotion.rubber(10f, 48f) < StickyMotion.rubber(20f, 48f));
    }

    @Test
    public void interruptedTransitionKeepsVelocityAndSettles() {
        StickyMotion s = new StickyMotion();
        s.target = 1f;
        for (int i = 0; i < 8; i++) s.step(1f / 60f, 0.7f);
        float velocity = s.velocity;
        s.target = 0f;
        assertEquals(velocity, s.velocity, 0f);
        for (int i = 0; i < 500; i++) s.step(1f / 60f, 0.7f);
        assertEquals(0f, s.value, 0f);
        assertEquals(0f, s.velocity, 0f);
    }

    @Test
    public void repeatedTargetsRemainFiniteAndConverge() {
        for (float e : new float[]{0f, 0.65f, 1f}) {
            StickyMotion s = new StickyMotion();
            for (int i = 0; i < 400; i++) {
                s.target = i % 11 < 5 ? 1f : 0f;
                s.step(0.032f, e);
                assertTrue(Float.isFinite(s.value));
                assertTrue(Math.abs(s.value) < 2f);
            }
            s.target = 1f;
            for (int i = 0; i < 500; i++) s.step(0.016f, e);
            assertEquals(1f, s.value, 0f);
        }
    }

    @Test
    public void badFrameAndDragValuesDoNotIntroduceNan() {
        StickyMotion s = new StickyMotion();
        s.target = 1f;
        s.step(Float.NaN, 0.5f);
        assertEquals(0f, s.value, 0f);
        assertEquals(0f, StickyMotion.rubber(Float.POSITIVE_INFINITY, 48f), 0f);
        assertEquals(0f, StickyMotion.rubber(20f, 0f), 0f);
    }

    @Test
    public void elasticityInputIsSanitized() {
        assertEquals(0.65f, StickyMotion.sanitizeElasticity(Float.NaN), 0f);
        assertEquals(0f, StickyMotion.sanitizeElasticity(-1f), 0f);
        assertEquals(1f, StickyMotion.sanitizeElasticity(5f), 0f);
    }
}
