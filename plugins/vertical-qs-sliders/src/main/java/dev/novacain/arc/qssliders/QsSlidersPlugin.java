package dev.novacain.arc.qssliders;

import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcPlugin;
import com.novacain.arc.sdk.PluginPrefs;

import dev.novacain.arc.qssliders.hooks.QsSlidersHooks;
import dev.novacain.arc.qssliders.prefs.QsSlidersConfig;

/**
 * Entry point for the Vertical QS Sliders `.arc` plugin.
 */
public final class QsSlidersPlugin implements ArcPlugin {
    private QsSlidersHooks hooks;

    @Override
    public void install(ArcContext context) {
        if (!"com.android.systemui".equals(context.getHostPackage())) return;
        QsSlidersConfig cfg = QsSlidersConfig.fromPrefs(context.getPrefs());
        hooks = new QsSlidersHooks(
                context.getServices().getSymbolResolver(),
                context.getServices().getLiquidState(),
                context.getLogger(),
                cfg
        );
        hooks.install(context.getHostClassLoader());
    }

    @Override
    public void onPrefsChanged(String key, PluginPrefs prefs) {
        if (hooks != null) {
            hooks.updateConfig(QsSlidersConfig.fromPrefs(prefs));
        }
    }
}
