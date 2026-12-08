package dev.novacain.arc.nav;

import com.novacain.arc.sdk.MapPluginPrefs;
import com.novacain.arc.sdk.UiSchemaItem;
import com.novacain.arc.sdk.UiSchemaParser;

import org.json.JSONObject;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dev.novacain.arc.nav.logic.NavStyleMath;
import dev.novacain.arc.nav.prefs.NavConfig;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class NavLogicTest {
    @Test
    public void configClampsAndNormalizesValues() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("enabled", true);
        raw.put("color", "invalid");
        raw.put("width", 500f);
        raw.put("thickness", 1f);
        raw.put("opacity", 1.5f);

        NavConfig cfg = NavConfig.fromPrefs(new MapPluginPrefs(raw, new HashMap<>()));
        assertTrue(cfg.enabled);
        assertEquals(NavConfig.PALETTE_SYSTEM, cfg.color);
        assertEquals(300f, cfg.widthDp, 0.001f);
        assertEquals(2f, cfg.thicknessDp, 0.001f);
        assertEquals(1f, cfg.opacity, 0.001f);
        assertFalse(cfg.usesCustomColor());

        raw.put("color", "a2");
        NavConfig a2 = NavConfig.fromPrefs(new MapPluginPrefs(raw, new HashMap<>()));
        assertTrue(a2.usesCustomColor());
        assertEquals("a2", a2.color);
    }

    @Test
    public void restoresOriginalDimensionsAndColorsWhenDisabled() {
        NavConfig disabled = new NavConfig(false, "a1", 200f, 8f, 0.5f);
        assertEquals(6.5f, NavStyleMath.resolveSystemUiRadiusPx(disabled, 3f, 6.5f), 0.001f);
        assertEquals(396, NavStyleMath.resolveSystemUiWidthPx(disabled, 3f, 396));
        assertEquals(1f, NavStyleMath.resolveSystemUiAlpha(disabled), 0.001f);
        assertEquals(396, NavStyleMath.resolveLauncherWidthPx(disabled, 3f, 396));
        assertEquals(12, NavStyleMath.resolveLauncherHeightPx(disabled, 3f, 12));
        assertEquals(0xFFFFFFFF, NavStyleMath.resolveLauncherHandleColor(disabled, 0xFFFFFFFF, 0xFF112233));
    }

    @Test
    public void appliesCustomDimensionsAndOpacityWhenEnabled() {
        NavConfig enabled = new NavConfig(true, "a3", 180f, 6f, 0.5f);
        assertEquals(9f, NavStyleMath.resolveSystemUiRadiusPx(enabled, 3f, 6f), 0.001f);
        assertEquals(540, NavStyleMath.resolveSystemUiWidthPx(enabled, 3f, 396));
        assertEquals(0.5f, NavStyleMath.resolveSystemUiAlpha(enabled), 0.001f);
        assertEquals(540, NavStyleMath.resolveLauncherWidthPx(enabled, 3f, 396));
        assertEquals(18, NavStyleMath.resolveLauncherHeightPx(enabled, 3f, 12));
        assertEquals(0x80112233, NavStyleMath.resolveLauncherHandleColor(enabled, 0xFFFFFFFF, 0xFF112233));

        int mid = NavStyleMath.interpolateArgb(0.5f, 0xFF000000, 0xFFFFFFFF);
        assertEquals(0xFF808080, mid);
    }

    @Test
    public void manifestUiSchemaParsesCleanly() throws Exception {
        Path manifestPath = Path.of("manifest.json");
        if (!Files.exists(manifestPath)) {
            manifestPath = Path.of("plugins/nav/manifest.json");
        }
        JSONObject root = new JSONObject(Files.readString(manifestPath));
        List<UiSchemaItem> items = UiSchemaParser.INSTANCE.parse(root.getJSONArray("uiSchema"));
        assertEquals(5, items.size());
    }
}
