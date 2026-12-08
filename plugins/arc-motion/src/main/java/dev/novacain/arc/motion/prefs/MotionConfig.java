package dev.novacain.arc.motion.prefs;

import com.novacain.arc.sdk.PluginPrefs;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.Map;

/**
 * Motion engine configuration backed by {@link PluginPrefs} with JSON migration support
 * and zero dependency on {@code Settings.Global}.
 */
public final class MotionConfig {
    public static final String NOTHING = "nothing";
    public static final String COLOROS = "coloros";
    public static final String COLOROS_FAST = "coloros_fast";
    public static final String CUSTOM = "custom";
    public static final String VIDEO_REFERENCE = "video_reference";
    public static final String IN_NATIVE = "native";
    public static final float ARC_DEFAULT_STRENGTH = 2.2f;

    private static final String SCHEMA = "_darcSchema";
    private static final int VERSION = 1;
    private static final List<String> LEGACY = List.of("volume", "volumeHeight", "volumeY", "iconResize", "gravity");

    public String style = NOTHING;
    public float openStiffness = 342f;
    public float openDamping = 1f;
    public float closeStiffness = 342f;
    public float closeDamping = 1f;
    public float homeScale = 0.97f;
    public float blur = 34f;
    public boolean depth = false;
    public String inApp = IN_NATIVE;
    public float inAppSpeed = 1f;
    public float homeBlur = 0f;
    public String shade = NOTHING;
    public boolean stretch = false;
    public boolean stretchBottom = false;
    public boolean iconPress = false;
    public boolean debug = false;
    public boolean warp = false;
    public float arcStrength = ARC_DEFAULT_STRENGTH;
    public float arcSpeed = 1f;
    public float arcBounce = 0.12f;
    public int arcBands = 0;
    public boolean workspaceMirror = true;
    public boolean arcRecovery = false;

    public static MotionConfig preset(String style) {
        MotionConfig p = new MotionConfig();
        p.style = normalizeStyle(style);
        if (VIDEO_REFERENCE.equals(style)) {
            return p.applyVideoReference();
        }
        if (COLOROS_FAST.equals(style)) {
            p.openStiffness = 420f;
            p.openDamping = 1.04f;
            p.closeStiffness = 250f;
            p.closeDamping = 0.86f;
            p.homeScale = 0.9f;
            p.blur = 40f;
            p.inApp = COLOROS;
            p.depth = true;
            p.shade = COLOROS;
        }
        return p;
    }

    public MotionConfig applyVideoReference() {
        style = VIDEO_REFERENCE;
        openStiffness = 290f;
        openDamping = 1f;
        closeStiffness = 340f;
        closeDamping = 1f;
        homeScale = 0.94f;
        homeBlur = 34f;
        blur = 36f;
        depth = false;
        stretch = true;
        stretchBottom = true;
        warp = true;
        iconPress = false;
        return this;
    }

    public static String normalizeStyle(String style) {
        if ("fluid".equals(style)) return CUSTOM;
        return COLOROS_FAST.equals(style) || CUSTOM.equals(style) || VIDEO_REFERENCE.equals(style) ? style : NOTHING;
    }

    private static int normalizeBands(int bands) {
        return bands == 8 || bands == 16 ? bands : 0;
    }

