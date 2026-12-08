package dev.novacain.arc.motion;

import com.novacain.arc.sdk.MapPluginPrefs;

import org.junit.Test;

import java.util.Map;

import dev.novacain.arc.motion.prefs.MotionConfig;

import static org.junit.Assert.*;

public class AnimPrefsTest {
    @Test
    public void removedPresetsFallBackToStock() {
        for (String style : new String[]{"ios", "coloros", "coloros17", "origin"}) {
            assertEquals(MotionConfig.NOTHING, MotionConfig.normalizeStyle(style));
            assertFalse(MotionConfig.preset(style).overridesLauncher());
        }
        assertEquals(MotionConfig.CUSTOM, MotionConfig.normalizeStyle("fluid"));
    }

    @Test
    public void fastKeepsItsLaunchAndReturnSprings() {
        MotionConfig fast = MotionConfig.preset(MotionConfig.COLOROS_FAST);
        assertTrue(fast.colorOs());
        assertEquals(420f, fast.openStiffness, 0f);
        assertEquals(250f, fast.closeStiffness, 0f);
        assertFalse(fast.stretchBottom);
        assertTrue(MotionConfig.preset(MotionConfig.VIDEO_REFERENCE).stretchBottom);
    }

    @Test
    public void pluginPrefsReadsUiSchemaAndSuppressesArcOnRecovery() {
        MapPluginPrefs prefs = new MapPluginPrefs(Map.of(
                "style", MotionConfig.VIDEO_REFERENCE,
                "arc_bands", "16",
                "arc_strength", 3.0f
        ));
        MotionConfig cfg = MotionConfig.fromPrefs(prefs);
        assertEquals(MotionConfig.VIDEO_REFERENCE, cfg.style);
        assertEquals(16, cfg.arcBands);
        assertEquals(3.0f, cfg.arcStrength, 0f);

        MotionConfig suppressed = MotionConfig.effectiveForLauncher(cfg.copy(), true);
        assertEquals(MotionConfig.NOTHING, suppressed.style);
        assertEquals(0f, suppressed.homeBlur, 0f);
    }
}
