package dev.novacain.arc.colorengine.logic;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Parses `assets/color-map.tsv` (`pkg\tname\trole\tday\tnight`) into immutable rows.
 */
public final class ColorMapParser {
    public static final class ColorRow {
        public final String pkg;
        public final String name;
        public final String role;
        public final int day;
        public final int night;

        public ColorRow(String pkg, String name, String role, int day, int night) {
            this.pkg = pkg;
            this.name = name;
            this.role = role;
            this.day = day;
            this.night = night;
        }

        public boolean isWidget() {
            return role.startsWith("W")
                    || (!"com.android.systemui".equals(pkg) && !"com.nothing.launcher".equals(pkg));
        }
    }

    private ColorMapParser() {
    }

    public static List<ColorRow> parse(InputStream stream) throws IOException {
        List<ColorRow> rows = new ArrayList<>(1024);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty() || line.charAt(0) == '#') continue;
                String[] parts = line.split("\t");
                if (parts.length != 5) {
                    throw new IOException("Malformed color-map.tsv row: " + line);
                }
                int day = Integer.parseInt(parts[3].trim());
                int night = Integer.parseInt(parts[4].trim());
                rows.add(new ColorRow(parts[0].trim(), parts[1].trim(), parts[2].trim(), day, night));
            }
        }
        return Collections.unmodifiableList(rows);
    }

    public static List<String> targetPackages(List<ColorRow> rows) {
        Set<String> targets = new LinkedHashSet<>();
        for (ColorRow row : rows) {
            targets.add(row.pkg);
        }
        return Collections.unmodifiableList(new ArrayList<>(targets));
    }
}