    private static final List<MotionConfigStore.Field<MotionConfig, ?>> FIELDS = List.of(
            new MotionConfigStore.Field<>("style", NOTHING, (o, k, d) -> normalizeStyle(o.optString(k, d)), p -> p.style, (p, v) -> p.style = v),
            MotionConfigStore.decimal("openStiffness", 342f, 50f, 1500f, p -> p.openStiffness, (p, v) -> p.openStiffness = v),
            MotionConfigStore.decimal("openDamping", 1f, 0.55f, 1.2f, p -> p.openDamping, (p, v) -> p.openDamping = v),
            MotionConfigStore.decimal("closeStiffness", 342f, 50f, 1500f, p -> p.closeStiffness, (p, v) -> p.closeStiffness = v),
            MotionConfigStore.decimal("closeDamping", 1f, 0.55f, 1.2f, p -> p.closeDamping, (p, v) -> p.closeDamping = v),
            MotionConfigStore.decimal("homeScale", 0.97f, 0.7f, 1f, p -> p.homeScale, (p, v) -> p.homeScale = v),
            MotionConfigStore.decimal("blur", 34f, 0f, 64f, p -> p.blur, (p, v) -> p.blur = v),
            new MotionConfigStore.Field<>("inApp", IN_NATIVE, (o, k, d) -> COLOROS.equals(o.optString(k)) ? COLOROS : d, p -> p.inApp, (p, v) -> p.inApp = v),
            MotionConfigStore.decimal("inAppSpeed", 1f, 0.4f, 2.5f, p -> p.inAppSpeed, (p, v) -> p.inAppSpeed = v),
            MotionConfigStore.flag("depth", false, p -> p.depth, (p, v) -> p.depth = v),
            MotionConfigStore.decimal("homeBlur", 0f, 0f, 48f, p -> p.homeBlur, (p, v) -> p.homeBlur = v),
            new MotionConfigStore.Field<>("shade", NOTHING, (o, k, d) -> COLOROS.equals(o.optString(k)) ? COLOROS : d, p -> p.shade, (p, v) -> p.shade = v),
            MotionConfigStore.flag("stretch", false, p -> p.stretch, (p, v) -> p.stretch = v),
            MotionConfigStore.decimal("arcStrength", ARC_DEFAULT_STRENGTH, 0f, 4f, p -> p.arcStrength, (p, v) -> p.arcStrength = v),
            MotionConfigStore.decimal("arcSpeed", 1f, 0.5f, 2f, p -> p.arcSpeed, (p, v) -> p.arcSpeed = v),
            MotionConfigStore.decimal("arcBounce", 0.12f, 0f, 0.4f, p -> p.arcBounce, (p, v) -> p.arcBounce = v),
            new MotionConfigStore.Field<>("arcBands", 0, (o, k, d) -> normalizeBands(o.optInt(k, d)), p -> p.arcBands, (p, v) -> p.arcBands = v),
            MotionConfigStore.flag("stretchBottom", false, p -> p.stretchBottom, (p, v) -> p.stretchBottom = v),
            MotionConfigStore.flag("iconPress", false, p -> p.iconPress, (p, v) -> p.iconPress = v),
            MotionConfigStore.flag("warp", false, p -> p.warp, (p, v) -> p.warp = v),
            MotionConfigStore.flag("debug", false, p -> p.debug, (p, v) -> p.debug = v)
    );

