package dev.novacain.arc.colorengine.hooks;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.PluginPrefs;

import dev.novacain.arc.colorengine.prefs.ColorConfig;

/**
 * Watches `widgets_stamp` in `PluginPrefs` inside Launcher and clears `app_icons.db`
 * + restarts Launcher when SystemUI updates widget/icon colors.
 */
public final class LauncherWidgetColorWatcher {
    private final Context hostContext;
    private final ArcLogger logger;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile String lastStamp;

    public LauncherWidgetColorWatcher(Context hostContext, PluginPrefs prefs, ArcLogger logger) {
        this.hostContext = hostContext;
        this.logger = logger;
        this.lastStamp = prefs.getString(ColorConfig.WIDGETS_STAMP_KEY, null);
    }

    public void onPrefChanged(String key, PluginPrefs prefs) {
        if (key != null && !ColorConfig.WIDGETS_STAMP_KEY.equals(key)) return;
        String current = prefs.getString(ColorConfig.WIDGETS_STAMP_KEY, null);
        if (current == null || current.equals(lastStamp)) return;
        lastStamp = current;
        logger.i("widget/icon colors changed — clearing app_icons.db and restarting launcher");
        try {
            hostContext.deleteDatabase("app_icons.db");
        } catch (Throwable ignored) {
        }
        main.postDelayed(() -> Process.killProcess(Process.myPid()), 700L);
    }
}
