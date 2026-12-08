package dev.novacain.arc.depth.logic;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

public class DepthGeometryTest {
    @Test
    public void computeClipAppliesCoverAndMinimumFeather() {
        DepthGeometry.RectBounds clock = new DepthGeometry.RectBounds(100, 300, 600, 700); // height = 400
        DepthGeometry.ClipRegion region = DepthGeometry.computeClip(clock, 54, 120, 0.35f);

        assertEquals(154, region.left);
        assertEquals(654, region.right);
        // bTop = 420, lineY = 420 + 400 * 0.65 = 680, feather = max(8, 32) = 32
        assertEquals(680f, region.lineY, 0.01f);
        assertEquals(648f, region.featherTop, 0.01f);
        assertEquals(420f, region.eraseTop, 0.01f);
    }

    @Test
    public void computeLayoutRectIgnoresWakeAnimationTranslation() {
        // Simulate wake-up animation shifting root view by +300px in Y, while getLocationOnScreen includes it.
        DepthGeometry.ViewLayoutNode clock = new DepthGeometry.ViewLayoutNode(40, 200, 0, 0);
        DepthGeometry.ViewLayoutNode container = new DepthGeometry.ViewLayoutNode(60, 100, 0, 10);
        DepthGeometry.ViewLayoutNode root = new DepthGeometry.ViewLayoutNode(0, 0, 0, 0);

        DepthGeometry.RectBounds rect = DepthGeometry.computeLayoutRectWithoutTranslation(
                500, 300,
                Arrays.asList(clock, container, root),
                0, 300, // getLocationOnScreen reports +300px from translationY
                0f, 300f // root translationY during animation
        );

        assertNotNull(rect);
        assertEquals(100, rect.left);
        assertEquals(290, rect.top); // 200 + 100 - 10 (scrollY) + (300 - 300)
        assertEquals(600, rect.right);
        assertEquals(590, rect.bottom);
    }

    @Test
    public void computeWallpaperPaddingMatchesNothingFivePercentMargins() {
        DepthGeometry.WallpaperPadding pad = DepthGeometry.computeWallpaperPadding(1080, 2400);
        assertEquals(54, pad.marginX);
        assertEquals(120, pad.marginY);
        assertEquals(1188, pad.paddedWidth);
        assertEquals(2640, pad.paddedHeight);
        assertEquals(54, pad.offsetX);
        assertEquals(120, pad.offsetY);
    }
}
