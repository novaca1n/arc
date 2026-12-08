package dev.novacain.arc.colorengine.logic;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ColorMathTest {
    private static final ColorMath.ShadeLookup MOCK_PALETTE = (pal, shade) -> {
        // Monotonic lightness ramp across Material You shades (0 = white, 1000 = black).
        int lum;
        switch (shade) {
            case 0: lum = 255; break;
            case 10: lum = 248; break;
            case 50: lum = 235; break;
            case 100: lum = 215; break;
            case 200: lum = 190; break;
            case 300: lum = 160; break;
            case 400: lum = 130; break;
            case 500: lum = 105; break;
            case 600: lum = 80; break;
            case 700: lum = 55; break;
            case 800: lum = 35; break;
            case 900: lum = 20; break;
            default: lum = 0; break;
        }
        return 0xFF000000 | (lum << 16) | (lum << 8) | lum;
    };

    @Test
    public void separateEnforcesMinContrastWithinPackageAndNeverMovesIcons() {
        // Container (SURFACE) and icon (ICON_BG) collide at same output shade 800 despite different original shades.
        ColorMath.ColorEntry container = new ColorMath.ColorEntry(
                "com.nothing.launcher", "nt_folder_background", "SURFACE", false, "getAccent2", 1f, 100, 800);
        container.nightShade = 800;
        container.cn = MOCK_PALETTE.color("getAccent2", 800);

        ColorMath.ColorEntry iconBg = new ColorMath.ColorEntry(
                "com.nothing.launcher", "mono_nothing_background_color", "ICON_BG", false, "getAccent2", 1f, 50, 900);
        iconBg.nightShade = 800; // clamped from 900 to 800, colliding with container!
        iconBg.cn = MOCK_PALETTE.color("getAccent2", 800);

        // Another package with colliding shade should NOT affect com.nothing.launcher.
        ColorMath.ColorEntry otherPkg = new ColorMath.ColorEntry(
                "com.android.systemui", "qs_tile_inactive", "SURFACE", false, "getAccent2", 1f, 200, 800);
        otherPkg.nightShade = 800;
        otherPkg.cn = MOCK_PALETTE.color("getAccent2", 800);

        List<ColorMath.ColorEntry> entries = Arrays.asList(container, iconBg, otherPkg);
        ColorMath.separate(entries, MOCK_PALETTE, true);

        assertTrue("Container should move darker at night", container.moves > 0);
        assertEquals(900, container.nightShade);
        assertEquals("Icon background must never move", 0, iconBg.moves);
        assertEquals(800, iconBg.nightShade);
        assertTrue("Contrast L* must be >= 4.0", Math.abs(container.ln - iconBg.ln) >= ColorMath.MIN_DL);
    }

    @Test
    public void lstarBoundsAndShadeClamping() {
        assertEquals(0.0, ColorMath.lstar(0xFF000000), 0.1);
        assertEquals(100.0, ColorMath.lstar(0xFFFFFFFF), 0.1);
        assertEquals(100, ColorMath.shade("ACCENT", 0, false, 0));
        assertEquals(800, ColorMath.shade("ACCENT", 1000, false, 0));
        assertEquals(200, ColorMath.shade("ACCENT", 100, true, 0));
    }
}
