package dev.novacain.arc.shadewarm;

import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcPlugin;
import com.novacain.arc.sdk.PluginPrefs;

import dev.novacain.arc.shadewarm.hooks.ShadeWarmHooks;
import dev.novacain.arc.shadewarm.prefs.ShadeWarmConfig;

/**
 * Entry point for the autonomous Shade Warm-Up `.arc` plugin.
 */
public final class ShadeWarmPlugin implements ArcPlugin {
    private ShadeWarmHooks hooks;

    @Override
    public void install(ArcContext context) {
        ShadeWarmConfig cfg = ShadeWarmConfig.fromPrefs(context.getPrefs());
        hooks = new ShadeWarmHooks(cfg, context.getLogger());
        hooks.install(context.getHostClassLoader());
    }

    @Override
    public void onPrefsChanged(String key, PluginPrefs prefs) {
        if (hooks != null) {
            hooks.updateConfig(ShadeWarmConfig.fromPrefs(prefs));
        }
    }
}
