package dev.novacain.arc.colorengine.logic;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;

public class DebounceSchedulerTest {
    private static final class FakeBackend implements DebounceScheduler.Backend {
        Runnable pending;
        long lastDelayMs = -1;
        int cancelCount = 0;

        @Override
        public void cancelAll() {
            cancelCount++;
            pending = null;
        }

        @Override
        public void postDelayed(Runnable task, long delayMs) {
            pending = task;
            lastDelayMs = delayMs;
        }

        void flush() {
            Runnable r = pending;
            pending = null;
            if (r != null) r.run();
        }
    }

    @Test
    public void coalescesBurstsIntoSingle150MsExecution() {
        FakeBackend backend = new FakeBackend();
        AtomicInteger runs = new AtomicInteger();
        DebounceScheduler scheduler = new DebounceScheduler(backend, 150L, runs::incrementAndGet);

        scheduler.schedule();
        scheduler.schedule();
        scheduler.schedule();

        assertEquals(3, backend.cancelCount);
        assertEquals(150L, backend.lastDelayMs);
        assertEquals(0, runs.get());

        backend.flush();
        assertEquals(1, runs.get());

        scheduler.schedule();
        scheduler.cancel();
        backend.flush();
        assertEquals(1, runs.get());
    }
}
