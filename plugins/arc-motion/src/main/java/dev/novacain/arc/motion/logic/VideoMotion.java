package dev.novacain.arc.motion.logic;

/**
 * Arc: coupled edge responses and smooth transition settling. Pure JVM.
 */
public final class VideoMotion {
    private static final float TAPER_GAIN = 1.32f;
    private static final int[] DOCK_MS = {0, 33, 67, 100, 220, 318};

    public enum Edge { HORIZONTAL, TOP, BOTTOM }

    private enum Profile {
        OPEN(318, 208, 278, 36, 37, 29, 0.18),
        RETURN(288, 183, 247, 41, 41, 32, 0.16),
        WIDGET(331, 248, 314, 27, 31, 27, 0.22);

        final int duration;
        final int upperDuration;
        final int sideDuration;
        final double upperRate;
        final double sideRate;
        final double lowerRate;
        final double coupling;

        Profile(
                int duration,
                int upperDuration,
                int sideDuration,
                double upperRate,
                double sideRate,
                double lowerRate,
                double coupling
        ) {
            this.duration = duration;
            this.upperDuration = upperDuration;
            this.sideDuration = sideDuration;
            this.upperRate = upperRate;
            this.sideRate = sideRate;
            this.lowerRate = lowerRate;
            this.coupling = coupling;
        }

        float progress(double elapsedMs, Edge edge, float sideLead) {
            if (!(elapsedMs > 0)) return 0f;
            int end = switch (edge) {
                case TOP -> upperDuration;
                case HORIZONTAL -> Math.min(duration, sideDuration - Math.round(48f * sideLead));
                case BOTTOM -> duration;
            };
            if (elapsedMs >= end) return 1f;
            double seconds = elapsedMs * 0.001;
            double front = response(seconds * upperRate, 2);
            double value = switch (edge) {
                case TOP -> front;
                case HORIZONTAL -> 0.16 * front + 0.84 * response(seconds * sideRate * (1 + 0.29 * sideLead), 3);
                case BOTTOM -> coupling * front + (1 - coupling) * response(seconds * lowerRate, 4);
            };
            return (float) finish(value, elapsedMs, end);
        }
    }

    private VideoMotion() {}

    public static int durationMs(boolean open) {
        return (open ? Profile.OPEN : Profile.RETURN).duration;
    }

    public static int openingDurationMs(boolean widget) {
        return (widget ? Profile.WIDGET : Profile.OPEN).duration;
    }

    public static float openingEdgeWeight(float remaining) {
        return (float) smoother((remaining - 0.002f) / 0.078f);
    }

    public static float progress(double elapsedMs, boolean open, Edge edge) {
        return (open ? Profile.OPEN : Profile.RETURN).progress(elapsedMs, edge, 0f);
    }

    public static float widgetProgress(double elapsedMs, Edge edge) {
        return Profile.WIDGET.progress(elapsedMs, edge, 0f);
    }

    public static float sideProgress(double elapsedMs, boolean open, boolean widget, float axisX, boolean right) {
        Profile profile = widget ? Profile.WIDGET : open ? Profile.OPEN : Profile.RETURN;
        return profile.progress(elapsedMs, Edge.HORIZONTAL, (right ? -1f : 1f) * axisX);
    }

    public static float roll(float strain, float axisX, boolean widget) {
        float direction = axisX > 0.08f ? -1f : 1f;
        return direction * strain * (widget ? 2.6f : 3.6f);
    }

    public static float dockTaper(double elapsedMs) {
        if (!(elapsedMs > 0) || elapsedMs >= 290) return 0f;
        if (elapsedMs <= 33) return TAPER_GAIN * 0.24f * smooth((float) (elapsedMs / 33));
        if (elapsedMs <= 67) return TAPER_GAIN * (0.24f - 0.03f * smooth((float) ((elapsedMs - 33) / 34)));
        if (elapsedMs <= 100) return TAPER_GAIN * (0.21f - 0.06f * smooth((float) ((elapsedMs - 67) / 33)));
        return TAPER_GAIN * 0.15f * (1f - (float) smoother((elapsedMs - 100) / 190));
    }

    public static float workspaceTaper(double elapsedMs, float sourceY) {
        return dockTaper(elapsedMs) * workspaceTaperStrength(sourceY);
    }

    private static float workspaceTaperStrength(float sourceY) {
        float height = Math.max(-1f, Math.min(1f, 2f * sourceY - 1f));
        return 1.24f * (0.80f * (float) Math.tanh(14f * height) + 0.36f * height);
    }

    public static float widgetTaper(double elapsedMs, float sourceY) {
        return workspaceTaper(elapsedMs * 0.83, sourceY);
    }

    public static float closingTaper(double elapsedMs, float initial, boolean dock, float sourceY) {
        float peak = TAPER_GAIN * 0.21f * (dock ? 1f : workspaceTaperStrength(sourceY));
        return closingShape(elapsedMs, initial, peak);
    }

    public static float openingSideBend(double elapsedMs, float axisX, boolean widget) {
        return -0.13f * axisX * dockTaper(widget ? elapsedMs * 0.83 : elapsedMs) / (TAPER_GAIN * 0.24f);
    }

