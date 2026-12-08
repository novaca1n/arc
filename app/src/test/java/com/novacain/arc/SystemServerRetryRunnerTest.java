package com.novacain.arc;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SystemServerRetryRunnerTest {
    @Test
    public void coldStartScheduleMatchesSpec() {
        assertArrayEquals(
                new long[]{0L, 3_000L, 8_000L, 15_000L, 30_000L, 60_000L},
                SystemServerRetryRunner.COLD_START_DELAYS_MS
        );
    }

    @Test
    public void immediateSuccessSkipsAllSleeps() {
        List<Long> sleeps = new ArrayList<>();
        AtomicInteger attempts = new AtomicInteger();

        boolean result = SystemServerRetryRunner.run(
                SystemServerRetryRunner.COLD_START_DELAYS_MS,
                () -> true,
                () -> {
                    attempts.incrementAndGet();
                    return true;
                },
                sleeps::add,
                () -> {}
        );

        assertTrue(result);
        assertEquals(1, attempts.get());
        assertTrue(sleeps.isEmpty());
    }

    @Test
    public void succeedsOnFourthAttemptAndExitsImmediately() {
        List<Long> sleeps = new ArrayList<>();
        AtomicInteger attempts = new AtomicInteger();

        boolean result = SystemServerRetryRunner.run(
                SystemServerRetryRunner.COLD_START_DELAYS_MS,
                () -> true,
                () -> attempts.incrementAndGet() == 4,
                sleeps::add,
                () -> {}
        );

        assertTrue(result);
        assertEquals(4, attempts.get());
        assertEquals(List.of(3_000L, 8_000L, 15_000L), sleeps);
    }

    @Test
    public void killSwitchBeforeStartPreventsSleepsAndAttempts() {
        List<Long> sleeps = new ArrayList<>();
        AtomicInteger attempts = new AtomicInteger();
        AtomicBoolean killed = new AtomicBoolean(false);

        boolean result = SystemServerRetryRunner.run(
                SystemServerRetryRunner.COLD_START_DELAYS_MS,
                () -> false,
                () -> {
                    attempts.incrementAndGet();
                    return true;
                },
                sleeps::add,
                () -> killed.set(true)
        );

        assertFalse(result);
        assertTrue(killed.get());
        assertEquals(0, attempts.get());
        assertTrue(sleeps.isEmpty());
    }

    @Test
    public void killSwitchDuringSleepAbortsBeforeNextAttempt() {
        List<Long> sleeps = new ArrayList<>();
        AtomicInteger attempts = new AtomicInteger();
        AtomicBoolean allowed = new AtomicBoolean(true);
        AtomicBoolean killed = new AtomicBoolean(false);

        boolean result = SystemServerRetryRunner.run(
                SystemServerRetryRunner.COLD_START_DELAYS_MS,
                allowed::get,
                () -> {
                    attempts.incrementAndGet();
                    return false;
                },
                delay -> {
                    sleeps.add(delay);
                    allowed.set(false);
                },
                () -> killed.set(true)
        );

        assertFalse(result);
        assertTrue(killed.get());
        assertEquals(1, attempts.get());
        assertEquals(List.of(3_000L), sleeps);
    }

    @Test
    public void exhaustedScheduleTriesEveryDelayAndReturnsFalse() {
        List<Long> sleeps = new ArrayList<>();
        AtomicInteger attempts = new AtomicInteger();

        boolean result = SystemServerRetryRunner.run(
                SystemServerRetryRunner.COLD_START_DELAYS_MS,
                () -> true,
                () -> {
                    attempts.incrementAndGet();
                    return false;
                },
                sleeps::add,
                () -> {}
        );

        assertFalse(result);
        assertEquals(6, attempts.get());
        assertEquals(List.of(3_000L, 8_000L, 15_000L, 30_000L, 60_000L), sleeps);
    }

    @Test
    public void interruptedSleepStopsCleanlyAndRestoresInterruptFlag() {
        AtomicInteger attempts = new AtomicInteger();
        try {
            boolean result = SystemServerRetryRunner.run(
                    SystemServerRetryRunner.COLD_START_DELAYS_MS,
                    () -> true,
                    () -> {
                        attempts.incrementAndGet();
                        return false;
                    },
                    delay -> {
                        throw new InterruptedException("stop");
                    },
                    () -> {}
            );
            assertFalse(result);
            assertEquals(1, attempts.get());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }
}
