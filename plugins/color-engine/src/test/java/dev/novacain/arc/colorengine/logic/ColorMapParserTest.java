package dev.novacain.arc.colorengine.logic;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.List;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ColorMapParserTest {
    private static File resolveAssetFile() {
        File direct = new File("assets/color-map.tsv");
        if (direct.isFile()) return direct;
        return new File("plugins/color-engine/assets/color-map.tsv");
    }

    @Test
    public void parsesRealColorMapTsvAsset() throws Exception {
        File tsv = resolveAssetFile();
        assertTrue("Missing assets/color-map.tsv at " + tsv.getAbsolutePath(), tsv.isFile());

        List<ColorMapParser.ColorRow> rows;
        try (InputStream in = new FileInputStream(tsv)) {
            rows = ColorMapParser.parse(in);
        }

        assertTrue("Expected >= 900 rows, got " + rows.size(), rows.size() >= 900);
        List<String> targets = ColorMapParser.targetPackages(rows);
        assertTrue(targets.contains("com.android.systemui"));
        assertTrue(targets.contains("com.nothing.launcher"));

        for (ColorMapParser.ColorRow row : rows) {
            assertFalse(row.pkg.isEmpty());
            assertFalse(row.name.isEmpty());
            assertFalse(row.role.isEmpty());
            assertTrue("Invalid day shade " + row.day, row.day == -1 || ColorMath.index(row.day) >= 0);
            assertTrue("Invalid night shade " + row.night, row.night == -1 || ColorMath.index(row.night) >= 0);
        }
    }
}
