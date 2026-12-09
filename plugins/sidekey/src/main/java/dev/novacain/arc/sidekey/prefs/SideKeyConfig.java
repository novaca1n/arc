package dev.novacain.arc.sidekey.prefs;

import android.view.KeyEvent;

import com.novacain.arc.sdk.PluginPrefs;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Map;

/**
 * PluginPrefs-backed configuration for `dev.novacain.arc.sidekey`.
 * Replaces legacy `Settings.Global` user settings with hot-reloadable `PluginPrefs`.
 */
public final class SideKeyConfig {
    public static final String PREF_JSON_KEY = "config_json";
    public static final int GESTURE_PROTOCOL = 2;
    public static final String VECTOR_FRAMEWORK_SCOPE = "system";
    public static final int VOLUME_UP = 0;
    public static final int VOLUME_DOWN = 1;
    public static final int POWER = 2;
    public static final int ESSENTIAL = 3;
    public static final int TRIPLE_SLOT = 3;
    public static final int TAP_HOLD_SLOT = 4;
    public static final String SCREEN_CLIPS_PACKAGE = "dev.novacain.screenclips";
    public static final String[] ACTIONS = {
        "stock", "none", "torch", "screenshot", "camera",
        "media", "player", "battery", "ringer", "screen_clips", "app"
    };
    private static final String[] ACTION_KEYS = {
        "action_single", "action_double", "action_hold", "action_triple", "action_tap_hold"
    };
    private static final String[] APP_KEYS = {
        "app_single", "app_double", "app_hold", "app_triple", "app_tap_hold"
    };

    public boolean enabled;
    public boolean remap;
    public boolean feedback = true;
    public boolean haptics = true;
    public boolean batteryActivity = true;
    public boolean miniPlayer = true;
    public boolean batteryPill = true;
    public boolean launcherReturn = true;
    public float edgeSize = 1f;
    public float edgeIntensity = 0.85f;
    public String previewAction = "stock";
    public float elasticity = 0.65f;
    public final boolean[] right = {false, false, true, true};
    public final float[] y = {0.32f, 0.40f, 0.40f, 0.60f};
    public int keyCode = -1;
    public int scanCode;
    public final String[] actions = {"stock", "stock", "stock", "none", "none"};
    public final String[] apps = {"", "", "", "", ""};
    public long learnUntil;
    public int learnBoot = -1;
    public long preview;
    public int previewKind = ESSENTIAL;

    public enum InitStatus {
        NOT_APPLIED, POLICY_MISSING, UI_MISSING, UPDATE_PENDING, INITIALIZED
    }

    public static float elasticity(float value) {
        if (!Float.isFinite(value)) return 0.65f;
        float normalized = value > 1f ? value / 100f : value;
        return Math.max(0f, Math.min(1f, normalized));
    }

    public static boolean needsSetup(boolean enabled, int active, List<String> scope) {
        return enabled && (active != 1 || scope == null || !scope.contains(VECTOR_FRAMEWORK_SCOPE));
    }

    public static boolean canLearn(int active, int boot, int policyBoot) {
        return active == 1 && boot >= 0 && policyBoot == boot;
    }

    public static long runtimeStamp(int boot) {
        return boot < 0 ? -1L : ((long) boot << 32) | GESTURE_PROTOCOL;
    }

    public static InitStatus initStatus(
            int active, int boot, int policyBoot, int uiBoot,
            long policyRuntime, long uiRuntime
    ) {
        if (active != 1) return InitStatus.NOT_APPLIED;
        if (!canLearn(active, boot, policyBoot)) return InitStatus.POLICY_MISSING;
        if (uiBoot != boot) return InitStatus.UI_MISSING;
        long expected = runtimeStamp(boot);
        if (policyRuntime != expected || uiRuntime != expected) return InitStatus.UPDATE_PENDING;
        return InitStatus.INITIALIZED;
    }

    public boolean learned() {
        return bindable(keyCode, scanCode, 0);
    }

    public static boolean bindable(int code, int scan, int device) {
        return code >= 0 && scan > 0 && device >= 0
                && code != KeyEvent.KEYCODE_POWER
                && code != KeyEvent.KEYCODE_VOLUME_UP
                && code != KeyEvent.KEYCODE_VOLUME_DOWN
                && code != KeyEvent.KEYCODE_VOLUME_MUTE
                && code != KeyEvent.KEYCODE_HOME
                && code != KeyEvent.KEYCODE_BACK
                && code != KeyEvent.KEYCODE_APP_SWITCH
                && code != KeyEvent.KEYCODE_SLEEP
                && code != KeyEvent.KEYCODE_WAKEUP;
    }

