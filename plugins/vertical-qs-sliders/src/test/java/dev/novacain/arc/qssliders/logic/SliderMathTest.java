package dev.novacain.arc.qssliders.logic;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SliderMathTest {
    @Test
    public void brightnessGammaAndVolumeScaling() {
        assertEquals(0f, SliderMath.gammaToNormalized(0), 0.0001f);
        assertEquals(1f, SliderMath.gammaToNormalized(SliderMath.GAMMA_MAX), 0.0001f);
        assertEquals(32768, SliderMath.normalizedToGamma(0.5f));

        assertEquals(0.5f, SliderMath.volumeToNormalized(8, 16), 0.0001f);
        assertEquals(8, SliderMath.normalizedToVolume(0.5f, 16));
        assertEquals(0f, SliderMath.volumeToNormalized(5, 0), 0.0001f);
        assertEquals(10, SliderMath.brightnessHapticStep(0.5f));
    }

    @Test
    public void dragValueClampsToUnitInterval() {
        assertEquals(0.75f, SliderMath.dragValue(0.5f, 200f, 100f, 400), 0.0001f);
        assertEquals(1.0f, SliderMath.dragValue(0.8f, 300f, 0f, 200), 0.0001f);
        assertEquals(0.0f, SliderMath.dragValue(0.2f, 100f, 400f, 200), 0.0001f);
    }

    @Test
    public void tileSpecsSpanAndNativeBrightnessPredicate() {
        assertTrue(SliderMath.isOurSpec(SliderMath.SPEC_BRIGHT));
        assertTrue(SliderMath.isOurSpec(SliderMath.SPEC_VOLUME));
        assertFalse(SliderMath.isOurSpec("wifi"));
        assertTrue(SliderMath.isBrightnessSpec(SliderMath.SPEC_BRIGHT));
        assertFalse(SliderMath.isBrightnessSpec(SliderMath.SPEC_VOLUME));
        assertEquals(1, SliderMath.SPAN_X);
        assertEquals(2, SliderMath.SPAN_Y);

        assertTrue(SliderMath.shouldHideNativeBrightness(true, true, "wifi," + SliderMath.SPEC_BRIGHT + ",bt"));
        assertFalse(SliderMath.shouldHideNativeBrightness(true, true, "wifi," + SliderMath.SPEC_VOLUME));
        assertFalse(SliderMath.shouldHideNativeBrightness(false, true, SliderMath.SPEC_BRIGHT));
        assertFalse(SliderMath.shouldHideNativeBrightness(true, false, SliderMath.SPEC_BRIGHT));
    }
}
