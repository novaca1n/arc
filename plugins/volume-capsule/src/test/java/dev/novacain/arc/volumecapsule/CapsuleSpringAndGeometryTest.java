package dev.novacain.arc.volumecapsule;

import org.junit.Test;

import dev.novacain.arc.volumecapsule.logic.CapsuleGeometry;
import dev.novacain.arc.volumecapsule.logic.CapsuleSpring;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CapsuleSpringAndGeometryTest {
    @Test
    public void springSettlesAndPreservesVelocity() {
        CapsuleSpring spring = new CapsuleSpring(0.35f, 0.85f, 0.001f);
        spring.snap(0f);
        spring.t = 1f;
        assertTrue(spring.step(0.016f));
        assertTrue(spring.x > 0f && spring.v > 0f);

        // Run until settled
        boolean active = true;
        for (int i = 0; i < 300 && active; i++) {
            active = spring.step(0.016f);
        }
        assertFalse(active);
        assertEquals(1f, spring.x, 0.0001f);
        assertEquals(0f, spring.v, 0.0001f);
    }

    @Test
    public void geometryAndRubberBandMathBehaveAsExpected() {
        CapsuleGeometry.FrameRect rightFrame = CapsuleGeometry.computeFrame(
                1f, 1f, 0f, 0f,
                100f, 200f, 500f, 300f,
                14f, 100f, 2f, 1080f, true
        );
        assertEquals(100f, rightFrame.width(), 0.01f);
        assertEquals(300f, rightFrame.height(), 0.01f);
        assertEquals(50f, rightFrame.radius, 0.01f);
        assertEquals(1f, rightFrame.alpha, 0.01f);

        // Rubber band saturates asymptotically below limit
        float rb = CapsuleGeometry.computeRubberBand(500f, 60f);
        assertTrue(rb > 0f && rb < 60f);
        assertEquals(0, CapsuleGeometry.waveCount(true, 0.8f));
        assertEquals(1, CapsuleGeometry.waveCount(false, 0.2f));
        assertEquals(2, CapsuleGeometry.waveCount(false, 0.5f));
        assertEquals(3, CapsuleGeometry.waveCount(false, 0.9f));
    }
}
