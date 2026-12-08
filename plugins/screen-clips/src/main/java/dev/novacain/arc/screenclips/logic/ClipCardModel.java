package dev.novacain.arc.screenclips.logic;

/**
 * Pure JVM floating clip card sizing, edge-docking, and clamping model.
 */
public final class ClipCardModel {
    public final int expandedWidth;
    public final int expandedHeight;
    public final int collapsedWidth;
    public final int collapsedHeight;
    public final int padding;
    public final int actionsExtraHeight;

    public boolean expanded = true;
    public boolean dockRight;

    public ClipCardModel(
            int clipWidth,
            int clipHeight,
            int maxWidthPx,
            int maxHeightPx,
            int minWidthPx,
            int minHeightPx,
            int collapsedWidthPx,
            int collapsedHeightPx,
            int paddingPx,
            int actionsExtraHeightPx
    ) {
        float scale = Math.min(
                (float) maxWidthPx / Math.max(1, clipWidth),
                (float) maxHeightPx / Math.max(1, clipHeight)
        );
        this.expandedWidth = Math.max(minWidthPx, Math.round(clipWidth * scale));
        this.expandedHeight = Math.max(minHeightPx, Math.round(clipHeight * scale));
        this.collapsedWidth = collapsedWidthPx;
        this.collapsedHeight = collapsedHeightPx;
        this.padding = paddingPx;
        this.actionsExtraHeight = actionsExtraHeightPx;
    }

    public int currentPreviewWidth() {
        return expanded ? expandedWidth : collapsedWidth;
    }

    public int currentPreviewHeight() {
        return expanded ? expandedHeight : collapsedHeight;
    }

    public int cardWidth() {
        return currentPreviewWidth() + padding * 2;
    }

    public int cardHeight() {
        return (expanded ? expandedHeight + actionsExtraHeight : collapsedHeight) + padding * 2;
    }

    public void chooseInitialSide(float sourceCenterX, int availLeft, int availRight) {
        float mid = (availLeft + availRight) / 2f;
        dockRight = sourceCenterX >= mid;
    }

    public void updateDockSideFromX(int currentX, int availLeft, int availRight) {
        float mid = (availLeft + availRight) / 2f;
        dockRight = (currentX + cardWidth() / 2f) >= mid;
    }

    public int edgeX(int availLeft, int availRight) {
        return dockRight ? availRight - cardWidth() - padding : availLeft + padding;
    }

    public int clampY(int desiredY, int availTop, int availBottom) {
        int min = availTop + padding;
        int max = Math.max(min, availBottom - cardHeight() - padding);
        return SelectionMath.clampInt(desiredY, min, max);
    }

    public int clampDragX(int desiredX, int availLeft, int availRight) {
        int max = Math.max(availLeft, availRight - cardWidth());
        return SelectionMath.clampInt(desiredX, availLeft, max);
    }

    public void toggleExpanded() {
        expanded = !expanded;
    }
}
