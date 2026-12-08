package dev.novacain.arc.settingsentry.hooks;

import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.Bundle;

import com.novacain.arc.sdk.services.SymbolCandidate;
import com.novacain.arc.sdk.services.SymbolResolver;
import com.novacain.arc.sdk.services.SymbolTable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * R8/AndroidX symbol mappings for Nothing Settings (`HomepagePreference` / `PreferenceScreen`).
 * All obfuscated names (`o0`, `V0`, `l1`, `i1`, `a1`, `b1`, `S0`, `U0`, `v1`, `c`) are isolated here
 * and resolved with graceful degradation via [SymbolResolver].
 */
public final class SettingsEntrySymbols {
    private static final String HOMEPAGE_CLASS = "com.android.settings.widget.HomepagePreference";
    private static final String TOP_LEVEL_CLASS = "com.android.settings.homepage.TopLevelSettings";
    private static final String PREF_GROUP_CLASS = "androidx.preference.PreferenceGroup";
    private static final String PREF_CLASS = "androidx.preference.Preference";
    private static final String PREF_VH_CLASS = "androidx.preference.PreferenceViewHolder";

    static final SymbolTable TOP_LEVEL_SETTINGS = new SymbolTable(
            "settings.TopLevelSettings",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(TOP_LEVEL_CLASS, null, Collections.emptyList()))
    );

    static final SymbolTable HOMEPAGE_PREFERENCE = new SymbolTable(
            "settings.HomepagePreference",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(HOMEPAGE_CLASS, null, Collections.emptyList()))
    );

    static final SymbolTable ON_CREATE_PREFERENCES = new SymbolTable(
            "settings.TopLevelSettings.onCreatePreferences",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(TOP_LEVEL_CLASS, "onCreatePreferences",
                    Arrays.asList(Bundle.class.getName(), String.class.getName())))
    );

    static final SymbolTable ON_BIND_VIEW_HOLDER = new SymbolTable(
            "settings.HomepagePreference.onBindViewHolder",
            Collections.emptyMap(),
            Arrays.asList(
                    new SymbolCandidate(HOMEPAGE_CLASS, "o0", List.of(PREF_VH_CLASS)),
                    new SymbolCandidate(HOMEPAGE_CLASS, "onBindViewHolder", List.of(PREF_VH_CLASS))
            )
    );

    static final SymbolTable HOLDER_ITEM_VIEW = new SymbolTable(
            "settings.PreferenceViewHolder.itemView",
            Collections.emptyMap(),
            Arrays.asList(
                    new SymbolCandidate(PREF_VH_CLASS, "c", Collections.emptyList()),
                    new SymbolCandidate("androidx.recyclerview.widget.RecyclerView$ViewHolder", "c", Collections.emptyList()),
                    new SymbolCandidate("androidx.recyclerview.widget.RecyclerView$ViewHolder", "itemView", Collections.emptyList())
            )
    );

    static final SymbolTable SET_KEY = new SymbolTable(
            "settings.Preference.setKey",
            Collections.emptyMap(),
            Arrays.asList(
                    new SymbolCandidate(HOMEPAGE_CLASS, "V0", List.of(String.class.getName())),
                    new SymbolCandidate(PREF_CLASS, "V0", List.of(String.class.getName())),
                    new SymbolCandidate(PREF_CLASS, "setKey", List.of(String.class.getName()))
            )
    );

    static final SymbolTable SET_TITLE = new SymbolTable(
            "settings.Preference.setTitle",
            Collections.emptyMap(),
            Arrays.asList(
                    new SymbolCandidate(HOMEPAGE_CLASS, "l1", List.of(CharSequence.class.getName())),
                    new SymbolCandidate(PREF_CLASS, "l1", List.of(CharSequence.class.getName())),
                    new SymbolCandidate(PREF_CLASS, "setTitle", List.of(CharSequence.class.getName()))
            )
    );

    static final SymbolTable SET_SUMMARY = new SymbolTable(
            "settings.Preference.setSummary",
            Collections.emptyMap(),
            Arrays.asList(
                    new SymbolCandidate(HOMEPAGE_CLASS, "i1", List.of(CharSequence.class.getName())),
                    new SymbolCandidate(PREF_CLASS, "i1", List.of(CharSequence.class.getName())),
                    new SymbolCandidate(PREF_CLASS, "setSummary", List.of(CharSequence.class.getName()))
            )
    );

    static final SymbolTable SET_ORDER = new SymbolTable(
            "settings.Preference.setOrder",
            Collections.emptyMap(),
            Arrays.asList(
                    new SymbolCandidate(HOMEPAGE_CLASS, "a1", List.of("int")),
                    new SymbolCandidate(PREF_CLASS, "a1", List.of("int")),
                    new SymbolCandidate(PREF_CLASS, "setOrder", List.of("int"))
            )
    );

    static final SymbolTable SET_PERSISTENT = new SymbolTable(
            "settings.Preference.setPersistent",
            Collections.emptyMap(),
            Arrays.asList(
                    new SymbolCandidate(HOMEPAGE_CLASS, "b1", List.of("boolean")),
                    new SymbolCandidate(PREF_CLASS, "b1", List.of("boolean")),
                    new SymbolCandidate(PREF_CLASS, "setPersistent", List.of("boolean"))
            )
    );

    static final SymbolTable SET_ICON = new SymbolTable(
            "settings.Preference.setIcon",
            Collections.emptyMap(),
            Arrays.asList(
                    new SymbolCandidate(HOMEPAGE_CLASS, "S0", List.of(Drawable.class.getName())),
                    new SymbolCandidate(PREF_CLASS, "S0", List.of(Drawable.class.getName())),
                    new SymbolCandidate(PREF_CLASS, "setIcon", List.of(Drawable.class.getName()))
            )
    );

    static final SymbolTable SET_INTENT = new SymbolTable(
            "settings.Preference.setIntent",
            Collections.emptyMap(),
            Arrays.asList(
                    new SymbolCandidate(HOMEPAGE_CLASS, "U0", List.of(Intent.class.getName())),
                    new SymbolCandidate(PREF_CLASS, "U0", List.of(Intent.class.getName())),
                    new SymbolCandidate(PREF_CLASS, "setIntent", List.of(Intent.class.getName()))
            )
    );

    static final SymbolTable ADD_PREFERENCE = new SymbolTable(
            "settings.PreferenceGroup.addPreference",
            Collections.emptyMap(),
            Arrays.asList(
                    new SymbolCandidate(PREF_GROUP_CLASS, "v1", List.of(PREF_CLASS)),
                    new SymbolCandidate(PREF_GROUP_CLASS, "addPreference", List.of(PREF_CLASS))
            )
    );

    public final Class<?> topLevelSettings;
    public final Class<?> homepagePreference;
    public final Method onCreatePreferences;
    public final Method onBindViewHolder;
    public final Field holderItemView;
    public final Method setKey;
    public final Method setTitle;
    public final Method setSummary;
    public final Method setOrder;
    public final Method setPersistent;
    public final Method setIcon;
    public final Method setIntent;
    public final Method addPreference;

    private SettingsEntrySymbols(
            Class<?> topLevelSettings,
            Class<?> homepagePreference,
            Method onCreatePreferences,
            Method onBindViewHolder,
            Field holderItemView,
            Method setKey,
            Method setTitle,
            Method setSummary,
            Method setOrder,
            Method setPersistent,
            Method setIcon,
            Method setIntent,
            Method addPreference
    ) {
        this.topLevelSettings = topLevelSettings;
        this.homepagePreference = homepagePreference;
        this.onCreatePreferences = onCreatePreferences;
        this.onBindViewHolder = onBindViewHolder;
        this.holderItemView = holderItemView;
        this.setKey = setKey;
        this.setTitle = setTitle;
        this.setSummary = setSummary;
        this.setOrder = setOrder;
        this.setPersistent = setPersistent;
        this.setIcon = setIcon;
        this.setIntent = setIntent;
        this.addPreference = addPreference;
    }

    public static SettingsEntrySymbols resolve(SymbolResolver resolver, ClassLoader classLoader) {
        Class<?> topLevel = resolver.resolveClass(TOP_LEVEL_SETTINGS, classLoader, null);
        Class<?> homepagePref = resolver.resolveClass(HOMEPAGE_PREFERENCE, classLoader, null);
        Method onCreatePrefs = resolver.resolveMethod(ON_CREATE_PREFERENCES, classLoader, null);
        Method onBind = resolver.resolveMethod(ON_BIND_VIEW_HOLDER, classLoader, null);
        Field itemView = resolver.resolveField(HOLDER_ITEM_VIEW, classLoader, null);
        Method key = resolver.resolveMethod(SET_KEY, classLoader, null);
        Method title = resolver.resolveMethod(SET_TITLE, classLoader, null);
        Method summary = resolver.resolveMethod(SET_SUMMARY, classLoader, null);
        Method order = resolver.resolveMethod(SET_ORDER, classLoader, null);
        Method persistent = resolver.resolveMethod(SET_PERSISTENT, classLoader, null);
        Method icon = resolver.resolveMethod(SET_ICON, classLoader, null);
        Method intent = resolver.resolveMethod(SET_INTENT, classLoader, null);
        Method addPref = resolver.resolveMethod(ADD_PREFERENCE, classLoader, null);
        return new SettingsEntrySymbols(
                topLevel, homepagePref, onCreatePrefs, onBind, itemView,
                key, title, summary, order, persistent, icon, intent, addPref
        );
    }

    public boolean canAddRow() {
        return topLevelSettings != null
                && homepagePreference != null
                && onCreatePreferences != null
                && setKey != null
                && setTitle != null
                && setIntent != null
                && addPreference != null;
    }

    public boolean canHighlight() {
        return homepagePreference != null
                && onBindViewHolder != null
                && holderItemView != null;
    }
}
