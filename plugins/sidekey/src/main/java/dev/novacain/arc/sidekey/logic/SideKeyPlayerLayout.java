package dev.novacain.arc.sidekey.logic;

/**
 * Pure-JVM layout placement for the bounded mini player and battery pill across all rotations.
 */
public final class SideKeyPlayerLayout {
    private SideKeyPlayerLayout() {}

    public static final class Bounds {
        public final int x;
        public final int y;
        public final int width;
        public final int height;

        public Bounds(int x, int y, int width, int height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }
    }

    /** Places a card anchored to the physical button edge (preserved for edge-docked callers/tests). */
    public static Bounds place(
            boolean right, float along, int rotation, int screenW, int screenH,
            int width, int height, int left, int top, int insetRight, int bottom, int margin
    ) {
        ButtonMorph.Anchor anchor = ButtonMorph.anchor(right, along, rotation, screenW, screenH);
        int edge = anchor.edge;
        int minX = left + margin;
        int minY = top + margin;
        width = Math.max(1, Math.min(width, screenW - insetRight - margin - minX));
        height = Math.max(1, Math.min(height, screenH - bottom - margin - minY));
        int maxX = Math.max(minX, screenW - insetRight - margin - width);
        int maxY = Math.max(minY, screenH - bottom - margin - height);
        int x = edge == 0 ? maxX : edge == 2 ? minX : Math.round(anchor.x - width / 2f);
        int y = edge == 1 ? maxY : edge == 3 ? minY : Math.round(anchor.y - height / 2f);
        return new Bounds(
                Math.max(minX, Math.min(maxX, x)),
                Math.max(minY, Math.min(maxY, y)),
                width,
                height
        );
    }

    /** Places the compact Mini Player or Battery Pill centered horizontally in the upper screen safe area. */
    public static Bounds placeTop(
            int screenW, int screenH, int width, int height,
            int left, int top, int insetRight, int bottom, int horizontalMargin, int topGap
    ) {
        int minX = left + horizontalMargin;
        int minY = top + topGap;
        int availW = Math.max(1, screenW - insetRight - horizontalMargin - minX);
        int availH = Math.max(1, screenH - bottom - topGap - minY);
        int finalW = Math.max(1, Math.min(width, availW));
        int finalH = Math.max(1, Math.min(height, availH));
        int centeredX = left + ((screenW - left - insetRight) - finalW) / 2;
        int maxX = Math.max(minX, screenW - insetRight - horizontalMargin - finalW);
        int x = Math.max(minX, Math.min(maxX, centeredX));
        int maxY = Math.max(minY, screenH - bottom - topGap - finalH);
        int y = Math.max(minY, Math.min(maxY, minY));
        return new Bounds(x, y, finalW, finalH);
    }

    /**
     * Computes local {@code (pivotX, pivotY)} on the side-anchored card so spring reveal/retract
     * originates directly from the physical button's edge and calibrated Y/X position.
     */
    public static float[] sidePivot(ButtonMorph.Anchor anchor, Bounds bounds, float edgeInset) {
        float padX = Math.min(edgeInset, bounds.width * 0.45f);
        float padY = Math.min(edgeInset, bounds.height * 0.45f);
        float pivotX = switch (anchor.edge) {
            case 0 -> bounds.width;
            case 2 -> 0f;
            default -> Math.max(padX, Math.min(bounds.width - padX, anchor.x - bounds.x));
        };
        float pivotY = switch (anchor.edge) {
            case 1 -> bounds.height;
            case 3 -> 0f;
            default -> Math.max(padY, Math.min(bounds.height - padY, anchor.y - bounds.y));
        };
        return new float[] {pivotX, pivotY};
    }
}
