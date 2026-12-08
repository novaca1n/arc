package com.novacain.arc.bridge;

public final class BridgeRegistry {
    private static volatile BridgeBackend backend;

    private BridgeRegistry() {}

    public static void setBackend(BridgeBackend newBackend) {
        backend = newBackend;
    }

    public static synchronized boolean installIfAbsent(BridgeBackend candidate) {
        if (backend == null && candidate != null) {
            backend = candidate;
            return true;
        }
        return false;
    }

    public static BridgeBackend getBackend() {
        return backend;
    }

    static BridgeBackend requireBackend() {
        BridgeBackend current = backend;
        if (current == null) {
            throw new IllegalStateException("Arc Xposed bridge backend is not initialized");
        }
        return current;
    }
}
