package dev.novacain.arc.screenclips;

import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcPlugin;

/**
 * Entry point for `dev.novacain.arc.screen-clips` (component-only plugin; zero Xposed hooks).
 */
public final class ScreenClipsPlugin implements ArcPlugin {
    @Override
    public void install(ArcContext context) {
        // Screen Clips runs via PluginActivityProxy + PluginServiceProxy delegates.
    }
}
