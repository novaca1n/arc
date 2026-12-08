package dev.novacain.arc.screenclips;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import dev.novacain.arc.screenclips.logic.ClipCardModel;
import dev.novacain.arc.screenclips.logic.ClipStrings;
import dev.novacain.arc.screenclips.logic.SelectionMath;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ScreenClipsLogicTest {
    @Test
    public void selectionMathMapsAndValidatesBounds() {
        assertNull(SelectionMath.toBitmapRect(10f, 10f, 15f, 15f, 1080, 2400, 1080, 2400, 24f));

        SelectionMath.PixelRect rect = SelectionMath.toBitmapRect(
                900f, 1800f, 100f, 200f,
                540, 1200,
                1080, 2400,
                24f
        );
        assertNotNull(rect);
        assertEquals(200, rect.left);
        assertEquals(400, rect.top);
        assertEquals(1080, rect.right);
        assertEquals(2400, rect.bottom);
    }

    @Test
    public void clipCardModelDocksTogglesAndClamps() {
        ClipCardModel model = new ClipCardModel(
                400, 200,
                324, 348,
                224, 88,
                108, 128,
                16, 200
        );
        assertTrue(model.expanded);
        assertEquals(324, model.expandedWidth);
        assertEquals(162, model.expandedHeight);

        model.chooseInitialSide(900f, 0, 1080);
        assertTrue(model.dockRight);
        assertEquals(1080 - model.cardWidth() - 16, model.edgeX(0, 1080));

        model.toggleExpanded();
        assertFalse(model.expanded);
        assertEquals(108, model.currentPreviewWidth());

        assertEquals(16, model.clampY(-50, 0, 2400));
        assertEquals(0, model.clampDragX(-20, 0, 1080));
    }

    @Test
    public void loadsLocalizedAssetsStringsJson() throws Exception {
        Path path = Path.of("assets/strings.json");
        if (!Files.isRegularFile(path)) {
            path = Path.of("plugins/screen-clips/assets/strings.json");
        }
        String raw = Files.readString(path);
        ClipStrings en = ClipStrings.parse(raw, Locale.ENGLISH);
        ClipStrings ru = ClipStrings.parse(raw, new Locale("ru"));

        assertEquals("Copy", en.get("copy"));
        assertEquals("Close", en.get("close"));
        assertEquals("Копировать", ru.get("copy"));
        assertEquals("Закрыть", ru.get("close"));
    }
}
