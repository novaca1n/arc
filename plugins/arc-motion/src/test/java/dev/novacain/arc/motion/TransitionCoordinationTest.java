package dev.novacain.arc.motion;

import com.novacain.arc.sdk.services.DefaultTransitionCoordinator;
import com.novacain.arc.sdk.services.TransitionCoordinator;
import com.novacain.arc.sdk.services.TransitionRect;

import org.junit.Test;

import dev.novacain.arc.motion.dock.DockProbeCoordinator;

import static org.junit.Assert.*;

public class TransitionCoordinationTest {
    private static final String SIDEKEY_OWNER = "dev.novacain.arc.sidekey";

    @Test
    public void arcMotionYieldsWhenSideKeyClaimsReturnTargetAndResumesAfterRelease() throws Exception {
        TransitionCoordinator coordinator = new DefaultTransitionCoordinator();
        Object iconView = new Object();

        assertFalse(DockProbeCoordinator.shouldYieldToCoordinator(coordinator, iconView, false));

        try (AutoCloseable claim = coordinator.claimReturnTarget(
                SIDEKEY_OWNER,
                new TransitionRect(900f, 400f, 948f, 448f),
                true
        )) {
            // SideKey owns the target: arc-motion must yield even if it has an active probe.
            assertTrue(DockProbeCoordinator.shouldYieldToCoordinator(coordinator, iconView, true));
            assertTrue(DockProbeCoordinator.shouldYieldToCoordinator(coordinator, null, true));
        }

        // After SideKey releases, arc-motion can proceed when an icon view is present.
        assertFalse(DockProbeCoordinator.shouldYieldToCoordinator(coordinator, iconView, false));
    }

    @Test
    public void nullIconWithoutContinuingProbeYieldsWhileContinuingProbeProceeds() {
        TransitionCoordinator coordinator = new DefaultTransitionCoordinator();
        assertTrue(DockProbeCoordinator.shouldYieldToCoordinator(coordinator, null, false));
        assertFalse(DockProbeCoordinator.shouldYieldToCoordinator(coordinator, null, true));
    }

    @Test
    public void ownClaimDoesNotSelfYield() throws Exception {
        TransitionCoordinator coordinator = new DefaultTransitionCoordinator();
        Object iconView = new Object();
        try (AutoCloseable ignored = coordinator.claimReturnTarget(
                DockProbeCoordinator.OWNER_ID,
                new TransitionRect(10f, 20f, 110f, 120f),
                false
        )) {
            assertFalse(DockProbeCoordinator.shouldYieldToCoordinator(coordinator, iconView, false));
        }
    }
}
