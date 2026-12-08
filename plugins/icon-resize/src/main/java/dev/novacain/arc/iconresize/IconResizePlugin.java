package dev.novacain.arc.iconresize;

import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcPlugin;
import com.novacain.arc.sdk.PluginPrefs;

import dev.novacain.arc.iconresize.hooks.IconResizeHooks;
import dev.novacain.arc.iconresize.prefs.IconResizeConfig;

/**
 * Entry point for `dev.novacain.arc.icon-resize`.
 */
public final class IconResizePlugin implements ArcPlugin {
    private IconResizeHooks hooks;

    @Override
    public void install(ArcContext context) {
        if (!"com.nothing.launcher".equals(context.getHostPackage())) return;
        IconResizeConfig cfg = IconResizeConfig.fromPrefs(context.getPrefs());
        hooks = new IconResizeHooks(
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
        if (hooks != null) {
            hooks.updateConfig(IconResizeConfig.fromPrefs(prefs));
        }
    }
}