    public boolean custom() {
        if (!enabled || !remap || !learned()) return false;
        for (int i = 0; i < TRIPLE_SLOT; i++) {
            if (!"stock".equals(actions[i])) return true;
        }
        for (int i = TRIPLE_SLOT; i < actions.length; i++) {
            if (combinationEnabled(i)) return true;
        }
        return false;
    }

    public boolean combinationEnabled(int slot) {
        return !"none".equals(actions[slot]) && !"stock".equals(actions[slot]);
    }

    public boolean needsReplay() {
        for (String action : actions) {
            if ("stock".equals(action) || "screenshot".equals(action)) return true;
        }
        return false;
    }

    public boolean matches(int code, int scan) {
        return learned() && code == keyCode && scan == scanCode;
    }

    public static boolean validAction(String action) {
        if (action == null) return false;
        for (String item : ACTIONS) {
            if (item.equals(action)) return true;
        }
        return false;
    }

    public SideKeyConfig copy() {
        return fromJson(toJson());
    }

    public static SideKeyConfig fromPrefs(PluginPrefs prefs) {
        if (prefs == null) return new SideKeyConfig();
        String json = prefs.getString(PREF_JSON_KEY, null);
        SideKeyConfig cfg = (json != null && !json.isEmpty()) ? fromJson(json) : new SideKeyConfig();
        Map<String, ?> all = prefs.getAll();
        if (all != null) {
            if (all.containsKey("enabled")) cfg.enabled = prefs.getBoolean("enabled", cfg.enabled);
            if (all.containsKey("remap")) cfg.remap = prefs.getBoolean("remap", cfg.remap);
            if (all.containsKey("feedback")) cfg.feedback = prefs.getBoolean("feedback", cfg.feedback);
            if (all.containsKey("haptics")) cfg.haptics = prefs.getBoolean("haptics", cfg.haptics);
            if (all.containsKey("battery_activity")) {
                cfg.batteryActivity = prefs.getBoolean("battery_activity", cfg.batteryActivity);
            }
            cfg.miniPlayer = prefs.getBoolean("mini_player", cfg.miniPlayer);
            cfg.batteryPill = prefs.getBoolean("battery_pill", cfg.batteryPill);
            cfg.launcherReturn = prefs.getBoolean("launcher_return", cfg.launcherReturn);
            cfg.edgeSize = bounded(prefs.getFloat("edge_size", cfg.edgeSize), 0.65f, 1.5f, cfg.edgeSize);
            cfg.edgeIntensity = bounded(prefs.getFloat("edge_intensity", cfg.edgeIntensity), 0.35f, 1f, cfg.edgeIntensity);
            cfg.preview = parseTime(all.get("preview"), cfg.preview);
            cfg.previewKind = Math.max(0, Math.min(3, prefs.getInt("preview_kind", cfg.previewKind)));
            cfg.previewAction = prefs.getString("preview_action", cfg.previewAction);
            readPositions(cfg, prefs.getString("positions", null));
            if (all.containsKey("elasticity")) {
                cfg.elasticity = elasticity(prefs.getFloat("elasticity", cfg.elasticity));
            }
            if (all.containsKey("key_code")) cfg.keyCode = Math.max(-1, prefs.getInt("key_code", cfg.keyCode));
            if (all.containsKey("scan_code")) cfg.scanCode = Math.max(0, prefs.getInt("scan_code", cfg.scanCode));
            if (all.containsKey("learn_until")) {
                Object rawLearn = all.get("learn_until");
                if (rawLearn instanceof Number) {
                    cfg.learnUntil = ((Number) rawLearn).longValue();
                } else if (rawLearn instanceof String) {
                    try {
                        cfg.learnUntil = Long.parseLong(((String) rawLearn).trim());
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            if (all.containsKey("learn_boot")) cfg.learnBoot = prefs.getInt("learn_boot", cfg.learnBoot);
            for (int i = 0; i < ACTION_KEYS.length; i++) {
                if (all.containsKey(ACTION_KEYS[i])) {
                    String a = prefs.getString(ACTION_KEYS[i], cfg.actions[i]);
                    if (validAction(a) && (i < TRIPLE_SLOT || !"stock".equals(a))) {
                        cfg.actions[i] = a;
                    }
                }
                if (all.containsKey(APP_KEYS[i])) {
                    String app = prefs.getString(APP_KEYS[i], cfg.apps[i]);
                    cfg.apps[i] = app == null ? "" : app;
                }
            }
        }
        SideKeyBinding binding = SideKeyBinding.parse(prefs.getString(SideKeyBinding.PREF_KEY, null));
        if (binding != null) {
            cfg.keyCode = binding.keyCode();
            cfg.scanCode = binding.scanCode();
            if (binding.fulfills(cfg.learnBoot, cfg.learnUntil)) {
                cfg.learnUntil = 0L;
            }
        }
        return cfg;
    }

    private static long parseTime(Object value, long fallback) {
        try {
            return value == null ? fallback : Long.parseLong(value.toString());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static float bounded(float value, float min, float max, float fallback) {
        return Float.isFinite(value) ? Math.max(min, Math.min(max, value)) : fallback;
    }

    private static void readPositions(SideKeyConfig config, String json) {
        if (json == null) return;
        try {
            readPositions(config, new JSONArray(json));
        } catch (Exception ignored) {}
    }

    private static void readPositions(SideKeyConfig config, JSONArray positions) {
        if (positions == null) return;
        for (int i = 0; i < config.y.length; i++) {
            JSONObject value = positions.optJSONObject(i);
            if (value == null) continue;
            config.right[i] = value.optBoolean("right", config.right[i]);
            config.y[i] = bounded((float) value.optDouble("y", config.y[i]), 0.04f, 0.96f, config.y[i]);
        }
    }

    public static SideKeyConfig fromJson(String json) {
        SideKeyConfig p = new SideKeyConfig();
        if (json == null || json.isBlank()) return p;
        try {
            JSONObject o = new JSONObject(json);
            p.enabled = o.optBoolean("enabled", p.enabled);
            p.feedback = o.optBoolean("feedback", p.feedback);
            p.batteryActivity = o.optBoolean("batteryActivity", p.batteryActivity);
            p.haptics = o.optBoolean("haptics", p.haptics);
            p.elasticity = elasticity((float) o.optDouble("elasticity", p.elasticity));
            p.remap = o.optBoolean("remap", p.remap);
            p.keyCode = Math.max(-1, o.optInt("keyCode", p.keyCode));
            p.scanCode = Math.max(0, o.optInt("scanCode", p.scanCode));
            p.learnUntil = o.optLong("learnUntil", p.learnUntil);
            p.learnBoot = o.optInt("learnBoot", p.learnBoot);
            p.preview = o.optLong("preview", p.preview);
            p.previewKind = Math.max(0, Math.min(3, o.optInt("previewKind", p.previewKind)));

            p.miniPlayer = o.optBoolean("miniPlayer", p.miniPlayer);
            p.batteryPill = o.optBoolean("batteryPill", p.batteryPill);
            p.launcherReturn = o.optBoolean("launcherReturn", p.launcherReturn);
            p.edgeSize = bounded((float) o.optDouble("edgeSize", p.edgeSize), 0.65f, 1.5f, p.edgeSize);
            p.edgeIntensity = bounded((float) o.optDouble("edgeIntensity", p.edgeIntensity), 0.35f, 1f, p.edgeIntensity);
            p.previewAction = o.optString("previewAction", p.previewAction);
            readPositions(p, o.optJSONArray("positions"));
            JSONArray bindings = o.optJSONArray("bindings");
            for (int i = 0; i < p.actions.length; i++) {
                JSONObject v = bindings == null ? null : bindings.optJSONObject(i);
                if (v != null) {
                    String a = v.optString("action", p.actions[i]);
                    if (validAction(a) && (i < TRIPLE_SLOT || !"stock".equals(a))) p.actions[i] = a;
                    p.apps[i] = v.optString("app", "");
                }
            }
        } catch (Throwable ignored) {
        }
        return p;
    }

    public String toJson() {
        try {
            JSONArray pos = new JSONArray();
            JSONArray bindings = new JSONArray();
            for (int i = 0; i < 4; i++) {
                pos.put(new JSONObject().put("right", right[i]).put("y", (double) y[i]));
            }
            for (int i = 0; i < actions.length; i++) {
                bindings.put(new JSONObject().put("action", actions[i]).put("app", apps[i]));
            }
            return new JSONObject()
                    .put("enabled", enabled)
                    .put("feedback", feedback)
                    .put("batteryActivity", batteryActivity)
                    .put("haptics", haptics)
                    .put("miniPlayer", miniPlayer)
                    .put("batteryPill", batteryPill)
                    .put("launcherReturn", launcherReturn)
                    .put("edgeSize", (double) edgeSize)
                    .put("edgeIntensity", (double) edgeIntensity)
                    .put("previewAction", previewAction)
                    .put("elasticity", (double) elasticity(elasticity))
                    .put("remap", remap)
                    .put("keyCode", keyCode)
                    .put("scanCode", scanCode)
                    .put("learnUntil", learnUntil)
                    .put("learnBoot", learnBoot)
                    .put("preview", preview)
                    .put("previewKind", previewKind)
                    .put("positions", pos)
                    .put("bindings", bindings)
                    .toString();
        } catch (Exception e) {
            return "{}";
        }
    }
}
