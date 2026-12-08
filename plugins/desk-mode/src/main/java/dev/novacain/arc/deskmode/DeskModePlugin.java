package dev.novacain.arc.deskmode;

import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcPlugin;
import com.novacain.arc.sdk.PluginPrefs;

import dev.novacain.arc.deskmode.hooks.DeskMonitorHooks;
import dev.novacain.arc.deskmode.prefs.DeskConfig;

/**
 * Entry point for the Desk Mode `.arc` plugin.
 */
public final class DeskModePlugin implements ArcPlugin {
    private DeskMonitorHooks monitorHooks;

    @Override
    public void install(ArcContext context) {
        if (!"com.android.systemui".equals(context.getHostPackage())) return;
        DeskConfig cfg = DeskConfig.fromPrefs(context.getPrefs());
        monitorHooks = new DeskMonitorHooks(context.getHostContext(), context.getLogger(), cfg);
        monitorHooks.start();
    }

    @Override
    public void onPrefsChanged(String key, PluginPrefs prefs) {
        if (monitorHooks != null) {
            monitorHooks.updateConfig(DeskConfig.fromPrefs(prefs));
        }
    }
}
