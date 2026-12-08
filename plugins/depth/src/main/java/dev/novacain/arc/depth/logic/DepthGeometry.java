package dev.novacain.arc.depth.logic;

import java.util.List;

/**
 * Pure JVM-testable geometry for depth cutout clipping, translation-free clock bounds,
 * and Nothing's 5%-per-side wallpaper padding (against 10% system zoom).
 */
public final class DepthGeometry {
    public static final class RectBounds {
        public final int left;
        public final int top;
        public final int right;
        public final int bottom;

        public RectBounds(int left, int top, int right, int bottom) {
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

    public static final class ViewLayoutNode {
        public final int left;
        public final int top;
        public final int scrollX;
        public final int scrollY;

        public ViewLayoutNode(int left, int top, int scrollX, int scrollY) {
            this.left = left;
            this.top = top;
            this.scrollX = scrollX;
            this.scrollY = scrollY;
        }
    }

    public static final class ClipRegion {
        public final int left;
        public final int right;
        public final float eraseTop;
        public final float featherTop;
        public final float lineY;

        public ClipRegion(int left, int right, float eraseTop, float featherTop, float lineY) {
            this.left = left;
            this.right = right;
            this.eraseTop = eraseTop;
            this.featherTop = featherTop;
            this.lineY = lineY;
        }
    }

    public static final class WallpaperPadding {
        public final int marginX;
        public final int marginY;
        public final int paddedWidth;
        public final int paddedHeight;
        public final int offsetX;
        public final int offsetY;

        public WallpaperPadding(int marginX, int marginY, int paddedWidth, int paddedHeight, int offsetX, int offsetY) {
            this.marginX = marginX;
            this.marginY = marginY;
            this.paddedWidth = paddedWidth;
            this.paddedHeight = paddedHeight;
            this.offsetX = offsetX;
            this.offsetY = offsetY;
        }
    }

    private DepthGeometry() {
    }

    /**
     * Computes the erase rectangle and gradient feather band in cutout coordinates.
     * Everything above {@code lineY = b.top + b.height * (1 - cover)} is erased with a soft edge.
     */
    public static ClipRegion computeClip(RectBounds clockScreenRect, int offsetX, int offsetY, float cover) {
        float clampedCover = Math.max(0f, Math.min(1f, cover));
        int bLeft = clockScreenRect.left + offsetX;
        int bTop = clockScreenRect.top + offsetY;
        int bRight = clockScreenRect.right + offsetX;
        int bHeight = clockScreenRect.height();

        float lineY = bTop + bHeight * (1f - clampedCover);
        float feather = Math.max(8f, bHeight * 0.08f);
        float featherTop = lineY - feather;
        float eraseTop = Math.min(bTop, featherTop);
        return new ClipRegion(bLeft, bRight, eraseTop, featherTop, lineY);
    }

    /**
     * Computes lockscreen clock bounds from layout coordinates without {@code translationX/Y},
     * preventing +300px wake-animation shifts from corrupting the depth clip line.
     */
    public static RectBounds computeLayoutRectWithoutTranslation(
            int width,
            int height,
            List<ViewLayoutNode> hierarchyFromViewToRoot,
            int rootWindowScreenX,
            int rootWindowScreenY,
            float rootTranslationX,
            float rootTranslationY
    ) {
        if (width <= 0 || height <= 0 || hierarchyFromViewToRoot.isEmpty()) return null;
        int x = 0;
        int y = 0;
        for (int i = 0; i < hierarchyFromViewToRoot.size(); i++) {
            ViewLayoutNode node = hierarchyFromViewToRoot.get(i);
            x += node.left;
            y += node.top;
            if (i + 1 < hierarchyFromViewToRoot.size()) {
                ViewLayoutNode parent = hierarchyFromViewToRoot.get(i + 1);
                x -= parent.scrollX;
                y -= parent.scrollY;
            }
        }
        x += rootWindowScreenX - Math.round(rootTranslationX);
        y += rootWindowScreenY - Math.round(rootTranslationY);
        return new RectBounds(x, y, x + width, y + height);
    }

    /**
     * Nothing keeps lockscreen wallpaper 10% larger than the screen (5% per side) to match
     * {@code NTDepthEffectWallpaperController.getDepthEffectWallpaperPosition}.
     */
    public static WallpaperPadding computeWallpaperPadding(int screenWidth, int screenHeight) {
        int marginX = (int) (screenWidth * 0.05);
        int marginY = (int) (screenHeight * 0.05);
        int paddedW = screenWidth + 2 * marginX;
        int paddedH = screenHeight + 2 * marginY;
        return new WallpaperPadding(marginX, marginY, paddedW, paddedH, (paddedW - screenWidth) / 2, (paddedH - screenHeight) / 2);
    }
}
