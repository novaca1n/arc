package dev.novacain.arc.clocks;

import com.novacain.arc.faces.Clocks;
import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.ArcPlugin;
import com.novacain.arc.sdk.PluginPrefs;
import com.novacain.arc.sdk.services.SymbolResolver;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Entry point for `dev.novacain.arc.clocks` inside `com.android.systemui` (`host-child`).
 */
public final class ClocksPlugin implements ArcPlugin {
    private volatile ClockPluginPrefs prefsStore;
    private volatile ClassLoader hostClassLoader;
    private volatile SymbolResolver symbols;
    private volatile ArcLogger logger;

    @Override
    public void install(ArcContext context) {
        this.logger = context.getLogger();
        this.hostClassLoader = context.getHostClassLoader();
        this.symbols = context.getServices().getSymbolResolver();
        this.prefsStore = new ClockPluginPrefs(context.getPrefs(), Clocks::defaults);
        this.prefsStore.setSliceRefresher(() -> Injector.refreshSlice(hostClassLoader, symbols, logger));

        Class<?> registryClass = symbols.resolveClass(ClockSymbols.CLOCK_REGISTRY, hostClassLoader, null);
        if (registryClass == null) {
            logger.d("clocks: ClockRegistry absent in this ClassLoader; skipping");
            return;
        }

        Map<String, String> titles = new LinkedHashMap<>();
        for (String id : Clocks.IDS) titles.put(id, Clocks.title(id));
        XposedBridge.hookAllConstructors(registryClass, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Injector.inject(param.thisObject, hostClassLoader,
                        hostContext -> new NcProvider(hostContext, prefsStore, logger, titles, Clocks::create),
                        symbols, logger);
            }
        });

        Method updateSlice = ClockSymbols.resolveMethod(symbols, ClockSymbols.SLICE_UPDATE_LAYOUT, hostClassLoader);
        if (updateSlice != null) {
            XposedBridge.hookMethod(updateSlice, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Injector.afterSliceLayout(param.thisObject, hostClassLoader, prefsStore, symbols, logger);
                }
            });
        } else {
            logger.w("clocks: KeyguardSliceViewController.updateSliceLayout not found", null);
        }

        logger.i("clocks: SystemUI clock hooks installed");
    }

    @Override
    public void onPrefsChanged(String key, PluginPrefs prefs) {
        ClockPluginPrefs store = this.prefsStore;
        if (store != null) {
            store.onPrefsChanged(key, prefs);
        }
    }
}
