package dev.novacain.arc.iconresize;

import org.junit.Test;

import dev.novacain.arc.iconresize.logic.ResizeGeometry;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class ResizeGeometryTest {
    @Test
    public void classifiesCustomSpansAndSnapsNearest() {
        assertFalse(ResizeGeometry.isCustomStretchedIcon(1, 1, -100));
        assertFalse(ResizeGeometry.isCustomStretchedIcon(2, 2, -100));
        assertFalse(ResizeGeometry.isCustomStretchedIcon(2, 1, -101));
        assertTrue(ResizeGeometry.isCustomStretchedIcon(2, 1, -100));
        assertTrue(ResizeGeometry.isCustomStretchedIcon(1, 2, -100));

        assertTrue(ResizeGeometry.isFolderCapsule2x1(true, 2, 1));
        assertFalse(ResizeGeometry.isFolderCapsule2x1(true, 2, 2));
        assertFalse(ResizeGeometry.isFolderCapsule2x1(false, 2, 1));

        ResizeGeometry.Span iconSnap = ResizeGeometry.snapToNearestSpan(false, 1, 1, 220f, 0f, 100f, 100f);
        assertEquals(3, iconSnap.x);
        assertEquals(1, iconSnap.y);

        ResizeGeometry.Span folderSnap = ResizeGeometry.snapToNearestSpan(true, 1, 1, 220f, 0f, 100f, 100f);
        assertEquals(2, folderSnap.x);
        assertEquals(1, folderSnap.y);
    }

    @Test
    public void computesIconAndFolderCapsuleGeometryAndMenuState() {
        ResizeGeometry.RectBox iconCap = ResizeGeometry.computeIconCapsuleRect(400, 200, 2, 1, 120, 12, 30f);
        assertNotNull(iconCap);
        assertEquals(40f, iconCap.left, 0.01f);
        assertEquals(360f, iconCap.right, 0.01f);
        assertEquals(120f, iconCap.height(), 0.01f);

        ResizeGeometry.RectBox folderCap = ResizeGeometry.computeFolderCapsuleRect(400f, 200f);
        assertEquals(152f, folderCap.height(), 0.01f);

        ResizeGeometry.FolderChildSlot slot0 = ResizeGeometry.computeFolderChildLayout(0, 4, 380, 140);
        ResizeGeometry.FolderChildSlot slot4 = ResizeGeometry.computeFolderChildLayout(4, 5, 380, 140);
        assertTrue(slot0.visible && slot0.size > 0);
        assertFalse(slot4.visible);

        ResizeGeometry.ResizeMenuState state = new ResizeGeometry.ResizeMenuState();
        assertTrue(state.shouldRemoveOnPopupClose());
        assertTrue(state.onHandleTouchDown(true));
        assertFalse(state.shouldRemoveOnPopupClose());
        state.markRemoved();
        assertFalse(state.shouldRemoveOnPopupClose());
    }
}
