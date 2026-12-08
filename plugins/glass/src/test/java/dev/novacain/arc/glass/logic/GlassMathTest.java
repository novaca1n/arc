package dev.novacain.arc.glass.logic;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GlassMathTest {
    @Test
    public void computesShadeScrimBlurAndGrainMath() {
        assertEquals(0.7f, GlassMath.resolveScrimAlpha(1.0f, 0.7f), 0.001f);
        assertEquals(0.4f, GlassMath.resolveScrimAlpha(0.4f, 0.7f), 0.001f);

        assertEquals(0.7f, GlassMath.clampBehindAlpha(1.0f, 0.7f, "UNLOCKED"), 0.001f);
        assertEquals(0.7f, GlassMath.clampBehindAlpha(0.9f, 0.7f, "SHADE_LOCKED"), 0.001f);
        assertEquals(1.0f, GlassMath.clampBehindAlpha(1.0f, 0.7f, "KEYGUARD"), 0.001f);

        // 23px max -> 40dp * 3 = 120px target
        assertEquals(120, GlassMath.computeShadeBlurRadius(23, 23f, 40f, 3f));
        assertTrue(GlassMath.shouldClearOpaqueForShade(0.7f));
        assertFalse(GlassMath.shouldClearOpaqueForShade(1.0f));

        assertEquals(0.15f, GlassMath.computeScrimGrainStrength(0.15f, 0.7f, 0.7f), 0.001f);
        assertEquals(0f, GlassMath.computeScrimGrainStrength(0.15f, 0.005f, 0.7f), 0.001f);
    }

    @Test
    public void computesLauncherDrawerSearchAndPanelMath() {
        // Search bar fill: 0.6 + 0.4 * 0.3 = 0.72 -> round(255 * 0.72) = 184 (0xB8)
        assertEquals(0xB8112233, GlassMath.computeSearchBarFillColor(0xFF112233, 0.3f));

        assertEquals(60, GlassMath.computeDrawerDepthBlurRadius(0.5f, 1.0f, 40f, 3f));
        assertEquals(30, GlassMath.computeSheetBlurRadius(40f, 3f, 0.5f));
        assertEquals(24f, GlassMath.computePanelBlurDp(40f), 0.001f);

        assertTrue(GlassMath.shouldApplyPanelGlass(true, false));
        assertFalse(GlassMath.shouldApplyPanelGlass(true, true)); // LiquidState yields

        assertEquals(26f, GlassMath.resolveNotificationDimenDp(101, 101, 102, 103, 26f, 8f), 0.001f);
        assertEquals(8f, GlassMath.resolveNotificationDimenDp(103, 101, 102, 103, 26f, 8f), 0.001f);
        assertEquals(-1f, GlassMath.resolveNotificationDimenDp(999, 101, 102, 103, 26f, 8f), 0.001f);

        // 8-element GradientDrawable order (tl, tr, br, bl) -> (tl, tr, bl, br) clamped to half
        float[] r = GlassMath.computeCornerRadii(
                false,
                new float[]{10f, 10f, 20f, 20f, 30f, 30f, 40f, 40f},
                0f,
                50,
                100
        );
        assertArrayEquals(new float[]{10f, 20f, 25f, 25f}, r, 0.001f);
    }
}
