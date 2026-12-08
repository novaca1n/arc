package dev.novacain.arc.motion;

import org.junit.Test;

import dev.novacain.arc.motion.logic.VideoMotion;
import dev.novacain.arc.motion.prefs.MotionConfig;

import static org.junit.Assert.*;

public class VideoMotionTest {
    @Test
    public void liveProjectionEasesInOverTheFirstPresentationFrames() {
        assertEquals(0.5f, VideoMotion.projectionBlend(0), 0f);
        assertEquals(0.75f, VideoMotion.projectionBlend(10), 0f);
        assertEquals(1f, VideoMotion.projectionBlend(20), 0f);
        assertEquals(1f, VideoMotion.projectionBlend(100), 0f);
    }

    @Test
    public void returnHandoffFadesAcrossTheApproachAndSettlesBeforeTheIcon() {
        assertEquals(0f, VideoMotion.returnHandoff(0.13f), 0f);
        assertTrue(VideoMotion.returnHandoff(0.25f) < 0.04f);
        assertEquals(0.5f, VideoMotion.returnHandoff(0.525f), 0.0001f);
        assertTrue(VideoMotion.returnHandoff(0.8f) > 0.96f);
        assertEquals(1f, VideoMotion.returnHandoff(0.92f), 0f);
        float previous = 0f;
        for (int i = 0; i <= 100; i++) {
            float next = VideoMotion.returnHandoff(i / 100f);
            assertTrue(next >= previous);
            previous = next;
        }
    }

    @Test
    public void closingPerspectiveStartsFromTheOpeningFrameAndAlsoRunsAfterAFullOpen() {
        for (float y : new float[]{0.2f, 0.35f, 0.65f, 0.8f}) {
            float initial = VideoMotion.workspaceTaper(67, y);
            assertEquals(initial, VideoMotion.closingTaper(0, initial, false, y), 0f);
            assertTrue(Math.abs(VideoMotion.closingTaper(16, initial, false, y)) > 0.15f);
            assertTrue(Math.abs(VideoMotion.closingTaper(53, 0f, false, y)) > 0.16f);
            assertEquals(0f, VideoMotion.closingTaper(220, initial, false, y), 0f);
        }
        assertEquals(1.767f, edgeRatio(VideoMotion.closingTaper(53, 0f, true, 0.9f)), 0.002f);
    }

    @Test
    public void dockPathsCrossMeasuredFramesAndEndAtScreenBounds() {
        assertEquals(0.63f, VideoMotion.DockEdge.WIDTH.at(33, 0.18f), 0.0001f);
        assertEquals(0.77f, VideoMotion.DockEdge.WIDTH.at(67, 0.18f), 0.0001f);
        assertEquals(0.42f, VideoMotion.DockEdge.TOP.at(33, 0.87f), 0.0001f);
        assertEquals(0.88f, VideoMotion.DockEdge.BOTTOM.at(67, 0.96f), 0.0001f);
        assertEquals(0f, VideoMotion.DockEdge.TOP.at(318, 0.87f), 0f);
        assertEquals(1f, VideoMotion.DockEdge.BOTTOM.at(318, 0.96f), 0f);
    }

    @Test
    public void workspacePerspectiveMirrorsAcrossTheMiddleAndGrowsTowardTheEdges() {
        for (float y : new float[]{0.1f, 0.2f, 0.4f, 0.49f}) {
            float taper = VideoMotion.workspaceTaper(33, y);
            assertTrue(taper < 0f);
            assertEquals(-taper, VideoMotion.workspaceTaper(33, 1f - y), 0.0001f);
            assertEquals(0f, VideoMotion.workspaceTaper(0, y), 0f);
            assertEquals(0f, VideoMotion.workspaceTaper(290, y), 0f);
        }
        assertEquals(0f, VideoMotion.workspaceTaper(33, 0.5f), 0f);
        assertTrue(Math.abs(VideoMotion.workspaceTaper(33, 0.2f)) > Math.abs(VideoMotion.workspaceTaper(33, 0.4f)));
        assertTrue(edgeRatio(VideoMotion.workspaceTaper(33, 0.8f)) > 2.3f);
        assertEquals(VideoMotion.workspaceTaper(33, 0.2f), VideoMotion.widgetTaper(33 / 0.83, 0.2f), 0.0001f);
    }

    @Test
    public void reverseOffsetStartsFullyAppliedAndSettlesWithoutOvershoot() {
        assertEquals(1f, VideoMotion.reverseOffsetWeight(0), 0f);
        assertEquals(0.5f, VideoMotion.reverseOffsetWeight(92.5), 0.0001f);
        assertEquals(0f, VideoMotion.reverseOffsetWeight(185), 0f);
        assertEquals(0f, VideoMotion.reverseOffsetWeight(250), 0f);
        for (int ms = 1; ms <= 185; ms++) {
            assertTrue(VideoMotion.reverseOffsetWeight(ms) <= VideoMotion.reverseOffsetWeight(ms - 1));
        }
    }

