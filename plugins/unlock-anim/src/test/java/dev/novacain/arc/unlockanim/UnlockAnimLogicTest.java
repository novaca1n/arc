package dev.novacain.arc.unlockanim;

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

import dev.novacain.arc.unlockanim.logic.UnlockAnimEngine;
import dev.novacain.arc.unlockanim.prefs.UnlockAnimConfig;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class UnlockAnimLogicTest {
    @Test
    public void configClampsDistanceAndReadsToggle() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("enabled", false);
        raw.put("distance", 0.99f);
        UnlockAnimConfig cfg = UnlockAnimConfig.fromPrefs(new MapPluginPrefs(raw, new HashMap<>()));
        assertFalse(cfg.enabled);
        assertEquals(UnlockAnimConfig.MAX_DISTANCE, cfg.distance, 0.0001f);

        raw.put("distance", 0.01f);
        UnlockAnimConfig minCfg = UnlockAnimConfig.fromPrefs(new MapPluginPrefs(raw, new HashMap<>()));
        assertEquals(UnlockAnimConfig.MIN_DISTANCE, minCfg.distance, 0.0001f);
    }

    @Test
    public void keyguardTransitionAndPanelSwipeDriveProgressWithWidgetParallax() {
        UnlockAnimEngine engine = new UnlockAnimEngine();
        UnlockAnimConfig cfg = new UnlockAnimConfig(true, 0.20f);

        // Not on lockscreen yet -> panel expansion ignored
        assertFalse(engine.onPanelExpansionChanged(0.8f));
        assertFalse(engine.evaluate(cfg, 2400f).active);

        // Enter lockscreen
        engine.onKeyguardTransition("AOD", "LOCKSCREEN", 1f, "FINISHED");
        assertTrue(engine.isOnLockscreen());
        assertTrue(engine.onPanelExpansionChanged(0.89f)); // (1 - 0.89) / 0.22 = 0.5

        UnlockAnimEngine.FrameTransform mid = engine.evaluate(cfg, 2400f);
        assertTrue(mid.active);
        assertEquals(0.325f, mid.alpha, 0.001f);
        assertTrue(mid.clockTranslateYPx < mid.widgetsTranslateYPx);
        assertEquals(mid.clockTranslateYPx * UnlockAnimEngine.WIDGET_PARALLAX_LAG, mid.widgetsTranslateYPx, 0.01f);

        // Canceled fingerprint unlock resets transition progress
        engine.onKeyguardTransition("LOCKSCREEN", "GONE", 0.6f, "RUNNING");
        assertEquals(0.6f, engine.currentProgress(), 0.001f);
        engine.onKeyguardTransition("LOCKSCREEN", "GONE", 0.6f, "CANCELED");
        engine.onPanelExpansionChanged(1.0f);
        assertFalse(engine.evaluate(cfg, 2400f).active);

        // Disabled config forces inactive transform so views reset
        engine.onKeyguardTransition("LOCKSCREEN", "GONE", 0.5f, "RUNNING");
        UnlockAnimEngine.FrameTransform disabled = engine.evaluate(new UnlockAnimConfig(false, 0.22f), 2400f);
        assertFalse(disabled.active);
        assertEquals(1f, disabled.alpha, 0.001f);
    }

    @Test
    public void manifestUiSchemaParsesCleanly() throws Exception {
        Path manifestPath = Path.of("manifest.json");
        if (!Files.exists(manifestPath)) {
            manifestPath = Path.of("plugins/unlock-anim/manifest.json");
        }
        JSONObject root = new JSONObject(Files.readString(manifestPath));
        List<UiSchemaItem> items = UiSchemaParser.INSTANCE.parse(root.getJSONArray("uiSchema"));
        assertEquals(2, items.size());
    }
}
