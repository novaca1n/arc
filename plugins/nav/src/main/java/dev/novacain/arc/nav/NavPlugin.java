package dev.novacain.arc.nav;

import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcPlugin;
import com.novacain.arc.sdk.PluginPrefs;

import dev.novacain.arc.nav.hooks.LauncherNavHooks;
import dev.novacain.arc.nav.hooks.SystemUiNavHooks;
import dev.novacain.arc.nav.prefs.NavConfig;

/**
 * Entry point for the autonomous Gesture Bar Style `.arc` plugin.
 */
public final class NavPlugin implements ArcPlugin {
    private SystemUiNavHooks sysUiHooks;
    private LauncherNavHooks launcherHooks;

    @Override
    public void install(ArcContext context) {
        NavConfig cfg = NavConfig.fromPrefs(context.getPrefs());
        String hostPkg = context.getHostPackage();
        if ("com.android.systemui".equals(hostPkg)) {
            sysUiHooks = new SystemUiNavHooks(cfg, context.getLogger());
            sysUiHooks.install(context.getHostClassLoader());
        } else if ("com.nothing.launcher".equals(hostPkg)) {
            launcherHooks = new LauncherNavHooks(cfg, context.getLogger());
            launcherHooks.install(context.getHostClassLoader());
        }
    }

    @Override
    public void onPrefsChanged(String key, PluginPrefs prefs) {
        NavConfig updated = NavConfig.fromPrefs(prefs);
        if (sysUiHooks != null) {
            sysUiHooks.updateConfig(updated);
        }
        if (launcherHooks != null) {
            launcherHooks.updateConfig(updated);
        }
    }
}
