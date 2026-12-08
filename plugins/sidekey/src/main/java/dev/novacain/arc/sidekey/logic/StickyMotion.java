package dev.novacain.arc.sidekey.logic;

import dev.novacain.arc.sidekey.prefs.SideKeyConfig;

/**
 * Pure-JVM spring with velocity preservation and rubber-band drag resistance.
 */
public final class StickyMotion {
    public float value;
    public float velocity;
    public float target;

    public void snap(float x) {
        value = x;
        target = x;
        velocity = 0f;
    }

    public static float rubber(float distance, float limit) {
        if (!Float.isFinite(distance) || !Float.isFinite(limit) || limit <= 0f) return 0f;
        return distance / (1f + Math.abs(distance) / limit);
    }

    public boolean step(float dt, float elasticity) {
        elasticity = SideKeyConfig.elasticity(elasticity);
        return integrate(dt, 245f - 110f * elasticity, 0.96f - 0.25f * elasticity);
    }

    public boolean stepPanel(float dt, float elasticity) {
        elasticity = SideKeyConfig.elasticity(elasticity);
        float damping = target == 0f ? 0.88f - 0.09f * elasticity : 0.76f - 0.18f * elasticity;
        return integrate(dt, 245f - 30f * elasticity, damping);
    }

    private boolean integrate(float dt, float k, float dampingRatio) {
        if (!Float.isFinite(dt) || dt <= 0f) return false;
        dt = Math.min(dt, 0.05f);
        float damping = 2f * dampingRatio * (float) Math.sqrt(k);
        int n = Math.max(1, (int) Math.ceil(dt / 0.006f));
        for (int i = 0; i < n; i++) {
            velocity += (-k * (value - target) - damping * velocity) * dt / n;
            value += velocity * dt / n;
        }
        if (Math.abs(value - target) < 0.001f && Math.abs(velocity) < 0.008f) {
            value = target;
            velocity = 0f;
            return false;
        }
        return true;
    }
}
