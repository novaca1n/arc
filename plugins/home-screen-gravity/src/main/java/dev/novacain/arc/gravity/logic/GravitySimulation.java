package dev.novacain.arc.gravity.logic;

/**
 * Pure JVM simulation helpers for Home Screen Gravity:
 * flat-screen downward tilt bias, sleep/wake monitor, shake detector, hit-testing, and damped return spring.
 */
public final class GravitySimulation {
    public static final float PPM = 480f;
    public static final float DT = 1f / 120f;
    public static final float MIN_FLAT_GRAVITY = 3.0f;
    public static final float SLEEP_VELOCITY_THRESHOLD = 0.03f;
    public static final int SLEEP_CALM_FRAMES = 45;
    public static final float WAKE_GRAVITY_DELTA = 0.35f;

    private GravitySimulation() {}

    /**
     * When the phone lies flat on a table, in-plane gravity approaches zero and icons would float;
     * adds a gentle downward bias along screen Y when {@code hypot(sgx, sgy) < 3.0}.
     */
    public static void applyEffectiveGravity(PhysicsWorld world, float sgx, float sgy, float gravityScale) {
        float gxp = sgx;
        float gyp = sgy;
        float gm = (float) Math.hypot(gxp, gyp);
        if (gm < MIN_FLAT_GRAVITY) {
            gyp += MIN_FLAT_GRAVITY - gm;
        }
        world.gx = gxp * gravityScale;
        world.gy = gyp * gravityScale;
    }

    public static boolean shouldWakeOnGravityChange(boolean sleeping, float oldGx, float oldGy, float newGx, float newGy) {
        return sleeping && (Math.abs(newGx - oldGx) > WAKE_GRAVITY_DELTA || Math.abs(newGy - oldGy) > WAKE_GRAVITY_DELTA);
    }

    public static float maxBodyMotion(PhysicsWorld world, int dynamicCount) {
        float maxV = 0f;
        int limit = Math.min(dynamicCount, world.count);
        for (int i = 0; i < limit; i++) {
            PhysicsWorld.Body b = world.bodies[i];
            float motion = Math.max(Math.abs(b.vx) + Math.abs(b.vy), Math.abs(b.w) * 0.2f);
            if (motion > maxV) maxV = motion;
        }
        return maxV;
    }

    public static int hitTest(PhysicsWorld world, int dynamicCount, float rawX, float rawY) {
        float px = rawX / PPM;
        float py = rawY / PPM;
        int limit = Math.min(dynamicCount, world.count);
        for (int i = limit - 1; i >= 0; i--) {
            PhysicsWorld.Body b = world.bodies[i];
            float c = (float) Math.cos(-b.rot);
            float s = (float) Math.sin(-b.rot);
            float dx = px - b.x;
            float dy = py - b.y;
            float lx = c * dx - s * dy;
            float ly = s * dx + c * dy;
            if (Math.abs(lx) <= b.hx + 0.02f && Math.abs(ly) <= b.hy + 0.02f) {
                return i;
            }
        }
        return -1;
    }

    public static float shortestAngleRadians(float rot) {
        return (float) Math.IEEEremainder(rot, 2.0 * Math.PI);
    }

    public static long springReturnDurationMs() {
        double frequency = 2.0 * Math.PI / 0.5;
        double damping = 0.8;
        return Math.round(1000.0 * Math.log(1.0 / (0.004 * Math.sqrt(1.0 - damping * damping))) / (damping * frequency));
    }

    public static float springReturnFactor(long elapsedMs, long durationMs) {
        if (elapsedMs <= 0L) return 1f;
        if (elapsedMs >= durationMs) return 0f;
        double frequency = 2.0 * Math.PI / 0.5;
        double damping = 0.8;
        double dampedFrequency = frequency * Math.sqrt(1.0 - damping * damping);
        double seconds = elapsedMs / 1000.0;
        return (float) (Math.exp(-damping * frequency * seconds)
                * (Math.cos(dampedFrequency * seconds)
                + damping * frequency / dampedFrequency * Math.sin(dampedFrequency * seconds)));
    }

    public static final class SleepMonitor {
        private int calmFrames;
        private boolean sleeping;

        public boolean update(float maxMotion, boolean grabbed) {
            calmFrames = (maxMotion < SLEEP_VELOCITY_THRESHOLD && !grabbed) ? calmFrames + 1 : 0;
            if (calmFrames > SLEEP_CALM_FRAMES) {
                sleeping = true;
            }
            return sleeping;
        }

        public void wake() {
            sleeping = false;
            calmFrames = 0;
        }

        public void reset() {
            wake();
        }

        public boolean isSleeping() {
            return sleeping;
        }
    }

    public static final class ShakeDetector {
        private static final float EARTH_GRAVITY = 9.80665f;
        private final long[] peaks = new long[4];
        private int peakCount;
        private long lastShakeMs;

        public void reset() {
            peakCount = 0;
            lastShakeMs = 0L;
        }

        public boolean onSample(float ax, float ay, float az, long uptimeMs, float threshold) {
            float netAccel = (float) Math.sqrt(ax * ax + ay * ay + az * az) - EARTH_GRAVITY;
            if (netAccel < threshold || uptimeMs - peaks[(peakCount + 3) % 4] < 110L) {
                return false;
            }
            peaks[peakCount % 4] = uptimeMs;
            peakCount++;
            if (peakCount >= 3 && uptimeMs - peaks[(peakCount - 3) % 4] < 900L && uptimeMs - lastShakeMs > 1200L) {
                lastShakeMs = uptimeMs;
                peakCount = 0;
                return true;
            }
            return false;
        }
    }
}
