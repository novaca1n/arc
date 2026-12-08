package dev.novacain.arc.iconresize.logic;

/**
 * M3 spring with velocity preservation (pure JVM, zero Android dependencies).
 */
public final class FrameSpring {
    public float value;
    public float velocity;
    public float target;
    private final boolean relativeTolerance;

    public FrameSpring() {
        this(false);
    }

    private FrameSpring(boolean relativeTolerance) {
        this.relativeTolerance = relativeTolerance;
    }

    public static FrameSpring relative() {
        return new FrameSpring(true);
    }

    public void snap(float value) {
        this.value = value;
        this.target = value;
        this.velocity = 0f;
    }

    public boolean step(float dt, float stiffness, float dampingRatio) {
        float damping = 2f * dampingRatio * (float) Math.sqrt(stiffness);
        velocity += (-stiffness * (value - target) - damping * velocity) * dt;
        value += velocity * dt;
        float scale = relativeTolerance ? Math.max(1f, Math.abs(target)) : 1f;
        if (Math.abs(value - target) < 0.001f * scale && Math.abs(velocity) < 0.01f) {
            value = target;
            velocity = 0f;
            return false;
        }
        return true;
    }
}
