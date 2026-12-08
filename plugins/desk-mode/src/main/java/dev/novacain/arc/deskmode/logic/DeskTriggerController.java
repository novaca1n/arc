package dev.novacain.arc.deskmode.logic;

/**
 * Debounced state machine coordinating charging, orientation, screen/lock state, and hot-reload enablement.
 */
public final class DeskTriggerController {
    public interface Scheduler {
        void cancel(Runnable task);
        void postDelayed(Runnable task, long delayMs);
    }

    private final Scheduler scheduler;
    private final Runnable onLaunch;
    private final DeskTrigger trigger = new DeskTrigger();
    private final Runnable launchTask = this::fireIfReady;

    private boolean enabled;
    private long debounceMs;
    private boolean plugged;
    private boolean interactive;
    private boolean unlocked;
    private DeskTrigger.Posture posture = DeskTrigger.Posture.UNKNOWN;

    public DeskTriggerController(Scheduler scheduler, Runnable onLaunch, boolean enabled, long debounceMs) {
        this.scheduler = scheduler;
        this.onLaunch = onLaunch;
        this.enabled = enabled;
        this.debounceMs = debounceMs;
    }

    public synchronized void setConfig(boolean enabled, long debounceMs) {
        this.enabled = enabled;
        this.debounceMs = debounceMs;
        if (!enabled) {
            trigger.reset();
        }
        evaluate();
    }

    public synchronized void updateEnvironment(
            boolean plugged,
            boolean interactive,
            boolean unlocked,
            DeskTrigger.Posture posture
    ) {
        this.plugged = plugged;
        this.interactive = interactive;
        this.unlocked = unlocked;
        this.posture = posture;
        evaluate();
    }

    public synchronized void setPosture(DeskTrigger.Posture posture) {
        if (this.posture == posture) return;
        this.posture = posture;
        evaluate();
    }

    public synchronized boolean isReady() {
        if (!enabled) return false;
        return trigger.ready(posture, plugged, interactive && unlocked);
    }

    private void evaluate() {
        scheduler.cancel(launchTask);
        if (isReady()) {
            scheduler.postDelayed(launchTask, debounceMs);
        }
    }

    private synchronized void fireIfReady() {
        if (!isReady()) return;
        trigger.launched();
        onLaunch.run();
    }
}
