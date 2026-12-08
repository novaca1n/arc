package com.novacain.arc.faces;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Typeface;
public final class Fonts {
    private static final String PKG = "com.novacain.arc";

    private Fonts() {
    }

    /** Контекст ресурсов модуля (в SystemUI — контекст пакета модуля). */
    public static Context moduleContext(Context ctx) throws Exception {
        return PKG.equals(ctx.getPackageName()) ? ctx : ctx.createPackageContext(PKG, Context.CONTEXT_IGNORE_SECURITY);
    }

    /** Системный шрифт часов Android (config_clockFontFamily) — им crDroid рисует большинство стилей. */
    public static Typeface systemClock() {
        try {
            int id = Resources.getSystem().getIdentifier("config_clockFontFamily", "string", "android");
            String family = id != 0 ? Resources.getSystem().getString(id) : null;
            if (family != null && !family.isEmpty()) return Typeface.create(family, Typeface.NORMAL);
        } catch (Throwable ignored) {
        }
        return Typeface.create("sans-serif", Typeface.NORMAL);
    }

}
