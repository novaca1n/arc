package com.novacain.arc.plugin.helloprobe;

import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcPlugin;
import com.novacain.arc.sdk.PluginPrefs;

/**
 * Minimal reference plugin depending strictly on :arc-sdk.
 */
public final class HelloProbePlugin implements ArcPlugin {
    @Override
    public void install(ArcContext context) {
        boolean enabled = context.getPrefs().getBoolean("enabled", true);
        int intensity = context.getPrefs().getInt("intensity", 50);
        String mode = context.getPrefs().getString("mode", "calm");
        String asset = context.getAssets().readText("probe.json");

        context.getLogger().i(
                "HelloProbe installed in " + context.getHostPackage()
                        + " (enabled=" + enabled
                        + ", intensity=" + intensity
                        + ", mode=" + mode
                        + ", assetBytes=" + asset.length() + ")"
        );
        XposedBridge.log("hello-probe ready");
    }

    @Override
    public void onPrefsChanged(String key, PluginPrefs prefs) {
        XposedBridge.log("hello-probe pref updated: " + key);
    }
}
