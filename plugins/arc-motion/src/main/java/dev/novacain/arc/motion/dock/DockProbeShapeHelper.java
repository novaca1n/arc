package dev.novacain.arc.motion.dock;

import android.graphics.RectF;

import dev.novacain.arc.motion.logic.ArcReferenceMotion;
import dev.novacain.arc.motion.logic.VideoMotion;

/**
 * Computes opening/closing taper, sideBend, edgeSkew, and dock edge interpolation
 * for {@link DockProbeSession}.
 */
final class DockProbeShapeHelper {
    private DockProbeShapeHelper() {}

    static void fitDock(RectF out, RectF start, RectF target, double ms) {
        float height = target.height();
        float width = target.width();
        float half = width * 0.5f * VideoMotion.DockEdge.WIDTH.at(ms, start.width() / width);
        float center = out.centerX();
        out.set(
                center - half,
                target.top + height * VideoMotion.DockEdge.TOP.at(ms, (start.top - target.top) / height),
                center + half,
                target.top + height * VideoMotion.DockEdge.BOTTOM.at(ms, (start.bottom - target.top) / height)
        );
    }

    static void referenceShape(
            RectF rect,
            RectF icon,
            RectF full,
            double ms,
            boolean carry,
            float arcStrength,
            float previousTaper,
            float previousBow,
            float previousSkew,
            float[] outShape
    ) {
        float taper = 0f;
        float sideBend = 0f;
        float edgeSkew = 0f;
        if (icon != null && full != null && !icon.isEmpty() && !full.isEmpty() && !rect.isEmpty()) {
            taper = ArcReferenceMotion.taper(rect.width(), icon.width(), full.width(), arcStrength);
            edgeSkew = ArcReferenceMotion.skew(rect.width(), icon.width(), full.width(),
                    rect.centerX(), icon.centerX(), full.centerX(), arcStrength);
        }
        if (carry) {
            taper = ArcReferenceMotion.join(ms, previousTaper, taper);
            sideBend = ArcReferenceMotion.join(ms, previousBow, sideBend);
            edgeSkew = ArcReferenceMotion.join(ms, previousSkew, edgeSkew);
        }
        outShape[0] = taper;
        outShape[1] = sideBend;
        outShape[2] = edgeSkew;
    }

    static void openingShape(
            RectF rect,
            RectF target,
            double openMs,
            boolean reopen,
            boolean widget,
            boolean dock,
            float sourceY,
            float axisX,
            float reopenTaper,
            float reopenSideBend,
            float[] outShape
    ) {
        float taper;
        float sideBend;
        float edgeSkew = 0f;
        if (reopen) {
            taper = VideoMotion.closingTaper(openMs, reopenTaper, dock, sourceY);
            sideBend = VideoMotion.closingSideBend(openMs, reopenSideBend, axisX);
        } else {
            taper = widget ? VideoMotion.widgetTaper(openMs, sourceY)
                    : dock ? VideoMotion.dockTaper(openMs) : VideoMotion.workspaceTaper(openMs, sourceY);
            sideBend = VideoMotion.openingSideBend(openMs, axisX, widget);
        }
        outShape[0] = taper;
        outShape[1] = sideBend;
        outShape[2] = edgeSkew;
        applyOpeningEdgeSettle(rect, target, outShape);
    }

    static void applyOpeningEdgeSettle(RectF rect, RectF target, float[] outShape) {
        if (target == null || target.isEmpty()) return;
        float horizontal = Math.max(Math.abs(rect.left - target.left), Math.abs(rect.right - target.right)) / target.width();
        float vertical = Math.max(Math.abs(rect.top - target.top), Math.abs(rect.bottom - target.bottom)) / target.height();
        float settle = VideoMotion.openingEdgeWeight(Math.max(horizontal, vertical));
        outShape[0] *= settle;
        outShape[1] *= settle;
        outShape[2] *= settle;
    }

    static void closingShape(
            RectF rect,
            RectF icon,
            RectF target,
            double closeMs,
            boolean referenceMotion,
            boolean freshClose,
            boolean dock,
            float sourceY,
            float axisX,
            float arcStrength,
            float closeTaper,
            float closeSideBend,
            float closeSkew,
            float[] outShape
    ) {
        if (referenceMotion) {
            referenceShape(rect, icon, target, closeMs, !freshClose, arcStrength,
                    closeTaper, closeSideBend, closeSkew, outShape);
        } else {
            outShape[0] = VideoMotion.closingTaper(closeMs, closeTaper, dock, sourceY);
            outShape[1] = VideoMotion.closingSideBend(closeMs, closeSideBend, axisX);
            outShape[2] = 0f;
        }
    }

    static boolean stepClosingFrame(
            RectF rect,
            RectF closeOffset,
            RectF icon,
            RectF target,
            double elapsedMs,
            double closeAt,
            boolean referenceMotion,
            boolean freshClose,
            boolean focusedWidget,
            boolean dock,
            boolean testLiveMirror,
            boolean terminal,
            float sourceY,
            float axisX,
            float arcStrength,
            float closeTaper,
            float closeSideBend,
            float closeSkew,
            float currentReturnOpacity,
            float[] outShapeAndOpacity
    ) {
        double closeMs = elapsedMs - closeAt;
        float weight = (terminal && referenceMotion) ? 0f : VideoMotion.reverseOffsetWeight(closeMs);
        rect.set(rect.left + closeOffset.left * weight, rect.top + closeOffset.top * weight,
                rect.right + closeOffset.right * weight, rect.bottom + closeOffset.bottom * weight);
        closingShape(rect, icon, target, closeMs, referenceMotion, freshClose,
                dock, sourceY, axisX, arcStrength, closeTaper, closeSideBend, closeSkew, outShapeAndOpacity);
        outShapeAndOpacity[3] = weight;
        boolean iconHandoff = referenceMotion && !focusedWidget && icon != null && !icon.isEmpty();
        outShapeAndOpacity[4] = iconHandoff ? 1f : 0f;
        float returnOpacity = currentReturnOpacity;
        boolean handoff = false;
        if (iconHandoff) {
            returnOpacity = Math.min(returnOpacity, 1f - DockProbeSession.iconArrival(rect, icon, true));
            if (returnOpacity <= 0.002f) handoff = true;
        } else if (!testLiveMirror) {
            returnOpacity = 1f - DockProbeSession.iconArrival(rect, icon, false);
        }
        outShapeAndOpacity[5] = returnOpacity;
        outShapeAndOpacity[6] = handoff ? 1f : 0f;
        return iconHandoff || closeMs < (referenceMotion ? ArcReferenceMotion.duration(false, focusedWidget) : 220);
    }
}