    public static MotionConfig fromPrefs(PluginPrefs prefs) {
        if (prefs == null) return new MotionConfig();
        String legacyJson = prefs.getString("legacy_json", null);
        if (legacyJson != null && !legacyJson.isEmpty()) {
            MotionConfig migrated = fromJson(migrateJson(legacyJson));
            migrated.arcRecovery = prefs.getBoolean("arc_recovery", migrated.arcRecovery);
            migrated.workspaceMirror = prefs.getBoolean("workspace_mirror", migrated.workspaceMirror);
            return migrated;
        }
        Map<String, Object> all = prefs.getAll();
        String style = normalizeStyle(prefs.getString("style", NOTHING));
        MotionConfig cfg = preset(style);
        if (all.containsKey("open_stiffness")) cfg.openStiffness = clamp(prefs.getFloat("open_stiffness", cfg.openStiffness), 50f, 1500f);
        if (all.containsKey("open_damping")) cfg.openDamping = clamp(prefs.getFloat("open_damping", cfg.openDamping), 0.55f, 1.2f);
        if (all.containsKey("close_stiffness")) cfg.closeStiffness = clamp(prefs.getFloat("close_stiffness", cfg.closeStiffness), 50f, 1500f);
        if (all.containsKey("close_damping")) cfg.closeDamping = clamp(prefs.getFloat("close_damping", cfg.closeDamping), 0.55f, 1.2f);
        if (all.containsKey("home_scale")) cfg.homeScale = clamp(prefs.getFloat("home_scale", cfg.homeScale), 0.7f, 1f);
        if (all.containsKey("home_blur")) cfg.homeBlur = clamp(prefs.getFloat("home_blur", cfg.homeBlur), 0f, 48f);
        if (all.containsKey("blur")) cfg.blur = clamp(prefs.getFloat("blur", cfg.blur), 0f, 64f);
        if (all.containsKey("depth")) cfg.depth = prefs.getBoolean("depth", cfg.depth);
        if (all.containsKey("in_app")) {
            String inApp = prefs.getString("in_app", cfg.inApp);
            cfg.inApp = COLOROS.equals(inApp) ? COLOROS : IN_NATIVE;
        }
        if (all.containsKey("in_app_speed")) cfg.inAppSpeed = clamp(prefs.getFloat("in_app_speed", cfg.inAppSpeed), 0.4f, 2.5f);
        if (all.containsKey("shade")) {
            String shade = prefs.getString("shade", cfg.shade);
            cfg.shade = COLOROS.equals(shade) ? COLOROS : NOTHING;
        }
        if (all.containsKey("stretch")) cfg.stretch = prefs.getBoolean("stretch", cfg.stretch);
        if (all.containsKey("stretch_bottom")) cfg.stretchBottom = prefs.getBoolean("stretch_bottom", cfg.stretchBottom);
        if (all.containsKey("warp")) cfg.warp = prefs.getBoolean("warp", cfg.warp);
        if (all.containsKey("icon_press")) cfg.iconPress = prefs.getBoolean("icon_press", cfg.iconPress);
        if (all.containsKey("arc_strength")) cfg.arcStrength = clamp(prefs.getFloat("arc_strength", cfg.arcStrength), 0f, 4f);
        if (all.containsKey("arc_speed")) cfg.arcSpeed = clamp(prefs.getFloat("arc_speed", cfg.arcSpeed), 0.5f, 2f);
        if (all.containsKey("arc_bounce")) cfg.arcBounce = clamp(prefs.getFloat("arc_bounce", cfg.arcBounce), 0f, 0.4f);
        if (all.containsKey("arc_bands")) cfg.arcBands = normalizeBands(parseBands(prefs, cfg.arcBands));
        cfg.workspaceMirror = prefs.getBoolean("workspace_mirror", true);
        cfg.arcRecovery = prefs.getBoolean("arc_recovery", false);
        cfg.debug = prefs.getBoolean("debug", false);
        return cfg;
    }

    private static int parseBands(PluginPrefs prefs, int fallback) {
        String raw = prefs.getString("arc_bands", null);
        if (raw != null) {
            try {
                return Integer.parseInt(raw.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return prefs.getInt("arc_bands", fallback);
    }

    public static MotionConfig fromJson(String json) {
        MotionConfig prefs = new MotionConfig();
        JSONObject stored = MotionConfigStore.parse(json);
        if (stored == null) return prefs;
        String style = stored.optString("style", NOTHING);
        if (NOTHING.equals(normalizeStyle(style)) && !NOTHING.equals(style)) return prefs;
        MotionConfigStore.read(FIELDS, stored, prefs);
        return prefs;
    }

    public String toJson() {
        return MotionConfigStore.write(FIELDS, new JSONObject(), this);
    }

    public static String migrateJson(String raw) {
        JSONObject stored = MotionConfigStore.parse(raw);
        if (stored == null || stored.optInt(SCHEMA, 0) >= VERSION) return raw;
        for (String key : LEGACY) {
            stored.remove(key);
        }
        try {
            stored.put(SCHEMA, VERSION);
            return stored.toString();
        } catch (JSONException failure) {
            throw new IllegalStateException("Could not version animation settings", failure);
        }
    }

    public MotionConfig copy() {
        MotionConfig copy = fromJson(toJson());
        copy.workspaceMirror = workspaceMirror;
        copy.arcRecovery = arcRecovery;
        return copy;
    }

    public boolean colorOs() {
        return COLOROS_FAST.equals(style);
    }

    public boolean overridesLauncher() {
        return !NOTHING.equals(style);
    }

    public static MotionConfig effectiveForLauncher(MotionConfig prefs, boolean suppressArc) {
        if (suppressArc && VIDEO_REFERENCE.equals(prefs.style)) {
            prefs.style = NOTHING;
            prefs.homeBlur = 0f;
        }
        return prefs;
    }

    public static float clamp(float v, float lo, float hi) {
        return Float.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
    }
}
