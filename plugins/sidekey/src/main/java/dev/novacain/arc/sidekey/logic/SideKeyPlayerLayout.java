package dev.novacain.arc.sidekey.logic;

/**
 * Pure-JVM layout placement for the bounded mini player / action pill across all rotations.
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
}
