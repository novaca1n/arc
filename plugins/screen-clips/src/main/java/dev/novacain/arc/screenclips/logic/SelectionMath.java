package dev.novacain.arc.screenclips.logic;

/**
 * Pure JVM selection clamping, minimum-size validation, and view-to-bitmap coordinate mapping.
 */
public final class SelectionMath {
    private SelectionMath() {}

    public static final class PixelRect {
        public final int left;
        public final int top;
        public final int right;
        public final int bottom;

        public PixelRect(int left, int top, int right, int bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        public int width() {
            return right - left;
        }

        public int height() {
            return bottom - top;
        }
    }

    public static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    public static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public static PixelRect toBitmapRect(
            float startX,
            float startY,
            float endX,
            float endY,
            int viewWidth,
            int viewHeight,
            int bitmapWidth,
            int bitmapHeight,
            float minDimensionPx
    ) {
        if (viewWidth <= 0 || viewHeight <= 0 || bitmapWidth <= 0 || bitmapHeight <= 0) {
            return null;
        }
        float left = clamp(Math.min(startX, endX), 0f, viewWidth);
        float top = clamp(Math.min(startY, endY), 0f, viewHeight);
        float right = clamp(Math.max(startX, endX), 0f, viewWidth);
        float bottom = clamp(Math.max(startY, endY), 0f, viewHeight);
        if ((right - left) < minDimensionPx || (bottom - top) < minDimensionPx) {
            return null;
        }
        float sx = (float) bitmapWidth / viewWidth;
        float sy = (float) bitmapHeight / viewHeight;
        int pxLeft = clampInt((int) (left * sx), 0, bitmapWidth - 1);
        int pxTop = clampInt((int) (top * sy), 0, bitmapHeight - 1);
        int pxRight = clampInt((int) Math.ceil(right * sx), pxLeft + 1, bitmapWidth);
        int pxBottom = clampInt((int) Math.ceil(bottom * sy), pxTop + 1, bitmapHeight);
        return new PixelRect(pxLeft, pxTop, pxRight, pxBottom);
    }
}
