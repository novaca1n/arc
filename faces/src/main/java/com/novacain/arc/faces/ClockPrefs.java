package com.novacain.arc.faces;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Настройки часов. Хранятся в приложении (JSON), в SystemUI приезжают через ContentProvider.
 * Значения по умолчанию подобраны так, чтобы часы выглядели «как у Nothing» сразу после выбора.
 */
public final class ClockPrefs {
    public static final int COLOR_THEME = 0;      // белые/тёмные — по яркости обоев под часами, как у Nothing
    public static final int COLOR_WALLPAPER = 1;  // акцент из обоев (seed color)
    public static final int COLOR_CUSTOM = 2;

    public static final int ALIGN_SYSTEM = 0, ALIGN_LEFT = 1, ALIGN_CENTER = 2, ALIGN_RIGHT = 3;
    public static final int FORMAT_SYSTEM = 0, FORMAT_12 = 1, FORMAT_24 = 2;

    // ── общие ──
    public int colorMode = COLOR_THEME;
    public int customColor = 0xFFF0471E;          // оранжевый CMF
    public float size = 1f;                        // 0.5…1.6 от «родного» размера часов Nothing
    public float offsetX = 0f, offsetY = 0f;       // смещение, dp
    public int align = ALIGN_SYSTEM;
    public boolean seconds = false;
    public int hourFormat = FORMAT_SYSTEM;
    public boolean leadingZero = true;
    public float aodBrightness = 0.65f;            // яркость в режиме Always-on (0.2…1)

    // ── дата Nothing над часами: прятать, если у часов своя дата (иначе дублируется) ──
    public boolean hideSystemDate = false;
    public boolean aniAnimated = true, aniTint = false;
    public int aniSpacing = 1, aniSize = 2;

    public static ClockPrefs fromJson(String json) {
        return fromJson(json, new ClockPrefs());
    }

    /** Наложить сохранённое поверх значений по умолчанию конкретных часов (см. Clocks.defaults). */
    public static ClockPrefs fromJson(String json, ClockPrefs base) {
        ClockPrefs p = base;
        if (json == null || json.isEmpty()) return p;
        try {
            JSONObject o = new JSONObject(json);
            p.colorMode = o.optInt("colorMode", p.colorMode);
            p.customColor = o.optInt("customColor", p.customColor);
            p.size = clamp((float) o.optDouble("size", p.size), 0.5f, 2.5f);
            p.offsetX = (float) o.optDouble("offsetX", p.offsetX);
            p.offsetY = (float) o.optDouble("offsetY", p.offsetY);
            p.align = o.optInt("align", p.align);
            p.seconds = o.optBoolean("seconds", p.seconds);
            p.hourFormat = o.optInt("hourFormat", p.hourFormat);
            p.leadingZero = o.optBoolean("leadingZero", p.leadingZero);
            p.aodBrightness = clamp((float) o.optDouble("aodBrightness", p.aodBrightness), 0.2f, 1f);
            p.hideSystemDate = o.optBoolean("hideSystemDate", p.hideSystemDate);
            p.aniAnimated=o.optBoolean("aniAnimated",p.aniAnimated);
            p.aniTint=o.optBoolean("aniTint",p.aniTint);
            p.aniSpacing=Math.max(0,Math.min(3,o.optInt("aniSpacing",p.aniSpacing)));
            p.aniSize=Math.max(0,Math.min(2,o.optInt("aniSize",p.aniSize)));
        } catch (JSONException ignored) {
            // испорченные настройки — остаются значения по умолчанию, часы не падают
        }
        return p;
    }

    public String toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("colorMode", colorMode).put("customColor", customColor).put("size", size)
                    .put("offsetX", offsetX).put("offsetY", offsetY).put("align", align)
                    .put("seconds", seconds).put("hourFormat", hourFormat).put("leadingZero", leadingZero)
                    .put("aodBrightness", aodBrightness)
                    .put("hideSystemDate", hideSystemDate)
                    .put("aniAnimated",aniAnimated).put("aniTint",aniTint).put("aniSpacing",aniSpacing).put("aniSize",aniSize);
        } catch (JSONException ignored) {
        }
        return o.toString();
    }

    public ClockPrefs copy() {
        return fromJson(toJson());
    }

    static float clamp(float v, float lo, float hi) {
        return Float.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
    }
}
