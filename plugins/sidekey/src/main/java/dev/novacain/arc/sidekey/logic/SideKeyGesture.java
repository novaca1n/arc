package dev.novacain.arc.sidekey.logic;

/**
 * Pure-JVM gesture state machine for physical side key presses.
 * Repeated ACTION_DOWN events do not reset hold timers or emit duplicate actions.
 */
public final class SideKeyGesture {
    private static final long COMBINATION_GAP_MS = 400;

    public enum Gesture {
        SINGLE, DOUBLE, HOLD, TRIPLE, TAP_HOLD
    }

    public interface Listener {
        void perform(Gesture gesture);
    }

    private final long doubleMs;
    private final long holdMs;
    private final Listener listener;
    private boolean down;
    private boolean held;
    private boolean tripleEnabled;
    private boolean tapHoldEnabled;
    private int taps;
    private long pressedAt;
    private long nextTapAt;

    public SideKeyGesture(long doubleMs, long holdMs, Listener listener) {
        this.doubleMs = doubleMs;
        this.holdMs = holdMs;
        this.listener = listener;
    }

    public void combinations(boolean triple, boolean tapHold) {
        tripleEnabled = triple;
        tapHoldEnabled = tapHold;
    }

    public void down(long now) {
        advance(now);
        if (down) return;
        down = true;
        held = false;
        pressedAt = now;
    }

    public void up(long now, boolean cancelled) {
        if (cancelled) {
            cancel();
            return;
        }
        advance(now);
        if (!down) return;
        down = false;
        if (held) {
            held = false;
            return;
        }
        taps++;
        if (taps == 3 || (taps == 2 && !tripleEnabled)) {
            finishTaps();
        } else {
            long gap = (tripleEnabled || tapHoldEnabled)
                    ? Math.max(doubleMs, COMBINATION_GAP_MS)
                    : doubleMs;
            nextTapAt = now + gap;
        }
    }

    public void advance(long now) {
        if (!down && taps > 0 && now >= nextTapAt) {
            finishTaps();
        }
        if (down && !held && now >= pressedAt + holdMs) {
            Gesture result = (taps == 1 && tapHoldEnabled) ? Gesture.TAP_HOLD : Gesture.HOLD;
            held = true;
            taps = 0;
            listener.perform(result);
        }
    }

    private void finishTaps() {
        Gesture result = switch (taps) {
            case 1 -> Gesture.SINGLE;
            case 2 -> Gesture.DOUBLE;
            default -> Gesture.TRIPLE;
        };
        taps = 0;
        listener.perform(result);
    }

    public long deadline() {
        if (down) return held ? -1L : pressedAt + holdMs;
        return taps > 0 ? nextTapAt : -1L;
    }

    public boolean idle() {
        return !down && taps == 0;
    }

    public void cancel() {
        down = false;
        held = false;
        taps = 0;
    }
}
