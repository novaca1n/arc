package dev.novacain.arc.settingsentry.hooks;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.PluginPrefs;
import com.novacain.arc.sdk.services.SymbolResolver;

import java.util.WeakHashMap;

import dev.novacain.arc.settingsentry.prefs.SettingsEntryStyle;

/**
 * Injects the Arc entry row into `TopLevelSettings` and styles it via `SettingsEntryStyle`.
 */
public final class SettingsEntryHooks {
    private static final String ARC_PACKAGE = "com.novacain.arc";
    private static final String ARC_ACTIVITY = "com.novacain.arc.MainActivity";
    private static final String KEY = "top_level_novacain_arc";

    private final PluginPrefs prefs;
    private final SymbolResolver symbolResolver;
    private final ArcLogger logger;
    private final WeakHashMap<View, Runnable> pendingTints = new WeakHashMap<>();

    private volatile SettingsEntryStyle style;

    public SettingsEntryHooks(
            PluginPrefs prefs,
            SymbolResolver symbolResolver,
            ArcLogger logger,
            SettingsEntryStyle initialStyle
    ) {
        this.prefs = prefs;
        this.symbolResolver = symbolResolver;
        this.logger = logger;
        this.style = initialStyle;
    }

    public void updateStyle(SettingsEntryStyle updated) {
        this.style = updated;
    }

    public void install(ClassLoader classLoader) {
        SettingsEntrySymbols symbols = SettingsEntrySymbols.resolve(symbolResolver, classLoader);
        if (!symbols.canAddRow()) {
            logger.w("settings-entry: missing Settings symbols (" + symbolResolver.missingSymbols() + "), degrading gracefully", null);
            return;
        }

        if (symbols.canHighlight()) {
            installHighlight(symbols);
        } else {
            logger.w("settings-entry: highlight symbols unavailable (" + symbolResolver.missingSymbols() + "), adding unstyled row", null);
        }

        XposedBridge.hookMethod(symbols.onCreatePreferences, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.hasThrowable() || !style.enabled) return;
                try {
                    addRow(param.thisObject, symbols);
                } catch (Throwable t) {
                    logger.w("settings-entry: failed to add Settings row", t);
                }
            }
        });
    }

    private void installHighlight(SettingsEntrySymbols symbols) {
        XposedBridge.hookMethod(symbols.onBindViewHolder, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.hasThrowable() || param.args.length != 1) return;
                try {
                    View row = (View) symbols.holderItemView.get(param.args[0]);
                    if (row == null) return;
                    Runnable prev = pendingTints.remove(row);
                    if (prev != null) row.removeCallbacks(prev);
                    if (!KEY.equals(XposedHelpers.callMethod(param.thisObject, "getKey"))) return;

                    Runnable tint = () -> {
                        pendingTints.remove(row);
                        SettingsEntryStyle current = SettingsEntryStyle.resolve(prefs, prefs.getArcOptions());
                        style = current;
                        if (current.enabled) {
                            applyHighlight(row, current);
                        }
                    };
                    pendingTints.put(row, tint);
                    row.post(tint);
                } catch (Throwable t) {
                    logger.w("settings-entry: highlight failed", t);
                }
            }
        });
    }

    private static void applyHighlight(View row, SettingsEntryStyle current) {
        Context context = row.getContext();
        boolean dark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(context.getColor(current.resolveAccentColorRes(dark)));
        fill.setCornerRadius(current.radiusDp * context.getResources().getDisplayMetrics().density);
        int rippleColor = current.resolveRippleColor(dark);
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor), fill, null));
    }

    private void addRow(Object homepage, SettingsEntrySymbols symbols) throws Exception {
        Context settings = (Context) XposedHelpers.callMethod(homepage, "getPrefContext");
        Object screen = XposedHelpers.callMethod(homepage, "getPreferenceScreen");
        if (settings == null || screen == null) return;
        if (XposedHelpers.callMethod(homepage, "findPreference", KEY) != null) return;

        Object row = XposedHelpers.newInstance(symbols.homepagePreference, settings);
        symbols.setKey.invoke(row, KEY);
        symbols.setTitle.invoke(row, "Arc");
        if (symbols.setSummary != null) {
            symbols.setSummary.invoke(row, "Modules & customization");
        }
        if (symbols.setOrder != null) {
            symbols.setOrder.invoke(row, Integer.MIN_VALUE);
        }
        if (symbols.setPersistent != null) {
            symbols.setPersistent.invoke(row, false);
        }
        if (symbols.setIcon != null) {
            Drawable icon = settings.getDrawable(android.R.drawable.ic_menu_manage);
            if (icon != null) {
                boolean dark = (settings.getResources().getConfiguration().uiMode
                        & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
                icon = icon.mutate();
                icon.setTint(settings.getColor(dark
                        ? android.R.color.system_accent1_100
                        : android.R.color.system_accent1_700));
                symbols.setIcon.invoke(row, icon);
            }
        }
        Intent target = new Intent().setClassName(ARC_PACKAGE, ARC_ACTIVITY);
        symbols.setIntent.invoke(row, target);
        Object added = symbols.addPreference.invoke(screen, row);
        if (Boolean.TRUE.equals(added)) {
            logger.i("settings-entry: added Arc row to TopLevelSettings");
        }
    }
}
