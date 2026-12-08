package dev.novacain.arc.clocks;

import com.novacain.arc.sdk.services.SymbolCandidate;
import com.novacain.arc.sdk.services.SymbolResolver;
import com.novacain.arc.sdk.services.SymbolTable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

/**
 * Declarative R8/OEM symbol tables for SystemUI clock & Nothing widget hooks.
 */
final class ClockSymbols {
    static final SymbolTable CLOCK_REGISTRY = table(
            "systemui.ClockRegistry",
            "com.android.systemui.shared.clocks.ClockRegistry",
            null
    );

    static final SymbolTable CLOCK_REGISTRY_AVAILABLE_CLOCKS = table(
            "systemui.ClockRegistry.availableClocks",
            "com.android.systemui.shared.clocks.ClockRegistry",
            "availableClocks"
    );

    static final SymbolTable CLOCK_REGISTRY_INFO = table(
            "systemui.ClockRegistry.ClockInfo",
            "com.android.systemui.shared.clocks.ClockRegistry$ClockInfo",
            null
    );

    static final SymbolTable PLUGIN_LIFECYCLE_MANAGER = table(
            "systemui.PluginLifecycleManager",
            "com.android.systemui.plugins.PluginLifecycleManager",
            null
    );

    static final SymbolTable SLICE_CONTROLLER = table(
            "systemui.KeyguardSliceViewController",
            "com.android.keyguard.KeyguardSliceViewController",
            null
    );

    static final SymbolTable SLICE_UPDATE_LAYOUT = table(
            "systemui.KeyguardSliceViewController.updateSliceLayout",
            "com.android.keyguard.KeyguardSliceViewController",
            "updateSliceLayout"
    );

    static final SymbolTable NT_DEPENDENCY_EX = new SymbolTable(
            "nothing.NTDependencyEx.get",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(
                    "com.nothing.systemui.NTDependencyEx",
                    "get",
                    List.of("java.lang.Class")
            ))
    );

    static final SymbolTable NT_WIDGET_HOST_CLASS = table(
            "nothing.NTWidgetHostController",
            "com.nothing.systemui.widget.NTWidgetHostController",
            null
    );

    static final SymbolTable NT_WIDGET_IS_EXPANDED = table(
            "nothing.NTWidgetHostController.getIsWidgetExpanded",
            "com.nothing.systemui.widget.NTWidgetHostController",
            "getIsWidgetExpanded"
    );

    private ClockSymbols() {}

    static Field findFieldOnHierarchy(Object instance, String name) {
        if (instance == null || name == null) return null;
        for (Class<?> c = instance.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }

    static Method resolveMethod(SymbolResolver symbols, SymbolTable table, ClassLoader cl) {
        return symbols.resolveMethod(table, cl, null);
    }

    private static SymbolTable table(String logicalName, String className, String memberName) {
        return new SymbolTable(
                logicalName,
                Collections.emptyMap(),
                List.of(new SymbolCandidate(className, memberName, Collections.emptyList()))
        );
    }
}
