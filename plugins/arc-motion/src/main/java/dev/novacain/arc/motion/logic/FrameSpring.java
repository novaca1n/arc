package dev.novacain.arc.motion.logic;

/**
 * Velocity-preserving M3 spring: single frame step with zero Android dependencies.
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
        this.value = target = value;
        velocity = 0f;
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
