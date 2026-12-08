package dev.novacain.arc.motion;

import org.junit.Test;

import dev.novacain.arc.motion.logic.FrameDeduplicator;
import dev.novacain.arc.motion.logic.OvershootMath;

import static org.junit.Assert.*;

public class FrameDeduplicatorTest {
    @Test
    public void skipsUpToThreeRedundantOnUpdateCallsPerNanosecondVsync() {
        FrameDeduplicator dedup = new FrameDeduplicator();
        long frame1 = 1_000_000_000L;
        long frame2 = 1_008_333_333L;

        assertFalse(dedup.shouldSkip(frame1, 0.25f, false));
        dedup.markSent(frame1, 0.25f);

        // Launcher steps X, Y, and scale springs on the same vsync timestamp.
        assertTrue(dedup.shouldSkip(frame1, 0.25f, false));
        assertTrue(dedup.shouldSkip(frame1, 0.25f, false));
        assertTrue(dedup.shouldSkip(frame1, 0.25f, false));
        assertEquals(3, dedup.dedupedInFrame());

        // Next vsync frame is accepted and resets per-frame counter.
        assertFalse(dedup.shouldSkip(frame2, 0.30f, false));
        dedup.markSent(frame2, 0.30f);
        assertEquals(0, dedup.dedupedInFrame());
    }

    @Test
    public void videoModeSkipsMidFrameProgressChangesButAllowsTerminalFrame() {
        FrameDeduplicator dedup = new FrameDeduplicator();
        long frame = 2_000_000_000L;
        dedup.markSent(frame, 0.50f);

        assertTrue(dedup.shouldSkip(frame, 0.52f, true));
        assertFalse(dedup.shouldSkip(frame, 1.0f, true));

        dedup.reset();
        assertFalse(dedup.shouldSkip(frame, 0.52f, true));
    }

    @Test
    public void interruptedOpenCloseSettlePullGuaranteesSlowestEdgeArrivesAtTerminal() {
        assertEquals(0.0, OvershootMath.computePull(0.80f, false), 1e-6);
        assertEquals(0.5, OvershootMath.computePull(0.90f, false), 1e-6);
        assertEquals(1.0, OvershootMath.computePull(1.00f, false), 1e-6);
        assertEquals(1.0, OvershootMath.computePull(1.15f, false), 1e-6);

        assertEquals(0.0, OvershootMath.computePull(0.999f, true), 0.0);
        assertEquals(1.0, OvershootMath.computePull(1.000f, true), 0.0);

        // Even if the slowest edge is still at 0.35, pull=1.0 settles it to 1.0.
        assertEquals(1.0f, OvershootMath.settle(0.35, 1.0), 0f);
    }
}
