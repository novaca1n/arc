package dev.novacain.arc.sidekey.logic;

import java.util.Locale;

/**
 * Lightweight bilingual (EN/RU) string selector without Android resource dependencies.
 */
public final class SideKeyStrings {
    private SideKeyStrings() {}

    public static String t(String en, String ru) {
        String lang = Locale.getDefault().getLanguage();
        return "ru".equalsIgnoreCase(lang) ? ru : en;
    }
}
