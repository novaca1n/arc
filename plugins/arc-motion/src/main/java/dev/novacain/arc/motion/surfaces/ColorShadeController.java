package dev.novacain.arc.motion.surfaces;

import android.app.KeyguardManager;
import android.content.Context;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;
import android.view.ViewGroup;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

import dev.novacain.arc.motion.prefs.MotionConfig;

/**
 * SystemUI notification shade spring and staggered QS-tile / notification-row reveal.
 */
public final class ColorShadeController {
    private volatile MotionConfig config;
    private WeakReference<View> panelRef = new WeakReference<>(null);
    private WeakReference<View> widgetContainerRef = new WeakReference<>(null);

    private long lockCheckAtMs;
    private boolean keyguardLocked;
    private volatile boolean transitionUnlocked;

    private float cur = Float.NaN;
    private float vel;
    private float target;
    private float lastTarget;
    private long lastT;
    private boolean running;
    private boolean shown;
    private boolean active;
    private boolean hidden;
    private float damping = 1f;
    private long lastFrame;
    private long appearStart;
    private final List<View> kids = new ArrayList<>();
    private final HashMap<Class<?>, Boolean> kidCache = new HashMap<>();

    public ColorShadeController(MotionConfig initialConfig) {
        this.config = initialConfig != null ? initialConfig : new MotionConfig();
    }

    public void updateConfig(MotionConfig updated) {
        if (updated != null) {
            this.config = updated;
        }
    }

    public void setPanel(View panel) {
        this.panelRef = new WeakReference<>(panel);
    }

    public void onWidgetContainerAttached(View container) {
        this.widgetContainerRef = new WeakReference<>(container);
    }

    public void onKeyguardTransition(String to, String state) {
        if ("GONE".equals(to) && ("FINISHED".equals(state) || "RUNNING".equals(state))) {
            transitionUnlocked = true;
            keyguardLocked = false;
            lockCheckAtMs = SystemClock.uptimeMillis();
        } else if ("LOCKSCREEN".equals(to) && "FINISHED".equals(state)) {
            transitionUnlocked = false;
        }
    }

    public void onPanelExpansionChanged(float fraction) {
        View panel = panelRef.get();
        if (panel == null) return;
        boolean unlocked = !isLocked(panel.getContext());
        update(panel, fraction, unlocked && MotionConfig.COLOROS.equals(config.shade));
    }

    private boolean isLocked(Context c) {
        if (transitionUnlocked) return false;
        long now = SystemClock.uptimeMillis();
        if (now - lockCheckAtMs > 300L) {
            KeyguardManager km = c.getSystemService(KeyguardManager.class);
            keyguardLocked = km != null && km.isKeyguardLocked();
            lockCheckAtMs = now;
        }
        return keyguardLocked;
    }

    private void update(View panel, float fraction, boolean on) {
        if (!on) {
            if (active) {
                active = false;
                panel.setTranslationY(0f);
                restore();
            }
            return;
        }
        active = true;
        float f = Math.max(0f, Math.min(1f, fraction));
        float thr = 64f * panel.getResources().getDisplayMetrics().density;
        long now = SystemClock.uptimeMillis();
        float t = -thr * (1f - f);
        if (Float.isNaN(cur)) {
            cur = t;
            vel = 0f;
        }
        if (lastT != 0L && now > lastT) {
            float v = Math.abs(t - lastTarget) / ((now - lastT) / 1000f);
            damping = 1f - 0.4f * Math.min(1f, v / 10000f * 8f);
        }
        lastTarget = t;
        lastT = now;
        target = t;
        if (!running) {
            running = true;
            Choreographer.getInstance().postFrameCallback(n -> step(panel, n));
        }
        if (f <= 0.05f) {
            if (shown) {
                shown = false;
                restore();
            }
        } else if (!shown && f < 0.86f) {
            hideKids(panel);
        } else if (!shown && f >= 0.86f) {
            shown = true;
            appearStart = now;
            if (kids.isEmpty()) collect(panel);
            Choreographer.getInstance().postFrameCallback(n -> appear());
        }
    }

    private void step(View panel, long nanos) {
        float dt = lastFrame == 0L ? 1f / 120f : Math.min(0.05f, (nanos - lastFrame) / 1e9f);
        lastFrame = nanos;
        double w = 2 * Math.PI / 0.35;
        float a = (float) (-w * w * (cur - target) - 2 * damping * w * vel);
        vel += a * dt;
        cur += vel * dt;
        panel.setTranslationY(cur);
        if (Math.abs(cur - target) < 0.5f && Math.abs(vel) < 5f) {
            cur = target;
            panel.setTranslationY(cur);
            vel = 0f;
            running = false;
            lastFrame = 0L;
            return;
        }
        Choreographer.getInstance().postFrameCallback(n -> step(panel, n));
    }

    private void hideKids(View panel) {
        if (hidden) return;
        hidden = true;
        kids.clear();
        collect(panel);
        for (View k : kids) {
            k.setScaleX(0.8f);
            k.setScaleY(0.8f);
            k.setTransitionAlpha(0f);
        }
    }

    private void collect(View root) {
        kids.clear();
        walk(root, 0);
        int n = kids.size();
        long[] key = new long[n];
        int[] loc = new int[2];
        for (int i = 0; i < n; i++) {
            kids.get(i).getLocationOnScreen(loc);
            key[i] = ((long) (loc[1] + 100000) << 32) | ((loc[0] + 100000) << 12) | i;
        }
        Arrays.sort(key);
        View[] sorted = new View[n];
        for (int i = 0; i < n; i++) sorted[i] = kids.get((int) (key[i] & 0xFFF));
        kids.clear();
        Collections.addAll(kids, sorted);
    }

    private void walk(View v, int depth) {
        if (depth > 14 || v.getVisibility() != View.VISIBLE) return;
        Boolean kid = kidCache.get(v.getClass());
        if (kid == null) {
            String n = v.getClass().getSimpleName();
            kid = n.endsWith("TileView") || n.endsWith("TileViewImpl") || "ExpandableNotificationRow".equals(n);
            kidCache.put(v.getClass(), kid);
        }
        if (kid) {
            kids.add(v);
            return;
        }
        if (v instanceof ViewGroup g) {
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), depth + 1);
        }
    }

    private void appear() {
        if (!shown) return;
        double sec = (SystemClock.uptimeMillis() - appearStart) / 1000.0;
        boolean done = true;
        for (int i = 0; i < kids.size(); i++) {
            double w = 2 * Math.PI / (0.3 + 0.02 * i);
            double p = 1 - (1 + w * sec) * Math.exp(-w * sec);
            if (p < 0.999) done = false;
            else p = 1;
            View k = kids.get(i);
            float s = (float) (0.8 + 0.2 * p);
            k.setScaleX(s);
            k.setScaleY(s);
            k.setTransitionAlpha((float) p);
        }
        if (!done) Choreographer.getInstance().postFrameCallback(n -> appear());
        else hidden = false;
    }

    private void restore() {
        for (View k : kids) {
            k.setScaleX(1f);
            k.setScaleY(1f);
            k.setTransitionAlpha(1f);
        }
        kids.clear();
        hidden = false;
    }
}