    @Test
    public void dockTaperMakesTheEdgesNearlyTwoToOneBeforeSettling() {
        assertEquals(0f, VideoMotion.dockTaper(0), 0f);
        assertEquals(1.927f, edgeRatio(VideoMotion.dockTaper(33)), 0.002f);
        assertEquals(1.767f, edgeRatio(VideoMotion.dockTaper(67)), 0.002f);
        assertEquals(1.494f, edgeRatio(VideoMotion.dockTaper(100)), 0.002f);
        assertTrue(VideoMotion.dockTaper(220) > 0f);
        assertEquals(1f, edgeRatio(VideoMotion.dockTaper(290)), 0f);
        for (int ms = 34; ms <= 290; ms++) {
            assertTrue(VideoMotion.dockTaper(ms) <= VideoMotion.dockTaper(ms - 1));
        }
    }

    @Test
    public void finalApproachStraightensContinuously() {
        assertEquals(0f, VideoMotion.openingEdgeWeight(0f), 0f);
        assertEquals(0.5f, VideoMotion.openingEdgeWeight(0.041f), 0.0001f);
        assertEquals(1f, VideoMotion.openingEdgeWeight(0.08f), 0f);
        assertTrue(VideoMotion.openingEdgeWeight(0.004f) < 0.001f);
        assertTrue(VideoMotion.openingEdgeWeight(0.078f) > 0.999f);
        assertEquals(-VideoMotion.openingSideBend(220, 1f, false),
                VideoMotion.openingSideBend(220, -1f, false), 0f);
    }

    private static float edgeRatio(float taper) {
        return (1 + taper) / (1 - taper);
    }

    @Test
    public void widgetHandoffWaitsForBothEdges() {
        assertEquals(0f, VideoMotion.widgetGeometryHandoff(0.65f, 0.02f), 0f);
        assertEquals(0.5f, VideoMotion.widgetGeometryHandoff(0.28f, 0.7f), 0.0001f);
        assertEquals(1f, VideoMotion.widgetGeometryHandoff(0.70f, 0.66f), 0f);
    }

    @Test
    public void openingKeepsContentProportionsAndFillsTheWindow() {
        for (float height : new float[]{0.08f, 0.3f, 0.599f, 0.6f, 0.601f, 0.9f, 1f}) {
            float width = 0.6f;
            float sx = VideoMotion.openingContentScale(width, height);
            float sy = VideoMotion.openingContentScale(height, width);
            assertTrue(sx >= width && sy >= height);
            assertEquals(Math.max(width, height), Math.max(sx, sy), 0.0001f);
            assertTrue(Math.max(sx, sy) / Math.min(sx, sy) <= 1.1801f);
        }
        assertEquals(0.599f, VideoMotion.openingContentScale(0.599f, 0.6f), 0.00001f);
        assertEquals(1f, VideoMotion.openingContentScale(1f, 1f), 0f);
    }

    @Test
    public void axesGrowMonotonicallyAndSettleAtTheirTargets() {
        for (boolean open : new boolean[]{true, false}) {
            for (VideoMotion.Edge edge : VideoMotion.Edge.values()) {
                int duration = VideoMotion.durationMs(open);
                float previous = 0;
                assertEquals(0, VideoMotion.progress(0, open, edge), 0);
                for (int ms = 1; ms <= duration; ms++) {
                    float value = VideoMotion.progress(ms, open, edge);
                    assertTrue(value >= previous && value <= 1);
                    previous = value;
                }
                assertEquals(1, previous, 0);
            }
        }
    }

    @Test
    public void topLeadsAndSettlesBeforeBottomInBothDirections() {
        for (boolean open : new boolean[]{true, false}) {
            float top = VideoMotion.progress(100, open, VideoMotion.Edge.TOP);
            float sides = VideoMotion.progress(100, open, VideoMotion.Edge.HORIZONTAL);
            float bottom = VideoMotion.progress(100, open, VideoMotion.Edge.BOTTOM);
            assertTrue(top > sides && sides > bottom);
            assertTrue(top - bottom > 0.30f);
            assertTrue(VideoMotion.progress(16, open, VideoMotion.Edge.BOTTOM) > 0);
            assertTrue(VideoMotion.progress(36, open, VideoMotion.Edge.BOTTOM) < 0.20f);
            assertTrue(VideoMotion.progress(36, open, VideoMotion.Edge.TOP) > 0.3f);
            assertEquals(1, VideoMotion.progress(218, open, VideoMotion.Edge.TOP), 0);
            assertTrue(VideoMotion.progress(218, open, VideoMotion.Edge.BOTTOM) < 1);
        }
    }

