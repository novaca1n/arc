package dev.novacain.arc.motion.logic;

/**
 * Nanosecond vsync frame deduplicator.
 * Launcher invokes {@code onUpdate} up to 3 times per frame (after X, Y, and scale springs step);
 * redundant callbacks for the same vsync timestamp are skipped cleanly.
 */
public final class FrameDeduplicator {
    private long sentFrameNanos = -1L;
    private float sentProgress = -1f;
    private int dedupedInFrame;

    public boolean shouldSkip(long frameNanos, float progress, boolean videoMode) {
        if (frameNanos == sentFrameNanos && (progress == sentProgress || (videoMode && progress < 1f))) {
            dedupedInFrame++;
            return true;
        }
        return false;
    }

    public void markSent(long frameNanos, float progress) {
        if (frameNanos != sentFrameNanos) {
            dedupedInFrame = 0;
        }
        sentFrameNanos = frameNanos;
        sentProgress = progress;
    }

    public int dedupedInFrame() {
        return dedupedInFrame;
    }

    public void reset() {
        sentFrameNanos = -1L;
        sentProgress = -1f;
        dedupedInFrame = 0;
    }
}
