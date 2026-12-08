package dev.novacain.arc.clocks;

import com.android.systemui.plugins.clocks.ClockProvider;
import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.MapPluginPrefs;
import com.novacain.arc.faces.Clocks;
import com.novacain.arc.sdk.services.DefaultSymbolResolver;

import org.junit.Test;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class ClockApiCompatibilityAndSymbolsTest {

    public interface SampleClockApi {
        int tick();
    }

    public interface DriftedClockApi {
        int tick();
        void addedAfterOta();
    }

    public static final class CompatibleClockImpl implements SampleClockApi {
        @Override
        public int tick() {
            return 1;
        }
    }

    private static final ArcLogger NOOP_LOGGER = new ArcLogger() {
        @Override public void d(String message) {}
        @Override public void i(String message) {}
        @Override public void w(String message, Throwable error) {}
        @Override public void e(String message, Throwable error) {}
    };

    @Test
    public void verifyPairsPassesForCompatibleImplementationAndFailsOnDrift() throws Exception {
        ClassLoader cl = getClass().getClassLoader();
        ClockApiCompatibility.verifyPairs(cl, cl, new String[][]{
                {SampleClockApi.class.getName(), CompatibleClockImpl.class.getName()}
        });

        try {
            ClockApiCompatibility.verifyPairs(cl, cl, new String[][]{
                    {DriftedClockApi.class.getName(), CompatibleClockImpl.class.getName()}
            });
            fail("Expected IllegalStateException on ABI drift");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("Arc ABI:"));
        }
    }

    @Test
    public void injectorIsFailOpenOnAbiDriftAndMissingSymbolsAreRecorded() throws Exception {
        List<String> errors = new ArrayList<>();
        ArcLogger capturingLogger = new ArcLogger() {
            @Override public void d(String message) {}
            @Override public void i(String message) {}
            @Override public void w(String message, Throwable error) {}
            @Override public void e(String message, Throwable error) { errors.add(message); }
        };

        try (URLClassLoader emptyLoader = new URLClassLoader(new URL[0], null)) {
            DefaultSymbolResolver resolver = new DefaultSymbolResolver();

            // Passing an incompatible hostClassLoader must NOT throw into SystemUI
            Injector.inject(new Object(), emptyLoader, context -> { throw new AssertionError(); }, resolver, capturingLogger);
            assertFalse(errors.isEmpty());

            assertNull(resolver.resolveClass(ClockSymbols.CLOCK_REGISTRY, emptyLoader, null));
            assertNull(resolver.resolveMethod(ClockSymbols.SLICE_UPDATE_LAYOUT, emptyLoader, null));
            assertTrue(resolver.missingSymbols().contains(ClockSymbols.CLOCK_REGISTRY.getLogicalName()));
            assertTrue(resolver.missingSymbols().contains(ClockSymbols.SLICE_UPDATE_LAYOUT.getLogicalName()));

            // Also verify afterSliceLayout fails open when controller is unknown
            Injector.afterSliceLayout(new Object(), emptyLoader,
                    new ClockPluginPrefs(new MapPluginPrefs(), Clocks::defaults), resolver, NOOP_LOGGER);
        }
    }

    @Test
    public void clockApiCompatibilityCoversAllSevenSystemUiInterfaces() {
        assertEquals(7, ClockApiCompatibility.PAIRS.length);
    }
}
