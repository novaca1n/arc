package dev.novacain.arc.depth;

import android.content.Context;

import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcPlugin;
import com.novacain.arc.sdk.PluginPrefs;

import dev.novacain.arc.depth.hooks.DepthSystemUiHooks;
import dev.novacain.arc.depth.prefs.DepthConfig;

/**
 * Entry point for the Lockscreen Depth Clipping `.arc` plugin.
 */
public final class DepthPlugin implements ArcPlugin {
    private DepthSystemUiHooks hooks;
    private Context hostContext;

    @Override
    public void install(ArcContext context) {
        if (!"com.android.systemui".equals(context.getHostPackage())) return;
        this.hostContext = context.getHostContext();
        this.hooks = new DepthSystemUiHooks(
                context.getPrefs(),
                context.getLogger(),
                DepthConfig.fromPrefs(context.getPrefs())
        );
        this.hooks.install(context.getHostClassLoader());
    }

    @Override
    public void onPrefsChanged(String key, PluginPrefs prefs) {
        if (hooks != null) {
            hooks.onPrefsChanged(key, prefs, hostContext);
        }
    }
}
