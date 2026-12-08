package dev.novacain.arc.lucent.prefs;

import com.novacain.arc.sdk.MapPluginPrefs;

import org.junit.Test;

import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LucentConfigTest {
    @Test
    public void readsDefaultsAndClampsRanges() {
        LucentConfig defaults = LucentConfig.fromPrefs(new MapPluginPrefs());
        assertFalse(defaults.enabled);
        assertTrue(defaults.all);
        assertEquals(0.35f, defaults.opacity, 0.001f);
        assertTrue(defaults.blur);
        assertEquals(28f, defaults.blurRadiusDp, 0.001f);
        assertEquals(0.5f, defaults.grain, 0.001f);
        assertTrue(defaults.selectedIds.isEmpty());

        MapPluginPrefs custom = new MapPluginPrefs(Map.of(
                LucentConfig.KEY_ENABLED, true,
                LucentConfig.KEY_ALL, false,
                LucentConfig.KEY_OPACITY, 2.5f,
                LucentConfig.KEY_BLUR, true,
                LucentConfig.KEY_BLUR_RADIUS, 120f,
                LucentConfig.KEY_GRAIN, -0.4f,
                LucentConfig.KEY_SELECTED_IDS, "[10, 22, 35]"
        ), Map.of());
        LucentConfig cfg = LucentConfig.fromPrefs(custom);
        assertTrue(cfg.enabled);
        assertEquals(1f, cfg.opacity, 0.001f);
        assertEquals(80f, cfg.blurRadiusDp, 0.001f);
        assertEquals(0f, cfg.grain, 0.001f);
        assertTrue(cfg.applies(22));
        assertFalse(cfg.applies(99));
    }
}
