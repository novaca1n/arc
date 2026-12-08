package dev.novacain.arc.sidekey.logic;

/**
 * Pure-JVM anchor & morph geometry for physical side buttons across all rotations.
 */
public final class ButtonMorph {
    private ButtonMorph() {}

    public static final class Anchor {
        public final int edge; // 0=right, 1=bottom, 2=left, 3=top
        public final float x;
        public final float y;

        public Anchor(int edge, float x, float y) {
            this.edge = edge;
            this.x = x;
            this.y = y;
        }
    }

    public static Anchor anchor(boolean right, float along, int rotation, int width, int height) {
        along = Float.isFinite(along) ? Math.max(0.04f, Math.min(0.96f, along)) : 0.5f;
        int edge;
        if (rotation == 1) {
            edge = right ? 3 : 1;
        } else if (rotation == 2) {
            edge = right ? 2 : 0;
            along = 1f - along;
        } else if (rotation == 3) {
            edge = right ? 1 : 3;
            along = 1f - along;
        } else {
            edge = right ? 0 : 2;
        }
        float x = edge == 0 ? width : edge == 2 ? 0f : width * along;
        float y = edge == 1 ? height : edge == 3 ? 0f : height * along;
        return new Anchor(edge, x, y);
    }

    public static float unit(float x) {
        return Float.isFinite(x) ? Math.max(0f, Math.min(1f, x)) : 0f;
    }

    public static float springProgress(float x) {
        return Float.isFinite(x) ? Math.max(0f, Math.min(1.12f, x)) : 0f;
    }

    public static float smooth(float x) {
        x = unit(x);
        return x * x * (3f - 2f * x);
    }

    public static float phase(float progress, float start, float end) {
        return smooth((progress - start) / (end - start));
    }

    public static final class Frame {
        public float left;
        public float top;
        public float width;
        public float height;
        public float radius;
        public float neck;
        public float mouth;

        public void set(Anchor a, float x, float y, float w, float h, float progress, float density, float corner) {
            float p = unit(progress);
            float travel = smooth(p);
            boolean side = (a.edge & 1) == 0;
            float normal = p * (2f - p);
            float tangent = smooth(p);
            width = (side ? 2f : 24f) * density + (w - (side ? 2f : 24f) * density) * (side ? normal : tangent);
            height = (side ? 24f : 2f) * density + (h - (side ? 24f : 2f) * density) * (side ? tangent : normal);
            left = a.x + (x + w / 2f - a.x) * travel - width / 2f;
            top = a.y + (y + h / 2f - a.y) * travel - height / 2f;
            radius = Math.min(Math.min(width, height) / 2f, corner);
            neck = 12f * density * (1f - smooth(p));
        }

        public void setDocked(Anchor a, float x, float y, float w, float h, float progress, float density, float corner) {
            set(a, x, y, w, h, progress, density, corner);
            float travel = smooth(progress);
            float excess = Math.max(0f, springProgress(progress) - 1f);
            excess *= smooth(excess / 0.035f);
            boolean side = (a.edge & 1) == 0;
            float extraWidth = width * excess * (side ? 0.8f : 0.42f);
            float extraHeight = height * excess * (side ? 0.42f : 0.8f);
            left -= extraWidth / 2f;
            top -= extraHeight / 2f;
            width += extraWidth;
            height += extraHeight;
            radius = Math.min(Math.min(width, height) / 2f, corner + excess * 18f * density);
            switch (a.edge) {
                case 0 -> left = a.x + (x + w - a.x) * travel - width;
                case 1 -> top = a.y + (y + h - a.y) * travel - height;
                case 2 -> left = a.x + (x - a.x) * travel;
                case 3 -> top = a.y + (y - a.y) * travel;
            }
            float half = (side ? height : width) / 2f;
            mouth = half * (0.70f + 0.30f * phase(progress, 0.35f, 1f) - 0.30f * excess);
            neck = 0f;
        }
    }
}
