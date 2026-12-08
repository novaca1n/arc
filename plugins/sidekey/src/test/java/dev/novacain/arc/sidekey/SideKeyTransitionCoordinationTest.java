package dev.novacain.arc.sidekey;

import com.novacain.arc.sdk.services.DefaultSymbolResolver;
import com.novacain.arc.sdk.services.DefaultTransitionCoordinator;
import com.novacain.arc.sdk.services.TransitionCoordinator;
import com.novacain.arc.sdk.services.TransitionRect;

import org.junit.Test;

import dev.novacain.arc.sidekey.launcher.SideKeyAppReturnHooks;
import dev.novacain.arc.sidekey.logic.SideKeySymbols;

import static org.junit.Assert.*;

public class SideKeyTransitionCoordinationTest {
    @Test public void sideKeyRespectsSiblingClaimAndReleasesCleanly() throws Exception {
        TransitionCoordinator coordinator = new DefaultTransitionCoordinator();
        TransitionRect motionRect = new TransitionRect(10f, 10f, 50f, 50f);
        TransitionRect sideKeyRect = new TransitionRect(400f, 500f, 448f, 548f);

        // When arc-motion already holds the return target, sidekey must yield.
        try (AutoCloseable motionClaim = coordinator.claimReturnTarget("dev.novacain.arc.motion", motionRect, false)) {
            assertTrue(coordinator.isReturnTargetClaimed());
            assertFalse(coordinator.isClaimedBy(SideKeyAppReturnHooks.OWNER_ID));
        }
        assertFalse(coordinator.isReturnTargetClaimed());

        // Once free, sidekey claims and releases via AutoCloseable.
        try (AutoCloseable sideKeyClaim = coordinator.claimReturnTarget(SideKeyAppReturnHooks.OWNER_ID, sideKeyRect, true)) {
            assertTrue(coordinator.isClaimedBy(SideKeyAppReturnHooks.OWNER_ID));
            assertEquals(sideKeyRect, coordinator.activeReturnTarget().getTargetRect());
        }
        assertFalse(coordinator.isReturnTargetClaimed());
    }

    @Test public void symbolResolverTablesAreDefinedForAllThreeHosts() {
        DefaultSymbolResolver resolver = new DefaultSymbolResolver();
        assertNotNull(SideKeySymbols.PHONE_WINDOW_MANAGER.getLogicalName());
        assertNotNull(SideKeySymbols.QUICKSTEP_TRANSITION_MGR.getLogicalName());
        assertTrue(SideKeySymbols.resolveStatusBarSubPanelType(resolver) > 0);
        assertTrue(SideKeySymbols.resolveTrustedOverlayFlag(resolver) != 0);
    }
}
