package dev.novacain.arc.motion.logic;

/**
 * Pure JVM physics and interpolation helpers for {@code OvershootListener}.
 * Preserves analytical edge springs, jelly content deformation, and open->close settle pull.
 */
public final class OvershootMath {
    public static final double LAUNCH = 0.85;
    public static final double MOMENTUM = 16.0;
    private static final double JELLY_S = 0.3;
    private static final double JELLY_W = 40.0;
    private static final double JELLY_Z = 0.4;

    private OvershootMath() {}

    /**
     * Analytical mass-1 spring for a single window edge (0 -> 1 with initial velocity {@code v0}).
     */
    public static final class EdgeSpring {
        public static final double KICK = 0.3;
        private final double w;
        private final double z;
        private final double v0;

        public EdgeSpring(double stiffness, double damping, double v0) {
            this.w = Math.sqrt(stiffness);
            this.z = Math.max(0.3, Math.min(1.0, damping));
            this.v0 = v0;
        }

        public double at(double t) {
            if (z < 1) {
                double wd = w * Math.sqrt(1 - z * z);
                double b = (z * w - v0) / wd;
                return 1 - Math.exp(-z * w * t) * (Math.cos(wd * t) + b * Math.sin(wd * t));
            }
            return 1 - Math.exp(-w * t) * (1 + (w - v0) * t);
        }
    }

    /**
     * Damped content deformation spring catching up to {@code 0.3 * eps} without exceeding window deformation.
     */
    public static final class JellyState {
        private double jelly;
        private double jellyV;
        private double jellyEps;
        private long jellyAt = -1L;
        private float jellyEff;

        public void step(double eps, long nowNanos) {
            if (jellyAt < 0L) {
                jelly = JELLY_S * eps;
                jellyV = 0.0;
            } else if (nowNanos > jellyAt) {
                double dt = Math.min(0.05, (nowNanos - jellyAt) / 1e9);
                double target = JELLY_S * eps;
                int n = Math.max(1, (int) Math.ceil(dt / 0.002));
                double h = dt / n;
                for (int i = 0; i < n; i++) {
                    double acc = JELLY_W * JELLY_W * (target - jelly) - 2 * JELLY_Z * JELLY_W * jellyV;
                    jellyV += acc * h;
                    jelly += jellyV * h;
                }
                if (jelly < eps) {
                    jelly = eps;
                    jellyV = Math.max(jellyV, (eps - jellyEps) / dt);
                }
            } else {
                return;
            }
            jellyEps = eps;
            jellyAt = nowNanos;
        }

        public float updateEffective(double eps, long nowNanos, double pull) {
            step(eps, nowNanos);
            jellyEff = (float) Math.max(jelly * (1.0 - pull), eps);
            return jellyEff;
        }

        public float effective() {
            return jellyEff;
        }

        public void reset() {
            jelly = 0.0;
            jellyV = 0.0;
            jellyEps = 0.0;
            jellyAt = -1L;
            jellyEff = 0f;
        }
    }

    /**
     * Settle pull guarantees the slowest edge arrives with stock animation at {@code p = 1.0}
     * even on an interrupted {@code open -> close} reversal.
     */
    public static double computePull(float p, boolean video) {
        if (video) return p >= 1f ? 1.0 : 0.0;
        double u = Math.max(0.0, Math.min(1.0, (p - 0.8) / 0.2));
        return u * u * (3.0 - 2.0 * u);
    }

    public static float settle(double edge, double pull) {
        return (float) (edge + (1.0 - edge) * pull);
    }

    public static double computeEdgeStiffness(
            int edgeIndex,
            float baseStiffness,
            float[] deltas,
            float maxDelta,
            double verticalBias,
            boolean open,
            boolean stretchBottom
    ) {
        if (stretchBottom) {
            double mid = open ? 2.0 : 1.8;
            double lead = open ? 1.0 : 0.8;
            double side = open ? 1.8 : 1.5;
            double weight = switch (edgeIndex) {
                case 1 -> mid + lead * verticalBias;
                case 3 -> mid - lead * verticalBias;
                default -> side;
            };
            return baseStiffness * weight;
        }
        double axis = (edgeIndex == 0 || edgeIndex == 2) ? 1.6 : 1.0;
        double near = Math.max(1.0, Math.min(2.4, Math.pow(maxDelta / Math.max(1f, deltas[edgeIndex]), 0.5)));
        return baseStiffness * Math.min(3.2, axis * near);
    }

    public static float computeMomentum(
            float momVel,
            double sec,
            double pull,
            boolean video,
            boolean referenceMotion,
            float glideLimit
    ) {
        if (video) {
            if (referenceMotion) {
                return ArcReferenceMotion.gesture(momVel, sec, glideLimit) * (float) (1.0 - pull);
            }
            return (float) (VideoMotion.glide(momVel, sec, glideLimit) * (1.0 - pull));
        }
        double mo = sec * Math.exp(-MOMENTUM * sec) * (1.0 - pull);
        return (float) (momVel * mo);
    }

    public static float iconArrivalFit(
            float windowWidth,
            float windowHeight,
            float windowCenterX,
            float windowCenterY,
            float iconWidth,
            float iconHeight,
            float iconCenterX,
            float iconCenterY,
            boolean reference
    ) {
        if (windowWidth <= 0f || windowHeight <= 0f || iconWidth <= 0f || iconHeight <= 0f) return 0f;
        float widthFit = iconWidth / windowWidth;
        float heightFit = iconHeight / windowHeight;
        float centerFit = 1f / (1f + Math.max(
                Math.abs(windowCenterX - iconCenterX) / iconWidth,
                Math.abs(windowCenterY - iconCenterY) / iconHeight
        ));
        float fit = Math.min(centerFit, Math.min(widthFit, heightFit));
        return reference ? ArcReferenceMotion.iconArrival(fit) : VideoMotion.returnHandoff(fit);
    }
}
