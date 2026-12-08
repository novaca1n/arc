package dev.novacain.arc.iconresize.logic;

/**
 * Pure JVM span geometry, capsule layout, and menu interaction state for `icon-resize`.
 */
public final class ResizeGeometry {
    private ResizeGeometry() {}

    public static final int[][] ICON_SIZES = {
            {1, 1}, {2, 1}, {3, 1}, {4, 1}, {1, 2}, {1, 3}, {2, 2}
    };
    public static final int[][] FOLDER_SIZES = {
            {1, 1}, {2, 1}, {2, 2}
    };

    public static final class Span {
        public final int x;
        public final int y;

        public Span(int x, int y) {
            this.x = x;
            this.y = y;
        }
    }

    public static final class RectBox {
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;

        public RectBox(float left, float top, float right, float bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        public float width() {
            return right - left;
        }

        public float height() {
            return bottom - top;
        }
    }

    public static final class FolderChildSlot {
        public final boolean visible;
        public final int size;
        public final int left;
        public final int top;
        public final int right;
        public final int bottom;

        public FolderChildSlot(boolean visible, int size, int left, int top, int right, int bottom) {
            this.visible = visible;
            this.size = size;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }
    }

    /** Tracks whether the corner resize handle was grabbed so popup closeComplete won't dismiss the frame. */
    public static final class ResizeMenuState {
        public boolean grabbed;
        public boolean dragging;
        public boolean removed;

        public boolean onHandleTouchDown(boolean hitHandle) {
            if (!hitHandle) return false;
            grabbed = true;
            return true;
        }

        public boolean shouldRemoveOnPopupClose() {
            return !grabbed && !removed;
        }

        public void markRemoved() {
            removed = true;
            dragging = false;
        }
    }

    public static boolean isCustomStretchedIcon(int spanX, int spanY, int container) {
        return container == -100 && !((spanX == 1 && spanY == 1) || (spanX == 2 && spanY == 2));
    }

    public static boolean isFolderCapsule2x1(boolean isFolder, int spanX, int spanY) {
        return isFolder && spanX == 2 && spanY == 1;
    }

    public static Span snapToNearestSpan(
            boolean isFolder,
            int curX,
            int curY,
            float dx,
            float dy,
            float cellW,
            float cellH
    ) {
        if (cellW <= 0f || cellH <= 0f) return new Span(curX, curY);
        float wantX = curX + dx / cellW;
        float wantY = curY + dy / cellH;
        int[][] candidates = isFolder ? FOLDER_SIZES : ICON_SIZES;
        int bestX = curX;
        int bestY = curY;
        float bestDist = Float.MAX_VALUE;
        for (int[] s : candidates) {
            float dist = (s[0] - wantX) * (s[0] - wantX) + (s[1] - wantY) * (s[1] - wantY);
            if (dist < bestDist) {
                bestDist = dist;
                bestX = s[0];
                bestY = s[1];
            }
        }
        return new Span(bestX, bestY);
    }

    public static RectBox computeIconCapsuleRect(
            int width,
            int height,
            int spanX,
            int spanY,
            int iconSize,
            int drawPad,
            float textHeight
    ) {
        if (width <= 0 || height <= 0 || spanX <= 0 || spanY <= 0) return null;
        float cw = (float) width / spanX;
        float ch = (float) height / spanY;
        float iconTop = Math.max(0f, (ch - (iconSize + drawPad + textHeight)) / 2f);
        float left = (cw - iconSize) / 2f;
        return new RectBox(left, iconTop, width - left, height - ch + iconTop + iconSize);
    }

    public static RectBox computeFolderCapsuleRect(float measuredWidth, float measuredHeight) {
        float capH = measuredHeight * 0.76f;
        float pad = (measuredHeight - capH) / 2f;
        return new RectBox(pad * 0.6f, pad, measuredWidth - pad * 0.6f, pad + capH);
    }

    public static FolderChildSlot computeFolderChildLayout(int index, int childCount, int boxW, int boxH) {
        if (index < 0 || index >= 4 || childCount <= 0 || boxW <= 0 || boxH <= 0) {
            return new FolderChildSlot(false, 0, 0, 0, 0, 0);
        }
        float gap = boxH * 0.05f;
        int size = Math.round(Math.min(boxH * 0.92f, (boxW - boxH * 0.16f - 3f * gap) / 4f));
        int n = Math.min(4, childCount);
        float total = n * size + (n - 1) * gap;
        int left = Math.round((boxW - total) / 2f + index * (size + gap));
        int top = (boxH - size) / 2;
        return new FolderChildSlot(true, size, left, top, left + size, top + size);
    }

    public static float computeCornerRadius(boolean isFolder, int spanX, int spanY, float width, float height) {
        float minDim = Math.min(width, height);
        return isFolder && spanX == 2 && spanY == 2 ? minDim * 0.22f : minDim / 2f;
    }
}
