package dev.novacain.arc.sidekey;

import com.novacain.arc.sdk.MapPluginPrefs;
import dev.novacain.arc.sidekey.logic.ArcOverlayStyle;
import dev.novacain.arc.sidekey.logic.StickyMotion;
import dev.novacain.arc.sidekey.prefs.SideKeyConfig;

import org.junit.Test;
import java.util.Map;
import static org.junit.Assert.*;

public class ArcOverlayStyleTest {
    @Test public void bezierJoinsTheBezelTangentiallyAndHoldIncreasesDepth() {
        float[] curve = ArcOverlayStyle.edgeCurve(22f, 36f);
        assertEquals(24, curve.length);
        assertEquals(0f, curve[0], 0f);
        assertEquals(0f, curve[20], 0f);
        assertEquals(0f, curve[22], 0f);
        assertEquals(36f, curve[23], 0f);
        assertEquals(-22f, curve[10], 0f);
        assertEquals(0f, curve[11], 0f);
        assertTrue(ArcOverlayStyle.depth(1f, 1f, 1f) > ArcOverlayStyle.depth(1f, 1f, 0f));
    }

    @Test public void repeatedSpringReversalSettlesAndReturnOpacityCloses() {
        StickyMotion spring = new StickyMotion();
        spring.target = 1f;
        for (int i = 0; i < 10; i++) spring.stepPanel(.016f, .65f);
        assertTrue(spring.value > 0f);
        float before = spring.value;
        spring.target = 0f;
        assertEquals(before, spring.value, 0f);
        for (int i = 0; i < 300; i++) spring.stepPanel(.016f, .65f);
        assertEquals(0f, spring.value, .001f);
        assertEquals(1f, ArcOverlayStyle.returnOpacity(0f, .65f), .001f);
        assertTrue(ArcOverlayStyle.returnOpacity(.85f, .65f) < 1f);
        assertEquals(0f, ArcOverlayStyle.returnOpacity(1f, .65f), .001f);
    }

    @Test public void captureExclusionPreservesOtherFlagsAndRequiresASkipFlag() {
        assertEquals(0x20100004, ArcOverlayStyle.captureExcludedFlags(4, 0x20000000, 0x100000));
        assertThrows(IllegalArgumentException.class, () -> ArcOverlayStyle.captureExcludedFlags(4, 0x20000000, 0));
    }

    @Test public void oldAndNewPositionsAndEffectsSurviveThePolicySnapshot() {
        var config = SideKeyConfig.fromPrefs(new MapPluginPrefs(Map.of(
                "config_json", "{\"positions\":[{\"right\":true,\"y\":0.24},{\"y\":0.49},{\"y\":0.58},{\"y\":0.69}],\"bindings\":[{\"action\":\"camera\"}]}",
                "positions", "[{\"y\":-2},null,{\"right\":false},{\"right\":false,\"y\":0.81}]",
                "mini_player", false, "battery_pill", false, "launcher_return", false,
                "edge_size", 1.4, "edge_intensity", .65, "preview", "123", "preview_kind", 2,
                "preview_action", "player"
        )));
        var copy = config.copy();
        assertArrayEquals(new float[]{.04f, .49f, .58f, .81f}, copy.y, .001f);
        assertArrayEquals(new boolean[]{true, false, false, false}, copy.right);
        assertEquals("camera", copy.actions[0]);
        assertFalse(copy.miniPlayer);
        assertFalse(copy.batteryPill);
        assertFalse(copy.launcherReturn);
        assertEquals(1.4f, copy.edgeSize, .001f);
        assertEquals(.65f, copy.edgeIntensity, .001f);
        assertEquals(2, copy.previewKind);
        assertEquals(123L, copy.preview);
        assertEquals("player", copy.previewAction);
    }

    @Test public void surfaceAndBatteryStayStrictMonochromeNearBlack() {
        assertEquals(ArcOverlayStyle.PLAYER_SURFACE, ArcOverlayStyle.surface(0));
        int tinted = ArcOverlayStyle.surface(0xFFFF0000);
        int r = (tinted >>> 16) & 0xFF;
        int g = (tinted >>> 8) & 0xFF;
        int b = tinted & 0xFF;
        assertTrue("surface must remain deep near-black", r < 40 && g < 20 && b < 20);
        assertEquals(ArcOverlayStyle.TEXT_PRIMARY, ArcOverlayStyle.batteryTint(0xFFC9D2FF, 54, false));
        assertEquals(ArcOverlayStyle.TEXT_PRIMARY, ArcOverlayStyle.batteryTint(0xFFC9D2FF, 8, false));
        assertEquals(ArcOverlayStyle.TEXT_PRIMARY, ArcOverlayStyle.batteryTint(0xFFC9D2FF, 85, true));
    }
}
