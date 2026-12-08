package dev.novacain.arc.glass;

import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcPlugin;
import com.novacain.arc.sdk.PluginPrefs;

import dev.novacain.arc.glass.hooks.LauncherGlassHooks;
import dev.novacain.arc.glass.hooks.SystemUiGlassHooks;
import dev.novacain.arc.glass.prefs.GlassConfig;

/**
 * Entry point for the independent `dev.novacain.arc.glass` plugin.
 */
public final class GlassPlugin implements ArcPlugin {
    private SystemUiGlassHooks sysUiHooks;
    private LauncherGlassHooks launcherHooks;

    @Override
    public void install(ArcContext context) {
        GlassConfig cfg = GlassConfig.fromPrefs(context.getPrefs());
        String hostPkg = context.getHostPackage();
        if ("com.android.systemui".equals(hostPkg)) {
            sysUiHooks = new SystemUiGlassHooks(
                    context.getHostContext(),
                    context.getServices().getBlurService(),
                    context.getServices().getDrawHookBus(),
                    context.getServices().getLiquidState(),
                    context.getServices().getSymbolResolver(),
                    context.getLogger(),
                    cfg
            );
            sysUiHooks.install(context.getHostClassLoader());
        } else if ("com.nothing.launcher".equals(hostPkg)) {
            launcherHooks = new LauncherGlassHooks(
                    context.getHostContext(),
                    context.getServices().getBlurService(),
                    context.getServices().getDrawHookBus(),
                    context.getServices().getLiquidState(),
                    context.getServices().getSymbolResolver(),
                    context.getLogger(),
                    cfg
            );
            launcherHooks.install(context.getHostClassLoader());
        }
    }

    @Override
    public void onPrefsChanged(String key, PluginPrefs prefs) {
        GlassConfig updated = GlassConfig.fromPrefs(prefs);
        if (sysUiHooks != null) {
            sysUiHooks.updateConfig(updated);
        }
        if (launcherHooks != null) {
            launcherHooks.updateConfig(updated);
        }
    }
}
