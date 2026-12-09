package dev.novacain.arc.sidekey.logic;

/**
 * Pure-JVM geometry and timing math for the Liquid Detach vertical black pill overlay.
 *
 * <p>Local coordinate convention (before rotating by {@code anchor.edge * 90°}):
 * <ul>
 *   <li>{@code x = 0} is the physical display bezel edge.</li>
 *   <li>{@code x < 0} points inward into the visible screen.</li>
 *   <li>{@code y = 0} is aligned with the calibrated physical button center.</li>
 * </ul>
 */
public final class LiquidPillGeometry {
    public static final float PILL_WIDTH_DP = 46f;
    public static final float PILL_HEIGHT_DP = 64f;
    public static final float REST_GAP_DP = 9f;
    public static final float DETACH_END_PROGRESS = 0.74f;
    public static final float EMERGE_FLUSH_PROGRESS = 0.22f;
    public static final float BRIDGE_START_PROGRESS = 0.03f;

    /** Delay after hiding overlays before injecting SYSRQ so SurfaceFlinger drops the overlay frame. */
    public static final long SCREENSHOT_HIDE_DELAY_MS = 120L;
    /** Delay after injecting SYSRQ before showing the confirmation pill so it cannot enter capture. */
    public static final long SCREENSHOT_CONFIRM_DELAY_MS = 420L;

    public static final class State {
        public float width;
        public float height;
        public float cornerRadius;
        public float outerX;
        public float innerX;
        public float centerX;
        public float gap;
        public float neckStrength;
        public float bezelHalfY;
        public float pillJoinX;
        public float pillJoinHalfY;
        public float waistX;
        public float waistHalfY;
        public float iconAlpha;
        public float iconScale;
        public boolean visible;
        public boolean bridgeActive;
    }

    private LiquidPillGeometry() {}

    public static void evaluate(
            float springProgress,
            float holdProgress,
            float impulse,
            float density,
            float scale,
            State out
    ) {
        float d = (Float.isFinite(density) && density > 0f) ? density : 1f;
        float s = clampFinite(scale, 0.75f, 1.35f, 1f);
        float p = clampFinite(springProgress, 0f, 1.15f, 0f);
        float u = Math.min(1f, p);
        float overshoot = Math.max(0f, p - 1f);
        float hold = clampFinite(holdProgress, 0f, 1f, 0f);
        float kick = clampFinite(impulse, 0f, 1f, 0f);

        if (u <= 0.002f) {
            out.visible = false;
            out.bridgeActive = false;
            out.width = 0f;
            out.height = 0f;
            out.cornerRadius = 0f;
            out.outerX = 0f;
            out.innerX = 0f;
            out.centerX = 0f;
            out.gap = 0f;
            out.neckStrength = 0f;
            out.iconAlpha = 0f;
            out.iconScale = 0.8f;
            return;
        }

        out.visible = true;
        float sizeMorph = ButtonMorph.smooth(u / 0.56f);
        float holdScale = 1f + 0.06f * hold;
        float kickScale = 1f + 0.045f * kick;

        float baseW = PILL_WIDTH_DP * d * s;
        float baseH = PILL_HEIGHT_DP * d * s;
        float w = baseW * (0.48f + 0.52f * sizeMorph) * holdScale * kickScale;
        float h = baseH * (0.58f + 0.42f * sizeMorph) * holdScale * (1f + 0.02f * hold) * kickScale;
        float radius = w * 0.5f;

        float restGap = REST_GAP_DP * d;
        float outerX;
        if (u <= EMERGE_FLUSH_PROGRESS) {
            float t = u / EMERGE_FLUSH_PROGRESS;
            outerX = w * (1f - t);
        } else {
            float t = (u - EMERGE_FLUSH_PROGRESS) / (1f - EMERGE_FLUSH_PROGRESS);
            outerX = -restGap * t
                    - overshoot * 44f * d
                    - hold * 2.0f * d
                    - kick * 2.8f * d;
        }

        float innerX = outerX - w;
        float centerX = outerX - w * 0.5f;
        float gap = Math.max(0f, -outerX);

        out.width = w;
        out.height = h;
        out.cornerRadius = radius;
        out.outerX = outerX;
        out.innerX = innerX;
        out.centerX = centerX;
        out.gap = gap;

        if (u > BRIDGE_START_PROGRESS && u < DETACH_END_PROGRESS) {
            float fadeIn = ButtonMorph.smooth((u - BRIDGE_START_PROGRESS) / 0.12f);
            float detach = 1f - ButtonMorph.smooth((u - EMERGE_FLUSH_PROGRESS) / (DETACH_END_PROGRESS - EMERGE_FLUSH_PROGRESS));
            float neck = clampFinite(fadeIn * detach, 0f, 1f, 0f);
            out.neckStrength = neck;
            out.bridgeActive = neck > 0.015f;
            if (out.bridgeActive) {
                float halfH = h * 0.5f;
                out.bezelHalfY = halfH * (0.44f + 0.58f * neck);
                out.pillJoinX = Math.min(-0.5f * d, outerX - radius * 0.36f);
                out.pillJoinHalfY = Math.min(halfH * 0.92f, (halfH - radius) + radius * (0.35f + 0.55f * neck));
                out.waistX = Math.min(-0.25f * d, outerX * 0.46f);
                out.waistHalfY = halfH * 0.42f * neck * neck;
            }
        } else {
            out.neckStrength = 0f;
            out.bridgeActive = false;
        }

        out.iconAlpha = ButtonMorph.phase(u, 0.24f, 0.72f);
        out.iconScale = 0.84f + 0.16f * ButtonMorph.phase(u, 0.20f, 0.82f) + 0.05f * kick;
    }

