package dev.novacain.arc.gravity;

import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcPlugin;
import com.novacain.arc.sdk.PluginPrefs;

import dev.novacain.arc.gravity.hooks.GravityController;
import dev.novacain.arc.gravity.hooks.GravityHooks;
import dev.novacain.arc.gravity.prefs.GravityConfig;

/**
 * Entry point for the autonomous Home Screen Gravity `.arc` plugin.
 */
public final class GravityPlugin implements ArcPlugin {
    private GravityController controller;

    @Override
    public void install(ArcContext context) {
        GravityConfig cfg = GravityConfig.fromPrefs(context.getPrefs());
        controller = new GravityController(cfg, context.getLogger());
        new GravityHooks(controller, context.getLogger()).install(context.getHostClassLoader());
    }

    @Override
    public void onPrefsChanged(String key, PluginPrefs prefs) {
        if (controller != null) {
            controller.updateConfig(GravityConfig.fromPrefs(prefs));
        }
    }
}
