package dev.novacain.arc.clocks;

import android.view.View;

import com.novacain.arc.faces.ClockFace;
import com.novacain.arc.faces.ClockPrefs;
import com.novacain.arc.faces.Clocks;
import com.novacain.arc.sdk.MapPluginPrefs;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class ClockPluginPrefsTest {

    @Test
    public void resolvesDefaultsGlobalAndPerClockOverrides() {
        Map<String, Object> initial = new HashMap<>();
        initial.put("size", 1.35f);
        initial.put("colorMode", "2");
        initial.put("customColor", -16711936);
        initial.put("align", "1");
        initial.put("seconds", true);
        initial.put("hourFormat", "2");
        initial.put("leadingZero", false);
        initial.put("aodBrightness", 0.45f);
        initial.put("hideSystemDate", false);
        String overridden = Clocks.IDS[1];
        initial.put("clock." + overridden, "{\"offsetY\":-12,\"size\":1.8}");

        MapPluginPrefs pluginPrefs = new MapPluginPrefs(initial);
        ClockPluginPrefs store = new ClockPluginPrefs(pluginPrefs, Clocks::defaults);

        ClockPrefs crd = store.prefs(Clocks.DEFAULT);
        assertEquals(1.35f, crd.size, 0.001f);
        assertEquals(ClockPrefs.COLOR_CUSTOM, crd.colorMode);
        assertEquals(-16711936, crd.customColor);
        assertEquals(ClockPrefs.ALIGN_LEFT, crd.align);
        assertTrue(crd.seconds);
        assertEquals(ClockPrefs.FORMAT_24, crd.hourFormat);
        assertFalse(crd.leadingZero);
        assertEquals(0.45f, crd.aodBrightness, 0.001f);
        assertFalse(crd.hideSystemDate);

        ClockPrefs custom = store.prefs(overridden);
        assertEquals(1.8f, custom.size, 0.001f);
        assertEquals(-12f, custom.offsetY, 0.001f);
    }

    @Test
    public void hotReloadUpdatesAttachedFacesAndRefreshesSliceOnHideDateChange() {
        MapPluginPrefs pluginPrefs = new MapPluginPrefs(Map.of("hideSystemDate", false, "size", 1.0f));
        ClockPluginPrefs store = new ClockPluginPrefs(pluginPrefs, Clocks::defaults);
        AtomicInteger sliceRefreshes = new AtomicInteger();
        store.setSliceRefresher(sliceRefreshes::incrementAndGet);

        AtomicInteger prefsApplied = new AtomicInteger();
        AtomicBoolean lastHideDate = new AtomicBoolean(false);
        ClockFace stubFace = new ClockFace() {
            private ClockPrefs p = new ClockPrefs();

            @Override public View asView() { return null; }
            @Override public void setPrefs(ClockPrefs prefs) {
                this.p = prefs;
                prefsApplied.incrementAndGet();
                lastHideDate.set(prefs.hideSystemDate);
            }
            @Override public ClockPrefs getPrefs() { return p; }
            @Override public void setDoze(float amount) {}
            @Override public void setRegionDark(boolean dark) {}
            @Override public void setSeedColor(Integer color) {}
            @Override public void setSystem24(boolean is24) {}
            @Override public void setTimeZone(TimeZone tz) {}
            @Override public void setScreenOn(boolean on) {}
            @Override public void setSystemLayout(boolean centered, boolean normalSize) {}
            @Override public void refreshTime() {}
        };

        store.attach(Clocks.DEFAULT, stubFace);
        assertEquals(1, prefsApplied.get());
        assertFalse(lastHideDate.get());
        assertEquals(0, sliceRefreshes.get());

        pluginPrefs.update(Map.of("hideSystemDate", true, "size", 1.5f), "hideSystemDate");
        store.onPrefsChanged("hideSystemDate", pluginPrefs);

        assertEquals(2, prefsApplied.get());
        assertTrue(lastHideDate.get());
        assertEquals(1.5f, stubFace.getPrefs().size, 0.001f);
        assertEquals(1, sliceRefreshes.get());
    }
}
