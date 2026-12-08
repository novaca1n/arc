package dev.novacain.arc.motion;

import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.services.DefaultSymbolResolver;

import org.junit.Test;

import dev.novacain.arc.motion.logic.MirrorWatchdog;
import dev.novacain.arc.motion.symbols.MotionSymbols;

import static org.junit.Assert.*;

public class MirrorWatchdogAndSymbolsTest {
    private static final ArcLogger NOOP_LOGGER = new ArcLogger() {
        @Override public void d(String message) {}
        @Override public void i(String message) {}
        @Override public void w(String message, Throwable error) {}
        @Override public void e(String message, Throwable error) {}
    };

    @Test
    public void mirrorWatchdogRestoresSourcePositionOnceOnTimeoutOrCancel() {
        MirrorWatchdog watchdog = new MirrorWatchdog();
        watchdog.arm(1000L, 1250L);
        assertFalse(watchdog.isSourceMoved());
        assertFalse(watchdog.shouldForceRestore(2500L));

        watchdog.onStage(120f, 240f, 1050L, 1250L);
        assertTrue(watchdog.isSourceMoved());
        assertEquals(MirrorWatchdog.State.SHOWING, watchdog.state());
        assertFalse(watchdog.shouldForceRestore(2299L));
        assertTrue(watchdog.shouldForceRestore(2300L));

        watchdog.onPark();
        assertEquals(MirrorWatchdog.State.PARKED, watchdog.state());

        // First restore returns true and exposes exact original coordinates.
        assertTrue(watchdog.consumeRestoreNeeded());
        assertEquals(120f, watchdog.originalX(), 0f);
        assertEquals(240f, watchdog.originalY(), 0f);
        assertEquals(MirrorWatchdog.State.RESTORED, watchdog.state());

        // Idempotent: second restore is a no-op.
        assertFalse(watchdog.consumeRestoreNeeded());
        assertFalse(watchdog.shouldForceRestore(5000L));
    }

    @Test
    public void motionSymbolsDegradeGracefullyWhenOemAndR8ClassesAreAbsent() {
        DefaultSymbolResolver resolver = new DefaultSymbolResolver();
        MotionSymbols symbols = new MotionSymbols(resolver, NOOP_LOGGER);
        ClassLoader loader = MirrorWatchdogAndSymbolsTest.class.getClassLoader();

        assertNull(symbols.resolveClass(MotionSymbols.NT_QUICKSTEP_TRANSITION_MGR, loader));
        assertNull(symbols.resolveClass(MotionSymbols.NOTHING_WIDGET, loader));
        assertNull(symbols.resolveDepthGate(loader));

        assertTrue(resolver.missingSymbols().contains(MotionSymbols.NT_QUICKSTEP_TRANSITION_MGR.getLogicalName()));
        assertTrue(resolver.missingSymbols().contains(MotionSymbols.NOTHING_WIDGET.getLogicalName()));
        assertTrue(resolver.missingSymbols().contains(MotionSymbols.DEPTH_GATE.getLogicalName()));
        assertTrue(symbols.frameNanos() >= 0L);
    }
}
