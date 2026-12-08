package dev.novacain.arc.shadewarm;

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

import dev.novacain.arc.shadewarm.logic.ShadeWarmStateMachine;
import dev.novacain.arc.shadewarm.prefs.ShadeWarmConfig;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ShadeWarmLogicTest {
    @Test
    public void configDefaultsToEnabledAndReadsToggle() {
        assertTrue(ShadeWarmConfig.fromPrefs(null).enabled);
        Map<String, Object> map = new HashMap<>();
        map.put("enabled", false);
        assertFalse(ShadeWarmConfig.fromPrefs(new MapPluginPrefs(map, new HashMap<>())).enabled);
    }

    @Test
    public void stateMachineWarmsOnlyWhenEnabledRootPresentAndHidden() {
        ShadeWarmStateMachine sm = new ShadeWarmStateMachine();
        assertFalse(sm.onTouchDown(false, true, false));
        assertFalse(sm.isWarmed());

        assertFalse(sm.onTouchDown(true, false, false));
        assertFalse(sm.isWarmed());

        assertFalse(sm.onTouchDown(true, true, true));
        assertFalse(sm.isWarmed());
        assertFalse(sm.onTouchUpOrCancel());

        assertTrue(sm.onTouchDown(true, true, false));
        assertTrue(sm.isWarmed());
        assertTrue(sm.onTouchUpOrCancel());
        assertFalse(sm.isWarmed());
        assertFalse(sm.onTouchUpOrCancel());
    }

    @Test
    public void coolResetSkipsWhenPanelIsVisible() {
        assertFalse(ShadeWarmStateMachine.shouldApplyCoolReset(false, false));
        assertFalse(ShadeWarmStateMachine.shouldApplyCoolReset(true, true));
        assertTrue(ShadeWarmStateMachine.shouldApplyCoolReset(true, false));
    }

    @Test
    public void manifestUiSchemaParsesCleanly() throws Exception {
        Path manifestPath = Path.of("manifest.json");
        if (!Files.exists(manifestPath)) {
            manifestPath = Path.of("plugins/shade-warm/manifest.json");
        }
        JSONObject root = new JSONObject(Files.readString(manifestPath));
        List<UiSchemaItem> items = UiSchemaParser.INSTANCE.parse(root.getJSONArray("uiSchema"));
        assertEquals(1, items.size());
    }
}
