package dev.novacain.arc.colorengine.logic;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure color math, shade mapping, L* contrast calculation, and layer separation (`L* >= 4.0`).
 */
public final class ColorMath {
    public static final int[] SHADES = {0, 10, 50, 100, 200, 300, 400, 500, 600, 700, 800, 900, 1000};
    public static final double MIN_DL = 4.0;

    @FunctionalInterface
    public interface ShadeLookup {
        int color(String paletteMethod, int shade);
    }

    public static final class ColorEntry {
        public final String pkg;
        public final String name;
        public final String role;
        public final boolean widget;
        public final String paletteMethod;
        public final float strength;
        public final int day;
        public final int night;
        public int dayShade;
        public int nightShade;
        public int cd;
        public int cn;
        public double ld;
        public double ln;
        public int moves;

        public ColorEntry(
                String pkg,
                String name,
                String role,
                boolean widget,
                String paletteMethod,
                float strength,
                int day,
                int night
        ) {
            this.pkg = pkg;
            this.name = name;
            this.role = role;
            this.widget = widget;
            this.paletteMethod = paletteMethod;
            this.strength = strength;
            this.day = day;
            this.night = night;
        }

        public boolean isContainer() {
            return "SURFACE".equals(role) || "NOTIF".equals(role);
        }

        public boolean isBackground() {
            return "SURFACE".equals(role) || "ICON_BG".equals(role) || "WBG".equals(role) || "NOTIF".equals(role);
        }
    }

    private ColorMath() {
    }

    public static int index(int shade) {
        for (int i = 0; i < SHADES.length; i++) {
            if (SHADES[i] == shade) return i;
        }
        return -1;
    }

    public static int clampIdx(int i, int lo, int hi) {
        return Math.max(index(lo), Math.min(index(hi), i));
    }

    public static String area(String role, boolean widget) {
        switch (role) {
            case "ACCENT":
            case "WON":
                return "active";
            case "NOTIF":
                return "notif";
            case "ICON_BG":
            case "ICON_FG":
                return "icons";
            case "WBG":
            case "WFG":
                return "widgets";
            default:
                return widget ? "widgets" : "second";
        }
    }

    public static boolean isForeground(String role) {
        return "ICON_FG".equals(role) || "WFG".equals(role);
    }

    public static int shade(String role, int src, boolean vivid, int tone) {
        int i = index(src);
        if (i < 0) return src;
        if ("ACCENT".equals(role) || isForeground(role)) {
            i = clampIdx(i, 100, 800);
            if (vivid) i += i < index(500) ? 1 : -1;
        } else if ("ICON_BG".equals(role) || "WBG".equals(role)) {
            i = clampIdx(i, 100, 800);
        } else if (!"WON".equals(role)) {
            i = clampIdx(i, 50, 900);
        }
        i -= tone;
        return SHADES[Math.max(0, Math.min(SHADES.length - 1, i))];
    }

    public static String paletteMethod(String id) {
        if ("a2".equals(id)) return "getAccent2";
        if ("a3".equals(id)) return "getAccent3";
        if ("n2".equals(id)) return "getNeutral2";
        if ("n1".equals(id)) return "getNeutral1";
        return "getAccent1";
    }

    public static int mixRgb(ShadeLookup lookup, String paletteMethod, int shade, int src, float strength) {
        int c = lookup.color(paletteMethod, shade);
        if (strength >= 0.999f) return c;
        int g = lookup.color("getNeutral1", src);
        int cr = (c >> 16) & 0xFF, cg = (c >> 8) & 0xFF, cb = c & 0xFF;
        int gr = (g >> 16) & 0xFF, gg = (g >> 8) & 0xFF, gb = g & 0xFF;
        int r = Math.round(gr + (cr - gr) * strength);
        int grn = Math.round(gg + (cg - gg) * strength);
        int b = Math.round(gb + (cb - gb) * strength);
        return 0xFF000000 | ((r & 0xFF) << 16) | ((grn & 0xFF) << 8) | (b & 0xFF);
    }

    public static double lstar(int c) {
        double[] v = {((c >> 16) & 0xFF) / 255.0, ((c >> 8) & 0xFF) / 255.0, (c & 0xFF) / 255.0};
        for (int i = 0; i < 3; i++) {
            v[i] = v[i] <= 0.04045 ? v[i] / 12.92 : Math.pow((v[i] + 0.055) / 1.055, 2.4);
        }
        double y = 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
        return y > 0.008856 ? 116.0 * Math.cbrt(y) - 16.0 : 903.3 * y;
    }

    /**
     * Separates background layers within the same package when L* contrast falls below {@link #MIN_DL}.
     * Only container layers (SURFACE/NOTIF) move (up to 2 steps); icons and widgets stay saturated.
     */
    public static void separate(List<ColorEntry> list, ShadeLookup lookup, boolean night) {
        List<ColorEntry> bg = new ArrayList<>();
        for (ColorEntry e : list) {
            if (!e.isBackground() || (night ? e.night : e.day) < 0) continue;
            if (night) e.ln = lstar(e.cn);
            else e.ld = lstar(e.cd);
            e.moves = 0;
            bg.add(e);
        }
        for (int pass = 0; pass < 4; pass++) {
            boolean moved = false;
            for (ColorEntry e : bg) {
                int orig = night ? e.night : e.day;
                double le = night ? e.ln : e.ld;
                for (ColorEntry o : bg) {
                    int oo = night ? o.night : o.day;
                    if (o == e || oo == orig || !o.pkg.equals(e.pkg)) continue;
                    if (Math.abs(le - (night ? o.ln : o.ld)) >= MIN_DL) continue;
                    boolean mine = e.isContainer() && (!o.isContainer() || orig > oo);
                    if (!mine || e.moves >= 2) continue;
                    e.moves++;
                    int idx = index(night ? e.nightShade : e.dayShade);
                    int next = idx + (night ? 1 : -1);
                    if (idx < 0 || next < 0 || next >= SHADES.length) break;
                    if (night) {
                        e.nightShade = SHADES[next];
                        e.cn = mixRgb(lookup, e.paletteMethod, e.nightShade, e.night, e.strength);
                        e.ln = lstar(e.cn);
                    } else {
                        e.dayShade = SHADES[next];
                        e.cd = mixRgb(lookup, e.paletteMethod, e.dayShade, e.day, e.strength);
                        e.ld = lstar(e.cd);
                    }
                    moved = true;
                    break;
                }
            }
            if (!moved) break;
        }
    }
}
