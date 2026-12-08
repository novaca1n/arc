package dev.novacain.arc.deskmode.logic;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class DeskTriggerTest {
    private static final class FakeScheduler implements DeskTriggerController.Scheduler {
        Runnable pending;
        long lastDelayMs = -1;

        @Override
        public void cancel(Runnable task) {
            if (pending == task) pending = null;
        }

        @Override
        public void postDelayed(Runnable task, long delayMs) {
            pending = task;
            lastDelayMs = delayMs;
        }

        void fire() {
            Runnable r = pending;
            pending = null;
            if (r != null) r.run();
        }
    }

    @Test
    public void classifiesPosturesWithDeadzone() {
        assertEquals(DeskTrigger.Posture.PORTRAIT, DeskTrigger.posture(0));
        assertEquals(DeskTrigger.Posture.PORTRAIT, DeskTrigger.posture(180));
        assertEquals(DeskTrigger.Posture.LANDSCAPE, DeskTrigger.posture(90));
        assertEquals(DeskTrigger.Posture.LANDSCAPE, DeskTrigger.posture(270));
        assertEquals(DeskTrigger.Posture.UNKNOWN, DeskTrigger.posture(45));
        assertEquals(DeskTrigger.Posture.UNKNOWN, DeskTrigger.posture(-1));
    }

    @Test
    public void controllerDebounces750MsCancelsOnDropAndHotReloadsToggle() {
        FakeScheduler scheduler = new FakeScheduler();
        AtomicInteger launches = new AtomicInteger();
        DeskTriggerController ctl = new DeskTriggerController(scheduler, launches::incrementAndGet, true, 750L);

        // Plugged, interactive, unlocked, landscape -> schedules 750ms launch
        ctl.updateEnvironment(true, true, true, DeskTrigger.Posture.LANDSCAPE);
        assertEquals(750L, scheduler.lastDelayMs);
        assertEquals(0, launches.get());

        // Screen turns off before 750ms -> cancelled
        ctl.updateEnvironment(true, false, true, DeskTrigger.Posture.LANDSCAPE);
        scheduler.fire();
        assertEquals(0, launches.get());

        // Screen back on & unlocked -> fires after 750ms, only once per session
        ctl.updateEnvironment(true, true, true, DeskTrigger.Posture.LANDSCAPE);
        scheduler.fire();
        assertEquals(1, launches.get());
        ctl.setPosture(DeskTrigger.Posture.UNKNOWN);
        ctl.setPosture(DeskTrigger.Posture.LANDSCAPE);
        scheduler.fire();
        assertEquals(1, launches.get());

        // Unplugging resets session; hot-reload disable blocks relaunch
        ctl.updateEnvironment(false, true, true, DeskTrigger.Posture.LANDSCAPE);
        ctl.setConfig(false, 750L);
        ctl.updateEnvironment(true, true, true, DeskTrigger.Posture.LANDSCAPE);
        assertFalse(ctl.isReady());
        scheduler.fire();
        assertEquals(1, launches.get());
    }
}
