package dev.novacain.arc.volumecapsule;

import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcPlugin;
import com.novacain.arc.sdk.PluginPrefs;

import dev.novacain.arc.volumecapsule.hooks.VolumeCapsuleHooks;
import dev.novacain.arc.volumecapsule.prefs.VolumeCapsuleConfig;

/**
 * Entry point for `dev.novacain.arc.volume-capsule`.
 */
public final class VolumeCapsulePlugin implements ArcPlugin {
    private VolumeCapsuleHooks hooks;

    @Override
    public void install(ArcContext context) {
        if (!"com.android.systemui".equals(context.getHostPackage())) return;
        VolumeCapsuleConfig cfg = VolumeCapsuleConfig.fromPrefs(context.getPrefs());
        hooks = new VolumeCapsuleHooks(
                context.getServices().getSymbolResolver(),
                context.getLogger(),
                cfg
        );
        hooks.install(context.getHostClassLoader());
    }

    @Override
    public void onPrefsChanged(String key, PluginPrefs prefs) {
        if (hooks != null) {
            hooks.updateConfig(VolumeCapsuleConfig.fromPrefs(prefs));
        }
    }
}
