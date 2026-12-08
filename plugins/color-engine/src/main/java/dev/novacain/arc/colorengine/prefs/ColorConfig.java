package dev.novacain.arc.colorengine.prefs;

import com.novacain.arc.sdk.PluginPrefs;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Typed preferences for the Adaptive Color Engine plugin.
 */
public final class ColorConfig {
    public static final String WIDGETS_STAMP_KEY = "widgets_stamp";
    public static final String[] AREAS = {"active", "second", "notif", "icons", "widgets"};

    public static final class Area {
        public final boolean on;
        public final String palette;
        public final int tone;
        public final float strength;

        public Area(boolean on, String palette, int tone, float strength) {
            this.on = on;
            this.palette = palette;
            this.tone = Math.max(-3, Math.min(3, tone));
            this.strength = Math.max(0f, Math.min(1f, strength));
        }
    }

    public final boolean enabled;
    public final boolean vivid;
    private final Map<String, Area> areas;

    public ColorConfig(boolean enabled, boolean vivid, Map<String, Area> areas) {
        this.enabled = enabled;
        this.vivid = vivid;
        this.areas = Collections.unmodifiableMap(new LinkedHashMap<>(areas));
    }

    public Area area(String id) {
        return areas.get(id);
    }

    public static ColorConfig defaults() {
        Map<String, Area> map = new LinkedHashMap<>();
        map.put("active", new Area(true, "a1", 0, 1f));
        map.put("second", new Area(true, "a2", 0, 1f));
        map.put("notif", new Area(true, "a2", 0, 0.6f));
        map.put("icons", new Area(true, "a2", 0, 1f));
        map.put("widgets", new Area(true, "a2", 0, 1f));
        return new ColorConfig(false, false, map);
    }

    public static ColorConfig fromPrefs(PluginPrefs prefs) {
        if (prefs == null) return defaults();
        boolean enabled = prefs.getBoolean("enabled", false);
        boolean vivid = prefs.getBoolean("vivid", false);

        Map<String, Area> map = new LinkedHashMap<>();
        map.put("active", readArea(prefs, "active", true, "a1", 0, 1f));
        map.put("second", readArea(prefs, "second", true, "a2", 0, 1f));
        map.put("notif", readArea(prefs, "notif", true, "a2", 0, 0.6f));
        map.put("icons", readArea(prefs, "icons", true, "a2", 0, 1f));
        map.put("widgets", readArea(prefs, "widgets", true, "a2", 0, 1f));
        return new ColorConfig(enabled, vivid, map);
    }

    private static Area readArea(
            PluginPrefs prefs,
            String id,
            boolean defOn,
            String defPalette,
            int defTone,
            float defStrength
    ) {
        boolean on = prefs.getBoolean(id + "_on", defOn);
        String palette = prefs.getString(id + "_palette", defPalette);
        if (palette == null || palette.isEmpty()) palette = defPalette;
        int tone = prefs.getInt(id + "_tone", defTone);
        float strength = prefs.getFloat(id + "_strength", defStrength);
        return new Area(on, palette, tone, strength);
    }
}
