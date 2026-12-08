package dev.novacain.arc.volumecapsule.logic;

/**
 * Physical-time damped harmonic spring with velocity preservation and 4 ms substepping.
 */
public final class CapsuleSpring {
    public float x;
    public float v;
    public float t;

    private float k;
    private float c;
    private final float eps;

    public CapsuleSpring(float responseSec, float dampingRatio, float eps) {
        this.eps = eps;
        set(responseSec, dampingRatio);
    }

    public void set(float responseSec, float dampingRatio) {
        float w = (float) (2.0 * Math.PI / responseSec);
        this.k = w * w;
        this.c = 2f * dampingRatio * w;
    }

    public void snap(float value) {
        this.x = value;
        this.t = value;
        this.v = 0f;
    }

    /** Advances by [dt] seconds; returns false once settled. */
    public boolean step(float dt) {
        if (x == t && v == 0f) return false;
        int n = Math.max(1, (int) Math.ceil(dt / 0.004f));
        float h = dt / n;
        for (int i = 0; i < n; i++) {
            v += (-k * (x - t) - c * v) * h;
            x += v * h;
        }
        if (Math.abs(x - t) < eps && Math.abs(v) < eps * 10f) {
            x = t;
            v = 0f;
            return false;
        }
        return true;
    }
}
