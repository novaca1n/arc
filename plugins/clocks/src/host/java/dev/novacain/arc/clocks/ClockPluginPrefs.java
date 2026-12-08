package dev.novacain.arc.clocks;

import android.os.Handler;
import android.os.Looper;

import com.novacain.arc.faces.ClockFace;
import com.novacain.arc.faces.ClockPrefs;
import com.novacain.arc.sdk.PluginPrefs;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Clock preferences backed by Arc's unified [PluginPrefs] with hot-reload support.
 */
final class ClockPluginPrefs {
    private volatile PluginPrefs pluginPrefs;
    private final Map<String, ClockPrefs> cache = new ConcurrentHashMap<>();
    private final Map<String, List<WeakReference<ClockFace>>> views = new ConcurrentHashMap<>();
    private volatile Runnable sliceRefresher;

    private final Function<String, ClockPrefs> defaults;

    ClockPluginPrefs(PluginPrefs pluginPrefs, Function<String, ClockPrefs> defaults) {
        this.pluginPrefs = pluginPrefs;
        this.defaults = defaults;
    }

    void setSliceRefresher(Runnable sliceRefresher) {
        this.sliceRefresher = sliceRefresher;
    }

    ClockPrefs prefs(String clockId) {
        ClockPrefs cached = cache.get(clockId);
        if (cached != null) return cached;
        ClockPrefs resolved = resolve(clockId, pluginPrefs);
        cache.put(clockId, resolved);
        return resolved;
    }

    void attach(String clockId, ClockFace face) {
        List<WeakReference<ClockFace>> list = views.computeIfAbsent(clockId, k -> new ArrayList<>());
        synchronized (list) {
            list.add(new WeakReference<>(face));
        }
        face.setPrefs(prefs(clockId).copy());
    }

    void onPrefsChanged(String key, PluginPrefs updated) {
        if (updated != null) {
            this.pluginPrefs = updated;
        }
        Set<String> ids = new HashSet<>(cache.keySet());
        ids.addAll(views.keySet());
        for (String id : ids) {
            ClockPrefs old = cache.get(id);
            ClockPrefs next = resolve(id, this.pluginPrefs);
            cache.put(id, next);
            boolean hideDateChanged = old == null || old.hideSystemDate != next.hideSystemDate;
            dispatchToViews(id, next, hideDateChanged);
        }
    }

    private ClockPrefs resolve(String clockId, PluginPrefs prefs) {
        ClockPrefs p = defaults.apply(clockId);
        if (prefs == null) return p;

        p.colorMode = readInt(prefs, "colorMode", p.colorMode);
        p.customColor = readInt(prefs, "customColor", p.customColor);
        p.size = clamp(prefs.getFloat("size", p.size), 0.5f, 2.5f);
        p.offsetX = prefs.getFloat("offsetX", p.offsetX);
        p.offsetY = prefs.getFloat("offsetY", p.offsetY);
        p.align = readInt(prefs, "align", p.align);
        p.seconds = prefs.getBoolean("seconds", p.seconds);
        p.hourFormat = readInt(prefs, "hourFormat", p.hourFormat);
        p.leadingZero = prefs.getBoolean("leadingZero", p.leadingZero);
        p.aodBrightness = clamp(prefs.getFloat("aodBrightness", p.aodBrightness), 0.2f, 1.0f);
        p.hideSystemDate = prefs.getBoolean("hideSystemDate", p.hideSystemDate);
        p.aniAnimated = prefs.getBoolean("aniAnimated", p.aniAnimated);
        p.aniTint = prefs.getBoolean("aniTint", p.aniTint);
        p.aniSpacing = clampInt(readInt(prefs, "aniSpacing", p.aniSpacing), 0, 3);
        p.aniSize = clampInt(readInt(prefs, "aniSize", p.aniSize), 0, 2);

        String perClockJson = prefs.getString("clock." + clockId, null);
        if (perClockJson != null && !perClockJson.isEmpty()) {
            p = ClockPrefs.fromJson(perClockJson, p);
        }
        return p;
    }

    private void dispatchToViews(String id, ClockPrefs next, boolean hideDateChanged) {
        Runnable applyTask = () -> {
            if (hideDateChanged && sliceRefresher != null) {
                sliceRefresher.run();
            }
            List<WeakReference<ClockFace>> list = views.get(id);
            if (list == null) return;
            synchronized (list) {
                for (Iterator<WeakReference<ClockFace>> it = list.iterator(); it.hasNext(); ) {
                    ClockFace face = it.next().get();
                    if (face == null) {
                        it.remove();
                    } else {
                        face.setPrefs(next.copy());
                    }
                }
            }
        };

        Looper mainLooper = null;
        try {
            mainLooper = Looper.getMainLooper();
        } catch (Throwable ignored) {
        }
        if (mainLooper != null && mainLooper != Looper.myLooper()) {
            new Handler(mainLooper).post(applyTask);
        } else {
            applyTask.run();
        }
    }

    private static int readInt(PluginPrefs prefs, String key, int fallback) {
        String asStr = prefs.getString(key, null);
        if (asStr != null) {
            try {
                return Integer.parseInt(asStr.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return prefs.getInt(key, fallback);
    }

    private static float clamp(float value, float lo, float hi) {
        return Float.isNaN(value) ? lo : Math.max(lo, Math.min(hi, value));
    }

    private static int clampInt(int value, int lo, int hi) {
        return Math.max(lo, Math.min(hi, value));
    }
}
