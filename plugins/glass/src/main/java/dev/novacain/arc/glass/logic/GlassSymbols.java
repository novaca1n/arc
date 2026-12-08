package dev.novacain.arc.glass.logic;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;

import com.novacain.arc.sdk.services.DeviceTargetInfo;
import com.novacain.arc.sdk.services.SymbolCandidate;
import com.novacain.arc.sdk.services.SymbolResolver;
import com.novacain.arc.sdk.services.SymbolTable;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Declarative R8/OEM symbol catalog for Glass SystemUI and Launcher hooks.
 * Missing symbols degrade gracefully per sub-hook without crashing the host.
 */
public final class GlassSymbols {
    private GlassSymbols() {}

    public static final String PROFILE_GALAGA_LAUNCHER = "galaga:com.nothing.launcher:40020116";
    public static final String PROFILE_GALAGA_SYSUI = "galaga:com.android.systemui:160000";

    // SystemUI symbols
    public static final SymbolTable SYSUI_SCRIM_CONTROLLER = table(
            "glass.sysui.ScrimController",
            PROFILE_GALAGA_SYSUI,
            "com.android.systemui.statusbar.phone.ScrimController"
    );
    public static final SymbolTable SYSUI_BLUR_UTILS = table(
            "glass.sysui.BlurUtils",
            PROFILE_GALAGA_SYSUI,
            "com.android.systemui.statusbar.BlurUtils"
    );
    public static final SymbolTable SYSUI_SCRIM_VIEW = table(
            "glass.sysui.ScrimView",
            PROFILE_GALAGA_SYSUI,
            "com.android.systemui.scrim.ScrimView"
    );
    public static final SymbolTable SYSUI_VOLUME_DIALOG = table(
            "glass.sysui.VolumeDialogImpl",
            PROFILE_GALAGA_SYSUI,
            "com.android.systemui.volume.VolumeDialogImpl"
    );

    // Launcher symbols (including R8/OEM names)
    public static final SymbolTable LAUNCHER_ALL_APPS_STATE = table(
            "glass.launcher.AllAppsState",
            PROFILE_GALAGA_LAUNCHER,
            "com.android.launcher3.uioverrides.states.AllAppsState"
    );
    public static final SymbolTable LAUNCHER_SCRIM_VIEW = table(
            "glass.launcher.ScrimView",
            PROFILE_GALAGA_LAUNCHER,
            "com.android.launcher3.views.ScrimView"
    );
    public static final SymbolTable LAUNCHER_ARROW_POPUP = table(
            "glass.launcher.ArrowPopup",
            PROFILE_GALAGA_LAUNCHER,
            "com.android.launcher3.popup.ArrowPopup"
    );
    public static final SymbolTable LAUNCHER_SMART_FULL_SHEET = table(
            "glass.launcher.SmartFullSheet",
            PROFILE_GALAGA_LAUNCHER,
            "com.nothing.launcher.allapps.smart.SmartFullSheet"
    );
    public static final SymbolTable LAUNCHER_SMART_FOLDER_ICON = table(
            "glass.launcher.SmartFolderIcon",
            PROFILE_GALAGA_LAUNCHER,
            "com.nothing.launcher.allapps.smart.SmartFolderIcon"
    );
    public static final SymbolTable LAUNCHER_PREDICTION_ROW = table(
            "glass.launcher.PredictionRowView",
            PROFILE_GALAGA_LAUNCHER,
            "com.android.launcher3.appprediction.PredictionRowView"
    );
    public static final SymbolTable LAUNCHER_SLIDE_IN_VIEW = table(
            "glass.launcher.AbstractSlideInView",
            PROFILE_GALAGA_LAUNCHER,
            "com.android.launcher3.views.AbstractSlideInView"
    );
    public static final SymbolTable LAUNCHER_SEARCH_CONTAINER = table(
            "glass.launcher.NTAppsSearchContainerLayout",
            PROFILE_GALAGA_LAUNCHER,
            "com.nothing.launcher.allapps.search.NTAppsSearchContainerLayout"
    );
    public static final SymbolTable LAUNCHER_DEPTH_CONTROLLER = table(
            "glass.launcher.BaseDepthController",
            PROFILE_GALAGA_LAUNCHER,
            "com.android.quickstep.util.BaseDepthController"
    );
    public static final SymbolTable LAUNCHER_STATE = table(
            "glass.launcher.LauncherState",
            PROFILE_GALAGA_LAUNCHER,
            "com.android.launcher3.LauncherState"
    );

    /** R8 Compose DrawerSearchBar strip method (`i9.i.p(Context, ...)`). */
    public static final SymbolTable LAUNCHER_COMPOSE_SEARCH_BAR = new SymbolTable(
            "glass.launcher.ComposeSearchBarStrip",
            Map.of(
                    PROFILE_GALAGA_LAUNCHER,
                    List.of(new SymbolCandidate("i9.i", "p", Collections.emptyList()))
            ),
            List.of(new SymbolCandidate("i9.i", "p", Collections.emptyList()))
    );

    public static DeviceTargetInfo buildTargetInfo(Context context, String hostPackage) {
        long versionCode = 0L;
        if (context != null) {
            try {
                PackageInfo info = context.getPackageManager().getPackageInfo(hostPackage, 0);
                versionCode = info.getLongVersionCode();
            } catch (Throwable ignored) {
            }
        }
        String device = Build.DEVICE != null ? Build.DEVICE : "galaga";
        String osBuild = Build.DISPLAY != null ? Build.DISPLAY : "";
        return new DeviceTargetInfo(device, osBuild, hostPackage, versionCode);
    }

    /**
     * Resolves the 3-arg `(Context, ?, ?)` Compose strip method on `i9.i` via [SymbolResolver].
     */
    public static Method resolveComposeSearchStripMethod(
            SymbolResolver resolver,
            ClassLoader classLoader,
            DeviceTargetInfo target
    ) {
        Class<?> cls = resolver.resolveClass(LAUNCHER_COMPOSE_SEARCH_BAR, classLoader, target);
        if (cls == null) return null;
        for (Method m : cls.getDeclaredMethods()) {
            Class<?>[] params = m.getParameterTypes();
            if ("p".equals(m.getName()) && params.length == 3 && params[0] == Context.class) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static SymbolTable table(String logicalName, String profileKey, String className) {
        List<SymbolCandidate> candidates = List.of(new SymbolCandidate(className, null, Collections.emptyList()));
        return new SymbolTable(logicalName, Map.of(profileKey, candidates), candidates);
    }
}