    /** Action-specific micro-rotation in degrees for lively tactile icon feedback. */
    public static float iconRotationDegrees(String icon, float elapsedSec) {
        if (icon == null || elapsedSec < 0f || elapsedSec > 0.42f) return 0f;
        if ("ringer_sound".equals(icon) || "ringer_silent".equals(icon)) {
            float decay = (float) Math.exp(-8.5 * elapsedSec);
            return (float) (15.0 * decay * Math.sin(elapsedSec * 28.0));
        }
        return 0f;
    }

    /** Action-specific micro-translation X in dp (used for vibrate shake). */
    public static float iconShakeDp(String icon, float elapsedSec) {
        if (!"ringer_vibrate".equals(icon) || elapsedSec < 0f || elapsedSec > 0.34f) return 0f;
        float decay = (float) Math.exp(-10.0 * elapsedSec);
        return (float) (2.4 * decay * Math.sin(elapsedSec * 46.0));
    }

    /** Action-specific pop scale multiplier for toggle actions (flashlight, play/pause, camera). */
    public static float iconPopScale(String icon, float elapsedSec) {
        if (icon == null || elapsedSec < 0f || elapsedSec > 0.30f) return 1f;
        if ("torch_on".equals(icon) || "torch_off".equals(icon)
                || "media_play".equals(icon) || "media_pause".equals(icon)
                || "camera".equals(icon) || "screenshot".equals(icon)) {
            float decay = (float) Math.exp(-11.0 * elapsedSec);
            return 1f + (float) (0.14 * decay * Math.sin(elapsedSec * 22.0));
        }
        return 1f;
    }

    /** Duration the pill stays floating before retracting back into the bezel. */
    public static long autoHideDelayMs(String icon) {
        if ("camera".equals(icon)) return 520L;
        if ("screenshot".equals(icon)) return 900L;
        if ("stock".equals(icon)) return 480L;
        return 1250L;
    }

    /**
     * Strictly sequences screenshot capture so no overlay surface is present on the captured frame:
     * hide overlays immediately -> wait {@link #SCREENSHOT_HIDE_DELAY_MS} -> capture -> wait
     * {@link #SCREENSHOT_CONFIRM_DELAY_MS} -> show confirmation pill.
     */
    public static void runScreenshotSequence(
            Runnable hideOverlay,
            java.util.function.BooleanSupplier capture,
            Runnable confirm,
            Runnable onError,
            java.util.function.BiConsumer<Runnable, Long> schedule
    ) {
        hideOverlay.run();
        schedule.accept(() -> {
            if (!capture.getAsBoolean()) {
                onError.run();
                return;
            }
            schedule.accept(confirm, SCREENSHOT_CONFIRM_DELAY_MS);
        }, SCREENSHOT_HIDE_DELAY_MS);
    }

    private static float clampFinite(float v, float min, float max, float fallback) {
        return Float.isFinite(v) ? Math.max(min, Math.min(max, v)) : fallback;
    }
}
