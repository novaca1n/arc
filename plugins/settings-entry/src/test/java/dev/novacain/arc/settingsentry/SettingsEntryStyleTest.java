package dev.novacain.arc.settingsentry;

import com.novacain.arc.sdk.MapPluginPrefs;

import org.junit.Test;

import java.util.Collections;
import java.util.Map;

import dev.novacain.arc.settingsentry.prefs.SettingsEntryStyle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SettingsEntryStyleTest {
    @Test
    public void arcScriptOverridesManualPrefsWhenAllowed() {
        Map<String, Object> prefsMap = Map.of(
                "enabled", true,
                "allow_arc_script", true,
                "palette", "secondary",
                "radius", 24,
                "ripple_opacity", 20
        );
        Map<String, Map<String, String>> arcOptions = Map.of(
                SettingsEntryStyle.TARGET_ENTRY, Map.of("palette", "primary", "radius", "12"),
                SettingsEntryStyle.TARGET_RIPPLE, Map.of("opacity", "40")
        );

        SettingsEntryStyle resolved = SettingsEntryStyle.resolve(
                new MapPluginPrefs(prefsMap, Collections.emptyMap(), arcOptions),
                arcOptions
        );

        assertTrue(resolved.enabled);
        assertEquals(SettingsEntryStyle.PALETTE_PRIMARY, resolved.palette);
        assertEquals(12, resolved.radiusDp);
        assertEquals(40, resolved.rippleOpacityPercent);
        assertEquals(0x66FFFFFF, resolved.resolveRippleColor(true));
    }

    @Test
    public void clampsOutOfRangeValuesAndRespectsManualOnlyMode() {
        Map<String, Object> prefsMap = Map.of(
                "allow_arc_script", false,
                "palette", "tertiary",
                "radius", 64,
                "ripple_opacity", 150
        );
        Map<String, Map<String, String>> arcOptions = Map.of(
                SettingsEntryStyle.TARGET_ENTRY, Map.of("palette", "primary", "radius", "10")
        );

        SettingsEntryStyle resolved = SettingsEntryStyle.resolve(
                new MapPluginPrefs(prefsMap, Collections.emptyMap(), arcOptions),
                arcOptions
        );

        assertEquals(SettingsEntryStyle.PALETTE_TERTIARY, resolved.palette);
        assertEquals(32, resolved.radiusDp);
        assertEquals(100, resolved.rippleOpacityPercent);
        assertEquals(android.R.color.system_accent3_100, resolved.resolveAccentColorRes(false));
    }
}
