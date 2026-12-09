package dev.novacain.arc.sidekey.overlay;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static dev.novacain.arc.sidekey.overlay.SideKeyTorch.Mode.*;
import static org.junit.Assert.*;

public class SideKeyTorchTest {
    private static class FakeBackend implements SideKeyTorch.Backend {
        Consumer<SideKeyTorch.Mode> listener;
        final List<Boolean> writes = new ArrayList<>();
        int registrations;
        boolean booting;

        @Override public SideKeyTorch.Control observe(Consumer<SideKeyTorch.Mode> onModeChanged) {
            registrations++;
            if (booting) throw new IllegalStateException("Camera service is starting");
            listener = onModeChanged;
            return writes::add;
        }
    }

    @Test public void startupDoesNotTouchCameraAndFirstPressWaitsForItsInitialState() {
        var backend = new FakeBackend();
        backend.booting = true;
        var timers = new ArrayList<Runnable>();
        var results = new ArrayList<SideKeyTorch.Mode>();
        var torch = new SideKeyTorch(backend, timers::add);
        assertEquals(0, backend.registrations);

        backend.booting = false;
        torch.toggle(results::add);
        assertTrue(results.isEmpty());
        assertTrue(backend.writes.isEmpty());
        backend.listener.accept(OFF);
        timers.get(0).run();

        assertEquals(List.of(ON), results);
        assertEquals(List.of(true), backend.writes);
        torch.toggle(results::add);
        assertEquals(List.of(ON, OFF), results);
        assertEquals(List.of(true, false), backend.writes);
        assertEquals(1, backend.registrations);
    }

    @Test public void failedRegistrationCanRetryAndLateCallbackCannotToggleAfterTimeout() {
        var backend = new FakeBackend();
        backend.booting = true;
        var timers = new ArrayList<Runnable>();
        var results = new ArrayList<SideKeyTorch.Mode>();
        var torch = new SideKeyTorch(backend, timers::add);
        torch.toggle(results::add);
        assertEquals(List.of(UNAVAILABLE), results);

        backend.booting = false;
        torch.toggle(results::add);
        timers.get(0).run();
        backend.listener.accept(ON);
        assertEquals(List.of(UNAVAILABLE, UNAVAILABLE), results);
        assertTrue(backend.writes.isEmpty());

        torch.toggle(results::add);
        assertEquals(List.of(UNAVAILABLE, UNAVAILABLE, OFF), results);
        assertEquals(List.of(false), backend.writes);
        assertEquals(2, backend.registrations);
    }
}
