package dev.novacain.arc.unlockanim;

import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcPlugin;
import com.novacain.arc.sdk.PluginPrefs;

import dev.novacain.arc.unlockanim.hooks.UnlockAnimHooks;
import dev.novacain.arc.unlockanim.prefs.UnlockAnimConfig;

/**
 * Entry point for the autonomous iOS-Style Unlock Animation `.arc` plugin.
 */
public final class UnlockAnimPlugin implements ArcPlugin {
    private UnlockAnimHooks hooks;

    @Override
    public void install(ArcContext context) {
        UnlockAnimConfig cfg = UnlockAnimConfig.fromPrefs(context.getPrefs());
        hooks = new UnlockAnimHooks(cfg, context.getLogger());
        hooks.install(context.getHostClassLoader());
    }

    @Override
    public void onPrefsChanged(String key, PluginPrefs prefs) {
        if (hooks != null) {
            hooks.updateConfig(UnlockAnimConfig.fromPrefs(prefs));
        }
    }
}
