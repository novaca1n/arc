package dev.novacain.arc.motion;

import org.junit.Test;

import dev.novacain.arc.motion.logic.ArcReferenceMotion;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ArcReferenceMotionTest {
    @Test
    public void cupLeadsWithTheTopOnOpenAndWithTheBottomOnClose() {
        assertTrue(ArcReferenceMotion.vertical(80, true, false, true, 2.2f, 0.12f)
                > ArcReferenceMotion.vertical(80, true, false, false, 2.2f, 0.12f));
        assertTrue(ArcReferenceMotion.vertical(150, false, false, false, 2.2f, 0.12f)
                > ArcReferenceMotion.vertical(150, false, false, true, 2.2f, 0.12f));
        for (boolean opening : new boolean[]{true, false}) {
            int end = ArcReferenceMotion.duration(opening, false);
            assertEquals(0f, ArcReferenceMotion.vertical(0, opening, false, true, 2.2f, 0.12f), 0f);
            assertEquals(1f, ArcReferenceMotion.vertical(end, opening, false, false, 2.2f, 0.12f), 0f);
        }
    }

    @Test
    public void cupRowsHaveSoftShouldersAndMeetAtTheCenter() {
        assertEquals(0f, ArcReferenceMotion.row(0f), 0f);
        assertEquals(0.5f, ArcReferenceMotion.row(0.5f), 0f);
        assertEquals(1f, ArcReferenceMotion.row(1f), 0f);
        assertTrue(ArcReferenceMotion.row(0.25f) < 0.25f);
        assertTrue(ArcReferenceMotion.row(0.75f) > 0.75f);
    }

    @Test
    public void cupIsFlatAtTheEndpointsAndMirrorsLateralMotion() {
        assertEquals(0f, ArcReferenceMotion.taper(100f, 100f, 1080f, 2.2f), 0f);
        assertEquals(0f, ArcReferenceMotion.taper(1080f, 100f, 1080f, 2.2f), 0f);
        assertTrue(ArcReferenceMotion.taper(350f, 100f, 1080f, 2.2f) > 0.3f);
        assertEquals(0f, ArcReferenceMotion.taper(350f, 100f, 1080f, 0f), 0f);
        float left = ArcReferenceMotion.skew(350f, 100f, 1080f, 200f, 100f, 540f, 2.2f);
        float right = ArcReferenceMotion.skew(350f, 100f, 1080f, 880f, 980f, 540f, 2.2f);
        assertTrue(left > 0f);
        assertEquals(left, -right, 0.0001f);
    }

    @Test
    public void reversedShapeStartsAtTheLastVisibleFrame() {
        assertEquals(0.17f, ArcReferenceMotion.join(0, 0.17f, 0f), 0f);
        assertEquals(0.10f, ArcReferenceMotion.join(200, 0.17f, 0.10f), 0f);
    }

    @Test
    public void springUsesFingerVelocityAndBounce() {
        assertEquals(0f, ArcReferenceMotion.gesture(1200f, 0, 100f), 0f);
        assertEquals(1.2f, ArcReferenceMotion.gesture(1200f, 0.001, 100f), 0.04f);
        assertEquals(-1.2f, ArcReferenceMotion.gesture(-1200f, 0.001, 100f), 0.04f);
        assertTrue(ArcReferenceMotion.width(180, true, false, 0.4f)
                > ArcReferenceMotion.width(180, true, false, 0f));
        assertEquals(18f, ArcReferenceMotion.reverse(18f, 300f, 0), 0f);
        assertTrue(ArcReferenceMotion.reverse(18f, 300f, 1) > 18f);
    }

    @Test
    public void iconArrivalFadesAtTheEndOfTheReturn() {
        assertEquals(0f, ArcReferenceMotion.iconArrival(0.23f), 0f);
        assertEquals(0.5f, ArcReferenceMotion.iconArrival(0.60f), 0.0001f);
        assertEquals(1f, ArcReferenceMotion.iconArrival(0.97f), 0f);
        for (int i = 1; i <= 100; i++) {
            assertTrue(ArcReferenceMotion.iconArrival(i / 100f)
                    >= ArcReferenceMotion.iconArrival((i - 1) / 100f));
        }
    }
}
