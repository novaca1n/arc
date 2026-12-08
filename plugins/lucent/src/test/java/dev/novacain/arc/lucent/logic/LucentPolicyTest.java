package dev.novacain.arc.lucent.logic;

import org.junit.Test;

import java.util.List;
import java.util.Set;

import dev.novacain.arc.lucent.prefs.LucentConfig;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LucentPolicyTest {
    @Test
    public void respectsSelectionAllFlagAndLiquidStateYield() {
        LucentConfig selectedOnly = new LucentConfig(true, false, 0.35f, true, 28f, 0.5f, Set.of(42));
        assertTrue(LucentPolicy.shouldApplyToItem(selectedOnly, 42, false));
        assertFalse(LucentPolicy.shouldApplyToItem(selectedOnly, 7, false));
        assertFalse(LucentPolicy.shouldApplyToItem(selectedOnly, 42, true)); // LiquidState yields

        LucentConfig applyAll = new LucentConfig(true, true, 0.4f, false, 28f, 0.5f, Set.of());
        assertTrue(LucentPolicy.shouldApplyToItem(applyAll, 7, false));
        assertFalse(LucentPolicy.shouldBlurItem(applyAll, 7, false)); // blur=false
        assertEquals(255, LucentPolicy.computeWidgetAlpha(applyAll, 7, true)); // LiquidState yields -> opaque
        assertEquals(102, LucentPolicy.computeWidgetAlpha(applyAll, 7, false));
    }

    @Test
    public void computesFolderColorsRadiiAndPanelBlurPolicy() {
        assertEquals(0x40112233, LucentPolicy.computeBackgroundColor(0x80112233, 0.5f));
        assertEquals(84, LucentPolicy.computeBlurRadiusPx(28f, 3.0f));

        LucentConfig cfg = new LucentConfig(true, true, 0.35f, true, 28f, 0.5f, Set.of());
        assertTrue(LucentPolicy.shouldBlurFolderPanel(cfg, 1, 180, false));
        assertFalse(LucentPolicy.shouldBlurFolderPanel(cfg, 1, 255, false)); // fully opaque panel
        assertFalse(LucentPolicy.shouldBlurFolderPanel(cfg, 1, 180, true));  // Liquid active
    }

    @Test
    public void filtersWidgetCardsAndSerializesHomeItems() {
        assertTrue(LucentPolicy.isWidgetCardCandidate(200, 100, 100000, 2));
        assertFalse(LucentPolicy.isWidgetCardCandidate(50, 50, 100000, 2)); // <10% area
        assertFalse(LucentPolicy.isWidgetCardCandidate(200, 100, 100000, 4)); // depth > 3

        assertEquals(Set.of(1, 2, 3), LucentPolicy.parseSelectedIds("[1, 2, 3]"));
        assertEquals(Set.of(4, 5), LucentPolicy.parseSelectedIds("4, 5, bad"));

        String json = LucentPolicy.serializeHomeItems(List.of(
                new LucentPolicy.HomeItem(11, "folder", "Work", 1),
                new LucentPolicy.HomeItem(12, "widget", "Clock", 2)
        ));
        assertTrue(json.contains("\"type\":\"folder\""));
        assertTrue(json.contains("\"title\":\"Clock\""));
    }
}
