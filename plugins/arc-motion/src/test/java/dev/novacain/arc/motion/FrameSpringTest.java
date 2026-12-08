package dev.novacain.arc.motion;

import org.junit.Test;

import dev.novacain.arc.motion.logic.FrameSpring;

import static org.junit.Assert.*;

public class FrameSpringTest {
    @Test
    public void interruptedMotionMatchesOriginalTrajectory() {
        FrameSpring spring = new FrameSpring();
        spring.target = 1f;
        int[] frames = {1, 30, 31, 60, 90};
        float[] values = {0x1.555558p-5f, 0x1.0147p0f, 0x1.efd50ap-1f, 0x1.91f85p-3f, 0.2f};
        float[] velocities = {0x1.400002p2f, -0x1.ec7db2p-2f, -0x1.18d672p2f, 0x1.85477ep-2f, 0f};
        int checkpoint = 0;
        for (int frame = 1; frame <= 90; frame++) {
            if (frame == 31) spring.target = 0.2f;
            spring.step(1f / 120f, 600f, 0.6f);
            if (frame == frames[checkpoint]) {
                assertEquals("position at frame " + frame, values[checkpoint], spring.value, 0f);
                assertEquals("velocity at frame " + frame, velocities[checkpoint], spring.velocity, 0f);
                checkpoint++;
            }
        }
    }

    @Test
    public void snapCancelsMotionAndStaysAtRest() {
        FrameSpring spring = new FrameSpring();
        spring.target = 1f;
        spring.step(1f / 60f, 600f, 0.6f);
        spring.snap(0.4f);
        assertFalse(spring.step(1f / 60f, 600f, 0.6f));
        assertEquals(0.4f, spring.value, 0f);
        assertEquals(0.4f, spring.target, 0f);
        assertEquals(0f, spring.velocity, 0f);
    }

    @Test
    public void normalizedToleranceDoesNotGrowWithTarget() {
        FrameSpring spring = new FrameSpring();
        spring.value = 999.5f;
        spring.target = 1000f;
        assertTrue(spring.step(0f, 700f, 0.62f));
        assertEquals(999.5f, spring.value, 0f);
    }

    @Test
    public void pixelToleranceRetainsOriginalRelativeThreshold() {
        FrameSpring spring = FrameSpring.relative();
        spring.value = 999.5f;
        spring.target = 1000f;
        assertFalse(spring.step(0f, 700f, 0.62f));
        assertEquals(1000f, spring.value, 0f);
    }

    @Test
    public void proximityDoesNotDiscardVelocity() {
        FrameSpring spring = FrameSpring.relative();
        spring.value = 999.5f;
        spring.target = 1000f;
        spring.velocity = 0.02f;
        assertTrue(spring.step(0f, 700f, 0.62f));
        assertEquals(0.02f, spring.velocity, 0f);
    }

    @Test
    public void motionOvershootsAndSettlesAtCommonRefreshRates() {
        for (int hz : new int[]{60, 90, 120}) {
            FrameSpring spring = new FrameSpring();
            spring.target = 1f;
            boolean overshot = false;
            boolean moving = true;
            for (int i = 0; i < 3 * hz && moving; i++) {
                moving = spring.step(1f / hz, 600f, 0.6f);
                overshot |= spring.value > spring.target;
            }
            assertTrue("overshoot at " + hz + " Hz", overshot);
            assertFalse("settled at " + hz + " Hz", moving);
            assertEquals(1f, spring.value, 0f);
            assertEquals(0f, spring.velocity, 0f);
        }
    }
}
