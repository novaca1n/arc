package dev.novacain.arc.glass.prefs;

import com.novacain.arc.sdk.MapPluginPrefs;

import org.junit.Test;

import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GlassConfigTest {
    @Test
    public void readsDefaultsAndClampsRanges() {
        GlassConfig defaults = GlassConfig.fromPrefs(new MapPluginPrefs());
        assertFalse(defaults.enabled);
        assertEquals(0.7f, defaults.shadeAlpha, 0.001f);
        assertEquals(40f, defaults.shadeBlurDp, 0.001f);
        assertEquals(0.15f, defaults.shadeGrain, 0.001f);
        assertEquals(0.6f, defaults.drawerAlpha, 0.001f);
        assertEquals(40f, defaults.drawerBlurDp, 0.001f);
        assertEquals(0.15f, defaults.drawerGrain, 0.001f);
        assertEquals(0.3f, defaults.searchAlpha, 0.001f);
        assertEquals(0.45f, defaults.panelAlpha, 0.001f);
        assertFalse(defaults.notifRound);
        assertEquals(26f, defaults.notifRadiusDp, 0.001f);
        assertEquals(8f, defaults.notifGapDp, 0.001f);

        MapPluginPrefs custom = new MapPluginPrefs(Map.ofEntries(
                Map.entry(GlassConfig.KEY_ENABLED, true),
                Map.entry(GlassConfig.KEY_SHADE_ALPHA, 1.5f),
                Map.entry(GlassConfig.KEY_SHADE_BLUR, 200f),
                Map.entry(GlassConfig.KEY_NOTIF_ROUND, true),
                Map.entry(GlassConfig.KEY_NOTIF_RADIUS, 2f),
                Map.entry(GlassConfig.KEY_NOTIF_GAP, 50f)
        ), Map.of());
        GlassConfig cfg = GlassConfig.fromPrefs(custom);
        assertTrue(cfg.enabled);
        assertEquals(1f, cfg.shadeAlpha, 0.001f);
        assertEquals(120f, cfg.shadeBlurDp, 0.001f);
        assertTrue(cfg.notifRound);
        assertEquals(8f, cfg.notifRadiusDp, 0.001f);
        assertEquals(24f, cfg.notifGapDp, 0.001f);
    }
}
