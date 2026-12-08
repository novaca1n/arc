package dev.novacain.arc.lucent.logic;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import dev.novacain.arc.lucent.prefs.LucentConfig;

/**
 * Pure-JVM policy, color math, and item-serialization logic for Lucent.
 */
public final class LucentPolicy {
    private LucentPolicy() {}

    public static final class HomeItem {
        public final int id;
        public final String type;
        public final String title;
        public final int page;

        public HomeItem(int id, String type, String title, int page) {
            this.id = id;
            this.type = type;
            this.title = title;
            this.page = page;
        }
    }

    public static boolean shouldApplyToItem(LucentConfig config, int itemId, boolean liquidActive) {
        return config != null && !liquidActive && config.applies(itemId);
    }

    public static boolean shouldBlurItem(LucentConfig config, int itemId, boolean liquidActive) {
        return shouldApplyToItem(config, itemId, liquidActive) && config.blur;
    }

    public static boolean shouldBlurFolderPanel(
            LucentConfig config,
            int itemId,
            int paintAlpha,
            boolean liquidActive
    ) {
        return shouldBlurItem(config, itemId, liquidActive) && paintAlpha != 255;
    }

    /**
     * Scales the alpha channel of [originalArgb] by [opacity] using pure bitwise math.
     */
    public static int computeBackgroundColor(int originalArgb, float opacity) {
        float clamped = Float.isNaN(opacity) ? 0f : Math.max(0f, Math.min(1f, opacity));
        int origAlpha = (originalArgb >>> 24) & 0xFF;
        int newAlpha = Math.round(origAlpha * clamped) & 0xFF;
        return (newAlpha << 24) | (originalArgb & 0x00FFFFFF);
    }

    public static int computeWidgetAlpha(LucentConfig config, int itemId, boolean liquidActive) {
        return shouldApplyToItem(config, itemId, liquidActive) ? Math.round(255f * config.opacity) : 255;
    }

    public static int computeBlurRadiusPx(float blurRadiusDp, float density) {
        if (blurRadiusDp <= 0f || density <= 0f) return 0;
        return Math.max(1, Math.round(blurRadiusDp * density));
    }

    public static boolean isWidgetCardCandidate(int childWidth, int childHeight, int hostArea, int depth) {
        if (depth > 3 || hostArea <= 0 || childWidth <= 0 || childHeight <= 0) return false;
        long area = (long) childWidth * (long) childHeight;
        return area >= (hostArea / 10L);
    }

    public static Set<Integer> parseSelectedIds(String raw) {
        Set<Integer> ids = new LinkedHashSet<>();
        if (raw == null) return ids;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return ids;
        if (trimmed.startsWith("[")) {
            try {
                JSONArray array = new JSONArray(trimmed);
                for (int i = 0; i < array.length(); i++) {
                    ids.add(array.optInt(i));
                }
                return ids;
            } catch (Throwable ignored) {
                return ids;
            }
        }
        for (String part : trimmed.split(",")) {
            String s = part.trim();
            if (s.isEmpty()) continue;
            try {
                ids.add(Integer.parseInt(s));
            } catch (NumberFormatException ignored) {
            }
        }
        return ids;
    }

    public static String serializeHomeItems(List<HomeItem> items) {
        JSONArray list = new JSONArray();
        if (items != null) {
            for (HomeItem item : items) {
                try {
                    list.put(new JSONObject()
                            .put("id", item.id)
                            .put("type", item.type)
                            .put("title", item.title)
                            .put("page", item.page));
                } catch (Throwable ignored) {
                }
            }
        }
        return list.toString();
    }
}
