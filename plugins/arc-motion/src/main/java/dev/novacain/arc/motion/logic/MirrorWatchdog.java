package dev.novacain.arc.motion.logic;

/**
 * Pure JVM watchdog state machine guaranteeing that an offscreen-moved source leash
 * in {@code ArcLiveMirror} is restored on cancel, error, or timeout.
 */
public final class MirrorWatchdog {
    public enum State { IDLE, SHOWING, PARKED, RESTORED, RELEASED }

    private State state = State.IDLE;
    private boolean sourceMoved;
    private float originalX;
    private float originalY;
    private long armedAtMs = -1L;
    private long lastFrameAtMs = -1L;
    private long timeoutMs = 1250L;

    public void arm(long nowMs, long timeoutMs) {
        this.armedAtMs = nowMs;
        this.lastFrameAtMs = nowMs;
        this.timeoutMs = Math.max(1L, timeoutMs);
    }

    public void onStage(float origX, float origY, long nowMs, long nextTimeoutMs) {
        if (state == State.RELEASED) return;
        this.originalX = origX;
        this.originalY = origY;
        this.sourceMoved = true;
        this.state = State.SHOWING;
        this.lastFrameAtMs = nowMs;
        if (nextTimeoutMs > 0L) {
            this.timeoutMs = nextTimeoutMs;
        }
    }

    public void onPark() {
        if (state == State.SHOWING) {
            state = State.PARKED;
        }
    }

    public boolean shouldForceRestore(long nowMs) {
        if (!sourceMoved || state == State.RESTORED || state == State.RELEASED) return false;
        long ref = lastFrameAtMs >= 0L ? lastFrameAtMs : armedAtMs;
        return ref >= 0L && (nowMs - ref) >= timeoutMs;
    }

    public boolean consumeRestoreNeeded() {
        if (!sourceMoved || state == State.RESTORED) return false;
        sourceMoved = false;
        if (state != State.RELEASED) {
            state = State.RESTORED;
        }
        return true;
    }

    public void markReleased() {
        state = State.RELEASED;
    }

    public State state() {
        return state;
    }

    public float originalX() {
        return originalX;
    }

    public float originalY() {
        return originalY;
    }

    public boolean isSourceMoved() {
        return sourceMoved;
    }

    public boolean isReleased() {
        return state == State.RELEASED;
    }
}
