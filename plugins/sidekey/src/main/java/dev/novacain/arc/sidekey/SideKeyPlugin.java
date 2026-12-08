package dev.novacain.arc.sidekey;

import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcPlugin;
import com.novacain.arc.sdk.PluginPrefs;

import dev.novacain.arc.sidekey.launcher.SideKeyAppReturnHooks;
import dev.novacain.arc.sidekey.overlay.SideKeyOverlayController;
import dev.novacain.arc.sidekey.policy.SideKeyPolicyHooks;

/**
 * Entry point for `dev.novacain.arc.sidekey` across three host scopes:
 * - `android` (`system_server`): key policy & replay
 * - `com.android.systemui` (main process only, excluding `:screenshot`): edge pulse & mini player
 * - `com.nothing.launcher`: app-return transition coordination
 */
public final class SideKeyPlugin implements ArcPlugin {
    private SideKeyPolicyHooks policyHooks;
    private SideKeyOverlayController overlayController;
    private SideKeyAppReturnHooks appReturnHooks;

    @Override
    public void install(ArcContext context) {
        String host = context.getHostPackage();
        if ("android".equals(host)) {
            policyHooks = new SideKeyPolicyHooks(context);
            policyHooks.install();
        } else if ("com.android.systemui".equals(host)) {
            // Strictly main SystemUI process; exclude :screenshot and other secondary processes.
            if (!"com.android.systemui".equals(context.getHostProcess())) {
                return;
            }
            overlayController = new SideKeyOverlayController(context);
            overlayController.install();
        } else if ("com.nothing.launcher".equals(host)) {
            appReturnHooks = new SideKeyAppReturnHooks(context);
            appReturnHooks.install();
        }
    }

    @Override
    public void onPrefsChanged(String key, PluginPrefs prefs) {
        if (policyHooks != null) {
            policyHooks.onPrefsChanged(prefs);
        }
        if (overlayController != null) {
            overlayController.onPrefsChanged(prefs);
        }
        if (appReturnHooks != null) {
            appReturnHooks.onPrefsChanged(prefs);
        }
    }
}
