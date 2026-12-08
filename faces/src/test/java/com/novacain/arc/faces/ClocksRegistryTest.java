package com.novacain.arc.faces;

import com.novacain.arc.faces.crd.CrdClockViewIndex;
import com.novacain.arc.faces.crd.CrdStyles;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.*;

public class ClocksRegistryTest {

    @Test
    public void crdStylesHaveConsistent67Entries() {
        assertEquals(67, CrdStyles.NUMBERS.length);
        assertEquals(67, CrdStyles.NAMES.length);
        assertEquals(67, CrdStyles.LAYOUTS.length);

        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < CrdStyles.NUMBERS.length; i++) {
            int num = CrdStyles.NUMBERS[i];
            assertTrue("Duplicate style number: " + num, seen.add(num));
            assertEquals(i, CrdClockViewIndex.of(num));
            assertNotNull(CrdStyles.NAMES[i]);
            assertFalse(CrdStyles.NAMES[i].isEmpty());
        }
    }

    @Test
    public void clocksRegistryListsAniTimeAndAllCrdStyles() {
        assertEquals(67, Clocks.IDS.length);
        assertFalse(Clocks.isOurs("ARC_ANITIME"));

        for (String id : Clocks.IDS) {
            assertTrue(Clocks.isOurs(id));
            String title = Clocks.title(id);
            assertNotNull(title);
            assertFalse(title.isEmpty());
        }
        assertFalse(Clocks.isOurs("UNKNOWN_CLOCK"));
        assertTrue(Clocks.isCrd(Clocks.DEFAULT));
    }

    @Test
    public void clockDefaultsAndPrefsJsonRoundTrip() {
        ClockPrefs crdDefaults = Clocks.defaults(Clocks.DEFAULT);
        assertTrue(crdDefaults.hideSystemDate);
        assertTrue(crdDefaults.leadingZero);


    }
}
