package dev.novacain.arc.clocks;

import android.content.Context;
import android.view.View;

import com.android.systemui.plugins.clocks.ClockMetadata;
import com.android.systemui.plugins.clocks.ClockProvider;
import com.android.systemui.shared.clocks.ClockRegistry;
import com.novacain.arc.faces.Clocks;
import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.services.SymbolResolver;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Injects Arc clock faces into SystemUI's ClockRegistry and coordinates Nothing's date slice visibility.
 * Fail-open on ABI drift: any preflight or reflection error logs and leaves SystemUI untouched.
 */
final class Injector {
    private static volatile WeakReference<Object> sliceController;

    private Injector() {}

    @SuppressWarnings("unchecked")
    static void inject(
            Object registryObject,
            ClassLoader hostClassLoader,
            Function<Context, NcProvider> providerFactory,
            SymbolResolver symbols,
            ArcLogger logger
    ) {
        try {
            ClockApiCompatibility.verify(hostClassLoader);
            ClockRegistry registry = (ClockRegistry) registryObject;
            Context context = registry.getContext();

            Field availableField = symbols.resolveField(ClockSymbols.CLOCK_REGISTRY_AVAILABLE_CLOCKS, hostClassLoader, null);
            if (availableField == null) {
                availableField = ClockSymbols.findFieldOnHierarchy(registry, "availableClocks");
            }
            if (availableField == null) {
                logger.w("clocks: availableClocks field not found on ClockRegistry", null);
                return;
            }
            Map<String, Object> clocks = (Map<String, Object>) availableField.get(registry);
            if (clocks == null) return;

            Class<?> infoClass = symbols.resolveClass(ClockSymbols.CLOCK_REGISTRY_INFO, hostClassLoader, null);
            Class<?> lifecycleClass = symbols.resolveClass(ClockSymbols.PLUGIN_LIFECYCLE_MANAGER, hostClassLoader, null);
            if (infoClass == null || lifecycleClass == null) {
                logger.w("clocks: ClockInfo or PluginLifecycleManager missing; skipping inject", null);
                return;
            }
            Constructor<?> ctor = infoClass.getDeclaredConstructor(ClockMetadata.class, ClockProvider.class, lifecycleClass);
            ctor.setAccessible(true);

            NcProvider provider = providerFactory.apply(context);
            Map<String, Object> additions = new LinkedHashMap<>();
            for (ClockMetadata m : provider.getClocks()) {
                additions.put(m.getClockId(), ctor.newInstance(m, provider, null));
            }
            int added = 0;
            for (Map.Entry<String, Object> entry : additions.entrySet()) {
                if (clocks.putIfAbsent(entry.getKey(), entry.getValue()) == null) added++;
            }
            logger.i("clocks: added " + added + " faces to ClockRegistry");
        } catch (Throwable t) {
            logger.e("clocks: ABI/inject check failed — fail-open no-op", t);
        }
    }

    static void afterSliceLayout(
            Object controller,
            ClassLoader hostClassLoader,
            ClockPluginPrefs prefsStore,
            SymbolResolver symbols,
            ArcLogger logger
    ) {
        try {
            sliceController = new WeakReference<>(controller);
            Field regField = ClockSymbols.findFieldOnHierarchy(controller, "mClockRegistry");
            if (regField == null) return;
            Object registry = regField.get(controller);
            if (!(registry instanceof ClockRegistry)) return;

            String id = ((ClockRegistry) registry).getCurrentClockId();
            if (!Clocks.isOurs(id)) return;
            if (!prefsStore.prefs(id).hideSystemDate || widgetExpanded(hostClassLoader, symbols)) return;

            Field viewField = ClockSymbols.findFieldOnHierarchy(controller, "mView");
            if (viewField == null) return;
            Object view = viewField.get(controller);
            if (view instanceof View) {
                ((View) view).setVisibility(View.GONE);
            }
        } catch (Throwable t) {
            logger.w("clocks: afterSliceLayout failed", t);
        }
    }

    static void refreshSlice(ClassLoader hostClassLoader, SymbolResolver symbols, ArcLogger logger) {
        WeakReference<Object> ref = sliceController;
        Object controller = ref != null ? ref.get() : null;
        if (controller == null) return;
        try {
            Method update = ClockSymbols.resolveMethod(symbols, ClockSymbols.SLICE_UPDATE_LAYOUT, hostClassLoader);
            if (update == null) {
                update = controller.getClass().getDeclaredMethod("updateSliceLayout");
                update.setAccessible(true);
            }
            update.invoke(controller);
        } catch (Throwable t) {
            logger.w("clocks: refreshSlice failed", t);
        }
    }

    private static boolean widgetExpanded(ClassLoader hostClassLoader, SymbolResolver symbols) {
        try {
            Method depGet = ClockSymbols.resolveMethod(symbols, ClockSymbols.NT_DEPENDENCY_EX, hostClassLoader);
            Class<?> hostClass = symbols.resolveClass(ClockSymbols.NT_WIDGET_HOST_CLASS, hostClassLoader, null);
            Method isExpanded = ClockSymbols.resolveMethod(symbols, ClockSymbols.NT_WIDGET_IS_EXPANDED, hostClassLoader);
            if (depGet == null || hostClass == null || isExpanded == null) return false;
            Object widgetHost = depGet.invoke(null, hostClass);
            if (widgetHost == null) return false;
            Object expanded = isExpanded.invoke(widgetHost);
            return Boolean.TRUE.equals(expanded);
        } catch (Throwable t) {
            return false;
        }
    }
}
