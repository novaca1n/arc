package dev.novacain.arc.sidekey.overlay;

import java.util.function.Consumer;

/** Serializes torch requests and callbacks on the overlay's main handler. */
final class SideKeyTorch {
    enum Mode { UNAVAILABLE, OFF, ON }

    interface Backend {
        Control observe(Consumer<Mode> onModeChanged) throws Exception;
    }

    interface Control {
        void setEnabled(boolean enabled) throws Exception;
    }

    private record Request(Consumer<Mode> onResult) {}

    private final Backend backend;
    private final Consumer<Runnable> scheduleTimeout;
    private Control control;
    private Mode mode;
    private Request pending;

    SideKeyTorch(Backend backend, Consumer<Runnable> scheduleTimeout) {
        this.backend = backend;
        this.scheduleTimeout = scheduleTimeout;
    }

    void toggle(Consumer<Mode> onResult) {
        if (pending != null) return;
        Request request = new Request(onResult);
        pending = request;
        if (control == null) {
            mode = null;
            try {
                control = backend.observe(this::onModeChanged);
            } catch (Exception ignored) {
                finish(Mode.UNAVAILABLE);
                return;
            }
        }
        if (control == null) {
            finish(Mode.UNAVAILABLE);
        } else if (mode != null) {
            applyToggle();
        } else {
            scheduleTimeout.accept(() -> {
                if (pending == request) finish(Mode.UNAVAILABLE);
            });
        }
    }

    void cancelPending() {
        pending = null;
    }

    private void onModeChanged(Mode next) {
        mode = next;
        if (control != null && pending != null) applyToggle();
    }

    private void applyToggle() {
        if (mode == Mode.UNAVAILABLE) {
            finish(Mode.UNAVAILABLE);
            return;
        }
        Mode next = mode == Mode.ON ? Mode.OFF : Mode.ON;
        try {
            control.setEnabled(next == Mode.ON);
            mode = next;
        } catch (Exception ignored) {
            finish(Mode.UNAVAILABLE);
            return;
        }
        finish(next);
    }

    private void finish(Mode result) {
        Request request = pending;
        pending = null;
        if (request != null) request.onResult().accept(result);
    }
}