    @Test
    public void applyingThePresetRetainsUnrelatedUserSettings() {
        MotionConfig prefs = new MotionConfig();
        prefs.shade = MotionConfig.COLOROS;
        prefs.applyVideoReference();
        assertEquals(MotionConfig.VIDEO_REFERENCE, prefs.style);
        assertEquals(MotionConfig.COLOROS, prefs.shade);
        assertTrue(prefs.stretch && prefs.stretchBottom);
        assertTrue(prefs.warp);
    }

    @Test
    public void widgetsKeepTheirShapeBeforeHandingOffToTheApp() {
        assertEquals(0, VideoMotion.widgetHandoff(0), 0);
        assertTrue(VideoMotion.widgetHandoff(22) < 0.03f);
        assertTrue(VideoMotion.widgetHandoff(100) < VideoMotion.widgetProgress(100, VideoMotion.Edge.TOP));
        assertEquals(1, VideoMotion.widgetHandoff(306), 0);
        for (VideoMotion.Edge edge : VideoMotion.Edge.values()) {
            float previous = 0;
            for (int ms = 0; ms <= 331; ms++) {
                float current = VideoMotion.widgetProgress(ms, edge);
                assertTrue(current >= previous && current <= 1);
                previous = current;
            }
            assertEquals(1, previous, 0);
        }
        assertTrue(VideoMotion.widgetProgress(100, VideoMotion.Edge.TOP)
                < VideoMotion.progress(100, true, VideoMotion.Edge.TOP));
    }

    @Test
    public void gestureGlideStartsAtReleaseVelocityAndSettlesWithinItsLimit() {
        assertEquals(0f, VideoMotion.glide(-5000f, 0, 110), 0);
        assertEquals(-5000f, VideoMotion.glide(-5000f, 0.00001, 110) / 0.00001f, 1.1f);
        assertTrue(Math.abs(VideoMotion.glide(-5000f, 0.055, 110)) < 110);
        assertEquals(-VideoMotion.glide(5000, 0.055, 110), VideoMotion.glide(-5000, 0.055, 110), 0.00001f);
        assertEquals(0f, VideoMotion.glide(-5000f, 0.26, 110), 0f);
        assertEquals(0f, VideoMotion.glide(-5000f, 1, 110), 0.001f);
    }

    @Test
    public void deformationPeaksInFlightAndRelaxedAtBothEndpoints() {
        assertEquals(0, VideoMotion.bend(0), 0);
        assertEquals(0, VideoMotion.bend(1), 0);
        assertEquals(0, VideoMotion.bend(Float.NaN), 0);
        assertTrue(VideoMotion.bend(0.42f) > 0.9f);
        assertTrue(VideoMotion.bend(0.1f) < VideoMotion.bend(0.42f));
        assertTrue(VideoMotion.bend(0.9f) < VideoMotion.bend(0.42f));
        assertEquals(-1f, VideoMotion.direction(-600f, 1000f), 0);
        assertEquals(0.5f, VideoMotion.direction(250f, 1000f), 0);
    }

    @Test
    public void tracksLeaveNoVelocityAtFinalFrameAndBendFollowsStrain() {
        for (boolean open : new boolean[]{true, false}) {
            int end = VideoMotion.durationMs(open);
            assertEquals(1, VideoMotion.progress(end - 0.1, open, VideoMotion.Edge.BOTTOM), 0.00001f);
        }
        assertTrue(VideoMotion.strain(0.65f, 0.46f, 0.23f) > VideoMotion.strain(0.46f, 0.46f, 0.46f));
        assertEquals(0f, VideoMotion.strain(1f, 1f, 1f), 0f);
    }

    @Test
    public void offCenterTransitionsHaveMirroredSideLeadsAndExactEndpoints() {
        for (boolean open : new boolean[]{true, false}) {
            float left = VideoMotion.sideProgress(100, open, false, 0.8f, false);
            float right = VideoMotion.sideProgress(100, open, false, 0.8f, true);
            assertTrue(left - right > 0.20f);
            assertEquals(left, VideoMotion.sideProgress(100, open, false, -0.8f, true), 0f);
            assertEquals(right, VideoMotion.sideProgress(100, open, false, -0.8f, false), 0f);
            assertEquals(1f, VideoMotion.sideProgress(VideoMotion.durationMs(open), open, false, 0.8f, true), 0f);
        }
    }

    @Test
    public void centeredIconRollsInFlightAndRotationSettlesAtRest() {
        float strain = VideoMotion.strain(0.72f, 0.52f, 0.24f);
        assertTrue(VideoMotion.roll(strain, 0f, false) > 2f);
        assertTrue(VideoMotion.roll(strain, 0.7f, true) < 0f);
        assertEquals(0f, VideoMotion.roll(VideoMotion.strain(1f, 1f, 1f), 0.7f, false), 0f);
    }
}
