package dev.novacain.arc.lucent.prefs;

import com.novacain.arc.sdk.PluginPrefs;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

import dev.novacain.arc.lucent.logic.LucentPolicy;

/**
 * Typed preferences for `dev.novacain.arc.lucent`, backed by [PluginPrefs].
 */
public final class LucentConfig {
    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_ALL = "all";
    public static final String KEY_OPACITY = "opacity";
    public static final String KEY_BLUR = "blur";
    public static final String KEY_BLUR_RADIUS = "blur_radius";
    public static final String KEY_GRAIN = "grain";
    public static final String KEY_SELECTED_IDS = "selected_ids";
    public static final String KEY_HOME_ITEMS = "home_items";

    public final boolean enabled;
    public final boolean all;
    public final float opacity;
    public final boolean blur;
    public final float blurRadiusDp;
    public final float grain;
    public final Set<Integer> selectedIds;

    public LucentConfig(
            boolean enabled,
            boolean all,
            float opacity,
            boolean blur,
            float blurRadiusDp,
            float grain,
            Set<Integer> selectedIds
    ) {
        this.enabled = enabled;
        this.all = all;
        this.opacity = clamp(opacity, 0f, 1f);
        this.blur = blur;
        this.blurRadiusDp = clamp(blurRadiusDp, 4f, 80f);
        this.grain = clamp(grain, 0f, 1f);
        this.selectedIds = selectedIds == null
                ? Collections.emptySet()
                : Collections.unmodifiableSet(new LinkedHashSet<>(selectedIds));
    }

    public static LucentConfig defaults() {
        return new LucentConfig(false, true, 0.35f, true, 28f, 0.5f, Collections.emptySet());
    }

    public static LucentConfig fromPrefs(PluginPrefs prefs) {
        if (prefs == null) return defaults();
        return new LucentConfig(
                prefs.getBoolean(KEY_ENABLED, false),
                prefs.getBoolean(KEY_ALL, true),
                prefs.getFloat(KEY_OPACITY, 0.35f),
                prefs.getBoolean(KEY_BLUR, true),
                prefs.getFloat(KEY_BLUR_RADIUS, 28f),
                prefs.getFloat(KEY_GRAIN, 0.5f),
                LucentPolicy.parseSelectedIds(prefs.getString(KEY_SELECTED_IDS, null))
        );
    }

    public boolean applies(int itemId) {
        return enabled && (all || selectedIds.contains(itemId));
    }

    private static float clamp(float value, float min, float max) {
        if (Float.isNaN(value)) return min;
        return Math.max(min, Math.min(max, value));
    }
}
