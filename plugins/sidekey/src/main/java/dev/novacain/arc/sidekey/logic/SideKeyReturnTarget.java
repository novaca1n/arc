package dev.novacain.arc.sidekey.logic;

import dev.novacain.arc.sidekey.prefs.SideKeyConfig;

/**
 * Pure-JVM return target matching and edge-docked bounds calculation for Launcher transitions.
 */
public final class SideKeyReturnTarget {
    public static final long MAX_AGE = 12 * 60 * 60 * 1000L;
    public final String packageName;
    public final int kind;
    public final int user;
    public final long received;

    public SideKeyReturnTarget(String packageName, int kind, int user, long received) {
        this.packageName = packageName;
        this.kind = kind;
        this.user = user;
        this.received = received;
    }

    public boolean matches(String topPackage, int taskUser, long now, SideKeyConfig prefs, int active) {
        return packageName != null
                && !packageName.isEmpty()
                && packageName.equals(topPackage)
                && user >= 0
                && taskUser == user
                && kind >= 0
                && kind < 4
                && received >= 0
                && now >= received
                && now - received <= MAX_AGE
                && active == 1
                && prefs != null
                && prefs.enabled
                && prefs.remap
                && prefs.launcherReturn
                && prefs.miniPlayer
                && (kind != SideKeyConfig.ESSENTIAL || hasPlayerBinding(prefs));
    }

    public static boolean hasPlayerBinding(SideKeyConfig prefs) {
        if (prefs == null) return false;
        for (String action : prefs.actions) {
            if ("player".equals(action)) return true;
        }
        return false;
    }

    public static float[] bounds(ButtonMorph.Anchor anchor, float density) {
        float size = 24f * density;
        float half = size / 2f;
        float x = anchor.x + (anchor.edge == 0 ? half : anchor.edge == 2 ? -half : 0f);
        float y = anchor.y + (anchor.edge == 1 ? half : anchor.edge == 3 ? -half : 0f);
        return new float[]{x - half, y - half, x + half, y + half};
    }
}
