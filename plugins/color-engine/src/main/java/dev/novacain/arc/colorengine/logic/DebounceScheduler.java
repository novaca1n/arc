package dev.novacain.arc.colorengine.logic;

import android.os.Handler;
import android.os.HandlerThread;

/**
 * Coalesces rapid `createOverlays` / preference bursts into a single execution after `delayMs` (150ms).
 */
public final class DebounceScheduler {
    public interface Backend {
        void cancelAll();
        void postDelayed(Runnable task, long delayMs);
    }

    private final Backend backend;
    private final long delayMs;
    private final Runnable task;

    public DebounceScheduler(Backend backend, long delayMs, Runnable task) {
        this.backend = backend;
        this.delayMs = delayMs;
        this.task = task;
    }

    public synchronized void schedule() {
        backend.cancelAll();
        backend.postDelayed(task, delayMs);
    }

    public synchronized void cancel() {
        backend.cancelAll();
    }

    public static Backend newHandlerThreadBackend(String threadName) {
        HandlerThread thread = new HandlerThread(threadName);
        thread.start();
        Handler handler = new Handler(thread.getLooper());
        return new Backend() {
            @Override
            public void cancelAll() {
                handler.removeCallbacksAndMessages(null);
            }

            @Override
            public void postDelayed(Runnable r, long delay) {
                handler.postDelayed(r, delay);
            }
        };
    }
}