    public static float closingSideBend(double elapsedMs, float initial, float axisX) {
        return closingShape(elapsedMs, initial, -0.12f * axisX);
    }

    private static float closingShape(double elapsedMs, float initial, float peak) {
        double rise = smoother(elapsedMs / 53);
        double settle = 1 - smoother((elapsedMs - 53) / 167);
        float carried = initial * reverseOffsetWeight(elapsedMs);
        float added = (float) (rise * settle) * (peak - Math.copySign(Math.min(Math.abs(initial), Math.abs(peak)), peak));
        return carried + added;
    }

    public static float returnHandoff(float iconFit) {
        return (float) smoother((iconFit - 0.14) / 0.77);
    }

    public enum DockEdge {
        WIDTH(0.63f, 0.77f, 0.85f, 0.995f, 1f),
        TOP(0.42f, 0.25f, 0.14f, 0.002f, 0f),
        BOTTOM(0.87f, 0.88f, 0.90f, 0.99f, 1f);

        final float[] measured;

        DockEdge(float... measured) {
            this.measured = measured;
        }

        public float at(double ms, float initial) {
            if (ms <= 0) return initial;
            if (ms >= 318) return measured[4];
            int right = 1;
            while (ms > DOCK_MS[right]) right++;
            int left = right - 1;
            float a = left == 0 ? initial : measured[left - 1];
            float b = measured[right - 1];
            float dt = DOCK_MS[right] - DOCK_MS[left];
            float slope = (b - a) / dt;
            float v0 = left == 0 ? 0 : join(slope, (a - (left == 1 ? initial : measured[left - 2]))
                    / (DOCK_MS[left] - DOCK_MS[left - 1]));
            float v1 = right == measured.length ? 0 : join(slope, (measured[right] - b)
                    / (DOCK_MS[right + 1] - DOCK_MS[right]));
            float u = (float) ((ms - DOCK_MS[left]) / dt);
            return a + (b - a) * smooth(u) + dt * u * (1 - u) * ((1 - u) * v0 - u * v1);
        }

        private static float join(float a, float b) {
            return a * b > 0 ? 2 * a * b / (a + b) : 0;
        }
    }

    public static float openingContentScale(float scale, float otherScale) {
        if (scale >= otherScale) return scale;
        double limit = Math.log(1.18);
        double mismatch = Math.log((double) otherScale / scale);
        return (float) (otherScale * Math.exp(-limit * Math.tanh(mismatch / limit)));
    }

    public static float widgetHandoff(double elapsedMs) {
        if (!(elapsedMs > 0)) return 0f;
        return (float) finish(response(elapsedMs * 0.022, 3), elapsedMs, 306);
    }

    public static float widgetGeometryHandoff(float widthProgress, float heightProgress) {
        return (float) smoother((Math.min(widthProgress, heightProgress) - 0.035f) / 0.49f);
    }

    public static float reverseOffsetWeight(double elapsedMs) {
        return (float) (1 - smoother(elapsedMs / 185.0));
    }

    public static float projectionBlend(double elapsedMs) {
        return 0.5f + 0.5f * (float) smoother(elapsedMs / 20.0);
    }

    public static float glide(float velocity, double seconds, float limit) {
        if (!(seconds > 0 && seconds < 0.26) || !Float.isFinite(velocity)
                || !Float.isFinite(limit) || !(limit > 0)) return 0f;
        double displacement = velocity * seconds * Math.exp(-20 * seconds);
        return (float) (limit * Math.tanh(displacement / limit) * (1 - smoother((seconds - 0.13) / 0.13)));
    }

    private static double response(double time, int poles) {
        double sum = 1;
        double term = 1;
        for (int i = 1; i < poles; i++) {
            term *= time / i;
            sum += term;
        }
        return 1 - sum * Math.exp(-time);
    }

    private static double finish(double value, double elapsedMs, double end) {
        if (elapsedMs >= end) return 1;
        return value + (1 - value) * smoother((elapsedMs / end - 0.70) / 0.30);
    }

    public static float bend(float progress) {
        if (!Float.isFinite(progress)) return 0f;
        return smooth((progress - 0.025f) / 0.30f) * smooth((0.98f - progress) / 0.43f);
    }

    public static float strain(float top, float sides, float bottom) {
        float shape = bend((top + 2 * sides + bottom) * 0.25f);
        float tension = Math.abs(top - bottom);
        return shape * (0.48f + 0.52f * smooth(tension / 0.38f));
    }

    public static float direction(float displacement, float span) {
        return span > 0 && Float.isFinite(displacement)
                ? Math.max(-1f, Math.min(1f, displacement * 2f / span)) : 0f;
    }

    private static float smooth(float value) {
        float x = Math.max(0f, Math.min(1f, value));
        return x * x * (3f - 2f * x);
    }

    public static double smoother(double value) {
        double x = Math.max(0, Math.min(1, value));
        return x * x * x * (10 + x * (-15 + 6 * x));
    }
}
