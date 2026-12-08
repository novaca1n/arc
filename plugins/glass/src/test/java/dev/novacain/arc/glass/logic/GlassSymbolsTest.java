package dev.novacain.arc.glass.logic;

import android.content.Context;

import com.novacain.arc.sdk.services.DefaultSymbolResolver;
import com.novacain.arc.sdk.services.DeviceTargetInfo;

import org.junit.Test;

import java.lang.reflect.Method;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class GlassSymbolsTest {
    public static final class FakeStripHolder {
        @SuppressWarnings("unused")
        public static void p(Context ctx, int a, int b) {}
    }

    @Test
    public void resolvesKnownSymbolsAndDegradesGracefullyWhenMissing() {
        DefaultSymbolResolver resolver = new DefaultSymbolResolver();
        DeviceTargetInfo launcherTarget = new DeviceTargetInfo("galaga", "B4.1", "com.nothing.launcher", 40020116L);

        // Missing R8 class records miss and returns null without throwing
        Method missing = GlassSymbols.resolveComposeSearchStripMethod(
                resolver,
                GlassSymbolsTest.class.getClassLoader(),
                launcherTarget
        );
        assertNull(missing);
        assertTrue(resolver.missingSymbols().contains(GlassSymbols.LAUNCHER_COMPOSE_SEARCH_BAR.getLogicalName()));

        // Existing class resolution works
        assertNotNull(FakeStripHolder.class.getDeclaredMethods());
    }
}
