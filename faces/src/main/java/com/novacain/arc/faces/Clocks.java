package com.novacain.arc.faces;

import android.content.Context;

/** Список часов модуля: id (как в lock_screen_custom_clock_face), название и создание вида. */
public final class Clocks {
    /** Стили crDroid: ARC_CRD_<номер стиля в crDroid>. */
    public static final String CRD = "ARC_CRD_";
    public static final String DEFAULT = CRD + com.novacain.arc.faces.crd.CrdStyles.NUMBERS[0];
    public static final String[] IDS = all();

    private static String[] all() {
        String[] a = new String[com.novacain.arc.faces.crd.CrdStyles.NUMBERS.length];
        for (int i = 0; i < com.novacain.arc.faces.crd.CrdStyles.NUMBERS.length; i++) {
            a[i] = CRD + com.novacain.arc.faces.crd.CrdStyles.NUMBERS[i];
        }
        return a;
    }

    public static boolean isCrd(String id) {
        return id != null && id.startsWith(CRD);
    }

    static int crdNumber(String id) {
        try {
            return Integer.parseInt(id.substring(CRD.length()));
        } catch (Exception e) {
            return 1;
        }
    }

    /** Красивое название стиля crDroid по имени разметки: keyguard_clock_ios3 → «iOS 3». */
    static String crdTitle(String id) {
        int n = crdNumber(id);
        String name = com.novacain.arc.faces.crd.CrdStyles.NAMES[com.novacain.arc.faces.crd.CrdClockViewIndex.of(n)]
                .replace("keyguard_", "").replace("anci_clockdate_", "").replace("anci_clock_", "").replace("clock_", "");
        String base = name.replaceAll("[0-9]+$", "");
        String num = name.substring(base.length());
        switch (base) {
            case "oos": base = "OOS"; break;
            case "ios": base = "iOS"; break;
            case "ide": base = "IDE"; break;
            case "miui": base = "MIUI"; break;
            case "nos": base = "NOS"; break;
            case "a": base = "A"; break;
            case "kln": base = "KLN"; break;
            case "sparkCircle": base = "Spark Circle"; break;
            case "sparkList": base = "Spark List"; break;
            default: base = Character.toUpperCase(base.charAt(0)) + base.substring(1);
        }
        return num.isEmpty() ? base : base + " " + num;
    }

    private Clocks() {
    }

    public static boolean isOurs(String id) {
        for (String supported : IDS) if (supported.equals(id)) return true;
        return false;
    }

    public static String title(String id) {
        return isCrd(id) ? crdTitle(id) : id;
    }

    /** Значения по умолчанию для конкретных часов — чтобы каждые выглядели «как задумано» сразу. */
    public static ClockPrefs defaults(String id) {
        ClockPrefs p = new ClockPrefs();
        p.hideSystemDate = true; // Почти все стили crDroid рисуют свою дату.
        return p;
    }

    public static ClockFace create(Context context, String id, int face) {
        return new com.novacain.arc.faces.crd.CrdClockView(context, crdNumber(id), face);
    }
}
