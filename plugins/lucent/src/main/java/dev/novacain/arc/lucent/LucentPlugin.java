package dev.novacain.arc.lucent;

import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcPlugin;
import com.novacain.arc.sdk.PluginPrefs;

import dev.novacain.arc.lucent.hooks.LucentHooks;
import dev.novacain.arc.lucent.prefs.LucentConfig;

/**
 * Entry point for the independent `dev.novacain.arc.lucent` plugin.
 */
public final class LucentPlugin implements ArcPlugin {
    private LucentHooks hooks;

    @Override
    public void install(ArcContext context) {
        if (!"com.nothing.launcher".equals(context.getHostPackage())) return;
        LucentConfig cfg = LucentConfig.fromPrefs(context.getPrefs());
        hooks = new LucentHooks(
                context.getPrefs(),
                context.getServices().getBlurService(),
                context.getServices().getDrawHookBus(),
                context.getServices().getLiquidState(),
                context.getServices().getSymbolResolver(),
                context.getLogger(),
                cfg
        );
        hooks.install(context.getHostClassLoader());
    }

    @Override
    public void onPrefsChanged(String key, PluginPrefs prefs) {
        if (hooks == null || LucentConfig.KEY_HOME_ITEMS.equals(key)) return;
        hooks.updateConfig(LucentConfig.fromPrefs(prefs));
    }
}
