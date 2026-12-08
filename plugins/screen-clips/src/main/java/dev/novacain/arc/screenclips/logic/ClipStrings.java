package dev.novacain.arc.screenclips.logic;

import com.novacain.arc.sdk.PluginAssets;

import org.json.JSONObject;

import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

/**
 * Loads localized strings from `assets/strings.json` via [PluginAssets] with EN fallback.
 */
public final class ClipStrings {
    private static final Map<String, String> DEFAULT_EN;

    static {
        Map<String, String> en = new HashMap<>();
        en.put("app_name", "Screen Clips");
        en.put("overlay_title", "Show clips over apps");
        en.put("overlay_reason", "Allow Screen Clips to display over other apps so the selected area can stay on screen as you switch apps.");
        en.put("open_settings", "Open settings");
        en.put("select_area", "Drag to select an area");
        en.put("cancel", "Cancel");
        en.put("copy", "Copy");
        en.put("close", "Close");
        en.put("clip_label", "Pinned screen clip");
        en.put("channels", "Screen clips");
        en.put("capturing", "Selecting an area");
        en.put("capture_failed", "Couldn't capture the screen");
        en.put("copy_failed", "Couldn't copy the clip");
        en.put("copied", "Clip copied");
        DEFAULT_EN = Collections.unmodifiableMap(en);
    }

    private final Map<String, String> active;

    private ClipStrings(Map<String, String> active) {
        this.active = active;
    }

    public static ClipStrings load(PluginAssets assets, Locale locale) {
        if (assets == null || !assets.exists("strings.json")) {
            return new ClipStrings(DEFAULT_EN);
        }
        try {
            return parse(assets.readText("strings.json"), locale);
        } catch (Throwable ignored) {
            return new ClipStrings(DEFAULT_EN);
        }
    }

    public static ClipStrings parse(String rawJson, Locale locale) {
        Map<String, String> merged = new HashMap<>(DEFAULT_EN);
        try {
            JSONObject root = new JSONObject(rawJson);
            mergeObject(merged, root.optJSONObject("en"));
            if (locale != null) {
                String lang = locale.getLanguage();
                if (lang != null && !lang.isEmpty() && !"en".equals(lang)) {
                    mergeObject(merged, root.optJSONObject(lang));
                }
            }
        } catch (Throwable ignored) {
        }
        return new ClipStrings(Collections.unmodifiableMap(merged));
    }

    public String get(String key) {
        return active.getOrDefault(key, DEFAULT_EN.getOrDefault(key, key));
    }

    private static void mergeObject(Map<String, String> target, JSONObject obj) {
        if (obj == null) return;
        Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            String v = obj.optString(k, "");
            if (!v.isEmpty()) {
                target.put(k, v);
            }
        }
    }
}
