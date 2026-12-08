package dev.novacain.arc.settingsentry;

import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcPlugin;
import com.novacain.arc.sdk.PluginPrefs;

import dev.novacain.arc.settingsentry.hooks.SettingsEntryHooks;
import dev.novacain.arc.settingsentry.prefs.SettingsEntryStyle;

/**
 * Entry point for `dev.novacain.arc.settings-entry`.
 */
public final class SettingsEntryPlugin implements ArcPlugin {
    private SettingsEntryHooks hooks;

    @Override
    public void install(ArcContext context) {
        if (!"com.android.settings".equals(context.getHostPackage())) return;
        SettingsEntryStyle style = SettingsEntryStyle.resolve(context.getPrefs(), context.getArcOptions());
        hooks = new SettingsEntryHooks(
                context.getPrefs(),
                context.getServices().getSymbolResolver(),
                context.getLogger(),
                style
        );
        hooks.install(context.getHostClassLoader());
    }

    @Override
    public void onPrefsChanged(String key, PluginPrefs prefs) {
        if (hooks != null) {
            hooks.updateStyle(SettingsEntryStyle.resolve(prefs, prefs.getArcOptions()));
        }
    }
}
