package dev.novacain.arc.colorengine;

import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcPlugin;
import com.novacain.arc.sdk.PluginPrefs;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import dev.novacain.arc.colorengine.hooks.LauncherWidgetColorWatcher;
import dev.novacain.arc.colorengine.hooks.SystemUiColorHooks;
import dev.novacain.arc.colorengine.logic.ColorMapParser;
import dev.novacain.arc.colorengine.prefs.ColorConfig;

/**
 * Entry point for the Adaptive Color Engine `.arc` plugin.
 */
public final class ColorEnginePlugin implements ArcPlugin {
    private static final String ASSET_COLOR_MAP = "color-map.tsv";

    private SystemUiColorHooks sysUiHooks;
    private LauncherWidgetColorWatcher launcherWatcher;

    @Override
    public void install(ArcContext context) {
        String hostPkg = context.getHostPackage();
        if ("com.android.systemui".equals(hostPkg)) {
            List<ColorMapParser.ColorRow> rows;
            try (InputStream in = context.getAssets().open(ASSET_COLOR_MAP)) {
                rows = ColorMapParser.parse(in);
            } catch (IOException e) {
                context.getLogger().e("Failed to load " + ASSET_COLOR_MAP, e);
                return;
            }
            ColorConfig cfg = ColorConfig.fromPrefs(context.getPrefs());
            sysUiHooks = new SystemUiColorHooks(
                    context.getHostContext(),
                    context.getPrefs(),
                    context.getLogger(),
                    rows,
                    cfg
            );
            sysUiHooks.install(context.getHostClassLoader());
        } else if ("com.nothing.launcher".equals(hostPkg)) {
            launcherWatcher = new LauncherWidgetColorWatcher(
                    context.getHostContext(),
                    context.getPrefs(),
                    context.getLogger()
            );
        }
    }

    @Override
    public void onPrefsChanged(String key, PluginPrefs prefs) {
        if (sysUiHooks != null && !ColorConfig.WIDGETS_STAMP_KEY.equals(key)) {
            sysUiHooks.updateConfig(ColorConfig.fromPrefs(prefs));
        }
        if (launcherWatcher != null) {
            launcherWatcher.onPrefChanged(key, prefs);
        }
    }
}
